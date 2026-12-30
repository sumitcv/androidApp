package com.local.monthlyexpense.UI

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit

/** [ink] is for text, [action] for the strong buttons and bars with [onAction] written on them. */
enum class Look(
    val title: String, val isDark: Boolean,
    val paper: Color, val card: Color, val ink: Color, val soft: Color, val line: Color, val tint: Color, val edge: Color,
    val action: Color, val onAction: Color, val danger: Color, val near: Color, val paid: Color, val noticeBack: Color, val noticeLine: Color,
    val oldBar: Color, val plannedBar: Color,
) {
    LIGHT("Light", false, Color(0xFFF6F4EF), Color.White, Color(0xFF22262B), Color(0xFF626770), Color(0xFFE5E1D7), Color(0xFFEFECE4), Color(0xFF8B9099),
        Color(0xFF22262B), Color.White, Color(0xFFB4233A), Color(0xFF8A4B00), Color(0xFF15803D), Color(0xFFFBE9EB), Color(0xFFE9B8C0), Color(0xFFB5AFA1), Color(0xFFD5D0C3)),
    YELLOW("Yellow", false, Color(0xFFFFF3C4), Color(0xFFFFFDF5), Color(0xFF2B2410), Color(0xFF695C33), Color(0xFFEFE0A8), Color(0xFFFBE79A), Color(0xFF918250),
        Color(0xFFF5B800), Color(0xFF2B2410), Color(0xFFA81E34), Color(0xFF804500), Color(0xFF15703A), Color(0xFFFDE5DF), Color(0xFFEDB5A8), Color(0xFFBCAA6C), Color(0xFFE6D48F)),
    BLUE("Blue", false, Color(0xFFE6F0FB), Color.White, Color(0xFF12263F), Color(0xFF4F6379), Color(0xFFD3E1F0), Color(0xFFD5E5F7), Color(0xFF7D90A6),
        Color(0xFF1558B0), Color.White, Color(0xFFB4233A), Color(0xFF8A4B00), Color(0xFF15803D), Color(0xFFFBE9EB), Color(0xFFE9B8C0), Color(0xFFA0B2C6), Color(0xFFC2D3E6)),
    DARK("Dark", true, Color(0xFF141517), Color(0xFF202225), Color(0xFFECEDEE), Color(0xFFA6ABB2), Color(0xFF33363B), Color(0xFF2E3136), Color(0xFF7F858E),
        Color(0xFFECEDEE), Color(0xFF17191C), Color(0xFFFF8E9C), Color(0xFFF2B45E), Color(0xFF5CC57F), Color(0xFF3A2126), Color(0xFF6B3640), Color(0xFF6B7078), Color(0xFF44484E)),
    DARK_BLUE("Dark blue", true, Color(0xFF0C1829), Color(0xFF15253B), Color(0xFFE6EEF8), Color(0xFF9CB0C8), Color(0xFF263A54), Color(0xFF20344E), Color(0xFF7389A3),
        Color(0xFF8CBDFF), Color(0xFF0C1829), Color(0xFFFF8E9C), Color(0xFFF2B45E), Color(0xFF5CC57F), Color(0xFF38222F), Color(0xFF69384A), Color(0xFF5F7590), Color(0xFF38506D));

    companion object {
        private const val KEY = "look"
        var current by mutableStateOf(LIGHT); private set

        fun load(context: Context) { current = entries.find { it.name == prefs(context).getString(KEY, null) } ?: LIGHT }
        fun choose(context: Context, look: Look) { current = look; prefs(context).edit { putString(KEY, look.name) } }
        private fun prefs(context: Context) = context.getSharedPreferences("Look", Context.MODE_PRIVATE)
    }
}

val PAPER get() = Look.current.paper
val CARD get() = Look.current.card
val INK get() = Look.current.ink
val SOFT get() = Look.current.soft
val LINE get() = Look.current.line
val TINT get() = Look.current.tint
val EDGE get() = Look.current.edge
val ACTION get() = Look.current.action
val ON_ACTION get() = Look.current.onAction
val DANGER get() = Look.current.danger
val NEAR get() = Look.current.near
val PAID get() = Look.current.paid
val OLD_BAR get() = Look.current.oldBar
val PLANNED_BAR get() = Look.current.plannedBar
