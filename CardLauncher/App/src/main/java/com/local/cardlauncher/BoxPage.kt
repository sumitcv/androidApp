package com.local.cardlauncher

import android.view.Gravity
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout

/** Categories, A to Z. One is open at a time; the rest share the remaining height. */
class BoxPage(private val home: HomeActivity, private val kit: Kit) {
    private val look = kit.look
    val view: LinearLayout = kit.column()

    fun build() {
        view.removeAllViews()
        var isAfterOpen = true
        for ((box, hue) in Apps.BOXES) {
            val apps = home.apps.inBox(box)
            if (apps.isEmpty()) continue
            val isOpen = home.store.openBox == box
            if (isOpen) view.addView(open(box, hue, apps), kit.size(FILL, WRAP).apply { topMargin = look.px(4); bottomMargin = look.px(4) })
            else {
                if (!isAfterOpen) view.addView(kit.divider(false, look.line))
                view.addView(closed(box, hue, apps), kit.size(FILL, 0, 1f))
            }
            isAfterOpen = isOpen
        }
    }

    private fun title(row: LinearLayout, box: String, hue: Int, size: Float) {
        row.addView(kit.glyph("Box $box", 22, look.markColor(hue), 2.1f), kit.size(22, 22))
        row.addView(kit.text(box, size, face = look.narrowBold), kit.size(WRAP, WRAP).apply { marginStart = look.px(12) })
    }

    private fun closed(box: String, hue: Int, apps: List<App>): View = kit.row().apply {
        kit.pad(this, 10, 0, 10, 0)
        title(this, box, hue, 20f)
        val fresh = apps.sumOf(NoticeService::countFor)
        if (fresh > 0) addView(kit.text("$fresh", 11f, if (look.isDark) 0xFF0A0B0A.toInt() else -1, look.narrowBold).apply {
            gravity = Gravity.CENTER; background = kit.shape(look.poor, 9f); minWidth = look.px(17); kit.pad(this, 4, 0, 4, 0)
        }, kit.size(WRAP, 17).apply { marginStart = look.px(12) })
        addView(View(home), kit.size(0, 1, 1f))
        val side = if (look.hasTiles) 27 else 24
        apps.take(4).forEach { addView(IconView(home, look, it.glyph, it.hue, look.px(side.toFloat())), kit.size(side, side).apply { marginStart = look.px(if (look.hasTiles) 9 else 13) }) }
        addView(kit.text("${apps.size}", 14f, look.soft).apply { gravity = Gravity.END }, kit.size(34, WRAP))
        contentDescription = "$box, ${apps.size} apps"
        kit.pressable(this, null) { choose(box) }
    }

    private fun open(box: String, hue: Int, apps: List<App>): View = kit.column().apply {
        background = kit.shape(look.tile, 20f, look.accent)
        kit.pad(this, 6, 4, 6, 8)
        val head = kit.row()
        val name = kit.row()
        kit.pad(name, 8, 0, 8, 0)
        title(name, box, hue, 26f)
        name.contentDescription = "Close $box"
        kit.pressable(name, null) { choose("") }
        head.addView(name, kit.size(0, FILL, 1f))
        val more = kit.row()
        kit.pad(more, 10, 0, 10, 0)
        more.addView(kit.text(if (apps.size > OPEN_MAX) "All ${apps.size}" else "${apps.size}", 14f, if (apps.size > OPEN_MAX) look.accent else look.soft, look.medium))
        if (apps.size > OPEN_MAX) {
            more.addView(kit.glyph("Ui Next", 14, look.accent, 2.6f), kit.size(14, 14).apply { marginStart = look.px(3) })
            kit.pressable(more, null) { home.show("box:$box") }
        }
        head.addView(more, kit.size(WRAP, FILL))
        addView(head, kit.size(FILL, 46))
        val grid = GridLayout(home).apply { columnCount = 5 }
        val shown = apps.take(OPEN_MAX)
        shown.forEach { app ->
            val cell = AppCell(home, look, if (look.hasTiles) 41f else 33f, 13f, 4f, true)
            cell.app = app
            cell.count = NoticeService.countFor(app)
            home.bind(cell)
            grid.addView(cell, place(73))
        }
        repeat((5 - shown.size % 5) % 5) { grid.addView(View(home), place(1)) }
        addView(grid, kit.size(FILL, WRAP))
    }

    private fun place(height: Int) = GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply { width = 0; this.height = look.px(height) }

    private fun choose(box: String) { home.store.openBox = box; build() }

    private companion object { const val OPEN_MAX = 15 }
}
