package com.nutrigap.UI

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nutrigap.Data.MealWithItems
import com.nutrigap.UI.Theme.Paper
import com.nutrigap.UI.Theme.PaperDimens
import com.nutrigap.UI.Theme.PaperShapes

/** A 14dp-rounded timeline entry: time on the left, meal on the right. */
@Composable
fun MealTimelineCard(
    meal: MealWithItems,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showItems: Boolean = false
) {
    PaperCard(
        modifier = modifier.fillMaxWidth(),
        shape = PaperShapes.item,
        onClick = onClick,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.width(78.dp)) {
                Text(
                    formatClock(meal.meal.timestamp),
                    style = MaterialTheme.typography.titleMedium,
                    color = Paper.slateBlue
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    meal.meal.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Paper.ink,
                    maxLines = if (showItems) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${formatKcal(meal.meal.calories)} kcal · ${formatProtein(meal.meal.protein)} protein",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Paper.inkSoft
                )
                if (showItems) {
                    Spacer(Modifier.height(6.dp))
                    meal.items.forEach { item ->
                        Text(
                            "• ${item.description} — ${formatKcal(item.calories)} kcal",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Paper.ink
                        )
                    }
                }
            }
        }
    }
}

/** Dotted-feel connector between two meals showing the gap and whether it met the target. */
@Composable
fun GapConnector(gapMillis: Long, targetGapHours: Int, modifier: Modifier = Modifier, prefix: String = "Gap") {
    val met = gapMillis >= targetGapHours * 3_600_000L
    val color = if (met) Paper.forestGreen else Paper.ochreAmber
    val wash = if (met) Paper.greenWash else Paper.amberWash
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 40.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(PaperDimens.border * 2)
                .height(22.dp)
                .background(Paper.ink.copy(alpha = 0.4f))
        )
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .background(wash, PaperShapes.pill)
                .border(PaperDimens.border, color, PaperShapes.pill)
                .padding(horizontal = 12.dp, vertical = 3.dp)
        ) {
            Text(
                "$prefix ${formatDuration(gapMillis)}" + if (met) " ✓" else "",
                style = MaterialTheme.typography.labelMedium,
                color = color,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
