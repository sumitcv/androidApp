package com.local.cardashboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow

/** A light map: it draws only when the vehicle moved or a picture arrived. One finger swipes the screens, two fingers move and zoom. */
@SuppressLint("ViewConstructor")
class MapPane(context: Context, private val kit: Kit, private val tiles: TileStore) : View(context) {
    private val look = kit.palette
    private val picture = Paint(Paint.FILTER_BITMAP_FLAG).apply { if (look.isDark) colorFilter = NIGHT }
    private val shape = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = kit.px(13f); color = look.muted; typeface = kit.plain }
    private val arrow = Path().apply { moveTo(0f, -24f); lineTo(17f, 18f); lineTo(0f, 9f); lineTo(-17f, 18f); close() }
    private val source = Rect(); private val target = RectF()
    private val tileSize = 256 * kit.unit * 1.15f
    var zoom = 16f
        private set
    private var latitude = 0.0; private var longitude = 0.0; private var heading = 0f
    private var hasPosition = false; private var isSharp = false
    private var panX = 0f; private var panY = 0f
    var message = ""
        set(value) { if (field != value) { field = value; invalidate() } }

    fun setPosition(latitude: Double, longitude: Double, heading: Float, isSharp: Boolean) {
        if (isDriving) { isDriving = false; turn = 0f; zoom = 16f; panX = 0f; panY = 0f; isZoomByHand = false; invalidate() }
        if (hasPosition && latitude == this.latitude && longitude == this.longitude && heading == this.heading && isSharp == this.isSharp) return
        this.latitude = latitude; this.longitude = longitude; this.heading = heading; this.isSharp = isSharp; hasPosition = true
        invalidate()
    }

    /* On the way the map turns, so that the road ahead always points up, and glides between two GPS readings. */
    private var isDriving = false; private var turn = 0f; private var isZoomByHand = false; private var touchedAt = 0L
    private var glideAt = 0L; private val from = DoubleArray(5); private val goal = DoubleArray(5)
    fun drive(latitude: Double, longitude: Double, direction: Float, speed: Double, isSharp: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (isLeftByHand) { isLeftByHand = false; panX = 0f; panY = 0f }
        if (panX != 0f || panY != 0f) { if (now - touchedAt > BACK_AFTER) { panX = 0f; panY = 0f; isZoomByHand = false } }
        val closeness = if (isZoomByHand) zoom.toDouble() else (17.8 - speed * .022).coerceIn(15.8, 17.6) // faster: see further
        if (isDriving && latitude == goal[0] && longitude == goal[1] && isSharp == this.isSharp && Math.abs(closeness - goal[3]) < .03 && between(goal[2], direction.toDouble()) < 1) return
        this.isSharp = isSharp
        if (!isDriving || look.isInk || getMeters(this.latitude, this.longitude, latitude, longitude) > 250) { /* after a tunnel it jumps instead of sliding across town */ isDriving = true; hasPosition = true; this.latitude = latitude; this.longitude = longitude; turn = direction; zoom = closeness.toFloat(); glideAt = 0; goal[0] = latitude; goal[1] = longitude; goal[2] = direction.toDouble(); goal[3] = closeness; heading = direction; invalidate(); return }
        from[0] = this.latitude; from[1] = this.longitude; from[2] = turn.toDouble(); from[3] = zoom.toDouble()
        goal[0] = latitude; goal[1] = longitude; goal[2] = direction.toDouble(); goal[3] = closeness; glideAt = now; invalidate()
    }
    private fun between(a: Double, b: Double) = Math.abs(((b - a) % 360 + 540) % 360 - 180)
    private fun glide() {
        if (glideAt == 0L) return
        val part = ((SystemClock.uptimeMillis() - glideAt) / GLIDE).coerceIn(0.0, 1.0)
        latitude = from[0] + (goal[0] - from[0]) * part; longitude = from[1] + (goal[1] - from[1]) * part
        turn = (from[2] + (((goal[2] - from[2]) % 360 + 540) % 360 - 180) * part).toFloat(); heading = turn
        if (!isZoomByHand) zoom = (from[3] + (goal[3] - from[3]) * part).toFloat()
        if (part < 1) postInvalidateDelayed(FRAME) else glideAt = 0
    }
    /** The way ahead is drawn from [passed] on; with [isWhole] the map steps back until all of it fits. */
    fun setRoute(next: Route?, passed: Int, isWhole: Boolean) {
        if (next === route && passed == this.passed && isWhole == this.isWhole) return
        if (next !== route) isLeftByHand = false
        route = next; this.passed = passed; this.isWhole = isWhole && next != null && !isLeftByHand; invalidate()
    }
    private var route: Route? = null; private var passed = 0; private var isWhole = false; private var isLeftByHand = false
    private val way = Path()
    /** The user takes hold of the map while the whole way is shown: go on from that view. */
    private fun leaveWhole() {
        if (!isWhole) return
        isWhole = false; isLeftByHand = true
        val scale = tileSize * 2.0.pow(wholeZoom.toDouble()); zoom = wholeZoom
        panX = ((getMapX(longitude) - wholeX) * scale).toFloat(); panY = ((getMapY(latitude) - wholeY) * scale).toFloat()
    }
    private var wholeX = 0.0; private var wholeY = 0.0; private var wholeZoom = 16f
    private fun fitWhole(line: Route) {
        var left = getMapX(longitude); var right = left; var top = getMapY(latitude); var bottom = top
        for (i in 0 until line.size) { left = minOf(left, line.mapX[i]); right = maxOf(right, line.mapX[i]); top = minOf(top, line.mapY[i]); bottom = maxOf(bottom, line.mapY[i]) }
        wholeX = (left + right) / 2; wholeY = (top + bottom) / 2
        val room = minOf(width * .62 / (right - left).coerceAtLeast(1e-7), height * .42 / (bottom - top).coerceAtLeast(1e-7)) // the bars cover a part
        wholeZoom = (ln(room / tileSize) / ln(2.0)).toFloat().coerceIn(3f, 16f)
    }
    fun changeZoom(step: Float) { leaveWhole(); isZoomByHand = true; touchedAt = SystemClock.uptimeMillis(); val before = zoom; zoom = (zoom + step).coerceIn(4f, 18.9f); val ratio = 2f.pow(zoom - before); panX *= ratio; panY *= ratio; invalidate() }
    fun centre() { leaveWhole(); isZoomByHand = false; zoom = if (isDriving) goal[3].toFloat().coerceAtLeast(15.8f) else 16f; panX = 0f; panY = 0f; invalidate() }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(look.land)
        if (!hasPosition) { drawMessage(canvas); return }
        if (isDriving) glide()
        val line = route; if (isWhole && line != null) fitWhole(line)
        val shownZoom = if (isWhole) wholeZoom else zoom
        val level = floor(shownZoom).toInt(); val size = tileSize * 2f.pow(shownZoom - level); val count = 1 shl level
        val placeX = getMapX(longitude); val placeY = getMapY(latitude)
        val x = (if (isWhole) wholeX else placeX) * count; val y = (if (isWhole) wholeY else placeY) * count
        val moveX = if (isWhole) 0f else panX; val moveY = if (isWhole) 0f else panY
        // While driving the vehicle stands low on the screen, which leaves room for the road ahead.
        val centreX = width / 2f + moveX; val centreY = height * (if (isDriving) .66f else .5f) + moveY
        val isTurned = isDriving && !isWhole && turn != 0f
        edges.set(0f, 0f, width.toFloat(), height.toFloat())
        if (isTurned) { canvas.save(); canvas.rotate(-turn, centreX, centreY); around.setRotate(turn, centreX, centreY); around.mapRect(edges) }
        val left = centreX - (x - floor(x)).toFloat() * size; val top = centreY - (y - floor(y)).toFloat() * size
        val column = floor(x).toInt(); val firstRow = floor(y).toInt()
        var row = floor((edges.top - top) / size).toInt()
        while (top + row * size < edges.bottom) {
            var cell = floor((edges.left - left) / size).toInt()
            while (left + cell * size < edges.right) {
                val tileX = Math.floorMod(column + cell, count); val tileY = firstRow + row
                if (tileY in 0 until count) {
                    target.set(left + cell * size, top + row * size, left + (cell + 1) * size + 1, top + (row + 1) * size + 1)
                    if (!isTurned || isSeen(centreX, centreY)) drawTile(canvas, level, tileX, tileY)
                }
                cell++
            }
            row++
        }
        val scale = size.toDouble() * count; val startX = centreX - x * size; val startY = centreY - y * size
        val vehicleX = (placeX * scale + startX).toFloat(); val vehicleY = (placeY * scale + startY).toFloat()
        if (line != null) drawWay(canvas, line, scale, startX, startY, vehicleX, vehicleY)
        drawVehicle(canvas, vehicleX, vehicleY)
        if (isTurned) canvas.restore()
        // The map's makers ask for this line.
        val credit = "© OpenStreetMap"
        canvas.drawText(credit, width - words.measureText(credit) - kit.px(10f), height - kit.px(5f), words)
    }

    private val edges = RectF(); private val around = Matrix(); private val corner = RectF()
    /** A turned screen covers only a part of the square around it; pictures in the corners are not fetched. */
    private fun isSeen(centreX: Float, centreY: Float): Boolean {
        around.setRotate(-turn, centreX, centreY); corner.set(target); around.mapRect(corner)
        return corner.right > 0 && corner.left < width && corner.bottom > 0 && corner.top < height
    }

    private fun drawTile(canvas: Canvas, level: Int, x: Int, y: Int) {
        tiles.get(level, x, y)?.let { source.set(0, 0, it.width, it.height); canvas.drawBitmap(it, source, target, picture); return }
        for (up in 1..4) { // until it arrives: the same piece out of a coarser picture
            val parent = tiles.peek(level - up, x shr up, y shr up) ?: continue
            val part = parent.width shr up; val startX = (x and (1 shl up) - 1) * part; val startY = (y and (1 shl up) - 1) * part
            source.set(startX, startY, startX + part, startY + part); canvas.drawBitmap(parent, source, target, picture); return
        }
    }

    /** Only the part on the screen, and no point closer than two pixels to the last: a way across India costs no more than one across town. */
    private fun drawWay(canvas: Canvas, line: Route, scale: Double, startX: Double, startY: Double, vehicleX: Float, vehicleY: Float) {
        way.rewind()
        var lastX = (line.mapX[passed] * scale + startX).toFloat(); var lastY = (line.mapY[passed] * scale + startY).toFloat(); var isDrawing = false
        if (isDriving && isSharp) { lastX = vehicleX; lastY = vehicleY }
        for (i in passed + 1 until line.size) {
            val x = (line.mapX[i] * scale + startX).toFloat(); val y = (line.mapY[i] * scale + startY).toFloat()
            if (kotlin.math.abs(x - lastX) < 2 && kotlin.math.abs(y - lastY) < 2 && i < line.size - 1) continue
            val isOutside = x < edges.left && lastX < edges.left || y < edges.top && lastY < edges.top || x > edges.right && lastX > edges.right || y > edges.bottom && lastY > edges.bottom
            if (isOutside) isDrawing = false else { if (!isDrawing) way.moveTo(lastX, lastY); way.lineTo(x, y); isDrawing = true }
            lastX = x; lastY = y
        }
        shape.style = Paint.Style.STROKE; shape.strokeCap = Paint.Cap.ROUND; shape.strokeJoin = Paint.Join.ROUND
        shape.color = look.surface; shape.strokeWidth = kit.px(if (isDriving) 20f else 14f); canvas.drawPath(way, shape)
        shape.color = look.route; shape.strokeWidth = kit.px(if (isDriving) 14f else 9f); canvas.drawPath(way, shape)
        shape.style = Paint.Style.FILL; shape.color = look.surface; canvas.drawCircle(lastX, lastY, kit.px(15f), shape); shape.color = look.danger; canvas.drawCircle(lastX, lastY, kit.px(10f), shape)
    }

    private fun drawVehicle(canvas: Canvas, x: Float, y: Float) {
        val accent = if (isSharp) look.route else look.muted
        shape.style = Paint.Style.FILL; shape.color = accent and 0xFFFFFF or 0x33000000
        canvas.drawCircle(x, y, kit.px(34f), shape)
        canvas.save(); canvas.translate(x, y); canvas.rotate(heading); canvas.scale(kit.unit, kit.unit)
        shape.color = accent; canvas.drawPath(arrow, shape)
        shape.style = Paint.Style.STROKE; shape.strokeWidth = 4f; shape.strokeJoin = Paint.Join.ROUND; shape.color = look.surface; canvas.drawPath(arrow, shape)
        canvas.restore()
    }
    private fun drawMessage(canvas: Canvas) {
        words.textAlign = Paint.Align.CENTER; words.textSize = kit.px(22f)
        canvas.drawText(message, width / 2f, height / 2f, words)
        words.textAlign = Paint.Align.LEFT; words.textSize = kit.px(13f)
    }

    private var lastX = 0f; private var lastY = 0f; private var lastSpread = 0f
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.pointerCount < 2) return true
        val x = (event.getX(0) + event.getX(1)) / 2; val y = (event.getY(0) + event.getY(1)) / 2
        val spread = hypot(event.getX(0) - event.getX(1), event.getY(0) - event.getY(1))
        if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) leaveWhole()
        if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) parent.requestDisallowInterceptTouchEvent(true)
        if (event.actionMasked == MotionEvent.ACTION_MOVE && lastSpread > 0) {
            panX += x - lastX; panY += y - lastY; touchedAt = SystemClock.uptimeMillis()
            if (spread > 10 && lastSpread > 10) changeZoom(ln(spread / lastSpread) / ln(2f)) else invalidate()
        }
        lastX = x; lastY = y; lastSpread = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP) 0f else spread
        return true
    }

    companion object {
        private const val GLIDE = 900.0
        private const val FRAME = 33L
        private const val BACK_AFTER = 8_000L
        /** Turns the day map into a calm night map: light becomes dark, and blue stays blue. */
        private val NIGHT = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            .32f, -.86f, -.24f, 0f, 228f,
            -.43f, -.11f, -.24f, 0f, 232f,
            -.43f, -.86f, .51f, 0f, 240f,
            0f, 0f, 0f, 1f, 0f)))
    }
}
