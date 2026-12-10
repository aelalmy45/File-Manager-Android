package org.fossify.filemanager

import org.fossify.filemanager.helpers.PinBuffer
import org.fossify.filemanager.helpers.VaultCrypto
import org.fossify.filemanager.helpers.VaultState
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

    private fun tap(keys: List<String>): PinBuffer {
        val buffer = PinBuffer()
        for (key in keys) {
            buffer.append(key)
        }
        return buffer
    }

    @Test
    fun `the pin tapped at setup opens the vault at unlock`() {
        val (store, _) = newStore()
        val setup = tap(listOf("1", "2", "3", "4"))
        assertEquals("1234", setup.value())
        store.create(setup.value().toCharArray())

        val unlock = tap(listOf("1", "2", "3", "4"))
        assertNotNull(store.unlock(unlock.value().toCharArray()))
    }

    @Test
    fun `tapping the same keys in reverse does not open the vault`() {
        val (store, _) = newStore()
        store.create(tap(listOf("1", "2", "3", "4")).value().toCharArray())
        val reversed = tap(listOf("4", "3", "2", "1"))
        assertEquals("4321", reversed.value())
        assertNull(store.unlock(reversed.value().toCharArray()))
    }

    @Test
    fun `arabic indic taps and latin taps open the same vault`() {
        val (store, _) = newStore()
        val arabicSetup = tap(listOf("\u0661", "\u0662", "\u0663", "\u0664"))
        assertEquals("1234", arabicSetup.value())
        store.create(arabicSetup.value().toCharArray())

        val latinUnlock = tap(listOf("1", "2", "3", "4"))
        assertNotNull(store.unlock(latinUnlock.value().toCharArray()))
        val arabicUnlock = tap(listOf("\u0661", "\u0662", "\u0663", "\u0664"))
        assertNotNull(store.unlock(arabicUnlock.value().toCharArray()))
    }

    @Test
    fun `the keypad labels follow the phone language`() {
        assertEquals("\u0661\u0662\u0663\u0664", PinBuffer.localize("1234", arabic = true))
        assertEquals("1234", PinBuffer.localize("1234", arabic = false))
    }

    @Test
    fun `a fifth tap is ignored and backspace removes the last digit`() {
        val buffer = tap(listOf("1", "2", "3", "4", "5"))
        assertEquals("1234", buffer.value())
        buffer.backspace()
        assertEquals("123", buffer.value())
        assertTrue(buffer.append("9"))
        assertEquals("1239", buffer.value())
    }

    @Test
    fun `a vault with no key file asks for setup`() {
        val (store, _) = newStore()
        assertEquals(VaultState.NEEDS_SETUP, store.state())
    }

    @Test
    fun `an empty or half written key file asks for setup instead of a pin`() {
        val (store, dir) = newStore()
        val vaultDir = File(dir, "vault").apply { mkdirs() }
        val keyFile = File(vaultDir, "vault.key")
        keyFile.writeBytes(ByteArray(0))
        assertEquals(VaultState.NEEDS_SETUP, store.state())
        keyFile.writeBytes(ByteArray(20))
        assertEquals(VaultState.NEEDS_SETUP, store.state())
        assertNull(store.unlock("1234".toCharArray()))
        store.create("1234".toCharArray())
        assertEquals(VaultState.READY, store.state())
    }
}
