package com.local.monthlyexpense.UI

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.monthlyexpense.Domain.Category
import com.local.monthlyexpense.Domain.Entry
import com.local.monthlyexpense.ExpenseModel

/** An item being carried to another category. All positions are measured from the root of the screen. */
class ItemMove {
    var entry by mutableStateOf<Entry?>(null); private set
    var fromId = ""; private set
    var finger by mutableStateOf(Offset.Zero); private set
    private var hasLeftStart by mutableStateOf(false)
    private var start = Offset.Zero
    val places = mutableMapOf<String, Rect>()

    /** Nothing is chosen until the finger has really moved, so a long press alone never moves an item. */
    val targetId get() = if (!hasLeftStart) null else places.entries.find { finger in it.value }?.key?.takeIf { it != fromId }

    fun begin(entry: Entry, catId: String, at: Offset) { places.clear(); fromId = catId; start = at; finger = at; hasLeftStart = false; this.entry = entry }
    fun follow(by: Offset, slop: Float) { finger += by; if ((finger - start).getDistance() > slop) hasLeftStart = true }
    fun end() { entry = null; places.clear() }
}

/** Hold the row, then drag it. The list underneath stays where it is. */
fun Modifier.movable(move: ItemMove, entry: Entry, catId: String, onDrop: (Entry, String) -> Unit) = composed {
    val current by rememberUpdatedState(entry)
    val drop by rememberUpdatedState(onDrop)
    val haptic = LocalHapticFeedback.current
    val row = remember { arrayOfNulls<LayoutCoordinates>(1) }
    onGloballyPositioned { row[0] = it }.pointerInput(entry.id, catId) {
        detectDragGesturesAfterLongPress(
            onDragStart = { at ->
                row[0]?.takeIf { it.isAttached }?.let {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    move.begin(current, catId, it.localToRoot(at))
                }
            },
            onDragEnd = {
                val target = move.targetId
                val moved = move.entry
                move.end()
                if (moved != null && target != null) drop(moved, target)
            },
            onDragCancel = { move.end() },
        ) { change, by -> change.consume(); move.follow(by, 24.dp.toPx()) }
    }
}

/** While an item is held, every category is shown at once, so there is no need to scroll to the right one. */
@Composable
fun moveTargets(model: ExpenseModel, move: ItemMove) {
    val entry = move.entry ?: return
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().background(PAPER).onGloballyPositioned { origin = it.positionInRoot() }) {
        Column(Modifier.fillMaxSize().padding(12.dp), Arrangement.spacedBy(8.dp)) {
            title("Drop ${entry.name} on a category", Modifier.padding(4.dp))
            for (cat in model.book.categoriesIn(model.month)) target(cat, move, Modifier.weight(1f, fill = false))
            soft("Let go anywhere else to leave it where it is.", Modifier.padding(4.dp))
        }
        Row(Modifier.offset { val at = move.finger - origin; IntOffset((at.x - 90.dp.toPx()).toInt().coerceAtLeast(0), (at.y - 64.dp.toPx()).toInt()) }
            .shadow(8.dp, ROUND).background(ACTION).widthIn(max = 280.dp).padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            label(entry.name, Modifier.weight(1f, fill = false), color = ON_ACTION, isBold = true)
            amount(entry.amt, color = ON_ACTION)
        }
    }
}

@Composable
private fun target(cat: Category, move: ItemMove, modifier: Modifier) {
    val isOver = move.targetId == cat.id
    Row(modifier.fillMaxWidth().heightIn(max = 64.dp).onGloballyPositioned { move.places[cat.id] = it.boundsInRoot() }
        .background(cat.tone.wash(if (isOver) .3f else .07f), ROUND).border(if (isOver) 3.dp else 1.dp, if (isOver) cat.tone else LINE, ROUND).fillMaxSize().padding(horizontal = 16.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        dot(cat.tone)
        label(cat.name, Modifier.weight(1f), 16.sp, isBold = true)
        if (cat.id == move.fromId) soft("Here now") else if (isOver) label("Drop here", size = 13.sp, isBold = true)
    }
}
