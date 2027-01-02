package com.synoraide.app.runner

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.Paths

/**
 * Extracts a toolchain archive (.tar.bz2 / .tar.gz / .zip-as-tar) ourselves,
 * in place of letting arduino-cli's own extractor run.
 *
 * Why this exists: GCC toolchains store several files as hard links to save
 * space (e.g. "avr-gcc" is a hard link to "avr-gcc-7.3.0"). Android's sandbox
 * refuses to create hard links inside an app's private storage — this is
 * enforced regardless of targetSdk — and arduino-cli deletes its temp
 * extraction folder immediately on failure, so there's no window to repair
 * the link after the fact. Extracting the archive ourselves and turning each
 * hard-link entry into a plain file copy sidesteps the restriction entirely.
 */
object HardlinkSafeExtractor {

    data class Result(val success: Boolean, val message: String)

    fun extract(archiveFile: File, destDir: File): Result {
        if (!archiveFile.exists()) {
            return Result(false, "Archive not found: ${archiveFile.absolutePath}")
        }
        if (destDir.exists()) destDir.deleteRecursively()
        destDir.parentFile?.mkdirs()

        // Extract into a staging folder first. arduino-cli removes the archive's
        // single top-level folder (e.g. "avr/") when it installs a tool, so the
        // files must land directly in destDir — without this, bin/avr-g++ ends up
        // one level too deep and the compile fails with "no such file or directory".
        val staging = File(destDir.parentFile, ".${destDir.name}.staging")
        if (staging.exists()) staging.deleteRecursively()
        staging.mkdirs()

        return try {
            val extracted = extractArchiveInto(archiveFile, staging)
            if (!extracted.success) return extracted

            val children = staging.listFiles()?.toList() ?: emptyList()
            val root = if (children.size == 1 && children[0].isDirectory) children[0] else staging

            destDir.mkdirs()
            root.listFiles()?.forEach { child ->
                val target = File(destDir, child.name)
                if (!child.renameTo(target)) {
                    child.copyRecursively(target, overwrite = true)
                }
            }
            Result(true, "Extracted ${archiveFile.name} to ${destDir.absolutePath}")
        } catch (e: Exception) {
            Result(false, "Extraction failed: ${e.localizedMessage}")
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun extractArchiveInto(archiveFile: File, destDir: File): Result {
        return try {
            val fileIn = BufferedInputStream(FileInputStream(archiveFile))
            val decompressed = when {
                archiveFile.name.endsWith(".tar.bz2") || archiveFile.name.endsWith(".tbz2") ->
                    BZip2CompressorInputStream(fileIn)
                archiveFile.name.endsWith(".tar.gz") || archiveFile.name.endsWith(".tgz") ->
                    GzipCompressorInputStream(fileIn)
                archiveFile.name.endsWith(".tar") -> fileIn
                else -> {
                    fileIn.close()
                    return Result(false, "Unsupported archive type: ${archiveFile.name}")
                }
            }

            TarArchiveInputStream(decompressed).use { tarIn ->
                // Entries referencing a link target not yet written are
                // deferred and retried after the main pass (tar entries are
                // normally ordered so the target comes first, but this
                // guards against archives that aren't — and against chained
                // links, e.g. "avr-g++" -> "avr-gcc" -> "avr-gcc-7.3.0").
                val pendingLinks = mutableListOf<Pair<TarArchiveEntry, File>>()

                var entry = tarIn.nextEntry
                while (entry != null) {
                    val currentEntry = entry
                    val outFile = safeResolve(destDir, currentEntry.name)
                    if (outFile == null) {
                        entry = tarIn.nextEntry
                        continue
                    }
                    when {
                        currentEntry.isDirectory -> outFile.mkdirs()
                        currentEntry.isSymbolicLink -> {
                            outFile.parentFile?.mkdirs()
                            try {
                                Files.createSymbolicLink(outFile.toPath(), Paths.get(currentEntry.linkName))
                            } catch (e: Exception) {
                                // Some Android filesystems also restrict
                                // symlinks in private storage — fall back to
                                // a copy of the resolved target if possible.
                                val target = resolveLinkTarget(destDir, outFile, currentEntry.linkName)
                                if (target != null) target.copyTo(outFile, overwrite = true)
                            }
                        }
                        currentEntry.isLink -> {
                            val target = resolveLinkTarget(destDir, outFile, currentEntry.linkName)
                            if (target != null) {
                                outFile.parentFile?.mkdirs()
                                target.copyTo(outFile, overwrite = true)
                                outFile.setExecutable(target.canExecute(), false)
                            } else {
                                pendingLinks.add(currentEntry to outFile)
                            }
                        }
                        else -> {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { out -> tarIn.copyTo(out) }
                            if (currentEntry.mode and 0b001001001 != 0) outFile.setExecutable(true, false)
                        }
                    }
                    entry = tarIn.nextEntry
                }

                // Retry deferred links across multiple rounds — a chained
                // link (A -> B -> C) may need B resolved before A can be.
                // Keep going as long as each round makes progress.
                var madeProgress = true
                while (pendingLinks.isNotEmpty() && madeProgress) {
                    madeProgress = false
                    val stillPending = mutableListOf<Pair<TarArchiveEntry, File>>()
                    for ((linkEntry, linkFile) in pendingLinks) {
                        val target = resolveLinkTarget(destDir, linkFile, linkEntry.linkName)
                        if (target != null) {
                            linkFile.parentFile?.mkdirs()
                            target.copyTo(linkFile, overwrite = true)
                            linkFile.setExecutable(target.canExecute(), false)
                            madeProgress = true
                        } else {
                            stillPending.add(linkEntry to linkFile)
                        }
                    }
                    pendingLinks.clear()
                    pendingLinks.addAll(stillPending)
                }

                if (pendingLinks.isNotEmpty()) {
                    val names = pendingLinks.joinToString(", ") { it.second.name }
                    return Result(false, "Extracted ${archiveFile.name}, but couldn't resolve ${pendingLinks.size} link(s): $names")
                }
            }
            Result(true, "Extracted ${archiveFile.name}")
        } catch (e: Exception) {
            Result(false, "Extraction failed: ${e.localizedMessage}")
        }
    }

    /** Tar archives store a hard/symbolic link's target as "linkname", but
     *  different tools write that relative to different bases: some relative
     *  to the archive root (matching how "name" works), others relative to
     *  the link's own directory (e.g. a bare "avr-gcc-7.3.0" meaning "the
     *  file next to me"). Try both and use whichever actually exists. */
    private fun resolveLinkTarget(destDir: File, linkFile: File, linkName: String): File? {
        val rootRelative = safeResolve(destDir, linkName)
        if (rootRelative != null && rootRelative.exists()) return rootRelative

        val siblingRelative = linkFile.parentFile?.let { parent ->
            File(parent, linkName).canonicalFile
        }
        if (siblingRelative != null && siblingRelative.path.startsWith(destDir.canonicalFile.path) && siblingRelative.exists()) {
            return siblingRelative
        }
        return null
    }

    /** Resolves a tar entry path under destDir, rejecting anything that
     *  would escape it (a "zip slip" style path like "../../evil"). */
    private fun safeResolve(destDir: File, entryPath: String): File? {
        val candidate = File(destDir, entryPath).canonicalFile
        val rootCanonical = destDir.canonicalFile
        return if (candidate.path.startsWith(rootCanonical.path)) candidate else null
    }
}
