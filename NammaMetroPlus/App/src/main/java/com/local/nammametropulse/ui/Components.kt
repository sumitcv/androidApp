package com.local.nammametropulse.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.domain.CatchStatus
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.hint
import com.local.nammametropulse.domain.title
import com.local.nammametropulse.service.CommuteMessage
import kotlinx.coroutines.delay

/** Fixed-width digits, so a ticking clock never jiggles sideways. */
val TabularFigures = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun AppCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp,
    ) {
        Column(Modifier.padding(18.dp), content = content)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp,
    )
}

@Composable
fun LineBadge(line: MetroLine, modifier: Modifier = Modifier) {
    Text(
        text = line.displayName,
        color = Color.White,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(lineColor(line))
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

@Composable
fun Tag(text: String, background: Color, content: Color = Color.White, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = content,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

/** The green / amber / blue "can I make it?" banner. */
@Composable
fun StatusBanner(status: CatchStatus, large: Boolean, modifier: Modifier = Modifier) {
    val style = statusStyle(status)
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (large) 26.dp else 18.dp))
            .background(style.container)
            .padding(horizontal = 20.dp, vertical = if (large) 20.dp else 14.dp),
    ) {
        Text(
            text = "${style.icon}  ${status.title()}",
            color = style.content,
            fontSize = if (large) 28.sp else 19.sp,
            fontWeight = FontWeight.Black,
            lineHeight = if (large) 34.sp else 24.sp,
        )
        Text(
            text = status.hint(),
            color = style.content.copy(alpha = 0.92f),
            fontSize = if (large) 18.sp else 15.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** A short confirmation that fades away on its own after a few seconds. */
@Composable
fun MessageBanner(message: CommuteMessage?, modifier: Modifier = Modifier) {
    var dismissedId by remember { mutableLongStateOf(0L) }
    LaunchedEffect(message?.id) {
        if (message != null) {
            delay(7_000)
            dismissedId = message.id
        }
    }
    if (message != null && message.id != dismissedId) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = modifier.fillMaxWidth(),
        ) {
            Text(
                text = message.text,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(14.dp),
            )
        }
    }
}
