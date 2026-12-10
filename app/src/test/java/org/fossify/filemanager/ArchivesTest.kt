package org.fossify.filemanager

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.fossify.filemanager.helpers.Archives
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchivesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun zipWith(vararg entries: Pair<String, String>): File {
        val file = folder.newFile("test.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (name, body) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
        }
        return file
    }

    private fun sevenZipWith(vararg entries: Pair<String, String>): File {
        val file = folder.newFile("test.7z")
        SevenZOutputFile(file).use { sevenZ ->
            entries.forEach { (name, body) ->
                val entry = SevenZArchiveEntry().apply {
                    this.name = name
                    isDirectory = false
                }
                sevenZ.putArchiveEntry(entry)
                sevenZ.write(body.toByteArray())
                sevenZ.closeArchiveEntry()
            }
        }
        return file
    }

    @Test
    fun knowsWhichArchivesItCanRead() {
        assertTrue(Archives.isSupported("a.zip"))
        assertTrue(Archives.isSupported("a.rar"))
        assertTrue(Archives.isSupported("a.7z"))
        assertTrue(!Archives.isSupported("a.tar"))
    }

    @Test
    fun listsAndUnpacksAZip() {
        val archive = zipWith("one.txt" to "first", "folder/two.txt" to "second")
        val reader = Archives.open(archive)
        assertNotNull(reader)
        val names = reader!!.entries().map { it.name }
        assertEquals(listOf("one.txt", "folder/two.txt"), names)

        val destination = folder.newFolder("unzipped")
        assertEquals(2, reader.extractTo(destination.absolutePath))
        assertEquals("first", File(destination, "one.txt").readText())
        assertEquals("second", File(destination, "folder/two.txt").readText())
    }

    @Test
    fun listsAndUnpacksASevenZip() {
        val archive = sevenZipWith("one.txt" to "first", "two.txt" to "second")
        val reader = Archives.open(archive)
        assertNotNull(reader)
        val names = reader!!.entries().map { it.name }.sorted()
        assertEquals(listOf("one.txt", "two.txt"), names)

        val destination = folder.newFolder("unpacked7z")
        assertEquals(2, reader.extractTo(destination.absolutePath))
        assertEquals("first", File(destination, "one.txt").readText())
        assertEquals("second", File(destination, "two.txt").readText())
    }

    @Test
    fun anEntryCannotEscapeTheDestinationFolder() {
        val archive = zipWith("../escaped.txt" to "nope", "safe.txt" to "yes")
        val reader = Archives.open(archive)!!
        val destination = folder.newFolder("guarded")
        reader.extractTo(destination.absolutePath)
        assertTrue(!File(destination.parentFile, "escaped.txt").exists())
        assertTrue(File(destination, "safe.txt").exists())
    }

    @Test
    fun anUnknownFormatIsNotClaimed() {
        val file = folder.newFile("thing.tar")
        assertEquals(null, Archives.open(file))
    }
}
