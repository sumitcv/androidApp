package com.onelock.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val commonQuestions = listOf(
    "What was the name of your first pet?",
    "What is your mother's maiden name?",
    "In which city were you born?",
    "What was the name of your first school?",
    "What was your childhood nickname?",
    "What is the name of your best childhood friend?",
    "What was the make of your first vehicle?",
    "What is your father's middle name?",
    "What was the name of your first employer?",
    "What street did you grow up on?",
)

private val extraSuggestions = listOf("ATM PIN", "MPIN", "T-PIN", "Transaction Password", "UPI PIN", "Security Q&A", "Custom")

private class GeneratorTarget(val pinMode: Boolean, val onUse: (String) -> Unit)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun entryScreen(vm: VaultViewModel) {
    val initial = vm.editing ?: return
    var draft by remember(initial.entryID) { mutableStateOf(initial) }
    // New entries start with only the category dropdown; editing an existing one shows its saved layout.
    var categoryPicked by remember(initial.entryID) { mutableStateOf(!vm.isNewEntry) }
    var kindPicked by remember(initial.entryID) { mutableStateOf(!vm.isNewEntry) }
    var categoryMenu by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var generatorTarget by remember { mutableStateOf<GeneratorTarget?>(null) }
    val dirty = draft != initial
    val ready = categoryPicked && (draft.category != Category.WEBSITE_APP || kindPicked)

    fun update(block: (Entry) -> Entry) { draft = block(draft); vm.ping() }

    fun passwordGenerator(apply: (String) -> Unit) { generatorTarget = GeneratorTarget(false, apply) }

    BackHandler { if (dirty) showDiscard = true else vm.closeEntry() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (vm.isNewEntry) "New credential" else "Edit credential") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = { if (dirty) showDiscard = true else vm.closeEntry() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (ready) IconButton(onClick = { update { it.copy(pinned = !it.pinned) } }) {
                        Icon(
                            if (draft.pinned) Icons.Default.Star else Icons.Default.StarBorder, contentDescription = "Pin to top",
                            tint = if (draft.pinned) INK_BLUE else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (ready) Surface(color = MaterialTheme.colorScheme.background, border = paperBorder()) {
                Button(
                    onClick = { vm.saveEntry(draft) },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(10.dp),
                ) { Text(if (vm.isNewEntry) "Save" else "Save changes", modifier = Modifier.padding(vertical = 4.dp)) }
            }
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ---- 1. category first
            sectionCard("Category", icon = categoryIcon(draft.category)) {
                ExposedDropdownMenuBox(expanded = categoryMenu, onExpandedChange = { categoryMenu = it }) {
                    OutlinedTextField(
                        value = if (categoryPicked) draft.category.label else "", onValueChange = {}, readOnly = true,
                        placeholder = { Text("Select a category") }, label = { Text("Category") },
                        shape = RoundedCornerShape(10.dp),
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(categoryMenu) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                        Category.entries.forEach { c ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(c.label) },
                                leadingIcon = { Icon(categoryIcon(c), contentDescription = null) },
                                onClick = { update { it.copy(category = c) }; categoryPicked = true; categoryMenu = false },
                            )
                        }
                    }
                }
            }

            // ---- 2. only the essential fields for that category
            if (categoryPicked) {
                when (draft.category) {
                    Category.EMAIL -> sectionCard("Email", icon = categoryIcon(Category.EMAIL)) {
                        monoField("Email Address", draft.username, { v -> update { it.copy(username = v) } })
                        passwordInput("Password", draft.password, { v -> update { it.copy(password = v) } }, vm, ::passwordGenerator)
                    }

                    Category.WEBSITE_APP -> {
                        sectionCard("This entry is for", icon = Icons.Default.Public) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                AccessKind.entries.forEach { k ->
                                    FilterChip(
                                        selected = kindPicked && draft.accessKind == k,
                                        onClick = { update { it.copy(accessKind = k) }; kindPicked = true },
                                        label = { Text(k.label) },
                                    )
                                }
                            }
                        }
                        if (kindPicked) {
                            if (draft.accessKind == AccessKind.BOTH) {
                                sectionCard("Title") {
                                    monoField("Title", draft.title, { v -> update { it.copy(title = v) } }, placeholder = "e.g. Amazon")
                                }
                                sectionCard("Website", icon = Icons.Default.Public) {
                                    monoField("URL", draft.webURL, { v -> update { it.copy(webURL = v) } })
                                    monoField("Username", draft.username, { v -> update { it.copy(username = v) } })
                                    passwordInput("Password", draft.password, { v -> update { it.copy(password = v) } }, vm, ::passwordGenerator)
                                }
                                sectionCard("App", icon = Icons.Default.Smartphone) {
                                    monoField("App Name", draft.appName, { v -> update { it.copy(appName = v) } })
                                    monoField("User ID", draft.appUsername, { v -> update { it.copy(appUsername = v) } })
                                    passwordInput("Password", draft.appPassword, { v -> update { it.copy(appPassword = v) } }, vm, ::passwordGenerator)
                                }
                            } else {
                                sectionCard(draft.accessKind.label, icon = if (draft.accessKind == AccessKind.APP) Icons.Default.Smartphone else Icons.Default.Public) {
                                    monoField(FieldLabels.titleLabel(draft.category, draft.accessKind), draft.title, { v -> update { it.copy(title = v) } })
                                    monoField(FieldLabels.userLabel(draft.category, draft.accessKind), draft.username, { v -> update { it.copy(username = v) } })
                                    passwordInput("Password", draft.password, { v -> update { it.copy(password = v) } }, vm, ::passwordGenerator)
                                }
                            }
                        }
                    }

                    else -> sectionCard(draft.category.label, icon = categoryIcon(draft.category)) {
                        monoField(FieldLabels.titleLabel(draft.category, draft.accessKind), draft.title, { v -> update { it.copy(title = v) } })
                        monoField(FieldLabels.userLabel(draft.category, draft.accessKind), draft.username, { v -> update { it.copy(username = v) } })
                        passwordInput("Password", draft.password, { v -> update { it.copy(password = v) } }, vm, ::passwordGenerator)
                    }
                }
            }

            if (ready) {
                // ---- 3. extras the user chose to add
                if (draft.extras.isNotEmpty()) {
                    sectionCard("More credentials", icon = Icons.Default.Key) {
                        draft.extras.forEach { extra ->
                            key(extra.uid) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedTextField(
                                            extra.label,
                                            { v -> update { e -> e.copy(extras = e.extras.map { if (it.uid == extra.uid) it.copy(label = v) else it }) } },
                                            label = { Text(if (extra.type == ExtraType.QA) "Question" else "Label") },
                                            placeholder = { Text(if (extra.type == ExtraType.QA) "Type your question" else "e.g. Card PIN") },
                                            shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f),
                                        )
                                        IconButton(onClick = { update { e -> e.copy(extras = e.extras.filter { it.uid != extra.uid }) } }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                    secretField(
                                        if (extra.type == ExtraType.QA) "Answer" else "Value", extra.value,
                                        { v -> update { e -> e.copy(extras = e.extras.map { if (it.uid == extra.uid) it.copy(value = v) else it }) } },
                                        onCopy = { vm.copySecret(extra.label.ifBlank { "Credential" }, extra.value) },
                                        generateLabel = if (extra.type == ExtraType.QA) "generate random answer" else "generate",
                                        onGenerate = {
                                            fun set(v: String) = update { e -> e.copy(extras = e.extras.map { if (it.uid == extra.uid) it.copy(value = v) else it }) }
                                            if (extra.type == ExtraType.QA) set(PasswordTools.generateAnswer())
                                            else generatorTarget = GeneratorTarget(extra.label.contains("PIN", ignoreCase = true)) { set(it) }
                                        },
                                    )
                                    HorizontalDivider(color = HAIRLINE)
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = { showAddSheet = true }, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("  Add More Credential")
                }
            }
        }
    }

    if (showAddSheet) {
        addCredentialSheet(
            onPick = { extra -> update { it.copy(extras = it.extras + extra) }; showAddSheet = false },
            onDismiss = { showAddSheet = false },
        )
    }

    generatorTarget?.let { target ->
        generatorSheet(
            startInPINMode = target.pinMode,
            onUse = { target.onUse(it); generatorTarget = null },
            onCopy = { vm.copySecret("Generated", it) },
            onDismiss = { generatorTarget = null },
        )
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("Your unsaved edits will be lost.") },
            confirmButton = { TextButton(onClick = { showDiscard = false; vm.closeEntry() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { showDiscard = false }) { Text("Keep editing") } },
        )
    }
}

/** Password input with strength meter and a generator shortcut. */
@Composable
private fun passwordInput(
    label: String, value: String, onChange: (String) -> Unit, vm: VaultViewModel,
    openGenerator: ((String) -> Unit) -> Unit,
) {
    secretField(
        label, value, onChange, onCopy = { vm.copySecret(label, value) }, showMeter = true,
        onGenerate = { openGenerator(onChange) },
    )
}

/** Suggestion chips for the optional credentials; Security Q&A first offers common questions. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun addCredentialSheet(onPick: (Extra) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pickingQuestion by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = PAPER_SURFACE) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!pickingQuestion) {
                Text("Add credential", style = MaterialTheme.typography.titleMedium)
                Text("Pick what you need. Only what you add is saved.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    extraSuggestions.forEach { name ->
                        AssistChip(
                            onClick = {
                                when (name) {
                                    "Security Q&A" -> pickingQuestion = true
                                    "Custom" -> onPick(Extra("", ""))
                                    else -> onPick(Extra(name, ""))
                                }
                            },
                            label = { Text(name) },
                        )
                    }
                }
            } else {
                Text("Choose a question", style = MaterialTheme.typography.titleMedium)
                commonQuestions.forEach { q ->
                    Text(
                        q, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(Extra(q, "", ExtraType.QA)) }.padding(vertical = 10.dp),
                    )
                    HorizontalDivider(color = HAIRLINE)
                }
                Text(
                    "Custom question…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().clickable { onPick(Extra("", "", ExtraType.QA)) }.padding(vertical = 10.dp),
                )
            }
        }
    }
}
