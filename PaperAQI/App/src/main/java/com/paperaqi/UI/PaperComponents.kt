package com.paperaqi.UI

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paperaqi.Domain.AQICategory
import com.paperaqi.UI.Theme.PaperColors
import com.paperaqi.UI.Theme.categoryColor

/** Soft-tinted status badge: colored ink dot + label on a lightly tinted paper chip. */
@Composable
fun StatusBadge(category: AQICategory?, compact: Boolean = false, modifier: Modifier = Modifier) {
    val color = categoryColor(category)
    val shape = RoundedCornerShape(if (compact) 3.dp else 4.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.9f), shape)
            .padding(horizontal = if (compact) 4.dp else 8.dp, vertical = if (compact) 1.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(if (compact) 5.dp else 8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(if (compact) 3.dp else 6.dp))
        Text(
            text = category?.label ?: "—",
            fontSize = if (compact) 9.sp else 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = PaperColors.INK_TEXT,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Square ink-bordered glyph button (↻ / ✕). Shows a spinning ↻ while busy. */
@Composable
fun GlyphButton(
    glyph: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    isBusy: Boolean = false,
    bordered: Boolean = true
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .then(if (bordered) Modifier.border(1.dp, PaperColors.INK_BORDER, shape) else Modifier)
            .clickable(enabled = !isBusy, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        if (isBusy) {
            SpinningGlyph(glyph)
        } else {
            Text(glyph, fontSize = 17.sp, color = PaperColors.INK_TEXT)
        }
    }
}

@Composable
private fun SpinningGlyph(glyph: String) {
    val transition = rememberInfiniteTransition(label = "spin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900, easing = LinearEasing)),
        label = "spinAngle"
    )
    Text(glyph, fontSize = 17.sp, color = PaperColors.INK_MUTED, modifier = Modifier.rotate(angle))
}

/** Compact abbreviated CPCB status chip (GOOD / SAT / MOD / POOR / V.POOR / SEV). */
@Composable
fun StatusChip(category: AQICategory?, modifier: Modifier = Modifier) {
    val color = categoryColor(category)
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = modifier
            .widthIn(min = 40.dp)
            .clip(shape)
            .background(color.copy(alpha = 0.18f))
            .border(1.dp, color, shape)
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

/** Ink-outlined text button used for prompts and actions. */
@Composable
fun InkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, PaperColors.INK_BORDER),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = PaperColors.INK_TEXT),
        contentPadding = ButtonDefaults.ContentPadding
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** History badge on the hero card; opens the exposure history screen. */
@Composable
fun HistoryChip(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(PaperColors.PAPER_DEEP)
            .border(1.dp, PaperColors.INK_BORDER, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Open exposure history" }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("◷", fontSize = 13.sp, color = PaperColors.INK_TEXT)
        Spacer(Modifier.width(4.dp))
        Text(
            "HISTORY",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = PaperColors.INK_TEXT,
            maxLines = 1,
            softWrap = false
        )
        Text(" ›", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PaperColors.INK_TEXT)
    }
}
