package com.local.cardlauncher

import android.view.View
import android.graphics.RectF
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** Icon shapes from the approved prototype, drawn on a 24 x 24 grid. */
object Glyphs {
    private val sources = HashMap<String, String>()
    private val paths = HashMap<String, Path>()

    fun load(context: Context) {
        if (sources.isNotEmpty()) return
        readLists(context, "Glyphs") { sources[it.substringBefore('=')] = it.substringAfter('=') }
    }

    operator fun get(name: String): Path? = paths[name] ?: sources[name]?.let(::parse)?.also { paths[name] = it }

    /** The export step leaves only absolute M, L, C and Z. */
    private fun parse(source: String): Path {
        val path = Path()
        var at = 0
        while (at < source.length) {
            val command = source[at++]
            var end = at
            while (end < source.length && !source[end].isLetter()) end++
            val v = source.substring(at, end).split(' ').filter { it.isNotEmpty() }.map { it.toFloat() }
            when (command) {
                'M' -> path.moveTo(v[0], v[1])
                'L' -> path.lineTo(v[0], v[1])
                'C' -> path.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5])
                'Z' -> path.close()
            }
            at = end
        }
        return path
    }
}

/** Roboto straight from the phone: some makers swap the normal font names for a font of their own. */
object Fonts {
    private val file = File("/system/fonts/Roboto-Regular.ttf")
    private val made = HashMap<Int, Typeface>()

    fun get(width: Int, weight: Int): Typeface = made.getOrPut(width * 1000 + weight) {
        val real = try { if (file.canRead()) Typeface.Builder(file).setFontVariationSettings("'wdth' $width, 'wght' $weight").setWeight(weight).build() else null } catch (error: RuntimeException) { null }
        real ?: Typeface.create(if (width < 90) "sans-serif-condensed" else if (weight in 500..600) "sans-serif-medium" else "sans-serif", if (weight >= 700) Typeface.BOLD else Typeface.NORMAL)
    }
}

fun mix(from: Int, to: Int, part: Float): Int {
    fun step(a: Int, b: Int) = (a + (b - a) * part).toInt().coerceIn(0, 255)
    return Color.rgb(step(Color.red(from), Color.red(to)), step(Color.green(from), Color.green(to)), step(Color.blue(from), Color.blue(to)))
}

/** Colours, letters and sizes for the chosen theme. */
class Look(context: Context, store: Store) {
    val paper = store.paper
    val isColour = paper.startsWith("color")
    val isDark = paper == "dark" || paper == "colorDark"
    private val isInk = store.icons == "ink"
    val hasTiles = isColour && !isInk
    private val isOriginal = store.icons == "original"
    /** Tiles and original icons fill their square, so they get a little more room. */
    val hasBigIcons = hasTiles || isOriginal
    private val palette = PALETTES[paper] ?: PALETTES.getValue("light")
    val page = palette[0]
    val card = palette[1]
    val tile = palette[2]
    val ink = palette[3]
    val soft = palette[4]
    val line = palette[5]
    val good = palette[6]
    val fair = palette[7]
    val poor = palette[8]
    val accent = if (isColour) palette[9] else ink
    val onAccent = if (isColour) Color.WHITE else card
    val hues: IntArray = when (paper) {
        "color" -> BRIGHT_HUES
        "colorDark" -> NIGHT_HUES
        "dark" -> IntArray(INK_HUES.size) { lift(INK_HUES[it]) }
        else -> INK_HUES
    }

    private val metrics = context.resources.displayMetrics
    /** The design is 424 x 946; smaller screens get everything a little smaller. */
    private val unit = metrics.density * min(1f, min(metrics.widthPixels / metrics.density / 424f, metrics.heightPixels / metrics.density / 860f))
    fun px(value: Float) = value * unit
    fun px(value: Int) = Math.round(value * unit)

    private val isLarge = store.size == "large"
    val small = if (isLarge) 15f else 13f
    val mid = if (isLarge) 18f else 16f
    val title = if (isLarge) 23f else 21f
    val narrowBold: Typeface = Fonts.get(if (store.width == "narrow") 78 else 100, 700)
    val narrow: Typeface = Fonts.get(84, 400)
    val plain: Typeface = Fonts.get(100, 400)
    val medium: Typeface = Fonts.get(100, 600)

    fun hue(index: Int) = hues[index % hues.size]
    fun levelColor(level: Int) = when (level) { 0 -> good; 1 -> fair; 2 -> poor; else -> ink }
    /** In the Colour themes every subject gets its own soft wash; elsewhere all cards look alike. */
    fun wash(tint: Int) = if (!isColour) card else if (isDark) mix(0xFF101216.toInt(), tint, .20f) else mix(Color.WHITE, tint, .11f)
    fun solid(hue: Int) = if (!isColour) ink else if (isDark) mix(Color.BLACK, hue, .72f) else hue
    fun stepsColor(part: Float) = if (part < .5f) mix(poor, fair, part * 2) else mix(fair, good, min(1f, part) * 2 - 1)

    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.get(78, 800); textAlign = Paint.Align.CENTER }

    fun drawGlyph(canvas: Canvas, glyph: String, left: Float, top: Float, size: Float, color: Int, weight: Float = 2f, isFilled: Boolean = false) {
        val path = Glyphs[glyph]
        if (path == null) {
            letterPaint.color = color
            letterPaint.textSize = size * .9f
            canvas.drawText(glyph.take(1).uppercase(), left + size / 2, top + size * .82f, letterPaint)
            return
        }
        glyphPaint.color = color
        glyphPaint.strokeWidth = weight
        glyphPaint.style = if (isFilled) Paint.Style.FILL else Paint.Style.STROKE
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(size / 24f, size / 24f)
        canvas.drawPath(path, glyphPaint)
        canvas.restore()
    }

    /** App icon: a coloured shape on paper, or a white shape on a coloured tile in the Colour themes. */
    fun drawAppIcon(canvas: Canvas, glyph: String, hueIndex: Int, left: Float, top: Float, size: Float) {
        if (!hasTiles) return drawGlyph(canvas, glyph, left, top, size, if (isInk) ink else hue(hueIndex))
        fillPaint.color = solid(hue(hueIndex))
        canvas.drawRoundRect(left, top, left + size, top + size, size * .3f, size * .3f, fillPaint)
        val edge = size * .16f
        drawGlyph(canvas, glyph, left + edge, top + edge, size - edge * 2, Color.WHITE)
    }

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bitmapArea = RectF()
    /** The app's own icon if the user chose those, else the drawn one. */
    fun drawAppIcon(canvas: Canvas, app: App, view: View, left: Float, top: Float, size: Float) {
        if (!isOriginal || AppIcons.hasFailed(app)) return drawAppIcon(canvas, app.glyph, app.hue, left, top, size)
        bitmapArea.set(left, top, left + size, top + size)
        val icon = AppIcons.get(app, view, px(ICON_SIDE))
        if (icon != null) return canvas.drawBitmap(icon, null, bitmapArea, bitmapPaint)
        // A quiet empty place until the icon is read.
        fillPaint.color = line
        canvas.drawRoundRect(bitmapArea, size * .3f, size * .3f, fillPaint)
    }
    fun markColor(hueIndex: Int) = if (isInk) ink else hue(hueIndex)

    private fun lift(color: Int): Int {
        val r = min(255f, Color.red(color) * 1.75f); val g = min(255f, Color.green(color) * 1.75f); val b = min(255f, Color.blue(color) * 1.75f)
        val grey = .213f * r + .715f * g + .072f * b
        fun soften(value: Float) = max(0f, min(255f, grey + (value - grey) * .85f)).toInt()
        return Color.rgb(soften(r), soften(g), soften(b))
    }

    private companion object {
        /** Largest size an app icon is shown at. */
        const val ICON_SIDE = 41
        fun colors(vararg values: Long) = IntArray(values.size) { values[it].toInt() }
        val INK_HUES = colors(0xFFA63D36, 0xFF2D5F9A, 0xFF2F7048, 0xFF8F5C10, 0xFF66498F, 0xFF1F6D74, 0xFF98406B, 0xFF4D5A61)
        val BRIGHT_HUES = colors(0xFFD93025, 0xFF1A66E0, 0xFF188038, 0xFFD95F02, 0xFF7B3FE4, 0xFF00838F, 0xFFD01E73, 0xFF546E7A)
        val NIGHT_HUES = colors(0xFFFF6257, 0xFF5B9DFF, 0xFF45C46A, 0xFFFF9236, 0xFFAB8DFF, 0xFF2BBFCA, 0xFFFF69AB, 0xFF93A9B5)
        /** page, card, tile, ink, soft, line, good, fair, poor, accent */
        val PALETTES = mapOf(
            "light" to colors(0xFFCDD0C9, 0xFFE4E6DF, 0xFFF1F2ED, 0xFF1A1B19, 0xFF50534C, 0xFFC3C6BF, 0xFF2C7A42, 0xFFC8720C, 0xFFBB2F27),
            "warm" to colors(0xFFE6D8BD, 0xFFF5EAD4, 0xFFFDF6E7, 0xFF2A1F14, 0xFF665239, 0xFFD6C4A2, 0xFF2C7A42, 0xFFB9610A, 0xFFBB2F27),
            "dark" to colors(0xFF0A0B0A, 0xFF1C1E1B, 0xFF272A26, 0xFFE2E4DD, 0xFFA3A69E, 0xFF363934, 0xFF58B873, 0xFFEE9C3A, 0xFFF0695F),
            "color" to colors(0xFFFFFFFF, 0xFFF3F5F9, 0xFFFFFFFF, 0xFF15171C, 0xFF4D535E, 0xFFDCE1E9, 0xFF188038, 0xFFC25400, 0xFFD93025, 0xFF1A66E0),
            "colorDark" to colors(0xFF000000, 0xFF15171C, 0xFF1B1E25, 0xFFF0F2F6, 0xFFA9AFBB, 0xFF2F343E, 0xFF4CC870, 0xFFFF9A3D, 0xFFFF7568, 0xFF6BA6FF),
        )
    }
}
