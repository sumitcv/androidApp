package com.onelock.vault

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatTime(millis: Long): String =
    SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(millis))

fun strengthColor(strength: Strength): Color = when (strength) {
    Strength.NONE -> Color.Gray
    Strength.WEAK -> Color(0xFFB91C1C)
    Strength.FAIR -> Color(0xFFB45309)
    Strength.GOOD -> Color(0xFF4D7C0F)
    Strength.STRONG -> TEAL
}

@Composable
fun strengthMeter(password: String, modifier: Modifier = Modifier) {
    if (password.isEmpty()) return
    val strength = PasswordTools.strengthOf(password)
    val color = strengthColor(strength)
    val progress by animateFloatAsState(strength.fraction, label = "strength")
    Column(modifier) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
            color = color,
            trackColor = HAIRLINE,
        )
        Text("strength: ${strength.label.lowercase()}", style = MaterialTheme.typography.labelSmall, color = color)
    }
}

/** Masked field with an eye toggle and a 1-tap copy button; optional generator shortcut and strength meter. */
@Composable
fun secretField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    showMeter: Boolean = false,
    generateLabel: String = "generate",
    onGenerate: (() -> Unit)? = null,
) {
    var revealed by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Column(modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = singleLine,
            minLines = minLines,
            shape = RoundedCornerShape(10.dp),
            visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                Row {
                    IconButton(onClick = { revealed = !revealed }) {
                        Icon(
                            if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (revealed) "Hide $label" else "Show $label",
                        )
                    }
                    IconButton(
                        onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onCopy() },
                        enabled = value.isNotEmpty(),
                    ) { Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label") }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (showMeter) strengthMeter(value, Modifier.padding(top = 6.dp))
        if (onGenerate != null) {
            TextButton(onClick = { onGenerate(); revealed = true }) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(generateLabel)
            }
        }
    }
}

/** Plain single-line input in the paper style. */
@Composable
fun monoField(label: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String? = null) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true, shape = RoundedCornerShape(10.dp), modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun sectionCard(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(12.dp),
        colors = paperCardColors(),
        elevation = paperCardElevation(),
        border = paperBorder(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (icon != null) Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            content()
        }
    }
}

fun categoryIcon(category: Category): ImageVector = when (category) {
    Category.EMAIL -> Icons.Default.Email
    Category.BANK -> Icons.Default.AccountBalance
    Category.INVESTMENT -> Icons.AutoMirrored.Filled.TrendingUp
    Category.WEBSITE_APP -> Icons.Default.Public
    Category.OTHER -> Icons.Default.Category
}

/** Small outlined badge showing the category icon, in teal on paper. */
@Composable
fun categoryAvatar(category: Category, size: Dp = 40.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) { Icon(categoryIcon(category), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(size * 0.5f)) }
}

/**
 * Read-only row for the detail view: label, value and a 1-tap copy button. Secret values stay masked
 * until the eye is tapped.
 */
@Composable
fun credentialRow(label: String, value: String, secret: Boolean, onCopy: () -> Unit) {
    var revealed by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                if (secret && !revealed) "•".repeat(value.length.coerceIn(6, 14)) else value,
                style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Monospace,
            )
        }
        if (secret) {
            IconButton(onClick = { revealed = !revealed }) {
                Icon(if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = if (revealed) "Hide $label" else "Show $label")
            }
        }
        IconButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onCopy() }) {
            Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label")
        }
    }
}
