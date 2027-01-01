package com.synoraide.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.synoraide.app.data.database.AppDatabase
import com.synoraide.app.data.preferences.SettingsManager
import com.synoraide.app.data.repository.SketchRepository
import com.synoraide.app.runner.ArduinoCliRunner
import com.synoraide.app.serial.UsbSerialManager
import com.synoraide.app.ui.screens.BoardScreen
import com.synoraide.app.ui.screens.EditorScreen
import com.synoraide.app.ui.screens.FilesScreen
import com.synoraide.app.ui.screens.LibraryScreen
import com.synoraide.app.ui.screens.SerialScreen
import com.synoraide.app.ui.screens.SettingsScreen
import com.synoraide.app.ui.theme.MyApplicationTheme
import com.synoraide.app.ui.viewmodel.IdeViewModel

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: IdeViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // 1. Initialize offline infrastructure & managers
        val database = AppDatabase.getDatabase(this)
        val sketchRepository = SketchRepository(this, database.sketchDao())
        val libraryRepository = com.synoraide.app.data.repository.LibraryRepository(this, database.libraryDao())
        val settingsManager = SettingsManager(this)
        val arduinoCliRunner = ArduinoCliRunner(this)
        val usbSerialManager = UsbSerialManager(this)

        // 2. Instantiate core Viewmodel
        val factory = IdeViewModel.Factory(
            sketchRepository,
            settingsManager,
            arduinoCliRunner,
            usbSerialManager,
            libraryRepository
        )
        viewModel = ViewModelProvider(this, factory)[IdeViewModel::class.java]

        // 3. Proactively request external storage permissions for sketches
        requestStoragePermissions()

        setContent {
            MyApplicationTheme {
                MainLayout(viewModel = viewModel)
            }
        }

        handleUsbAttachIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsbAttachIntent(intent)
    }

    private fun handleUsbAttachIntent(intent: Intent?) {
        if (intent?.action != android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED) return
        val device: android.hardware.usb.UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(android.hardware.usb.UsbManager.EXTRA_DEVICE, android.hardware.usb.UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(android.hardware.usb.UsbManager.EXTRA_DEVICE)
        }
        device?.let { viewModel.handleUsbDeviceAttached(it) }
    }

    override fun onPause() {
        super.onPause()
        viewModel.saveCurrentSketch()
        viewModel.saveSessionToSettings(isClean = false)
    }

    override fun onStop() {
        super.onStop()
        viewModel.saveCurrentSketch()
        viewModel.saveSessionToSettings(isClean = true)
    }

    private fun requestStoragePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                Toast.makeText(this, "Please grant Scoped Storage access for /sdcard/SynoraIDE/sketches/", Toast.LENGTH_LONG).show()
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:${packageName}")
                    }
                    startActivity(intent)
                } catch (e: Exception) {
                    val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(intent)
                }
            }
        } else {
            val readGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            val writeGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            if (!readGranted || !writeGranted) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    100
                )
            }
        }
    }
}

enum class IdeTab(val title: String) {
    EDITOR("Editor"),
    FILES("Files"),
    BOARDS("Boards"),
    LIBRARIES("Libraries"),
    SERIAL("Serial"),
    SETTINGS("Settings")
}

@Composable
fun MainLayout(viewModel: IdeViewModel) {
    val activeTab by viewModel.activeTabFlow.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val uiMessage by viewModel.uiMessage.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(uiMessage) {
        uiMessage?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show()
            viewModel.clearUiMessage()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            androidx.compose.material3.Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .height(50.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val tabs = listOf(
                        Triple(IdeTab.EDITOR, Icons.Default.Edit, "Editor"),
                        Triple(IdeTab.BOARDS, Icons.Default.Build, "Boards"),
                        Triple(IdeTab.LIBRARIES, Icons.Default.List, "Libraries"),
                        Triple(IdeTab.SERIAL, Icons.Default.Send, "Serial"),
                        Triple(IdeTab.SETTINGS, Icons.Default.Settings, "Settings")
                    )
                    tabs.forEach { (tab, icon, label) ->
                        val isSelected = activeTab == tab
                        val contentColor = if (isSelected) MaterialTheme.colorScheme.primary else Color(0xFFCAC4D0)
                        
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { viewModel.changeActiveTab(tab) },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    tint = contentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = label,
                                    fontSize = 9.5.sp,
                                    color = contentColor,
                                    fontWeight = if (isSelected) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        val modifier = Modifier.padding(innerPadding)
        when (activeTab) {
            IdeTab.EDITOR -> EditorScreen(viewModel = viewModel, modifier = modifier)
            IdeTab.FILES -> FilesScreen(viewModel = viewModel, modifier = modifier)
            IdeTab.BOARDS -> BoardScreen(viewModel = viewModel, modifier = modifier)
            IdeTab.LIBRARIES -> LibraryScreen(viewModel = viewModel, modifier = modifier)
            IdeTab.SERIAL -> SerialScreen(viewModel = viewModel, modifier = modifier)
            IdeTab.SETTINGS -> SettingsScreen(viewModel = viewModel, modifier = modifier)
        }
    }
}
