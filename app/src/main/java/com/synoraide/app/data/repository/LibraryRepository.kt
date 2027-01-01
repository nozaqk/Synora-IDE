package com.synoraide.app.data.repository

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import com.synoraide.app.data.database.LibraryDao
import com.synoraide.app.data.database.LibraryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

class LibraryRepository(
    private val context: Context,
    private val libraryDao: LibraryDao
) {
    val allLibrariesFlow: Flow<List<LibraryEntity>> = libraryDao.getAllLibrariesFlow()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun getLibrariesDir(): File {
        val externalDir = File(Environment.getExternalStorageDirectory(), "SynoraIDE/libraries")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (Environment.isExternalStorageManager()) {
                    if (!externalDir.exists()) externalDir.mkdirs()
                    if (externalDir.exists() && externalDir.canWrite()) return externalDir
                }
            } else {
                if (!externalDir.exists()) externalDir.mkdirs()
                if (externalDir.exists() && externalDir.canWrite()) return externalDir
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        val fallbackDir = File(context.getExternalFilesDir(null), "libraries")
        if (!fallbackDir.exists()) {
            fallbackDir.mkdirs()
        }
        return fallbackDir
    }

    suspend fun prepopulateIfNeeded() = withContext(Dispatchers.IO) {
        val count = libraryDao.getAllLibraries().size
        if (count == 0) {
            libraryDao.insertLibraries(LibraryDefinitions.ALL_DEFINITIONS)
        }
    }

    fun getLibrarySourceType(lib: LibraryEntity): String {
        if (lib.isImported) return "User Library"
        val name = lib.name
        val boardPackageLibs = setOf(
            "ESP8266WiFi", "ESP8266WebServer", "ESP8266mDNS", "Preferences", "WiFiClientSecure", "HTTPClient", "WebServer"
        )
        val builtInLibs = setOf(
            "Wire", "SPI", "LiquidCrystal", "Servo", "SD", "EEPROM"
        )
        return when {
            boardPackageLibs.contains(name) -> "Board Package Library"
            builtInLibs.contains(name) -> "Built-in Library"
            else -> "User Library"
        }
    }

    suspend fun searchLibraries(query: String, filter: String = "All", category: String = "All"): List<LibraryEntity> = withContext(Dispatchers.IO) {
        prepopulateIfNeeded()
        val all = libraryDao.getAllLibraries()
        
        // Filter and Search logic
        all.filter { lib ->
            val matchesSearch = query.isBlank() || 
                lib.name.contains(query, ignoreCase = true) ||
                lib.author.contains(query, ignoreCase = true) ||
                lib.description.contains(query, ignoreCase = true) ||
                lib.category.contains(query, ignoreCase = true) ||
                (lib.dependencies?.contains(query, ignoreCase = true) == true)

            val matchesCategory = category == "All" || lib.category == category

            val matchesFilter = when (filter) {
                "All" -> true
                "Installed" -> lib.isInstalled
                "Not Installed", "Missing" -> !lib.isInstalled
                "Updates Available", "Update Available" -> lib.isInstalled && lib.installedVersion != lib.version
                "Board Package Library" -> getLibrarySourceType(lib) == "Board Package Library"
                "User Library" -> getLibrarySourceType(lib) == "User Library"
                "Built-in Library" -> getLibrarySourceType(lib) == "Built-in Library"
                "Favorites" -> lib.isFavorite
                "Recently Installed" -> lib.isInstalled && lib.installTime != null
                else -> true
            }

            matchesSearch && matchesCategory && matchesFilter
        }.let { list ->
            if (filter == "Recently Installed") {
                list.sortedByDescending { it.installTime ?: 0L }
            } else {
                list.sortedBy { it.name }
            }
        }
    }

    suspend fun toggleFavorite(name: String, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        libraryDao.updateFavorite(name, isFavorite)
    }

    suspend fun installLibrary(library: LibraryEntity, onProgress: (Float, String) -> Unit) = withContext(Dispatchers.IO) {
        val libFolder = File(getLibrariesDir(), library.name.replace(" ", "_"))
        if (!libFolder.exists()) libFolder.mkdirs()

        val repoInfo = parseGitHubRepo(library.repositoryUrl)
        if (repoInfo == null) {
            onProgress(0.1f, "No GitHub source known for this library — writing local starter template instead...")
            writeStubLibrary(library, libFolder)
            onProgress(1.0f, "Starter template ready (not the real library — no source URL on file).")
        } else {
            val (owner, repo) = repoInfo
            try {
                onProgress(0.05f, "Looking up ${owner}/${repo} on GitHub...")
                val branch = fetchDefaultBranch(owner, repo) ?: "main"

                onProgress(0.15f, "Downloading real source from github.com/$owner/$repo ($branch)...")
                val zipBytes = downloadZip(owner, repo, branch)
                    ?: downloadZip(owner, repo, if (branch == "main") "master" else "main")
                    ?: throw IOException("Could not download a zip for either 'main' or 'master' branch.")

                onProgress(0.7f, "Extracting real library files...")
                libFolder.deleteRecursively()
                libFolder.mkdirs()
                extractLibraryZip(zipBytes, libFolder)

                onProgress(1.0f, "Installed real source for ${library.name}.")
            } catch (e: Exception) {
                // Be honest on failure — do not silently fall back to fake code
                // for a library whose real source we know exists but couldn't fetch.
                onProgress(0f, "Download failed: ${e.message ?: "network error"}")
                throw IOException("Failed to download real source for '${library.name}' from ${library.repositoryUrl}: ${e.message}", e)
            }
        }

        libraryDao.updateInstalledStatus(
            name = library.name,
            isInstalled = true,
            installedVersion = library.version,
            localFolderPath = libFolder.absolutePath,
            installTime = System.currentTimeMillis()
        )
    }

    /** Extracts "https://github.com/{owner}/{repo}" (with optional trailing
     *  slash, .git, or extra path segments) into an (owner, repo) pair. */
    private fun parseGitHubRepo(repositoryUrl: String?): Pair<String, String>? {
        val url = repositoryUrl?.trim()?.removeSuffix("/")?.removeSuffix(".git") ?: return null
        val match = Regex("""github\.com/([^/]+)/([^/]+)""").find(url) ?: return null
        val owner = match.groupValues[1]
        val repo = match.groupValues[2]
        if (owner.isBlank() || repo.isBlank()) return null
        return owner to repo
    }

    private fun fetchDefaultBranch(owner: String, repo: String): String? {
        return try {
            val request = Request.Builder()
                .url("https://api.github.com/repos/$owner/$repo")
                .header("Accept", "application/vnd.github+json")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                Regex(""""default_branch"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun downloadZip(owner: String, repo: String, branch: String): ByteArray? {
        return try {
            val request = Request.Builder()
                .url("https://codeload.github.com/$owner/$repo/zip/refs/heads/$branch")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.bytes()
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Unzips a GitHub codeload archive (which has one top-level
     *  "{repo}-{branch}/" folder) directly into destFolder, stripping that
     *  top-level folder so the library lands at the expected layout. */
    private fun extractLibraryZip(zipBytes: ByteArray, destFolder: File) {
        ZipInputStream(zipBytes.inputStream()).use { zipIn ->
            val buffer = ByteArray(4096)
            var entry = zipIn.nextEntry
            while (entry != null) {
                val relativePath = entry.name.substringAfter('/', missingDelimiterValue = "")
                if (relativePath.isNotBlank()) {
                    val outFile = File(destFolder, relativePath)
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { out ->
                            var count: Int
                            while (zipIn.read(buffer).also { count = it } != -1) {
                                out.write(buffer, 0, count)
                            }
                        }
                    }
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }
    }

    /** Last-resort placeholder used only when a library has no known GitHub
     *  source — clearly not the real library, just enough to let a sketch
     *  compile against its API shape. */
    private fun writeStubLibrary(library: LibraryEntity, libFolder: File) {
        val propertiesFile = File(libFolder, "library.properties")
        propertiesFile.writeText("""
            name=${library.name}
            version=${library.version}
            author=${library.author}
            maintainer=${library.author}
            sentence=${library.description}
            paragraph=${library.description}
            category=${library.category}
            architectures=*
            includes=${library.name.replace(" ", "")}.h
        """.trimIndent())

        val srcDir = File(libFolder, "src")
        if (!srcDir.exists()) srcDir.mkdirs()

        val headerName = "${library.name.replace(" ", "")}.h"
        val headerFile = File(srcDir, headerName)
        headerFile.writeText("""
            /*
              $headerName - STUB ONLY, not the real "${library.name}" library.
              No GitHub source URL was on file for this entry.
            */
            #ifndef ${library.name.replace(" ", "_").uppercase()}_H
            #define ${library.name.replace(" ", "_").uppercase()}_H

            #include "Arduino.h"

            class ${library.name.replace(" ", "")} {
              public:
                ${library.name.replace(" ", "")}();
                void begin();
                float readData();
            };

            #endif
        """.trimIndent())

        val cppFile = File(srcDir, "${library.name.replace(" ", "")}.cpp")
        cppFile.writeText("""
            #include "${headerName}"

            ${library.name.replace(" ", "")}::${library.name.replace(" ", "")}() {}

            void ${library.name.replace(" ", "")}::begin() {
                // STUB — real library source was not available.
            }

            float ${library.name.replace(" ", "")}::readData() {
                return 0.0; // STUB — not real sensor/library behavior.
            }
        """.trimIndent())
    }

    suspend fun installLibraryWithDependencies(library: LibraryEntity, onProgress: (Float, String) -> Unit) = withContext(Dispatchers.IO) {
        val toInstall = mutableListOf<LibraryEntity>()
        val visited = mutableSetOf<String>()
        
        suspend fun resolve(lib: LibraryEntity) {
            if (visited.contains(lib.name)) return
            visited.add(lib.name)
            
            lib.dependencies?.split(",")?.map { it.trim() }?.forEach { depName ->
                if (depName.isNotBlank()) {
                    val depLib = libraryDao.getLibraryByName(depName)
                    if (depLib != null && !depLib.isInstalled) {
                        resolve(depLib)
                    }
                }
            }
            
            // Check if already installed
            val currentInDb = libraryDao.getLibraryByName(lib.name)
            if (currentInDb == null || !currentInDb.isInstalled) {
                toInstall.add(lib)
            }
        }
        
        resolve(library)
        
        if (toInstall.isEmpty()) {
            onProgress(1.0f, "Library and all dependencies are already installed.")
            return@withContext
        }
        
        val total = toInstall.size
        toInstall.forEachIndexed { index, lib ->
            val startProgress = index.toFloat() / total
            val endProgress = (index + 1).toFloat() / total
            
            onProgress(startProgress, "Installing dependency [${index + 1}/$total]: ${lib.name}...")
            
            installLibrary(lib) { subProgress, status ->
                val overallProgress = startProgress + subProgress * (endProgress - startProgress)
                onProgress(overallProgress, "[${index + 1}/$total] ${lib.name}: $status")
            }
        }
    }

    suspend fun uninstallLibrary(library: LibraryEntity) = withContext(Dispatchers.IO) {
        val folderPath = library.localFolderPath ?: File(getLibrariesDir(), library.name.replace(" ", "_")).absolutePath
        val file = File(folderPath)
        if (file.exists()) {
            file.deleteRecursively()
        }

        if (library.isImported) {
            // Delete completely from database if it's custom imported
            libraryDao.deleteLibraryByName(library.name)
        } else {
            // Revert installed status to false for indexed libraries
            libraryDao.updateInstalledStatus(
                name = library.name,
                isInstalled = false,
                installedVersion = null,
                localFolderPath = null,
                installTime = null
            )
        }
    }

    // Custom Library Import from ZIP
    suspend fun importLibraryFromZip(uri: Uri, onProgress: (Float, String) -> Unit): LibraryEntity = withContext(Dispatchers.IO) {
        onProgress(0.1f, "Opening archive...")
        val resolver = context.contentResolver
        val inputStream = resolver.openInputStream(uri) ?: throw Exception("Failed to open selected file stream.")
        
        onProgress(0.3f, "Validating archive format...")
        val zipIn = ZipInputStream(inputStream)
        
        var hasLibraryProperties = false
        var hasHeaders = false
        var libraryPropertiesContent = ""
        var proposedLibraryName = ""

        // Find temporary or valid file names
        var entry = zipIn.nextEntry
        while (entry != null) {
            val entryName = entry.name
            if (entryName.endsWith("library.properties")) {
                hasLibraryProperties = true
                val reader = BufferedReader(InputStreamReader(zipIn))
                val contentBuilder = StringBuilder()
                var line: String? = reader.readLine()
                while (line != null) {
                    contentBuilder.append(line).append("\n")
                    // Do not close zipIn
                    line = reader.readLine()
                }
                libraryPropertiesContent = contentBuilder.toString()
            } else if (entryName.endsWith(".h")) {
                hasHeaders = true
            }
            
            if (proposedLibraryName.isEmpty()) {
                val segments = entryName.split("/")
                if (segments.isNotEmpty() && segments[0].isNotBlank()) {
                    proposedLibraryName = segments[0]
                }
            }
            zipIn.closeEntry()
            entry = zipIn.nextEntry
        }
        zipIn.close()

        // Validation checks
        if (!hasHeaders) {
            throw Exception("Validation Failed:\nThe archive does not contain any C++ header (.h) files. Arduino libraries must include code headers.")
        }

        var name = proposedLibraryName.trim().replace(".zip", "").replace("-master", "").replace("_master", "")
        if (name.isBlank()) name = "ImportedLibrary"
        var author = "Unknown Author"
        var version = "1.0.0"
        var description = "Custom imported library."
        var category = "Others"
        var dependencies = ""

        if (hasLibraryProperties && libraryPropertiesContent.isNotBlank()) {
            libraryPropertiesContent.lines().forEach { line ->
                val parts = line.split("=", limit = 2)
                if (parts.size == 2) {
                    val key = parts[0].trim()
                    val value = parts[1].trim()
                    when (key) {
                        "name" -> name = value
                        "author", "maintainer" -> author = value
                        "version" -> version = value
                        "sentence", "paragraph" -> description = value
                        "category" -> category = value
                        "depends" -> dependencies = value
                    }
                }
            }
        }

        onProgress(0.5f, "Found library: '$name' v$version")
        delay(400)

        // Check for duplicate installation
        val existing = libraryDao.getLibraryByName(name)
        if (existing != null && existing.isInstalled) {
            throw Exception("Duplicate Installation Failed:\nLibrary '$name' is already installed (version ${existing.installedVersion}). Uninstall it first to reinstall or update.")
        }

        onProgress(0.7f, "Extracting components...")
        val librariesDir = getLibrariesDir()
        val destFolder = File(librariesDir, name.replace(" ", "_"))
        if (destFolder.exists()) {
            destFolder.deleteRecursively()
        }
        destFolder.mkdirs()

        // Extract ZIP for real
        val cleanInStream = resolver.openInputStream(uri) ?: throw Exception("Failed to open clean extraction stream.")
        val extractZip = ZipInputStream(cleanInStream)
        var extractEntry = extractZip.nextEntry
        while (extractEntry != null) {
            val entryName = extractEntry.name
            // We strip off the top-level directory prefix of the zip (like LibName-master/) to make the folder neat
            val normalizedName = if (entryName.contains("/")) {
                entryName.substring(entryName.indexOf("/") + 1)
            } else {
                entryName
            }

            if (normalizedName.isNotBlank()) {
                val outFile = File(destFolder, normalizedName)
                if (extractEntry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    val fos = FileOutputStream(outFile)
                    val buffer = ByteArray(4096)
                    var len = extractZip.read(buffer)
                    while (len > 0) {
                        fos.write(buffer, 0, len)
                        len = extractZip.read(buffer)
                    }
                    fos.close()
                }
            }
            extractZip.closeEntry()
            extractEntry = extractZip.nextEntry
        }
        extractZip.close()

        // Double check library.properties exists, write one if missing
        val finalProperties = File(destFolder, "library.properties")
        if (!finalProperties.exists()) {
            finalProperties.writeText("""
                name=$name
                version=$version
                author=$author
                sentence=$description
                paragraph=$description
                category=$category
            """.trimIndent())
        }

        onProgress(0.9f, "Registering database entries...")
        delay(300)

        val importedLib = LibraryEntity(
            name = name,
            author = author,
            description = description,
            category = category,
            version = version,
            installedVersion = version,
            isInstalled = true,
            isFavorite = false,
            downloadCount = 0,
            compatibleBoards = "All",
            repositoryUrl = null,
            documentationUrl = null,
            dependencies = if (dependencies.isBlank()) null else dependencies,
            changelog = "Imported custom library archive.",
            license = "Proprietary / Other",
            isImported = true,
            localFolderPath = destFolder.absolutePath,
            installTime = System.currentTimeMillis()
        )

        libraryDao.insertOrUpdateLibrary(importedLib)
        onProgress(1.0f, "Imported successfully!")
        delay(300)

        importedLib
    }
}
