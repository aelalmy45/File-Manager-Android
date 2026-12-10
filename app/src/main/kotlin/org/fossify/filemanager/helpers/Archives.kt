package org.fossify.filemanager.helpers

import com.github.junrar.Archive
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipFile

/** One entry inside an archive, whichever format it came from. */
data class ArchiveEntry(
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val modified: Long,
)

/**
 * Reads an archive and unpacks it, behind one small interface so zip, rar and 7z look the same
 * to the rest of the app. Plain Java only, no Android types, so it can be tested off the phone.
 */
interface ArchiveReader : Closeable {
    fun entries(): List<ArchiveEntry>

    /** Unpacks everything under [destinationDir] and returns how many files were written. */
    fun extractTo(destinationDir: String): Int

    /**
     * Writes just the named entries, each to its own target file, in one pass over the archive.
     * Used when the caller has already decided where every entry goes.
     */
    fun extractSelected(targets: Map<String, File>): Int
}

object Archives {
    private val SUPPORTED = setOf("zip", "rar", "7z")

    fun extensionOf(fileName: String): String = fileName.substringAfterLast('.', "").lowercase(Locale.US)

    fun isSupported(fileName: String): Boolean = extensionOf(fileName) in SUPPORTED

    fun open(file: File): ArchiveReader? = when (extensionOf(file.name)) {
        "zip" -> ZipArchiveReader(file)
        "rar" -> RarArchiveReader(file)
        "7z" -> SevenZArchiveReader(file)
        else -> null
    }

    /** Keeps an entry from writing outside the folder it was unpacked into. */
    internal fun safeTarget(destinationDir: File, entryName: String): File? {
        val target = File(destinationDir, entryName)
        val root = destinationDir.canonicalPath
        val path = target.canonicalPath
        return if (path == root || path.startsWith(root + File.separator)) target else null
    }
}

class ZipArchiveReader(private val file: File) : ArchiveReader {
    override fun entries(): List<ArchiveEntry> = ZipFile(file).use { zip ->
        zip.entries().toList().map {
            ArchiveEntry(
                name = it.name,
                isDirectory = it.isDirectory,
                size = it.size,
                modified = it.time
            )
        }
    }

    override fun extractTo(destinationDir: String): Int {
        val root = File(destinationDir)
        var written = 0
        ZipFile(file).use { zip ->
            zip.entries().toList().forEach { entry ->
                val target = Archives.safeTarget(root, entry.name) ?: return@forEach
                if (entry.isDirectory) {
                    target.mkdirs()
                    return@forEach
                }

                target.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input ->
                    FileOutputStream(target).use { output ->
                        input.copyTo(output)
                    }
                }
                written++
            }
        }
        return written
    }

    override fun extractSelected(targets: Map<String, File>): Int {
        var written = 0
        ZipFile(file).use { zip ->
            targets.forEach { (entryName, target) ->
                val entry = zip.getEntry(entryName) ?: return@forEach
                if (entry.isDirectory) {
                    return@forEach
                }

                target.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output) }
                }
                written++
            }
        }
        return written
    }

    override fun close() = Unit
}

class RarArchiveReader(private val file: File) : ArchiveReader {
    override fun entries(): List<ArchiveEntry> {
        Archive(file).use { archive ->
            return archive.fileHeaders.map {
                ArchiveEntry(
                    name = it.fileNameString,
                    isDirectory = it.isDirectory,
                    size = it.fullUnpackSize,
                    modified = it.mTime?.time ?: 0L
                )
            }
        }
    }

    override fun extractTo(destinationDir: String): Int {
        val root = File(destinationDir)
        var written = 0
        Archive(file).use { archive ->
            archive.fileHeaders.forEach { header ->
                val target = Archives.safeTarget(root, header.fileNameString) ?: return@forEach
                if (header.isDirectory) {
                    target.mkdirs()
                    return@forEach
                }

                target.parentFile?.mkdirs()
                FileOutputStream(target).use { output ->
                    archive.extractFile(header, output)
                }
                written++
            }
        }
        return written
    }

    override fun extractSelected(targets: Map<String, File>): Int {
        var written = 0
        Archive(file).use { archive ->
            targets.forEach { (entryName, target) ->
                val header = archive.fileHeaders.firstOrNull { it.fileNameString == entryName } ?: return@forEach
                if (header.isDirectory) {
                    return@forEach
                }

                target.parentFile?.mkdirs()
                FileOutputStream(target).use { output -> archive.extractFile(header, output) }
                written++
            }
        }
        return written
    }

    override fun close() = Unit
}

class SevenZArchiveReader(private val file: File) : ArchiveReader {
    override fun entries(): List<ArchiveEntry> {
        SevenZFile.builder().setFile(file).get().use { sevenZ ->
            return sevenZ.entries.map {
                ArchiveEntry(
                    name = it.name,
                    isDirectory = it.isDirectory,
                    size = it.size,
                    modified = runCatching { it.lastModifiedDate?.time ?: 0L }.getOrDefault(0L)
                )
            }
        }
    }

    override fun extractTo(destinationDir: String): Int {
        val root = File(destinationDir)
        var written = 0
        SevenZFile.builder().setFile(file).get().use { sevenZ ->
            while (true) {
                val entry = sevenZ.getNextEntry() ?: break
                val target = Archives.safeTarget(root, entry.name) ?: continue
                if (entry.isDirectory) {
                    target.mkdirs()
                    continue
                }

                target.parentFile?.mkdirs()
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = sevenZ.read(buffer)
                        if (read <= 0) {
                            break
                        }
                        output.write(buffer, 0, read)
                    }
                }
                written++
            }
        }
        return written
    }

    override fun extractSelected(targets: Map<String, File>): Int {
        if (targets.isEmpty()) {
            return 0
        }

        var written = 0
        SevenZFile.builder().setFile(file).get().use { sevenZ ->
            while (true) {
                val entry = sevenZ.getNextEntry() ?: break
                val target = targets[entry.name] ?: continue
                if (entry.isDirectory) {
                    continue
                }

                target.parentFile?.mkdirs()
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = sevenZ.read(buffer)
                        if (read <= 0) {
                            break
                        }
                        output.write(buffer, 0, read)
                    }
                }
                written++
            }
        }
        return written
    }

    override fun close() = Unit
}
