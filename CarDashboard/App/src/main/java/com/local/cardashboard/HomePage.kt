package com.local.cardashboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate

/** The milestone: dome with the speed, white body with the trip. Redraws only what changed. */
class Milestone(private val host: MainActivity) {
    private val kit = host.kit; private val look = kit.palette
    private val limit = kit.text("", 20, look.domeInk).apply { gravity = Gravity.CENTER; minHeight = kit.px(56); kit.pad(this, 20, 0); kit.press(this, 0, 28, look.domeInk) { host.changeLimit() } }
    private val average = kit.text("–", 32, look.domeInk, true); private val highest = kit.text("–", 32, look.domeInk, true)
    private val averageName = kit.text("Avg", 16, look.domeInk); private val highestName = kit.text("Max", 16, look.domeInk)
    private val speed = kit.text("–", if (kit.isShort) 136 else if (kit.isWide) 112 else 128, look.domeInk, true)
    private val unitName = kit.text("km/h", 21, look.domeInk).apply { gravity = Gravity.CENTER }
    private val ruler = Ruler()
    private val distance = kit.text("", 22, isBold = true); private val time = kit.text("", 22, isBold = true); private val way = kit.text("–", 22, isBold = true)
    private val dome: LinearLayout
    private var isOver: Boolean? = null
    val view: View

    init {
        with(kit) {
            fun stat(value: TextView, name: TextView) = column { gravity = Gravity.CENTER_HORIZONTAL; put(value, WRAP); put(name, WRAP) }
            fun fact(value: TextView, name: String) = column(2) { gravity = Gravity.CENTER_HORIZONTAL; put(value, WRAP); put(text(name, 16, look.muted), WRAP) }
            dome = column {
                gravity = Gravity.CENTER_HORIZONTAL; pad(this, 26, 14, 26, 18)
                put(limit, WRAP); space()
                put(row(28) { put(stat(average, averageName), WRAP); put(stat(highest, highestName), WRAP) }, WRAP)
                space(); put(speed, WRAP); put(unitName, WRAP); space(.4f); put(ruler, FILL, 26)
            }
            view = column {
                background = object : android.graphics.drawable.GradientDrawable() {}.apply { setColor(look.surface); cornerRadii = corners(150); if (look.edge != 0) setStroke(px(2), look.edge) }
                clipToOutline = true
                put(dome, FILL, 0, 1f)
                put(press(row { pad(this, 14, 12, 14, 14); put(fact(distance, "Trip"), 0, WRAP, 1f); put(fact(time, "Driving"), 0, WRAP, 1f); put(fact(way, "Heading"), 0, WRAP, 1f) }, corner = 0) { host.askNewTrip() })
            }
        }
        dome.setOnClickListener { host.fixGPS() }
    }
    private fun corners(top: Int): FloatArray { val high = kit.px(top.toFloat()); val low = kit.px(24f); return floatArrayOf(high, high, high, high, low, low, low, low) }

    fun refresh() {
        val vehicle = host.vehicle; val trip = vehicle.trip; val now = host.drive.speed
        val over = now != null && Math.round(now) > vehicle.limit
        speed.show(now?.let { Math.round(it).toString() } ?: "–")
        unitName.show(host.getSpeedNote())
        limit.show(if (over) "Over ${vehicle.limit}" else "Limit ${vehicle.limit}")
        average.show(trip.averageSpeed?.let { Math.round(it).toString() } ?: "–"); highest.show(if (trip.maxSpeed > 0) Math.round(trip.maxSpeed).toString() else "–")
        distance.show("${formatNumber(trip.meters / 1000)} km")
        val minutes = trip.movingMillis / 60_000; time.show(if (minutes < 60) "$minutes min" else "${minutes / 60}h ${minutes % 60}m")
        way.show(if (host.drive.hasHeading) "${DIRECTIONS[Math.round(host.drive.heading / 45) % 8]} ${Math.round(host.drive.heading) % 360}°" else "–")
        ruler.set((now ?: 0.0).toFloat() / TOP, vehicle.limit / TOP)
        if (over != isOver) {
            isOver = over
            val ink = if (over) WHITE else look.domeInk
            dome.background = android.graphics.drawable.GradientDrawable().apply { setColor(if (over) look.danger else look.dome); val high = kit.px(150f); cornerRadii = floatArrayOf(high, high, high, high, 0f, 0f, 0f, 0f); if (look.edge != 0) setStroke(kit.px(2), look.edge) }
            listOf(limit, average, highest, averageName, highestName, speed, unitName).forEach { it.ink(ink) }
            kit.press(limit, 0, 28, ink) { host.changeLimit() }
            ruler.paint(ink, if (over) 0x59000000 else look.domeTrack)
        }
    }
    private inner class Ruler : View(host) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG); private val box = RectF()
        private var part = 0f; private var mark = 0f; private var ink = look.domeInk; private var track = look.domeTrack
        fun set(part: Float, mark: Float) { if (part != this.part || mark != this.mark) { this.part = part.coerceIn(0f, 1f); this.mark = mark.coerceIn(0f, 1f); invalidate() } }
        fun paint(ink: Int, track: Int) { this.ink = ink; this.track = track; invalidate() }
        override fun onDraw(canvas: Canvas) {
            val middle = height / 2f; val half = kit.px(6f)
            paint.color = track; box.set(0f, middle - half, width.toFloat(), middle + half); canvas.drawRoundRect(box, half, half, paint)
            paint.color = ink; if (part > 0) { box.right = maxOf(width * part, half * 2); canvas.drawRoundRect(box, half, half, paint) }
            box.set(width * mark - kit.px(2f), 0f, width * mark + kit.px(2f), height.toFloat()); canvas.drawRoundRect(box, kit.px(2f), kit.px(2f), paint)
        }
    }
    companion object { private const val TOP = 140f; private val DIRECTIONS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW") }
}

/** Song picture, name and buttons; used small on Home and large on Media. */
class Player(private val host: MainActivity, private val isLarge: Boolean) {
    private val kit = host.kit; private val look = kit.palette
    private val art = ImageView(host).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val title = kit.text("", if (isLarge || kit.isWide) 28 else 23, isBold = true, lines = if (if (isLarge) kit.isShort else !kit.isWide) 1 else 2); private val album = kit.text("", 18, look.muted)
    private val allow = kit.button("Show song names", ink = look.accentInk) {}.also { kit.press(it, look.accent, 20, look.edge) { host.askSongAccess() } }
    private val artist = kit.text("", if (isLarge || kit.isWide) 20 else 17, look.muted)
    private val done = kit.text("", 18, look.muted); private val whole = kit.text("", 18, look.muted).apply { gravity = Gravity.END }
    private val bar = android.widget.ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(look.ink); progressBackgroundTintList = android.content.res.ColorStateList.valueOf(look.line); progressBackgroundTintMode = android.graphics.PorterDuff.Mode.SRC
    }
    private val play = kit.roundButton(R.drawable.icon_play, "Play or pause", if (isLarge || kit.isWide) 84 else 72, look.ink, look.page, 36) { host.song.press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); host.soon() }
    private fun key(icon: Int, label: String, size: Int, action: () -> Unit) = kit.roundButton(icon, label, size, look.sunken, action = action)
    private val previous = key(R.drawable.icon_previous, "Previous song", 60) { host.song.press(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
    private val next = key(R.drawable.icon_next, "Next song", 60) { host.song.press(KeyEvent.KEYCODE_MEDIA_NEXT) }
    private val quieter = key(R.drawable.icon_volume_down, "Volume down", 60) { host.stepVolume(-1) }
    private val louder = key(R.drawable.icon_volume_up, "Volume up", 60) { host.stepVolume(1) }
    private var shownArt: Any? = Unit; private var wasPlaying: Boolean? = null

    val view: View = with(kit) {
        art.background = shape(look.sunken, 18); art.clipToOutline = true
        val words = press(column(4) { put(title); put(artist); if (isLarge) put(album); put(bar, FILL, 14) }, corner = 12) { host.askSongAccess() }
        if (!isLarge) row(if (isWide) 20 else 14) {
            if (isWide) pad(this, 16, 16, 20, 16) else pad(this, 14, 12, 14, 12)
            put(art, if (isWide) 116 else 72, if (isWide) 116 else 72); put(words, 0, WRAP, 1f)
            put(row(6) { if (isWide) { put(quieter, 60, 60); put(louder, 60, 60) }; put(previous, 60, 60); put(play, if (isWide) 84 else 72, if (isWide) 84 else 72); put(next, 60, 60) }, WRAP)
        } else {
            val buttons = row { put(quieter, 60, 60); space(); put(previous, 60, 60); space(); put(play, 84, 84); space(); put(next, 60, 60); space(); put(louder, 60, 60) }
            val times = row { put(done, 0, WRAP, 1f); put(whole, 0, WRAP, 1f) }
            if (isWide) column(14) { pad(this, 24, 24); put(art, FILL, 0, 1f); put(words); put(allow); put(times); put(buttons) }
            else column(16) { pad(this, 20, 20); put(row(18) { put(art, 130, 130); put(words, 0, WRAP, 1f) }); put(allow); put(times); put(buttons) }
        }
    }.also { kit.card(it) }

    fun refresh() {
        val song = host.song; val isPlaying = song.isPlaying
        val isKnown = song.title.isNotEmpty()
        val isAllowed = song.hasAccess
        title.show(if (isKnown) song.title else if (!isAllowed) "Song name is off" else if (isPlaying) "Playing" else "No music yet")
        artist.show(if (isKnown) song.artist else if (!isAllowed) (if (isLarge) "See song, singer and cover" else "Tap to see song") else if (isPlaying) "This app gives no song name" else "Open a music app to start")
        album.show(if (isKnown) song.album else ""); album.showIf(album.text.isNotEmpty()); allow.showIf(!isAllowed)
        bar.showIf(song.duration > 0 || !isLarge)
        bar.progress = if (song.duration > 0) (song.position * 1000 / song.duration).toInt() else 0
        if (isLarge) { done.show(if (song.duration > 0) clock(song.position) else ""); whole.show(if (song.duration > 0) clock(song.duration) else "") }
        if (wasPlaying != isPlaying) { wasPlaying = isPlaying; play.setImageResource(if (isPlaying) R.drawable.icon_pause else R.drawable.icon_play) }
        val picture: Any? = song.art
        if (picture !== shownArt) {
            shownArt = picture
            val isEmpty = song.art == null; val inset = if (isEmpty) kit.px(if (!isLarge || !kit.isWide) 24 else if (kit.isShort) 70 else 110) else 0
            art.setPadding(inset, inset, inset, inset); art.imageTintList = if (isEmpty) android.content.res.ColorStateList.valueOf(look.muted) else null
            art.scaleType = if (isEmpty) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
            if (isEmpty) art.setImageResource(R.drawable.icon_media) else art.setImageBitmap(song.art)
            art.colorFilter = if (look.isInk && !isEmpty) android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) }) else null
        }
    }
    private fun clock(time: Long) = "${time / 60_000}:${(time / 1000 % 60).toString().padStart(2, '0')}"
}

fun MainActivity.mapTools(map: MapPane) = kit.column(10) {
    with(kit) {
        put(roundButton(R.drawable.icon_plus, "Zoom in", color = palette.floating, edge = palette.edge) { map.changeZoom(.5f) }, 64, 64)
        put(roundButton(R.drawable.icon_minus, "Zoom out", color = palette.floating, edge = palette.edge) { map.changeZoom(-.5f) }, 64, 64)
        put(roundButton(R.drawable.icon_center, "Centre on vehicle", color = palette.floating, edge = palette.edge) { map.centre() }, 64, 64)
    }
}
fun MainActivity.moveMap(map: MapPane) {
    map.message = getMapNote()
    map.setRoute(guide.tracker?.route, guide.tracker?.index ?: 0, guide.isReady)
    val tracker = guide.tracker
    if (guide.isDriving && tracker != null && !guide.isLost) map.drive(tracker.latitude, tracker.longitude, tracker.direction, drive.speed ?: 0.0, drive.isFresh)
    else if (guide.isDriving) drive.position?.let { map.drive(it.latitude, it.longitude, drive.heading, drive.speed ?: 0.0, drive.isFresh) }
    else drive.position?.let { map.setPosition(it.latitude, it.longitude, drive.heading, drive.isFresh) }
}

class HomePage(host: MainActivity) : Page(host) {
    private val map = MapPane(host, kit, host.tiles); private val stone = Milestone(host); private val player = Player(host, false)
    private val road = kit.text("", if (kit.isWide) 24 else 27, isBold = true, lines = if (kit.isWide) 1 else 3); private val area = kit.text("", 18, look.muted, lines = if (kit.isWide) 1 else 2)
    private val paperName = kit.text("", 23, isBold = true); private val paperNote = kit.text("", 17)
    private val paper = with(kit) { column(2) { pad(this, 18, 12); put(paperName, WRAP); put(paperNote, WRAP) } }
    private var paperColor = 0
    private val bar = GuideBar(host); private var destinations: View? = null; private var chips: View? = null

    override fun build(): View = with(kit) {
        val goals = row(12) { listOf(Triple("Home", R.drawable.icon_home, 0), Triple("Work", R.drawable.icon_work, 1), Triple("Fuel", R.drawable.icon_fuel, 2)).forEach { (name, icon, id) ->
            put(press(row(if (isWide) 12 else 8) { gravity = Gravity.CENTER; addView(icon(icon)); put(text(name, 22), WRAP) }, look.floating, 20, look.edge) { host.goTo(id) }, 0, 72, 1f)
        } }
        val place = column(3) { if (isWide) pad(this, 20, 12) else pad(this, 18, 18); background = shape(look.floating, if (isWide) 18 else 24, look.edge); put(road, if (isWide) WRAP else FILL); put(area, if (isWide) WRAP else FILL) }
        val mapBox = FrameLayout(host).apply {
            card(this, look.land); place(map, FILL, FILL, Gravity.CENTER)
            place(host.mapTools(map), WRAP, WRAP, Gravity.TOP or Gravity.END, top = 16, right = 16)
            if (isWide) place(row(10) { gravity = Gravity.TOP; put(place, WRAP, 80); put(paper, WRAP, 80) }.also { chips = it }, WRAP, WRAP, Gravity.TOP or Gravity.START, left = 16, top = 16, right = 96)
            destinations = goals; place(goals, FILL, WRAP, Gravity.BOTTOM, 16, 0, 16, 16)
            place(bar.top, if (isWide) 480 else FILL, WRAP, Gravity.TOP, 16, 16, 96, 0); place(bar.bottom, if (isWide) 420 else FILL, WRAP, Gravity.BOTTOM, 16, 0, 16, 16)
        }
        val tyres = press(tyreCard(), look.surface, 24, look.edge) { host.showTyres() }
        if (isWide) row(20) {
            put(column(20) { put(mapBox, FILL, 0, 1f); put(if (isShort) row(14) { put(player.view, 0, FILL, 1f); put(tyres, 250, FILL) } else player.view, FILL, 148) }, 0, FILL, 1f)
            put(column(14) { if (!isShort) put(tyres, FILL, 176); put(stone.view, FILL, 0, 1f) }, 300, FILL)
        } else column(14) {
            put(row(14) { put(stone.view, 0, FILL, 1.15f); put(column(14) { put(place, FILL, 0, 1f); put(paper); put(tyres, FILL, 190) }, 0, FILL, 1f) }, FILL, 430)
            put(mapBox, FILL, 0, 1f); put(player.view, FILL, 112)
        }
    }

    private fun tyreCard() = with(kit) {
        val isBike = host.vehicle.kind == Kind.Bike
        fun reading() = text("–", 34, look.muted, true).apply { gravity = Gravity.CENTER }
        column(6) {
            pad(this, 16, 12)
            put(row { put(text(if (isWide) "Tyres, psi" else "Tyres", 18, isBold = true), 0, WRAP, 1f); put(text("No sensor", 18, look.muted), WRAP) })
            put(row {
                if (isBike) { put(reading(), 50); put(icon(R.drawable.bike_side, 100, look.muted), 0, FILL, 1f); put(reading(), 50) }
                else { put(column { put(reading(), FILL, 0, 1f); put(reading(), FILL, 0, 1f) }, 0, FILL, 1f); put(icon(R.drawable.car_top, 100, look.muted), 60, FILL); put(column { put(reading(), FILL, 0, 1f); put(reading(), FILL, 0, 1f) }, 0, FILL, 1f) }
            }, FILL, 0, 1f)
        }
    }

    override fun refresh() {
        stone.refresh(); player.refresh(); host.moveMap(map); bar.refresh(); destinations?.showIf(!host.guide.isOn); chips?.showIf(!host.guide.isOn)
        road.show(host.drive.road.ifEmpty { host.drive.area.ifEmpty { "Where you are" } }); area.show(if (host.drive.road.isEmpty() && host.drive.area.isEmpty()) host.getPlaceNote() else if (host.drive.road.isEmpty()) "" else host.drive.area)
        val due = getDuePapers(host.vehicle, Store.reminderDays, LocalDate.now()); val worst = due.firstOrNull()
        paper.showIf(worst != null)
        if (worst != null) {
            paperName.show(worst.kind.title); paperNote.show(describePaper(worst.kind, worst.days) + if (due.size > 1) ", ${due.size - 1} more" else "")
            val color = if (worst.days < 0) look.danger else WARNING
            if (color != paperColor) { paperColor = color; val ink = if (worst.days < 0) WHITE else WARNING_INK; kit.press(paper, color, 18) { host.openTab(Tab.Papers) }; paperName.ink(ink); paperNote.ink(ink) }
        }
    }
}
