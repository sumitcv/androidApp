package com.local.monthlyexpense

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.local.monthlyexpense.UI.Look
import com.local.monthlyexpense.UI.PhoneActions
import com.local.monthlyexpense.UI.expenseScreen
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val model: ExpenseModel by viewModels { viewModelFactory { initializer { ExpenseModel(application) } } }
    private var fingerprint: CancellationSignal? = null

    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(model::writeBackup) }
    private val saveExcel = registerForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { it?.let(model::writeExcel) }
    private val savePDF = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { it?.let(model::writePDF) }
    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::readBackup) }
    private val askNotice = registerForActivityResult(ActivityResultContracts.RequestPermission()) { model.onShown(); if (!it) openNoticeSettings() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(Look.current.paper.toArgb()))
        enableEdgeToEdge()
        val actions = PhoneActions(
            saveBackup = { saveBackup.launch("ExpenseBackup-${LocalDate.now()}.json") },
            openBackup = { openBackup.launch(arrayOf("*/*")) },
            saveExcel = { saveExcel.launch("ExpenseReport-${model.year}.xlsx") },
            savePDF = { savePDF.launch("ExpenseReport-${model.year}.pdf") },
            allowReminders = ::allowReminders,
            useFingerprint = if (hasFingerprint()) ::askFingerprint else null,
        )
        setContent {
            // The bar icons and the colour behind the app follow the chosen theme.
            LaunchedEffect(Look.current) {
                val bars = if (Look.current.isDark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(bars, bars)
                window.setBackgroundDrawable(ColorDrawable(Look.current.paper.toArgb()))
            }
            // Hide the screen from recent apps and screenshots while the lock is in use.
            LaunchedEffect(model.isLockOn) {
                if (model.isLockOn) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            expenseScreen(model, actions)
        }
    }

    override fun onStart() { super.onStart(); model.onShown() }
    override fun onResume() { super.onResume(); if (model.isLocked && fingerprint == null && hasFingerprint()) askFingerprint() }
    override fun onStop() { super.onStop(); model.onHidden(); fingerprint?.cancel(); fingerprint = null }

    private fun allowReminders() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) askNotice.launch(android.Manifest.permission.POST_NOTIFICATIONS) else openNoticeSettings()
    }

    private fun openNoticeSettings() = startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

    private fun hasFingerprint() =
        getSystemService(BiometricManager::class.java).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    private fun askFingerprint() {
        val signal = CancellationSignal()
        fingerprint = signal
        BiometricPrompt.Builder(this).setTitle("Unlock Monthly Expense")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButton("Use PIN", mainExecutor) { _, _ -> }
            .build().authenticate(signal, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { if (model.isLocked) model.unlock() }
            })
    }
}
