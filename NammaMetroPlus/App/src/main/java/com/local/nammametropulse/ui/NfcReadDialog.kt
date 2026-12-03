package com.local.nammametropulse.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.nfc.tech.NfcA
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What a contactless tap reveals without any key: the chip's identifier and how it talks. */
data class NfcReadResult(val uidHex: String, val technologies: List<String>, val detail: List<String>)

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

internal fun readTag(tag: Tag): NfcReadResult {
    val uid = tag.id.joinToString(":") { "%02X".format(it) }
    val technologies = tag.techList.map { it.substringAfterLast('.') }
    val detail = mutableListOf<String>()
    NfcA.get(tag)?.let { nfcA ->
        detail += "ATQA ${nfcA.atqa.joinToString("") { "%02X".format(it) }}, SAK %02X".format(nfcA.sak.toInt() and 0xFF)
    }
    IsoDep.get(tag)?.let { isoDep ->
        isoDep.historicalBytes?.takeIf { it.isNotEmpty() }?.let { detail += "Historical bytes ${it.joinToString("") { b -> "%02X".format(b) }}" }
        isoDep.hiLayerResponse?.takeIf { it.isNotEmpty() }?.let { detail += "Higher-layer response ${it.joinToString("") { b -> "%02X".format(b) }}" }
        detail += "Smart-card (ISO-DEP) chip"
    }
    return NfcReadResult(uid, technologies, detail)
}

/**
 * Tap-to-read helper. Holding a card against the back of the phone shows its identifier and chip type. Namma Metro's
 * closed-loop card keeps its balance in an encrypted chip that only BMRCL's system can read, so the money is not
 * shown here; the dialog says so.
 */
@Composable
fun NfcReadDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val adapter = remember(activity) { activity?.let { NfcAdapter.getDefaultAdapter(it) } }
    var result by remember { mutableStateOf<NfcReadResult?>(null) }

    DisposableEffect(adapter, activity) {
        if (adapter != null && activity != null && adapter.isEnabled) {
            val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or
                NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
            // The callback arrives on a background thread; writing the state is safe from there.
            adapter.enableReaderMode(activity, { tag -> result = readTag(tag) }, flags, null)
        }
        onDispose {
            if (adapter != null && activity != null && !activity.isDestroyed) adapter.disableReaderMode(activity)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("NFC tap to read", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    adapter == null -> Text("This phone has no NFC reader.")
                    !adapter.isEnabled -> {
                        Text("NFC is switched off. Turn it on, then come back and tap the card.")
                        OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }) { Text("Open NFC settings") }
                    }
                    result == null -> Text("Hold the card against the back of the phone, near the camera, and keep it still.")
                    else -> {
                        val read = result!!
                        Text("Card identifier", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(read.uidHex, fontSize = 18.sp, fontWeight = FontWeight.Black, style = TabularFigures)
                        Text("Chip technologies: ${read.technologies.joinToString(", ")}", fontSize = 13.sp)
                        read.detail.forEach { Text(it, fontSize = 13.sp) }
                    }
                }
                Text(
                    "The balance of a Namma Metro closed-loop (DESFire) card sits in an encrypted chip that only the BMRCL system can " +
                        "read, so a phone cannot show it. Check the balance with the portal button, or at an AFC gate or customer service desk. " +
                        "Some cards show a different identifier on every tap, which is normal.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("DONE", fontWeight = FontWeight.Bold) } },
    )
}
