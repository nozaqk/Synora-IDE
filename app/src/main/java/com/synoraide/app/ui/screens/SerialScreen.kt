package com.synoraide.app.ui.screens

import android.hardware.usb.UsbDevice
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.synoraide.app.serial.UsbSerialManager
import com.synoraide.app.ui.viewmodel.IdeViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SerialScreen(
    viewModel: IdeViewModel,
    modifier: Modifier = Modifier
) {
    val connectionState by viewModel.serialConnectionState.collectAsStateWithLifecycle()
    val usbDevices by viewModel.usbDevices.collectAsStateWithLifecycle()
    val currentBaud by viewModel.baudRate.collectAsStateWithLifecycle()
    val serialLogs by viewModel.serialLogs.collectAsStateWithLifecycle()

    val clipboardManager = LocalClipboardManager.current
    var textToSend by remember { mutableStateOf("") }
    var showBaudDropdown by remember { mutableStateOf(false) }
    var showDeviceDropdown by remember { mutableStateOf(false) }

    val terminalListState = rememberLazyListState()
    val focusManager = LocalFocusManager.current

    val baudRates = listOf(300, 1200, 2400, 4800, 9600, 14400, 19200, 38400, 57600, 115200)

    // Scroll to bottom of serial monitor logs automatically
    LaunchedEffect(serialLogs) {
        if (serialLogs.isNotEmpty()) {
            terminalListState.animateScrollToItem(1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        Text(
            text = "SERIAL MONITOR",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Status Banner
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(
                when (connectionState) {
                    is UsbSerialManager.ConnectionState.Connected -> Color(0xFFB3FFB3) // Success Green
                    is UsbSerialManager.ConnectionState.Connecting -> MaterialTheme.colorScheme.primary // Lavender
                    is UsbSerialManager.ConnectionState.Error -> Color(0xFFFFB4AB) // Error Coral
                    else -> MaterialTheme.colorScheme.outline
                }
            )),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = when (val state = connectionState) {
                        is UsbSerialManager.ConnectionState.Connected -> "Connected: ${state.deviceName}"
                        is UsbSerialManager.ConnectionState.Connecting -> "Connecting..."
                        is UsbSerialManager.ConnectionState.Error -> "Error: ${state.message}"
                        else -> "Disconnected"
                    },
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 14.sp
                )
                if (connectionState is UsbSerialManager.ConnectionState.Connected) {
                    Text(
                        text = "Baud Rate: $currentBaud bps • 8-N-1",
                        color = Color(0xFF938F99),
                        fontSize = 11.sp
                    )
                }
            }
        }

        // Connection Panel Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Select Device Box
            Box(modifier = Modifier.weight(1f)) {
                Button(
                    onClick = {
                        viewModel.refreshUsbDevices()
                        showDeviceDropdown = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onBackground),
                    border = ButtonDefaults.outlinedButtonBorder.copy(brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("SELECT DEVICE", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                DropdownMenu(
                    expanded = showDeviceDropdown,
                    onDismissRequest = { showDeviceDropdown = false },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                ) {
                    if (usbDevices.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("No USB devices found", color = Color(0xFF938F99), fontSize = 13.sp) },
                            onClick = { showDeviceDropdown = false },
                            enabled = false
                        )
                    } else {
                        usbDevices.forEach { device ->
                            DropdownMenuItem(
                                text = { Text("${device.productName ?: "USB Device"} (${device.deviceName})", color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp) },
                                onClick = {
                                    viewModel.connectSerial(device)
                                    showDeviceDropdown = false
                                }
                            )
                        }
                    }
                }
            }

            // Select Baud Box
            Box(modifier = Modifier.width(110.dp)) {
                Button(
                    onClick = { showBaudDropdown = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onBackground),
                    border = ButtonDefaults.outlinedButtonBorder.copy(brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("$currentBaud BAUD", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                DropdownMenu(
                    expanded = showBaudDropdown,
                    onDismissRequest = { showBaudDropdown = false },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                ) {
                    baudRates.forEach { rate ->
                        DropdownMenuItem(
                            text = { Text("$rate", color = MaterialTheme.colorScheme.onSurface) },
                            onClick = {
                                viewModel.changeBaudRate(rate)
                                showBaudDropdown = false
                            }
                        )
                    }
                }
            }

            // Disconnect Button
            if (connectionState is UsbSerialManager.ConnectionState.Connected) {
                Button(
                    onClick = { viewModel.disconnectSerial() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFB4AB), contentColor = Color(0xFF381E72))
                ) {
                    Text("HALT", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Terminal Output Screen
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color(0xFF141218), shape = RoundedCornerShape(8.dp))
                .padding(10.dp)
        ) {
            if (serialLogs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Terminal idle. Connect to a device to read incoming telemetry logs.",
                        color = Color(0xFF938F99),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            } else {
                LazyColumn(
                    state = terminalListState,
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Text(
                            text = serialLogs,
                            color = Color(0xFFB3FFB3), // Matching console telemetry success green
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 15.sp
                        )
                    }
                    // Spacer at the very bottom to enable easy reading
                    item {
                        Spacer(modifier = Modifier.height(20.dp))
                    }
                }
            }
            
            // Floating action buttons for console control (Copy & Clear)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .background(Color(0x5549454F), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Copy button
                IconButton(
                    onClick = {
                        if (serialLogs.isNotEmpty()) {
                            clipboardManager.setText(AnnotatedString(serialLogs))
                            viewModel.showUiMessage("Serial logs copied to clipboard")
                        } else {
                            viewModel.showUiMessage("No logs to copy")
                        }
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = ContentCopyIcon,
                        contentDescription = "Copy Logs",
                        tint = Color(0xFFCAC4D0),
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Clear button
                IconButton(
                    onClick = { viewModel.clearSerialLogs() },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "Clear Logs",
                        tint = Color(0xFFCAC4D0),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Message Sender Input Box
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            var isFocused by remember { mutableStateOf(false) }
            BasicTextField(
                value = textToSend,
                onValueChange = { textToSend = it },
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onBackground),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .border(
                        width = 1.dp,
                        color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .background(MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(8.dp)),
                decorationBox = { innerTextField ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (textToSend.isEmpty()) {
                                Text(
                                    text = "Type command to send...",
                                    color = Color(0xFF938F99),
                                    fontSize = 13.sp,
                                    maxLines = 1
                                )
                            }
                            innerTextField()
                        }
                    }
                }
            )
            IconButton(
                onClick = {
                    if (textToSend.isNotBlank()) {
                        viewModel.sendSerialData(textToSend + "\n")
                        textToSend = ""
                        focusManager.clearFocus()
                    }
                },
                enabled = connectionState is UsbSerialManager.ConnectionState.Connected,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = Color(0xFF49454F),
                    disabledContentColor = Color(0xFF938F99)
                ),
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Send, 
                    contentDescription = "Send Command",
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

private val ContentCopyIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ContentCopy",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.White)) {
            moveTo(16f, 1f)
            lineTo(4f, 1f)
            curveTo(2.9f, 1f, 2f, 1.9f, 2f, 3f)
            verticalLineTo(17f)
            horizontalLineTo(4f)
            verticalLineTo(3f)
            horizontalLineTo(16f)
            verticalLineTo(1f)
            close()
            moveTo(19f, 5f)
            horizontalLineTo(8f)
            curveTo(6.9f, 5f, 6f, 5.9f, 6f, 7f)
            verticalLineTo(21f)
            curveTo(6f, 22.1f, 6.9f, 23f, 8f, 23f)
            horizontalLineTo(19f)
            curveTo(20.1f, 23f, 21f, 22.1f, 21f, 21f)
            verticalLineTo(7f)
            curveTo(21f, 5.9f, 20.1f, 5f, 19f, 5f)
            close()
            moveTo(19f, 21f)
            horizontalLineTo(8f)
            verticalLineTo(7f)
            horizontalLineTo(19f)
            verticalLineTo(21f)
            close()
        }
    }.build()
}
