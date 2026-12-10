package org.fossify.filemanager

import org.fossify.filemanager.helpers.VaultCrypto
import org.fossify.filemanager.helpers.VaultStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

class VaultTest {
    private fun newStore(): Pair<VaultStore, File> {
        val dir = Files.createTempDirectory("vault-test").toFile()
        return VaultStore(File(dir, "vault")) to dir
    }

    @Test
    fun `pin opens the vault it was set with`() {
        val (store, _) = newStore()
        assertFalse(store.isSetUp())
        val dataKey = store.create("1234".toCharArray())
        assertTrue(store.isSetUp())
        val unlocked = store.unlock("1234".toCharArray())
        assertNotNull(unlocked)
        assertArrayEquals(dataKey.encoded, unlocked!!.encoded)
    }

    @Test
    fun `wrong pin does not open the vault`() {
        val (store, _) = newStore()
        store.create("1234".toCharArray())
        assertNull(store.unlock("1235".toCharArray()))
        assertNull(store.unlock("".toCharArray()))
        assertNull(store.unlock("12345".toCharArray()))
    }

    @Test
    fun `a file comes back byte for byte`() {
        val (store, _) = newStore()
        val key = store.create("2468".toCharArray())
        val content = "عقد الشقة - 1.8 MB".toByteArray() + ByteArray(5000) { (it % 251).toByte() }
        val entry = store.add(key, "عقد_الشقة.pdf", "application/pdf", ByteArrayInputStream(content))
        assertNotNull(entry)
        assertEquals(content.size.toLong(), entry!!.size)
        assertArrayEquals(content, store.read(key, entry.id))
    }

    @Test
    fun `the files on disk hold no readable original`() {
        val (store, dir) = newStore()
        val key = store.create("1111".toCharArray())
        val marker = "secret-plaintext-marker"
        store.add(key, "note.txt", "text/plain", ByteArrayInputStream(marker.toByteArray()))
        val vaultDir = File(dir, "vault")
        val files = vaultDir.listFiles()!!.filter { it.isFile }
        assertTrue(files.isNotEmpty())
        for (file in files) {
            val bytes = file.readBytes()
            assertFalse(
                "plaintext leaked into ${file.name}",
                String(bytes, Charsets.ISO_8859_1).contains(marker)
            )
        }
    }

    @Test
    fun `list keeps names and sizes and remove deletes`() {
        val (store, _) = newStore()
        val key = store.create("9999".toCharArray())
        store.add(key, "صور_الهوية.png", "image/png", ByteArrayInputStream(ByteArray(1200)))
        store.add(key, "فيديو_خاص.mp4", "video/mp4", ByteArrayInputStream(ByteArray(9000)))
        val entries = store.list(key)
        assertEquals(2, entries.size)
        assertEquals(setOf("صور_الهوية.png", "فيديو_خاص.mp4"), entries.map { it.name }.toSet())
        assertEquals(10200L, store.totalSize(key))
        assertTrue(store.remove(key, entries.first().id))
        assertEquals(1, store.list(key).size)
    }

    @Test
    fun `changing the pin keeps the files and drops the old pin`() {
        val (store, _) = newStore()
        val key = store.create("1234".toCharArray())
        val content = "receipt".toByteArray()
        val entry = store.add(key, "receipt.pdf", "application/pdf", ByteArrayInputStream(content))!!
        assertTrue(store.changePin(key, "5678".toCharArray()))
        assertNull(store.unlock("1234".toCharArray()))
        val reopened = store.unlock("5678".toCharArray())
        assertNotNull(reopened)
        assertArrayEquals(content, store.read(reopened!!, entry.id))
    }

    @Test
    fun `a new vault is not set up until it is created`() {
        val (store, _) = newStore()
        assertFalse(store.isSetUp())
        assertNull(store.unlock("1234".toCharArray()))
        assertEquals(0, store.list(VaultCrypto.toKey(ByteArray(32))).size)
    }

    @Test
    fun `extract writes to a stream`() {
        val (store, _) = newStore()
        val key = store.create("4321".toCharArray())
        val content = ByteArray(70000) { (it % 97).toByte() }
        val entry = store.add(key, "big.bin", "application/octet-stream", ByteArrayInputStream(content))!!
        val out = ByteArrayOutputStream()
        assertTrue(store.extract(key, entry.id, out))
        assertArrayEquals(content, out.toByteArray())
        assertFalse(store.extract(key, "missing", ByteArrayOutputStream()))
    }
}
