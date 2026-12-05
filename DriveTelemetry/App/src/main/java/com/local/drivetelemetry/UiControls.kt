package com.local.drivetelemetry

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------------------------
// Controls shared by the Drive screen and the Settings tab
// ---------------------------------------------------------------------------------------------

/** The four big tabs. */
enum class DriveTab(val label: String, val icon: String) {
    DRIVE("Drive", "🚗"),
    TRIPS("Trips", "📋"),
    SAVED_SPOTS("Saved Spots", "📍"),
    SETTINGS("Settings", "⚙\uFE0F"), // with the colour-emoji selector, so the gear is not a dim outline
}

/**
 * Large top tabs for one-glance tapping while the phone is mounted: at least 60 dp tall, bold labels, a clear icon,
 * and space between them. On a narrow phone the labels get a little smaller and "Saved Spots" wraps to two lines.
 */
@Composable
fun DrivingTabBar(selected: DriveTab, onSelect: (DriveTab) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth().background(AMOLED_BLACK)) {
        val isNarrow = maxWidth < 420.dp
        // IntrinsicSize.Min makes all four tabs as tall as the tallest one, so a two-line label never makes them uneven.
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 6.dp else 10.dp),
        ) {
            DriveTab.entries.forEach { tab ->
                TabButton(
                    tab = tab,
                    isSelected = tab == selected,
                    isNarrow = isNarrow,
                    onClick = { onSelect(tab) },
                    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 60.dp),
                )
            }
        }
    }
}

/**
 * The same four tabs stacked down the left edge, for a phone held sideways: the screen is only about 360 dp tall, so
 * a bar across the top would leave no room for the big speed number.
 */
@Composable
fun DrivingTabRail(selected: DriveTab, onSelect: (DriveTab) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.width(92.dp).fillMaxHeight().background(AMOLED_BLACK).padding(horizontal = 6.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DriveTab.entries.forEach { tab ->
            TabButton(
                tab = tab,
                isSelected = tab == selected,
                isNarrow = true,
                onClick = { onSelect(tab) },
                modifier = Modifier.weight(1f).fillMaxWidth().heightIn(min = 60.dp),
            )
        }
    }
}

@Composable
private fun TabButton(tab: DriveTab, isSelected: Boolean, isNarrow: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (isSelected) CYAN else PANEL_COLOR)
            .semantics { this.selected = isSelected }
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(tab.icon, fontSize = 22.sp)
        Text(
            text = tab.label,
            color = if (isSelected) AMOLED_BLACK else WHITE,
            fontSize = if (isNarrow) 12.sp else 15.sp,
            lineHeight = if (isNarrow) 14.sp else 18.sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
            // On a narrow screen "Saved Spots" wraps to two lines instead of being cut off.
            maxLines = if (isNarrow) 2 else 1,
            softWrap = isNarrow,
        )
    }
}

/** A message under the tabs, with an optional action. It hides itself after a few seconds (see the caller). */
@Composable
fun MessageBar(message: UiMessage, onAction: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .padding(12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF14323A))
            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message.text, color = WHITE, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
        message.actionLabel?.let { label ->
            TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) { Text(label, color = CYAN, fontWeight = FontWeight.Black) }
        }
        TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("OK", color = MUTED_TEXT) }
    }
}

/** A round-cornered step button used for the limit and cooldown (for example "−5" or "+1"). */
@Composable
fun StepButton(label: String, height: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = height).width(height + 12.dp),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(0.dp),
    ) {
        Text(label, color = WHITE, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/**
 * The speed alert limit with fine-tune buttons: -5, -1, the value, +1, +5. Going under the lowest limit turns the alert
 * off, and "OFF" turns back on at the lowest limit.
 */
@Composable
fun SpeedLimitStepper(
    limitKmh: Int,
    onAdjust: (Int) -> Unit,
    buttonHeight: Dp,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showLabel) Text("LIMIT", color = MUTED_TEXT, fontSize = 12.sp, letterSpacing = 1.sp)
        Spacer(Modifier.weight(1f))
        StepButton("−5", buttonHeight, { onAdjust(-5) })
        StepButton("−1", buttonHeight, { onAdjust(-1) })
        Text(
            text = if (limitKmh > 0) "$limitKmh" else "OFF",
            color = if (limitKmh > 0) AMBER else MUTED_TEXT,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            style = TABULAR,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(60.dp),
        )
        StepButton("+1", buttonHeight, { onAdjust(1) })
        StepButton("+5", buttonHeight, { onAdjust(5) })
    }
}

/** A titled panel for a group of settings. */
@Composable
fun SettingsCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(PANEL_COLOR).padding(16.dp)) {
        Text(title, color = CYAN, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        Spacer(Modifier.padding(top = 8.dp))
        content()
    }
}

/** A switch with a label and an optional line of explanation, large enough to tap in a moving car. */
@Composable
fun SwitchRow(label: String, description: String?, isChecked: Boolean, onChange: (Boolean) -> Unit, isEnabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = if (isEnabled) WHITE else MUTED_TEXT, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (description != null) Text(description, color = MUTED_TEXT, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = isChecked,
            onCheckedChange = onChange,
            enabled = isEnabled,
            colors = SwitchDefaults.colors(checkedTrackColor = CYAN, checkedThumbColor = AMOLED_BLACK),
        )
    }
}

/** A solid or outlined action button in the app's style. */
@Composable
fun ActionButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, isEnabled: Boolean = true, isSolid: Boolean = true, color: Color = CYAN) {
    val shape = RoundedCornerShape(14.dp)
    if (isSolid) {
        androidx.compose.material3.Button(
            onClick = onClick,
            enabled = isEnabled,
            modifier = modifier.heightIn(min = 52.dp),
            shape = shape,
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = color, contentColor = AMOLED_BLACK),
        ) { Text(label, fontWeight = FontWeight.Black, fontSize = 15.sp) }
    } else {
        OutlinedButton(onClick = onClick, enabled = isEnabled, modifier = modifier.heightIn(min = 52.dp), shape = shape) {
            Text(label, color = if (isEnabled) color else MUTED_TEXT, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}
