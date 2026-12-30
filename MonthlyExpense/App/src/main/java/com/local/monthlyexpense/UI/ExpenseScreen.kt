package com.local.monthlyexpense.UI

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.monthlyexpense.Domain.count
import com.local.monthlyexpense.ExpenseModel
import com.local.monthlyexpense.PadMode
import com.local.monthlyexpense.Screen
import com.local.monthlyexpense.Sheet

/** The things only the activity can do. [useFingerprint] is null when the phone has none set up. */
class PhoneActions(
    val saveBackup: () -> Unit = {},
    val openBackup: () -> Unit = {},
    val saveExcel: () -> Unit = {},
    val savePDF: () -> Unit = {},
    val allowReminders: () -> Unit = {},
    val useFingerprint: (() -> Unit)? = null,
)

@Composable
fun expenseScreen(model: ExpenseModel, actions: PhoneActions) = expenseTheme {
    Box(Modifier.fillMaxSize().background(PAPER)) {
        val pad = model.pad
        if (pad != null) {
            BackHandler(enabled = !model.isLocked || pad.mode == PadMode.RECOVER) { model.closePad() }
            lockScreen(model, pad, actions.useFingerprint)
            return@Box
        }
        BackHandler(enabled = model.screen != Screen.MONTH) { model.goBack() }
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Box(Modifier.weight(1f)) {
                when (model.screen) {
                    Screen.MONTH -> monthScreen(model)
                    Screen.CHART -> chartScreen(model)
                    Screen.YEAR -> yearScreen(model, actions)
                    Screen.ITEM -> itemScreen(model)
                    Screen.SETTINGS -> settingsScreen(model, actions)
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (model.screen == Screen.MONTH) addButton { model.sheet = Sheet.EntryForm(null, null) }
                    messageBar(model)
                }
            }
            tabs(model)
        }
        sheets(model, actions)
    }
}

@Composable
private fun addButton(onClick: () -> Unit) = Row(
    Modifier.shadow(6.dp, ROUND).background(ACTION).selectable(false, role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Icon(Icons.PLUS, null, Modifier.size(20.dp), tint = ON_ACTION)
    label("Add expense", color = ON_ACTION, isBold = true)
}

@Composable
private fun messageBar(model: ExpenseModel) {
    val message = model.message ?: return
    Row(Modifier.fillMaxWidth().shadow(4.dp, ROUND).background(ACTION).heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
        label(message.text, Modifier.weight(1f).padding(vertical = 8.dp), 14.sp, ON_ACTION)
        if (message.undo != null) textButton("Undo", ON_ACTION) { model.undo() }
    }
}

@Composable
private fun tabs(model: ExpenseModel) {
    val due = model.book.alerts(model.today).size
    val current = if (model.screen == Screen.ITEM) model.itemFrom else model.screen
    Row(Modifier.fillMaxWidth().background(CARD).lineAbove().navigationBarsPadding()) {
        for ((screen, icon, name) in listOf(Triple(Screen.MONTH, Icons.MONTH, "Month"), Triple(Screen.CHART, Icons.CHART, "Chart"), Triple(Screen.YEAR, Icons.YEAR, "Year"), Triple(Screen.SETTINGS, Icons.SETTINGS, "Settings"))) {
            val isOn = screen == current
            Column(Modifier.weight(1f).selectable(isOn, role = Role.Tab) { model.openTab(screen) }.heightIn(min = 56.dp).padding(vertical = 6.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                BadgedBox({ if (screen == Screen.MONTH && due > 0) Badge(containerColor = DANGER, contentColor = CARD) { Text("$due", Modifier.semantics { contentDescription = "${count(due, "payment")} due" }) } }) {
                    Icon(icon, null, Modifier.size(22.dp), tint = if (isOn) INK else SOFT)
                }
                label(name, size = 13.sp, color = if (isOn) INK else SOFT, isBold = isOn)
            }
        }
    }
}

/** A top bar with a scrolling list under it. The list starts at the top again whenever [place] changes. */
@Composable
fun page(top: @Composable RowScope.() -> Unit, place: Any, bottom: Int = 80, content: LazyListScope.() -> Unit) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { top() }
    key(place) {
        LazyColumn(Modifier.fillMaxSize().lineAbove(), rememberLazyListState(), PaddingValues(12.dp, 8.dp, 12.dp, bottom.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}
