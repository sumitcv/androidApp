package com.paperaqi.UI.History

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.paperaqi.Data.History.ExposureLogWorker
import com.paperaqi.Domain.AQICategory
import com.paperaqi.Domain.DayExposure
import com.paperaqi.Domain.ExposureRecord
import com.paperaqi.Domain.ExposureStats
import com.paperaqi.Domain.ExposureSummary
import com.paperaqi.Domain.HOUR_MILLIS
import com.paperaqi.Domain.HourExposure
import com.paperaqi.Domain.RETENTION_DAYS
import com.paperaqi.UI.GlyphButton
import com.paperaqi.UI.InkButton
import com.paperaqi.UI.StatusChip
import com.paperaqi.UI.Theme.LABEL_STYLE
import com.paperaqi.UI.Theme.NUMERIC_STYLE
import com.paperaqi.UI.Theme.PaperColors
import com.paperaqi.UI.Theme.categoryColor
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAB_TODAY = 0
private const val TAB_MONTH = 1
private const val NO_DAY_SELECTED = Long.MIN_VALUE
private const val CLOCK_TICK_MS = 60_000L
private const val HOURS_IN_DAY = 24
private val CARD_SHAPE = RoundedCornerShape(8.dp)
private val CHART_HEIGHT = 110.dp
private val HOUR_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val DAY_FORMAT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val LONG_DAY_FORMAT = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)
private val SHORT_DAY_FORMAT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

@Composable
fun HistoryScreen(onBack: () -> Unit, viewModel: HistoryViewModel = viewModel()) {
    val records by viewModel.records.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(TAB_TODAY) }
    var selectedEpochDay by rememberSaveable { mutableStateOf(NO_DAY_SELECTED) }
    val zone = remember { ZoneId.systemDefault() }
    val context = LocalContext.current

    val nowMillis by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(CLOCK_TICK_MS)
            value = System.currentTimeMillis()
        }
    }

    var canLogInBackground by remember { mutableStateOf(ExposureLogWorker.canUseBackgroundLocation(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canLogInBackground = ExposureLogWorker.canUseBackgroundLocation(context)
    }
    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        canLogInBackground = ExposureLogWorker.canUseBackgroundLocation(context)
    }

    // Resolve the open day once per composition; lazy list content must never re-read the raw state on its own.
    val openDay: LocalDate? = selectedEpochDay.takeIf { it != NO_DAY_SELECTED }?.let(LocalDate::ofEpochDay)
    val isDayOpen = openDay != null
    BackHandler {
        if (isDayOpen) selectedEpochDay = NO_DAY_SELECTED else onBack()
    }

    Scaffold(containerColor = PaperColors.PAPER) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            HistoryHeader(
                title = openDay?.format(LONG_DAY_FORMAT) ?: "EXPOSURE HISTORY",
                subtitle = if (isDayOpen) "DAY BREAKDOWN · BACK TO 30 DAYS" else "LAST $RETENTION_DAYS DAYS · STORED ON THIS PHONE",
                onBack = { if (isDayOpen) selectedEpochDay = NO_DAY_SELECTED else onBack() }
            )
            if (!isDayOpen) {
                HistoryTabs(selectedTab = selectedTab, onSelect = { selectedTab = it })
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val loaded = records
                when {
                    loaded == null -> item(key = "loading") { MutedNote("Loading history…") }
                    openDay != null -> dayDetailItems(loaded, openDay, zone)
                    selectedTab == TAB_TODAY -> todayItems(loaded, nowMillis, zone)
                    else -> monthItems(loaded, nowMillis, zone, onSelectDay = { selectedEpochDay = it.toEpochDay() })
                }
                if (!canLogInBackground) {
                    item(key = "backgroundNote") {
                        BackgroundLocationNote(onAllow = {
                            requestBackgroundLocation(context) {
                                backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                            }
                        })
                    }
                }
                item(key = "footer") {
                    MutedNote(
                        "Logged every hour in the background and each time you open or refresh the app. " +
                            "Averages use hourly means; readings older than $RETENTION_DAYS days are deleted automatically."
                    )
                }
            }
        }
    }
}

// ---------------- Tab content ----------------

private fun LazyListScope.todayItems(records: List<ExposureRecord>, nowMillis: Long, zone: ZoneId) {
    val recent = ExposureStats.lastHours(records, nowMillis, zone, HOURS_IN_DAY)
    val hours = ExposureStats.hourly(recent, zone)
    val summary = ExposureStats.summarize(hours)
    item(key = "todayLabel") { SectionLabel("LAST 24 HOURS") }
    if (summary == null) {
        item(key = "todayEmpty") {
            EmptyCard(
                "No readings in the last 24 hours yet.\n" +
                    "Open the app or press ↻ to log your first one; the hourly logger adds more in the background."
            )
        }
        return
    }
    item(key = "todaySummary") { SummaryCard(summary, averageLabel = "24H AVERAGE") }
    item(key = "todayChart") {
        val windowStart = ExposureStats.hourStart(nowMillis, zone) - (HOURS_IN_DAY - 1) * HOUR_MILLIS
        val byHour = hours.associateBy { it.hourStartMillis }
        val values = (0 until HOURS_IN_DAY).map { byHour[windowStart + it * HOUR_MILLIS]?.averageAQI }
        ChartCard(
            title = "HOURLY AQI",
            values = values,
            startLabel = formatHour(windowStart, zone),
            middleLabel = formatHour(windowStart + 12 * HOUR_MILLIS, zone),
            endLabel = "NOW"
        )
    }
    item(key = "todayHoursLabel") { SectionLabel("HOUR BY HOUR · PLACES VISITED") }
    item(key = "todayHours") { HourTable(hours, zone) }
}

private fun LazyListScope.monthItems(
    records: List<ExposureRecord>,
    nowMillis: Long,
    zone: ZoneId,
    onSelectDay: (LocalDate) -> Unit
) {
    val days = ExposureStats.daily(records, zone)
    val summary = ExposureStats.summarizeDays(days)
    item(key = "monthLabel") { SectionLabel("LAST $RETENTION_DAYS DAYS") }
    if (summary == null) {
        item(key = "monthEmpty") { EmptyCard("No daily history yet. Days appear here as readings are logged.") }
        return
    }
    item(key = "monthSummary") { MonthSummaryCard(summary, days) }
    item(key = "monthChart") {
        val today = ExposureStats.dateOf(nowMillis, zone)
        val firstDay = today.minusDays((RETENTION_DAYS - 1).toLong())
        val byDate = days.associateBy { it.date }
        val values = (0 until RETENTION_DAYS).map { byDate[firstDay.plusDays(it.toLong())]?.averageAQI }
        ChartCard(
            title = "DAILY AVERAGE AQI",
            values = values,
            startLabel = firstDay.format(SHORT_DAY_FORMAT).uppercase(),
            middleLabel = firstDay.plusDays((RETENTION_DAYS / 2).toLong()).format(SHORT_DAY_FORMAT).uppercase(),
            endLabel = "TODAY"
        )
    }
    item(key = "monthDaysLabel") { SectionLabel("DAILY AVERAGES · TAP A DAY") }
    item(key = "monthDays") { DayTable(days, today = ExposureStats.dateOf(nowMillis, zone), onSelectDay = onSelectDay) }
}

private fun LazyListScope.dayDetailItems(records: List<ExposureRecord>, date: LocalDate, zone: ZoneId) {
    val hours = ExposureStats.hourly(ExposureStats.recordsOn(records, date, zone), zone)
    val summary = ExposureStats.summarize(hours)
    if (summary == null) {
        item(key = "dayEmpty") { EmptyCard("No readings were logged on this day.") }
        return
    }
    item(key = "daySummary") { SummaryCard(summary, averageLabel = "DAY AVERAGE") }
    item(key = "dayChart") {
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val byHour = hours.associateBy { it.hourStartMillis }
        val values = (0 until HOURS_IN_DAY).map { byHour[dayStart + it * HOUR_MILLIS]?.averageAQI }
        ChartCard(title = "HOURLY AQI", values = values, startLabel = "00:00", middleLabel = "12:00", endLabel = "23:00")
    }
    item(key = "dayHoursLabel") { SectionLabel("HOUR BY HOUR · PLACES VISITED") }
    item(key = "dayHours") { HourTable(hours, zone) }
}

// ---------------- Header & tabs ----------------

@Composable
private fun HistoryHeader(title: String, subtitle: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 8.dp)
        ) {
            GlyphButton(glyph = "‹", description = "Back", onClick = onBack, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    color = PaperColors.INK_TEXT,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(subtitle, style = LABEL_STYLE, fontSize = 10.sp, maxLines = 1)
            }
        }
        HorizontalDivider(color = PaperColors.INK_BORDER, thickness = 1.dp)
    }
}

@Composable
private fun HistoryTabs(selectedTab: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 12.dp)
            .clip(shape)
            .border(1.5.dp, PaperColors.INK_BORDER, shape)
    ) {
        listOf(TAB_TODAY to "TODAY / 24H", TAB_MONTH to "30 DAYS").forEach { (tab, label) ->
            val isActive = tab == selectedTab
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .background(if (isActive) PaperColors.INK_BORDER else PaperColors.PAPER)
                    .clickable(role = Role.Tab) { onSelect(tab) }
                    .padding(vertical = 10.dp)
            ) {
                Text(
                    label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = if (isActive) PaperColors.PAPER else PaperColors.INK_TEXT
                )
            }
        }
    }
}

// ---------------- Cards ----------------

@Composable
private fun PaperCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(CARD_SHAPE)
            .border(1.5.dp, PaperColors.INK_BORDER, CARD_SHAPE)
            .background(PaperColors.PAPER)
    ) {
        content()
    }
}

@Composable
private fun SummaryCard(summary: ExposureSummary, averageLabel: String) {
    PaperCard {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            StatCell(averageLabel, summary.averageAQI, Modifier.weight(1f))
            VerticalRule()
            StatCell("MIN", summary.minAQI, Modifier.weight(1f))
            VerticalRule()
            StatCell("PEAK", summary.peakAQI, Modifier.weight(1f))
        }
        HorizontalDivider(color = PaperColors.RULE, thickness = 1.dp)
        Text(
            "${summary.readingCount} reading${if (summary.readingCount == 1) "" else "s"} logged",
            style = LABEL_STYLE,
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun MonthSummaryCard(summary: ExposureSummary, days: List<DayExposure>) {
    val cleanest = days.minBy { it.averageAQI }
    val worst = days.maxBy { it.averageAQI }
    PaperCard {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("MONTHLY AVERAGE EXPOSURE", style = LABEL_STYLE, fontSize = 10.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        summary.averageAQI.toString(),
                        style = NUMERIC_STYLE,
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Black
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        StatusChip(summary.averageCategory)
                        Text(summary.averageCategory.label, fontSize = 11.sp, color = PaperColors.INK_MUTED)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("DAYS LOGGED", style = LABEL_STYLE, fontSize = 10.sp)
                Text("${days.size}/$RETENTION_DAYS", style = NUMERIC_STYLE, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        HorizontalDivider(color = PaperColors.RULE, thickness = 1.dp)
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            DayStat("CLEANEST DAY", cleanest, Modifier.weight(1f))
            VerticalRule()
            DayStat("WORST DAY", worst, Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatCell(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = LABEL_STYLE, fontSize = 10.sp, maxLines = 1)
        Text(value.toString(), style = NUMERIC_STYLE, fontSize = 28.sp, fontWeight = FontWeight.Black)
        StatusChip(AQICategory.fromAQI(value))
    }
}

@Composable
private fun DayStat(label: String, day: DayExposure, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = LABEL_STYLE, fontSize = 10.sp)
        Text(day.date.format(DAY_FORMAT), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = PaperColors.INK_TEXT)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(day.averageAQI.toString(), style = NUMERIC_STYLE, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            StatusChip(AQICategory.fromAQI(day.averageAQI))
        }
    }
}

@Composable
private fun VerticalRule() {
    Box(
        Modifier
            .width(1.dp)
            .height(64.dp)
            .background(PaperColors.RULE)
    )
}

// ---------------- Chart ----------------

/** ePaper bar chart: one bar per slot coloured by CPCB band, dashed guides at band edges, empty slots as ticks. */
@Composable
private fun ChartCard(title: String, values: List<Int?>, startLabel: String, middleLabel: String, endLabel: String) {
    val peak = values.filterNotNull().maxOrNull() ?: 0
    val scaleTop = max(100, (ceil(peak / 100.0) * 100).toInt())
    PaperCard {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = LABEL_STYLE, fontSize = 10.sp, modifier = Modifier.weight(1f))
                Text("SCALE 0–$scaleTop", style = LABEL_STYLE, fontSize = 9.sp)
            }
            Spacer(Modifier.height(8.dp))
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(CHART_HEIGHT)
                    .semantics { contentDescription = "$title chart, peak $peak" }
            ) {
                val baselineY = size.height - 1.dp.toPx()
                val guideEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                listOf(100, 200, 300, 400).filter { it < scaleTop }.forEach { level ->
                    val y = baselineY - level / scaleTop.toFloat() * baselineY
                    drawLine(PaperColors.RULE, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = guideEffect)
                }
                val slotWidth = size.width / values.size
                val barWidth = slotWidth * 0.68f
                values.forEachIndexed { index, value ->
                    val left = index * slotWidth + (slotWidth - barWidth) / 2f
                    if (value == null) {
                        drawLine(
                            PaperColors.RULE,
                            Offset(left, baselineY - 2.dp.toPx()),
                            Offset(left + barWidth, baselineY - 2.dp.toPx()),
                            2.dp.toPx()
                        )
                    } else {
                        val barHeight = max(2.dp.toPx(), value / scaleTop.toFloat() * baselineY)
                        drawRect(
                            color = categoryColor(AQICategory.fromAQI(value)),
                            topLeft = Offset(left, baselineY - barHeight),
                            size = Size(barWidth, barHeight)
                        )
                    }
                }
                drawLine(PaperColors.INK_BORDER, Offset(0f, baselineY), Offset(size.width, baselineY), 1.5.dp.toPx())
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth()) {
                ChartLabel(startLabel, TextAlign.Start, Modifier.weight(1f))
                ChartLabel(middleLabel, TextAlign.Center, Modifier.weight(1f))
                ChartLabel(endLabel, TextAlign.End, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ChartLabel(text: String, align: TextAlign, modifier: Modifier) {
    Text(text, style = NUMERIC_STYLE, fontSize = 10.sp, color = PaperColors.INK_MUTED, textAlign = align, modifier = modifier)
}

// ---------------- Tables ----------------

@Composable
private fun HourTable(hours: List<HourExposure>, zone: ZoneId) {
    PaperCard {
        hours.forEachIndexed { index, hour ->
            if (index > 0) HorizontalDivider(color = PaperColors.RULE, thickness = 1.dp)
            HourRow(hour, zone)
        }
    }
}

@Composable
private fun HourRow(hour: HourExposure, zone: ZoneId) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(formatHour(hour.hourStartMillis, zone), style = NUMERIC_STYLE, fontSize = 13.sp, modifier = Modifier.width(50.dp))
        Text(
            hour.averageAQI.toString(),
            style = NUMERIC_STYLE,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(46.dp)
        )
        StatusChip(AQICategory.fromAQI(hour.averageAQI))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                hour.areaNames.joinToString(" → ") + if (hour.isLastKnownOnly) " (last known)" else "",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = PaperColors.INK_TEXT,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val details = buildList {
                add(hour.weatherSummary)
                hour.averagePM25?.let { add("PM2.5 ${it.roundToInt()}") }
                if (hour.minAQI != hour.peakAQI) add("${hour.minAQI}–${hour.peakAQI}")
            }
            Text(details.joinToString(" · "), fontSize = 11.sp, color = PaperColors.INK_MUTED, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DayTable(days: List<DayExposure>, today: LocalDate, onSelectDay: (LocalDate) -> Unit) {
    PaperCard {
        days.forEachIndexed { index, day ->
            if (index > 0) HorizontalDivider(color = PaperColors.RULE, thickness = 1.dp)
            DayRow(day, isToday = day.date == today, onClick = { onSelectDay(day.date) })
        }
    }
}

@Composable
private fun DayRow(day: DayExposure, isToday: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.width(78.dp)) {
            Text(day.date.format(DAY_FORMAT), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = PaperColors.INK_TEXT, maxLines = 1)
            if (isToday) Text("TODAY", style = LABEL_STYLE, fontSize = 9.sp)
        }
        Text(
            day.averageAQI.toString(),
            style = NUMERIC_STYLE,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(46.dp)
        )
        StatusChip(AQICategory.fromAQI(day.averageAQI))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("min ${day.minAQI} · peak ${day.peakAQI}", style = NUMERIC_STYLE, fontSize = 12.sp, maxLines = 1)
            val places = day.areaNames.firstOrNull().orEmpty() +
                if (day.areaNames.size > 1) " +${day.areaNames.size - 1}" else ""
            Text(
                "${day.hoursLogged} h · $places",
                fontSize = 11.sp,
                color = PaperColors.INK_MUTED,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text("›", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = PaperColors.INK_TEXT)
    }
}

// ---------------- Notes ----------------

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = LABEL_STYLE, modifier = Modifier.padding(top = 2.dp))
}

@Composable
private fun MutedNote(text: String) {
    Text(text, fontSize = 10.sp, color = PaperColors.INK_MUTED, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun EmptyCard(text: String) {
    PaperCard {
        Text(
            text,
            fontSize = 13.sp,
            color = PaperColors.INK_MUTED,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        )
    }
}

@Composable
private fun BackgroundLocationNote(onAllow: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .background(PaperColors.PAPER_DEEP, shape)
            .border(1.dp, PaperColors.INK_BORDER, shape)
            .padding(12.dp)
    ) {
        Text("Hourly logs use your last opened place", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = PaperColors.INK_TEXT)
        Spacer(Modifier.height(4.dp))
        Text(
            "To record the places you actually visit each hour, allow location access \"All the time\". " +
                "Readings stay on this phone.",
            fontSize = 12.sp,
            color = PaperColors.INK_TEXT
        )
        Spacer(Modifier.height(8.dp))
        InkButton("Allow all the time", onAllow)
    }
}

// ---------------- Helpers ----------------

private fun formatHour(epochMillis: Long, zone: ZoneId): String =
    Instant.ofEpochMilli(epochMillis).atZone(zone).format(HOUR_FORMAT)

/**
 * Android 10+ asks for background location separately (Android 11+ sends the user to Settings).
 * Without foreground location there is nothing to upgrade, so open the app's settings instead.
 */
private fun requestBackgroundLocation(context: Context, launchRequest: () -> Unit) {
    val hasForeground = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED ||
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (hasForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        launchRequest()
    } else {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
