package org.fossify.filemanager.helpers

import android.app.Activity
import android.content.Context
import android.hardware.fingerprint.FingerprintManager
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Fingerprint unlock for the vault, done the honest way: the vault's data key is wrapped by a key
 * that lives in the phone's keystore and only becomes usable after a fingerprint is accepted. A
 * failed or cancelled fingerprint leaves the vault exactly as it was, and the PIN always still
 * opens it.
 *
 * Uses the platform fingerprint API, which works on the Android versions this app supports without
 * pulling in a new dependency. Everything is wrapped so a phone without a working sensor simply
 * does not offer the key.
 */
class VaultBiometrics(private val context: Context) {
    private val prefs = context.getSharedPreferences("vault_biometrics", Context.MODE_PRIVATE)

    private val fingerprintManager: FingerprintManager? by lazy {
        try {
            context.getSystemService(Context.FINGERPRINT_SERVICE) as? FingerprintManager
        } catch (e: Exception) {
            null
        }
    }

    /** True only when the phone has a sensor and at least one fingerprint enrolled. */
    fun isAvailable(): Boolean {
        return try {
            val manager = fingerprintManager ?: return false
            manager.isHardwareDetected && manager.hasEnrolledFingerprints()
        } catch (e: Exception) {
            false
        }
    }

    fun isEnabled(): Boolean = prefs.getString(PREF_WRAPPED, null) != null

    fun disable() {
        prefs.edit().remove(PREF_WRAPPED).remove(PREF_IV).apply()
        try {
            keyStore().deleteEntry(ALIAS)
        } catch (e: Exception) {
            // nothing to delete
        }
    }

    /**
     * Asks for a fingerprint and, once accepted, wraps the vault data key with the keystore key.
     * The callback says whether it worked, so the screen only shows the key when it is real.
     */
    fun enroll(activity: Activity, dataKey: ByteArray, onResult: (Boolean) -> Unit) {
        if (!isAvailable()) {
            onResult(false)
            return
        }

        try {
            val key = createKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            authenticate(activity, cipher, onSuccess = { unlockedCipher ->
                try {
                    val wrapped = unlockedCipher.doFinal(dataKey)
                    val iv = Base64.encodeToString(unlockedCipher.iv, Base64.NO_WRAP)
                    prefs.edit()
                        .putString(PREF_WRAPPED, Base64.encodeToString(wrapped, Base64.NO_WRAP))
                        .putString(PREF_IV, iv)
                        .apply()
                    onResult(true)
                } catch (e: Exception) {
                    onResult(false)
                }
            }, onFailure = {
                onResult(false)
            })
        } catch (e: KeyPermanentlyInvalidatedException) {
            disable()
            onResult(false)
        } catch (e: Exception) {
            onResult(false)
        }
    }

    /**
     * Asks for a fingerprint and returns the vault data key on success. Any failure, including the
     * user cancelling, comes back as null and the PIN screen stays in charge.
     */
    fun unlock(activity: Activity, onResult: (ByteArray?) -> Unit) {
        if (!isAvailable() || !isEnabled()) {
            onResult(null)
            return
        }

        val wrapped = prefs.getString(PREF_WRAPPED, null) ?: return onResult(null)
        val iv = prefs.getString(PREF_IV, null) ?: return onResult(null)
        try {
            val key = keyStore().getKey(ALIAS, null) as? SecretKey ?: return onResult(null)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                key,
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
            )
            authenticate(activity, cipher, onSuccess = { unlockedCipher ->
                val dataKey = try {
                    unlockedCipher.doFinal(Base64.decode(wrapped, Base64.NO_WRAP))
                } catch (e: Exception) {
                    null
                }
                onResult(if (dataKey?.size == 32) dataKey else null)
            }, onFailure = {
                onResult(null)
            })
        } catch (e: KeyPermanentlyInvalidatedException) {
            // the phone's fingerprints changed, so the wrapped key is gone on purpose
            disable()
            onResult(null)
        } catch (e: Exception) {
            onResult(null)
        }
    }

    private fun authenticate(
        activity: Activity,
        cipher: Cipher,
        onSuccess: (Cipher) -> Unit,
        onFailure: () -> Unit
    ) {
        val manager = fingerprintManager ?: return onFailure()
        val signal = CancellationSignal()
        try {
            manager.authenticate(
                FingerprintManager.CryptoObject(cipher),
                signal,
                0,
                object : FingerprintManager.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: FingerprintManager.AuthenticationResult?) {
                        val used = result?.cryptoObject?.cipher
                        if (used != null) {
                            onSuccess(used)
                        } else {
                            onFailure()
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        onFailure()
                    }
                },
                null
            )
        } catch (e: Exception) {
            onFailure()
        }
    }

    private fun createKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val builder = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .setKeySize(256)

        if (android.os.Build.VERSION.SDK_INT >= 30) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        generator.init(builder.build())
        return generator.generateKey()
    }

    private fun keyStore(): KeyStore {
        val store = KeyStore.getInstance(KEYSTORE)
        store.load(null)
        return store
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "vault_biometric_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val PREF_WRAPPED = "wrapped"
        const val PREF_IV = "iv"
    }
}
