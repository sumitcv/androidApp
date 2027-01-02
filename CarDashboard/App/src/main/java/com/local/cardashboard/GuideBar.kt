package com.local.cardashboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import java.time.LocalTime

/** The next turn above the map, and what is left of the way below it. */
class GuideBar(private val host: MainActivity) {
    private val kit = host.kit; private val look = kit.palette
    private val sign = TurnSign()
    /* The two turns after the next one. */
    private val laterSigns = List(2) { TurnSign() }; private val laterTexts = List(2) { kit.text("", 19, look.page) }
    private val later = with(kit) { row(8) { pad(this, 0, 6, 0, 0); put(text("then", 19, look.page), WRAP); for (i in 0..1) { put(laterSigns[i], 30, 30); put(laterTexts[i], WRAP) } } }
    private val begin = kit.button("Start", ink = look.accentInk) { host.guide.begin(); host.refreshAll() }.also { kit.press(it, look.accent, 20, look.edge) { host.guide.begin(); host.refreshAll() }; it.textSize = it.textSize / host.resources.displayMetrics.scaledDensity * 1.25f }
    private val away = kit.text("", 38, look.page, true); private val act = kit.text("", 21, look.page, lines = 2)
    private val time = kit.text("", 28, isBold = true); private val rest = kit.text("", 19, look.muted)
    private val sound = kit.roundButton(R.drawable.icon_volume_up, "Voice on or off", color = look.sunken) { host.guide.isSilent = !host.guide.isSilent; refresh(); host.say(if (host.guide.isSilent) "Voice is off" else "Voice is on") }
    private var wasSilent = false
    val top: View = with(kit) { row(16) {
        background = shape(look.ink, 20, if (look.isInk) look.page else 0); pad(this, 18, 12, 20, 12); isClickable = true; minimumHeight = px(92)
        put(sign, 76, 76); put(column(3) { put(away); put(act); put(later) }, 0, WRAP, 1f)
    } }
    val bottom: View = with(kit) { column(8) { background = shape(look.floating, 20, look.edge); pad(this, 8, 8); isClickable = true; put(row(10) {
        pad(this, 12, 0, 0, 0)
        put(column(3) { put(time); put(rest) }, 0, WRAP, 1f); put(sound, 64, 64)
        put(roundButton(R.drawable.icon_close, "Stop showing the way", color = look.danger, ink = WHITE) { host.stopGuide() }, 64, 64)
    }); put(begin, FILL, 72) } }

    fun refresh() {
        val guide = host.guide; val tracker = guide.tracker
        top.showIf(guide.isOn); bottom.showIf(guide.isOn)
        if (!guide.isOn) return
        begin.showIf(guide.isReady); sound.showIf(guide.isDriving); later.showIf(false)
        if (tracker == null) { sign.set(Turn.Straight); away.show("Finding the way"); act.show("To ${guide.target?.name}"); time.show("…"); rest.show("") }
        else {
            val next = tracker.next
            if (guide.isReady) { sign.set(Turn.Arrive); away.show(guide.target?.name.orEmpty()); act.show("Press Start to go") }
            else if (guide.isLost) { sign.set(Turn.Straight); away.show("Off the way"); act.show("Looking for a new one") }
            else {
                val meters = next.at - tracker.done; val isFar = meters > FAR
                sign.set(if (isFar) Turn.Straight else next.turn); away.show(formatDistance(meters)); act.show((if (isFar) "Go straight, then " else "") + describe(next)) // far from a turn the arrow simply points ahead
                val coming = tracker.route.steps.let { all -> val at = all.indexOf(next); all.subList(at + 1, minOf(at + 3, all.size)) }
                later.showIf(coming.isNotEmpty())
                for (i in 0..1) { val step = coming.getOrNull(i); laterSigns[i].showIf(step != null); laterTexts[i].showIf(step != null); if (step != null) { laterSigns[i].set(step.turn); laterTexts[i].show(formatDistance(step.at - (if (i == 0) next else coming[0]).at)) } }
            }
            val end = LocalTime.now().plusSeconds(guide.secondsLeft.toLong())
            time.show(formatDuration(guide.secondsLeft)); rest.show("${formatDistance(guide.metersLeft)}, reach ${end.hour}:${end.minute.toString().padStart(2, '0')}")
        }
        if (guide.isSilent != wasSilent) { wasSilent = guide.isSilent; sound.imageTintList = android.content.res.ColorStateList.valueOf(if (wasSilent) look.line else look.ink); sound.setImageResource(if (wasSilent) R.drawable.icon_volume_down else R.drawable.icon_volume_up) }
    }

    private fun describe(step: Step): String {
        val act = if (step.turn == Turn.Arrive) "You arrive at ${host.guide.target?.name}" else step.turn.english + if (step.road.isEmpty()) "" else if (step.turn == Turn.Circle) ", towards ${step.road}" else ", ${step.road}"
        return if (step.at - (host.guide.tracker?.done ?: 0.0) > FAR) act.replaceFirstChar { it.lowercase() } else act
    }
    private companion object { const val FAR = 350.0 }

    /** A large arrow in the direction of the turn. */
    private inner class TurnSign : View(host) {
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 9f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = look.page }
        private val path = Path(); private var turn = Turn.Straight
        fun set(next: Turn) { if (next != turn) { turn = next; contentDescription = next.english; invalidate() } }
        override fun onDraw(canvas: Canvas) {
            canvas.save(); canvas.scale(width / 64f, height / 64f); path.rewind()
            when (turn) {
                Turn.UTurn -> { path.moveTo(46f, 56f); path.lineTo(46f, 26f); path.arcTo(RectF(18f, 12f, 46f, 40f), 0f, -180f); path.lineTo(18f, 48f); path.moveTo(7f, 37f); path.lineTo(18f, 49f); path.lineTo(29f, 37f) }
                Turn.Arrive -> { path.addCircle(32f, 25f, 15f, Path.Direction.CW); path.moveTo(32f, 42f); path.lineTo(32f, 58f) }
                Turn.Circle -> { path.addCircle(32f, 32f, 12f, Path.Direction.CW); path.moveTo(32f, 58f); path.lineTo(32f, 46f); path.moveTo(41f, 23f); path.lineTo(56f, 8f); path.moveTo(43f, 7f); path.lineTo(57f, 7f); path.lineTo(57f, 21f) }
                else -> {
                    val side = if (turn.angle == 0f) 0f else if (turn.angle > 0) -10f else 10f // room for the arm
                    val start = 32f + side; val angle = Math.toRadians(turn.angle.toDouble()); val length = if (turn.angle == 0f) 24f else 30f
                    val endX = start + (Math.sin(angle) * length).toFloat(); val endY = 32f - (Math.cos(angle) * length).toFloat()
                    path.moveTo(start, 58f); path.lineTo(start, 32f); path.lineTo(endX, endY)
                    for (wing in listOf(140.0, -140.0)) { val way = angle + Math.toRadians(wing); path.moveTo(endX, endY); path.lineTo(endX + (Math.sin(way) * 16).toFloat(), endY - (Math.cos(way) * 16).toFloat()) }
                }
            }
            canvas.drawPath(path, line); canvas.restore()
        }
    }
}
