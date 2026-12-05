package com.onelock.vault

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class VaultException(message: String) : Exception(message)

/**
 * All cryptography lives here.
 * - Master key: PBKDF2WithHmacSHA256(masterPassword, 16-byte random salt, 600k iterations) -> 256 bits.
 * - Records: AES-256-GCM, fresh random 96-bit IV per seal, output = IV || ciphertext+tag.
 *   The associated data (AAD) binds a record to its ID so rows cannot be swapped.
 */
object CryptoManager {
    const val PBKDF2_ITERATIONS = 600_000
    const val MIN_ITERATIONS = 100_000
    const val MAX_ITERATIONS = 10_000_000
    const val SALT_LENGTH = 16
    const val IV_LENGTH = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val AES_GCM_TRANSFORM = "AES/GCM/NoPadding"
    private val VERIFIER_TEXT = "ONELOCK_VAULT_OK".toByteArray(Charsets.UTF_8)
    private val VERIFIER_AAD = "verifier".toByteArray(Charsets.UTF_8)
    private val secureRandom = SecureRandom()

    fun randomBytes(count: Int): ByteArray = ByteArray(count).also { secureRandom.nextBytes(it) }

    fun newSalt(): ByteArray = randomBytes(SALT_LENGTH)

    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun seal(key: ByteArray, plain: ByteArray, aad: ByteArray): ByteArray {
        val iv = randomBytes(IV_LENGTH)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aad)
        return iv + cipher.doFinal(plain)
    }

    /** Throws GeneralSecurityException if the key is wrong or the data was tampered with. */
    fun open(key: ByteArray, blob: ByteArray, aad: ByteArray): ByteArray {
        if (blob.size < IV_LENGTH + TAG_BITS / 8) throw GeneralSecurityException("Data too short")
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, blob, 0, IV_LENGTH))
        cipher.updateAAD(aad)
        return cipher.doFinal(blob, IV_LENGTH, blob.size - IV_LENGTH)
    }

    fun makeVerifier(key: ByteArray): ByteArray = seal(key, VERIFIER_TEXT, VERIFIER_AAD)

    fun verify(key: ByteArray, verifier: ByteArray): Boolean = try {
        open(key, verifier, VERIFIER_AAD).contentEquals(VERIFIER_TEXT)
    } catch (e: GeneralSecurityException) {
        false
    }
}
