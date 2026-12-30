package com.local.cardlauncher

import android.annotation.SuppressLint
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** All apps, search, one category and the favourites picker: the same recycled list with different rows. */
@SuppressLint("ViewConstructor")
class ListPage(private val home: HomeActivity, private val kit: Kit, private val kind: String) {
    private class Row(val title: String? = null, val letter: String = "", val apps: List<App> = emptyList(), val isFirst: Boolean = false, val isLast: Boolean = false, val marks: Boolean = false)

    private val look = kit.look
    /** All apps can be one app per line; the other lists are always four across. */
    private val isLines = kind == "all" && home.store.allApps == "list"
    private val perRow = if (isLines) 1 else 4
    private val list = ListView(home)
    private var rows = emptyList<Row>()
    private var letters = emptyList<String>()
    private var query = ""
    private lateinit var info: TextView
    private var rail: View? = null
    private var railHolder: ViewGroup? = null
    var input: EditText? = null
        private set
    val view: View

    private val adapter = object : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (rows[position].title != null) 0 else 1
        override fun isEnabled(position: Int) = false
        override fun getView(position: Int, old: View?, parent: ViewGroup): View {
            val row = rows[position]
            if (row.title != null) return (old as TextView? ?: kit.text("", 18f, face = look.narrowBold).apply { maxLines = 3; kit.pad(this, 4, 12, 4, 8) }).apply { text = row.title }
            return (old as RowView? ?: RowView()).apply { show(row) }
        }
    }

    @SuppressLint("ViewConstructor")
    private inner class RowView : LinearLayout(home) {
        private val inside = kit.row(Gravity.TOP)
        private val letter = kit.text("", 26f, face = look.narrowBold).apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, look.px(if (isLines) 6 else 10), 0, 0) }
        private val cells = List(perRow) {
            if (isLines) AppCell(home, look, if (look.hasBigIcons) 32f else 26f, look.small + 3, 12f, isLine = true)
            else AppCell(home, look, if (look.hasBigIcons) 41f else 34f, look.small, 5f)
        }
        private val shape = kit.shape(look.card)
        init {
            inside.background = shape
            inside.addView(letter, kit.size(34, FILL))
            cells.forEach { home.bind(it, ::pick.takeIf { kind == "favs" }); inside.addView(it, kit.size(0, if (isLines) 44 else if (kind == "all") 72 else 80, 1f)) }
            addView(inside, LayoutParams(FILL, WRAP))
        }
        fun show(row: Row) {
            letter.visibility = if (kind == "all" && query.isEmpty()) VISIBLE else GONE
            letter.text = if (row.isFirst) row.letter else ""
            val corner = look.px(12f)
            val top = if (row.isFirst) corner else 0f
            val bottom = if (row.isLast) corner else 0f
            shape.cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
            setPadding(0, 0, 0, if (row.isLast) look.px(if (kind == "all") 6 else 8) else 0)
            cells.forEachIndexed { index, cell ->
                val app = row.apps.getOrNull(index)
                cell.app = app
                cell.count = if (app != null && kind != "favs") NoticeService.countFor(app) else 0
                cell.mark = if (app == null || kind != "favs") AppCell.Mark.NONE else if (row.marks) AppCell.Mark.REMOVE else if (home.apps.isFav(app)) AppCell.Mark.CHOSEN else AppCell.Mark.NONE
            }
        }
    }

    init {
        val column = kit.column()
        val (title, count) = when (kind) {
            "all" -> "All apps" to "${home.apps.all.size}"
            "search" -> "Search" to ""
            "favs" -> "Edit favourites" to ""
            else -> kind.substringAfter(':') to "${home.apps.inBox(kind.substringAfter(':')).size} apps"
        }
        val head = home.head(kit, title, count) { info = it }
        if (kind == "all") (head as LinearLayout).addView(viewButton(), kit.size(48, 48).apply { marginStart = look.px(6) })
        column.addView(head, kit.size(FILL, 56))
        list.adapter = adapter
        list.divider = null
        list.isVerticalScrollBarEnabled = false
        list.selector = android.graphics.drawable.ColorDrawable(0)
        list.clipToPadding = false
        kit.pad(list, 12, 4, 12, 12)
        val middle = kit.row()
        middle.addView(list, kit.size(0, FILL, 1f))
        railHolder = middle
        column.addView(middle, kit.size(FILL, 0, 1f))
        if (!kind.startsWith("box:")) column.addView(searchBar(), kit.size(FILL, 54).apply { setMargins(look.px(12), look.px(8), look.px(12), look.px(6)) })
        view = column
        refresh()
    }

    /** Shows the sign of the other view: tap it to go from list to icons and back. The choice is kept. */
    private fun viewButton() = kit.glyph(if (isLines) "Ui Grid" else "Ui List", 24, weight = 2.2f).apply {
        contentDescription = if (isLines) "Show as icons" else "Show as list"
        kit.pressable(this, null) { home.store.allApps = if (isLines) "grid" else "list"; home.show("all") }
    }

    private fun searchBar() = kit.row().apply {
        background = kit.shape(look.card)
        kit.pad(this, 16, 0, 16, 0)
        addView(kit.glyph("Ui Search", 22, look.ink, 2.2f), kit.size(22, 22))
        val field = EditText(home).apply {
            background = null
            hint = when (kind) { "search" -> "App or category name"; "favs" -> "Find an app to add"; else -> "Search apps" }
            typeface = look.plain
            setTextSize(TypedValue.COMPLEX_UNIT_PX, look.px(18f)); setTextColor(look.ink); setHintTextColor(look.soft)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setPadding(0, 0, 0, 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(text: Editable) { query = text.toString().trim(); refresh(); list.setSelection(0) }
            })
            setOnEditorActionListener { _, _, _ ->
                if (query.isNotEmpty() && kind != "favs") home.apps.search(query).firstOrNull()?.let { home.open(it, this) }
                true
            }
        }
        input = field
        addView(field, kit.size(0, FILL, 1f).apply { marginStart = look.px(12) })
    }

    private fun group(apps: List<App>, letter: String = "", marks: Boolean = false): List<Row> {
        val lines = apps.chunked(perRow)
        return lines.mapIndexed { index, line -> Row(null, letter, line, index == 0, index == lines.lastIndex, marks) }
    }

    fun refresh() {
        val apps = home.apps
        val missing = listOf(Row("No app matches this search. Try fewer letters."))
        rows = when {
            kind == "favs" -> {
                val isFull = apps.favs.size >= Store.MAX_FAVS
                info.text = "${apps.favs.size} of ${Store.MAX_FAVS}"
                val others = if (query.isEmpty()) apps.all.filter { !apps.isFav(it) } else apps.search(query)
                (if (query.isEmpty()) listOf(Row(if (apps.favs.isEmpty()) "No favourites yet" else "Tap to remove")) + group(apps.favs, marks = true) else emptyList()) +
                    Row(if (isFull) "Favourites are full. Remove one to add another." else "Tap to add") + if (others.isEmpty()) missing else group(others)
            }
            query.isNotEmpty() -> apps.search(query).let { if (it.isEmpty()) missing else group(it) }
            kind == "search" -> listOf(Row("Favourites")) + group(apps.favs)
            kind == "all" -> {
                val groups = apps.all.groupBy { it.letter }.toSortedMap()
                letters = groups.keys.toList()
                groups.flatMap { (letter, members) -> group(members, letter) }
            }
            else -> group(apps.inBox(kind.substringAfter(':')))
        }
        adapter.notifyDataSetChanged()
        if (kind == "all") showRail()
    }

    private fun showRail() {
        rail?.let { railHolder?.removeView(it) }
        rail = null
        kit.pad(list, 12, 4, if (query.isEmpty()) 2 else 12, 12)
        if (query.isNotEmpty() || letters.isEmpty()) return
        rail = RailView(home, look, letters) { index -> list.setSelection(rows.indexOfFirst { it.letter == letters[index] }) }
        railHolder?.addView(rail, kit.size(38, FILL))
    }

    private fun pick(app: App) { home.apps.toggleFav(app); home.homePage?.showFavs(); refresh() }
}
