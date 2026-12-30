package com.local.monthlyexpense.UI

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.monthlyexpense.ExpenseModel
import com.local.monthlyexpense.Pad
import com.local.monthlyexpense.PadMode

@Composable
fun lockScreen(model: ExpenseModel, pad: Pad, useFingerprint: (() -> Unit)?) = Box(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp), Alignment.Center) {
    Column(Modifier.widthIn(max = 320.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        val size = if (pad.mode == PadMode.RECOVER) 8 else 4
        label(when (pad.mode) {
            PadMode.UNLOCK -> "Enter your PIN"
            PadMode.RECOVER -> "Enter your 8-digit recovery code"
            PadMode.CREATE -> "Choose a 4-digit PIN"
            PadMode.REPEAT -> "Enter the same PIN again"
            PadMode.TURN_OFF -> "Enter your PIN to turn off the lock"
        }, size = 17.sp, isBold = true, align = TextAlign.Center)
        Row(Modifier.padding(vertical = 8.dp).semantics { contentDescription = "${pad.typed.length} of $size digits entered" }, Arrangement.spacedBy(14.dp)) {
            repeat(size) { i -> Box(Modifier.size(14.dp).clip(CircleShape).background(if (i < pad.typed.length) INK else PAPER).border(2.dp, INK, CircleShape)) }
        }
        label(if (pad.isBusy) "Checking" else pad.error, Modifier.heightIn(min = 20.dp).semantics { liveRegion = LiveRegionMode.Polite }, 14.sp, if (pad.isBusy) SOFT else DANGER, isBold = true, align = TextAlign.Center)
        for (line in listOf("123", "456", "789", " 0<")) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (key in line) when (key) {
                ' ' -> Box(Modifier.weight(1f))
                '<' -> Box(Modifier.weight(1f).height(60.dp).clip(ROUND).clickable(role = Role.Button) { model.eraseKey() }, Alignment.Center) { Icon(Icons.ERASE, "Erase last digit", tint = INK) }
                else -> Box(Modifier.weight(1f).height(60.dp).clip(ROUND).background(CARD).clickable(role = Role.Button) { model.pressKey(key) }, Alignment.Center) { label("$key", size = 24.sp) }
            }
        }
        if (pad.mode == PadMode.UNLOCK) Row {
            if (useFingerprint != null) textButton("Use fingerprint") { useFingerprint() }
            textButton("Forgot PIN?") { model.openPad(PadMode.RECOVER) }
        } else textButton(if (pad.mode == PadMode.RECOVER) "Back" else "Cancel") { model.closePad() }
    }
}
