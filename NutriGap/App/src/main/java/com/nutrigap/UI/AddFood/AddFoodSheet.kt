package com.nutrigap.UI.AddFood

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nutrigap.Domain.FoodCatalog
import com.nutrigap.Domain.FoodItem
import com.nutrigap.Domain.FoodSearch
import com.nutrigap.Domain.MealDraft
import com.nutrigap.Domain.MealLine
import com.nutrigap.UI.Caption
import com.nutrigap.UI.ChipGrid
import com.nutrigap.UI.PaperButton
import com.nutrigap.UI.PaperChip
import com.nutrigap.UI.PaperTextField
import com.nutrigap.UI.Theme.Paper
import com.nutrigap.UI.Theme.PaperDimens
import com.nutrigap.UI.Theme.PaperShapes
import com.nutrigap.UI.formatKcal
import com.nutrigap.UI.formatLongDate
import com.nutrigap.UI.formatProtein
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MAX_LIST_ROWS = 8
private val clockFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

/**
 * Add or edit a meal. Type to search (with aliases like "tea" → Chai); before typing,
 * the list shows foods the user logged recently.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFoodSheet(
    day: LocalDate,
    initialDraft: MealDraft,
    initialTime: LocalTime,
    isEditing: Boolean,
    allFoods: List<FoodItem>,
    recentFoods: List<FoodItem>,
    onDismiss: () -> Unit,
    onSave: (MealDraft, Long) -> Unit,
    onDelete: () -> Unit,
    onCreateCustomFood: (name: String, unit: String, kcal: Int, protein: Double, onCreated: (FoodItem) -> Unit) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusManager = LocalFocusManager.current
    var draft by remember { mutableStateOf(initialDraft) }
    var query by remember { mutableStateOf("") }
    var hour by remember { mutableIntStateOf(initialTime.hour) }
    var minute by remember { mutableIntStateOf(initialTime.minute) }
    var showTimePicker by remember { mutableStateOf(false) }
    var customFoodName by remember { mutableStateOf<String?>(null) }

    fun add(food: FoodItem) {
        draft = draft.addFood(food)
        query = ""
        focusManager.clearFocus()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = PaperShapes.sheet,
        containerColor = Paper.card,
        contentColor = Paper.ink,
        tonalElevation = 0.dp,
        scrimColor = Paper.ink.copy(alpha = 0.35f)
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (isEditing) "Edit Meal" else "Add Food", style = MaterialTheme.typography.headlineMedium, color = Paper.ink)
                    Caption(if (day == LocalDate.now()) "Today" else formatLongDate(day))
                }
                if (isEditing) {
                    Text(
                        "Delete",
                        style = MaterialTheme.typography.labelLarge,
                        color = Paper.brickRed,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(PaperShapes.chip)
                            .clickable(onClick = onDelete)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            PaperTextField(
                value = query,
                onValueChange = { query = it },
                label = "Search food",
                placeholder = "e.g. tea, roti, noodles",
                leading = { Icon(Icons.Filled.Search, contentDescription = null, tint = Paper.inkSoft) },
                trailing = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = Paper.inkSoft)
                        }
                    }
                } else null,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))

            val listFoods: List<FoodItem>
            val listTitle: String
            if (query.isNotBlank()) {
                listFoods = FoodSearch.search(query, allFoods, MAX_LIST_ROWS)
                listTitle = if (listFoods.isEmpty()) "No match" else "Suggestions"
            } else if (recentFoods.isNotEmpty()) {
                listFoods = recentFoods.take(MAX_LIST_ROWS)
                listTitle = "Recent"
            } else {
                listFoods = FoodCatalog.popularIDs.mapNotNull(FoodCatalog::find)
                listTitle = "Popular"
            }

            Caption(listTitle)
            Spacer(Modifier.height(4.dp))
            FoodList(
                foods = listFoods,
                draft = draft,
                onTap = ::add,
                createLabel = if (query.isNotBlank()) "Create “${query.trim()}”" else "Create your own food",
                onCreate = { customFoodName = query.trim() }
            )

            if (!draft.isEmpty) {
                Spacer(Modifier.height(16.dp))
                Text("Your Meal", style = MaterialTheme.typography.titleLarge, color = Paper.ink)
                Spacer(Modifier.height(6.dp))
                draft.lines.forEach { line ->
                    MealLineCard(
                        line = line,
                        expanded = line.key == draft.activeKey,
                        draft = draft,
                        onDraftChange = { draft = it }
                    )
                    Spacer(Modifier.height(8.dp))
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(PaperShapes.item)
                        .border(PaperDimens.border, Paper.ink, PaperShapes.item)
                        .clickable { showTimePicker = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Eaten at", style = MaterialTheme.typography.bodyLarge, color = Paper.inkSoft, modifier = Modifier.weight(1f))
                    Text(LocalTime.of(hour, minute).format(clockFormatter), style = MaterialTheme.typography.titleLarge, color = Paper.slateBlue)
                    Spacer(Modifier.width(10.dp))
                    Text("Change", style = MaterialTheme.typography.labelLarge, color = Paper.forestGreen, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        HorizontalDivider(thickness = PaperDimens.border, color = Paper.ink)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("${formatKcal(draft.totalKcal)} kcal", style = MaterialTheme.typography.headlineMedium, color = Paper.ink)
                Caption("${formatProtein(draft.totalProtein)} protein", color = Paper.slateBlue)
            }
            PaperButton(
                text = if (isEditing) "Save" else "Log Meal",
                enabled = !draft.isEmpty,
                onClick = {
                    val millis = day.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    onSave(draft, millis)
                },
                modifier = Modifier.width(150.dp)
            )
        }
    }

    if (showTimePicker) {
        MealTimeDialog(
            hour = hour,
            minute = minute,
            onDismiss = { showTimePicker = false },
            onConfirm = { h, m ->
                hour = h
                minute = m
                showTimePicker = false
            }
        )
    }

    customFoodName?.let { name ->
        CustomFoodDialog(
            initialName = name,
            onDismiss = { customFoodName = null },
            onSave = { foodName, unit, kcal, protein ->
                customFoodName = null
                onCreateCustomFood(foodName, unit, kcal, protein) { created -> add(created) }
            }
        )
    }
}

/** Compact suggestion rows: name + "kcal / unit" + add/added icon. */
@Composable
private fun FoodList(
    foods: List<FoodItem>,
    draft: MealDraft,
    onTap: (FoodItem) -> Unit,
    createLabel: String,
    onCreate: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PaperShapes.item)
            .border(PaperDimens.border, Paper.ink, PaperShapes.item)
    ) {
        foods.forEachIndexed { index, food ->
            if (index > 0) HorizontalDivider(thickness = 1.dp, color = Paper.inkFaint)
            val inMeal = draft.containsFood(food.id)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (inMeal) Paper.greenWash else Paper.card)
                    .clickable { onTap(food) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(food.name, style = MaterialTheme.typography.titleMedium, color = Paper.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Caption(if (food.isCustom) "${food.perUnitText} · My food" else food.perUnitText)
                }
                Icon(
                    if (inMeal) Icons.Filled.Check else Icons.Filled.Add,
                    contentDescription = if (inMeal) "Added" else "Add",
                    tint = Paper.forestGreen,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        if (foods.isNotEmpty()) HorizontalDivider(thickness = 1.dp, color = Paper.inkFaint)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onCreate)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = Paper.slateBlue, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(createLabel, style = MaterialTheme.typography.titleMedium, color = Paper.slateBlue, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One food in the meal. Tap to expand portion stepper, add-ons and pairings. */
@Composable
private fun MealLineCard(line: MealLine, expanded: Boolean, draft: MealDraft, onDraftChange: (MealDraft) -> Unit) {
    val food = line.food
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PaperShapes.item)
            .background(if (expanded) Paper.background else Paper.card)
            .border(if (expanded) 2.dp else PaperDimens.border, if (expanded) Paper.forestGreen else Paper.ink, PaperShapes.item)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onDraftChange(draft.focus(line.key)) }
                .padding(start = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(line.detailText, style = MaterialTheme.typography.titleMedium, color = Paper.ink)
                Caption("${formatKcal(line.kcal)} kcal · ${formatProtein(line.protein)}")
            }
            IconButton(onClick = { onDraftChange(draft.remove(line.key)) }) {
                Icon(Icons.Filled.Close, contentDescription = "Remove ${food.name}", tint = Paper.brickRed, modifier = Modifier.size(20.dp))
            }
        }

        if (expanded && !food.isLegacy) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
                QuantityStepper(
                    label = food.portionLabel(line.quantity),
                    onMinus = { onDraftChange(draft.stepQuantity(line.key, up = false)) },
                    onPlus = { onDraftChange(draft.stepQuantity(line.key, up = true)) }
                )
                if (food.addOns.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Caption("Add-ons")
                    Spacer(Modifier.height(4.dp))
                    ChipGrid(food.addOns, columns = 3) { addOn, cellModifier ->
                        PaperChip(
                            label = addOn.label.removePrefix("+ "),
                            selected = addOn.id in line.addOnIDs,
                            onClick = { onDraftChange(draft.toggleAddOn(line.key, addOn)) },
                            modifier = cellModifier,
                            accent = Paper.ochreAmber,
                            wash = Paper.amberWash,
                            height = 40.dp
                        )
                    }
                }
                val pairings = food.pairings.filter { FoodCatalog.find(it.foodID) != null }
                if (pairings.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Caption("Goes well with")
                    Spacer(Modifier.height(4.dp))
                    ChipGrid(pairings, columns = 2) { pairing, cellModifier ->
                        PaperChip(
                            label = FoodCatalog.find(pairing.foodID)!!.pairingLabel(pairing.quantity),
                            selected = draft.isPairingSelected(pairing),
                            onClick = { onDraftChange(draft.togglePairing(pairing)) },
                            modifier = cellModifier,
                            accent = Paper.slateBlue,
                            wash = Paper.blueWash,
                            height = 40.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuantityStepper(label: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PaperShapes.chip)
            .border(PaperDimens.border, Paper.ink, PaperShapes.chip),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StepButton("−", onMinus)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.titleLarge, color = Paper.ink)
        }
        StepButton("+", onPlus)
    }
}

@Composable
private fun StepButton(symbol: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 56.dp, height = 44.dp)
            .background(Paper.greenWash)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, style = MaterialTheme.typography.headlineMedium, color = Paper.forestGreen)
    }
}
