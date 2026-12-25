package com.hydropulse.UI

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hydropulse.Data.CsvExporter
import com.hydropulse.Data.Flag
import com.hydropulse.Data.Level
import kotlinx.coroutines.launch

val WATER_BLUE = Color(0xFF0A6CB4)
val MIST = Color(0xFFF3F8FC)

private val HYDRO_COLORS = lightColorScheme(
    primary = WATER_BLUE,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EAF8),
    onPrimaryContainer = Color(0xFF00335A),
    secondary = Color(0xFF00897B),
    background = MIST,
    surface = Color.White,
    outline = Color(0xFFB7C9D8)
)

@Composable
fun HydroTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = HYDRO_COLORS, content = content)

fun levelColor(level: Level): Color = when (level) {
    Level.GOOD -> Color(0xFF1E8E3E)
    Level.WATCH -> Color(0xFFB26A00)
    Level.ALERT -> Color(0xFFC62828)
    Level.NONE -> Color(0xFF78909C)
}

@Composable
fun Pill(text: String, level: Level, big: Boolean = false) {
    Surface(shape = RoundedCornerShape(50), color = levelColor(level)) {
        Text(
            text, color = Color.White, fontWeight = FontWeight.SemiBold,
            fontSize = if (big) 16.sp else 12.sp,
            modifier = Modifier.padding(horizontal = if (big) 16.dp else 10.dp, vertical = if (big) 6.dp else 3.dp)
        )
    }
}

@Composable
fun FlagPill(flag: Flag) = Pill(flag.label, flag.level)

@Composable
fun Section(title: String, trailing: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                trailing()
            }
            content()
        }
    }
}

@Composable
fun NumField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, decimal: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || (decimal && it == '.') }) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier
    )
}

@Composable
fun TextInput(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier.fillMaxWidth()) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true, modifier = modifier)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Choices(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option -> FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(option) }) }
    }
}

/** One history line: main text, optional sub-line, flag pill and delete button. */
@Composable
fun HistoryRow(main: String, sub: String, flag: Flag?, onDelete: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(main, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        flag?.let { FlagPill(it) }
        TextButton(onClick = onDelete, contentPadding = PaddingValues(8.dp)) { Text("✕", color = Color(0xFFC62828)) }
    }
}

@Composable
fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Save to a user-picked file, or share through any app (Drive, Gmail, WhatsApp...). */
@Composable
fun ExportBar(vm: MainViewModel, kind: ExportKind, label: String = "CSV", extra: @Composable RowScope.() -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<String?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val content = pending
        if (uri != null && content != null) {
            CsvExporter.save(context, uri, content)
            Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
        }
        pending = null
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = {
            scope.launch {
                val (name, content) = vm.csv(kind)
                pending = content
                saver.launch(name)
            }
        }) { Text("Save $label") }
        Button(onClick = {
            scope.launch {
                val (name, content) = vm.csv(kind)
                CsvExporter.share(context, name, content)
            }
        }) { Text("Share $label") }
        extra()
    }
}
