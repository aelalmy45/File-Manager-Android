package org.fossify.filemanager.helpers

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The cryptography behind the vault. Everything here is plain JVM code so it can be tested
 * without a device.
 *
 * The PIN never encrypts files directly. It derives a wrapping key, that wrapping key encrypts a
 * random data key, and the data key encrypts the files. That way a wrong PIN simply fails to
 * unwrap the data key, and there is no stored hash of the PIN to crack.
 */
object VaultCrypto {
    const val SALT_BYTES = 16
    const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val ITERATIONS = 120_000
    private const val GCM_TAG_BITS = 128

    private val random = SecureRandom()

    fun newSalt(): ByteArray {
        val salt = ByteArray(SALT_BYTES)
        random.nextBytes(salt)
        return salt
    }

    fun newIv(): ByteArray {
        val iv = ByteArray(IV_BYTES)
        random.nextBytes(iv)
        return iv
    }

    fun newDataKey(): ByteArray {
        val key = ByteArray(KEY_BITS / 8)
        random.nextBytes(key)
        return key
    }

    /** Turns the PIN into the key that wraps the vault's data key. */
    fun derivePinKey(pin: CharArray, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(pin, salt, ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        try {
            return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    fun toKey(bytes: ByteArray): SecretKey = SecretKeySpec(bytes, "AES")

    /** Encrypts bytes with a fresh IV. The result is the IV followed by the ciphertext. */
    fun seal(plain: ByteArray, key: SecretKey): ByteArray {
        val iv = newIv()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plain)
        return iv + encrypted
    }

    /** Reverses [seal]. Returns null when the key is wrong or the bytes were tampered with. */
    fun open(sealed: ByteArray, key: SecretKey): ByteArray? {
        if (sealed.size <= IV_BYTES) {
            return null
        }

        return try {
            val iv = sealed.copyOfRange(0, IV_BYTES)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
        } catch (e: Exception) {
            null
        }
    }

    /** Encrypts file content with an explicit IV, which the caller stores next to the file. */
    fun sealWithIv(plain: ByteArray, key: SecretKey, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(plain)
    }

    fun openWithIv(encrypted: ByteArray, key: SecretKey, iv: ByteArray): ByteArray? {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(encrypted)
        } catch (e: Exception) {
            null
        }
    }

    /** Wraps the data key with the PIN key. The vault cannot be opened without both. */
    fun wrapDataKey(dataKey: ByteArray, pinKey: SecretKey): ByteArray = seal(dataKey, pinKey)

    /** Unwraps the data key. Null means the PIN was wrong. */
    fun unwrapDataKey(wrapped: ByteArray, pinKey: SecretKey): ByteArray? {
        val dataKey = open(wrapped, pinKey) ?: return null
        return if (dataKey.size == KEY_BITS / 8) dataKey else null
    }
}
