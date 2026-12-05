package com.onelock.vault

import android.content.Context
import android.util.Base64

/** Non-secret vault parameters and user settings. The salt and verifier reveal nothing without the password. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("OneLockSettings", Context.MODE_PRIVATE)

    fun hasVault(): Boolean = prefs.contains(KEY_SALT)

    val salt: ByteArray? get() = prefs.getString(KEY_SALT, null)?.let { Base64.decode(it, Base64.NO_WRAP) }
    val verifier: ByteArray? get() = prefs.getString(KEY_VERIFIER, null)?.let { Base64.decode(it, Base64.NO_WRAP) }
    val iterations: Int get() = prefs.getInt(KEY_ITERATIONS, CryptoManager.PBKDF2_ITERATIONS)

    fun saveVaultParams(salt: ByteArray, iterations: Int, verifier: ByteArray) {
        prefs.edit()
            .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_VERIFIER, Base64.encodeToString(verifier, Base64.NO_WRAP))
            .putInt(KEY_ITERATIONS, iterations)
            .apply()
    }

    var idleTimeoutMillis: Long
        get() = prefs.getLong(KEY_IDLE, DEFAULT_IDLE_MILLIS)
        set(value) = prefs.edit().putLong(KEY_IDLE, value).apply()

    var wipeEnabled: Boolean
        get() = prefs.getBoolean(KEY_WIPE, false)
        set(value) = prefs.edit().putBoolean(KEY_WIPE, value).apply()

    var failedAttempts: Int
        get() = prefs.getInt(KEY_FAILED, 0)
        set(value) = prefs.edit().putInt(KEY_FAILED, value).apply()

    var hasUnsavedBackupChanges: Boolean
        get() = prefs.getBoolean(KEY_DIRTY, false)
        set(value) = prefs.edit().putBoolean(KEY_DIRTY, value).apply()

    fun clearAll() = prefs.edit().clear().apply()

    companion object {
        const val DEFAULT_IDLE_MILLIS = 60_000L
        private const val KEY_SALT = "salt"
        private const val KEY_VERIFIER = "verifier"
        private const val KEY_ITERATIONS = "iterations"
        private const val KEY_IDLE = "idleTimeoutMillis"
        private const val KEY_WIPE = "wipeEnabled"
        private const val KEY_FAILED = "failedAttempts"
        private const val KEY_DIRTY = "hasUnsavedBackupChanges"
    }
}
