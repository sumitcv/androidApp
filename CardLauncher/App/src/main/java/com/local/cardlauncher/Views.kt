package com.local.cardlauncher

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

const val FILL = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** Small helpers that build plain Android views in the chosen look. */
class Kit(val context: Context, val look: Look) {
    fun text(value: String, size: Float, color: Int = look.ink, face: Typeface = look.plain) = TextView(context).apply {
        text = value; typeface = face; includeFontPadding = false; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        setTextSize(TypedValue.COMPLEX_UNIT_PX, look.px(size)); setTextColor(color)
    }
    fun small(value: String, color: Int = look.soft) = text(value, look.small, color)
    fun row(gravity: Int = Gravity.CENTER_VERTICAL) = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; this.gravity = gravity; isBaselineAligned = false }
    fun column(gravity: Int = Gravity.NO_GRAVITY) = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; this.gravity = gravity }

    /** Width and height are in design units; FILL and WRAP pass through. */
    fun size(width: Int, height: Int, weight: Float = 0f) = LinearLayout.LayoutParams(if (width > 0) look.px(width) else width, if (height > 0) look.px(height) else height, weight)
    fun pad(view: View, left: Int, top: Int, right: Int, bottom: Int) = view.setPadding(look.px(left), look.px(top), look.px(right), look.px(bottom))

    fun shape(color: Int, corner: Float = 12f, edge: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = look.px(corner); if (edge != 0) setStroke(look.px(2), edge)
    }
    fun pressable(view: View, back: Drawable?, corner: Float = 12f, action: () -> Unit) {
        view.background = RippleDrawable(ColorStateList.valueOf(look.line), back, shape(look.ink, corner))
        view.setOnClickListener { action() }
    }
    fun divider(isUpright: Boolean, color: Int = look.page) = View(context).apply {
        setBackgroundColor(color)
        val thin = maxOf(1, Math.round(look.px(1.5f)))
        layoutParams = if (isUpright) LinearLayout.LayoutParams(thin, FILL) else LinearLayout.LayoutParams(FILL, thin)
    }
    fun glyph(name: String, size: Int, color: Int = look.ink, weight: Float = 2f, isFilled: Boolean = false) = GlyphView(context, look, name, look.px(size.toFloat()), color, weight, isFilled)
}

/** Icon in the middle of its own area. */
@SuppressLint("ViewConstructor")
class GlyphView(context: Context, private val look: Look, private val glyph: String, private val side: Float, var color: Int, private val weight: Float, private val isFilled: Boolean) : View(context) {
    override fun onMeasure(widthSpec: Int, heightSpec: Int) = setMeasuredDimension(resolveSize(side.toInt(), widthSpec), resolveSize(side.toInt(), heightSpec))
    override fun onDraw(canvas: Canvas) = look.drawGlyph(canvas, glyph, (width - side) / 2, (height - side) / 2, side, color, weight, isFilled)
}

/** Drawn icon without a name, for the message cards. */
@SuppressLint("ViewConstructor")
class IconView(context: Context, private val look: Look, private val glyph: String, private val hue: Int, private val side: Float) : View(context) {
    override fun onMeasure(widthSpec: Int, heightSpec: Int) = setMeasuredDimension(resolveSize(side.toInt(), widthSpec), resolveSize(side.toInt(), heightSpec))
    override fun onDraw(canvas: Canvas) = look.drawAppIcon(canvas, glyph, hue, (width - side) / 2, (height - side) / 2, side)
}

/** Small app icon for the closed categories. */
@SuppressLint("ViewConstructor")
class SmallAppView(context: Context, private val look: Look, private val app: App, private val side: Float) : View(context) {
    override fun onDraw(canvas: Canvas) = look.drawAppIcon(canvas, app, this, (width - side) / 2, (height - side) / 2, side)
}

/** Icon and name drawn in one view, so 200 apps stay light. The name is below the icon, or beside it when [isLine]. */
@SuppressLint("ViewConstructor")
class AppCell(context: Context, private val look: Look, private val iconSize: Float, private val textSize: Float, private val gap: Float, private val isTight: Boolean = false, private val isLine: Boolean = false) : View(context) {
    enum class Mark { NONE, REMOVE, CHOSEN }
    var app: App? = null
        set(value) { field = value; fitText(); contentDescription = value?.let { if (it.isWork) it.name + ", work" else it.name }; visibility = if (value == null) INVISIBLE else VISIBLE; invalidate() }
    var count = 0
        set(value) { if (field != value) { field = value; invalidate() } }
    var mark = Mark.NONE
        set(value) { if (field != value) { field = value; invalidate() } }
    private var label = ""
    private val nameFace = if (isLine) look.plain else look.narrow
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = look.px(this@AppCell.textSize); color = look.ink; typeface = nameFace }
    private val spot = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        background = RippleDrawable(ColorStateList.valueOf(look.line), null, GradientDrawable().apply { setColor(look.ink); cornerRadius = look.px(8f) })
        isClickable = true
    }

    private fun fitText() {
        val name = app?.let { if (isTight) it.shortName else it.name } ?: ""
        paint.typeface = nameFace
        paint.textSize = look.px(textSize)
        // Beside the icon: room for the icon, the gap and a count at the end.
        val used = if (isLine) look.px(iconSize + gap + 40f) else look.px(4f)
        label = if (width > 0) TextUtils.ellipsize(name, paint, width - used, TextUtils.TruncateAt.END).toString() else name
    }
    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) = fitText()

    override fun onDraw(canvas: Canvas) {
        val app = app ?: return
        val side = look.px(iconSize)
        val textHeight = look.px(textSize * 1.25f)
        val top = if (isLine) (height - side) / 2 else (height - side - look.px(gap) - textHeight) / 2
        val left = if (isLine) look.px(8f) else (width - side) / 2
        look.drawAppIcon(canvas, app, this, left, top, side)
        paint.typeface = nameFace
        paint.textSize = look.px(textSize)
        paint.color = look.ink
        paint.textAlign = if (isLine) Paint.Align.LEFT else Paint.Align.CENTER
        if (isLine) canvas.drawText(label, left + side + look.px(gap), height / 2f + look.px(textSize) * .36f, paint)
        else canvas.drawText(label, width / 2f, top + side + look.px(gap) + textHeight * .78f, paint)
        paint.textAlign = Paint.Align.CENTER
        if (app.isWork) {
            // Same app in two profiles: the work one carries a small briefcase.
            val badge = look.px(14f)
            spot.color = look.card
            canvas.drawCircle(left + side, top + side - badge / 3, badge * .68f, spot)
            look.drawGlyph(canvas, "Box Work", left + side - badge / 2, top + side - badge / 3 - badge / 2, badge, look.ink, 2.6f)
        }
        if (count > 0) drawSpot(canvas, if (isLine) width - look.px(18f) else left + side, if (isLine) height / 2f else top + look.px(5f), if (count > 99) "99" else "$count", look.poor, if (look.isDark) 0xFF0A0B0A.toInt() else -1)
        if (mark != Mark.NONE) drawSpot(canvas, left + side + look.px(8f), top + look.px(7f), if (mark == Mark.REMOVE) "×" else "✓", look.ink, look.card)
    }

    private fun drawSpot(canvas: Canvas, x: Float, y: Float, text: String, back: Int, front: Int) {
        spot.color = back
        canvas.drawCircle(x, y, look.px(9f), spot)
        paint.typeface = look.narrowBold
        paint.textSize = look.px(12f)
        paint.color = front
        canvas.drawText(text, x, y + look.px(4.2f), paint)
    }
}

@SuppressLint("ViewConstructor")
class TrackView(context: Context, private val look: Look) : View(context) {
    var part = 0f
    var color = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        val round = height / 2f
        paint.color = look.line
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), round, round, paint)
        if (part <= 0) return
        paint.color = color
        canvas.drawRoundRect(0f, 0f, maxOf(height.toFloat(), width * part), height.toFloat(), round, round, paint)
    }
}

/** Card with a coloured band along its left edge. */
class TopicShape(private val look: Look) : Drawable() {
    private var level = 0
    private var fill = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val area = RectF()
    private val inside = Path()

    fun set(level: Int, fill: Int) { if (level != this.level || fill != this.fill) { this.level = level; this.fill = fill; invalidateSelf() } }
    override fun draw(canvas: Canvas) {
        val corner = look.px(12f)
        area.set(bounds)
        paint.color = level
        // Only the left strip, so no thin line of this colour shows at the other corners.
        canvas.save()
        canvas.clipRect(area.left, area.top, area.left + corner, area.bottom)
        canvas.drawRoundRect(area, corner, corner, paint)
        canvas.restore()
        area.left += look.px(7f)
        inside.rewind()
        inside.addRoundRect(area, floatArrayOf(look.px(5f), corner, corner, corner, corner, corner, look.px(5f), corner), Path.Direction.CW)
        paint.color = fill
        canvas.drawPath(inside, paint)
    }
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Android still asks for it") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A to Z strip: slide a finger to jump. */
@SuppressLint("ViewConstructor")
class RailView(context: Context, private val look: Look, private val letters: List<String>, private val onLetter: (Int) -> Unit) : View(context) {
    private var chosen = -1
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = look.medium }
    private val rowHeight get() = height / letters.size.toFloat()

    override fun onDraw(canvas: Canvas) {
        letters.forEachIndexed { index, letter ->
            val middle = rowHeight * (index + .5f)
            if (index == chosen) {
                paint.color = look.accent
                canvas.drawRoundRect(width / 2 - look.px(12f), middle - look.px(10f), width / 2 + look.px(12f), middle + look.px(10f), look.px(6f), look.px(6f), paint)
            }
            paint.color = if (index == chosen) look.onAccent else look.ink
            paint.textSize = minOf(look.px(13f), rowHeight * .8f)
            canvas.drawText(letter, width / 2f, middle + paint.textSize * .36f, paint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) parent.requestDisallowInterceptTouchEvent(true)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) return true
        val index = (event.y / rowHeight).toInt().coerceIn(0, letters.size - 1)
        if (index != chosen) { chosen = index; invalidate(); onLetter(index) }
        return true
    }
}
