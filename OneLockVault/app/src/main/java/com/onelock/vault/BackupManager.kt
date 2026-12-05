package com.onelock.vault

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.GeneralSecurityException

/**
 * .onelock backup layout:
 *   "ONELOCK1"(8) | iterations(4) | salt(16) | IV(12) | AES-256-GCM(JSON) + tag
 * The header is authenticated as AAD. The key is derived from the master password with the salt in the
 * header, so a backup can be opened on a new phone with nothing but the password it was made under.
 */
object BackupManager {
    private const val MAGIC_TEXT = "ONELOCK1"
    private const val HEADER_LENGTH = 8 + 4 + CryptoManager.SALT_LENGTH

    fun build(entries: List<Entry>, key: ByteArray, salt: ByteArray, iterations: Int): ByteArray {
        val header = ByteBuffer.allocate(HEADER_LENGTH)
            .put(MAGIC_TEXT.toByteArray(Charsets.US_ASCII))
            .putInt(iterations)
            .put(salt)
            .array()
        val json = JSONObject()
            .put("version", 1)
            .put("createdAt", System.currentTimeMillis())
            .put("entries", JSONArray().also { a -> entries.forEach { a.put(it.toJSON()) } })
        return header + CryptoManager.seal(key, json.toString().toByteArray(Charsets.UTF_8), header)
    }

    /** Decrypts and verifies integrity. Throws [VaultException] with a user-facing message on failure. */
    fun read(blob: ByteArray, password: CharArray): List<Entry> {
        if (blob.size < HEADER_LENGTH + CryptoManager.IV_LENGTH + 16) throw VaultException("File is too small to be a backup")
        val buffer = ByteBuffer.wrap(blob)
        val magic = ByteArray(8).also { buffer.get(it) }
        if (String(magic, Charsets.US_ASCII) != MAGIC_TEXT) throw VaultException("Not a OneLock backup file")
        val iterations = buffer.getInt()
        if (iterations !in CryptoManager.MIN_ITERATIONS..CryptoManager.MAX_ITERATIONS) throw VaultException("Corrupt backup header")
        val salt = ByteArray(CryptoManager.SALT_LENGTH).also { buffer.get(it) }
        val key = CryptoManager.deriveKey(password, salt, iterations)
        try {
            val plain = CryptoManager.open(key, blob.copyOfRange(HEADER_LENGTH, blob.size), blob.copyOfRange(0, HEADER_LENGTH))
            val array = JSONObject(String(plain, Charsets.UTF_8)).getJSONArray("entries")
            return (0 until array.length()).map { entryFromJSON(array.getJSONObject(it)) }
        } catch (e: GeneralSecurityException) {
            throw VaultException("Wrong master password, or the backup is damaged")
        } catch (e: JSONException) {
            throw VaultException("Backup contents are corrupt")
        } finally {
            key.fill(0)
        }
    }

    /** Entries from [incoming] that are new, or newer than the copy already in [current]. */
    fun newerOnly(current: List<Entry>, incoming: List<Entry>): List<Entry> {
        val byID = current.associateBy { it.entryID }
        return incoming.filter { val existing = byID[it.entryID]; existing == null || it.updatedAt > existing.updatedAt }
    }
}
