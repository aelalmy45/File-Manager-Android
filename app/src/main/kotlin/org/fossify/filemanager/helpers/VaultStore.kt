package org.fossify.filemanager.helpers

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Whether a PIN has been set yet. */
enum class VaultState { NEEDS_SETUP, READY }

/** One file inside the vault, as the list screen needs it. */
data class VaultEntry(
    val id: String,
    val name: String,
    val size: Long,
    val mime: String,
    val addedAt: Long,
    val iv: String,
    val originalPath: String = ""
)

/**
 * The vault's storage. Files are encrypted into the app's private folder, so no other app and no
 * gallery scanner can read them, and the index of names is encrypted too.
 *
 * Takes a plain [File] folder rather than a Context so the whole thing can be tested off-device.
 */
class VaultStore(private val root: File) {
    private val keyFile = File(root, "vault.key")
    private val indexFile = File(root, "index.vlt")

    /**
     * Whether a PIN has really been set. A key file that is missing, empty or too short to hold a
     * salt, an IV and a wrapped key means setup never finished, so the screen must ask for a PIN
     * instead of asking for one it cannot possibly match.
     */
    fun state(): VaultState {
        if (!keyFile.isFile) {
            return VaultState.NEEDS_SETUP
        }

        val length = keyFile.length()
        return if (length < MIN_KEY_FILE_BYTES) VaultState.NEEDS_SETUP else VaultState.READY
    }

    fun isSetUp(): Boolean = state() == VaultState.READY

    /** First run: makes a data key, wraps it with the PIN, and returns the data key. */
    fun create(pin: CharArray): SecretKey {
        root.mkdirs()
        val salt = VaultCrypto.newSalt()
        val dataKey = VaultCrypto.newDataKey()
        val pinKey = VaultCrypto.derivePinKey(pin, salt)
        val wrapped = VaultCrypto.wrapDataKey(dataKey, pinKey)
        keyFile.writeBytes(salt + wrapped)
        writeIndex(VaultCrypto.toKey(dataKey), emptyList())
        return VaultCrypto.toKey(dataKey)
    }

    /** Returns the data key when the PIN is right, null when it is wrong or anything goes wrong. */
    fun unlock(pin: CharArray): SecretKey? {
        return try {
            val stored = readKeyFile() ?: return null
            if (stored.size <= VaultCrypto.SALT_BYTES) {
                return null
            }

            val salt = stored.copyOfRange(0, VaultCrypto.SALT_BYTES)
            val wrapped = stored.copyOfRange(VaultCrypto.SALT_BYTES, stored.size)
            val pinKey = VaultCrypto.derivePinKey(pin, salt)
            val dataKey = VaultCrypto.unwrapDataKey(wrapped, pinKey) ?: return null
            VaultCrypto.toKey(dataKey)
        } catch (e: Exception) {
            null
        }
    }

    /** Rewrites the key file so only the new PIN opens the vault. Files stay as they are. */
    fun changePin(dataKey: SecretKey, newPin: CharArray): Boolean {
        val salt = VaultCrypto.newSalt()
        val pinKey = VaultCrypto.derivePinKey(newPin, salt)
        val wrapped = VaultCrypto.wrapDataKey(dataKey.encoded, pinKey)
        return try {
            keyFile.writeBytes(salt + wrapped)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun list(key: SecretKey): List<VaultEntry> {
        val raw = decryptIndex(key) ?: return emptyList()
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { parseLine(it) }
            .sortedByDescending { it.addedAt }
            .toList()
    }

    /** Encrypts a file into the vault. The caller deletes the original afterwards. */
    fun add(
        key: SecretKey,
        name: String,
        mime: String,
        input: InputStream,
        originalPath: String = ""
    ): VaultEntry? {
        root.mkdirs()
        val id = "v" + System.currentTimeMillis().toString(36) + Math.abs(name.hashCode()).toString(36)
        val target = File(root, "$id.vlt")
        val iv = VaultCrypto.newIv()
        var size = 0L
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            CipherOutputStream(target.outputStream(), cipher).use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) {
                        break
                    }
                    out.write(buffer, 0, read)
                    size += read
                }
            }
        } catch (e: Exception) {
            target.delete()
            return null
        }

        val entry = VaultEntry(
            id = id,
            name = name,
            size = size,
            mime = mime,
            addedAt = System.currentTimeMillis(),
            iv = Base64.getEncoder().encodeToString(iv),
            originalPath = originalPath
        )
        val entries = list(key) + entry
        writeIndex(key, entries)
        return entry
    }

    /** Decrypts one file to an output stream, for viewing or exporting to a temp file. */
    fun extract(key: SecretKey, id: String, out: OutputStream): Boolean {
        val entry = list(key).firstOrNull { it.id == id } ?: return false
        val source = File(root, "$id.vlt")
        if (!source.isFile) {
            return false
        }

        return try {
            val iv = Base64.getDecoder().decode(entry.iv)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            CipherInputStream(source.inputStream(), cipher).use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) {
                        break
                    }
                    out.write(buffer, 0, read)
                }
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Reads a file back into memory. Only for small files; use [extract] for anything big. */
    fun read(key: SecretKey, id: String): ByteArray? {
        val buffer = java.io.ByteArrayOutputStream()
        return if (extract(key, id, buffer)) buffer.toByteArray() else null
    }

    fun remove(key: SecretKey, id: String): Boolean {
        val entries = list(key)
        if (entries.none { it.id == id }) {
            return false
        }

        File(root, "$id.vlt").delete()
        return writeIndex(key, entries.filterNot { it.id == id })
    }

    fun totalSize(key: SecretKey): Long = list(key).sumOf { it.size }

    private fun readKeyFile(): ByteArray? {
        return try {
            if (!keyFile.isFile) null else keyFile.readBytes()
        } catch (e: Exception) {
            null
        }
    }

    private fun decryptIndex(key: SecretKey): String? {
        return try {
            if (!indexFile.isFile) return ""
            String(VaultCrypto.open(indexFile.readBytes(), key) ?: return null)
        } catch (e: Exception) {
            null
        }
    }

    private fun writeIndex(key: SecretKey, entries: List<VaultEntry>): Boolean {
        return try {
            root.mkdirs()
            val text = entries.joinToString("\n") { entry ->
                listOf(
                    entry.id,
                    URLEncoder.encode(entry.name, "UTF-8"),
                    entry.size.toString(),
                    URLEncoder.encode(entry.mime, "UTF-8"),
                    entry.addedAt.toString(),
                    entry.iv,
                    URLEncoder.encode(entry.originalPath, "UTF-8")
                ).joinToString("\t")
            }
            indexFile.writeBytes(VaultCrypto.seal(text.toByteArray(), key))
            true
        } catch (e: Exception) {
            false
        }
    }

    private companion object {
        // salt + IV + a 32 byte key with its 16 byte tag
        const val MIN_KEY_FILE_BYTES = 16L + 12L + 48L
    }

    private fun parseLine(line: String): VaultEntry? {
        val parts = line.split("\t")
        if (parts.size < 6) {
            return null
        }

        return try {
            VaultEntry(
                id = parts[0],
                name = URLDecoder.decode(parts[1], "UTF-8"),
                size = parts[2].toLong(),
                mime = URLDecoder.decode(parts[3], "UTF-8"),
                addedAt = parts[4].toLong(),
                iv = parts[5],
                originalPath = if (parts.size > 6) URLDecoder.decode(parts[6], "UTF-8") else ""
            )
        } catch (e: Exception) {
            null
        }
    }
}
