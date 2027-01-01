package com.synoraide.app.data.repository

import android.content.Context
import android.os.Build
import android.os.Environment
import com.synoraide.app.data.database.Sketch
import com.synoraide.app.data.database.SketchDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.ZipInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SketchRepository(
    private val context: Context,
    private val sketchDao: SketchDao
) {
    val allSketches: Flow<List<Sketch>> = sketchDao.getAllSketches()

    fun getSketchesDir(): File {
        val externalDir = File(Environment.getExternalStorageDirectory(), "SynoraIDE/sketches")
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
        val fallbackDir = File(context.getExternalFilesDir(null), "sketches")
        if (!fallbackDir.exists()) {
            fallbackDir.mkdirs()
        }
        return fallbackDir
    }

    suspend fun createSketch(name: String, initialCode: String? = null): Sketch = withContext(Dispatchers.IO) {
        val baseName = name.trim().replace("\\s+".toRegex(), "_")
        val sketchesDir = getSketchesDir()

        // If a folder with this name already exists, uniquify instead of
        // silently sharing it with an existing sketch (which would make two
        // DB entries point at the same .ino file and clobber each other).
        var sanitizedName = baseName
        var sketchFolder = File(sketchesDir, sanitizedName)
        var suffixCount = 1
        while (sketchFolder.exists()) {
            sanitizedName = "${baseName}_$suffixCount"
            sketchFolder = File(sketchesDir, sanitizedName)
            suffixCount++
        }
        sketchFolder.mkdirs()

        val inoFile = File(sketchFolder, "$sanitizedName.ino")
        if (!inoFile.exists()) {
            val defaultCode = initialCode ?: """
void setup() {
  // put your setup code here, to run once:
  pinMode(LED_BUILTIN, OUTPUT);
}

void loop() {
  // put your main code here, to run repeatedly:
  digitalWrite(LED_BUILTIN, HIGH);
  delay(1000);
  digitalWrite(LED_BUILTIN, LOW);
  delay(1000);
}
""".trimIndent()
            inoFile.writeText(defaultCode)
        }

        val sketch = Sketch(
            name = sanitizedName,
            folderPath = sketchFolder.absolutePath,
            createdAt = System.currentTimeMillis(),
            lastModified = System.currentTimeMillis()
        )
        val id = sketchDao.insertSketch(sketch)
        sketch.copy(id = id.toInt())
    }

    suspend fun saveSketchCode(sketch: Sketch, code: String) = withContext(Dispatchers.IO) {
        val folder = File(sketch.folderPath)
        if (!folder.exists()) {
            folder.mkdirs()
        }
        val inoFile = File(folder, "${sketch.name}.ino")
        inoFile.writeText(code)
        sketchDao.updateSketch(sketch.copy(lastModified = System.currentTimeMillis()))
    }

    suspend fun loadSketchCode(sketch: Sketch): String = withContext(Dispatchers.IO) {
        val inoFile = File(File(sketch.folderPath), "${sketch.name}.ino")
        if (inoFile.exists()) {
            inoFile.readText()
        } else {
            ""
        }
    }

    suspend fun deleteSketch(sketch: Sketch) = withContext(Dispatchers.IO) {
        val folder = File(sketch.folderPath)
        if (folder.exists()) {
            folder.deleteRecursively()
        }
        sketchDao.deleteSketch(sketch)
    }

    /** Returns the renamed sketch, or null if the new name collides with an
     *  existing folder or the filesystem rename otherwise fails — in either
     *  case nothing is changed on disk or in the database. */
    suspend fun renameSketch(sketch: Sketch, newName: String): Sketch? = withContext(Dispatchers.IO) {
        val sanitizedNewName = newName.trim().replace("\\s+".toRegex(), "_")
        val oldFolder = File(sketch.folderPath)
        val newFolder = File(oldFolder.parentFile, sanitizedNewName)

        if (sanitizedNewName == sketch.name) return@withContext sketch
        if (newFolder.exists()) return@withContext null // name already taken
        if (!oldFolder.exists()) return@withContext null

        val oldIno = File(oldFolder, "${sketch.name}.ino")
        val newIno = File(oldFolder, "$sanitizedNewName.ino")
        if (oldIno.exists()) {
            if (!oldIno.renameTo(newIno)) return@withContext null
        }
        if (!oldFolder.renameTo(newFolder)) {
            // Roll back the .ino rename so we don't leave things half-renamed
            if (newIno.exists()) newIno.renameTo(oldIno)
            return@withContext null
        }

        val updatedSketch = sketch.copy(
            name = sanitizedNewName,
            folderPath = newFolder.absolutePath,
            lastModified = System.currentTimeMillis()
        )
        sketchDao.updateSketch(updatedSketch)
        updatedSketch
    }

    suspend fun duplicateSketch(sketch: Sketch, newName: String): Sketch = withContext(Dispatchers.IO) {
        val baseName = newName.trim().replace("\\s+".toRegex(), "_")
        val sketchesDir = getSketchesDir()

        // Uniquify the destination instead of overwriting an unrelated
        // sketch that happens to already have this name.
        var sanitizedNewName = baseName
        var newFolder = File(sketchesDir, sanitizedNewName)
        var suffixCount = 1
        while (newFolder.exists()) {
            sanitizedNewName = "${baseName}_$suffixCount"
            newFolder = File(sketchesDir, sanitizedNewName)
            suffixCount++
        }
        newFolder.mkdirs()

        val oldFolder = File(sketch.folderPath)
        if (oldFolder.exists()) {
            oldFolder.copyRecursively(newFolder, overwrite = true)
            val oldIno = File(newFolder, "${sketch.name}.ino")
            val newIno = File(newFolder, "$sanitizedNewName.ino")
            if (oldIno.exists()) {
                oldIno.renameTo(newIno)
            }
        }
        val duplicated = Sketch(
            name = sanitizedNewName,
            folderPath = newFolder.absolutePath,
            createdAt = System.currentTimeMillis(),
            lastModified = System.currentTimeMillis()
        )
        val id = sketchDao.insertSketch(duplicated)
        duplicated.copy(id = id.toInt())
    }

    suspend fun exportSketchToZip(sketch: Sketch): File = withContext(Dispatchers.IO) {
        val exportsDir = File(getSketchesDir().parentFile, "exports")
        if (!exportsDir.exists()) {
            exportsDir.mkdirs()
        }
        val zipFile = File(exportsDir, "${sketch.name}.zip")
        val folder = File(sketch.folderPath)
        
        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { out ->
            zipFolderRecursive(out, folder, sketch.name)
        }
        zipFile
    }

    private fun zipFolderRecursive(out: ZipOutputStream, folder: File, baseName: String) {
        val files = folder.listFiles() ?: return
        val buffer = ByteArray(2048)
        for (file in files) {
            if (file.isDirectory) {
                zipFolderRecursive(out, file, "$baseName/${file.name}")
            } else {
                out.putNextEntry(ZipEntry("$baseName/${file.name}"))
                BufferedInputStream(FileInputStream(file)).use { inStream ->
                    var count: Int
                    while (inStream.read(buffer).also { count = it } != -1) {
                        out.write(buffer, 0, count)
                    }
                }
                out.closeEntry()
            }
        }
    }

    suspend fun importSketchFromZip(context: Context, zipUri: Uri, zipFileName: String): Sketch = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "temp_unzip_${System.currentTimeMillis()}")
        if (!tempDir.exists()) {
            tempDir.mkdirs()
        }
        
        context.contentResolver.openInputStream(zipUri).use { inputStream ->
            if (inputStream != null) {
                ZipInputStream(BufferedInputStream(inputStream)).use { zipIn ->
                    var entry = zipIn.nextEntry
                    val buffer = ByteArray(2048)
                    while (entry != null) {
                        val entryFile = File(tempDir, entry.name)
                        if (entry.isDirectory) {
                            entryFile.mkdirs()
                        } else {
                            entryFile.parentFile?.mkdirs()
                            BufferedOutputStream(FileOutputStream(entryFile)).use { out ->
                                var count: Int
                                while (zipIn.read(buffer).also { count = it } != -1) {
                                    out.write(buffer, 0, count)
                                }
                            }
                        }
                        zipIn.closeEntry()
                        entry = zipIn.nextEntry
                    }
                }
            }
        }

        val tempFiles = tempDir.listFiles()
        val srcFolder = if (tempFiles != null && tempFiles.size == 1 && tempFiles[0].isDirectory) {
            tempFiles[0]
        } else {
            tempDir
        }

        val baseName = zipFileName.substringBeforeLast(".").trim().replace("\\s+".toRegex(), "_")
        var sanitizedName = if (srcFolder != tempDir) srcFolder.name else baseName
        if (sanitizedName.isBlank()) sanitizedName = "Imported_Sketch"

        val sketchesDir = getSketchesDir()
        var destFolder = File(sketchesDir, sanitizedName)
        var count = 1
        while (destFolder.exists()) {
            sanitizedName = "${baseName}_$count"
            destFolder = File(sketchesDir, sanitizedName)
            count++
        }

        destFolder.mkdirs()
        srcFolder.copyRecursively(destFolder, overwrite = true)
        tempDir.deleteRecursively()

        val inoFiles = destFolder.listFiles()?.filter { it.isFile && it.extension == "ino" } ?: emptyList()
        if (inoFiles.isNotEmpty()) {
            val firstIno = inoFiles[0]
            val expectedIno = File(destFolder, "$sanitizedName.ino")
            if (firstIno.name != expectedIno.name) {
                firstIno.renameTo(expectedIno)
            }
        } else {
            val expectedIno = File(destFolder, "$sanitizedName.ino")
            expectedIno.writeText("""
void setup() {
  // put your setup code here, to run once:
}

void loop() {
  // put your main code here, to run repeatedly:
}
            """.trimIndent())
        }

        val sketch = Sketch(
            name = sanitizedName,
            folderPath = destFolder.absolutePath,
            createdAt = System.currentTimeMillis(),
            lastModified = System.currentTimeMillis()
        )
        val id = sketchDao.insertSketch(sketch)
        sketch.copy(id = id.toInt())
    }

    suspend fun createBackup(sketch: Sketch, code: String) = withContext(Dispatchers.IO) {
        val backupsDir = File(getSketchesDir().parentFile, "backups/${sketch.name}")
        if (!backupsDir.exists()) {
            backupsDir.mkdirs()
        }
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val backupFile = File(backupsDir, "${sketch.name}_$timestamp.ino")
        backupFile.writeText(code)
    }

    suspend fun listBackups(sketch: Sketch): List<File> = withContext(Dispatchers.IO) {
        val backupsDir = File(getSketchesDir().parentFile, "backups/${sketch.name}")
        if (!backupsDir.exists()) return@withContext emptyList()
        backupsDir.listFiles()?.filter { it.isFile && it.name.endsWith(".ino") }?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    suspend fun restoreBackup(sketch: Sketch, backupFile: File): String = withContext(Dispatchers.IO) {
        val code = backupFile.readText()
        saveSketchCode(sketch, code)
        code
    }
}
