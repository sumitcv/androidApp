package com.paperaqi.UI

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paperaqi.Domain.AQICategory
import com.paperaqi.Domain.PinnedCity
import com.paperaqi.Domain.PinnedSort
import com.paperaqi.Domain.SortField
import com.paperaqi.UI.Theme.LABEL_STYLE
import com.paperaqi.UI.Theme.NUMERIC_STYLE
import com.paperaqi.UI.Theme.PaperColors
import com.paperaqi.UI.Theme.categoryColor
import kotlin.math.roundToInt

private const val CITY_WEIGHT = 1.55f
private const val AQI_WEIGHT = 0.75f
private const val STATUS_WEIGHT = 0.95f
private const val TEMP_WEIGHT = 0.65f
private const val PM25_WEIGHT = 0.75f
private val ACTION_CELL_WIDTH = 34.dp
private val ACTION_BUTTON_SIZE = 30.dp
private val TABLE_SHAPE = RoundedCornerShape(8.dp)
private val CHIP_SHAPE = RoundedCornerShape(3.dp)

@Composable
fun PinnedTable(
    cities: List<PinnedCity>,
    sort: PinnedSort,
    refreshingIds: Set<String>,
    onSortSelected: (SortField) -> Unit,
    onRefresh: (String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (cities.size > 1) {
            SortBar(sort = sort, onSortSelected = onSortSelected)
            Spacer(Modifier.height(8.dp))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(TABLE_SHAPE)
                .border(1.5.dp, PaperColors.INK_BORDER, TABLE_SHAPE)
                .background(PaperColors.PAPER)
        ) {
            HeaderRow(sort = sort, isSortable = cities.size > 1, onSortSelected = onSortSelected)
            HorizontalDivider(color = PaperColors.INK_BORDER, thickness = 1.dp)
            if (cities.isEmpty()) {
                Text(
                    text = "No pinned cities yet.\nSearch a city or area above and press Enter to pin it here.",
                    fontSize = 13.sp,
                    color = PaperColors.INK_MUTED,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 20.dp)
                )
            } else {
                cities.forEachIndexed { index, city ->
                    if (index > 0) HorizontalDivider(color = PaperColors.RULE, thickness = 1.dp)
                    CityRow(
                        city = city,
                        isRefreshing = city.id in refreshingIds,
                        onRefresh = { onRefresh(city.id) },
                        onRemove = { onRemove(city.id) }
                    )
                }
            }
        }
        if (cities.isNotEmpty()) {
            StatusLegend(Modifier.padding(top = 8.dp))
        }
    }
}

// ---------------- Sort bar ----------------

@Composable
private fun SortBar(sort: PinnedSort, onSortSelected: (SortField) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("SORT", style = LABEL_STYLE, fontSize = 10.sp, modifier = Modifier.padding(end = 2.dp))
        SortField.entries.forEach { field ->
            SortChip(
                field = field,
                isActive = sort.field == field,
                isDescending = sort.isDescending,
                onClick = { onSortSelected(field) }
            )
        }
    }
}

@Composable
private fun SortChip(field: SortField, isActive: Boolean, isDescending: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    val text = if (isActive && field != SortField.ADDED) "${field.label} ${arrowFor(isDescending)}" else field.label
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (isActive) PaperColors.INK_BORDER else PaperColors.PAPER)
            .border(1.dp, PaperColors.INK_BORDER, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isActive) PaperColors.PAPER else PaperColors.INK_TEXT,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun arrowFor(isDescending: Boolean): String = if (isDescending) "↓" else "↑"

// ---------------- Header ----------------

@Composable
private fun HeaderRow(sort: PinnedSort, isSortable: Boolean, onSortSelected: (SortField) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(PaperColors.PAPER_DEEP)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HeaderCell("CITY", CITY_WEIGHT, TextAlign.Start)
        HeaderCell("AQI", AQI_WEIGHT, TextAlign.Center, SortField.AQI, sort, isSortable, onSortSelected)
        HeaderCell("STATUS", STATUS_WEIGHT, TextAlign.Center)
        HeaderCell("TEMP", TEMP_WEIGHT, TextAlign.Center, SortField.TEMP, sort, isSortable, onSortSelected)
        HeaderCell("PM2.5", PM25_WEIGHT, TextAlign.Center, SortField.PM25, sort, isSortable, onSortSelected)
        Spacer(Modifier.width(ACTION_CELL_WIDTH * 2))
    }
}

@Composable
private fun RowScope.HeaderCell(
    text: String,
    weight: Float,
    align: TextAlign,
    field: SortField? = null,
    sort: PinnedSort? = null,
    isSortable: Boolean = false,
    onSortSelected: (SortField) -> Unit = {}
) {
    val isActive = field != null && sort?.field == field
    val label = if (isActive && sort != null) "$text${arrowFor(sort.isDescending)}" else text
    val clickModifier = if (field != null && isSortable) {
        Modifier.clickable(role = Role.Button) { onSortSelected(field) }
    } else {
        Modifier
    }
    Text(
        text = label,
        style = LABEL_STYLE,
        fontSize = 10.sp,
        color = if (isActive) PaperColors.INK_TEXT else PaperColors.INK_MUTED,
        fontWeight = if (isActive) FontWeight.Black else FontWeight.SemiBold,
        letterSpacing = 0.5.sp,
        textAlign = align,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        modifier = Modifier
            .weight(weight)
            .then(clickModifier)
    )
}

// ---------------- Rows ----------------

@Composable
private fun CityRow(
    city: PinnedCity,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(CITY_WEIGHT).padding(end = 4.dp)) {
            Text(
                text = city.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = PaperColors.INK_TEXT,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (city.region.isNotBlank()) {
                Text(
                    text = city.region,
                    fontSize = 10.sp,
                    color = PaperColors.INK_MUTED,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Text(
            text = city.aqi?.toString() ?: "—",
            style = NUMERIC_STYLE,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.weight(AQI_WEIGHT)
        )

        Box(Modifier.weight(STATUS_WEIGHT), contentAlignment = Alignment.Center) {
            StatusChip(city.category)
        }

        Text(
            text = city.temperatureC?.let { "${it.roundToInt()}°" } ?: "—",
            style = NUMERIC_STYLE,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.weight(TEMP_WEIGHT)
        )

        Text(
            text = city.pm25?.roundToInt()?.toString() ?: "—",
            style = NUMERIC_STYLE,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.weight(PM25_WEIGHT)
        )

        Box(Modifier.width(ACTION_CELL_WIDTH), contentAlignment = Alignment.Center) {
            GlyphButton(
                glyph = "↻",
                description = "Refresh ${city.name}",
                onClick = onRefresh,
                size = ACTION_BUTTON_SIZE,
                isBusy = isRefreshing
            )
        }
        Box(Modifier.width(ACTION_CELL_WIDTH), contentAlignment = Alignment.Center) {
            GlyphButton(
                glyph = "✕",
                description = "Remove ${city.name}",
                onClick = onRemove,
                size = ACTION_BUTTON_SIZE
            )
        }
    }
}

/** Compact abbreviated CPCB status chip (GOOD / SAT / MOD / POOR / V.POOR / SEV). */
@Composable
private fun StatusChip(category: AQICategory?) {
    val color = categoryColor(category)
    Box(
        modifier = Modifier
            .widthIn(min = 40.dp)
            .clip(CHIP_SHAPE)
            .background(color.copy(alpha = 0.18f))
            .border(1.dp, color, CHIP_SHAPE)
            .padding(horizontal = 4.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = category?.shortLabel ?: "—",
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = PaperColors.INK_TEXT,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Key for the abbreviations, with CPCB ranges. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusLegend(modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        AQICategory.entries.forEach { category ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CHIP_SHAPE)
                        .background(categoryColor(category))
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "${category.shortLabel} ${category.label.takeIf { it.uppercase() != category.shortLabel }?.let { "= $it " } ?: ""}${category.lowerBound}–${category.upperBound}",
                    fontSize = 10.sp,
                    color = PaperColors.INK_MUTED,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
