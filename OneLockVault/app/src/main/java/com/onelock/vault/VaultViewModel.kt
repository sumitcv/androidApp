package com.onelock.vault

import android.app.Application
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { UNLOCK, HOME, DETAIL, ENTRY, SETTINGS }
enum class RestoreMode { MERGE, REPLACE }

class VaultViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = SettingsStore(app)
    private val dao = VaultDatabase.get(app).entryDao()
    private val clipboard = app.getSystemService(ClipboardManager::class.java)
    val biometric = BiometricHelper(app)

    /** The 256-bit master key lives only here, and only while unlocked. */
    private var sessionKey: ByteArray? = null
    private var clipboardJob: Job? = null

    /** Set by MainActivity so typing in the editor also resets the idle auto-lock timer. */
    var activityPing: (() -> Unit)? = null

    var screen by mutableStateOf(Screen.UNLOCK)
    var vaultExists by mutableStateOf(settings.hasVault())
    var entries by mutableStateOf<List<Entry>>(emptyList()); private set
    var healthMap by mutableStateOf<Map<String, Health>>(emptyMap()); private set
    var query by mutableStateOf("")
    var categoryFilter by mutableStateOf<Category?>(null)
    var attentionOnly by mutableStateOf(false)
    var editing by mutableStateOf<Entry?>(null)
    var viewingID by mutableStateOf<String?>(null)
    var isNewEntry by mutableStateOf(false)
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var hasUnsavedBackupChanges by mutableStateOf(settings.hasUnsavedBackupChanges); private set
    var pendingBackup by mutableStateOf<ByteArray?>(null)
    var offerBiometric by mutableStateOf(false)
    var idleTimeoutMillis by mutableStateOf(settings.idleTimeoutMillis); private set
    var wipeEnabled by mutableStateOf(settings.wipeEnabled); private set
    var biometricEnabled by mutableStateOf(biometric.isEnrolled); private set
    var failedAttempts by mutableStateOf(settings.failedAttempts); private set
    var clipboardSeconds by mutableStateOf(0); private set
    var biometricAutoPromptDone = false

    val isUnlocked: Boolean get() = sessionKey != null

    fun ping() { activityPing?.invoke() }

    // ------------------------------------------------------------------ unlock / lock

    fun createVault(password: String, confirm: String) {
        if (password.length < MIN_PASSWORD_LENGTH) { message = "Use at least $MIN_PASSWORD_LENGTH characters"; return }
        if (password != confirm) { message = "Passwords do not match"; return }
        val chars = password.toCharArray()
        viewModelScope.launch {
            busy = true
            try {
                val salt = CryptoManager.newSalt()
                val key = withContext(Dispatchers.Default) { CryptoManager.deriveKey(chars, salt, CryptoManager.PBKDF2_ITERATIONS) }
                settings.saveVaultParams(salt, CryptoManager.PBKDF2_ITERATIONS, CryptoManager.makeVerifier(key))
                vaultExists = true
                openSession(key)
                offerBiometric = biometric.isAvailable
            } finally {
                chars.fill('\u0000')
                busy = false
            }
        }
    }

    fun unlock(password: String) {
        val salt = settings.salt ?: return
        val verifier = settings.verifier ?: return
        val chars = password.toCharArray()
        viewModelScope.launch {
            busy = true
            try {
                val key = withContext(Dispatchers.Default) { CryptoManager.deriveKey(chars, salt, settings.iterations) }
                if (!CryptoManager.verify(key, verifier)) {
                    key.fill(0)
                    registerFailure()
                    return@launch
                }
                resetFailures()
                openSession(key)
                offerBiometric = biometric.isAvailable && !biometric.isEnrolled
            } finally {
                chars.fill('\u0000')
                busy = false
            }
        }
    }

    fun unlockWithBiometric(activity: FragmentActivity) {
        if (!biometric.isEnrolled) return
        biometric.unlock(activity, { key ->
            viewModelScope.launch {
                val verifier = settings.verifier
                if (verifier != null && CryptoManager.verify(key, verifier)) {
                    resetFailures()
                    openSession(key)
                } else {
                    key.fill(0)
                    biometric.disable()
                    biometricEnabled = false
                    message = "Biometric unlock is no longer valid. Use your master password."
                }
            }
        }, { error -> if (error != null) message = error })
    }

    private fun resetFailures() { settings.failedAttempts = 0; failedAttempts = 0 }

    private suspend fun registerFailure() {
        val count = settings.failedAttempts + 1
        settings.failedAttempts = count
        failedAttempts = count
        if (settings.wipeEnabled && count >= MAX_FAILED_ATTEMPTS) {
            wipeAll()
            message = "Too many failed attempts. The vault has been wiped."
        } else if (settings.wipeEnabled) {
            message = "Wrong master password. ${MAX_FAILED_ATTEMPTS - count} attempts left before the vault is wiped."
        } else {
            message = "Wrong master password"
        }
    }

    private suspend fun wipeAll() {
        lock()
        withContext(Dispatchers.IO) { dao.deleteAll() }
        biometric.disable()
        settings.clearAll()
        vaultExists = false
        biometricEnabled = false
        hasUnsavedBackupChanges = false
        wipeEnabled = false
        failedAttempts = 0
        idleTimeoutMillis = SettingsStore.DEFAULT_IDLE_MILLIS
    }

    private suspend fun openSession(key: ByteArray) {
        val records = withContext(Dispatchers.IO) { dao.getAll() }
        var damaged = 0
        val decoded = withContext(Dispatchers.Default) {
            records.mapNotNull { record ->
                try {
                    entryFromJSON(org.json.JSONObject(String(CryptoManager.open(key, record.payload, record.entryID.toByteArray()), Charsets.UTF_8)))
                } catch (e: Exception) {
                    damaged++
                    null
                }
            }
        }
        sessionKey = key
        replaceEntries(decoded)
        screen = Screen.HOME
        if (damaged > 0) message = "$damaged damaged record(s) could not be read"
    }

    fun lock() {
        sessionKey?.fill(0)
        sessionKey = null
        entries = emptyList()
        healthMap = emptyMap()
        editing = null
        viewingID = null
        isNewEntry = false
        query = ""
        categoryFilter = null
        attentionOnly = false
        pendingBackup = null
        offerBiometric = false
        biometricAutoPromptDone = false
        screen = Screen.UNLOCK
    }

    // ------------------------------------------------------------------ entries

    private fun replaceEntries(list: List<Entry>) {
        entries = list
        healthMap = PasswordTools.healthOf(list)
    }

    fun startNewEntry() { editing = Entry(); isNewEntry = true; screen = Screen.ENTRY }
    fun openDetail(entry: Entry) { viewingID = entry.entryID; screen = Screen.DETAIL }
    fun closeDetail() { viewingID = null; screen = Screen.HOME }
    fun editEntry(entry: Entry) { editing = entry; isNewEntry = false; screen = Screen.ENTRY }

    /** Leave the editor without saving: back to the detail view when editing, else the list. */
    fun closeEntry() {
        editing = null
        screen = if (!isNewEntry && viewingID != null) Screen.DETAIL else Screen.HOME
    }
    fun openSettings() { screen = Screen.SETTINGS }
    fun closeSettings() { screen = Screen.HOME }

    private fun encryptRecord(key: ByteArray, entry: Entry): EntryRecord = EntryRecord(
        entry.entryID, entry.updatedAt,
        CryptoManager.seal(key, entry.toJSON().toString().toByteArray(Charsets.UTF_8), entry.entryID.toByteArray()),
    )

    private fun markChanged() {
        settings.hasUnsavedBackupChanges = true
        hasUnsavedBackupChanges = true
    }

    fun saveEntry(rawDraft: Entry) {
        val key = sessionKey ?: return
        // Email entries are named by their address; every other kind uses its own name field.
        var draft = if (rawDraft.category == Category.EMAIL) rawDraft.copy(title = rawDraft.username.trim()) else rawDraft
        // Drop the Website/App second login unless the entry really is "Both".
        if (!draft.isBoth) draft = draft.copy(webURL = "", appName = "", appUsername = "", appPassword = "", appPasswordChangedAt = 0L)
        if (draft.title.isBlank()) {
            message = if (draft.category == Category.EMAIL) "Enter the email address" else "Enter a name for this credential"
            return
        }
        val now = System.currentTimeMillis()
        val old = entries.firstOrNull { it.entryID == draft.entryID }
        var history = draft.history
        var passwordAt = draft.passwordChangedAt
        var appPasswordAt = draft.appPasswordChangedAt
        if (old == null) {
            if (draft.password.isNotEmpty()) passwordAt = now
            if (draft.appPassword.isNotEmpty()) appPasswordAt = now
        } else {
            // Automatic password history: archive the previous value whenever a password or PIN is replaced.
            if (draft.password != old.password) {
                if (old.password.isNotEmpty()) history = history + HistoryItem(if (draft.isBoth) "Website Password" else "Password", old.password, now)
                passwordAt = if (draft.password.isEmpty()) 0L else now
            }
            if (draft.appPassword != old.appPassword) {
                if (old.appPassword.isNotEmpty()) history = history + HistoryItem("App Password", old.appPassword, now)
                appPasswordAt = if (draft.appPassword.isEmpty()) 0L else now
            }
            draft.extras.filter { it.type == ExtraType.SECRET }.forEach { extra ->
                val previous = old.extras.firstOrNull { it.uid == extra.uid }
                if (previous != null && previous.value.isNotEmpty() && previous.value != extra.value) {
                    history = history + HistoryItem(previous.label.ifBlank { "Credential" }, previous.value, now)
                }
            }
        }
        val saved = draft.copy(
            title = draft.title.trim(),
            extras = draft.extras.filter { it.value.isNotEmpty() }, // never keep empty boxes
            createdAt = old?.createdAt ?: draft.createdAt,
            updatedAt = now,
            passwordChangedAt = passwordAt,
            appPasswordChangedAt = appPasswordAt,
            history = history.takeLast(MAX_HISTORY),
        )
        persist(saved, key)
        editing = null
        if (old != null) { viewingID = saved.entryID; screen = Screen.DETAIL } else screen = Screen.HOME
    }

    private fun persist(saved: Entry, key: ByteArray) {
        val record = encryptRecord(key, saved)
        replaceEntries(entries.filter { it.entryID != saved.entryID } + saved)
        markChanged()
        viewModelScope.launch(Dispatchers.IO) { dao.upsert(record) }
    }

    fun togglePin(entry: Entry) {
        val key = sessionKey ?: return
        persist(entry.copy(pinned = !entry.pinned, updatedAt = System.currentTimeMillis()), key)
    }

    fun deleteEntry(entryID: String) {
        replaceEntries(entries.filter { it.entryID != entryID })
        markChanged()
        editing = null
        viewingID = null
        screen = Screen.HOME
        viewModelScope.launch(Dispatchers.IO) { dao.delete(entryID) }
    }

    // ------------------------------------------------------------------ backup / restore

    /** Encrypted .onelock bytes for the SAF export, or null if locked. */
    fun buildBackup(): ByteArray? {
        val key = sessionKey ?: return null
        val salt = settings.salt ?: return null
        return BackupManager.build(entries, key, salt, settings.iterations)
    }

    fun onBackupSaved() {
        settings.hasUnsavedBackupChanges = false
        hasUnsavedBackupChanges = false
        message = "Encrypted backup saved"
    }

    fun restore(password: String, mode: RestoreMode) {
        val blob = pendingBackup ?: return
        val chars = password.toCharArray()
        viewModelScope.launch {
            busy = true
            try {
                val incoming = withContext(Dispatchers.Default) { BackupManager.read(blob, chars) }
                val key = sessionKey ?: return@launch
                val toWrite = if (mode == RestoreMode.REPLACE) incoming else BackupManager.newerOnly(entries, incoming)
                val records = toWrite.map { encryptRecord(key, it) }
                withContext(Dispatchers.IO) {
                    if (mode == RestoreMode.REPLACE) dao.replaceAll(records) else dao.upsertAll(records)
                }
                replaceEntries(
                    if (mode == RestoreMode.REPLACE) incoming
                    else entries.filter { e -> toWrite.none { it.entryID == e.entryID } } + toWrite
                )
                if (mode == RestoreMode.REPLACE) {
                    settings.hasUnsavedBackupChanges = false
                    hasUnsavedBackupChanges = false
                } else if (toWrite.isNotEmpty()) markChanged()
                pendingBackup = null
                message = "Restored ${toWrite.size} credential(s)"
            } catch (e: VaultException) {
                message = e.message
            } catch (e: Exception) {
                message = "Restore failed. The file could not be processed."
            } finally {
                chars.fill('\u0000')
                busy = false
            }
        }
    }

    // ------------------------------------------------------------------ settings

    fun setIdleTimeout(millis: Long) { settings.idleTimeoutMillis = millis; idleTimeoutMillis = millis; ping() }
    fun changeWipeEnabled(enabled: Boolean) { settings.wipeEnabled = enabled; wipeEnabled = enabled }

    fun enableBiometric(activity: FragmentActivity) {
        val key = sessionKey ?: return
        biometric.enroll(activity, key) { ok ->
            biometricEnabled = ok
            message = if (ok) "Biometric unlock enabled" else "Biometric unlock was not enabled"
        }
    }

    fun disableBiometric() { biometric.disable(); biometricEnabled = false }

    // ------------------------------------------------------------------ clipboard (auto-clears after 25 s)

    fun copySecret(label: String, text: String) {
        if (text.isEmpty()) return
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
        clipboard.setPrimaryClip(clip)
        clipboardJob?.cancel()
        // appScope outlives the ViewModel, so a pending clear still fires if the activity is destroyed.
        clipboardJob = appScope.launch {
            for (second in CLIPBOARD_CLEAR_SECONDS downTo 1) {
                clipboardSeconds = second
                delay(1000)
            }
            clearClipboard()
        }
    }

    fun clearClipboardNow() {
        clipboardJob?.cancel()
        clearClipboard()
    }

    private fun clearClipboard() {
        clipboardSeconds = 0
        clipboard.clearPrimaryClip()
    }

    private companion object {
        const val MIN_PASSWORD_LENGTH = 10
        const val MAX_FAILED_ATTEMPTS = 10
        const val MAX_HISTORY = 20
        const val CLIPBOARD_CLEAR_SECONDS = 25
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}
