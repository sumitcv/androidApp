package com.astrome.storagepulse

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Overview & Cleaner tab. */
@Composable
fun dashboardScreen(vm: StoragePulseViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()

    val folderPicker = rememberLauncherForActivityResult(OpenFolderWithHint()) { uri: Uri? ->
        if (uri != null) vm.addFolder(uri)
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.onMediaPermissionResult() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        storageOverviewCard(
            storage = state.storage,
            junkBytes = state.categories.sumOf { it.totalBytes },
            mediaAccessGranted = state.mediaAccessGranted,
            onRequestMedia = { mediaPermissionLauncher.launch(mediaPermissionsForDevice()) },
        )
        ramTelemetryCard(
            ram = state.ram,
            cleaning = state.ramCleaning,
            progress = state.ramProgress,
            lastResult = state.lastRamResult,
            onClean = vm::cleanRam,
        )
        junkCleanerSection(
            state = state,
            folders = folders,
            onToggle = vm::toggleCategory,
            onScan = vm::scanJunk,
            onAddFolder = { folderPicker.launch(null) },
            onQuickFolder = { quick -> folderPicker.launch(quick.initialUri()) },
            onRemoveFolder = vm::removeFolder,
            onCleanConfirmed = vm::cleanSelected,
        )
    }
}

// -------------------------------------------------------------------------------------------
// Storage overview
// -------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun storageOverviewCard(
    storage: StorageSnapshot?,
    junkBytes: Long,
    mediaAccessGranted: Boolean,
    onRequestMedia: () -> Unit,
) {
    val palette = PulseTheme.palette
    pulseCard {
        sectionHeader(Icons.Default.Storage, "Storage", "Live from StorageStatsManager")
        if (storage == null) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.primary)
            }
            return@pulseCard
        }

        val breakdown = storage.breakdown(junkBytes)

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            donutStorageChart(breakdown)
        }

        segmentedBar(
            segments = listOf(
                BarSegment(breakdown.appsFraction, palette.appsColor),
                BarSegment(breakdown.mediaFraction, palette.mediaColor),
                BarSegment(breakdown.systemFraction, palette.systemColor),
                BarSegment(breakdown.junkFraction, palette.junk),
            ),
            barHeight = 14.dp,
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            legendDot(palette.appsColor, "Apps", formatBytes(breakdown.appsBytes))
            legendDot(palette.mediaColor, "Media", formatBytes(breakdown.mediaBytes))
            legendDot(palette.systemColor, "System", formatBytes(breakdown.systemBytes))
            legendDot(palette.junk, "Junk", formatBytes(breakdown.junkBytes))
            legendDot(palette.freeTrack, "Free", formatBytes(breakdown.freeBytes))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            statTile("Used", formatByteParts(storage.usedBytes), palette.secondary, Modifier.weight(1f))
            statTile("Free", formatByteParts(storage.freeBytes), palette.primary, Modifier.weight(1f))
            statTile("Total", formatByteParts(storage.totalBytes), palette.textMuted, Modifier.weight(1f))
        }

        Text(
            "Apps is an estimate from installed package sizes; System is everything else Android reports as used.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textMuted,
        )

        if (!mediaAccessGranted) {
            TextButton(onClick = onRequestMedia) {
                Text("Allow media access for an accurate Media segment", color = palette.primary)
            }
        }
    }
}

@Composable
fun donutStorageChart(breakdown: StorageBreakdown, modifier: Modifier = Modifier) {
    val palette = PulseTheme.palette
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        reveal.animateTo(1f, tween(durationMillis = 1100, easing = FastOutSlowInEasing))
    }

    val apps by animateFloatAsState(breakdown.appsFraction, tween(800), label = "donutApps")
    val media by animateFloatAsState(breakdown.mediaFraction, tween(800), label = "donutMedia")
    val system by animateFloatAsState(breakdown.systemFraction, tween(800), label = "donutSystem")
    val junk by animateFloatAsState(breakdown.junkFraction, tween(800), label = "donutJunk")
    val used by animateFloatAsState(breakdown.usedFraction, tween(800), label = "donutUsed")

    Box(modifier = modifier.size(220.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val strokeWidth = 24.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = palette.freeTrack,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth),
            )

            var start = -90f
            val segments = listOf(
                apps to palette.appsColor,
                media to palette.mediaColor,
                system to palette.systemColor,
                junk to palette.junk,
            )
            for ((fraction, color) in segments) {
                val sweep = 360f * fraction * reveal.value
                if (sweep > 0.4f) {
                    drawArc(
                        color = color,
                        startAngle = start,
                        sweepAngle = (sweep - 1.2f).coerceAtLeast(0.2f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                    )
                }
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                formatPercent(used * reveal.value),
                fontSize = 38.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                style = MaterialTheme.typography.headlineLarge,
            )
            Text("used", style = MaterialTheme.typography.labelLarge, color = palette.textMuted)
            Text(
                "of ${formatBytes(breakdown.totalBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
            )
        }
    }
}

// -------------------------------------------------------------------------------------------
// RAM
// -------------------------------------------------------------------------------------------

@Composable
fun ramTelemetryCard(
    ram: RamSnapshot?,
    cleaning: Boolean,
    progress: Float,
    lastResult: RamCleanResult?,
    onClean: () -> Unit,
) {
    val palette = PulseTheme.palette
    pulseCard {
        sectionHeader(
            icon = Icons.Default.Memory,
            title = "Memory (RAM)",
            subtitle = "Live, refreshed every 2 seconds",
            trailing = {
                if (ram?.lowMemory == true) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.Warning, null, tint = palette.warning, modifier = Modifier.size(16.dp))
                        Text("Low memory", style = MaterialTheme.typography.labelMedium, color = palette.warning)
                    }
                }
            },
        )

        if (ram == null) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.primary)
            }
            return@pulseCard
        }

        val pulse = rememberInfiniteTransition(label = "ramPulse")
        val pulseAlpha by pulse.animateFloat(
            initialValue = 1f,
            targetValue = 0.45f,
            animationSpec = infiniteRepeatable(tween(500, easing = LinearEasing), RepeatMode.Reverse),
            label = "ramPulseAlpha",
        )

        segmentedBar(
            segments = listOf(
                BarSegment(ram.usedFraction, palette.secondary),
                BarSegment(ram.cachedFraction, palette.junk),
                BarSegment(ram.freeFraction, palette.primary),
            ),
            barHeight = 16.dp,
            alpha = if (cleaning) pulseAlpha else 1f,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            statTile("Total", formatByteParts(ram.totalBytes), palette.textMuted, Modifier.weight(1f))
            statTile("Used", formatByteParts(ram.usedBytes), palette.secondary, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            statTile("Cached / background", formatByteParts(ram.cachedBytes), palette.junk, Modifier.weight(1f))
            statTile("Available", formatByteParts(ram.availableBytes), palette.primary, Modifier.weight(1f))
        }

        Text(
            "StoragePulse itself uses ${formatBytes(ram.appPssBytes)}. Available = cached (reclaimable) + free.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textMuted,
        )

        Button(
            onClick = onClean,
            enabled = !cleaning,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.primary,
                contentColor = palette.onPrimary,
                disabledContainerColor = palette.primary.copy(alpha = 0.45f),
                disabledContentColor = palette.onPrimary,
            ),
        ) {
            Icon(Icons.Default.CleaningServices, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(
                if (cleaning) "Trimming memory… ${(progress * 100).toInt()}%" else "Clean RAM Now",
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (cleaning) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = palette.primary,
                trackColor = palette.border,
            )
        }

        if (lastResult != null && !cleaning) {
            val text = if (lastResult.freedBytes > 0L) {
                "Freed ${formatBytes(lastResult.freedBytes)} by stopping background processes of ${lastResult.appsTrimmed} apps."
            } else {
                "Nothing more to free right now (${lastResult.appsTrimmed} apps checked). Android already keeps RAM tidy."
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = palette.primary, fontWeight = FontWeight.Medium)
        }

        Text(
            "Android manages cached processes automatically, so results vary and apps may restart on their own. " +
                "This only asks Android to stop cached/background processes of ordinary apps. Critical system " +
                "services, foreground apps and saved credentials are never touched.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textMuted,
        )
    }
}

// -------------------------------------------------------------------------------------------
// Junk cleaner
// -------------------------------------------------------------------------------------------

private fun junkCategoryIcon(id: JunkCategoryId): ImageVector = when (id) {
    JunkCategoryId.THUMBNAILS -> Icons.Default.Image
    JunkCategoryId.WHATSAPP_STATUSES -> Icons.Default.Chat
    JunkCategoryId.WHATSAPP_SENT -> Icons.Default.Share
    JunkCategoryId.APK_INSTALLERS -> Icons.Default.Android
    JunkCategoryId.EMPTY_FOLDERS -> Icons.Default.FolderOpen
    JunkCategoryId.LOG_TEMP_FILES -> Icons.Default.Description
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun junkCleanerSection(
    state: DashboardState,
    folders: List<ScanFolder>,
    onToggle: (JunkCategoryId) -> Unit,
    onScan: () -> Unit,
    onAddFolder: () -> Unit,
    onQuickFolder: (QuickFolder) -> Unit,
    onRemoveFolder: (String) -> Unit,
    onCleanConfirmed: () -> Unit,
) {
    val palette = PulseTheme.palette
    var showConfirm by remember { mutableStateOf(false) }

    val selected = state.categories.filter { it.selected && it.items.isNotEmpty() }
    val selectedFiles = selected.sumOf { it.fileCount }
    val selectedBytes = selected.sumOf { it.totalBytes }
    val busy = state.scanning || state.cleaning != null

    pulseCard {
        sectionHeader(
            icon = Icons.Default.Delete,
            title = "Smart junk cleaner",
            subtitle = "Scans only folders you choose (Storage Access Framework)",
        )

        // Folder selection
        if (folders.isEmpty()) {
            Text(
                "Tap a chip below, then confirm \"Use this folder\" in the system picker (one confirmation is " +
                    "required by Android). Granted folders are remembered and scanned automatically next time. " +
                    "On Android 11+ the Download root itself can't be granted, so open a subfolder inside it.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                folders.forEach { folder ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.background)
                            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(folder.label, style = MaterialTheme.typography.labelMedium, color = palette.textPrimary)
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Remove folder",
                            tint = palette.textMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .clickable(enabled = !busy) { onRemoveFolder(folder.uri) },
                        )
                    }
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuickFolder.entries.forEach { quick ->
                val added = folders.any { isQuickFolderGranted(it.uri, quick) }
                quickFolderChip(quick, added, enabled = !busy) { onQuickFolder(quick) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onAddFolder,
                enabled = !busy,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Default.CreateNewFolder, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text("+ Add folder")
            }
            Button(
                onClick = onScan,
                enabled = !busy,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.secondary, contentColor = palette.onPrimary),
            ) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(if (state.hasScanned) "Rescan" else "Scan")
            }
        }

        if (state.scanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.secondary, trackColor = palette.border)
            Text(
                "Scanned ${formatCount(state.scanEntries.toLong())} entries…",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
            )
        }

        if (state.hasScanned) {
            state.categories.forEach { category ->
                junkCategoryRow(category, enabled = !busy, onToggle = { onToggle(category.id) })
            }
            if (state.scanTruncated) {
                Text(
                    "Scan stopped at the entry limit; pick narrower folders for complete results.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.junk,
                )
            }
        }

        val cleaning = state.cleaning
        if (cleaning != null) {
            LinearProgressIndicator(
                progress = { cleaning.fraction },
                modifier = Modifier.fillMaxWidth(),
                color = palette.primary,
                trackColor = palette.border,
            )
            Text(
                "Deleting ${formatCount(cleaning.done.toLong())} of ${formatCount(cleaning.total.toLong())}…",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
            )
        }

        val result = state.lastStorageResult
        if (result != null && cleaning == null) {
            Text(
                "Last clean: removed ${formatCount(result.filesRemoved.toLong())} items and freed ${formatBytes(result.bytesFreed)}.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.primary,
                fontWeight = FontWeight.Medium,
            )
        }

        if (state.hasScanned) {
            Button(
                onClick = { showConfirm = true },
                enabled = !busy && selectedFiles > 0,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.junk,
                    contentColor = palette.onPrimary,
                    disabledContainerColor = palette.junk.copy(alpha = 0.35f),
                    disabledContentColor = palette.onPrimary.copy(alpha = 0.7f),
                ),
            ) {
                Text(
                    if (selectedFiles > 0) "Clean Selected · ${formatBytes(selectedBytes)}" else "Clean Selected",
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            containerColor = palette.card,
            title = { Text("Delete selected junk?", color = palette.textPrimary) },
            text = {
                Text(
                    "This permanently deletes ${formatCount(selectedFiles.toLong())} items " +
                        "(${formatBytes(selectedBytes)}) from ${selected.size} categories. " +
                        "Deleted files do not go to a recycle bin and cannot be restored.",
                    color = palette.textMuted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirm = false
                    onCleanConfirmed()
                }) { Text("Delete", color = palette.warning, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("Cancel", color = palette.textMuted) }
            },
        )
    }
}

@Composable
private fun junkCategoryRow(category: JunkCategory, enabled: Boolean, onToggle: () -> Unit) {
    val palette = PulseTheme.palette
    val hasItems = category.items.isNotEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.background)
            .clickable(enabled = enabled && hasItems, onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(
            checked = category.selected && hasItems,
            onCheckedChange = { onToggle() },
            enabled = enabled && hasItems,
            colors = CheckboxDefaults.colors(
                checkedColor = palette.primary,
                checkmarkColor = palette.onPrimary,
                uncheckedColor = palette.textMuted,
            ),
        )
        Icon(
            imageVector = junkCategoryIcon(category.id),
            contentDescription = null,
            tint = if (hasItems) palette.junk else palette.textMuted,
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                category.id.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Text(
                category.id.description,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                formatBytes(category.totalBytes),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                textAlign = TextAlign.End,
            )
            Text(
                "${formatCount(category.fileCount.toLong())} ${if (category.id == JunkCategoryId.EMPTY_FOLDERS) "folders" else "files"}",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun quickFolderChip(quick: QuickFolder, added: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val palette = PulseTheme.palette
    val tint = if (added) palette.primary else palette.textPrimary
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (added) palette.primary.copy(alpha = 0.16f) else palette.background)
            .clickable(enabled = enabled && !added, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = if (added) Icons.Default.Check else Icons.Default.Add,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        Text(quick.label, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1, softWrap = false)
    }
}
