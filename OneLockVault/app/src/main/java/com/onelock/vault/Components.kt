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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    Strength.STRONG -> GOOD_GREEN
}

/** Text-field keyboard settings that keep typed values out of the keyboard's suggestions. */
fun privateKeyboard(keyboardType: KeyboardType = KeyboardType.Text): KeyboardOptions =
    KeyboardOptions(keyboardType = keyboardType, autoCorrectEnabled = false)

@Composable
fun strengthMeter(password: String, modifier: Modifier = Modifier) {
    if (password.isEmpty()) return
    val strength = PasswordTools.strengthOf(password)
    val color = strengthColor(strength)
    val progress by animateFloatAsState(strength.fraction, label = "strength")
    Column(modifier) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = color,
            trackColor = HAIRLINE,
        )
        Text("Strength: ${strength.label}", style = MaterialTheme.typography.labelSmall, color = color, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Small rounded square action in the soft peach style (eye, copy). */
@Composable
fun softAction(onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(40.dp).padding(2.dp),
        colors = IconButtonDefaults.iconButtonColors(containerColor = PEACH_LIGHT, contentColor = ORANGE_DARK),
    ) { content() }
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
    generateLabel: String = "Generate",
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
            shape = SOFT_SHAPE,
            colors = softFieldColors(),
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            trailingIcon = {
                Row(Modifier.padding(end = 6.dp)) {
                    softAction(onClick = { revealed = !revealed }) {
                        Icon(
                            if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (revealed) "Hide $label" else "Show $label",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    softAction(onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onCopy() }, enabled = value.isNotEmpty()) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(18.dp))
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (showMeter) strengthMeter(value, Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp))
        if (onGenerate != null) {
            TextButton(onClick = { onGenerate(); revealed = true }) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(generateLabel)
            }
        }
    }
}

/** Plain single-line input in the soft style. Autocorrect is off so typed IDs are not learned as suggestions. */
@Composable
fun monoField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true, shape = SOFT_SHAPE, colors = softFieldColors(),
        keyboardOptions = privateKeyboard(keyboardType),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun sectionCard(
    title: String,
    modifier: Modifier = Modifier,
    emoji: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth().animateContentSize(),
        shape = SOFT_SHAPE,
        colors = softCardColors(),
        elevation = softCardElevation(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (emoji != null) Text(emoji, fontSize = 16.sp)
                Text(title, style = MaterialTheme.typography.titleSmall, color = INK)
            }
            content()
        }
    }
}

/** Rounded square in the category's soft colour with its emoji. */
@Composable
fun categoryAvatar(category: Category, size: Dp = 40.dp, background: Color = categoryColors(category).background) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(background),
        contentAlignment = Alignment.Center,
    ) { Text(categoryEmoji(category), fontSize = (size.value * 0.45f).sp) }
}

/** Small pill label, e.g. category name or "Strong ✓". */
@Composable
fun pillTag(text: String, color: Color, background: Color = color.copy(alpha = 0.10f)) {
    Surface(shape = RoundedCornerShape(50), color = background) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = color)
    }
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
            Text(label, style = MaterialTheme.typography.labelSmall, color = MUTED)
            Text(
                if (secret && !revealed) "•".repeat(value.length.coerceIn(6, 14)) else value,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = if (secret) FontFamily.Monospace else FontFamily.Default,
            )
        }
        if (secret) {
            softAction(onClick = { revealed = !revealed }) {
                Icon(
                    if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (revealed) "Hide $label" else "Show $label",
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
        }
        softAction(onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onCopy() }) {
            Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(18.dp))
        }
    }
}
