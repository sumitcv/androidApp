package com.local.monthlyexpense.UI

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.monthlyexpense.Domain.Category
import com.local.monthlyexpense.Domain.money

val ROUND = RoundedCornerShape(12.dp)
val Category.tone get() = Color(color)
fun Color.wash(strength: Float = .07f) = copy(alpha = if (Look.current.isDark) strength + .12f else strength).compositeOver(CARD)

@Composable
fun expenseTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = lightColorScheme(primary = ACTION, onPrimary = ON_ACTION, background = PAPER, onBackground = INK, surface = CARD, onSurface = INK,
        surfaceContainerLow = CARD, surfaceContainer = CARD, surfaceContainerHighest = TINT, onSurfaceVariant = SOFT, error = DANGER, outline = EDGE),
    content = content,
)

object Icons {
    val LEFT = icon("M15 5l-7 7 7 7")
    val RIGHT = icon("M9 5l7 7-7 7")
    val BACK = icon("M20 12H5M11 6l-6 6 6 6")
    val CLOSE = icon("M6 6l12 12M18 6L6 18")
    val MORE = icon("M12 5v.01M12 12v.01M12 19v.01", 3.5f)
    val PLUS = icon("M12 5v14M5 12h14")
    val MINUS = icon("M6 12h12")
    val TICK = icon("M5 12l5 5 9-10", 3f)
    val BELL = icon("M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 21h4")
    val WARN = icon("M12 4L2.5 20h19zM12 10v4M12 17v.01")
    val COPY = icon("M9 9h11v11H9zM5 15H4V4h11v1")
    val MONTH = icon("M4 6h16v14H4zM4 10h16M8 3v4M16 3v4")
    val CHART = icon("M4 20h16M7 16v-5M12 16V5M17 16v-8")
    val YEAR = icon("M5 6h.01M10 6h10M5 12h.01M10 12h10M5 18h.01M10 18h10")
    val SETTINGS = icon("M4 7h10M18 7h2M4 17h2M10 17h10M14 7a2 2 0 1 0 4 0a2 2 0 1 0-4 0M6 17a2 2 0 1 0 4 0a2 2 0 1 0-4 0")
    val ERASE = icon("M9 6h11v12H9l-6-6zM12 10l4 4M16 10l-4 4")

    private fun icon(path: String, stroke: Float = 2f) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(PathParser().parsePathString(path).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = stroke, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        .build()
}

@Composable
fun label(text: String, modifier: Modifier = Modifier, size: TextUnit = 15.sp, color: Color = INK, isBold: Boolean = false, align: TextAlign? = null) =
    Text(text, modifier, color = color, fontSize = size, lineHeight = size * 1.3f, letterSpacing = 0.sp, fontWeight = if (isBold) FontWeight.SemiBold else FontWeight.Normal, textAlign = align)

@Composable
fun soft(text: String, modifier: Modifier = Modifier, align: TextAlign? = null) = label(text, modifier, 13.sp, SOFT, align = align)

@Composable
fun amount(paise: Long, modifier: Modifier = Modifier, size: TextUnit = 15.sp, color: Color = INK) =
    Text(money(paise), modifier, color = color, maxLines = 1, softWrap = false, style = TextStyle(fontSize = size, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"))

@Composable
fun title(text: String, modifier: Modifier = Modifier) = label(text, modifier.semantics { heading() }, isBold = true)

@Composable
fun iconButton(icon: ImageVector, name: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    IconButton(onClick, modifier.size(48.dp)) { Icon(icon, name, tint = INK, modifier = Modifier.size(22.dp)) }

@Composable
fun mainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled, shape = ROUND) { Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }

@Composable
fun secondButton(text: String, modifier: Modifier = Modifier.fillMaxWidth(), color: Color = INK, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 48.dp), shape = ROUND, colors = ButtonDefaults.buttonColors(TINT, color), contentPadding = PaddingValues(horizontal = 14.dp)) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }

@Composable
fun textButton(text: String, color: Color = INK, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.clip(ROUND).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 10.dp), Alignment.Center) { label(text, size = 14.sp, color = color, isBold = true) }

@Composable
fun marked(icon: ImageVector, text: String, color: Color = DANGER) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
    Icon(icon, null, Modifier.size(15.dp), tint = color)
    label(text, size = 13.sp, color = color, isBold = true)
}

/** A white card with the category colour down its left side. */
@Composable
fun colorCard(color: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().shadow(1.dp, ROUND).background(CARD).drawBehind { drawRect(color, size = Size(6.dp.toPx(), size.height)) }.padding(start = 6.dp), content = content)

@Composable
fun plainCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().shadow(1.dp, ROUND).background(CARD).padding(horizontal = 16.dp, vertical = 12.dp), content = content)

fun Modifier.lineAbove() = drawBehind { drawLine(LINE, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
fun Modifier.outlined(color: Color = LINE) = border(BorderStroke(1.dp, color), ROUND)

@Composable
fun progress(part: Float, color: Color, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(TINT)) { Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().background(color)) }

@Composable
fun signBox(isOpen: Boolean, color: Color) = Box(Modifier.size(24.dp).border(1.5.dp, color, RoundedCornerShape(6.dp)), Alignment.Center) {
    Icon(if (isOpen) Icons.MINUS else Icons.PLUS, null, Modifier.size(15.dp), tint = INK)
}

@Composable
fun tickBox(isOn: Boolean, color: Color = PAID) = Box(
    Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (isOn) color else CARD).border(2.dp, if (isOn) color else EDGE, RoundedCornerShape(6.dp)), Alignment.Center) {
    if (isOn) Icon(Icons.TICK, null, Modifier.size(16.dp), tint = CARD)
}

@Composable
fun dot(color: Color) = Box(Modifier.width(10.dp).height(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
