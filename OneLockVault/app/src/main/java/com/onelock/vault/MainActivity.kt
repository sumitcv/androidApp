package com.onelock.vault

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : FragmentActivity() {
    private val vm: VaultViewModel by viewModels()

    // True while a system file picker is open; picking a file stops this activity and must not lock the vault.
    private var pickerOpen = false
    private val handler = Handler(Looper.getMainLooper())
    private val idleLock = Runnable { vm.lock() }
    // If the user leaves for good while a picker is open, still lock after a grace period.
    private val pickerGraceLock = Runnable { pickerOpen = false; vm.lock() }

    // Launchers are registered once on the activity, so any code path can start them inside try/catch.
    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        pickerOpen = false
        if (uri != null) writeBackup(uri) else vm.discardNewPasswordBackup()
    }
    private val openLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pickerOpen = false
        uri?.let { readBackup(it) }
    }
    private val getContentLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        pickerOpen = false
        uri?.let { readBackup(it) }
    }
    private val shareLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { pickerOpen = false }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light "paper" UI: dark status/navigation icons on a transparent bar.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        // Blocks screenshots, screen recording and the recent-apps thumbnail.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        vm.activityPing = { resetIdleTimer() }

        setContent {
            // Every text field in the app asks the keyboard not to learn what is typed (incognito typing).
            oneLockTheme {
                noPersonalizedLearning {
                    val snackbar = remember { SnackbarHostState() }
                    LaunchedEffect(vm.message) {
                        val text = vm.message ?: return@LaunchedEffect
                        snackbar.showSnackbar(text)
                        vm.message = null
                    }
                    appRoot(vm, this@MainActivity, snackbar, onExport = { startExport() }, onRestore = { startRestore() })
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        handler.removeCallbacks(pickerGraceLock)
    }

    override fun onResume() {
        super.onResume()
        resetIdleTimer()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        resetIdleTimer()
    }

    /** ON_STOP: lock immediately when the app is no longer visible. */
    override fun onStop() {
        super.onStop()
        handler.removeCallbacks(idleLock)
        if (pickerOpen) handler.postDelayed(pickerGraceLock, PICKER_GRACE_MILLIS) else vm.lock()
    }

    override fun onDestroy() {
        handler.removeCallbacks(idleLock)
        vm.activityPing = null
        super.onDestroy()
    }

    private fun resetIdleTimer() {
        handler.removeCallbacks(idleLock)
        if (vm.isUnlocked) handler.postDelayed(idleLock, vm.idleTimeoutMillis)
    }

    // ------------------------------------------------------------------ backup: every path is guarded

    private fun startExport() {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val name = "OneLock-Backup-$stamp.onelock"
        pickerOpen = true
        try {
            exportLauncher.launch(name)
        } catch (e: ActivityNotFoundException) {
            // No file manager on this phone: fall back to the share sheet (Drive, Gmail, Files...).
            pickerOpen = false
            shareBackup(name)
        } catch (e: SecurityException) {
            pickerOpen = false
            vm.message = "Android blocked access to file storage."
        } catch (e: Exception) {
            pickerOpen = false
            vm.message = "Could not open the file picker."
        }
    }

    private fun startRestore() {
        pickerOpen = true
        try {
            openLauncher.launch(arrayOf("*/*"))
        } catch (e: ActivityNotFoundException) {
            try {
                getContentLauncher.launch("*/*")
            } catch (e2: Exception) {
                pickerOpen = false
                vm.message = "No file manager found to pick a backup."
            }
        } catch (e: SecurityException) {
            pickerOpen = false
            vm.message = "Android blocked access to file storage."
        } catch (e: Exception) {
            pickerOpen = false
            vm.message = "Could not open the file picker."
        }
    }

    private fun writeBackup(uri: Uri) {
        val bytes = vm.buildBackup()
        if (bytes == null) { vm.message = "Vault is locked. Backup not saved."; return }
        try {
            val stream = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No output stream")
            stream.use { it.write(bytes) }
            vm.onBackupSaved()
        } catch (e: SecurityException) {
            vm.message = "No permission to write to that location."
        } catch (e: IOException) {
            vm.message = "Could not write the backup file. Try another location."
        } catch (e: Exception) {
            vm.message = "Backup failed."
        }
    }

    private fun readBackup(uri: Uri) {
        try {
            val stream = contentResolver.openInputStream(uri) ?: throw IOException("No input stream")
            val bytes = stream.use { it.readBytes() }
            if (bytes.size > MAX_BACKUP_BYTES) { vm.message = "That file is too large to be a backup."; return }
            vm.pendingBackup = bytes // the restore dialog asks for the password and Merge/Replace
        } catch (e: SecurityException) {
            vm.message = "No permission to read that file."
        } catch (e: IOException) {
            vm.message = "Could not read that file."
        } catch (e: OutOfMemoryError) {
            vm.message = "That file is too large to be a backup."
        } catch (e: Exception) {
            vm.message = "Could not open that file."
        }
    }

    private fun shareBackup(name: String) {
        val bytes = vm.buildBackup()
        if (bytes == null) { vm.message = "Vault is locked. Backup not saved."; return }
        try {
            val dir = File(cacheDir, "backups").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val file = File(dir, name).apply { writeBytes(bytes) }
            val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            pickerOpen = true
            shareLauncher.launch(Intent.createChooser(send, "Save encrypted backup to…"))
            vm.message = "No file manager found, so choose an app to receive the backup (Drive, Files...)."
        } catch (e: ActivityNotFoundException) {
            pickerOpen = false
            vm.message = "No app is available to save the backup."
        } catch (e: Exception) {
            pickerOpen = false
            vm.message = "Could not prepare the backup file."
        }
    }

    private companion object {
        const val PICKER_GRACE_MILLIS = 120_000L
        const val MAX_BACKUP_BYTES = 50_000_000
    }
}

@Composable
private fun appRoot(
    vm: VaultViewModel, activity: FragmentActivity, snackbar: SnackbarHostState,
    onExport: () -> Unit, onRestore: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AnimatedContent(
            targetState = vm.screen,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "screens",
        ) { screen ->
            when (screen) {
                Screen.UNLOCK -> unlockScreen(vm, activity)
                Screen.HOME -> homeScreen(vm, onExport)
                Screen.DETAIL -> detailScreen(vm)
                Screen.ENTRY -> entryScreen(vm)
                Screen.SETTINGS -> settingsScreen(vm, activity, onExport, onRestore)
            }
        }

        // Clipboard countdown: a quiet pill under the top bar.
        AnimatedVisibility(
            visible = vm.clipboardSeconds > 0,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 60.dp),
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut(),
        ) {
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 2.dp) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("copied • clears in ${vm.clipboardSeconds}s", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.inverseOnSurface)
                    TextButton(onClick = { vm.clearClipboardNow() }) { Text("clear now", color = MaterialTheme.colorScheme.inversePrimary) }
                }
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 84.dp, start = 12.dp, end = 12.dp),
        ) { data ->
            Snackbar(data, shape = SOFT_SHAPE, containerColor = INK, contentColor = CREAM, actionColor = MaterialTheme.colorScheme.inversePrimary)
        }
    }

    if (vm.pendingBackup != null && vm.isUnlocked) restoreDialog(vm)

    if (vm.offerBiometric && vm.screen == Screen.HOME) {
        AlertDialog(
            onDismissRequest = { vm.offerBiometric = false },
            title = { Text("Enable biometric unlock?") },
            text = { Text("Unlock with your fingerprint or face. Your master password stays the fallback.") },
            confirmButton = { TextButton(onClick = { vm.offerBiometric = false; vm.enableBiometric(activity) }) { Text("Enable") } },
            dismissButton = { TextButton(onClick = { vm.offerBiometric = false }) { Text("Not now") } },
        )
    }
}

@Composable
private fun restoreDialog(vm: VaultViewModel) {
    var password by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(RestoreMode.MERGE) }
    AlertDialog(
        onDismissRequest = { if (!vm.busy) vm.pendingBackup = null },
        title = { Text("Restore backup") },
        text = {
            Column {
                Text("Enter the master password this backup was made with.")
                OutlinedTextField(
                    password, { password = it; vm.ping() }, label = { Text("Backup master password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = SOFT_SHAPE, colors = softFieldColors(),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
                restoreOption("Merge — add new and newer entries, keep the rest", mode == RestoreMode.MERGE) { mode = RestoreMode.MERGE }
                restoreOption("Replace — delete current entries, use the backup only", mode == RestoreMode.REPLACE) { mode = RestoreMode.REPLACE }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.restore(password, mode); password = "" }, enabled = password.isNotEmpty() && !vm.busy) { Text("Restore") }
        },
        dismissButton = { TextButton(onClick = { vm.pendingBackup = null }, enabled = !vm.busy) { Text("Cancel") } },
    )
}

@Composable
private fun restoreOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.padding(start = 8.dp, top = 6.dp, bottom = 6.dp), style = MaterialTheme.typography.bodySmall)
    }
}
