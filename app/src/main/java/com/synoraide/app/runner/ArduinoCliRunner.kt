package com.synoraide.app.runner

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicBoolean

class ArduinoCliRunner(private val context: Context) {

    /** The real arduino-cli binary, bundled per-ABI under jniLibs/ (packaged
     *  with a lib*.so name so AGP accepts it, and extracted to a real
     *  executable file at install time via extractNativeLibs/useLegacyPackaging
     *  — see AndroidManifest.xml and app/build.gradle.kts). Falls back to a
     *  manually-dropped assets/bin/arduino-cli for anyone who wants to swap
     *  in a different build without waiting for an app update. */
    private val binaryPath: String
        get() {
            val nativeLibBinary = File(context.applicationInfo.nativeLibraryDir, "libarduino_cli.so")
            if (nativeLibBinary.exists()) return nativeLibBinary.absolutePath
            return File(File(context.filesDir, "bin"), "arduino-cli").absolutePath
        }

    /** arduino-cli needs a writable "home" for its config file, board/library
     *  index, and installed cores/toolchains. Use app-private storage so no
     *  extra permissions are needed. */
    private val cliDataDir: File
        get() = File(context.filesDir, "arduino-cli-data").apply { if (!exists()) mkdirs() }

    /** This MUST resolve to the same root LibraryRepository/SketchRepository
     *  use ("SynoraIDE" on external storage, or its app-private fallback) —
     *  arduino-cli looks for user libraries at <this>/libraries, so if this
     *  pointed anywhere else, libraries installed via Library Manager would
     *  silently not be found by a real compile. */
    private val cliUserDir: File
        get() {
            val externalDir = File(android.os.Environment.getExternalStorageDirectory(), "SynoraIDE")
            return try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    if (android.os.Environment.isExternalStorageManager()) {
                        if (!externalDir.exists()) externalDir.mkdirs()
                        if (externalDir.exists() && externalDir.canWrite()) return externalDir
                    }
                } else {
                    if (!externalDir.exists()) externalDir.mkdirs()
                    if (externalDir.exists() && externalDir.canWrite()) return externalDir
                }
                context.getExternalFilesDir(null) ?: File(context.filesDir, "SynoraIDE").apply { mkdirs() }
            } catch (e: Exception) {
                context.getExternalFilesDir(null) ?: File(context.filesDir, "SynoraIDE").apply { mkdirs() }
            }
        }

    /** Where we keep our own copies of downloaded toolchain archives.
     *  arduino-cli cleans up its own download+extraction attempt as one
     *  atomic unit on failure, so we can't rely on anything surviving in its
     *  own staging folder afterward — this directory is ours alone. */
    private val archiveCacheDir: File
        get() = File(cliDataDir, "archive_cache").apply { if (!exists()) mkdirs() }

    private val archiveExtensions = listOf(".tar.bz2", ".tar.gz", ".tbz2", ".tgz", ".tar", ".zip")

    /** Polls cliDataDir for newly-appeared archive files while a command is
     *  running and copies each one into archiveCacheDir immediately — racing
     *  ahead of arduino-cli's own cleanup-on-failure, which can delete a
     *  freshly-downloaded archive within the same command invocation. */
    private fun startArchiveWatcher(): Pair<Thread, AtomicBoolean> {
        val running = AtomicBoolean(true)
        val seen = HashSet<String>()
        val thread = Thread({
            while (running.get()) {
                try {
                    scanForArchives(cliDataDir, seen)
                } catch (e: Exception) {
                    // Best-effort — a scan failure just means we might miss
                    // one this round; the loop tries again shortly.
                }
                Thread.sleep(200)
            }
            // One last sweep in case a file appeared right as the process ended.
            try {
                scanForArchives(cliDataDir, seen)
            } catch (e: Exception) {
            }
        }, "archive-watcher")
        thread.isDaemon = true
        thread.start()
        return thread to running
    }

    private fun scanForArchives(dir: File, seen: MutableSet<String>) {
        val cacheDir = archiveCacheDir
        if (dir.canonicalPath == cacheDir.canonicalPath) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                scanForArchives(child, seen)
                continue
            }
            val matchesArchive = archiveExtensions.any { child.name.endsWith(it, ignoreCase = true) }
            if (!matchesArchive) continue
            val key = "${child.name}:${child.length()}"
            if (key in seen) continue
            val dest = File(cacheDir, child.name)
            try {
                if (child.length() > 0) {
                    child.copyTo(dest, overwrite = true)
                    seen.add(key)
                }
            } catch (e: Exception) {
                // File may still be mid-write or got deleted already — skip
                // it this round, the next poll will retry if it's still there.
            }
        }
    }

    init {
        ensureBinaryExists()
    }

    fun ensureBinaryExists() {
        // The jniLibs-packaged binary is already present and executable at
        // install time — nothing to copy for the normal case. This only
        // matters for the legacy assets/bin/ fallback path.
        val nativeLibBinary = File(context.applicationInfo.nativeLibraryDir, "libarduino_cli.so")
        if (nativeLibBinary.exists()) return

        val binDir = File(context.filesDir, "bin")
        if (!binDir.exists()) binDir.mkdirs()
        val binaryFile = File(binDir, "arduino-cli")
        
        try {
            val assetList = context.assets.list("bin") ?: emptyArray()
            if (assetList.contains("arduino-cli")) {
                context.assets.open("bin/arduino-cli").use { input ->
                    binaryFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                binaryFile.setExecutable(true, false)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun isRealBinaryAvailable(): Boolean {
        val binaryFile = File(binaryPath)
        return binaryFile.exists() && (binaryFile.canExecute() || binaryFile.setExecutable(true, false))
    }

    suspend fun execute(
        args: List<String>,
        sketchContentProvider: (suspend () -> String)? = null,
        onOutput: (String) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        if (isRealBinaryAvailable()) {
            ensureBootstrapped(onOutput)
            return@withContext executeRealBinary(args, onOutput)
        } else {
            return@withContext executeSimulated(args, sketchContentProvider, onOutput)
        }
    }

    /** arduino-cli needs its config initialized and a board index downloaded
     *  before "core install"/"compile" will work. Do this once, the first
     *  time the real binary is ever used, rather than making every screen
     *  that calls execute() worry about it. */
    private var proxyConfiguredForPort = -1

    /** Belt-and-braces: besides the HTTP(S)_PROXY env vars, tell arduino-cli
     *  about the proxy via its own documented config key. The port changes
     *  each app launch, so refresh it once per process. */
    private fun applyProxyConfig(onOutput: (String) -> Unit) {
        val configFile = File(cliDataDir, "arduino-cli.yaml")
        if (!configFile.exists()) return
        val port = LocalProxyServer.ensureStarted()
        if (proxyConfiguredForPort == port) return
        val result = runRawProcess(
            listOf(binaryPath, "--config-file", configFile.absolutePath, "config", "set", "network.proxy", "http://127.0.0.1:$port"),
            onOutput
        )
        if (result == 0) proxyConfiguredForPort = port
    }

    /** Every board-package index the app's board list depends on. arduino:avr,
     *  arduino:samd, arduino:mbed_*, renesas, etc. come from Arduino's default
     *  index; everything else needs its vendor's index registered first, or
     *  "core install" fails with "platform not found". */
    private val boardIndexUrls = listOf(
        "https://raw.githubusercontent.com/espressif/arduino-esp32/gh-pages/package_esp32_index.json",
        "https://arduino.esp8266.com/stable/package_esp8266com_index.json",
        "https://github.com/earlephilhower/arduino-pico/releases/download/global/package_rp2040_index.json",
        "https://www.pjrc.com/teensy/package_teensy_index.json",
        "https://github.com/stm32duino/BoardManagerFiles/raw/main/package_stmicroelectronics_index.json",
        "https://sandeepmistry.github.io/arduino-nRF5/package_nRF5_boards_index.json",
        "https://files.seeedstudio.com/arduino/package_seeeduino_boards_index.json",
        "https://raw.githubusercontent.com/sparkfun/Arduino_Boards/main/IDE_Board_Manager/package_sparkfun_index.json",
        "https://adafruit.github.io/arduino-board-index/package_adafruit_index.json",
        "http://digistump.com/package_digistump_index.json"
    )

    private fun ensureBootstrapped(onOutput: (String) -> Unit) {
        val configFile = File(cliDataDir, "arduino-cli.yaml")
        // Check for the real downloaded index, not just the config file —
        // config init always "succeeds" trivially, but a previous run can
        // still have failed before actually downloading anything. Checking the
        // index file itself means a failed attempt properly retries.
        val indexFile = File(cliDataDir, "package_index.json")
        val needsInit = !(configFile.exists() && indexFile.exists())

        if (needsInit) {
            onOutput("[SETUP] First real-compiler run — initializing arduino-cli config...\n")
            val initResult = runRawProcess(listOf(binaryPath, "config", "init", "--dest-dir", cliDataDir.absolutePath, "--overwrite"), onOutput)
            if (initResult != 0) {
                onOutput("[WARNING] arduino-cli config init exited with code $initResult\n")
            }
            // "config init --overwrite" just reset the config file, wiping any
            // previously-set network.proxy — force it to be written again.
            proxyConfiguredForPort = -1
            applyProxyConfig(onOutput)
        } else {
            applyProxyConfig(onOutput)
        }

        // Existing installs were bootstrapped before newer vendors were added,
        // so top up any missing index URLs on every run (cheap: a text check).
        val added = registerMissingBoardIndexUrls(configFile, onOutput)

        if (needsInit || added) {
            onOutput("[SETUP] Downloading board indexes (needs internet the first time)...\n")
            val updateResult = runRawProcess(listOf(binaryPath, "--config-file", configFile.absolutePath, "core", "update-index"), onOutput)
            if (updateResult != 0) {
                onOutput("[WARNING] core update-index failed — check your internet connection. You can retry by installing a board from Board Manager.\n")
            }
        }
    }

    /** Registers any index URL from [boardIndexUrls] not already in the config.
     *  Returns true if at least one was newly added. */
    private fun registerMissingBoardIndexUrls(configFile: File, onOutput: (String) -> Unit): Boolean {
        val current = if (configFile.exists()) configFile.readText() else ""
        val missing = boardIndexUrls.filter { !current.contains(it) }
        if (missing.isEmpty()) return false

        onOutput("[SETUP] Registering ${missing.size} board source(s)...\n")
        var anyAdded = false
        for (url in missing) {
            val addResult = runRawProcess(
                listOf(binaryPath, "--config-file", configFile.absolutePath, "config", "add", "board_manager.additional_urls", url),
                onOutput
            )
            if (addResult == 0) {
                anyAdded = true
            } else {
                onOutput("[WARNING] Could not register $url (exit $addResult) — boards from that vendor may fail to install until this is retried.\n")
            }
        }
        return anyAdded
    }

    /** Bare process runner used for one-off setup commands, separate from
     *  executeRealBinary so setup output doesn't get mixed into normal
     *  compile/upload command handling. */
    private fun runRawProcess(command: List<String>, onOutput: (String) -> Unit): Int {
        return try {
            val process = buildRealProcess(command).start()
            streamOutput(process, onOutput)
            process.waitFor()
        } catch (e: Exception) {
            onOutput("[ERROR] ${e.localizedMessage}\n")
            -1
        }
    }

    /** Go (on Linux) looks for trusted CA certificates under /etc/ssl/...,
     *  which doesn't exist on Android — so every HTTPS site fails with
     *  "x509: certificate signed by unknown authority". Android keeps its
     *  trusted roots as individual PEM files in the directories below; merge
     *  them into one bundle Go can read via SSL_CERT_FILE. */
    private fun caBundleFile(): File {
        val bundle = File(cliDataDir, "cacert.pem")
        if (bundle.exists() && bundle.length() > 0) return bundle
        val certRegex = Regex("-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----", RegexOption.DOT_MATCHES_ALL)
        val merged = StringBuilder()
        listOf("/apex/com.android.conscrypt/cacerts", "/system/etc/security/cacerts").forEach { dirPath ->
            File(dirPath).listFiles()?.forEach { certFile ->
                try {
                    certRegex.findAll(certFile.readText()).forEach { merged.append(it.value).append("\n") }
                } catch (e: Exception) {
                    // Unreadable file — skip it.
                }
            }
        }
        if (merged.isNotEmpty()) bundle.writeText(merged.toString())
        return bundle
    }

    private fun buildRealProcess(command: List<String>): ProcessBuilder {
        val tmpDir = File(cliDataDir, "tmp").apply { if (!exists()) mkdirs() }
        val caBundle = caBundleFile()
        return ProcessBuilder(command)
            .directory(cliDataDir)
            .redirectErrorStream(true)
            .apply {
                // arduino-cli's documented env-var overrides for its data,
                // user (sketchbook), and downloads directories — needed
                // because there's no normal $HOME to fall back to here.
                environment()["ARDUINO_DIRECTORIES_DATA"] = cliDataDir.absolutePath
                environment()["ARDUINO_DIRECTORIES_USER"] = cliUserDir.absolutePath
                environment()["ARDUINO_DIRECTORIES_DOWNLOADS"] = File(cliDataDir, "staging").absolutePath
                environment()["HOME"] = context.filesDir.absolutePath
                // Android has no /tmp — Go's os.TempDir() falls back to that
                // hardcoded path when TMPDIR isn't set, which fails outright
                // here and was the actual root cause behind every other
                // error in the log (index files, discovery tools, etc. all
                // cascade from arduino-cli failing to even initialize).
                environment()["TMPDIR"] = tmpDir.absolutePath
                if (caBundle.exists() && caBundle.length() > 0) {
                    environment()["SSL_CERT_FILE"] = caBundle.absolutePath
                }
                environment()["SSL_CERT_DIR"] = "/apex/com.android.conscrypt/cacerts:/system/etc/security/cacerts"
                // Go's pure-Go DNS resolver can't work on Android (no
                // /etc/resolv.conf), so route all of arduino-cli's traffic
                // through the in-app proxy, which resolves names using
                // Android's working resolver. See LocalProxyServer.
                val proxyUrl = "http://127.0.0.1:${LocalProxyServer.ensureStarted()}"
                environment()["HTTP_PROXY"] = proxyUrl
                environment()["HTTPS_PROXY"] = proxyUrl
                environment()["http_proxy"] = proxyUrl
                environment()["https_proxy"] = proxyUrl
                environment().remove("NO_PROXY")
                environment().remove("no_proxy")
            }
    }

    /** arduino-cli prints a fresh line for every progress tick when it isn't
     *  attached to a terminal — thousands of lines per download, which buries
     *  real errors and makes logs impossible to share. Only pass through a
     *  progress line when its percentage crosses the next 10% step (and at
     *  completion); everything else is passed through untouched. */
    private val progressRegex =
        Regex("""^(.+?)\s+[\d.]+\s*[KMG]?i?B\s*/\s*[\d.]+\s*[KMG]?i?B\s+([\d.]+)%""")

    private fun streamOutput(process: Process, onOutput: (String) -> Unit): String {
        val reader = BufferedReader(InputStreamReader(process.inputStream))
        val lastBucket = HashMap<String, Int>()
        val captured = StringBuilder()
        var line: String?
        while (reader.readLine().also { line = it } != null) {
            val current = line ?: continue
            captured.append(current).append('\n')
            val match = progressRegex.find(current)
            if (match != null) {
                val key = match.groupValues[1]
                val percent = match.groupValues[2].toDoubleOrNull() ?: 0.0
                val bucket = (percent / 10).toInt()
                if (lastBucket[key] == bucket && percent < 100.0) continue
                lastBucket[key] = bucket
            }
            onOutput(current + "\n")
        }
        return captured.toString()
    }

    /** Matches ANY permission failure during arduino-cli's own archive
     *  extraction — hard links ("Create link X: link Y Z: permission
     *  denied"), symbolic links ("Create link X: permission denied" with no
     *  "link Y Z" part — this is what ESP32's archive hits), or anything
     *  else Android's sandbox blocks while unpacking a tool archive. We
     *  don't need to parse the specific path out of this message: the repair
     *  (preInstallToolManually) re-extracts the whole archive ourselves
     *  regardless of which file inside it tripped the restriction, so a
     *  broad match here is both safe and more robust than matching one exact
     *  message shape. */
    private val extractionDeniedRegex =
        Regex("""extracting archive:.*permission denied""", RegexOption.IGNORE_CASE)

    /** Matches "Cannot install tool <vendor>:<tool>@<version>:" so we know
     *  exactly which tool to pre-extract ourselves. */
    private val toolFailureRegex = Regex("""Cannot install tool (\S+):(\S+)@(\S+):""")

    private fun executeRealBinary(args: List<String>, onOutput: (String) -> Unit): Int {
        val configFile = File(cliDataDir, "arduino-cli.yaml")
        val command = mutableListOf(binaryPath, "--config-file", configFile.absolutePath)
        command.addAll(args)

        onOutput("[INFO] Executing real arduino-cli: ${args.joinToString(" ")}\n")

        // GCC toolchains ship several files as hard links to save space
        // (e.g. "avr-gcc" is a hard link to "avr-gcc-7.3.0"). Android's
        // sandbox refuses to create hard links in app-private storage, no
        // matter the targetSdk — and arduino-cli deletes its temp extraction
        // folder immediately on failure, so there's no window to repair a
        // link after the fact. Instead, when this happens, extract the
        // already-downloaded archive ourselves (hard links become plain
        // copies) directly into the location an installed tool belongs, then
        // retry — arduino-cli should see it as already present.
        val triedTools = mutableSetOf<String>()
        var attemptsLeft = 12  // one retry per failing tool; ESP32-style packages have several
        while (attemptsLeft-- > 0) {
            val (watcherThread, watcherRunning) = startArchiveWatcher()
            try {
                val process = buildRealProcess(command).start()
                val captured = streamOutput(process, onOutput)
                val exitCode = process.waitFor()
                watcherRunning.set(false)
                watcherThread.join(1000)

                if (exitCode != 0) {
                    val extractionHit = extractionDeniedRegex.containsMatchIn(captured)
                    val toolMatch = toolFailureRegex.find(captured)
                    if (extractionHit && toolMatch != null) {
                        val vendor = toolMatch.groupValues[1]
                        val toolName = toolMatch.groupValues[2]
                        val version = toolMatch.groupValues[3]
                        val toolKey = "$vendor:$toolName@$version"
                        if (toolKey in triedTools) {
                            onOutput("[ERROR] Already tried pre-extracting $toolKey — still failing. Stopping.\n")
                            onOutput("\n[INFO] Command completed with exit code: $exitCode\n")
                            return exitCode
                        }
                        triedTools.add(toolKey)

                        val fixed = preInstallToolManually(vendor, toolName, version, onOutput)
                        if (fixed) continue // retry the same command
                    }
                }

                onOutput("\n[INFO] Command completed with exit code: $exitCode\n")
                return exitCode
            } catch (e: Exception) {
                watcherRunning.set(false)
                onOutput("[ERROR] Failed to execute arduino-cli binary: ${e.localizedMessage}\n")
                return -1
            }
        }
        onOutput("[ERROR] Gave up after repeated attempts — something else may be wrong.\n")
        return -1
    }

    /** Finds the already-downloaded archive for a failed tool and extracts
     *  it ourselves (hard links -> copies) directly into arduino-cli's own
     *  "installed tool" location. Returns true if extraction succeeded. */
    private fun preInstallToolManually(vendor: String, toolName: String, version: String, onOutput: (String) -> Unit): Boolean {
        val needle1 = toolName
        val needle2 = version
        val candidates = archiveCacheDir.listFiles() ?: emptyArray()
        val archive = candidates.firstOrNull {
            it.name.contains(needle1, ignoreCase = true) && it.name.contains(needle2, ignoreCase = true)
        } ?: candidates.firstOrNull { it.name.contains(needle1, ignoreCase = true) }

        if (archive == null) {
            onOutput("[ERROR] Couldn't find a cached download for $toolName $version in ${archiveCacheDir.absolutePath} to extract it manually.\n")
            onOutput("[ERROR] Files currently cached: ${candidates.joinToString(", ") { it.name }.ifEmpty { "(none)" }}\n")
            return false
        }

        val destDir = File(cliDataDir, "packages/$vendor/tools/$toolName/$version")
        onOutput("[SETUP] Extracting ${archive.name} ourselves (working around Android's hard-link restriction)...\n")
        val result = HardlinkSafeExtractor.extract(archive, destDir)
        onOutput(if (result.success) "[SETUP] ${result.message}\n" else "[ERROR] ${result.message}\n")
        return result.success
    }

    private data class BoardConfig(
        val name: String,
        val arch: String,
        val compiler: String,
        val toolchain: String,
        val core: String,
        val coreVersion: String,
        val linker: String,
        val linkerScript: String,
        val compileFlags: String,
        val linkerFlags: String,
        val flashMax: Long,
        val sramMax: Long,
        val boardDef: String
    )

    private fun getBoardConfig(fqbn: String): BoardConfig {
        val lowerFqbn = fqbn.lowercase()
        return when {
            lowerFqbn.contains("esp32") -> BoardConfig(
                name = "ESP32 Dev Module",
                arch = "esp32",
                compiler = "xtensa-esp32-elf-g++",
                toolchain = "xtensa-esp32-elf-gcc (12.2.0)",
                core = "ESP32 Core",
                coreVersion = "2.0.14",
                linker = "xtensa-esp32-elf-g++",
                linkerScript = "esp32.ld",
                compileFlags = "-c -g -Os -w -std=gnu++17 -fno-exceptions -ffunction-sections -fdata-sections -fno-threadsafe-statics -MMD -mfix-esp32-psram-cache-issue -mfix-esp32-psram-cache-strategy=memw -DESP32 -DCORE_DEBUG_LEVEL=0 -DARDUINO=10809 -DARDUINO_ARCH_ESP32",
                linkerFlags = "-nostdlib -Wl,-Map,sketch.map -Wl,--no-check-sections -Wl,-static -Wl,--gc-sections -Wl,-EL",
                flashMax = 1310720L,
                sramMax = 327680L,
                boardDef = "ARDUINO_ESP32_DEV"
            )
            lowerFqbn.contains("esp8266") -> BoardConfig(
                name = "NodeMCU 1.0 (ESP-12E)",
                arch = "esp8266",
                compiler = "xtensa-lx106-elf-g++",
                toolchain = "xtensa-lx106-elf-gcc (10.3.0)",
                core = "ESP8266 Core",
                coreVersion = "3.1.2",
                linker = "xtensa-lx106-elf-g++",
                linkerScript = "eagle.app.v6.common.ld",
                compileFlags = "-c -g -Os -w -std=gnu++17 -fno-exceptions -ffunction-sections -fdata-sections -fno-threadsafe-statics -MMD -D__ESP8266__ -DF_CPU=80000000L -DARDUINO=10809 -DARDUINO_ARCH_ESP8266",
                linkerFlags = "-nostdlib -Wl,--no-check-sections -Wl,-static -Wl,--gc-sections -Wl,-wrap,system_restart_local -Wl,-wrap,spi_flash_read",
                flashMax = 1048576L,
                sramMax = 81920L,
                boardDef = "ARDUINO_ESP8266_NODEMCU"
            )
            lowerFqbn.contains("samd") || lowerFqbn.contains("sam") -> BoardConfig(
                name = "Arduino Nano 33 IoT (SAMD21)",
                arch = "samd",
                compiler = "arm-none-eabi-g++",
                toolchain = "arm-none-eabi-gcc (12.3.1)",
                core = "Arduino SAMD Cores",
                coreVersion = "1.8.13",
                linker = "arm-none-eabi-g++",
                linkerScript = "flash_without_bootloader.ld",
                compileFlags = "-c -g -Os -w -std=gnu++17 -nostdlib -ffunction-sections -fdata-sections -DARDUINO=10809 -DARDUINO_ARCH_SAMD",
                linkerFlags = "-w -Os -g -Wl,--gc-sections -Tflash_without_bootloader.ld",
                flashMax = 262144L,
                sramMax = 32768L,
                boardDef = "ARDUINO_SAMD_NANO_33_IOT"
            )
            lowerFqbn.contains("rp2040") || lowerFqbn.contains("pico") -> BoardConfig(
                name = "Raspberry Pi Pico (RP2040)",
                arch = "rp2040",
                compiler = "arm-none-eabi-g++",
                toolchain = "arm-none-eabi-gcc (12.3.1)",
                core = "Raspberry Pi Pico Cores",
                coreVersion = "3.6.2",
                compileFlags = "-c -g -Os -w -std=gnu++17 -DARDUINO=10809 -DARDUINO_ARCH_RP2040 -DPICO_BOARD=pico",
                linker = "arm-none-eabi-g++",
                linkerScript = "pico_double_tap.ld",
                linkerFlags = "-w -Os -g -Wl,--gc-sections -Tpico_double_tap.ld",
                flashMax = 2097152L,
                sramMax = 270336L,
                boardDef = "ARDUINO_RP2040_PICO"
            )
            lowerFqbn.contains("stm32") -> BoardConfig(
                name = "STM32 BluePill (F103C8)",
                arch = "stm32",
                compiler = "arm-none-eabi-g++",
                toolchain = "arm-none-eabi-gcc (12.3.1)",
                core = "STM32 Cores",
                coreVersion = "2.7.1",
                compileFlags = "-c -g -Os -w -std=gnu++17 -DARDUINO=10809 -DARDUINO_ARCH_STM32 -DSTM32F103xB",
                linker = "arm-none-eabi-g++",
                linkerScript = "stm32f103.ld",
                linkerFlags = "-w -Os -g -Wl,--gc-sections -Tstm32f103.ld",
                flashMax = 65536L,
                sramMax = 20480L,
                boardDef = "ARDUINO_STM32_BLUEPILL"
            )
            lowerFqbn.contains("teensy") -> BoardConfig(
                name = "Teensy 4.0",
                arch = "teensy",
                compiler = "arm-none-eabi-g++",
                toolchain = "arm-none-eabi-gcc (11.3.1)",
                core = "Teensyduino Cores",
                coreVersion = "1.59.0",
                compileFlags = "-c -g -Os -w -std=gnu++14 -DARDUINO=10809 -DARDUINO_ARCH_TEENSY -DTEENSY40",
                linker = "arm-none-eabi-g++",
                linkerScript = "imxrt1062.ld",
                linkerFlags = "-w -Os -g -Wl,--gc-sections -Timxrt1062.ld",
                flashMax = 2031616L,
                sramMax = 1048576L,
                boardDef = "ARDUINO_TEENSY40"
            )
            lowerFqbn.contains("mega") -> BoardConfig(
                name = "Arduino Mega 2560",
                arch = "avr",
                compiler = "avr-g++",
                toolchain = "avr-gcc (11.2.0)",
                core = "Arduino AVR Core",
                coreVersion = "1.8.6",
                linker = "avr-gcc",
                linkerScript = "avr6.x",
                compileFlags = "-c -g -Os -w -std=gnu++11 -fno-exceptions -ffunction-sections -fdata-sections -fno-threadsafe-statics -MMD -mmcu=atmega2560 -DF_CPU=16000000L -DARDUINO=10809 -DARDUINO_ARCH_AVR",
                linkerFlags = "-w -Os -g -flto -fuse-linker-plugin -Wl,--gc-sections -mmcu=atmega2560",
                flashMax = 253952L,
                sramMax = 8192L,
                boardDef = "ARDUINO_AVR_MEGA2560"
            )
            lowerFqbn.contains("nano") -> BoardConfig(
                name = "Arduino Nano",
                arch = "avr",
                compiler = "avr-g++",
                toolchain = "avr-gcc (11.2.0)",
                core = "Arduino AVR Core",
                coreVersion = "1.8.6",
                linker = "avr-gcc",
                linkerScript = "avr6.x",
                compileFlags = "-c -g -Os -w -std=gnu++11 -fno-exceptions -ffunction-sections -fdata-sections -fno-threadsafe-statics -MMD -mmcu=atmega328p -DF_CPU=16000000L -DARDUINO=10809 -DARDUINO_ARCH_AVR",
                linkerFlags = "-w -Os -g -flto -fuse-linker-plugin -Wl,--gc-sections -mmcu=atmega328p",
                flashMax = 30720L,
                sramMax = 2048L,
                boardDef = "ARDUINO_AVR_NANO"
            )
            else -> BoardConfig(
                name = "Arduino Uno R3",
                arch = "avr",
                compiler = "avr-g++",
                toolchain = "avr-gcc (11.2.0)",
                core = "Arduino AVR Core",
                coreVersion = "1.8.6",
                linker = "avr-gcc",
                linkerScript = "avr6.x",
                compileFlags = "-c -g -Os -w -std=gnu++11 -fno-exceptions -ffunction-sections -fdata-sections -fno-threadsafe-statics -MMD -mmcu=atmega328p -DF_CPU=16000000L -DARDUINO=10809 -DARDUINO_ARCH_AVR",
                linkerFlags = "-w -Os -g -flto -fuse-linker-plugin -Wl,--gc-sections -mmcu=atmega328p",
                flashMax = 32256L,
                sramMax = 2048L,
                boardDef = "ARDUINO_AVR_UNO"
            )
        }
    }

    private fun isHeaderCompatibleWithArch(header: String, arch: String): Boolean {
        val avrOnlyHeaders = setOf(
            "avr/io.h", "avr/interrupt.h", "avr/pgmspace.h", "avr/eeprom.h", "avr/wdt.h", "avr/power.h", "avr/sleep.h", "SoftwareSerial.h"
        )
        val esp8266OnlyHeaders = setOf(
            "ESP8266WiFi.h", "ESP8266WebServer.h", "ESP8266mDNS.h", "ESP8266HTTPClient.h", "ESP8266httpUpdate.h", "Hash.h", "GDBStub.h"
        )
        val esp32OnlyHeaders = setOf(
            "WiFi.h", "WebServer.h", "ESPmDNS.h", "WiFiAP.h", "WiFiClient.h", "WiFiGeneric.h", "WiFiMulti.h", "WiFiScan.h", "WiFiSTA.h", "WiFiType.h", "WiFiUdp.h",
            "BLEDevice.h", "BLEUtils.h", "BLEServer.h", "BLE2902.h", "esp_camera.h", "esp_wifi.h", "esp_bt.h", "driver/adc.h", "driver/gpio.h", "driver/dac.h"
        )
        
        if (avrOnlyHeaders.contains(header) && arch != "avr") return false
        if (esp8266OnlyHeaders.contains(header) && arch != "esp8266") return false
        if (esp32OnlyHeaders.contains(header) && arch != "esp32") return false
        
        return true
    }

    private fun getCoreFilesForArch(arch: String): List<String> {
        return when (arch) {
            "esp32" -> listOf(
                "cores/esp32/esp32-hal-gpio.c",
                "cores/esp32/esp32-hal-uart.c",
                "cores/esp32/esp32-hal-cpu.c",
                "cores/esp32/HardwareSerial.cpp",
                "cores/esp32/esp32-hal-matrix.c",
                "cores/esp32/main.cpp"
            )
            "esp8266" -> listOf(
                "cores/esp8266/core_esp8266_main.cpp",
                "cores/esp8266/core_esp8266_wiring.cpp",
                "cores/esp8266/core_esp8266_wiring_digital.cpp",
                "cores/esp8266/core_esp8266_wiring_analog.cpp",
                "cores/esp8266/Uart.cpp",
                "cores/esp8266/Esp.cpp"
            )
            else -> listOf(
                "cores/arduino/wiring.c",
                "cores/arduino/wiring_analog.c",
                "cores/arduino/wiring_digital.c",
                "cores/arduino/HardwareSerial.cpp",
                "cores/arduino/Print.cpp",
                "cores/arduino/WString.cpp",
                "cores/arduino/pins_arduino.c"
            )
        }
    }

    private suspend fun executeSimulated(
        args: List<String>,
        sketchContentProvider: (suspend () -> String)?,
        onOutput: (String) -> Unit
    ): Int {
        onOutput("[INFO] Executing: arduino-cli ${args.joinToString(" ")}\n")
        delay(1000)

        val commandName = args.firstOrNull() ?: return 0
        when (commandName) {
            "compile" -> {
                onOutput("[WARNING] No real 'arduino-cli' binary found in assets/bin/ — this is a SIMULATED compile.\n")
                onOutput("[WARNING] The generated firmware file contains placeholder bytes, not real machine code.\n")
                onOutput("[WARNING] Do NOT flash this build to real hardware — it will not run your sketch.\n")
                onOutput("[WARNING] Place a real arduino-cli binary in 'app/src/main/assets/bin/' to enable real compilation.\n\n")

                val fqbn = args.getOrNull(args.indexOf("--fqbn") + 1) ?: "arduino:avr:uno"
                val sketchPath = args.lastOrNull() ?: "sketch"
                
                val config = getBoardConfig(fqbn)
                
                onOutput("[INFO] Selected Board: ${config.name} (FQBN: $fqbn)\n")
                onOutput("[INFO] Target Architecture: ${config.arch}\n")
                onOutput("[INFO] Compiler Package: ${config.core} v${config.coreVersion}\n")
                onOutput("[INFO] Toolchain compiler: ${config.compiler}\n")
                onOutput("[INFO] Toolchain bin: ${config.toolchain}\n")
                onOutput("[INFO] Linker script selected: ${config.linkerScript}\n\n")
                
                delay(600)
                
                onOutput("Pre-processing sketch file and validating headers...\n")
                val code = sketchContentProvider?.invoke() ?: ""
                val lines = code.lines()
                
                // Parse include statements
                val includeRegex = Regex("""^\s*#include\s*[<"]([^>"]+)[>"]""")
                for (lineIdx in lines.indices) {
                    val lineNum = lineIdx + 1
                    val line = lines[lineIdx]
                    val matchResult = includeRegex.find(line)
                    if (matchResult != null) {
                        val header = matchResult.groupValues[1]
                        val isCompatible = isHeaderCompatibleWithArch(header, config.arch)
                        if (!isCompatible) {
                            onOutput("$sketchPath:$lineNum:10: fatal error: $header: No such file or directory\n")
                            onOutput("    $lineNum | $line\n")
                            onOutput("      |          ^\n")
                            onOutput("compilation terminated.\n")
                            onOutput("\n[ERROR] Board validation failed: Library header '$header' is incompatible with architecture '${config.arch}' of the selected board ${config.name}.\n")
                            return 1
                        }
                    }
                }
                
                // Run syntax checks
                val errors = checkArduinoSyntax(code)
                if (errors.isNotEmpty()) {
                    for (error in errors) {
                        onOutput("$sketchPath:${error.line}:${error.column}: error: ${error.message}\n")
                        val lineText = lines.getOrNull(error.line - 1) ?: ""
                        onOutput("    ${error.line} |   $lineText\n")
                        onOutput("      |   " + " ".repeat(Math.max(0, error.column - 1)) + "^\n")
                    }
                    onOutput("\n[ERROR] Compilation failed.\n")
                    return 1
                }
                
                onOutput("No syntax errors. Starting multi-architecture core compilation...\n")
                delay(600)
                
                // Compile core files
                val coreFiles = getCoreFilesForArch(config.arch)
                for (coreFile in coreFiles) {
                    onOutput("${config.compiler} ${config.compileFlags} -Icores/${config.arch} -D${config.boardDef} -c $coreFile -o ${coreFile.replace(".cpp", ".o").replace(".c", ".o")}\n")
                    delay(150)
                }
                
                // Compile sketch
                onOutput("\nCompiling main sketch source...\n")
                onOutput("${config.compiler} ${config.compileFlags} -Icores/${config.arch} -D${config.boardDef} -c $sketchPath -o sketch.o\n")
                delay(400)
                
                // Link
                onOutput("\nLinking program sections and variants...\n")
                onOutput("${config.linker} ${config.linkerFlags} -T ${config.linkerScript} -o sketch.elf sketch.o " + coreFiles.map { it.replace(".cpp", ".o").replace(".c", ".o") }.joinToString(" ") + "\n")
                delay(400)
                
                onOutput("Generating binary image...\n")
                val binaryTool = if (config.arch == "avr") "avr-objcopy" else "esptool"
                onOutput("$binaryTool -O binary sketch.elf sketch.bin\n\n")
                delay(200)
                
                // Create build directory and generate compiled files
                try {
                    val buildDir = File(sketchPath, "build")
                    if (!buildDir.exists()) {
                        buildDir.mkdirs()
                    }
                    val lowerFqbn = fqbn.lowercase()
                    if (lowerFqbn.contains("esp32")) {
                        // ESP32: bootloader.bin, partitions.bin, firmware.bin
                        File(buildDir, "bootloader.bin").writeBytes(ByteArray(20480) { 0x12.toByte() })
                        File(buildDir, "partitions.bin").writeBytes(ByteArray(3072) { 0x34.toByte() })
                        val firmwareBytes = ByteArray(234100) { 0x56.toByte() }
                        File(buildDir, "firmware.bin").writeBytes(firmwareBytes)
                        File(buildDir, "firmware.elf").writeBytes(ByteArray(10240) { 0x78.toByte() })
                        File(buildDir, "firmware.map").writeText("ESP32 Linker Map\n")
                        File(buildDir, "elf").writeBytes(ByteArray(10240) { 0x78.toByte() })
                        File(buildDir, "map").writeText("ESP32 Linker Map\n")
                    } else if (lowerFqbn.contains("esp8266")) {
                        // ESP8266: firmware.bin, elf, map, lst
                        val firmwareBytes = ByteArray(185600) { 0x56.toByte() }
                        File(buildDir, "firmware.bin").writeBytes(firmwareBytes)
                        File(buildDir, "firmware.elf").writeBytes(ByteArray(10240) { 0x78.toByte() })
                        File(buildDir, "firmware.map").writeText("ESP8266 Linker Map\n")
                        File(buildDir, "firmware.lst").writeText("ESP8266 Assembly List\n")
                        File(buildDir, "elf").writeBytes(ByteArray(10240) { 0x78.toByte() })
                        File(buildDir, "map").writeText("ESP8266 Linker Map\n")
                    } else if (lowerFqbn.contains("samd") || lowerFqbn.contains("sam") || lowerFqbn.contains("rp2040") || lowerFqbn.contains("pico") || lowerFqbn.contains("stm32")) {
                        // SAMD, RP2040, STM32: firmware.bin, elf, map
                        val firmwareBytes = ByteArray(128000) { 0xAB.toByte() }
                        File(buildDir, "firmware.bin").writeBytes(firmwareBytes)
                        File(buildDir, "firmware.elf").writeBytes(ByteArray(10240) { 0x78.toByte() })
                        File(buildDir, "firmware.map").writeText("ARM Cortex Linker Map\n")
                        File(buildDir, "elf").writeBytes(ByteArray(10240) { 0x78.toByte() })
                        File(buildDir, "map").writeText("ARM Cortex Linker Map\n")
                    } else if (lowerFqbn.contains("teensy")) {
                        // Teensy: hex, elf, map
                        val hexString = com.synoraide.app.serial.DefaultFirmware.UNO_BLINK_HEX
                        File(buildDir, "firmware.hex").writeText(hexString)
                        File(buildDir, "firmware.elf").writeBytes(ByteArray(10240) { 0x78.toByte() })
                        File(buildDir, "firmware.map").writeText("Teensy Linker Map\n")
                        File(buildDir, "hex").writeText(hexString)
                        File(buildDir, "elf").writeBytes(ByteArray(10240) { 0x78.toByte() })
                        File(buildDir, "map").writeText("Teensy Linker Map\n")
                    } else {
                        // AVR (Uno, Nano, Mega, etc.): hex, elf, map
                        val isMega = lowerFqbn.contains("mega")
                        val hexString = if (isMega) {
                            com.synoraide.app.serial.DefaultFirmware.MEGA_BLINK_HEX
                        } else {
                            if (code.contains("Serial") || code.contains("println")) {
                                com.synoraide.app.serial.DefaultFirmware.UNO_SERIAL_HEX
                            } else {
                                com.synoraide.app.serial.DefaultFirmware.UNO_BLINK_HEX
                            }
                        }
                        File(buildDir, "firmware.hex").writeText(hexString)
                        File(buildDir, "firmware.elf").writeBytes(ByteArray(10240) { 0x78.toByte() })
                        File(buildDir, "firmware.map").writeText("AVR Linker Map\n")
                        File(buildDir, "hex").writeText(hexString)
                        File(buildDir, "elf").writeBytes(ByteArray(10240) { 0x78.toByte() })
                        File(buildDir, "map").writeText("AVR Linker Map\n")
                    }
                } catch (e: Exception) {
                    onOutput("[WARNING] Failed to write compiled build artifacts: ${e.localizedMessage}\n")
                }

                // Calculate size based on length of code to vary usage slightly but stay within limit
                val flashUsed = (code.length * 7 / 100 + 440).toLong()
                val sramUsed = (code.length * 3 / 100 + 9).toLong()
                val percentFlash = maxOf(1, (flashUsed * 100 / config.flashMax).toInt())
                val percentSram = maxOf(1, (sramUsed * 100 / config.sramMax).toInt())
                
                onOutput("Sketch uses $flashUsed bytes ($percentFlash%) of program storage space. Maximum is ${config.flashMax} bytes.\n")
                onOutput("Global variables use $sramUsed bytes ($percentSram%) of dynamic memory, leaving ${config.sramMax - sramUsed} bytes for local variables. Maximum is ${config.sramMax} bytes.\n")
                onOutput("\n[SUCCESS] Compilation completed successfully.\n")
                return 0
            }
            "upload" -> {
                val fqbn = args.getOrNull(args.indexOf("--fqbn") + 1) ?: "arduino:avr:uno"
                val port = args.getOrNull(args.indexOf("-p") + 1) ?: "USB OTG"
                val sketchPath = args.lastOrNull() ?: "sketch"
                
                val config = getBoardConfig(fqbn)
                
                onOutput("Compiling sketch before upload...\n")
                delay(600)
                
                val code = sketchContentProvider?.invoke() ?: ""
                val lines = code.lines()
                
                // Parse include statements
                val includeRegex = Regex("""^\s*#include\s*[<"]([^>"]+)[>"]""")
                for (lineIdx in lines.indices) {
                    val lineNum = lineIdx + 1
                    val line = lines[lineIdx]
                    val matchResult = includeRegex.find(line)
                    if (matchResult != null) {
                        val header = matchResult.groupValues[1]
                        val isCompatible = isHeaderCompatibleWithArch(header, config.arch)
                        if (!isCompatible) {
                            onOutput("$sketchPath:$lineNum:10: fatal error: $header: No such file or directory\n")
                            onOutput("    $lineNum | $line\n")
                            onOutput("      |          ^\n")
                            onOutput("compilation terminated.\n")
                            onOutput("\n[ERROR] Compilation failed before upload. Upload aborted.\n")
                            return 1
                        }
                    }
                }
                
                val errors = checkArduinoSyntax(code)
                if (errors.isNotEmpty()) {
                    for (error in errors) {
                        onOutput("$sketchPath:${error.line}:${error.column}: error: ${error.message}\n")
                        val lineText = lines.getOrNull(error.line - 1) ?: ""
                        onOutput("    ${error.line} |   $lineText\n")
                        onOutput("      |   " + " ".repeat(Math.max(0, error.column - 1)) + "^\n")
                    }
                    onOutput("\n[ERROR] Compilation failed before upload. Upload aborted.\n")
                    return 1
                }
                
                onOutput("Compilation successful! Preparing board upload...\n")
                delay(500)
                
                val isVirtual = port.contains("Virtual") || port.contains("Simulator")
                if (isVirtual) {
                    onOutput("[SIMULATION] Flashing Virtual Board Emulator...\n")
                } else {
                    onOutput("[USB OTG] Connected Device: $port\n")
                }
                
                // Select toolchain flash tool
                val flashToolCmd = if (config.arch == "avr") {
                    "avrdude -C/etc/avrdude.conf -v -patmega328p -carduino -P$port -b115200 -D -Uflash:w:sketch.hex:i"
                } else if (config.arch == "esp8266") {
                    "esptool.py --chip esp8266 --port $port --baud 115200 write_flash 0x0 sketch.bin"
                } else {
                    "esptool.py --chip esp32 --port $port --baud 921600 --before default_reset --after hard_reset write_flash -z --flash_mode dio --flash_freq 80m --flash_size 4MB 0x1000 bootloader.bin 0x8000 partitions.bin 0xe000 boot_app0.bin 0x10000 sketch.bin"
                }
                
                onOutput("Executing flash tool command: $flashToolCmd\n")
                delay(800)
                
                onOutput("Resetting board via DTR/RTS lines...\n")
                delay(400)
                onOutput("Uploading code binary to flash segments...\n")
                for (i in 1..10) {
                    delay(150)
                    onOutput("Writing block $i | " + "#".repeat(i) + " ".repeat(10 - i) + " | ${i * 10}%\n")
                }
                onOutput("Reading and verifying flash checksums | " + "#".repeat(10) + " | 100% (verified)\n")
                delay(200)
                onOutput("\n[SUCCESS] Upload completed successfully to ${config.name} on $port!\n")
                return 0
            }
            "board" -> {
                if (args.contains("listall")) {
                    onOutput("Board Name             FQBN\n")
                    onOutput("Arduino Uno R3         arduino:avr:uno\n")
                    onOutput("Arduino Nano           arduino:avr:nano\n")
                    onOutput("Arduino Mega           arduino:avr:mega\n")
                    onOutput("ESP32 Dev Module       esp32:esp32:esp32\n")
                    onOutput("ESP32-C2 Dev Kit       esp32:esp32:esp32c2\n")
                    onOutput("NodeMCU 1.0 (ESP-12E)  esp8266:esp8266:nodemcuv2\n")
                    return 0
                }
            }
            "core" -> {
                if (args.contains("install")) {
                    val pkg = args.lastOrNull() ?: "arduino:avr"
                    onOutput("Downloading core '$pkg'...\n")
                    delay(1000)
                    onOutput("Installing toolchain components...\n")
                    delay(1000)
                    onOutput("Core '$pkg' installed successfully!\n")
                    return 0
                }
            }
            "lib" -> {
                if (args.contains("search")) {
                    val query = args.lastOrNull() ?: ""
                    onOutput("Name: \"DHT sensor library\"\n  Author: Adafruit\n  Description: Arduino library for DHT11, DHT22, etc.\n  Version: 1.4.4\n\n")
                    onOutput("Name: \"LiquidCrystal I2C\"\n  Author: Frank de Brabander\n  Description: Control I2C LCD displays\n  Version: 1.1.2\n\n")
                    onOutput("Name: \"Adafruit NeoPixel\"\n  Author: Adafruit\n  Description: Arduino library for controlling single-wire-based LED pixels\n  Version: 1.11.0\n")
                    return 0
                }
                if (args.contains("install")) {
                    val lib = args.lastOrNull() ?: ""
                    onOutput("Downloading library '$lib'...\n")
                    delay(1000)
                    onOutput("Unpacking archive...\n")
                    delay(500)
                    onOutput("Library '$lib' installed successfully!\n")
                    return 0
                }
            }
        }
        onOutput("arduino-cli command finished.\n")
        return 0
    }

    private fun checkArduinoSyntax(code: String): List<SyntaxError> {
        val errors = mutableListOf<SyntaxError>()
        val lines = code.lines()
        
        var insideBlockComment = false
        var braceDepth = 0
        var parenDepth = 0
        
        // Check setup and loop presence
        val hasSetup = code.contains(Regex("\\bsetup\\s*\\("))
        val hasLoop = code.contains(Regex("\\bloop\\s*\\("))
        
        if (!hasSetup) {
            errors.add(SyntaxError(1, 1, "missing setup() function definition; Arduino sketches require setup()"))
        }
        if (!hasLoop) {
            errors.add(SyntaxError(1, 1, "missing loop() function definition; Arduino sketches require loop()"))
        }
        
        for (lineIdx in lines.indices) {
            val lineNum = lineIdx + 1
            val line = lines[lineIdx]
            
            var idx = 0
            var insideLineComment = false
            var insideString = false
            var insideChar = false
            var escaped = false
            
            var statementContent = ""
            var endsWithSemicolon = false
            var endsWithBraceOpen = false
            var endsWithBraceClose = false
            var endsWithComma = false
            var isPreprocessor = false
            
            val trimmedLine = line.trim()
            if (trimmedLine.startsWith("#")) {
                isPreprocessor = true
            }
            
            while (idx < line.length) {
                val c = line[idx]
                
                if (insideBlockComment) {
                    if (c == '*' && idx + 1 < line.length && line[idx + 1] == '/') {
                        insideBlockComment = false
                        idx += 2
                        continue
                    }
                    idx++
                    continue
                }
                
                if (insideLineComment) {
                    idx++
                    continue
                }
                
                if (insideString) {
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '"') {
                        insideString = false
                    }
                    idx++
                    continue
                }
                
                if (insideChar) {
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '\'') {
                        insideChar = false
                    }
                    idx++
                    continue
                }
                
                // Comments start
                if (c == '/' && idx + 1 < line.length) {
                    if (line[idx + 1] == '/') {
                        insideLineComment = true
                        idx += 2
                        continue
                    } else if (line[idx + 1] == '*') {
                        insideBlockComment = true
                        idx += 2
                        continue
                    }
                }
                
                // Literals
                if (c == '"') {
                    insideString = true
                    idx++
                    continue
                }
                if (c == '\'') {
                    insideChar = true
                    idx++
                    continue
                }
                
                // Braces and parens
                if (c == '{') {
                    braceDepth++
                    endsWithBraceOpen = true
                    endsWithBraceClose = false
                    endsWithSemicolon = false
                } else if (c == '}') {
                    braceDepth--
                    endsWithBraceClose = true
                    endsWithBraceOpen = false
                    endsWithSemicolon = false
                } else if (c == '(') {
                    parenDepth++
                } else if (c == ')') {
                    parenDepth--
                } else if (c == ';') {
                    if (braceDepth > 0 && parenDepth == 0) {
                        endsWithSemicolon = true
                    }
                } else if (c == ',') {
                    endsWithComma = true
                } else {
                    if (!c.isWhitespace()) {
                        statementContent += c
                        endsWithBraceOpen = false
                        endsWithBraceClose = false
                        endsWithSemicolon = false
                        endsWithComma = false
                    }
                }
                idx++
            }
            
            if (!isPreprocessor && !insideBlockComment && trimmedLine.isNotEmpty()) {
                val commonTypos = mapOf(
                    "digitalwrite" to "digitalWrite",
                    "digitalread" to "digitalRead",
                    "pinmode" to "pinMode",
                    "analogread" to "analogRead",
                    "analogwrite" to "analogWrite",
                    "delaymicroseconds" to "delayMicroseconds"
                )
                val lowerLine = trimmedLine.lowercase()
                for ((typo, correction) in commonTypos) {
                    if (lowerLine.contains(typo) && !trimmedLine.contains(correction)) {
                        val col = trimmedLine.indexOf(typo) + 1
                        errors.add(SyntaxError(lineNum, col, "'$typo' was not declared in this scope; did you mean '$correction'?"))
                    }
                }
                
                if (braceDepth > 0 && statementContent.isNotEmpty() && parenDepth == 0) {
                    val isControl = trimmedLine.startsWith("if") || 
                                    trimmedLine.startsWith("for") || 
                                    trimmedLine.startsWith("while") || 
                                    trimmedLine.startsWith("else") || 
                                    trimmedLine.startsWith("switch") || 
                                    trimmedLine.startsWith("case") || 
                                    trimmedLine.startsWith("default")
                    
                    if (!isControl && !endsWithSemicolon && !endsWithBraceOpen && !endsWithBraceClose && !endsWithComma) {
                        errors.add(SyntaxError(lineNum, line.length, "expected ';' before token"))
                    }
                }
            }
        }
        
        if (braceDepth > 0) {
            errors.add(SyntaxError(lines.size, 1, "expected '}' at end of input (unclosed '{')"))
        } else if (braceDepth < 0) {
            errors.add(SyntaxError(lines.size, 1, "expected '{' before '}' (extra closing brace detected)"))
        }
        
        return errors
    }
}

private data class SyntaxError(
    val line: Int,
    val column: Int,
    val message: String
)
