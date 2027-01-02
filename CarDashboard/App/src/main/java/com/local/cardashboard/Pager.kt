package com.local.cardashboard

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

/** One screen of the app. Its views are built the first time it is shown. */
abstract class Page(val host: MainActivity) {
    val kit get() = host.kit
    val look get() = host.kit.palette
    val view: View by lazy { build() }
    protected abstract fun build(): View
    /** Called once a second and after each GPS reading, only while this page is on the screen. */
    open fun refresh() = Unit
    open fun hide() = Unit
}

/** Screens side by side. Only the one on the screen is attached, plus its neighbour during a swipe. */
@SuppressLint("ViewConstructor")
class Pager(context: Context, private val pages: List<Page>, private val gap: Int, private val isQuick: Boolean, private val onTurn: (Int) -> Unit) : FrameLayout(context) {
    var index = -1
        private set
    private val slop = ViewConfiguration.get(context).scaledPagingTouchSlop
    private val speed = VelocityTracker.obtain()
    private var startX = 0f; private var startY = 0f
    private var isSwiping = false
    private var neighbour = -1

    fun show(target: Int) {
        if (target == index) return
        animateEnd()
        val old = pages.getOrNull(index)
        attach(target); pages[target].view.translationX = 0f
        old?.let { removeView(it.view); it.hide() }
        index = target; onTurn(target); pages[target].refresh()
    }
    private fun attach(target: Int) { val view = pages[target].view; if (view.parent == null) addView(view, FILL, FILL) }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { animateEnd(); startX = event.x; startY = event.y; isSwiping = false; speed.clear() }
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1 && abs(event.x - startX) > slop && abs(event.x - startX) > 1.5f * abs(event.y - startY)) { isSwiping = true; startX = event.x; return true }
        }
        return false
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        speed.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (!isSwiping && abs(event.x - startX) > slop) { isSwiping = true; startX = event.x }
                if (isSwiping) drag(event.x - startX)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (isSwiping) {
                speed.computeCurrentVelocity(1000)
                val moved = event.x - startX; val flick = speed.xVelocity
                val isFar = abs(moved) > width * SHARE || abs(flick) > FLICK * resources.displayMetrics.density && flick * moved > 0
                settle(event.actionMasked == MotionEvent.ACTION_UP && isFar && neighbour >= 0)
                isSwiping = false
            }
        }
        return true
    }
    private fun drag(offset: Float) {
        val wanted = if (offset < 0) index + 1 else index - 1
        if (wanted != neighbour) { dropNeighbour(); if (wanted in pages.indices) { attach(wanted); pages[wanted].refresh(); neighbour = wanted } }
        val shift = if (neighbour < 0) offset / 4 else offset // a little give at the first and last screen
        pages[index].view.translationX = shift
        if (neighbour >= 0) pages[neighbour].view.translationX = shift + if (neighbour > index) width + gap else -width - gap
    }
    private fun settle(isTurning: Boolean) {
        val old = pages[index].view; val next = pages.getOrNull(neighbour)?.view
        val side = if (neighbour > index) 1 else -1
        val end = Runnable { if (isTurning) show(neighbour.also { neighbour = -1 }) else { old.translationX = 0f; dropNeighbour() } }
        ending = end
        if (isQuick) return animateEnd()
        next?.animate()?.translationX(if (isTurning) 0f else side * (width + gap).toFloat())?.setDuration(TIME)
        old.animate().translationX(if (isTurning) -side * (width + gap).toFloat() else 0f).setDuration(TIME).withEndAction { if (ending === end) animateEnd() }
    }
    private var ending: Runnable? = null
    private fun animateEnd() {
        val end = ending ?: return
        ending = null
        pages.getOrNull(neighbour)?.view?.animate()?.cancel(); pages[index].view.animate().cancel()
        end.run()
    }
    private fun dropNeighbour() { if (neighbour >= 0) { pages[neighbour].view.translationX = 0f; removeView(pages[neighbour].view) }; neighbour = -1 }

    companion object { private const val SHARE = 0.16f; private const val FLICK = 450; private const val TIME = 180L }
}
