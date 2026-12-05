package com.onelock.vault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Fast unlock: the derived vault key is encrypted by an Android Keystore AES key that requires a
 * strong biometric (fingerprint, or class-3 face) for every single use. The master password is never stored.
 * Enrolling a new biometric invalidates the Keystore key; the user then falls back to the master password.
 */
class BiometricHelper(private val context: Context) {
    private val prefs = context.getSharedPreferences("OneLockBiometric", Context.MODE_PRIVATE)

    val isAvailable: Boolean
        get() = BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

    val isEnrolled: Boolean get() = prefs.contains(PREF_BLOB)

    fun disable() {
        prefs.edit().clear().apply()
        runCatching { keyStore().deleteEntry(KEY_ALIAS) }
    }

    fun enroll(activity: FragmentActivity, vaultKey: ByteArray, onDone: (Boolean) -> Unit) {
        val cipher = try {
            Cipher.getInstance(TRANSFORM).also { it.init(Cipher.ENCRYPT_MODE, createKey()) }
        } catch (e: Exception) {
            onDone(false); return
        }
        val keyCopy = vaultKey.copyOf()
        prompt(activity, "Enable biometric unlock", cipher, { c ->
            val encrypted = c.doFinal(keyCopy)
            keyCopy.fill(0)
            prefs.edit()
                .putString(PREF_IV, Base64.encodeToString(c.iv, Base64.NO_WRAP))
                .putString(PREF_BLOB, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .apply()
            onDone(true)
        }, { keyCopy.fill(0); onDone(false) })
    }

    /** [onFail] receives null when the user simply cancelled. */
    fun unlock(activity: FragmentActivity, onKey: (ByteArray) -> Unit, onFail: (String?) -> Unit) {
        val cipher = try {
            val iv = Base64.decode(prefs.getString(PREF_IV, "")!!, Base64.NO_WRAP)
            Cipher.getInstance(TRANSFORM).also { it.init(Cipher.DECRYPT_MODE, getKey(), GCMParameterSpec(128, iv)) }
        } catch (e: Exception) {
            disable()
            onFail("Biometrics changed. Unlock with your master password and re-enable biometric unlock.")
            return
        }
        prompt(activity, "Unlock OneLock Vault", cipher, { c ->
            onKey(c.doFinal(Base64.decode(prefs.getString(PREF_BLOB, "")!!, Base64.NO_WRAP)))
        }, onFail)
    }

    private fun prompt(
        activity: FragmentActivity, title: String, cipher: Cipher,
        onSuccess: (Cipher) -> Unit, onFail: (String?) -> Unit,
    ) {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val c = result.cryptoObject?.cipher
                if (c == null) onFail("Biometric error") else try {
                    onSuccess(c)
                } catch (e: Exception) {
                    if (e is KeyPermanentlyInvalidatedException) disable()
                    onFail("Biometric error")
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val quiet = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON || errorCode == BiometricPrompt.ERROR_CANCELED
                onFail(if (quiet) null else errString.toString())
            }
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setNegativeButtonText("Use master password")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        BiometricPrompt(activity, ContextCompat.getMainExecutor(context), callback)
            .authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun getKey(): SecretKey = keyStore().getKey(KEY_ALIAS, null) as SecretKey

    private fun createKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            .setInvalidatedByBiometricEnrollment(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "OneLockBiometricKey"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val PREF_IV = "iv"
        const val PREF_BLOB = "blob"
    }
}
