package com.local.monthlyexpense.Data

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

sealed interface LockResult {
    data object Right : LockResult
    data object Wrong : LockResult
    data class Wait(val seconds: Int) : LockResult
}

/** Keeps the PIN and recovery code only as salted hashes, and slows down guessing. */
class LockStore(context: Context, private val now: () -> Long = System::currentTimeMillis) {
    private val prefs = context.getSharedPreferences("Lock", Context.MODE_PRIVATE)
    val isOn get() = prefs.contains(KEY_PIN)

    /** Turns the lock on and returns the recovery code, which is never stored in readable form. */
    fun turnOn(pin: String): String {
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val code = (1..CODE_LENGTH).joinToString("") { random.nextInt(10).toString() }
        prefs.edit(commit = true) {
            clear()
            putString(KEY_SALT, encode(salt)).putString(KEY_PIN, hash(pin, salt)).putString(KEY_CODE, hash(code, salt))
        }
        return code
    }

    fun turnOff() = prefs.edit(commit = true) { clear() }
    fun checkPIN(pin: String) = check(pin, KEY_PIN)
    fun checkCode(code: String) = check(code, KEY_CODE)

    private fun check(typed: String, key: String): LockResult {
        val left = prefs.getLong(KEY_UNTIL, 0) - now()
        // A clock moved back must not lengthen the wait.
        if (left in 1..WAIT_TIME) return LockResult.Wait(((left + 999) / 1000).toInt())
        val salt = Base64.decode(prefs.getString(KEY_SALT, "").orEmpty(), Base64.NO_WRAP)
        val isRight = MessageDigest.isEqual(hash(typed, salt).toByteArray(), prefs.getString(key, "").orEmpty().toByteArray())
        if (isRight) {
            prefs.edit { remove(KEY_TRIES).remove(KEY_UNTIL) }
            return LockResult.Right
        }
        val tries = prefs.getInt(KEY_TRIES, 0) + 1
        if (tries < MAX_TRIES) {
            prefs.edit(commit = true) { putInt(KEY_TRIES, tries) }
            return LockResult.Wrong
        }
        prefs.edit(commit = true) { putInt(KEY_TRIES, 0).putLong(KEY_UNTIL, now() + WAIT_TIME) }
        return LockResult.Wait((WAIT_TIME / 1000).toInt())
    }

    private fun hash(secret: String, salt: ByteArray): String {
        val spec = PBEKeySpec(secret.toCharArray(), salt, ROUNDS, 256)
        return encode(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded)
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    companion object {
        const val PIN_LENGTH = 4
        const val CODE_LENGTH = 8
        const val MAX_TRIES = 5
        const val WAIT_TIME = 30_000L
        private const val ROUNDS = 60_000
        private const val KEY_SALT = "salt"
        private const val KEY_PIN = "pin"
        private const val KEY_CODE = "code"
        private const val KEY_TRIES = "tries"
        private const val KEY_UNTIL = "until"
    }
}
