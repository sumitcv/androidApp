package com.local.cardashboard

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

const val FILL = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
/** Warnings look the same in every colour set. */
const val WARNING = 0xFFFFC61A.toInt()
const val WARNING_INK = 0xFF1C1600.toInt()
const val WHITE = 0xFFFFFFFF.toInt()

class Palette(
    val id: String, val name: String, val isDark: Boolean, page: Int, surface: Int, sunken: Int, ink: Int, muted: Int, line: Int, accent: Int, accentInk: Int,
    dome: Int, domeInk: Int, domeTrack: Int, route: Int, danger: Int, floating: Int, land: Int,
) {
    val page = solid(page); val surface = solid(surface); val sunken = solid(sunken); val ink = solid(ink); val muted = solid(muted); val line = solid(line)
    val accent = solid(accent); val accentInk = solid(accentInk); val dome = solid(dome); val domeInk = solid(domeInk); val domeTrack = solid(domeTrack)
    val route = solid(route); val danger = solid(danger); val floating = solid(floating); val land = solid(land)
    val dangerText = if (isDark) 0xFFFF9C94.toInt() else this.danger
    val isInk = id.startsWith("eink")
    /** E-ink look: thin outlines instead of colour. */
    val edge = if (!isInk) 0 else if (isDark) 0xFF6A6A6A.toInt() else this.ink
    private fun solid(color: Int) = color or (0xFF shl 24)
}

/** Builds plain Android views in the chosen look. All sizes are units of the design and grow with the screen. */
class Kit(val context: Context, val palette: Palette, val unit: Float, val isWide: Boolean, /** A phone on its side. */ val isShort: Boolean) {
    /* Carried in the app: some phones replace the system font with a wider one, and then the clock no longer fits. */
    val plain: Typeface = context.resources.getFont(R.font.condensed)
    private val bold: Typeface = context.resources.getFont(R.font.condensed_bold)
    fun px(size: Float) = size * unit
    fun px(size: Int) = Math.round(size * unit)
    private fun length(size: Int) = if (size > 0) px(size) else size

    fun text(value: String, size: Int, color: Int = palette.ink, isBold: Boolean = false, lines: Int = 1) = TextView(context).apply {
        text = value; typeface = if (isBold) bold else plain; includeFontPadding = false; maxLines = lines; ellipsize = TextUtils.TruncateAt.END
        fontFeatureSettings = "tnum"; setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size.toFloat())); setTextColor(color)
    }
    fun icon(name: Int, size: Int = 28, color: Int = palette.ink) = ImageView(context).apply {
        setImageResource(name); imageTintList = ColorStateList.valueOf(color); layoutParams = LinearLayout.LayoutParams(px(size), px(size))
    }
    fun row(gap: Int = 0, build: LinearLayout.() -> Unit) = line(LinearLayout.HORIZONTAL, gap).apply { gravity = Gravity.CENTER_VERTICAL; isBaselineAligned = false; build() }
    fun column(gap: Int = 0, build: LinearLayout.() -> Unit) = line(LinearLayout.VERTICAL, gap).apply(build)
    private fun line(direction: Int, gap: Int) = LinearLayout(context).apply {
        orientation = direction
        if (gap > 0) { dividerDrawable = GradientDrawable().apply { setSize(px(gap), px(gap)) }; showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE }
    }
    /** Width and height in units; FILL and WRAP pass through. A weight shares the space that is left. */
    fun LinearLayout.put(view: View, width: Int = FILL, height: Int = WRAP, weight: Float = 0f): View {
        addView(view, LinearLayout.LayoutParams(length(width), length(height), weight)); return view
    }
    fun LinearLayout.space(weight: Float = 1f) { addView(View(context), LinearLayout.LayoutParams(0, 0, weight)) }
    fun FrameLayout.place(view: View, width: Int, height: Int, gravity: Int, left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) {
        addView(view, FrameLayout.LayoutParams(length(width), length(height), gravity).apply { setMargins(px(left), px(top), px(right), px(bottom)) })
    }
    fun pad(view: View, left: Int, top: Int, right: Int, bottom: Int) = view.setPadding(px(left), px(top), px(right), px(bottom))
    fun pad(view: View, sides: Int, ends: Int) = pad(view, sides, ends, sides, ends)

    fun shape(color: Int, corner: Int, edge: Int = 0, edgeWidth: Int = 2) = GradientDrawable().apply {
        setColor(color); cornerRadius = px(corner.toFloat()); if (edge != 0) setStroke(maxOf(1, px(edgeWidth)), edge)
    }
    fun card(view: View, color: Int = palette.surface, corner: Int = 24) = view.apply { background = shape(color, corner, palette.edge); clipToOutline = true }
    fun press(view: View, color: Int = 0, corner: Int = 20, edge: Int = 0, action: () -> Unit) = view.apply {
        background = RippleDrawable(ColorStateList.valueOf(palette.muted and 0xFFFFFF or 0x55000000), if (color == 0 && edge == 0) null else shape(color, corner, edge), shape(WHITE, corner))
        isFocusable = true
        setOnClickListener { action() }
    }
    fun roundButton(name: Int, label: String, size: Int = 64, color: Int = palette.surface, ink: Int = palette.ink, iconSize: Int = 28, edge: Int = 0, action: () -> Unit) = icon(name, size, ink).apply {
        val inset = px((size - iconSize) / 2f).toInt(); setPadding(inset, inset, inset, inset)
        contentDescription = label; press(this, color, size / 2, edge, action)
    }
    fun button(label: String, isMain: Boolean = false, ink: Int = 0, action: () -> Unit) = text(label, if (isMain) 24 else 21, if (ink != 0) ink else if (isMain) palette.page else palette.ink, isMain).apply {
        gravity = Gravity.CENTER; minHeight = px(if (isMain) 72 else 64); pad(this, 20, 8); press(this, if (isMain) palette.ink else palette.sunken, 20, action = action)
    }
    /** A row of choices with one picked. */
    fun segment(names: List<String>, picked: Int, color: Int = palette.sunken, icons: List<Int>? = null, textSize: Int = 20, onPick: (Int) -> Unit): View = row {
        background = shape(color, 20, if (color == palette.surface) palette.edge else 0); pad(this, 5, 5)
        names.forEachIndexed { index, name ->
            val ink = if (index == picked) palette.page else palette.muted
            val cell = column(3) {
                gravity = Gravity.CENTER
                icons?.let { addView(icon(it[index], 26, ink)) }
                put(text(name, textSize, ink, index == picked), WRAP)
            }
            cell.isSelected = index == picked; cell.contentDescription = name
            put(press(cell, if (index == picked) palette.ink else 0, 16) { onPick(index) }, 0, if (icons == null) 56 else 78, 1f)
        }
    }
    fun field(value: String, hint: String = "", type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, limit: Int = 60) = EditText(context).apply {
        setText(value); this.hint = hint; inputType = type; setSingleLine(); typeface = plain
        filters = arrayOf(android.text.InputFilter.LengthFilter(limit))
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(23f)); setTextColor(palette.ink); setHintTextColor(palette.muted)
        background = shape(palette.sunken, 18, palette.edge); pad(this, 18, 0); minHeight = px(62); gravity = Gravity.CENTER_VERTICAL
        imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI or android.view.inputmethod.EditorInfo.IME_ACTION_DONE
    }
    /** Looks like a field but opens a picker. */
    fun pickField(value: String, action: () -> Unit) = text(value, 21).apply { gravity = Gravity.CENTER_VERTICAL; pad(this, 18, 0); minHeight = px(62); press(this, palette.sunken, 18, palette.edge, action) }
    fun labelled(name: String, view: View) = column(6) { put(text(name, 18, palette.muted)); put(view) }
    fun scroll(view: View) = ScrollView(context).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; isFillViewport = true; addView(view, FILL, WRAP) }
    /** Tiles in even rows; a height of 0 shares the space. */
    fun grid(columns: Int, views: List<View>, gap: Int = 14, height: Int = 0) = column(gap) {
        views.chunked(columns).forEach { part -> put(row(gap) {
            part.forEach { put(it, 0, FILL, 1f) }
            repeat(columns - part.size) { space() }
        }, FILL, height, if (height == 0) 1f else 0f) }
    }
}

/** Setting the same text again would cost a new layout, so it is skipped. */
fun TextView.show(value: String) { if (text.toString() != value) text = value }
fun TextView.ink(color: Int) { if (currentTextColor != color) setTextColor(color) }
fun View.showIf(isShown: Boolean) { val wanted = if (isShown) View.VISIBLE else View.GONE; if (visibility != wanted) visibility = wanted }
