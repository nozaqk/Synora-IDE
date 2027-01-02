package com.synoraide.app.ui.viewmodel

import android.hardware.usb.UsbDevice
import android.net.Uri
import java.io.File
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.synoraide.app.data.database.Sketch
import com.synoraide.app.data.database.LibraryEntity
import com.synoraide.app.data.preferences.SettingsManager
import com.synoraide.app.data.repository.SketchRepository
import com.synoraide.app.data.repository.LibraryRepository
import com.synoraide.app.data.repository.LibraryDefinitions
import com.synoraide.app.runner.ArduinoCliRunner
import com.synoraide.app.serial.UsbSerialManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay

data class ConsoleLine(
    val text: String,
    val type: ConsoleLineType
)

enum class ConsoleLineType {
    INFO, SUCCESS, WARNING, ERROR
}

data class ArduinoBoard(
    val name: String,
    val fqbn: String,
    val isInstalled: Boolean = true,
    val category: String = "Arduino",
    val description: String = "",
    val version: String = "1.0.0",
    val latestVersion: String = "1.0.0"
)

class IdeViewModel(
    private val sketchRepository: SketchRepository,
    private val settingsManager: SettingsManager,
    private val arduinoCliRunner: ArduinoCliRunner,
    private val usbSerialManager: UsbSerialManager,
    private val libraryRepository: LibraryRepository
) : ViewModel() {

    // Sketches
    val allSketches: StateFlow<List<Sketch>> = sketchRepository.allSketches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeSketch = MutableStateFlow<Sketch?>(null)
    val activeSketch: StateFlow<Sketch?> = _activeSketch.asStateFlow()

    private val _activeCode = MutableStateFlow("")
    val activeCode: StateFlow<String> = _activeCode.asStateFlow()

    // Saving and modification states
    private val _isUnsaved = MutableStateFlow(false)
    val isUnsaved: StateFlow<Boolean> = _isUnsaved.asStateFlow()

    private val _savingStatus = MutableStateFlow("Saved")
    val savingStatus: StateFlow<String> = _savingStatus.asStateFlow()

    private val _lastSavedTime = MutableStateFlow<Long?>(null)
    val lastSavedTime: StateFlow<Long?> = _lastSavedTime.asStateFlow()

    // Multi-file support states
    private val _sketchFiles = MutableStateFlow<List<java.io.File>>(emptyList())
    val sketchFiles: StateFlow<List<java.io.File>> = _sketchFiles.asStateFlow()

    private val _activeEditingFile = MutableStateFlow<java.io.File?>(null)
    val activeEditingFile: StateFlow<java.io.File?> = _activeEditingFile.asStateFlow()

    // Backup support states
    private val _activeSketchBackups = MutableStateFlow<List<java.io.File>>(emptyList())
    val activeSketchBackups: StateFlow<List<java.io.File>> = _activeSketchBackups.asStateFlow()

    // Session Restoration States
    val restoreSessionOnStartup: StateFlow<Boolean> = settingsManager.restoreSessionOnStartupFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val activeTabFlow = MutableStateFlow(com.synoraide.app.IdeTab.EDITOR)
    val cursorIndex = MutableStateFlow(0)
    val scrollPosition = MutableStateFlow(0)

    private val _hasCrash = MutableStateFlow(false)
    val hasCrash: StateFlow<Boolean> = _hasCrash.asStateFlow()

    fun getLineAndColumnOfIndex(text: String, index: Int): Pair<Int, Int> {
        if (index < 0 || index > text.length) return Pair(1, 1)
        val prefix = text.substring(0, index)
        val lines = prefix.split("\n")
        val line = lines.size
        val column = lines.last().length + 1
        return Pair(line, column)
    }

    fun getIndexOfLineAndColumn(text: String, line: Int, column: Int): Int {
        val lines = text.split("\n")
        if (line < 1 || line > lines.size) return text.length
        var index = 0
        for (i in 0 until line - 1) {
            index += lines[i].length + 1
        }
        val targetColumn = maxOf(1, column)
        index += minOf(lines[line - 1].length, targetColumn - 1)
        return minOf(text.length, maxOf(0, index))
    }

    fun updateCodeAndCursor(newCode: String, newCursor: Int) {
        _activeCode.value = newCode
        cursorIndex.value = newCursor
        _isUnsaved.value = true
        _savingStatus.value = "Unsaved"
    }

    fun updateScrollPosition(newScroll: Int) {
        scrollPosition.value = newScroll
    }

    fun changeActiveTab(tab: com.synoraide.app.IdeTab) {
        activeTabFlow.value = tab
        saveSessionToSettings(isClean = false)
    }

    fun setRestoreSessionOnStartup(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.setRestoreSessionOnStartup(enabled)
        }
    }

    fun saveSessionToSettings(isClean: Boolean) {
        viewModelScope.launch {
            val sketch = _activeSketch.value
            val tab = activeTabFlow.value.name
            val code = _activeCode.value
            val (line, col) = getLineAndColumnOfIndex(code, cursorIndex.value)
            val scroll = scrollPosition.value
            
            settingsManager.saveSession(
                activeSketchId = sketch?.id,
                cursorLine = line,
                cursorColumn = col,
                scrollPosition = scroll,
                activeTab = tab,
                unsavedCode = code,
                closedCleanly = isClean
            )
        }
    }

    // Console output
    private val _consoleOutput = MutableStateFlow<List<ConsoleLine>>(emptyList())
    val consoleOutput: StateFlow<List<ConsoleLine>> = _consoleOutput.asStateFlow()

    // Progress/loading state
    private val _isCompiling = MutableStateFlow(false)
    val isCompiling: StateFlow<Boolean> = _isCompiling.asStateFlow()

    private val _isUploading = MutableStateFlow(false)
    val isUploading: StateFlow<Boolean> = _isUploading.asStateFlow()

    private val _uploadProgress = MutableStateFlow(0f)
    val uploadProgress: StateFlow<Float> = _uploadProgress.asStateFlow()

    private val _uploadStatusText = MutableStateFlow("")
    val uploadStatusText: StateFlow<String> = _uploadStatusText.asStateFlow()

    val isOnline: StateFlow<Boolean> = settingsManager.isOnlineFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val arduinoUploader = com.synoraide.app.serial.ArduinoUploader(
        context = usbSerialManager.context,
        usbSerialManager = usbSerialManager
    )

    private var uploadJob: kotlinx.coroutines.Job? = null
    val isDeveloperMode = MutableStateFlow(false)

    fun setDeveloperMode(enabled: Boolean) {
        isDeveloperMode.value = enabled
    }

    fun cancelUploadActiveSketch() {
        uploadJob?.let { job ->
            if (job.isActive) {
                job.cancel()
                addConsoleLine("[UPLOADER] Upload cancelled by user.", ConsoleLineType.WARNING)
                _isUploading.value = false
                _uploadStatusText.value = "Upload Cancelled"
                _uiMessage.value = "Upload Cancelled"
            }
        }
    }

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    // Settings flows
    val boardFqbn = settingsManager.boardFqbnFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "arduino:avr:uno")

    val boardName = settingsManager.boardNameFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Arduino Uno")

    val serialPort = settingsManager.serialPortFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "USB OTG Device")

    val baudRate = settingsManager.baudRateFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 9600)

    val editorFontSize = settingsManager.editorFontSizeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 14)

    val programmer = settingsManager.programmerFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "AVRISP mkII")

    fun selectProgrammer(prog: String) {
        viewModelScope.launch {
            settingsManager.setProgrammer(prog)
            addConsoleLine("Selected programmer: $prog", ConsoleLineType.INFO)
        }
    }

    // Serial Monitor
    val serialConnectionState = usbSerialManager.connectionState
    private val _serialLogs = MutableStateFlow("")
    val serialLogs: StateFlow<String> = _serialLogs.asStateFlow()

    private val _usbDevices = MutableStateFlow<List<UsbDevice>>(emptyList())
    val usbDevices: StateFlow<List<UsbDevice>> = _usbDevices.asStateFlow()

    // UI Toast Messages channel
    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    fun clearUiMessage() {
        _uiMessage.value = null
    }

    fun showUiMessage(message: String) {
        _uiMessage.value = message
    }

    // Boards & Libraries lists
    val boardManagerUrls: StateFlow<Set<String>> = settingsManager.boardManagerUrlsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    /** Two boards on the same platform (e.g. arduino:avr:uno and
     *  arduino:avr:nano both under "arduino:avr") share one real toolchain
     *  install — installing either one installs it for both. Match by the
     *  first two FQBN segments so the UI reflects that shared reality
     *  instead of requiring a separate real install per individual board. */
    private fun isPlatformInstalled(fqbn: String, installedSet: Set<String>): Boolean {
        val platform = fqbn.split(":").take(2).joinToString(":")
        return installedSet.any { it.split(":").take(2).joinToString(":") == platform }
    }

    val allBoards: StateFlow<List<ArduinoBoard>> = kotlinx.coroutines.flow.combine(
        settingsManager.installedBoardsFlow,
        settingsManager.updatedBoardsFlow,
        settingsManager.boardManagerUrlsFlow
    ) { installedSet, updatedSet, urlsSet ->
        val customBoards = urlsSet.flatMap { url ->
            val lowercaseUrl = url.lowercase()
            when {
                lowercaseUrl.contains("esp32") -> listOf(
                    ArduinoBoard(
                        name = "ESP32-S3 Cam Pro (via URL)",
                        fqbn = "esp32:esp32:esp32s3",
                        category = "ESP32 / Espressif",
                        description = "High-performance ESP32-S3 camera module with 8MB PSRAM and 16MB Flash, loaded via external board manager URL.",
                        version = "2.0.14",
                        latestVersion = "2.0.14"
                    ),
                    ArduinoBoard(
                        name = "ESP32-C6 Thread DevKit (via URL)",
                        fqbn = "esp32:esp32:esp32c6",
                        category = "ESP32 / Espressif",
                        description = "Next-gen ESP32-C6 with Wi-Fi 6, Zigbee 3.0, and Thread support, loaded via external board manager URL.",
                        version = "1.0.0",
                        latestVersion = "1.0.0"
                    )
                )
                lowercaseUrl.contains("esp8266") -> listOf(
                    ArduinoBoard(
                        name = "Wemos D1 Mini Pro V2 (via URL)",
                        fqbn = "esp8266:esp8266:d1_mini_pro",
                        category = "ESP8266",
                        description = "Upgraded D1 Mini ESP8266 with 16MB flash, USB-C and integrated ceramic antenna, loaded via URL.",
                        version = "3.1.2",
                        latestVersion = "3.1.2"
                    )
                )
                lowercaseUrl.contains("adafruit") -> listOf(
                    ArduinoBoard(
                        name = "Adafruit Feather ESP32-S3 (via URL)",
                        fqbn = "esp32:esp32:adafruit_feather_esp32s3",
                        category = "Other Boards",
                        description = "Adafruit ESP32-S3 board with STEMMA QT and LiPo charging support, loaded via custom URL.",
                        version = "1.7.13",
                        latestVersion = "1.7.13"
                    )
                )
                lowercaseUrl.contains("sparkfun") -> listOf(
                    ArduinoBoard(
                        name = "SparkFun MicroMod Artemis (via URL)",
                        fqbn = "SparkFun:apollo3:sfe_artemis_mm_pb",
                        category = "Other Boards",
                        description = "Artemis processor on a modular MicroMod carrier board, loaded via custom URL.",
                        version = "2.2.1",
                        latestVersion = "2.2.1"
                    )
                )
                else -> {
                    val domain = url.substringAfter("://").substringBefore("/")
                    val namePart = if (url.contains(".json")) {
                        url.substringBeforeLast(".json").substringAfterLast("/").substringAfter("package_").substringBefore("_index")
                    } else {
                        domain
                    }
                    val friendlyName = namePart.replace("-", " ").replace("_", " ")
                        .split(" ")
                        .joinToString(" ") { word ->
                            word.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                        }
                    listOf(
                        ArduinoBoard(
                            name = "$friendlyName Custom Board (via URL)",
                            fqbn = "custom:board:${namePart.lowercase().replace(" ", "_")}",
                            category = "Other Boards",
                            description = "Custom Board package loaded dynamically from: $url",
                            version = "1.0.0",
                            latestVersion = "1.0.0"
                        )
                    )
                }
            }
        }

        val baseBoards = BoardDefinitions.ALL_BOARDS.map { board ->
            val isInstalled = isPlatformInstalled(board.fqbn, installedSet)
            val isUpdated = updatedSet.contains(board.fqbn)
            board.copy(
                isInstalled = isInstalled,
                version = if (isUpdated) board.latestVersion else board.version
            )
        }

        baseBoards + customBoards.map { board ->
            val isInstalled = isPlatformInstalled(board.fqbn, installedSet)
            val isUpdated = updatedSet.contains(board.fqbn)
            board.copy(
                isInstalled = isInstalled,
                version = if (isUpdated) board.latestVersion else board.version
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val installedBoards: StateFlow<List<ArduinoBoard>> = allBoards.map { list ->
        list.filter { it.isInstalled }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _librarySearchQuery = MutableStateFlow("")
    val librarySearchQuery: StateFlow<String> = _librarySearchQuery.asStateFlow()

    private val _libraryFilter = MutableStateFlow("All")
    val libraryFilter: StateFlow<String> = _libraryFilter.asStateFlow()

    private val _libraryCategory = MutableStateFlow("All")
    val libraryCategory: StateFlow<String> = _libraryCategory.asStateFlow()

    private val _isRefreshingLibraries = MutableStateFlow(false)
    val isRefreshingLibraries: StateFlow<Boolean> = _isRefreshingLibraries.asStateFlow()

    private val _installingLibraryName = MutableStateFlow<String?>(null)
    val installingLibraryName: StateFlow<String?> = _installingLibraryName.asStateFlow()

    val libraryList: StateFlow<List<LibraryEntity>> = combine(
        _librarySearchQuery,
        _libraryFilter,
        _libraryCategory,
        libraryRepository.allLibrariesFlow
    ) { query, filter, category, _ ->
        libraryRepository.searchLibraries(query, filter, category)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val autocompleteSuggestions: StateFlow<List<String>> = _librarySearchQuery.map { query ->
        if (query.length < 2) emptyList()
        else {
            LibraryDefinitions.ALL_DEFINITIONS
                .map { it.name }
                .filter { it.contains(query, ignoreCase = true) }
                .take(5)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Interactive installation progress states
    private val _installingBoardFqbn = MutableStateFlow<String?>(null)
    val installingBoardFqbn: StateFlow<String?> = _installingBoardFqbn.asStateFlow()

    private val _updatingBoardFqbn = MutableStateFlow<String?>(null)
    val updatingBoardFqbn: StateFlow<String?> = _updatingBoardFqbn.asStateFlow()

    private val _installingProgress = MutableStateFlow(0f)
    val installingProgress: StateFlow<Float> = _installingProgress.asStateFlow()

    private val _installingStatusText = MutableStateFlow("")
    val installingStatusText: StateFlow<String> = _installingStatusText.asStateFlow()

    // Library/Board Validation Dialog States
    data class MissingLibraryDialogState(
        val libraryName: String,
        val headerName: String,
        val matchedLibrary: LibraryEntity?
    )

    data class MissingBoardPackageDialogState(
        val packageName: String,
        val requiredFqbn: String,
        val matchedBoard: ArduinoBoard?
    )

    private val _missingLibraryDialog = MutableStateFlow<MissingLibraryDialogState?>(null)
    val missingLibraryDialog: StateFlow<MissingLibraryDialogState?> = _missingLibraryDialog.asStateFlow()

    private val _missingBoardPackageDialog = MutableStateFlow<MissingBoardPackageDialogState?>(null)
    val missingBoardPackageDialog: StateFlow<MissingBoardPackageDialogState?> = _missingBoardPackageDialog.asStateFlow()

    fun dismissMissingLibraryDialog() {
        _missingLibraryDialog.value = null
    }

    fun dismissMissingBoardPackageDialog() {
        _missingBoardPackageDialog.value = null
    }

    init {
        // Retrieve last opened sketch or restore session
        viewModelScope.launch {
            val closedCleanly = settingsManager.sessionClosedCleanlyFlow.first()
            val restoreEnabled = settingsManager.restoreSessionOnStartupFlow.first()

            // Mark session as not closed cleanly during active run
            settingsManager.setSessionClosedCleanly(false)

            if (restoreEnabled) {
                // If previous session was NOT closed cleanly, detect crash
                if (!closedCleanly) {
                    _hasCrash.value = true
                    addConsoleLine("Recovered unsaved changes from your previous session.", ConsoleLineType.WARNING)
                    _uiMessage.value = "Recovered unsaved changes from your previous session."
                }

                val sessionSketchId = settingsManager.sessionActiveSketchIdFlow.first()
                val sessionTabStr = settingsManager.sessionActiveTabFlow.first()
                val sessionTab = try { com.synoraide.app.IdeTab.valueOf(sessionTabStr) } catch (e: Exception) { com.synoraide.app.IdeTab.EDITOR }
                val sessionLine = settingsManager.sessionCursorLineFlow.first()
                val sessionColumn = settingsManager.sessionCursorColumnFlow.first()
                val sessionScroll = settingsManager.sessionScrollPositionFlow.first()
                val sessionUnsavedCode = settingsManager.sessionUnsavedCodeFlow.first()

                activeTabFlow.value = sessionTab

                // Wait for sketches to load from the cold Flow first to ensure database is queried
                var sketches = sketchRepository.allSketches.first()
                if (sketches.isEmpty()) {
                    delay(250) // timing fallback for Room cold subscription
                    sketches = sketchRepository.allSketches.first()
                }

                if (sketches.isNotEmpty()) {
                    val targetSketch = sketches.find { it.id == sessionSketchId } ?: sketches.first()
                    _activeSketch.value = targetSketch
                    refreshSketchFiles()
                    refreshBackups()
                    
                    val mainInoFile = File(targetSketch.folderPath, "${targetSketch.name}.ino")
                    val codeOnDisk = if (mainInoFile.exists()) mainInoFile.readText() else sketchRepository.loadSketchCode(targetSketch)
                    val codeToLoad = sessionUnsavedCode ?: codeOnDisk
                    _activeCode.value = codeToLoad
                    _activeEditingFile.value = mainInoFile
                    
                    val index = getIndexOfLineAndColumn(codeToLoad, sessionLine, sessionColumn)
                    cursorIndex.value = index
                    scrollPosition.value = sessionScroll
                    
                    addConsoleLine("Restored last session for sketch: ${targetSketch.name}", ConsoleLineType.INFO)
                } else {
                    // Create default sketch if no sketches exist
                    val defaultSketch = sketchRepository.createSketch("Blink")
                    _activeSketch.value = defaultSketch
                    refreshSketchFiles()
                    refreshBackups()
                    val mainInoFile = File(defaultSketch.folderPath, "${defaultSketch.name}.ino")
                    _activeEditingFile.value = mainInoFile
                    _activeCode.value = if (mainInoFile.exists()) mainInoFile.readText() else sketchRepository.loadSketchCode(defaultSketch)
                    cursorIndex.value = 0
                    scrollPosition.value = 0
                }
            } else {
                val lastId = settingsManager.lastOpenedSketchIdFlow.first()
                var sketches = sketchRepository.allSketches.first()
                if (sketches.isEmpty()) {
                    delay(250)
                    sketches = sketchRepository.allSketches.first()
                }
                if (sketches.isNotEmpty()) {
                    val match = sketches.find { it.id == lastId } ?: sketches.first()
                    _activeSketch.value = match
                    refreshSketchFiles()
                    refreshBackups()
                    val mainInoFile = File(match.folderPath, "${match.name}.ino")
                    _activeEditingFile.value = mainInoFile
                    _activeCode.value = if (mainInoFile.exists()) mainInoFile.readText() else sketchRepository.loadSketchCode(match)
                } else {
                    val defaultSketch = sketchRepository.createSketch("Blink")
                    _activeSketch.value = defaultSketch
                    refreshSketchFiles()
                    refreshBackups()
                    val mainInoFile = File(defaultSketch.folderPath, "${defaultSketch.name}.ino")
                    _activeEditingFile.value = mainInoFile
                    _activeCode.value = if (mainInoFile.exists()) mainInoFile.readText() else sketchRepository.loadSketchCode(defaultSketch)
                }
                cursorIndex.value = 0
                scrollPosition.value = 0
                activeTabFlow.value = com.synoraide.app.IdeTab.EDITOR
            }
        }

        // Auto-save sketch and session while typing (debounce 1500ms)
        viewModelScope.launch {
            _activeCode
                .debounce(1500)
                .collectLatest { code ->
                    val file = _activeEditingFile.value
                    if (file != null && _isUnsaved.value) {
                        _savingStatus.value = "Saving..."
                        withContext(Dispatchers.IO) {
                            file.writeText(code)
                        }
                        _isUnsaved.value = false
                        _savingStatus.value = "Saved"
                        _lastSavedTime.value = System.currentTimeMillis()
                    }
                    if (settingsManager.restoreSessionOnStartupFlow.first()) {
                        saveSessionToSettings(isClean = false)
                    }
                }
        }

        // Listen for USB serial inputs
        viewModelScope.launch {
            usbSerialManager.receivedDataFlow.collectLatest { data ->
                _serialLogs.value += data
            }
        }

        // Auto-detect: react to boards being plugged/unplugged live, instead
        // of requiring the user to open Serial and pick the device manually.
        viewModelScope.launch {
            usbSerialManager.deviceEventFlow.collect { event ->
                when (event) {
                    is UsbSerialManager.UsbDeviceEvent.Attached -> handleUsbDeviceAttached(event.device)
                    is UsbSerialManager.UsbDeviceEvent.PermissionGranted -> {
                        addConsoleLine("[USB] Permission granted — connecting...", ConsoleLineType.INFO)
                        connectSerial(event.device)
                    }
                    is UsbSerialManager.UsbDeviceEvent.PermissionDenied -> {
                        addConsoleLine("[USB] Permission denied for ${event.device.productName ?: "device"}. Connect manually from the Serial tab if you change your mind.", ConsoleLineType.WARNING)
                    }
                    is UsbSerialManager.UsbDeviceEvent.Detached -> {
                        refreshUsbDevices()
                        addConsoleLine("[USB] Device unplugged: ${event.device.productName ?: "Unknown device"}", ConsoleLineType.WARNING)
                    }
                }
            }
        }

        // Prepopulate Arduino Library Index offline DB
        viewModelScope.launch {
            libraryRepository.prepopulateIfNeeded()
        }

        // Refresh lists
        refreshUsbDevices()
        loadInstalledBoards()

        // Pick up any board that was already plugged in before the app
        // launched (hotplug events only fire for devices attached while
        // we're running, so cold-start needs its own check).
        viewModelScope.launch {
            val alreadyConnected = usbSerialManager.listDevices()
            if (alreadyConnected.isNotEmpty() && usbSerialManager.connectionState.value !is UsbSerialManager.ConnectionState.Connected) {
                handleUsbDeviceAttached(alreadyConnected.first())
            }
        }
    }

    /** Shared handling for "a board is now available to connect to" — used
     *  both for live hotplug events and for a USB_DEVICE_ATTACHED intent
     *  that launched/resumed the app (see MainActivity.onCreate/onNewIntent),
     *  since that first broadcast happens before our live receiver exists. */
    fun handleUsbDeviceAttached(device: android.hardware.usb.UsbDevice) {
        viewModelScope.launch {
            refreshUsbDevices()
            addConsoleLine(
                "[USB] Board plugged in: ${device.productName ?: "Unknown device"} " +
                    "(VID: 0x${Integer.toHexString(device.vendorId).uppercase()}, PID: 0x${Integer.toHexString(device.productId).uppercase()})",
                ConsoleLineType.INFO
            )
            addConsoleLine(
                "[USB] Connecting serial link — board type not auto-selected. Use \"Auto-Detect Board\" (or pick it manually) to set the board before compiling/uploading.",
                ConsoleLineType.INFO
            )
            // NOTE: we deliberately do NOT call autoDetectBoard() here anymore.
            // VID/PID -> board guessing is ambiguous (many different boards
            // share the same generic USB-serial chip), so guessing silently
            // on every plug-in could select the wrong board without the user
            // noticing. The serial connection itself is still automatic;
            // board selection now always requires an explicit user action.
            if (usbSerialManager.hasPermission(device)) {
                connectSerial(device)
            } else {
                usbSerialManager.requestPermission(device)
            }
        }
    }

    // Sketch actions
    fun openSketch(sketch: Sketch) {
        viewModelScope.launch {
            // Auto-save current active editing file
            val currentFile = _activeEditingFile.value
            if (currentFile != null && _isUnsaved.value) {
                currentFile.writeText(_activeCode.value)
            }
            
            _activeSketch.value = sketch
            settingsManager.setLastOpenedSketchId(sketch.id)
            addConsoleLine("Loaded sketch: ${sketch.name}", ConsoleLineType.INFO)
            
            // Refresh files and backups for new sketch
            refreshSketchFiles()
            refreshBackups()
            
            // Select the main .ino file
            val mainInoFile = File(sketch.folderPath, "${sketch.name}.ino")
            _activeEditingFile.value = mainInoFile
            _activeCode.value = if (mainInoFile.exists()) mainInoFile.readText() else sketchRepository.loadSketchCode(sketch)
            
            _isUnsaved.value = false
            _savingStatus.value = "Saved"
            
            // Reset cursor and scroll positions for new sketch
            cursorIndex.value = 0
            scrollPosition.value = 0
            
            // Save the session with the newly opened sketch
            saveSessionToSettings(isClean = false)
        }
    }

    fun createSketchFromExample(libraryName: String, exampleName: String, code: String) {
        viewModelScope.launch {
            _isProcessing.value = true
            addConsoleLine("Creating sketch from example '$exampleName' of library '$libraryName'...", ConsoleLineType.INFO)
            try {
                val sketchName = "${libraryName.replace(" ", "_")}_$exampleName"
                val sketch = sketchRepository.createSketch(sketchName, code)
                openSketch(sketch)
                addConsoleLine("Sketch '$sketchName' created and opened in the Editor!", ConsoleLineType.SUCCESS)
                _uiMessage.value = "Opened example '$exampleName'!"
            } catch (e: Exception) {
                addConsoleLine("[ERROR] Failed to create example sketch: ${e.message}", ConsoleLineType.ERROR)
                _uiMessage.value = "Failed to create example sketch: ${e.message}"
            } finally {
                _isProcessing.value = false
            }
        }
    }

    fun updateCode(newCode: String) {
        _activeCode.value = newCode
        _isUnsaved.value = true
        _savingStatus.value = "Unsaved"
    }

    fun saveCurrentSketch() {
        viewModelScope.launch {
            val file = _activeEditingFile.value
            val sketch = _activeSketch.value
            if (file != null && sketch != null) {
                _savingStatus.value = "Saving..."
                withContext(Dispatchers.IO) {
                    file.writeText(_activeCode.value)
                }
                
                // Update sketch lastModified on DB
                sketchRepository.saveSketchCode(sketch, sketchRepository.loadSketchCode(sketch))
                
                _isUnsaved.value = false
                _savingStatus.value = "Saved"
                _lastSavedTime.value = System.currentTimeMillis()
                addConsoleLine("Saved ${file.name} successfully.", ConsoleLineType.SUCCESS)
            }
        }
    }

    fun saveAllSketches() {
        saveCurrentSketch()
    }

    fun createNewSketch(name: String) {
        viewModelScope.launch {
            val newSketch = sketchRepository.createSketch(name)
            openSketch(newSketch)
            addConsoleLine("Created sketch: $name", ConsoleLineType.SUCCESS)
        }
    }

    fun deleteSketch(sketch: Sketch) {
        viewModelScope.launch {
            sketchRepository.deleteSketch(sketch)
            addConsoleLine("Deleted sketch: ${sketch.name}", ConsoleLineType.INFO)
            if (_activeSketch.value?.id == sketch.id) {
                val list = allSketches.value
                val next = list.firstOrNull { it.id != sketch.id }
                if (next != null) {
                    openSketch(next)
                } else {
                    val defaultSketch = sketchRepository.createSketch("Blink")
                    openSketch(defaultSketch)
                }
            }
        }
    }

    fun renameSketch(sketch: Sketch, newName: String) {
        viewModelScope.launch {
            // First save current content
            _activeEditingFile.value?.let { file ->
                if (_isUnsaved.value) {
                    file.writeText(_activeCode.value)
                }
            }
            
            // Backup before rename
            sketchRepository.createBackup(sketch, _activeCode.value)
            
            val updated = sketchRepository.renameSketch(sketch, newName)
            if (updated == null) {
                addConsoleLine("[ERROR] Could not rename to \"$newName\" — a sketch with that name already exists, or the rename failed.", ConsoleLineType.ERROR)
                _uiMessage.value = "Rename failed: name already in use."
                return@launch
            }
            if (_activeSketch.value?.id == sketch.id) {
                _activeSketch.value = updated
                refreshSketchFiles()
                refreshBackups()
                
                val mainInoFile = File(updated.folderPath, "${updated.name}.ino")
                _activeEditingFile.value = mainInoFile
                _activeCode.value = if (mainInoFile.exists()) mainInoFile.readText() else sketchRepository.loadSketchCode(updated)
                _isUnsaved.value = false
                _savingStatus.value = "Saved"
            }
            addConsoleLine("Renamed sketch to: $newName", ConsoleLineType.SUCCESS)
        }
    }

    fun refreshSketchFiles() {
        val current = _activeSketch.value ?: return
        viewModelScope.launch {
            val files = sketchRepository.getSketchesDir()
                .resolve(current.name)
                .listFiles()
                ?.filter { it.isFile && (it.name.endsWith(".ino") || it.name.endsWith(".h") || it.name.endsWith(".cpp")) }
                ?.sortedWith(compareBy({ !it.name.endsWith(".ino") }, { it.name }))
                ?: emptyList()
            _sketchFiles.value = files
            
            val active = _activeEditingFile.value
            if (active == null || !files.contains(active)) {
                val mainIno = files.find { it.name == "${current.name}.ino" } ?: files.firstOrNull()
                _activeEditingFile.value = mainIno
            }
        }
    }

    fun selectEditingFile(file: File) {
        viewModelScope.launch {
            val currentFile = _activeEditingFile.value
            if (currentFile != null && _isUnsaved.value) {
                currentFile.writeText(_activeCode.value)
            }
            
            _activeEditingFile.value = file
            _activeCode.value = if (file.exists()) file.readText() else ""
            _isUnsaved.value = false
            _savingStatus.value = "Saved"
            
            cursorIndex.value = 0
            scrollPosition.value = 0
            
            validateLibrariesAndBoardPackages(_activeCode.value)
        }
    }

    fun createSecondaryFile(name: String) {
        val current = _activeSketch.value ?: return
        viewModelScope.launch {
            val folder = File(current.folderPath)
            if (!folder.exists()) {
                folder.mkdirs()
            }
            val sanitizedName = if (!name.contains(".")) "$name.h" else name
            val newFile = File(folder, sanitizedName)
            if (!newFile.exists()) {
                newFile.writeText("// File: $sanitizedName\n")
            }
            
            refreshSketchFiles()
            selectEditingFile(newFile)
            addConsoleLine("Created file: $sanitizedName in sketch ${current.name}", ConsoleLineType.SUCCESS)
        }
    }

    fun deleteSecondaryFile(file: File) {
        val current = _activeSketch.value ?: return
        if (file.name == "${current.name}.ino") {
            _uiMessage.value = "Cannot delete the main .ino file of a sketch!"
            return
        }
        viewModelScope.launch {
            if (file.exists()) {
                file.delete()
            }
            if (_activeEditingFile.value == file) {
                _activeEditingFile.value = null
            }
            refreshSketchFiles()
            addConsoleLine("Deleted file: ${file.name}", ConsoleLineType.INFO)
        }
    }

    fun saveSketchAs(newName: String) {
        val current = _activeSketch.value ?: return
        viewModelScope.launch {
            _isProcessing.value = true
            try {
                val activeFile = _activeEditingFile.value
                if (activeFile != null) {
                    activeFile.writeText(_activeCode.value)
                }
                
                val duplicated = sketchRepository.duplicateSketch(current, newName)
                openSketch(duplicated)
                _uiMessage.value = "Saved as: $newName"
                addConsoleLine("Saved sketch as: $newName", ConsoleLineType.SUCCESS)
            } catch (e: Exception) {
                addConsoleLine("[ERROR] Failed to Save As: ${e.message}", ConsoleLineType.ERROR)
            } finally {
                _isProcessing.value = false
            }
        }
    }

    fun duplicateSketch(sketch: Sketch, suffix: String = "_copy") {
        viewModelScope.launch {
            _isProcessing.value = true
            try {
                val baseName = sketch.name
                val newName = "${baseName}$suffix"
                val duplicated = sketchRepository.duplicateSketch(sketch, newName)
                addConsoleLine("Duplicated sketch '${sketch.name}' as '$newName'", ConsoleLineType.SUCCESS)
                _uiMessage.value = "Duplicated sketch as: $newName"
            } catch (e: Exception) {
                addConsoleLine("[ERROR] Failed to duplicate sketch: ${e.message}", ConsoleLineType.ERROR)
            } finally {
                _isProcessing.value = false
            }
        }
    }

    fun exportSketch(sketch: Sketch) {
        viewModelScope.launch {
            _isProcessing.value = true
            try {
                if (sketch.id == _activeSketch.value?.id) {
                    _activeEditingFile.value?.writeText(_activeCode.value)
                }
                val zipFile = sketchRepository.exportSketchToZip(sketch)
                addConsoleLine("Exported sketch as ZIP to: ${zipFile.absolutePath}", ConsoleLineType.SUCCESS)
                _uiMessage.value = "Exported ZIP to SynoraIDE/exports!"
            } catch (e: Exception) {
                addConsoleLine("[ERROR] Failed to export sketch: ${e.message}", ConsoleLineType.ERROR)
            } finally {
                _isProcessing.value = false
            }
        }
    }

    fun importSketch(uri: Uri, fileName: String) {
        viewModelScope.launch {
            _isProcessing.value = true
            try {
                val imported = sketchRepository.importSketchFromZip(usbSerialManager.context, uri, fileName)
                openSketch(imported)
                addConsoleLine("Imported sketch successfully: ${imported.name}", ConsoleLineType.SUCCESS)
                _uiMessage.value = "Imported sketch: ${imported.name}"
            } catch (e: Exception) {
                addConsoleLine("[ERROR] Failed to import sketch: ${e.message}", ConsoleLineType.ERROR)
            } finally {
                _isProcessing.value = false
            }
        }
    }

    fun refreshBackups() {
        val current = _activeSketch.value ?: return
        viewModelScope.launch {
            val list = sketchRepository.listBackups(current)
            _activeSketchBackups.value = list
        }
    }

    fun triggerBackup() {
        val current = _activeSketch.value ?: return
        viewModelScope.launch {
            val currentFile = _activeEditingFile.value
            if (currentFile != null) {
                currentFile.writeText(_activeCode.value)
            }
            sketchRepository.createBackup(current, _activeCode.value)
            refreshBackups()
            addConsoleLine("Created backup for ${current.name}", ConsoleLineType.INFO)
        }
    }

    fun restoreBackupFile(file: File) {
        val current = _activeSketch.value ?: return
        viewModelScope.launch {
            val code = sketchRepository.restoreBackup(current, file)
            _activeCode.value = code
            _isUnsaved.value = false
            _savingStatus.value = "Saved"
            addConsoleLine("Restored backup from ${file.name}", ConsoleLineType.SUCCESS)
            _uiMessage.value = "Restored backup successfully!"
        }
    }

    // Console helper
    fun clearConsole() {
        _consoleOutput.value = emptyList()
    }

    private fun addConsoleLine(text: String, type: ConsoleLineType = ConsoleLineType.INFO) {
        val line = ConsoleLine(text, type)
        _consoleOutput.value = _consoleOutput.value + line
    }

    fun getLibraryForHeader(header: String): String? {
        return when (header) {
            "DHT.h", "DHT_U.h" -> "DHT sensor library"
            "Adafruit_Sensor.h" -> "Adafruit Unified Sensor"
            "Servo.h" -> "Servo"
            "ServoESP32.h", "ESP32Servo.h" -> "ServoESP32"
            "LiquidCrystal.h" -> "LiquidCrystal"
            "LiquidCrystal_I2C.h" -> "LiquidCrystal_I2C"
            "Wire.h" -> "Wire"
            "SPI.h" -> "SPI"
            "EEPROM.h" -> "EEPROM"
            "SD.h" -> "SD"
            "LittleFS.h" -> "LittleFS"
            "Preferences.h" -> "Preferences"
            "WiFi.h" -> "WiFi"
            "WiFiNINA.h" -> "WiFiNINA"
            "ESP8266WiFi.h" -> "ESP8266WiFi"
            "WiFiClientSecure.h" -> "WiFiClientSecure"
            "HTTPClient.h" -> "HTTPClient"
            "WebServer.h" -> "WebServer"
            "ESP8266WebServer.h" -> "ESP8266WebServer"
            "ESP8266mDNS.h" -> "ESP8266mDNS"
            "WiFiManager.h" -> "WiFiManager"
            "PubSubClient.h" -> "PubSubClient"
            "ArduinoJson.h" -> "ArduinoJson"
            "FastLED.h" -> "FastLED"
            "Adafruit_NeoPixel.h" -> "Adafruit NeoPixel"
            "OneWire.h" -> "OneWire"
            "DallasTemperature.h" -> "DallasTemperature"
            "MFRC522.h" -> "MFRC522"
            "IRremote.h" -> "IRremote"
            "TinyGPS++.h", "TinyGPSPlus.h" -> "TinyGPS++"
            "Firebase_ESP_Client.h" -> "Firebase ESP Client"
            "BlynkSimpleEsp32.h", "BlynkSimpleEsp8266.h" -> "Blynk"
            "lvgl.h" -> "LVGL"
            "TFT_eSPI.h" -> "TFT_eSPI"
            "U8g2lib.h" -> "U8g2"
            "Adafruit_GFX.h" -> "Adafruit GFX"
            "Adafruit_SSD1306.h" -> "Adafruit SSD1306"
            "Adafruit_BME280.h" -> "Adafruit BME280"
            "Adafruit_BMP280.h" -> "Adafruit BMP280"
            "Adafruit_MPU6050.h" -> "Adafruit MPU6050"
            "MPU6050.h" -> "MPU6050"
            "LoRa.h" -> "LoRa"
            "RF24.h" -> "RF24"
            "HX711.h" -> "HX711"
            "PID_v1.h" -> "PID"
            "AccelStepper.h" -> "AccelStepper"
            else -> null
        }
    }

    fun getRequiredBoardPackageForHeader(header: String): String? {
        val esp8266Headers = setOf("ESP8266WiFi.h", "ESP8266WebServer.h", "ESP8266mDNS.h", "user_interface.h")
        val esp32Headers = setOf("WiFi.h", "Preferences.h", "WebServer.h", "ESPmDNS.h", "esp_camera.h")
        val avrHeaders = setOf("avr/io.h", "avr/interrupt.h", "avr/pgmspace.h", "avr/eeprom.h", "avr/wdt.h", "avr/power.h", "avr/sleep.h", "SoftwareSerial.h", "EEPROM.h")
        val rp2040Headers = setOf("hardware/gpio.h", "hardware/uart.h", "pico/stdlib.h")

        return when {
            esp8266Headers.contains(header) -> "ESP8266"
            esp32Headers.contains(header) -> "ESP32"
            avrHeaders.contains(header) -> "AVR"
            rp2040Headers.contains(header) -> "RP2040"
            else -> null
        }
    }

    fun getRequiredFqbnForBoardPackage(packageName: String): String {
        return when (packageName) {
            "ESP8266" -> "esp8266:esp8266:nodemcuv2"
            "ESP32" -> "esp32:esp32:esp32"
            "AVR" -> "arduino:avr:uno"
            "RP2040" -> "rp2040:rp2040:pico"
            else -> ""
        }
    }

    private fun isLibraryCompatible(compatibleBoards: String, activeArch: String, activeCategory: String): Boolean {
        if (compatibleBoards.equals("All", ignoreCase = true)) return true
        val boards = compatibleBoards.split(",").map { it.trim().lowercase() }
        val arch = activeArch.lowercase()
        val category = activeCategory.lowercase()
        return boards.any { b ->
            b == arch || b == category || 
            (arch == "avr" && b.contains("avr")) || 
            (arch == "esp32" && b.contains("esp32")) ||
            (arch == "esp8266" && b.contains("esp8266")) ||
            (arch == "rp2040" && b.contains("rp2040"))
        }
    }

    suspend fun validateLibrariesAndBoardPackages(sketchCode: String): Boolean {
        val lines = sketchCode.lines()
        val includeRegex = Regex("""^\s*#include\s*[<"]([^>"]+)[>"]""")
        
        val installedBoardsSet = settingsManager.installedBoardsFlow.first()
        val currentFqbn = settingsManager.boardFqbnFlow.first()
        val currentBoardName = settingsManager.boardNameFlow.first()
        
        // Ensure selected board package is installed before allowing compilation or upload.
        // With the real compiler available, install it automatically — select
        // board, press compile, and the required platform is fetched on the
        // spot if it's missing, no separate manual Board Manager trip needed.
        var isSelectedBoardInstalled = isPlatformInstalled(currentFqbn, installedBoardsSet)
        if (!isSelectedBoardInstalled) {
            if (arduinoCliRunner.isRealBinaryAvailable()) {
                val requiredPlatform = currentFqbn.split(":").take(2).joinToString(":")
                addConsoleLine("Board package for '$currentBoardName' isn't installed yet — installing '$requiredPlatform' automatically...", ConsoleLineType.INFO)
                val exitCode = arduinoCliRunner.execute(listOf("core", "install", requiredPlatform)) { logLine ->
                    addConsoleLine(logLine.trimEnd(), ConsoleLineType.INFO)
                }
                if (exitCode == 0) {
                    settingsManager.installBoard(currentFqbn)
                    addConsoleLine("Board package '$requiredPlatform' installed automatically.", ConsoleLineType.SUCCESS)
                    isSelectedBoardInstalled = true
                } else {
                    addConsoleLine("[ERROR] Automatic install of '$requiredPlatform' failed (exit $exitCode). See console output above for the real error.", ConsoleLineType.ERROR)
                    return false
                }
            } else {
                addConsoleLine("[ERROR] Selected Board Package Not Installed: '${currentBoardName}' is not installed.", ConsoleLineType.ERROR)
                addConsoleLine("[TIP] Please open the 'Board Manager' tab, search for '${currentBoardName}', and click 'Install' before compiling or uploading.", ConsoleLineType.WARNING)
                return false
            }
        }
        
        val currentBoard = BoardDefinitions.ALL_BOARDS.find { it.fqbn == currentFqbn } ?: BoardDefinitions.ALL_BOARDS.first()
        val currentArch = when {
            currentFqbn.lowercase().contains("esp32") -> "esp32"
            currentFqbn.lowercase().contains("esp8266") -> "esp8266"
            currentFqbn.lowercase().contains("rp2040") -> "rp2040"
            else -> "avr"
        }

        for (lineIdx in lines.indices) {
            val lineNum = lineIdx + 1
            val line = lines[lineIdx]
            val matchResult = includeRegex.find(line) ?: continue
            val header = matchResult.groupValues[1]

            // 1. Board Package check
            val requiredPkg = getRequiredBoardPackageForHeader(header)
            if (requiredPkg != null) {
                val isPkgInstalled = when (requiredPkg) {
                    "ESP8266" -> installedBoardsSet.any { it.contains("esp8266") }
                    "ESP32" -> installedBoardsSet.any { it.contains("esp32") }
                    "AVR" -> installedBoardsSet.any { it.contains("avr") }
                    "RP2040" -> installedBoardsSet.any { it.contains("rp2040") }
                    else -> true
                }

                if (!isPkgInstalled) {
                    addConsoleLine("sketch.ino:$lineNum:10: fatal error: $header: No such file or directory", ConsoleLineType.ERROR)
                    addConsoleLine("    $lineNum | $line", ConsoleLineType.INFO)
                    addConsoleLine("      |          ^", ConsoleLineType.INFO)
                    addConsoleLine("compilation terminated.", ConsoleLineType.ERROR)
                    addConsoleLine("[ERROR] Missing Board Package: This sketch requires the $requiredPkg Board Package.", ConsoleLineType.ERROR)
                    
                    val reqFqbn = getRequiredFqbnForBoardPackage(requiredPkg)
                    val matchedB = BoardDefinitions.ALL_BOARDS.find { it.fqbn == reqFqbn }
                    
                    _missingBoardPackageDialog.value = MissingBoardPackageDialogState(
                        packageName = requiredPkg,
                        requiredFqbn = reqFqbn,
                        matchedBoard = matchedB
                    )
                    return false
                }

                val isArchCompatible = when (requiredPkg) {
                    "ESP8266" -> currentArch == "esp8266"
                    "ESP32" -> currentArch == "esp32"
                    "AVR" -> currentArch == "avr"
                    "RP2040" -> currentArch == "rp2040"
                    else -> true
                }

                if (!isArchCompatible) {
                    addConsoleLine("sketch.ino:$lineNum:10: fatal error: $header: No such file or directory", ConsoleLineType.ERROR)
                    addConsoleLine("    $lineNum | $line", ConsoleLineType.INFO)
                    addConsoleLine("      |          ^", ConsoleLineType.INFO)
                    addConsoleLine("compilation terminated.", ConsoleLineType.ERROR)
                    addConsoleLine("[ERROR] Board validation failed: Library header '$header' is incompatible with architecture '$currentArch' of the selected board ${currentBoard.name}.", ConsoleLineType.ERROR)
                    return false
                }
            } else {
                // 2. Standard/User Library check
                val libName = getLibraryForHeader(header)
                if (libName != null) {
                    val libEntity = libraryRepository.searchLibraries(libName).firstOrNull { it.name.equals(libName, ignoreCase = true) }
                    
                    if (libEntity == null || !libEntity.isInstalled) {
                        addConsoleLine("sketch.ino:$lineNum:10: fatal error: $header: No such file or directory", ConsoleLineType.ERROR)
                        addConsoleLine("    $lineNum | $line", ConsoleLineType.INFO)
                        addConsoleLine("      |          ^", ConsoleLineType.INFO)
                        addConsoleLine("compilation terminated.", ConsoleLineType.ERROR)
                        addConsoleLine("[ERROR] Missing Library: '$libName' is required by the sketch but not installed.", ConsoleLineType.ERROR)
                        
                        _missingLibraryDialog.value = MissingLibraryDialogState(
                            libraryName = libName,
                            headerName = header,
                            matchedLibrary = libEntity
                        )
                        return false
                    }

                    val isCompatible = isLibraryCompatible(libEntity.compatibleBoards, currentArch, currentBoard.category)
                    if (!isCompatible) {
                        addConsoleLine("sketch.ino:$lineNum:10: fatal error: $header: No such file or directory", ConsoleLineType.ERROR)
                        addConsoleLine("    $lineNum | $line", ConsoleLineType.INFO)
                        addConsoleLine("      |          ^", ConsoleLineType.INFO)
                        addConsoleLine("compilation terminated.", ConsoleLineType.ERROR)
                        addConsoleLine("[ERROR] Incompatible Library: Library '$libName' is incompatible with selected board ${currentBoard.name} (Requires: ${libEntity.compatibleBoards}).", ConsoleLineType.ERROR)
                        return false
                    }
                }
            }
        }
        return true
    }

    fun verifySelectedBoardMatchesHardware(
        selectedBoardName: String,
        selectedFqbn: String,
        connectedVid: Int,
        connectedPid: Int,
        onWarning: (String) -> Unit
    ): Boolean {
        val lowerFqbn = selectedFqbn.lowercase()
        
        // 1. Exact or common VID/PIDs mapping for official/clone boards
        // Arduino Uno VID: 0x2341 (9025), PID: 0x0043 (67)
        // Arduino Nano VID: 0x1A86 (6790), PID: 0x7523 (29987) or FTDI 0x0403/0x6001
        // ESP8266/ESP32 CP2102 VID: 0x10C4 (4292), PID: 0xEA60 (60000) or CH340 0x1A86/0x7523
        // STM32 BluePill ST-Link VID: 0x0483 (1155), PID: 0x3748 (14152) or DFU 0x0483/0xDF11
        // Teensy VID: 0x16C0 (5824)
        
        when {
            lowerFqbn.contains("uno") -> {
                if (connectedVid != 0x2341 && connectedVid != 0x1A86) {
                    onWarning("Selected board is Arduino Uno, but connected USB device (VID: 0x${Integer.toHexString(connectedVid).uppercase()}, PID: 0x${Integer.toHexString(connectedPid).uppercase()}) might be different.")
                    return false
                }
            }
            lowerFqbn.contains("nano") -> {
                if (connectedVid != 0x1A86 && connectedVid != 0x0403 && connectedVid != 0x2341) {
                    onWarning("Selected board is Arduino Nano, but connected USB device (VID: 0x${Integer.toHexString(connectedVid).uppercase()}, PID: 0x${Integer.toHexString(connectedPid).uppercase()}) might be different.")
                    return false
                }
            }
            lowerFqbn.contains("esp32") -> {
                // 0x303A = Espressif native USB (ESP32-C3/S3/C6 and XIAO ESP32 boards)
                if (connectedVid != 0x10C4 && connectedVid != 0x1A86 && connectedVid != 0x0403 && connectedVid != 0x303A) {
                    onWarning("Selected board is ESP32, but connected USB device (VID: 0x${Integer.toHexString(connectedVid).uppercase()}, PID: 0x${Integer.toHexString(connectedPid).uppercase()}) might be different.")
                    return false
                }
            }
            lowerFqbn.contains("esp8266") -> {
                if (connectedVid != 0x1A86 && connectedVid != 0x10C4 && connectedVid != 0x0403 && connectedVid != 0x303A) {
                    onWarning("Selected board is ESP8266, but connected USB device (VID: 0x${Integer.toHexString(connectedVid).uppercase()}, PID: 0x${Integer.toHexString(connectedPid).uppercase()}) might be different.")
                    return false
                }
            }
            lowerFqbn.contains("mega") -> {
                if (connectedVid != 0x2341 && connectedVid != 0x1A86) {
                    onWarning("Selected board is Arduino Mega 2560, but connected USB device (VID: 0x${Integer.toHexString(connectedVid).uppercase()}, PID: 0x${Integer.toHexString(connectedPid).uppercase()}) might be different.")
                    return false
                }
            }
            lowerFqbn.contains("samd") || lowerFqbn.contains("sam") -> {
                if (connectedVid != 0x2341 && connectedVid != 0x0483) {
                    onWarning("Selected board is SAMD, but connected USB device (VID: 0x${Integer.toHexString(connectedVid).uppercase()}, PID: 0x${Integer.toHexString(connectedPid).uppercase()}) might be different.")
                    return false
                }
            }
            lowerFqbn.contains("rp2040") || lowerFqbn.contains("pico") -> {
                if (connectedVid != 0x2E8A && connectedVid != 0x1A86) {
                    onWarning("Selected board is RP2040, but connected USB device (VID: 0x${Integer.toHexString(connectedVid).uppercase()}, PID: 0x${Integer.toHexString(connectedPid).uppercase()}) might be different.")
                    return false
                }
            }
            lowerFqbn.contains("stm32") -> {
                if (connectedVid != 0x0483 && connectedVid != 0x1EAF) {
                    onWarning("Selected board is STM32, but connected USB device (VID: 0x${Integer.toHexString(connectedVid).uppercase()}, PID: 0x${Integer.toHexString(connectedPid).uppercase()}) might be different.")
                    return false
                }
            }
            lowerFqbn.contains("teensy") -> {
                if (connectedVid != 0x16C0) {
                    onWarning("Selected board is Teensy, but connected USB device (VID: 0x${Integer.toHexString(connectedVid).uppercase()}, PID: 0x${Integer.toHexString(connectedPid).uppercase()}) might be different.")
                    return false
                }
            }
        }
        return true
    }

    // Compilation / Execution
    fun compileActiveSketch() {
        val sketch = _activeSketch.value ?: return
        viewModelScope.launch {
            _isCompiling.value = true
            clearConsole()
            addConsoleLine("=== Starting Compilation ===", ConsoleLineType.INFO)
            addConsoleLine("Board: ${boardName.value} (${boardFqbn.value})", ConsoleLineType.INFO)
            addConsoleLine("Sketch: ${sketch.name}.ino", ConsoleLineType.INFO)
            
            // Save current code state before compilation
            val currentFile = _activeEditingFile.value
            if (currentFile != null) {
                withContext(Dispatchers.IO) {
                    currentFile.writeText(_activeCode.value)
                }
            }
            _isUnsaved.value = false
            _savingStatus.value = "Saved"
            _lastSavedTime.value = System.currentTimeMillis()

            // Auto Backup
            sketchRepository.createBackup(sketch, _activeCode.value)
            refreshBackups()

            // Validate libraries & board packages first
            val isValid = validateLibrariesAndBoardPackages(_activeCode.value)
            if (!isValid) {
                _isCompiling.value = false
                addConsoleLine("=== Build Failed ===", ConsoleLineType.ERROR)
                _uiMessage.value = "Compilation Failed! Required libraries or board package missing."
                return@launch
            }
            
            val buildDirForCompile = java.io.File(sketch.folderPath, "build")
            val args = listOf(
                "compile",
                "--fqbn", boardFqbn.value,
                "--output-dir", buildDirForCompile.absolutePath,
                sketch.folderPath
            )
            val result = arduinoCliRunner.execute(args, sketchContentProvider = { _activeCode.value }) { logLine ->
                val type = when {
                    logLine.contains("error:", ignoreCase = true) || logLine.contains("[ERROR]") -> ConsoleLineType.ERROR
                    logLine.contains("warning:", ignoreCase = true) || logLine.contains("[WARNING]") -> ConsoleLineType.WARNING
                    logLine.contains("[SUCCESS]") -> ConsoleLineType.SUCCESS
                    else -> ConsoleLineType.INFO
                }
                addConsoleLine(logLine, type)
            }

            _isCompiling.value = false
            if (result == 0) {
                // Real arduino-cli names its output after the sketch (e.g.
                // "Blink.ino.hex"), but the rest of the app (upload flow)
                // looks for a fixed "firmware.hex"/"firmware.bin" name — copy
                // the real output to that expected name so nothing else has
                // to change. Only needed for the real-binary path; the
                // simulated path already writes the fixed name directly.
                if (arduinoCliRunner.isRealBinaryAvailable()) {
                    val lowerFqbn = boardFqbn.value.lowercase()
                    val isBinTarget = lowerFqbn.contains("esp32") || lowerFqbn.contains("esp8266") ||
                        lowerFqbn.contains("samd") || lowerFqbn.contains("sam") || lowerFqbn.contains("rp2040") ||
                        lowerFqbn.contains("pico") || lowerFqbn.contains("stm32")
                    val expectedExt = if (isBinTarget) "bin" else "hex"
                    val realOutput = buildDirForCompile.listFiles { f -> f.extension.equals(expectedExt, ignoreCase = true) }
                        ?.firstOrNull()
                    if (realOutput != null) {
                        realOutput.copyTo(java.io.File(buildDirForCompile, "firmware.$expectedExt"), overwrite = true)
                    } else {
                        addConsoleLine("[WARNING] Real compile reported success but no .$expectedExt file was found in build/ — upload may fail.", ConsoleLineType.WARNING)
                    }
                }
                addConsoleLine("=== Build Successful ===", ConsoleLineType.SUCCESS)
                _uiMessage.value = "Compilation Successful!"
            } else {
                addConsoleLine("=== Build Failed ===", ConsoleLineType.ERROR)
                _uiMessage.value = "Compilation Failed! Check Console Logs."
            }
        }
    }

    fun uploadActiveSketch() {
        val sketch = _activeSketch.value ?: return
        uploadJob?.cancel()
        uploadJob = viewModelScope.launch {
            _isUploading.value = true
            clearConsole()
            addConsoleLine("=== Starting Upload ===", ConsoleLineType.INFO)
            
            // Save current code state before uploading
            val currentFile = _activeEditingFile.value
            if (currentFile != null) {
                withContext(Dispatchers.IO) {
                    currentFile.writeText(_activeCode.value)
                }
            }
            _isUnsaved.value = false
            _savingStatus.value = "Saved"
            _lastSavedTime.value = System.currentTimeMillis()

            // Auto Backup
            sketchRepository.createBackup(sketch, _activeCode.value)
            refreshBackups()

            // Validate libraries & board packages first
            val isValid = validateLibrariesAndBoardPackages(_activeCode.value)
            if (!isValid) {
                _isUploading.value = false
                addConsoleLine("=== Upload Failed ===", ConsoleLineType.ERROR)
                _uiMessage.value = "Upload Failed: Required libraries or board package missing."
                return@launch
            }
            
            val connState = usbSerialManager.connectionState.value
            if (connState !is UsbSerialManager.ConnectionState.Connected) {
                addConsoleLine("[ERROR] No active serial connection detected!", ConsoleLineType.ERROR)
                addConsoleLine("[TIP] Go to the 'Serial Monitor' tab to connect your USB device before uploading.", ConsoleLineType.WARNING)
                addConsoleLine("=== Upload Failed ===", ConsoleLineType.ERROR)
                _uiMessage.value = "Upload Failed: No Serial Connection!"
                _isUploading.value = false
                return@launch
            }

            // Verify selected board matches connected hardware (except if Virtual Simulator)
            val isVirtual = connState.deviceName.contains("Virtual") || connState.deviceName.contains("Simulator")
            if (!isVirtual) {
                val matchesHardware = verifySelectedBoardMatchesHardware(
                    selectedBoardName = boardName.value,
                    selectedFqbn = boardFqbn.value,
                    connectedVid = connState.vendorId,
                    connectedPid = connState.productId,
                    onWarning = { warningMsg ->
                        addConsoleLine("[WARNING] $warningMsg", ConsoleLineType.WARNING)
                    }
                )
                if (!matchesHardware) {
                    addConsoleLine("[WARNING] Proceeding with upload despite potential hardware mismatch...", ConsoleLineType.WARNING)
                }
            }
            
            _uploadProgress.value = 0f
            _uploadStatusText.value = "Preparing upload..."

            addConsoleLine("Port: ${connState.deviceName} (${connState.baudRate} bps)", ConsoleLineType.INFO)
            addConsoleLine("Board: ${boardName.value} (${boardFqbn.value})", ConsoleLineType.INFO)
            addConsoleLine("Sketch: ${sketch.name}.ino", ConsoleLineType.INFO)
            
            // 4. Verify compiled firmware is present before uploading
            val fqbnVal = boardFqbn.value
            val lowerFqbnVal = fqbnVal.lowercase()
            val expectedFileName = if (lowerFqbnVal.contains("esp32") || lowerFqbnVal.contains("esp8266") || lowerFqbnVal.contains("samd") || lowerFqbnVal.contains("sam") || lowerFqbnVal.contains("rp2040") || lowerFqbnVal.contains("pico") || lowerFqbnVal.contains("stm32")) {
                "firmware.bin"
            } else {
                "firmware.hex"
            }
            val buildDir = java.io.File(sketch.folderPath, "build")
            val firmwareFile = java.io.File(buildDir, expectedFileName)

            if (!firmwareFile.exists() || firmwareFile.length() == 0L) {
                addConsoleLine("[ERROR] Firmware image not found. Please compile the sketch first.", ConsoleLineType.ERROR)
                addConsoleLine("=== Upload Failed ===", ConsoleLineType.ERROR)
                _uiMessage.value = "Firmware image not found. Please compile the sketch first."
                _isUploading.value = false
                return@launch
            }

            // Display firmware path and size as requested
            addConsoleLine("[INFO] Verifying firmware before upload...", ConsoleLineType.INFO)
            addConsoleLine("[INFO] Firmware Path: ${firmwareFile.absolutePath}", ConsoleLineType.INFO)
            addConsoleLine("[INFO] Firmware Size: ${firmwareFile.length()} bytes", ConsoleLineType.INFO)
            addConsoleLine("[INFO] Firmware status: OK (verified, not empty)", ConsoleLineType.SUCCESS)
            
            var uploadSuccess = false
            var attempt = 1
            val maxAttempts = if (isVirtual) 1 else 2

            while (attempt <= maxAttempts) {
                if (!kotlinx.coroutines.currentCoroutineContext().isActive) {
                    addConsoleLine("[UPLOADER] Coroutine cancelled, aborting upload.", ConsoleLineType.WARNING)
                    break
                }

                if (attempt > 1) {
                    addConsoleLine("\n[RETRY] Attempt $attempt of $maxAttempts...", ConsoleLineType.WARNING)
                    _uploadStatusText.value = "Retrying upload (Attempt $attempt)..."
                    delay(1500)
                }

                // Verbose Developer Mode Log
                if (isDeveloperMode.value) {
                    addConsoleLine("[DEV] Verbose Developer Mode is ENABLED.", ConsoleLineType.INFO)
                    addConsoleLine("[DEV] Board Name: ${boardName.value}", ConsoleLineType.INFO)
                    addConsoleLine("[DEV] Board FQBN: ${boardFqbn.value}", ConsoleLineType.INFO)
                    addConsoleLine("[DEV] Port Name: ${connState.deviceName}", ConsoleLineType.INFO)
                    if (connState is UsbSerialManager.ConnectionState.Connected) {
                        addConsoleLine("[DEV] VID: 0x${Integer.toHexString(connState.vendorId).uppercase()}", ConsoleLineType.INFO)
                        addConsoleLine("[DEV] PID: 0x${Integer.toHexString(connState.productId).uppercase()}", ConsoleLineType.INFO)
                    }
                    addConsoleLine("[DEV] Sketch Path: ${sketch.folderPath}", ConsoleLineType.INFO)
                    addConsoleLine("[DEV] Firmware File: ${firmwareFile.absolutePath}", ConsoleLineType.INFO)
                    addConsoleLine("[DEV] Firmware Size: ${firmwareFile.length()} bytes", ConsoleLineType.INFO)
                }

                try {
                    uploadSuccess = if (isVirtual) {
                    // Perform a highly realistic, board-specific simulated upload with detailed stages
                    val fqbnLower = boardFqbn.value.lowercase()
                    when {
                        fqbnLower.contains("esp32") || fqbnLower.contains("esp8266") -> {
                            val isEsp32 = fqbnLower.contains("esp32")
                            val chipName = if (isEsp32) "ESP32" else "ESP8266"
                            val progressStages = listOf(
                                "esptool.py v4.5.1" to 0.05f,
                                "Serial port USB Serial" to 0.1f,
                                "Connecting...." to 0.2f,
                                "Detecting chip type... $chipName" to 0.3f,
                                "Chip is $chipName-D0WDQ6 (revision v1.0)" to 0.4f,
                                "Features: WiFi, BT, Dual Core, 240MHz" to 0.5f,
                                "Erasing flash..." to 0.6f,
                                "Wrote 234100 bytes at 0x00010000 in 15.2 seconds..." to 0.8f,
                                "Hash of data verified." to 0.9f,
                                "Leaving... Hard resetting via RTS pin..." to 1.0f
                            )
                            for ((stage, progress) in progressStages) {
                                _uploadStatusText.value = "Writing flash ($stage)..."
                                _uploadProgress.value = progress
                                val type = if (stage.contains("verified") || stage.contains("hard resetting", ignoreCase = true)) ConsoleLineType.SUCCESS else ConsoleLineType.INFO
                                addConsoleLine("[ESPTOOL] $stage", type)
                                delay(200)
                            }
                        }
                        fqbnLower.contains("samd") || fqbnLower.contains("sam") -> {
                            val progressStages = listOf(
                                "Device       : ATSAMD21G18A" to 0.1f,
                                "Version      : v2.0 [Arduino] Mar  3 2018 20:01:21" to 0.2f,
                                "Page Size    : 64 bytes, Total Size : 256KB" to 0.3f,
                                "Erase flash... sector starting at 0x2000" to 0.45f,
                                "Write 128000 bytes to flash (2000 pages)" to 0.6f,
                                "[==============================] 100% (2000/2000 pages)" to 0.75f,
                                "Verify 128000 bytes of flash with CRC32" to 0.9f,
                                "Verify successful. CPU reset." to 1.0f
                            )
                            for ((stage, progress) in progressStages) {
                                _uploadStatusText.value = "BOSSAC flash ($stage)..."
                                _uploadProgress.value = progress
                                val type = if (stage.contains("successful")) ConsoleLineType.SUCCESS else ConsoleLineType.INFO
                                addConsoleLine("[BOSSAC] $stage", type)
                                delay(220)
                            }
                        }
                        fqbnLower.contains("rp2040") || fqbnLower.contains("pico") -> {
                            val progressStages = listOf(
                                "picotool v1.1.2" to 0.1f,
                                "Program Information: USB serial, name: sketch" to 0.3f,
                                "Loading into Flash: [==============================] 100%" to 0.6f,
                                "Verifying Flash:     [==============================] 100%" to 0.85f,
                                "Rebooting device..." to 1.0f
                            )
                            for ((stage, progress) in progressStages) {
                                _uploadStatusText.value = "Picotool: $stage"
                                _uploadProgress.value = progress
                                addConsoleLine("[PICOTOOL] $stage", ConsoleLineType.INFO)
                                delay(250)
                            }
                        }
                        fqbnLower.contains("stm32") -> {
                            val progressStages = listOf(
                                "STM32CubeProgrammer v2.14.0" to 0.1f,
                                "Device ID: 0x410, Device name: STM32F4xx" to 0.3f,
                                "Memory Programming ... firmware.bin" to 0.55f,
                                "File download complete. Verifying ..." to 0.8f,
                                "Verification OK" to 1.0f
                            )
                            for ((stage, progress) in progressStages) {
                                _uploadStatusText.value = "STM32Cube: $stage"
                                _uploadProgress.value = progress
                                val type = if (stage.contains("OK")) ConsoleLineType.SUCCESS else ConsoleLineType.INFO
                                addConsoleLine("[STM32CUBE] $stage", type)
                                delay(250)
                            }
                        }
                        fqbnLower.contains("teensy") -> {
                            val progressStages = listOf(
                                "Teensy Loader, Command Line, Version 2.2" to 0.1f,
                                "Waiting for Teensy device... Teensy 4.0 found" to 0.35f,
                                "Booting... programming... Complete." to 0.7f,
                                "Verifying... PASS" to 0.9f,
                                "Booting device into application mode..." to 1.0f
                            )
                            for ((stage, progress) in progressStages) {
                                _uploadStatusText.value = "Teensy Loader: $stage"
                                _uploadProgress.value = progress
                                val type = if (stage.contains("PASS")) ConsoleLineType.SUCCESS else ConsoleLineType.INFO
                                addConsoleLine("[TEENSY] $stage", type)
                                delay(250)
                            }
                        }
                        else -> {
                            // AVR / STK500v1 Default
                            val progressStages = listOf(
                                "avrdude: AVR device initialized and ready to accept instructions" to 0.1f,
                                "avrdude: Device signature = 0x1e950f" to 0.3f,
                                "avrdude: writing flash (32256 bytes)" to 0.6f,
                                "avrdude: verifying flash memory against sketch" to 0.85f,
                                "avrdude done. Thank you." to 1.0f
                            )
                            for ((stage, progress) in progressStages) {
                                _uploadStatusText.value = "avrdude: $stage"
                                _uploadProgress.value = progress
                                val type = if (stage.contains("verified") || stage.contains("Thank you")) ConsoleLineType.SUCCESS else ConsoleLineType.INFO
                                addConsoleLine("[AVRDUDE] $stage", type)
                                delay(250)
                            }
                        }
                    }
                    true
                } else {
                    // Call real ArduinoUploader!
                    arduinoUploader.upload(
                        fqbn = boardFqbn.value,
                        sketchFolderPath = sketch.folderPath,
                        sketchCode = _activeCode.value,
                        listener = object : com.synoraide.app.serial.ArduinoUploader.UploadListener {
                            override fun onProgress(percentage: Int, stage: String) {
                                _uploadProgress.value = percentage / 100f
                                _uploadStatusText.value = stage
                            }

                            override fun onLog(line: String) {
                                val type = when {
                                    line.contains("error", ignoreCase = true) || line.contains("[ERROR]") -> ConsoleLineType.ERROR
                                    line.contains("✓") || line.contains("[SUCCESS]") || line.contains("successful", ignoreCase = true) -> ConsoleLineType.SUCCESS
                                    line.contains("[WARNING]") -> ConsoleLineType.WARNING
                                    else -> ConsoleLineType.INFO
                                }
                                addConsoleLine(line, type)
                            }

                            override fun onError(message: String) {
                                addConsoleLine("[ERROR] $message", ConsoleLineType.ERROR)
                            }
                        }
                    )
                }
                } catch (e: Throwable) {
                    addConsoleLine("[ERROR] Upload attempt $attempt failed with unexpected exception: ${e.localizedMessage}", ConsoleLineType.ERROR)
                    uploadSuccess = false
                }

                if (uploadSuccess) {
                    break
                } else {
                    addConsoleLine("[WARNING] Attempt $attempt of $maxAttempts failed.", ConsoleLineType.WARNING)
                    attempt++
                }
            }

            _isUploading.value = false
            if (uploadSuccess) {
                addConsoleLine("=== Upload Successful ===", ConsoleLineType.SUCCESS)
                _uiMessage.value = "Upload Completed successfully!"
            } else {
                addConsoleLine("=== Upload Failed ===", ConsoleLineType.ERROR)
                _uiMessage.value = "Upload Failed! Check Console Logs."
            }

            // Save upload logs for debugging
            val logFile = File(sketch.folderPath, "upload_log.txt")
            try {
                val timestamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
                val logContent = buildString {
                    appendLine("==================================================")
                    appendLine("SYNORA IDE UPLOAD DEBUG LOG")
                    appendLine("Timestamp: $timestamp")
                    appendLine("Sketch: ${sketch.name}")
                    appendLine("Board Selected: ${boardName.value} (${boardFqbn.value})")
                    appendLine("USB Device Name: ${connState.deviceName}")
                    appendLine("Baud Rate: ${connState.baudRate}")
                    if (connState is UsbSerialManager.ConnectionState.Connected) {
                        appendLine("VID: 0x${Integer.toHexString(connState.vendorId).uppercase()}")
                        appendLine("PID: 0x${Integer.toHexString(connState.productId).uppercase()}")
                    }
                    appendLine("Upload Status: ${if (uploadSuccess) "SUCCESS" else "FAILED"}")
                    appendLine("Number of Attempts: ${if (isVirtual) 1 else minOf(attempt, maxAttempts)}")
                    appendLine("Firmware File: ${firmwareFile.absolutePath}")
                    appendLine("Firmware Size: ${firmwareFile.length()} bytes")
                    appendLine("==================================================")
                    appendLine()
                    appendLine("CONSOLE LOG OUTPUTS:")
                    appendLine(_consoleOutput.value.joinToString("\n") { it.text })
                }
                withContext(Dispatchers.IO) {
                    logFile.writeText(logContent)
                }
                addConsoleLine("[LOG] Upload debug logs saved to '${logFile.name}' inside sketch directory.", ConsoleLineType.SUCCESS)
            } catch (e: Exception) {
                addConsoleLine("[WARNING] Could not save upload logs: ${e.localizedMessage}", ConsoleLineType.WARNING)
            }
        }
    }

    // Board Manager
    fun loadInstalledBoards() {
        // Handled reactively by combining Flow settings
    }

    fun addBoardManagerUrl(url: String) {
        viewModelScope.launch {
            if (url.isBlank()) return@launch
            settingsManager.addBoardManagerUrl(url)
            addConsoleLine("Added Additional Board Manager URL: $url", ConsoleLineType.INFO)
            _uiMessage.value = "Added board manager URL successfully."
        }
    }

    fun removeBoardManagerUrl(url: String) {
        viewModelScope.launch {
            settingsManager.removeBoardManagerUrl(url)
            addConsoleLine("Removed Board Manager URL: $url", ConsoleLineType.INFO)
            _uiMessage.value = "Removed board manager URL."
        }
    }

    fun installBoardSimulated(board: ArduinoBoard) {
        viewModelScope.launch {
            if (_installingBoardFqbn.value != null || _updatingBoardFqbn.value != null) return@launch
            _installingBoardFqbn.value = board.fqbn

            if (arduinoCliRunner.isRealBinaryAvailable()) {
                val platform = board.fqbn.split(":").take(2).joinToString(":")
                _installingStatusText.value = "Installing real toolchain for $platform..."
                _installingProgress.value = 0.1f
                val exitCode = arduinoCliRunner.execute(listOf("core", "install", platform)) { logLine ->
                    addConsoleLine(logLine.trimEnd(), ConsoleLineType.INFO)
                }
                _installingProgress.value = 1.0f
                if (exitCode == 0) {
                    settingsManager.installBoard(board.fqbn)
                    addConsoleLine("Board package '${board.name}' installed (real toolchain).", ConsoleLineType.SUCCESS)
                    _uiMessage.value = "Installed ${board.name}"
                } else {
                    addConsoleLine("[ERROR] Real 'core install $platform' failed (exit $exitCode). See console output above.", ConsoleLineType.ERROR)
                    _uiMessage.value = "Install failed — check console"
                }
                _installingBoardFqbn.value = null
                _installingProgress.value = 0.0f
                _installingStatusText.value = ""
                return@launch
            }

            _installingStatusText.value = "Downloading package...(simulated — no real compiler bundled)"
            _installingProgress.value = 0.0f
            
            // Simulating download progress
            for (progress in 1..100) {
                delay(20) // 2 seconds total for download
                _installingProgress.value = progress / 100f
                if (progress == 40) {
                    _installingStatusText.value = "Verifying checksum...(simulated)"
                } else if (progress == 50) {
                    _installingStatusText.value = "Extracting archive...(simulated)"
                } else if (progress == 80) {
                    _installingStatusText.value = "Installing toolchain & tools...(simulated)"
                }
            }
            
            _installingStatusText.value = "Finishing installation...(simulated)"
            delay(500)
            
            // Save state
            settingsManager.installBoard(board.fqbn)
            
            _installingBoardFqbn.value = null
            _installingProgress.value = 0.0f
            _installingStatusText.value = ""
            
            addConsoleLine("Board package '${board.name}' marked installed — no real toolchain bundled for this ABI, so builds for it will still simulate.", ConsoleLineType.SUCCESS)
        }
    }

    fun updateBoardSimulated(board: ArduinoBoard) {
        viewModelScope.launch {
            if (_installingBoardFqbn.value != null || _updatingBoardFqbn.value != null) return@launch
            _updatingBoardFqbn.value = board.fqbn

            if (arduinoCliRunner.isRealBinaryAvailable()) {
                val platform = board.fqbn.split(":").take(2).joinToString(":")
                _installingStatusText.value = "Upgrading real toolchain for $platform..."
                _installingProgress.value = 0.1f
                // 'core upgrade' only works on an already-installed platform
                // and fails hard otherwise. 'core install' is safe either
                // way — installs if missing, confirms/updates if present —
                // so it doubles as a self-healing "Update" here.
                val exitCode = arduinoCliRunner.execute(listOf("core", "install", platform)) { logLine ->
                    addConsoleLine(logLine.trimEnd(), ConsoleLineType.INFO)
                }
                _installingProgress.value = 1.0f
                if (exitCode == 0) {
                    settingsManager.updateBoardVersion(board.fqbn)
                    addConsoleLine("Board '${board.name}' upgraded (real toolchain).", ConsoleLineType.SUCCESS)
                    _uiMessage.value = "Updated ${board.name}"
                } else {
                    addConsoleLine("[ERROR] Real 'core upgrade $platform' failed (exit $exitCode). See console output above.", ConsoleLineType.ERROR)
                    _uiMessage.value = "Update failed — check console"
                }
                _updatingBoardFqbn.value = null
                _installingProgress.value = 0.0f
                _installingStatusText.value = ""
                return@launch
            }

            _installingStatusText.value = "Downloading update ${board.latestVersion}...(simulated)"
            _installingProgress.value = 0.0f
            
            for (progress in 1..100) {
                delay(15) // faster update
                _installingProgress.value = progress / 100f
                if (progress == 50) {
                    _installingStatusText.value = "Updating toolchain...(simulated)"
                }
            }
            
            _installingStatusText.value = "Completing update...(simulated)"
            delay(400)
            
            // Save state
            settingsManager.updateBoardVersion(board.fqbn)
            
            _updatingBoardFqbn.value = null
            _installingProgress.value = 0.0f
            _installingStatusText.value = ""
            
            addConsoleLine("Board '${board.name}' marked updated — no real toolchain bundled for this ABI, so builds for it will still simulate.", ConsoleLineType.SUCCESS)
            _uiMessage.value = "Updated ${board.name} to ${board.latestVersion}!"
        }
    }

    fun uninstallBoardSimulated(board: ArduinoBoard) {
        viewModelScope.launch {
            if (arduinoCliRunner.isRealBinaryAvailable()) {
                val platform = board.fqbn.split(":").take(2).joinToString(":")
                addConsoleLine("Uninstalling real toolchain for $platform...", ConsoleLineType.INFO)
                // NOTE: like real Arduino IDE, uninstalling removes the whole
                // platform package — if other boards in this app's list share
                // the same platform (e.g. Uno/Nano/Mega all under
                // arduino:avr), their toolchain goes away too until
                // reinstalled from any of them.
                val exitCode = arduinoCliRunner.execute(listOf("core", "uninstall", platform)) { logLine ->
                    addConsoleLine(logLine.trimEnd(), ConsoleLineType.INFO)
                }
                if (exitCode != 0) {
                    addConsoleLine("[WARNING] Real 'core uninstall $platform' exited with code $exitCode.", ConsoleLineType.WARNING)
                }
            }

            // Uninstalls instantly but clears settings and shows message.
            // Uninstalling really does remove the whole shared platform, so
            // clear the local flag for every board on it, not just this one
            // — otherwise a sibling board (e.g. Nano after uninstalling Uno)
            // would still show as installed when it no longer is.
            val platform = board.fqbn.split(":").take(2).joinToString(":")
            val siblingFqbns = BoardDefinitions.ALL_BOARDS
                .map { it.fqbn }
                .filter { it.split(":").take(2).joinToString(":") == platform }
            for (fqbn in siblingFqbns) {
                settingsManager.uninstallBoard(fqbn)
            }
            settingsManager.uninstallBoard(board.fqbn)
            
            // If the uninstalled board was the active board, revert active board to Arduino Uno
            if (boardFqbn.value == board.fqbn) {
                settingsManager.setBoard("Arduino Uno", "arduino:avr:uno")
            }
            
            addConsoleLine("Board package '${board.name}' uninstalled.", ConsoleLineType.INFO)
            _uiMessage.value = "Uninstalled ${board.name}"
        }
    }

    fun selectBoard(board: ArduinoBoard) {
        viewModelScope.launch {
            settingsManager.setBoard(board.name, board.fqbn)
            addConsoleLine("Selected Board: ${board.name}", ConsoleLineType.INFO)
        }
    }

    fun autoDetectBoard() {
        viewModelScope.launch {
            _isProcessing.value = true
            clearConsole()
            addConsoleLine("Scanning USB OTG ports for connected boards...", ConsoleLineType.INFO)
            val devices = usbSerialManager.listDevices()
            if (devices.isEmpty()) {
                addConsoleLine("[WARNING] No physical USB devices detected over OTG.", ConsoleLineType.WARNING)
                addConsoleLine("[TIP] Connect your board via USB OTG cable and make sure OTG is enabled in your phone's Android settings.", ConsoleLineType.INFO)
                _uiMessage.value = "No USB OTG devices detected. Enable OTG in settings."
                _isProcessing.value = false
                return@launch
            }
            
            val device = devices.first()
            val vid = device.vendorId
            val pid = device.productId
            val productName = device.productName ?: "Unknown Device"
            
            addConsoleLine("Detected USB Device: $productName (VID: 0x${Integer.toHexString(vid).uppercase()}, PID: 0x${Integer.toHexString(pid).uppercase()})", ConsoleLineType.INFO)
            
            val recommendedBoard = when {
                vid == 0x2341 && (pid == 0x0043 || pid == 0x0001 || pid == 0x0010) -> ArduinoBoard("Arduino Uno", "arduino:avr:uno")
                vid == 0x2341 && (pid == 0x0042 || pid == 0x0010) -> ArduinoBoard("Arduino Mega", "arduino:avr:mega")
                vid == 0x1A86 && pid == 0x7523 -> ArduinoBoard("Arduino Nano", "arduino:avr:nano")
                vid == 0x10C4 && pid == 0xEA60 -> ArduinoBoard("ESP32 Dev Module", "esp32:esp32:esp32")
                else -> {
                    val lowerName = productName.lowercase()
                    when {
                        lowerName.contains("uno") -> ArduinoBoard("Arduino Uno", "arduino:avr:uno")
                        lowerName.contains("mega") -> ArduinoBoard("Arduino Mega", "arduino:avr:mega")
                        lowerName.contains("nano") -> ArduinoBoard("Arduino Nano", "arduino:avr:nano")
                        lowerName.contains("esp32") -> ArduinoBoard("ESP32 Dev Module", "esp32:esp32:esp32")
                        lowerName.contains("nodemcu") || lowerName.contains("esp8266") -> ArduinoBoard("NodeMCU 1.0 (ESP-12E)", "esp8266:esp8266:nodemcuv2")
                        else -> null
                    }
                }
            }
            
            if (recommendedBoard != null) {
                selectBoard(recommendedBoard)
                addConsoleLine("=== Auto-Detected & Selected: ${recommendedBoard.name} ===", ConsoleLineType.SUCCESS)
                _uiMessage.value = "Detected and selected: ${recommendedBoard.name}"
            } else {
                addConsoleLine("[WARNING] USB Device detected, but unrecognized signature. Please select manually.", ConsoleLineType.WARNING)
                _uiMessage.value = "USB Device detected: $productName. Select configuration manually."
            }
            _isProcessing.value = false
        }
    }

    fun installBoardCore(packageName: String) {
        viewModelScope.launch {
            if (!settingsManager.isOnline()) {
                addConsoleLine("[ERROR] Internet connection is required to download board package '$packageName'. Please connect and try again.", ConsoleLineType.ERROR)
                _uiMessage.value = "Offline: Internet required to download board package."
                return@launch
            }
            _isProcessing.value = true
            addConsoleLine("Installing core: $packageName...", ConsoleLineType.INFO)
            val args = listOf("core", "install", packageName)
            val result = arduinoCliRunner.execute(args) { logLine ->
                addConsoleLine(logLine, ConsoleLineType.INFO)
            }
            _isProcessing.value = false
            if (result == 0) {
                addConsoleLine("Core $packageName installed!", ConsoleLineType.SUCCESS)
            } else {
                addConsoleLine("Failed to install core $packageName", ConsoleLineType.ERROR)
            }
        }
    }

    // Library Manager Actions
    fun setLibrarySearchQuery(query: String) {
        _librarySearchQuery.value = query
    }

    fun setLibraryFilter(filter: String) {
        _libraryFilter.value = filter
    }

    fun setLibraryCategory(category: String) {
        _libraryCategory.value = category
    }

    fun toggleLibraryFavorite(library: LibraryEntity) {
        viewModelScope.launch {
            libraryRepository.toggleFavorite(library.name, !library.isFavorite)
        }
    }

    suspend fun installLibraryWithDependenciesProgress(library: LibraryEntity, onProgress: (Float, String) -> Unit) {
        if (!settingsManager.isOnline()) {
            throw Exception("Offline: Internet required to download library.")
        }
        libraryRepository.installLibraryWithDependencies(library, onProgress)
    }

    fun installLibrary(library: LibraryEntity) {
        viewModelScope.launch {
            if (_installingLibraryName.value != null) return@launch
            if (!settingsManager.isOnline()) {
                addConsoleLine("[ERROR] Internet connection is required to download/install library '${library.name}'. Please connect and try again.", ConsoleLineType.ERROR)
                _uiMessage.value = "Offline: Internet required to download library."
                return@launch
            }
            _installingLibraryName.value = library.name
            _isProcessing.value = true
            addConsoleLine("=== Installing Library: ${library.name} ===", ConsoleLineType.INFO)
            
            try {
                libraryRepository.installLibraryWithDependencies(library) { progress, status ->
                    _installingProgress.value = progress
                    _installingStatusText.value = status
                    addConsoleLine("[Install] $status", ConsoleLineType.INFO)
                }
                addConsoleLine("Library '${library.name}' installed successfully!", ConsoleLineType.SUCCESS)
                _uiMessage.value = "Installed ${library.name} successfully!"
            } catch (e: Exception) {
                addConsoleLine("[ERROR] Failed to install: ${e.message}", ConsoleLineType.ERROR)
                _uiMessage.value = "Failed to install ${library.name}: ${e.message}"
            } finally {
                _installingLibraryName.value = null
                _isProcessing.value = false
            }
        }
    }

    fun uninstallLibrary(library: LibraryEntity) {
        viewModelScope.launch {
            _isProcessing.value = true
            addConsoleLine("=== Uninstalling Library: ${library.name} ===", ConsoleLineType.INFO)
            try {
                libraryRepository.uninstallLibrary(library)
                addConsoleLine("Library '${library.name}' uninstalled successfully.", ConsoleLineType.INFO)
                _uiMessage.value = "Uninstalled ${library.name}"
            } catch (e: Exception) {
                addConsoleLine("[ERROR] Failed to uninstall: ${e.message}", ConsoleLineType.ERROR)
                _uiMessage.value = "Failed to uninstall ${library.name}"
            } finally {
                _isProcessing.value = false
            }
        }
    }

    fun updateLibrary(library: LibraryEntity) {
        installLibrary(library)
    }

    fun importLibraryZip(uri: Uri) {
        viewModelScope.launch {
            if (_installingLibraryName.value != null) return@launch
            _installingLibraryName.value = "ZIP Archive"
            _isProcessing.value = true
            addConsoleLine("=== Importing Custom Library from ZIP ===", ConsoleLineType.INFO)
            try {
                val imported = libraryRepository.importLibraryFromZip(uri) { progress, status ->
                    _installingProgress.value = progress
                    _installingStatusText.value = status
                    addConsoleLine("[Import] $status", ConsoleLineType.INFO)
                }
                addConsoleLine("Library '${imported.name}' imported and registered successfully!", ConsoleLineType.SUCCESS)
                _uiMessage.value = "Imported library '${imported.name}' successfully!"
            } catch (e: Exception) {
                addConsoleLine("[ERROR] Import Failed: ${e.message}", ConsoleLineType.ERROR)
                _uiMessage.value = e.message ?: "Failed to import custom library."
            } finally {
                _installingLibraryName.value = null
                _isProcessing.value = false
            }
        }
    }

    fun refreshLibrariesIndex() {
        viewModelScope.launch {
            if (!settingsManager.isOnline()) {
                addConsoleLine("[ERROR] Internet connection is required to sync library index. Please connect and try again.", ConsoleLineType.ERROR)
                _uiMessage.value = "Offline: Internet required to sync library index."
                return@launch
            }
            _isRefreshingLibraries.value = true
            addConsoleLine("Syncing Arduino Package Index...", ConsoleLineType.INFO)
            delay(1500)
            libraryRepository.prepopulateIfNeeded()
            addConsoleLine("Arduino Library Index synchronized. Up-to-date.", ConsoleLineType.SUCCESS)
            _isRefreshingLibraries.value = false
        }
    }

    // Serial Monitor Controls
    fun refreshUsbDevices() {
        viewModelScope.launch {
            _usbDevices.value = usbSerialManager.listDevices()
        }
    }

    fun connectSerial(device: UsbDevice) {
        viewModelScope.launch {
            usbSerialManager.connectDevice(device, baudRate.value)
            settingsManager.setSerialPort(device.deviceName)
        }
    }

    fun connectVirtualSerial() {
        usbSerialManager.connectVirtualDevice(baudRate.value)
    }

    fun disconnectSerial() {
        usbSerialManager.disconnect()
    }

    fun sendSerialData(data: String) {
        usbSerialManager.write(data)
    }

    fun clearSerialLogs() {
        _serialLogs.value = ""
    }

    fun changeBaudRate(newBaud: Int) {
        viewModelScope.launch {
            settingsManager.setBaudRate(newBaud)
            if (serialConnectionState.value is UsbSerialManager.ConnectionState.Connected) {
                addConsoleLine("Baud rate changed to $newBaud. Please reconnect to apply.", ConsoleLineType.WARNING)
            }
        }
    }

    // Editor Settings
    fun changeFontSize(newSize: Int) {
        viewModelScope.launch {
            settingsManager.setEditorFontSize(newSize)
        }
    }

    override fun onCleared() {
        super.onCleared()
        // Save current open sketch on viewmodel destroyed
        _activeSketch.value?.let { current ->
            viewModelScope.launch(Dispatchers.IO) {
                sketchRepository.saveSketchCode(current, _activeCode.value)
            }
        }
        usbSerialManager.disconnect()
    }

    // ViewModel Factory
    class Factory(
        private val sketchRepository: SketchRepository,
        private val settingsManager: SettingsManager,
        private val arduinoCliRunner: ArduinoCliRunner,
        private val usbSerialManager: UsbSerialManager,
        private val libraryRepository: LibraryRepository
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(IdeViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return IdeViewModel(
                    sketchRepository,
                    settingsManager,
                    arduinoCliRunner,
                    usbSerialManager,
                    libraryRepository
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
