package com.local.nammametropulse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What the app is currently allowed to do, refreshed whenever the screen comes back. */
data class PermissionSnapshot(
    val hasLocation: Boolean = false,
    val hasPreciseLocation: Boolean = false,
    /** Always true below Android 13, where no permission is needed. */
    val hasNotifications: Boolean = true,
    val isGpsOn: Boolean = true,
    /** Location was denied with "Don't ask again", so only the Settings app can grant it now. */
    val isLocationPermanentlyDenied: Boolean = false,
    val hasRequestedBefore: Boolean = false,
) {
    val needsAttention: Boolean
        get() = !hasLocation || !isGpsOn || !hasPreciseLocation || !hasNotifications
}

/** Asked once, before the system dialog, so the request makes sense to the commuter. */
@Composable
fun PermissionRationaleDialog(onContinue: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Two quick permissions", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("📍  Location — to find the metro station nearest to you and work out how long you need to walk. It never leaves your phone.")
                Text("🔔  Notifications — so the countdown can sit on your lock screen while you walk, without unlocking.")
                Text("You can skip both and pick a station by hand.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onContinue) { Text("CONTINUE", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("NOT NOW") } },
    )
}

@Composable
fun PermissionBanners(
    permissions: PermissionSnapshot,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            !permissions.hasLocation -> Banner(
                title = "📍 Location is off",
                message = "Allow location to find your nearest station and walking time — or pick a station by hand.",
                actionLabel = if (permissions.isLocationPermanentlyDenied) "Open settings" else "Allow",
                onAction = if (permissions.isLocationPermanentlyDenied) onOpenAppSettings else onRequestPermissions,
            )
            !permissions.isGpsOn -> Banner(
                title = "📍 GPS is switched off",
                message = "Turn on Location in the phone's quick settings so your position can be found.",
                actionLabel = "Turn on",
                onAction = onOpenLocationSettings,
            )
            !permissions.hasPreciseLocation -> Banner(
                title = "📍 Approximate location only",
                message = "The nearest station may be wrong. In settings, switch Location to \"Precise\".",
                actionLabel = "Settings",
                onAction = onOpenAppSettings,
            )
        }
        if (!permissions.hasNotifications) {
            Banner(
                title = "🔔 Notifications are off",
                message = "The lock-screen countdown needs notification permission. The countdown inside the app still works.",
                actionLabel = if (permissions.hasRequestedBefore) "Settings" else "Allow",
                onAction = if (permissions.hasRequestedBefore) onOpenAppSettings else onRequestPermissions,
            )
        }
    }
}

@Composable
private fun Banner(title: String, message: String, actionLabel: String, onAction: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFFFFF3CD),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color(0xFF4D3B00), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(2.dp))
                Text(message, color = Color(0xFF5C4A10), fontSize = 14.sp)
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4D3B00), contentColor = Color.White),
            ) { Text(actionLabel, fontWeight = FontWeight.Bold) }
        }
    }
}
