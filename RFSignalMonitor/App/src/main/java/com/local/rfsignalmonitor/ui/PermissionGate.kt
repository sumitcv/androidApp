package com.local.rfsignalmonitor.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** Runtime permissions this app needs. Background location is intentionally NOT requested: nothing runs in the background. */
val REQUIRED_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
    Manifest.permission.READ_PHONE_STATE,
)

fun hasRequiredPermissions(context: Context): Boolean =
    REQUIRED_PERMISSIONS.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

private enum class GateStep { RATIONALE, DENIED, PERMANENTLY_DENIED }

/**
 * Shows a rationale before asking, handles "denied" and "don't ask again" (sends the user to app settings),
 * re-checks when the user returns to the app, and warns when the phone's Location switch is off
 * (Android returns no cell info at all in that case).
 */
@Composable
fun PermissionGate(onOpenAppSettings: () -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var isGranted by remember { mutableStateOf(hasRequiredPermissions(context)) }
    var isLocationOn by remember { mutableStateOf(isLocationEnabled(context)) }
    var step by remember { mutableStateOf(GateStep.RATIONALE) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isGranted = hasRequiredPermissions(context)
        isLocationOn = isLocationEnabled(context)
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        isGranted = hasRequiredPermissions(context)
        if (!isGranted) {
            val activity = context as? Activity
            val canAskAgain = activity != null && result.keys.any { activity.shouldShowRequestPermissionRationale(it) }
            step = if (canAskAgain) GateStep.DENIED else GateStep.PERMANENTLY_DENIED
        }
    }

    if (!isGranted) {
        PermissionScreen(
            step = step,
            onRequest = { launcher.launch(REQUIRED_PERMISSIONS) },
            onOpenSettings = onOpenAppSettings,
        )
        return
    }

    content()

    if (!isLocationOn) {
        AlertDialog(
            onDismissRequest = { isLocationOn = true },
            title = { Text("Location is switched off") },
            text = {
                Text(
                    "Android hides cell tower details (PCI, band, ARFCN, RSRP per cell) unless the phone's Location " +
                        "switch is on. The app does not record your position; it is an Android requirement for reading cell info.",
                )
            },
            confirmButton = {
                TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) { Text("TURN ON") }
            },
            dismissButton = { TextButton(onClick = { isLocationOn = true }) { Text("LATER") } },
            containerColor = CARD,
        )
    }
}

@Composable
private fun PermissionScreen(step: GateStep, onRequest: () -> Unit, onOpenSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(BACKGROUND).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("📡", fontSize = 56.sp)
        Spacer(Modifier.height(12.dp))
        Text("RF Signal & 5G Monitor", color = TEXT, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(CARD).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RationaleRow("📍", "Precise location", "Android only reveals serving-cell details (PCI, TAC, band, RSRP) to apps with precise location. Your position is never stored or sent anywhere.")
            RationaleRow("📶", "Phone state", "Needed to see both SIMs, 4G / 5G NSA / 5G SA mode and service state.")
            RationaleRow("🔒", "Stays on the phone", "No account, no upload. Ping only contacts the host you pick (default 8.8.8.8).")
        }
        Spacer(Modifier.height(24.dp))
        when (step) {
            GateStep.RATIONALE, GateStep.DENIED -> {
                if (step == GateStep.DENIED) {
                    Text("Both permissions are required to read signal data.", color = FAIR_YELLOW, fontSize = 14.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                }
                Button(
                    onClick = onRequest,
                    colors = ButtonDefaults.buttonColors(containerColor = ACCENT_CYAN, contentColor = Color.Black),
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                ) { Text("ALLOW ACCESS", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            }
            GateStep.PERMANENTLY_DENIED -> {
                Text(
                    "Permission was denied with \"Don't ask again\". Open App settings → Permissions and allow Location (Precise) and Phone.",
                    color = FAIR_YELLOW,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.buttonColors(containerColor = ACCENT_CYAN, contentColor = Color.Black),
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                ) { Text("OPEN APP SETTINGS", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            }
        }
    }
}

@Composable
private fun RationaleRow(icon: String, title: String, text: String) {
    Row {
        Text(icon, fontSize = 22.sp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = TEXT, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(text, color = MUTED, fontSize = 13.sp)
        }
    }
}

private fun isLocationEnabled(context: Context): Boolean =
    context.getSystemService(LocationManager::class.java)?.isLocationEnabled ?: true
