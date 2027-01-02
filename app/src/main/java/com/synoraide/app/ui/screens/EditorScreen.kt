package com.synoraide.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.synoraide.app.ui.editor.ArduinoSyntaxHighlighter
import com.synoraide.app.ui.viewmodel.ConsoleLine
import com.synoraide.app.ui.viewmodel.ConsoleLineType
import com.synoraide.app.ui.viewmodel.IdeViewModel
import kotlinx.coroutines.launch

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

@Composable
fun EditorScreen(
    viewModel: IdeViewModel,
    modifier: Modifier = Modifier
) {
    val activeSketch by viewModel.activeSketch.collectAsStateWithLifecycle()
    val code by viewModel.activeCode.collectAsStateWithLifecycle()
    val isCompiling by viewModel.isCompiling.collectAsStateWithLifecycle()
    val isUploading by viewModel.isUploading.collectAsStateWithLifecycle()
    val uploadProgress by viewModel.uploadProgress.collectAsStateWithLifecycle()
    val uploadStatusText by viewModel.uploadStatusText.collectAsStateWithLifecycle()
    val consoleOutput by viewModel.consoleOutput.collectAsStateWithLifecycle()
    val fontSize by viewModel.editorFontSize.collectAsStateWithLifecycle()
    val boardName by viewModel.boardName.collectAsStateWithLifecycle()
    val fqbn by viewModel.boardFqbn.collectAsStateWithLifecycle()

    val missingLibraryDialog by viewModel.missingLibraryDialog.collectAsStateWithLifecycle()
    val missingBoardPackageDialog by viewModel.missingBoardPackageDialog.collectAsStateWithLifecycle()
    val installingBoardFqbn by viewModel.installingBoardFqbn.collectAsStateWithLifecycle()
    val installingProgress by viewModel.installingProgress.collectAsStateWithLifecycle()
    val installingStatusText by viewModel.installingStatusText.collectAsStateWithLifecycle()

    // Unsaved and secondary file states
    val isUnsaved by viewModel.isUnsaved.collectAsStateWithLifecycle()
    val savingStatus by viewModel.savingStatus.collectAsStateWithLifecycle()
    val lastSavedTime by viewModel.lastSavedTime.collectAsStateWithLifecycle()
    val sketchFiles: List<java.io.File> by viewModel.sketchFiles.collectAsStateWithLifecycle()
    val activeEditingFile: java.io.File? by viewModel.activeEditingFile.collectAsStateWithLifecycle()
    val backups: List<java.io.File> by viewModel.activeSketchBackups.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var showAddFileDialog by remember { mutableStateOf(false) }
    var addFileName by remember { mutableStateOf("") }

    var showSaveAsDialog by remember { mutableStateOf(false) }
    var saveAsName by remember { mutableStateOf("") }

    var showDuplicateDialog by remember { mutableStateOf(false) }
    var duplicateSuffix by remember { mutableStateOf("_copy") }

    var showBackupsDialog by remember { mutableStateOf(false) }
    var isMenuExpanded by remember { mutableStateOf(false) }

    // File Picker for ZIP imports
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        uri?.let {
            val contentResolver = context.contentResolver
            val cursor = contentResolver.query(it, null, null, null, null)
            val nameIndex = cursor?.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            cursor?.moveToFirst()
            val fileName = if (nameIndex != null && nameIndex >= 0) cursor.getString(nameIndex) else "imported.zip"
            cursor?.close()
            viewModel.importSketch(it, fileName)
        }
    }

    // Console starts collapsed every time the app opens; it opens on compile/upload or when tapped.
    var isConsoleExpanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val consoleListState = rememberLazyListState()

    // Scroll to latest console line automatically
    LaunchedEffect(consoleOutput.size) {
        if (consoleOutput.isNotEmpty()) {
            consoleListState.animateScrollToItem(consoleOutput.size - 1)
        }
    }

    // Bind scroll position and cursor position from session
    val scrollState = rememberScrollState(initial = viewModel.scrollPosition.value)

    LaunchedEffect(scrollState.value) {
        viewModel.updateScrollPosition(scrollState.value)
    }

    // Local TextFieldValue to track selection/cursor in the text area
    var textFieldValue by remember {
        mutableStateOf(
            androidx.compose.ui.text.input.TextFieldValue(
                text = code,
                selection = androidx.compose.ui.text.TextRange(viewModel.cursorIndex.value)
            )
        )
    }

    // Keep textFieldValue text and selection in sync when the sketch code changes from ViewModel
    LaunchedEffect(code) {
        if (textFieldValue.text != code) {
            textFieldValue = textFieldValue.copy(
                text = code,
                selection = androidx.compose.ui.text.TextRange(minOf(code.length, viewModel.cursorIndex.value))
            )
        }
    }

    // Trigger scroll restoration, file loading, and backups on sketch switch or start
    LaunchedEffect(activeSketch?.id) {
        scrollState.scrollTo(viewModel.scrollPosition.value)
        viewModel.refreshSketchFiles()
        viewModel.refreshBackups()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Toolbar for file action buttons
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RectangleShape,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Sketch Info & Selected Board with Geometric Badge & Unsaved Indicator
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = activeEditingFile?.name ?: (activeSketch?.let { "${it.name}.ino" } ?: "No sketch active"),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 14.sp
                            )
                            if (isUnsaved) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(Color(0xFFE2B93B), shape = androidx.compose.foundation.shape.CircleShape)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Unsaved",
                                    color = Color(0xFFE2B93B),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            } else {
                                Spacer(modifier = Modifier.width(6.dp))
                                val timeText = lastSavedTime?.let {
                                    val timeStr = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(it))
                                    "Saved at $timeStr"
                                } ?: "Saved"
                                Text(
                                    text = timeText,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Normal
                                )
                            }
                        }
                        Text(
                            text = "$boardName ($fqbn)".uppercase(),
                            color = Color(0xFF938F99),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            letterSpacing = (-0.5).sp
                        )
                    }
                }

                // Compile, Upload & Save options dropdown
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { 
                            isConsoleExpanded = true
                            viewModel.compileActiveSketch() 
                        },
                        enabled = !isCompiling && !isUploading,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                    ) {
                        if (isCompiling) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                        } else {
                            Icon(Icons.Outlined.Check, contentDescription = "Verify (Compile)", modifier = Modifier.size(20.dp))
                        }
                    }
                    if (isUploading) {
                        IconButton(
                            onClick = { 
                                viewModel.cancelUploadActiveSketch() 
                            },
                            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel Upload", modifier = Modifier.size(20.dp))
                        }
                    } else {
                        IconButton(
                            onClick = { 
                                isConsoleExpanded = true
                                viewModel.uploadActiveSketch() 
                            },
                            enabled = !isCompiling,
                            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Upload to Board", modifier = Modifier.size(20.dp))
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { isMenuExpanded = true },
                            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Sketch Options", modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(
                            expanded = isMenuExpanded,
                            onDismissRequest = { isMenuExpanded = false }
                        ) {
                            Text(
                                text = "BOARD",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp)
                            )
                            DropdownMenuItem(
                                text = { Text("Select Board") },
                                onClick = {
                                    isMenuExpanded = false
                                    viewModel.changeActiveTab(com.synoraide.app.IdeTab.BOARDS)
                                },
                                leadingIcon = { Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                            Divider()
                            Text(
                                text = "LIBRARY",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp)
                            )
                            DropdownMenuItem(
                                text = { Text("Manage Libraries") },
                                onClick = {
                                    isMenuExpanded = false
                                    viewModel.changeActiveTab(com.synoraide.app.IdeTab.LIBRARIES)
                                },
                                leadingIcon = { Icon(Icons.Filled.List, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                            Divider()
                            DropdownMenuItem(
                                text = { Text("Save File") },
                                onClick = {
                                    isMenuExpanded = false
                                    viewModel.saveCurrentSketch()
                                },
                                leadingIcon = { Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                            DropdownMenuItem(
                                text = { Text("Save As...") },
                                onClick = {
                                    isMenuExpanded = false
                                    saveAsName = activeSketch?.name ?: ""
                                    showSaveAsDialog = true
                                },
                                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                            DropdownMenuItem(
                                text = { Text("Save All") },
                                onClick = {
                                    isMenuExpanded = false
                                    viewModel.saveAllSketches()
                                },
                                leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                            Divider()
                            DropdownMenuItem(
                                text = { Text("Duplicate Sketch...") },
                                onClick = {
                                    isMenuExpanded = false
                                    duplicateSuffix = "_copy"
                                    showDuplicateDialog = true
                                },
                                leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                            DropdownMenuItem(
                                text = { Text("Export Sketch (.zip)") },
                                onClick = {
                                    isMenuExpanded = false
                                    activeSketch?.let { viewModel.exportSketch(it) }
                                },
                                leadingIcon = { Icon(Icons.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                            DropdownMenuItem(
                                text = { Text("Import Sketch (.zip)") },
                                onClick = {
                                    isMenuExpanded = false
                                    filePickerLauncher.launch("application/zip")
                                },
                                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                            Divider()
                            DropdownMenuItem(
                                text = { Text("Manage Backups...") },
                                onClick = {
                                    isMenuExpanded = false
                                    viewModel.refreshBackups()
                                    showBackupsDialog = true
                                },
                                leadingIcon = { Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                        }
                    }
                }
            }
        }
        Divider(color = MaterialTheme.colorScheme.outline, thickness = 1.dp)

        // Multi-file tab bar
        if (sketchFiles.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                sketchFiles.forEach { file ->
                    val isActive = file == activeEditingFile
                    FilterChip(
                        selected = isActive,
                        onClick = { viewModel.selectEditingFile(file) },
                        label = { Text(file.name, fontSize = 12.sp, fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal) },
                        trailingIcon = {
                            if (file.name != "${activeSketch?.name}.ino") {
                                IconButton(
                                    onClick = { viewModel.deleteSecondaryFile(file) },
                                    modifier = Modifier.size(16.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Delete,
                                        contentDescription = "Delete File",
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        },
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
                
                IconButton(
                    onClick = { 
                        addFileName = ""
                        showAddFileDialog = true 
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add File",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), thickness = 1.dp)
        }

        // Editor Workspace (Sidebar numbers + Monospace Text Field)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
            ) {
                // Line Numbers
                val lines = code.lines()
                val lineNumbers = (1..maxOf(1, lines.size)).joinToString("\n") { it.toString() }
                Text(
                    text = lineNumbers,
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSize.sp,
                        color = Color(0xFF938F99),
                        lineHeight = (fontSize * 1.35).sp,
                        textAlign = TextAlign.End
                    ),
                    modifier = Modifier
                        .width(42.dp)
                        .background(MaterialTheme.colorScheme.background)
                        .padding(top = 10.dp, end = 10.dp)
                )

                // Thin visual vertical divider line
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(1.dp)
                        .background(MaterialTheme.colorScheme.outline)
                )

                // Main basic text input area (uses visual transformation for highlighting)
                BasicTextField(
                    value = textFieldValue,
                    onValueChange = { newValue ->
                        textFieldValue = newValue
                        viewModel.updateCodeAndCursor(newValue.text, newValue.selection.start)
                    },
                    enabled = !isUploading && !isCompiling,
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSize.sp,
                        color = if (isUploading || isCompiling) MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onBackground,
                        lineHeight = (fontSize * 1.35).sp
                    ),
                    visualTransformation = ArduinoSyntaxHighlighter(),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
                )
            }

            // Elegant, polished overlay visual progress indicator when uploading
            if (isUploading) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(16.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    tonalElevation = 8.dp,
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = uploadStatusText.ifBlank { "Uploading sketch..." },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${(uploadProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { uploadProgress },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = { viewModel.cancelUploadActiveSketch() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier.align(Alignment.End),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Cancel Icon",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cancel Upload", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Pinned Bottom Output Console Panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Header row
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RectangleShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "CONSOLE",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF938F99),
                        fontSize = 11.sp,
                        letterSpacing = 1.sp
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val fullText = consoleOutput.joinToString("\n") { it.text }
                                clipboardManager.setText(AnnotatedString(fullText))
                                viewModel.showUiMessage("Console copied to clipboard")
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = ContentCopyIcon,
                                contentDescription = "Copy Console",
                                tint = Color(0xFF938F99),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = { viewModel.clearConsole() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = "Clear Console",
                                tint = Color(0xFF938F99),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        TextButton(
                            onClick = { isConsoleExpanded = !isConsoleExpanded },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text(
                                text = if (isConsoleExpanded) "COLLAPSE" else "EXPAND",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            Divider(color = MaterialTheme.colorScheme.outline, thickness = 1.dp)

            // Realtime build & CLI log stream
            AnimatedVisibility(visible = isConsoleExpanded) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .background(Color(0xFF141218))
                ) {
                    if (consoleOutput.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Build logs and CLI outputs will be printed here.",
                                color = Color(0xFF938F99),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    } else {
                        LazyColumn(
                            state = consoleListState,
                            contentPadding = PaddingValues(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(consoleOutput) { line ->
                                val color = when (line.type) {
                                    ConsoleLineType.ERROR -> Color(0xFFFFB4AB) // Coral Error
                                    ConsoleLineType.WARNING -> Color(0xFFFFEB3B) // Yellow Warning
                                    ConsoleLineType.SUCCESS -> Color(0xFFB3FFB3) // Soft Green Success
                                    ConsoleLineType.INFO -> Color(0xFF938F99) // Muted Slate Info
                                }
                                Text(
                                    text = line.text,
                                    color = color,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 15.sp,
                                    modifier = Modifier.padding(vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Missing Library Dialog
    missingLibraryDialog?.let { dialogState ->
        var isInstalling by remember { mutableStateOf(false) }
        var installProgress by remember { mutableStateOf(0f) }
        var installStatus by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { 
                if (!isInstalling) viewModel.dismissMissingLibraryDialog() 
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Warning",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Missing Library")
                }
            },
            text = {
                Column {
                    Text(
                        text = "The include directive #include <${dialogState.headerName}> requires a library that is not currently installed.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Library: ${dialogState.libraryName}",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = "This library is required by the sketch.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    
                    if (isInstalling) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = installStatus.ifBlank { "Installing..." },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = installProgress,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                if (dialogState.matchedLibrary != null) {
                    Button(
                        enabled = !isInstalling,
                        onClick = {
                            isInstalling = true
                            scope.launch {
                                try {
                                    viewModel.installLibraryWithDependenciesProgress(dialogState.matchedLibrary) { progress, status ->
                                        installProgress = progress
                                        installStatus = status
                                    }
                                    isInstalling = false
                                    viewModel.dismissMissingLibraryDialog()
                                    viewModel.compileActiveSketch() // Retry compile automatically!
                                } catch (e: Exception) {
                                    installStatus = "Error: ${e.message ?: "Failed to install."}"
                                    isInstalling = false
                                }
                            }
                        }
                    ) {
                        Text("Install Library")
                    }
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        enabled = !isInstalling,
                        onClick = {
                            viewModel.dismissMissingLibraryDialog()
                            viewModel.setLibrarySearchQuery(dialogState.libraryName)
                            viewModel.changeActiveTab(com.synoraide.app.IdeTab.LIBRARIES)
                        }
                    ) {
                        Text("Search Library")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        enabled = !isInstalling,
                        onClick = { viewModel.dismissMissingLibraryDialog() }
                    ) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    // Missing Board Package Dialog
    missingBoardPackageDialog?.let { dialogState ->
        var isInstalling by remember { mutableStateOf(false) }
        var installProgress by remember { mutableStateOf(0f) }
        var installStatus by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { 
                if (!isInstalling) viewModel.dismissMissingBoardPackageDialog() 
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Warning",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "${dialogState.packageName} Board Package Required")
                }
            },
            text = {
                Column {
                    Text(
                        text = "This sketch requires the ${dialogState.packageName} Board Package.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Install now?",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    
                    if (isInstalling) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = installStatus.ifBlank { "Installing board core package..." },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = installProgress,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                if (dialogState.matchedBoard != null) {
                    Button(
                        enabled = !isInstalling,
                        onClick = {
                            isInstalling = true
                            scope.launch {
                                viewModel.installBoardSimulated(dialogState.matchedBoard)
                                // We can poll the progress
                                while (viewModel.installingBoardFqbn.value != null) {
                                    installProgress = viewModel.installingProgress.value
                                    installStatus = viewModel.installingStatusText.value
                                    kotlinx.coroutines.delay(100)
                                }
                                isInstalling = false
                                viewModel.dismissMissingBoardPackageDialog()
                                viewModel.compileActiveSketch() // Retry compile automatically!
                            }
                        }
                    ) {
                        Text("Install Board Package")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isInstalling,
                    onClick = { viewModel.dismissMissingBoardPackageDialog() }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // 1. Add Secondary File Dialog
    if (showAddFileDialog) {
        AlertDialog(
            onDismissRequest = { showAddFileDialog = false },
            title = { Text("Add File to Sketch") },
            text = {
                Column {
                    Text("Enter secondary file name (e.g. config.h, helper.cpp):", style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = addFileName,
                        onValueChange = { addFileName = it },
                        placeholder = { Text("helper.h") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (addFileName.isNotBlank()) {
                            viewModel.createSecondaryFile(addFileName)
                        }
                        showAddFileDialog = false
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddFileDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // 2. Save As Dialog
    if (showSaveAsDialog) {
        AlertDialog(
            onDismissRequest = { showSaveAsDialog = false },
            title = { Text("Save Sketch As") },
            text = {
                Column {
                    Text("Enter new sketch name:", style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = saveAsName,
                        onValueChange = { saveAsName = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (saveAsName.isNotBlank()) {
                            viewModel.saveSketchAs(saveAsName)
                        }
                        showSaveAsDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveAsDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // 3. Duplicate Sketch Dialog
    if (showDuplicateDialog) {
        AlertDialog(
            onDismissRequest = { showDuplicateDialog = false },
            title = { Text("Duplicate Sketch") },
            text = {
                Column {
                    Text("Enter suffix for the duplicate sketch:", style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = duplicateSuffix,
                        onValueChange = { duplicateSuffix = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        activeSketch?.let {
                            viewModel.duplicateSketch(it, duplicateSuffix)
                        }
                        showDuplicateDialog = false
                    }
                ) {
                    Text("Duplicate")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDuplicateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // 4. Backups Manager Dialog
    if (showBackupsDialog) {
        AlertDialog(
            onDismissRequest = { showBackupsDialog = false },
            title = { Text("Manage Backups") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Active Sketch Backups", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = { viewModel.triggerBackup() }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Backup Now", fontSize = 12.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    if (backups.isEmpty()) {
                        Text("No backups found for this sketch yet.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 16.dp))
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp)
                        ) {
                            items(backups) { file ->
                                val dateStr = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(file.lastModified()))
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(file.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            Text(dateStr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        TextButton(
                                            onClick = {
                                                viewModel.restoreBackupFile(file)
                                                showBackupsDialog = false
                                            }
                                        ) {
                                            Text("Restore")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBackupsDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}
