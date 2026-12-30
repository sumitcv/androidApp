package com.local.monthlyexpense.UI

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.monthlyexpense.Domain.money
import com.local.monthlyexpense.ExpenseModel
import com.local.monthlyexpense.PadMode
import com.local.monthlyexpense.Sheet

@Composable
fun settingsScreen(model: ExpenseModel, actions: PhoneActions) {
    val book = model.book
    page(top = { label("Settings", Modifier.fillMaxWidth(), 17.sp, isBold = true, align = TextAlign.Center) }, place = "settings", bottom = 16) {
        item { head("Theme") }
        item { themes() }
        item { head("Reminders") }
        item {
            if (model.canRemind) choice("Bill reminders are on", "A notification at about 9 in the morning for bills due today or late")
            else choice("Allow bill reminders", "Notifications are off, so the phone cannot remind you", actions.allowReminders)
        }
        item { head("Money") }
        item { val salary = book.salaryFor(model.thisMonth); choice("Monthly salary", if (salary > 0) money(salary) else "Not set") { model.sheet = Sheet.Salary } }
        item { choice("Category limits", if (book.limits.isEmpty()) "Not set. Get a warning when a category goes over" else "Warns you when a category goes over") { model.sheet = Sheet.Limits } }
        item { head("New month") }
        item {
            Row(Modifier.fillMaxWidth().clip(ROUND).background(CARD).outlined().toggleable(book.autoCopy, role = Role.Switch) { model.toggleAutoCopy() }.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { label("Copy last month automatically", isBold = true); soft("Fills a new month with your last list, all unpaid") }
                Switch(book.autoCopy, null, colors = SwitchDefaults.colors(checkedTrackColor = PAID))
            }
        }
        item { head("Backup") }
        item { choice("Save a backup", "Keeps all your data in a file you choose. Do this before changing phones", actions.saveBackup) }
        item { choice("Restore a backup", "Replaces what is in the app now", actions.openBackup) }
        item { head("Privacy") }
        item {
            if (model.isLockOn) choice("Turn off app lock", "The app asks for your PIN" + (if (actions.useFingerprint != null) " or fingerprint" else "") + " when it opens") { model.openPad(PadMode.TURN_OFF) }
            else choice("Turn on app lock", "Ask for a 4-digit PIN" + (if (actions.useFingerprint != null) " or fingerprint" else "") + " when the app opens") { model.openPad(PadMode.CREATE) }
        }
        item { head("Delete") }
        item { choice("Delete a month", "Choose the month and what to remove from it") { if (book.filledMonths().isEmpty()) model.show("There is nothing to delete yet.") else model.sheet = Sheet.DeleteMonth } }
    }
}

@Composable
private fun head(text: String) = title(text, Modifier.padding(start = 4.dp, top = 6.dp))

@Composable
private fun choice(name: String, detail: String, onClick: (() -> Unit)? = null) = Column(
    Modifier.fillMaxWidth().clip(ROUND).background(CARD).outlined().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(16.dp, 12.dp)) {
    label(name, isBold = true)
    soft(detail)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun themes() {
    val context = LocalContext.current
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        for (look in Look.entries) {
            val isOn = look == Look.current
            Row(Modifier.clip(ROUND).background(CARD).border(if (isOn) 2.dp else 1.dp, if (isOn) ACTION else LINE, ROUND).selectable(isOn, role = Role.RadioButton) { Look.choose(context, look) }.heightIn(min = 48.dp).padding(horizontal = 12.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Row(Modifier.clip(CircleShape).border(1.dp, EDGE, CircleShape)) { Box(Modifier.size(11.dp, 22.dp).background(look.paper)); Box(Modifier.size(11.dp, 22.dp).background(look.action)) }
                label(look.title, size = 14.sp, isBold = isOn)
            }
        }
    }
}
