package com.local.cardashboard

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.time.LocalDate
import java.time.LocalDateTime

class MapsPage(host: MainActivity) : Page(host) {
    private val map = MapPane(host, kit, host.tiles)
    private val notes = Array(4) { kit.text("", 17, look.muted, lines = 2) }
    private val placeCount = kit.text("", 17, look.muted)
    private val speed = kit.text("–", 60, look.domeInk, true)
    private val stone = with(kit) { column { gravity = Gravity.CENTER_HORIZONTAL; pad(this, 0, 28, 0, 0); put(speed, WRAP); put(text("km/h", 18, look.domeInk), WRAP) } }
    private var isOver: Boolean? = null
    private val bar = GuideBar(host); private var list: View? = null

    override fun build(): View = with(kit) {
        val search = field("", "कहाँ जाना है?").apply { imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI }
        fun go() { val query = search.text.toString().trim(); if (query.isEmpty()) host.say("Type where you want to go") else { host.hideKeyboard(); search.setText(""); host.search(query) } }
        search.setOnEditorActionListener { _, _, _ -> go(); true }
        fun line(name: String, icon: Int, note: TextView, more: Int = 0, action: () -> Unit) = press(row(if (isWide) 16 else 12) {
            if (isWide) pad(this, 14, 6) else pad(this, 10, 6, if (more == R.drawable.icon_edit) 0 else 10, 6); addView(icon(icon)); put(column(2) { put(text(name, 24)); put(note) }, 0, WRAP, 1f); if (more == R.drawable.icon_edit) put(roundButton(more, "Change $name", color = 0, ink = look.muted, size = 56, iconSize = 24) { host.editAnchor(if (name == "Home") 0 else 1) }, 56, 64) else if (more != 0) addView(icon(more, 24, look.muted))
        }, corner = 18, action = action)
        val items = listOf("Home" to R.drawable.icon_home, "Work" to R.drawable.icon_work, "Fuel pump" to R.drawable.icon_fuel, "Service" to R.drawable.icon_service).mapIndexed { index, (name, icon) ->
            val change = if (index < 2) R.drawable.icon_edit else 0
            line(name, icon, notes[index], change) { host.goTo(index) }
        }
        val saved = line("Saved places", R.drawable.icon_save_place, placeCount, R.drawable.icon_forward) { host.openPlaces() }
        val rule = View(host).apply { setBackgroundColor(look.line) }
        val searchRow = row(10) { put(search, 0, 64, 1f); put(roundButton(R.drawable.icon_search, "Search", color = look.ink, ink = look.page) { go() }, 64, 64) }
        val mapBox = FrameLayout(host).apply {
            card(this, look.land); place(map, FILL, FILL, Gravity.CENTER); place(host.mapTools(map), WRAP, WRAP, Gravity.TOP or Gravity.END, top = 16, right = 16)
            place(stone, 124, 132, Gravity.BOTTOM or Gravity.START, left = 16, bottom = 16)
            place(bar.top, if (isWide) 480 else FILL, WRAP, Gravity.TOP, 16, 16, 96, 0); place(bar.bottom, if (isWide) 420 else FILL, WRAP, Gravity.BOTTOM, 152, 0, 16, 16)
        }
        if (isWide) row(20) {
            put(card(column(14) { pad(this, 20, 20); put(searchRow); put(scroll(column(6) { val tall = if (isShort) 68 else 84; items.forEach { put(it, FILL, tall) }; put(rule, FILL, 2); put(saved, FILL, tall) }), FILL, 0, 1f) }).also { list = it }, 348, FILL)
            put(mapBox, 0, FILL, 1f)
        } else column(14) {
            put(mapBox, FILL, 0, 1f)
            put(card(column(10) { pad(this, 16, 16); put(searchRow); items.chunked(2).forEach { pair -> put(row(8) { pair.forEach { put(it, 0, 90, 1f) } }) }; put(rule, FILL, 2); put(saved, FILL, 80) }).also { list = it })
        }
    }
    override fun refresh() {
        host.moveMap(map); bar.refresh(); list?.showIf(!host.guide.isOn)
        listOf(Store.home, Store.work).forEachIndexed { index, anchor -> notes[index].show(anchor?.let { it.address.ifEmpty { host.getDistanceText(it.latitude, it.longitude) ?: "Saved spot" } } ?: "Tap to set") }
        notes[2].show("Nearest ones"); notes[3].show("Nearest ones")
        placeCount.show(if (Store.places.isEmpty()) "None yet" else "${formatNumber(Store.places.size.toDouble())} saved")
        val now = host.drive.speed; speed.show(now?.let { Math.round(it).toString() } ?: "–")
        val over = now != null && Math.round(now) > host.vehicle.limit
        if (over != isOver) { isOver = over
            stone.background = GradientDrawable().apply { setColor(if (over) look.danger else look.dome); val high = kit.px(62f); val low = kit.px(20f); cornerRadii = floatArrayOf(high, high, high, high, low, low, low, low); if (look.edge != 0) setStroke(kit.px(2), look.edge) }
            for (child in 0..1) (stone.getChildAt(child) as TextView).ink(if (over) WHITE else look.domeInk)
        }
    }
}

class MediaPage(host: MainActivity) : Page(host) {
    private val player = Player(host, true)
    private val watchNote = kit.text("", 18, look.muted)
    private var watch = listOf<View>()
    override fun build(): View = with(kit) {
        val isBike = host.vehicle.kind == Kind.Bike
        val listen = getListenTiles(host.vehicle.kind).map { host.tile(it) }
        watch = if (isBike) emptyList() else WATCH_TILES.map { host.tile(it) }
        val sources = column(12) {
            put(text("Listen", 24, isBold = true)); put(grid(3, listen), FILL, 0, 2f)
            if (!isBike) { put(row(12) { put(text("Watch", 24, isBold = true), 0, WRAP, 1f); put(watchNote, WRAP) }); put(grid(4, watch), FILL, 0, 1f) }
        }
        if (isWide) row(20) { put(player.view, 408, FILL); put(sources, 0, FILL, 1f) } else column(18) { put(player.view); put(sources, FILL, 0, 1f) }
    }
    override fun refresh() {
        player.refresh()
        val isDriving = (host.drive.speed ?: 0.0) > 5
        watchNote.show(if (isDriving) "Opens when the car is parked" else "")
        watch.forEach { if (it.isEnabled == isDriving) { it.isEnabled = !isDriving; it.alpha = if (isDriving) .45f else 1f } }
    }
}

class AppsPage(host: MainActivity) : Page(host) {
    override fun build(): View {
        val tiles = getAppTiles(host.vehicle.kind).map { host.tile(it) } + listOf(
            host.tile("Fuel log", R.drawable.icon_fuel, 0xFFA65A00.toInt()) { host.openTab(Tab.Fuel) }, host.tile("Settings", R.drawable.icon_sliders, 0xFF4F5B56.toInt()) { host.showControls() })
        return kit.grid(if (kit.isWide) 4 else 2, tiles, 18)
    }
}

class FuelPage(host: MainActivity) : Page(host) {
    private val frame = FrameLayout(host)
    private var time = ""; private var shown = STEP
    private var fields = mapOf<String, String>()
    override fun build(): View { fill(); return frame }

    private fun fill() {
        val vehicle = host.vehicle; val unit = if (vehicle.fuelType == "CNG") "kg" else "L"
        val summary = FuelSummary(vehicle.fuelLogs, vehicle.fuelType)
        frame.removeAllViews()
        with(kit) {
            val digits = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            val odometer = field(fields["odometer"].orEmpty(), summary.logs.firstOrNull()?.let { "Last ${formatNumber(it.odometer)}" } ?: "0", digits, 9)
            val quantity = field(fields["quantity"].orEmpty(), "0", digits, 7); val amount = field(fields["amount"].orEmpty(), "0", digits, 9)
            val pump = field(fields["pump"] ?: "", host.drive.addressText.ifEmpty { "Name of the pump" })
            fun keep() { fields = mapOf("odometer" to odometer.text.toString(), "quantity" to quantity.text.toString(), "amount" to amount.text.toString()) + if (pump.text.isEmpty()) emptyMap() else mapOf("pump" to pump.text.toString()) }
            var picked: TextView? = null
            picked = pickField(if (time.isEmpty()) "Now" else formatTime(time)) { pickTime { time = it; picked?.show(formatTime(it)) } }
            fun save() {
                val values = listOf(odometer, quantity, amount).map { it.text.toString().toDoubleOrNull() ?: 0.0 }
                val missing = values.indexOfFirst { it <= 0 }
                if (missing >= 0) { listOf(odometer, quantity, amount)[missing].requestFocus(); return host.say("Fill in odometer, quantity and amount") }
                if (vehicle.fuelLogs.any { it.type == vehicle.fuelType && it.odometer == values[0] }) { odometer.requestFocus(); return host.say("This odometer reading is already saved") }
                val log = FuelLog(vehicle.fuelType, values[0], values[1], values[2], pump.text.toString().trim().ifEmpty { host.drive.addressText.ifEmpty { "Pump not noted" } }, time.ifEmpty { getTimeNow() })
                vehicle.fuelLogs += log; Store.save(); fields = emptyMap(); time = ""; host.hideKeyboard(); fill()
                host.say("Fill-up saved for ${vehicle.name}", "Undo" to { vehicle.fuelLogs -= log; Store.save(); fill() })
            }
            val types = vehicle.kind.fuelTypes
            val form = column(12) {
                pad(this, 24, 18)
                put(segment(types, types.indexOf(vehicle.fuelType)) { keep(); vehicle.fuelType = types[it]; Store.save(); shown = STEP; fill() })
                put(labelled("Odometer, km", odometer))
                put(row(14) { put(labelled(if (unit == "kg") "Kilograms" else "Litres", quantity), 0, WRAP, 1f); put(labelled("Total paid, ₹", amount), 0, WRAP, 1f) })
                if (isWide && !isShort) { put(labelled("Pump", pump)); put(labelled("Date and time", picked)) }
                else put(row(14) { put(labelled("Pump", pump), 0, WRAP, 1f); put(labelled("Date and time", picked), 0, WRAP, 1f) })
                if (isWide) space(); put(button("Save fill-up", true) { save() }, FILL, 72)
            }
            val average = card(row(16) {
                pad(this, 26, 18)
                put(column(6) { put(text("Average, km/$unit", 18, look.muted), WRAP); put(text(summary.average?.let { String.format(java.util.Locale.ENGLISH, "%.1f", it) } ?: "–", if (isWide) 76 else 60, isBold = true), WRAP) }, WRAP)
                put(text(if (summary.average != null) "Over ${formatNumber(summary.distance)} km, filling the tank each time" else "Save two full-tank fill-ups to see your average", 18, look.muted, lines = 3).apply { gravity = Gravity.END }, 0, WRAP, 1f)
            })
            val logs = column {
                pad(this, 26, 6, 12, 6)
                if (summary.logs.isEmpty()) put(text("No ${vehicle.fuelType} fill-ups yet.", 20, look.muted).apply { pad(this, 0, 24) })
                summary.logs.take(shown).forEachIndexed { index, log ->
                    if (index > 0) put(View(host).apply { setBackgroundColor(look.line) }, FILL, 1)
                    put(row(12) {
                        pad(this, 0, 10)
                        put(column(3) {
                            put(text("₹${formatNumber(log.amount)} for ${formatNumber(log.quantity)} $unit", 23, isBold = true))
                            put(text("${formatNumber(log.odometer)} km, ${formatTime(log.time)}", 18, look.muted)); put(text(log.pump, 18, look.muted))
                        }, 0, WRAP, 1f)
                        put(roundButton(R.drawable.icon_trash, "Delete this fill-up", color = 0, ink = look.muted) {
                            val before = vehicle.fuelLogs; keep(); vehicle.fuelLogs -= log; Store.save(); fill()
                            host.say("Fill-up deleted", "Undo" to { vehicle.fuelLogs = before; Store.save(); fill() })
                        }, 64, 64)
                    })
                }
                if (summary.logs.size > shown) put(button("Show older") { keep(); shown += STEP; fill() })
            }
            if (isWide) frame.addView(row(20) {
                put(card(scroll(form)), 0, FILL, 1f); put(column(14) { put(average); put(card(scroll(logs)), FILL, 0, 1f) }, 0, FILL, 1f)
            }, FILL, FILL)
            else frame.addView(scroll(column(14) { put(card(form)); put(average); put(card(logs)) }), FILL, FILL)
        }
    }
    private fun pickTime(onPick: (String) -> Unit) {
        val start = if (time.isEmpty()) LocalDateTime.now() else LocalDateTime.parse(time)
        DatePickerDialog(host, host.dialogTheme, { _, year, month, day ->
            TimePickerDialog(host, host.dialogTheme, { _, hour, minute -> onPick(LocalDateTime.of(year, month + 1, day, hour, minute).toString()) }, start.hour, start.minute, false).show()
        }, start.year, start.monthValue - 1, start.dayOfMonth).apply { datePicker.maxDate = System.currentTimeMillis() }.show()
    }
    companion object { private const val STEP = 30 }
}

class AirPage(host: MainActivity) : Page(host) {
    override fun build(): View = with(kit) {
        fun reading(name: String, chip: String, unit: String) = card(column(8) {
            pad(this, 24, 20); put(row { put(text(name, 23, isBold = true), 0, WRAP, 1f); put(text(chip, 18, look.muted), WRAP) }); space()
            put(row(10) { put(text("–", 64, look.muted, true), WRAP); put(text(unit, 21, look.muted), WRAP) }); space()
        })
        val cards = listOf(reading("Air quality (AQI)", "PMS5003", ""), reading("Carbon monoxide", "MQ-9", "ppm"), reading("Smoke and other gases", "MQ-135", "times clean air"))
        val note = card(row(18) { pad(this, 24, 20); addView(icon(R.drawable.icon_bluetooth)); put(column(4) { put(text("Air sensor not connected", 23, isBold = true)); put(text("This page starts working once the ESP32 sensor box is ready and added to the app.", 18, look.muted, lines = 3)) }, 0, WRAP, 1f) })
        column(16) { put(grid(if (isWide) 3 else 1, cards, 16), FILL, 0, 1f); put(note) }
    }
}

class PapersPage(host: MainActivity) : Page(host) {
    private val frame = FrameLayout(host)
    private var day = LocalDate.MIN
    override fun build(): View { fill(); return frame }
    override fun refresh() { if (LocalDate.now() != day) fill() }
    fun fill() {
        day = LocalDate.now(); frame.removeAllViews()
        val vehicle = host.vehicle
        frame.addView(with(kit) {
            val cards = PaperKind.entries.map { kind ->
                val paper = vehicle.papers[kind]; val days = paper?.let { getDaysLeft(it.date, day) }
                val isPast = days != null && days < 0; val isSoon = days != null && !isPast && days <= Store.reminderDays
                val ink = if (isPast) WHITE else look.ink; val quiet = if (isPast) WHITE else look.muted
                val state = text(if (days == null) "No date" else if (isPast) (if (kind == PaperKind.Service) "Do it now" else "Renew now") else if (isSoon) "Soon" else "Fine", 20, if (isPast) 0xFF7A1510.toInt() else if (isSoon) WARNING_INK else look.ink, true).apply { pad(this, 18, 6); background = shape(if (isPast) WHITE else if (isSoon) WARNING else look.sunken, 20) }
                press(column {
                    pad(this, 24, if (isWide) 20 else 16)
                    put(row(14) { addView(icon(kind.icon, 28, ink)); put(text(kind.title, 24, ink, true), 0, WRAP, 1f); put(state, WRAP) }); space()
                    put(text(days?.let { describePaper(kind, it) } ?: "Not added", if (isWide) 44 else 36, ink, true)); space()
                    put(row(10) { put(text(paper?.let { listOf(formatDay(it.date), it.note).filter { part -> part.isNotEmpty() }.joinToString(", ") } ?: "Tap to add the date", 20, quiet), 0, WRAP, 1f); addView(icon(R.drawable.icon_edit, 28, ink)) })
                }, if (isPast) look.danger else look.surface, 24, look.edge) { host.showPaperForm(kind) }
            }
            val choices = listOf(15, 30)
            val reminder = segment(choices.map { "$it days" }, choices.indexOf(Store.reminderDays)) { Store.reminderDays = choices[it]; Store.save(); fill(); host.refreshAll() }
            val bar = card(row(16) { pad(this, 24, 14, 14, 14); put(text("Remind me before", 20), 0, WRAP, 1f); put(reminder, 250) })
            column(16) { put(grid(if (isWide) 2 else 1, cards, 16), FILL, 0, 1f); put(bar) }
        }, FILL, FILL)
    }
}

/** A full page over Maps. Rows are reused while scrolling, so thousands of places need no more memory than ten. */
class PlacesPage(private val host: MainActivity) {
    private val kit = host.kit; private val look = kit.palette
    private var filter = 0
    private val frame = FrameLayout(host)
    private val count = kit.text("", 18, look.muted)
    private val columns = if (kit.isWide) 2 else 1
    private val empty = kit.text("", 22, look.muted, lines = 3).apply { gravity = Gravity.CENTER; kit.pad(this, 20, 40) }
    private var shown = listOf<Place>()
    private val adapter = object : BaseAdapter() {
        override fun getCount() = (shown.size + columns - 1) / columns
        override fun getItem(position: Int) = position
        override fun getItemId(position: Int) = position.toLong()
        override fun isEnabled(position: Int) = false
        override fun getView(position: Int, old: View?, parent: ViewGroup): View {
            @Suppress("UNCHECKED_CAST") val line = old ?: with(kit) { row(16) { val cells = List(columns) { Cell() }; cells.forEach { put(it.view, 0, 104, 1f) }; tag = cells } }
            @Suppress("UNCHECKED_CAST") (line.tag as List<Cell>).forEachIndexed { index, cell -> cell.show(shown.getOrNull(position * columns + index)) }
            return line
        }
    }
    val view: View = with(kit) {
        val list = ListView(host).apply { divider = null; dividerHeight = px(12); adapter = this@PlacesPage.adapter; isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; itemsCanFocus = true; setSelector(android.R.color.transparent) }
        val title = row(16) { put(roundButton(R.drawable.icon_forward, "Back to Maps", edge = look.edge) { host.closePlaces() }.apply { rotation = 180f }, 64, 64); put(column(2) { put(text("Saved places", 30, isBold = true)); put(count) }, 0, WRAP, 1f); if (isWide) put(frame, 620) }
        column(16) { setBackgroundColor(look.page); isClickable = true; put(title); if (!isWide) put(frame); put(empty); put(list, FILL, 0, 1f) }
    }
    init { fill() }

    fun fill() {
        val kinds = PlaceKind.entries
        shown = if (filter == 0) Store.places else Store.places.filter { it.kind == kinds[filter - 1] }
        frame.removeAllViews(); frame.addView(kit.segment(listOf("All") + kinds.map { it.title }, filter, look.surface, textSize = if (kit.isWide) 20 else 18) { filter = it; fill() }, FILL, WRAP)
        count.show(if (filter == 0) "${formatNumber(shown.size.toDouble())} saved" else "${shown.size} of ${formatNumber(Store.places.size.toDouble())}")
        empty.showIf(shown.isEmpty()); empty.show(if (Store.places.isEmpty()) "No places yet. Tap the pin button at the top while you drive past one." else "Nothing saved as this kind yet.")
        adapter.notifyDataSetChanged()
    }
    private inner class Cell {
        private var place: Place? = null
        private val kind = kit.icon(R.drawable.icon_maps); private val name = kit.text("", 24, isBold = true); private val detail = kit.text("", 17, look.muted); private val time = kit.text("", 17, look.muted)
        val view: View = with(kit) { row(4) {
            background = shape(look.surface, 20, look.edge); pad(this, 4, 0, 8, 0)
            put(press(row(16) { pad(this, 18, 0, 8, 0); addView(kind); put(column(3) { put(name); put(detail); put(time) }, 0, WRAP, 1f); addView(icon(R.drawable.icon_bend, 24, look.route)); put(text("Go", 20, look.route, true), WRAP) }) { place?.let { host.guideTo(Spot(it.name.ifEmpty { it.area.ifEmpty { "Saved place" } }, it.area, it.latitude, it.longitude)) } }, 0, FILL, 1f)
            put(roundButton(R.drawable.icon_edit, "Edit place", color = 0, ink = look.muted) { place?.let { host.showPlaceForm(it) } }, 64, 64)
        } }
        fun show(next: Place?) {
            place = next; view.visibility = if (next == null) View.INVISIBLE else View.VISIBLE
            if (next == null) return
            kind.setImageResource(next.kind.icon); name.show(next.name.ifEmpty { "Name not added" })
            detail.show(listOf(next.note, next.area.ifEmpty { "Map spot saved" }).filter { it.isNotEmpty() }.joinToString(", ")); time.show(listOfNotNull(formatTime(next.savedAt), host.getDistanceText(next.latitude, next.longitude)).joinToString(", "))
        }
    }
}
