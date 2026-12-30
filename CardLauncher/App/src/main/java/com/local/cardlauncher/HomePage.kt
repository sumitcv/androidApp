package com.local.cardlauncher

import android.annotation.SuppressLint
import android.graphics.drawable.Drawable
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Date
import java.util.Locale

/** The first page. Built once per look; after that only texts that really changed are touched. */
class HomePage(private val home: HomeActivity, private val kit: Kit) {
    private val look = kit.look
    private val store = home.store
    private val data = home.data
    val view: LinearLayout = kit.column()

    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var placeName: TextView
    private lateinit var placeDetail: TextView
    private val battery = kit.text("", 42f, if (look.isColour) look.good else look.ink, face = look.narrowBold)
    private val batteryTime = kit.text("", 16f, face = look.narrowBold)
    private val batteryHeat = kit.small("")
    private val ram = kit.text("", 19f, face = look.narrowBold)
    private val storage = kit.text("", 19f, face = look.narrowBold)
    private val cpu = kit.text("", 19f, face = look.narrowBold)
    private val talkDetails = ArrayList<Pair<TextView, () -> String>>()
    private val weatherShape = TopicShape(look)
    private val weather = Cells("Weather", listOf("AQI", "Outside", "Rain", "Humidity"), 23f)
    private val networkShape = TopicShape(look)
    private val network = Cells("Network", listOf("Internet", "Calling", "Signal", "SNR"), 21f)
    private val stepShape = TopicShape(look)
    private val stepRow = kit.row()
    private val stepValue = kit.text("", 21f, face = look.narrowBold)
    private val stepUnit = kit.small("steps")
    private val stepTrack = TrackView(home, look)
    private val stepGoal = kit.small("")
    private val stepLeft = kit.small("")
    private val stepKm = kit.text("", 17f, face = look.narrowBold)
    private val stepBars = kit.column()
    private val quickRow = kit.row()
    private val quickButtons = LinkedHashMap<String, QuickButton>()
    private val icons = GridLayout(home).apply { columnCount = 4 }

    /** One card line: a title and four values. */
    private inner class Cells(title: String, names: List<String>, valueSize: Float) {
        val row = kit.row()
        val detail = kit.small("")
        val values = names.map { kit.text("", valueSize, face = look.narrowBold) }
        val units = names.map { kit.text("", 12f, face = look.narrowBold) }
        init {
            val lead = kit.column(Gravity.CENTER_VERTICAL)
            kit.pad(lead, 10, 0, 0, 0)
            lead.addView(kit.text(title, 19f, face = look.narrowBold))
            lead.addView(detail)
            row.addView(lead, kit.size(86, FILL))
            names.forEachIndexed { index, name ->
                row.addView(kit.divider(true).apply { (layoutParams as LinearLayout.LayoutParams).setMargins(0, look.px(5), 0, look.px(5)) })
                val cell = kit.column(Gravity.CENTER_VERTICAL)
                kit.pad(cell, 10, 0, 0, 0)
                val line = LinearLayout(home).apply { addView(values[index]); addView(units[index].apply { setPadding(look.px(1), 0, 0, 0) }) }
                cell.addView(line)
                cell.addView(kit.small(name))
                row.addView(cell, LinearLayout.LayoutParams(0, FILL, 1f))
            }
        }
    }

    @SuppressLint("ViewConstructor")
    private inner class QuickButton(val name: String, private val hue: Int) : LinearLayout(home) {
        private val glyph = kit.glyph(name, 24)
        private val label = kit.text(SHORT_QUICK[name] ?: name, if (store.quick.size > 6) 11f else 12f, face = look.narrow)
        private var state: Boolean? = null
        init {
            orientation = VERTICAL; gravity = Gravity.CENTER
            addView(glyph, kit.size(24, 24))
            addView(label, LayoutParams(WRAP, WRAP).apply { topMargin = look.px(2) })
        }
        fun show(isOn: Boolean) {
            if (isOn == state) return
            state = isOn
            val front = if (!isOn) look.ink else if (look.isColour) -1 else look.card
            kit.pressable(this, if (isOn) kit.shape(look.solid(look.hue(hue)), 9f) else null, 9f) { home.quick.press(name) }
            setOnLongClickListener { home.show("quick"); true }
            glyph.color = if (isOn || !look.isColour) front else look.hue(hue)
            glyph.invalidate()
            label.setTextColor(front)
            contentDescription = "$name, ${if (isOn) "on" else "off"}"
        }
    }

    init {
        view.addView(timeRow(), kit.size(FILL, 36))
        store.cards.forEach { name ->
            val (card, height) = when (name) {
                "place" -> placeCard() to 56
                "phone" -> phoneCard() to 204
                "weather" -> topic(weather.row, weatherShape, "Weather") { if (data.canLocate) home.show("status") else home.askLocation() } to 54
                "network" -> topic(network.row, networkShape, "Network") { home.show("status") } to 58
                "steps" -> stepCard() to 42
                "quick" -> quickCard() to 56
                else -> favCard() to WRAP
            }
            // Spare height (or a shortage) is shared, so no single card swells when the navigation bar goes away.
            val share = when (name) { "phone" -> 3f; "favs" -> 0f; "weather", "network" -> 1.5f; else -> if (height == WRAP) 0f else 1f }
            view.addView(card, kit.size(FILL, height, share).apply { topMargin = look.px(GAP) })
        }
        showFavs()
        showTime()
        refresh()
    }

    private fun timeRow() = kit.row().apply {
        kit.pad(this, 6, 0, 0, 0)
        clock = kit.text("", 36f, face = look.narrowBold)
        date = kit.text("", look.mid, face = look.medium).apply { gravity = Gravity.END }
        addView(clock)
        addView(date, kit.size(0, WRAP, 1f))
        val gear = kit.glyph("Ui Gear", 26)
        gear.contentDescription = "Launcher settings"
        kit.pressable(gear, null, 18f) { home.show("settings") }
        addView(gear, kit.size(48, FILL))
    }

    private fun placeCard() = kit.row().apply {
        background = kit.shape(look.wash(look.hue(1)))
        clipToOutline = true
        val tint = if (look.isColour) look.hue(1) else look.ink
        val main = kit.row()
        kit.pad(main, 12, 0, 6, 0)
        main.addView(kit.glyph("Ui Here", 26, tint, isFilled = true), kit.size(26, 26))
        val names = kit.column()
        placeName = kit.text("", 25f, face = look.narrowBold)
        placeDetail = kit.small("")
        names.addView(placeName)
        names.addView(placeDetail)
        main.addView(names, kit.size(0, WRAP, 1f).apply { marginStart = look.px(9) })
        kit.pressable(main, null) { if (data.canLocate) home.openMap() else home.askLocation() }
        addView(main, kit.size(0, FILL, 1f))
        for (route in listOf("Home", "Work")) {
            addView(kit.divider(true))
            val button = kit.text(route, look.mid, tint, look.medium).apply { gravity = Gravity.CENTER }
            kit.pressable(button, null) { home.openRoute(route) }
            addView(button, kit.size(61, FILL))
        }
        addView(kit.divider(true))
        val find = kit.column(Gravity.CENTER)
        find.addView(kit.glyph("Ui Search", 24, tint, 2.4f), kit.size(24, 24))
        find.addView(kit.text("Search", 13f, tint, look.medium), LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = look.px(2) })
        find.contentDescription = "Search on the map"
        kit.pressable(find, null) { home.searchMap() }
        addView(find, kit.size(61, FILL))
    }

    private fun phoneCard() = kit.row().apply {
        val gauge = kit.column()
        val words = kit.column(Gravity.CENTER)
        words.addView(battery, LinearLayout.LayoutParams(WRAP, WRAP))
        words.addView(batteryTime, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = look.px(2) })
        words.addView(batteryHeat, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = look.px(4) })
        gauge.addView(words, kit.size(FILL, 0, 1f))
        for ((name, value) in listOf("RAM" to ram, "Storage" to storage, "CPU" to cpu)) {
            gauge.addView(kit.divider(false))
            val line = kit.row()
            kit.pad(line, 14, 0, 14, 0)
            line.addView(kit.small(name), kit.size(0, WRAP, 1f))
            line.addView(value)
            gauge.addView(line, kit.size(FILL, 31))
        }
        gauge.contentDescription = "Phone status"
        kit.pressable(gauge, kit.shape(look.wash(look.good))) { home.show("status") }
        addView(gauge, kit.size(168, FILL))

        val stack = kit.column()
        talkCard(stack, "Phone", "com.google.android.dialer", 2, look.poor, true) {
            if (!NoticeService.isConnected) "" else if (NoticeService.missedCalls > 0) "${NoticeService.missedCalls} missed" else "No missed"
        }
        talkCard(stack, "Messages", "com.google.android.apps.messaging", 1, look.hue(1)) { waiting("com.google.android.apps.messaging") }
        talkCard(stack, "WhatsApp", "com.whatsapp", 2, look.hue(2)) { waiting(*WHATSAPP) }
        stack.addView(dialCard(), kit.size(FILL, 0, 1f).apply { topMargin = look.px(GAP - 1) })
        addView(stack, kit.size(0, FILL, 1f).apply { marginStart = look.px(GAP) })
    }

    private fun waiting(vararg ids: String): String {
        if (!NoticeService.isConnected) return ""
        val count = ids.sumOf(::countOf)
        return if (count > 0) "$count new" else "None new"
    }

    private fun countOf(id: String) = home.apps.find(id)?.let(NoticeService::countFor) ?: 0

    /** One card for both WhatsApps: opens the one with something new, else the normal one. */
    private fun openTalk(id: String, name: String) {
        val target = if (id in WHATSAPP) WHATSAPP.firstOrNull { countOf(it) > 0 } ?: id else id
        home.openPackage(target, name)
    }

    private fun talkCard(stack: ViewGroup, name: String, id: String, hue: Int, tint: Int, isPhone: Boolean = false, detail: () -> String) {
        val line = kit.row()
        kit.pad(line, 14, 0, 14, 0)
        line.addView(kit.text(name, 20f, face = look.narrowBold), kit.size(0, WRAP, 1f))
        val small = kit.text("", look.small, if (look.isColour) tint else look.soft, if (look.isColour) look.medium else look.plain)
        talkDetails += small to detail
        line.addView(small)
        val side = if (look.hasTiles) 32 else 25
        line.addView(IconView(home, look, name, hue, look.px(side.toFloat())), kit.size(side, side).apply { marginStart = look.px(12) })
        kit.pressable(line, kit.shape(look.wash(look.hue(hue)))) { if (isPhone) home.openPhone() else openTalk(id, name) }
        line.setOnLongClickListener { home.apps.find(id)?.let(home::openMenu); true }
        stack.addView(line, kit.size(FILL, 0, 1f).apply { if (stack.childCount > 0) topMargin = look.px(GAP - 1) })
    }

    private fun dialCard() = kit.row().apply {
        background = kit.shape(look.wash(look.hue(4)))
        clipToOutline = true
        val saved = store.dial
        for (index in 0 until Store.MAX_DIAL) {
            if (index > 0) addView(kit.divider(true))
            val person = saved.getOrNull(index)
            val button = kit.column(Gravity.CENTER)
            kit.pad(button, 4, 0, 4, 0)
            button.addView(kit.text(person?.first ?: "Add", 17f, if (look.isColour) look.hue(4) else look.ink, look.narrowBold), LinearLayout.LayoutParams(WRAP, WRAP))
            button.addView(kit.small(if (person == null) "Contact" else "Call"), LinearLayout.LayoutParams(WRAP, WRAP))
            kit.pressable(button, null) { if (person == null) home.pickContact() else home.call(person.second) }
            button.setOnLongClickListener { home.show("dial"); true }
            addView(button, kit.size(0, FILL, 1f))
        }
    }

    private fun topic(content: View, shape: Drawable, name: String, action: () -> Unit) = content.apply {
        kit.pressable(this, shape, action = action)
        setPadding(look.px(7), 0, 0, 0)
        contentDescription = name
    }

    private fun stepCard(): View {
        topic(stepRow, stepShape, "Steps") { if (store.extra == "Steps" && !data.canCountSteps) home.askSteps() else home.show("status") }
        stepRow.setPadding(look.px(17), 0, look.px(14), 0)
        stepRow.setOnLongClickListener { home.show("extra"); true }
        val words = kit.row()
        words.addView(stepGoal, kit.size(0, WRAP, 1f))
        words.addView(stepLeft)
        stepBars.addView(stepTrack, kit.size(FILL, 6))
        stepBars.addView(words, kit.size(FILL, WRAP).apply { topMargin = look.px(2) })
        stepRow.addView(stepValue)
        stepRow.addView(stepUnit, kit.size(WRAP, WRAP).apply { marginStart = look.px(6) })
        stepRow.addView(stepBars, kit.size(0, WRAP, 1f).apply { marginStart = look.px(12) })
        stepRow.addView(stepKm, kit.size(WRAP, WRAP).apply { marginStart = look.px(12) })
        return stepRow
    }

    private fun quickCard() = quickRow.apply {
        background = kit.shape(look.card)
        kit.pad(this, 3, 3, 3, 3)
        store.quick.forEachIndexed { index, name ->
            val button = QuickButton(name, QUICK_HUES[index % QUICK_HUES.size])
            quickButtons[name] = button
            addView(button, kit.size(0, FILL, 1f).apply { if (index > 0) marginStart = look.px(2) })
        }
    }

    private fun favCard() = kit.column().apply {
        background = kit.shape(look.card)
        val head = kit.row()
        kit.pad(head, 14, 0, 6, 0)
        val search = kit.row()
        search.addView(kit.row().apply {
            background = kit.shape(look.page, 15f)
            kit.pad(this, 11, 0, 11, 0)
            addView(kit.glyph("Ui Search", 17, look.soft, 2.2f), kit.size(17, 17))
            addView(kit.text("Search apps", 14f, look.soft), kit.size(WRAP, WRAP).apply { marginStart = look.px(8) })
        }, kit.size(FILL, 30))
        search.contentDescription = "Search apps"
        search.setOnClickListener { home.show("search") }
        head.addView(search, kit.size(0, FILL, 1f))
        val edit = kit.text("Edit", 14f, look.accent, look.medium).apply { gravity = Gravity.CENTER; contentDescription = "Edit favourites" }
        kit.pressable(edit, null) { home.show("favs") }
        head.addView(edit, kit.size(48, FILL))
        addView(head, kit.size(FILL, 44))
        kit.pad(icons, 4, 0, 4, 5)
        addView(icons, kit.size(FILL, WRAP))
    }

    fun showFavs() {
        icons.removeAllViews()
        home.apps.favs.forEach { app ->
            val cell = AppCell(home, look, if (look.hasBigIcons) 34f else 30f, look.small + 1, 3f)
            cell.app = app
            home.bind(cell)
            icons.addView(cell, GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply { width = 0; height = look.px(61) })
        }
        // Empty places keep a short row from stretching.
        repeat((4 - icons.childCount % 4) % 4) { icons.addView(View(home), GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply { width = 0; height = 1 }) }
    }

    fun showTime() {
        val now = Date()
        put(clock, DateFormat.format(if (DateFormat.is24HourFormat(home)) "H:mm" else "h:mm", now).toString())
        put(date, DateFormat.format("EEEE, d MMMM", now).toString())
    }

    private fun put(view: TextView, value: String) { if (view.text.toString() != value) view.text = value }
    private fun put(view: TextView, value: String, color: Int) { put(view, value); if (view.currentTextColor != color) view.setTextColor(color) }

    fun refresh() {
        put(placeName, if (data.canLocate) data.placeName.ifEmpty { "Finding place" } else "Location")
        put(placeDetail, if (data.canLocate) data.placeDetail else "Tap to allow")
        put(battery, "${data.batteryPercent}%")
        put(batteryTime, data.batteryTime)
        put(batteryHeat, data.batteryHeat)
        put(ram, data.ramUsed); put(storage, data.storageUsed); put(cpu, data.cpuSpeed)
        refreshNotices()

        val air = data.airLevel
        val airColor = if (air < 0) look.soft else look.levelColor(air)
        weatherShape.set(airColor, look.wash(airColor))
        put(weather.detail, if (data.hasWeather) data.weather("sky") else if (data.canLocate) "Waiting" else "Tap to allow")
        put(weather.values[0], data.weather("air"), if (look.isColour) airColor else look.ink)
        listOf("heat" to look.poor, "rain" to look.hue(1), "damp" to look.hue(5)).forEachIndexed { index, (key, color) ->
            put(weather.values[index + 1], data.weather(key), if (look.isColour) color else look.ink)
        }

        val readings = listOf(data.internet, data.calling, data.signal, data.signalToNoise)
        val worst = readings.maxOf { it.level }
        val levelColor = if (worst < 0) look.soft else look.levelColor(worst)
        networkShape.set(levelColor, look.wash(levelColor))
        // The counter is mobile data only, so it is left out on Wi-Fi; Phone status always has it.
        put(network.detail, if (data.networkName == "Wi-Fi") "Wi-Fi" else "${data.networkName}, ${data.dataToday}")
        readings.forEachIndexed { index, reading ->
            val color = look.levelColor(reading.level)
            put(network.values[index], reading.value, color)
            put(network.units[index], reading.unit, color)
        }
        showSteps()
        quickButtons.forEach { (name, button) -> button.show(home.quick.isOn(name)) }
    }

    fun refreshNotices() = talkDetails.forEach { (view, detail) -> put(view, detail()) }
    fun refreshQuick() = quickButtons.forEach { (name, button) -> button.show(home.quick.isOn(name)) }

    private fun showSteps() {
        val isSteps = store.extra == "Steps"
        val goal = store.goal.toLong()
        val part = data.steps.toFloat() / goal
        val color = if (isSteps && data.canCountSteps) look.stepsColor(part) else look.soft
        stepShape.set(color, look.wash(color))
        val front = if (look.isColour && isSteps) color else look.ink
        stepBars.visibility = if (isSteps && data.canCountSteps) View.VISIBLE else View.GONE
        if (!isSteps) {
            val (value, note) = data.extra(store.extra)
            put(stepValue, value, front)
            put(stepUnit, "${store.extra}: $note")
            put(stepKm, "")
        } else if (!data.canCountSteps) {
            put(stepValue, "Steps", look.ink)
            put(stepUnit, "Tap to start counting")
            put(stepKm, "")
        } else {
            put(stepValue, count(data.steps), front)
            put(stepUnit, "steps")
            put(stepGoal, "Target ${count(goal)}")
            put(stepLeft, if (data.steps >= goal) "Done" else "${count(goal - data.steps)} to go")
            put(stepKm, data.distance, front)
            if (stepTrack.part != part.coerceAtMost(1f) || stepTrack.color != color) { stepTrack.part = part.coerceAtMost(1f); stepTrack.color = color; stepTrack.invalidate() }
        }
    }

    companion object {
        /** Space between cards; the user asked for an airy page. */
        const val GAP = 9
        private val WHATSAPP = arrayOf("com.whatsapp", "com.whatsapp.w4b")
        private val SHORT_QUICK = mapOf("Mobile data" to "Data", "Dark mode" to "Dark")
        private val QUICK_HUES = intArrayOf(3, 4, 1, 5, 6, 7, 2, 0)
        private val INDIA = Locale("en", "IN")
        fun count(value: Long): String = String.format(INDIA, "%,d", value)
    }
}
