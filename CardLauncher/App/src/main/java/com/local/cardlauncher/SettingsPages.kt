package com.local.cardlauncher

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Settings, phone status and the small pick lists. */
class SettingsPages(private val home: HomeActivity, private val kit: Kit) {
    private val look = kit.look
    private val store = home.store
    private lateinit var body: LinearLayout

    fun build(kind: String): View {
        val page = kit.column()
        val (title, note) = when (kind) {
            "settings" -> "Settings" to ""
            "status" -> "Phone status" to ""
            "quick" -> "Quick buttons" to "${store.quick.size} of ${Store.MAX_QUICK}"
            "dial" -> "Quick dial" to "${store.dial.size} of ${Store.MAX_DIAL}"
            "extra" -> "Info in the steps row" to ""
            else -> "Permissions" to ""
        }
        page.addView(home.head(kit, title, note) {}, kit.size(FILL, 56))
        body = kit.column()
        kit.pad(body, 12, 4, 12, 12)
        page.addView(ScrollView(home).apply { isVerticalScrollBarEnabled = false; addView(body) }, kit.size(FILL, 0, 1f))
        when (kind) {
            "settings" -> settings()
            "status" -> status()
            "quick" -> quick()
            "dial" -> dial()
            "extra" -> extra()
            else -> permissions()
        }
        return page
    }

    private fun section(title: String) = body.addView(kit.text(title, 18f, face = look.narrowBold).apply { kit.pad(this, 4, 12, 4, 8) })
    private fun card(): LinearLayout = kit.column().apply { background = kit.shape(look.card); clipToOutline = true; body.addView(this, kit.size(FILL, WRAP)) }
    private fun ViewGroup.line(view: View, height: Int = WRAP) { if (childCount > 0) addView(kit.divider(false)); addView(view, kit.size(FILL, height)) }

    private fun reading(title: String, note: String, value: String, isPicked: Boolean? = null, glyph: String? = null, isLocked: Boolean = false, action: (() -> Unit)? = null) = kit.row().apply {
        kit.pad(this, 16, 0, 16, 0)
        if (glyph != null) addView(kit.glyph(glyph, 24), kit.size(24, 24).apply { marginEnd = look.px(14) })
        val names = kit.column()
        names.addView(kit.text(title, 18f, face = look.narrowBold))
        if (note.isNotEmpty()) names.addView(kit.small(note).apply { maxLines = 2 })
        addView(names, kit.size(0, WRAP, 1f))
        if (value.isNotEmpty()) addView(kit.text(value, 20f, face = look.narrowBold), kit.size(WRAP, WRAP).apply { marginStart = look.px(14) })
        if (isPicked != null) addView(TextView(home).apply {
            text = if (isPicked) "✓" else ""; gravity = Gravity.CENTER; setTextColor(look.onAccent); textSize = 13f; includeFontPadding = false
            background = kit.shape(if (isPicked) look.accent else Color.TRANSPARENT, 7f, look.accent)
        }, kit.size(26, 26).apply { marginStart = look.px(14) })
        if (isLocked) alpha = .4f
        if (action != null && !isLocked) kit.pressable(this, null) { action() }
        minimumHeight = look.px(62)
    }
    private fun link(title: String, action: () -> Unit) = kit.text(title, 17f).apply { gravity = Gravity.CENTER_VERTICAL; kit.pad(this, 16, 0, 16, 0); kit.pressable(this, null) { action() } }

    private fun choices(title: String, options: List<Pair<String, String>>, chosen: String, onPick: (String) -> Unit) = kit.column().apply {
        kit.pad(this, 16, 12, 16, 14)
        addView(kit.text(title, 17f))
        var row = kit.row()
        var used = 0f
        val space = 424 - 24 - 32
        options.forEach { (value, label) ->
            val isOn = value == chosen
            val button = kit.text(label, 15f, if (isOn) look.onAccent else look.ink).apply { gravity = Gravity.CENTER; kit.pad(this, 16, 0, 16, 0) }
            val width = button.paint.measureText(label) / look.px(1f) + 40
            if (used == 0f || used + width > space) { row = kit.row(); used = 0f; addView(row, kit.size(FILL, 44).apply { topMargin = look.px(8) }) }
            kit.pressable(button, kit.shape(if (isOn) look.accent else look.page)) { onPick(value) }
            row.addView(button, kit.size(WRAP, FILL).apply { if (used > 0) marginStart = look.px(8) })
            used += width
        }
    }

    private fun settings() {
        section("Order of Home cards")
        val order = card()
        val cards = store.cards
        cards.forEachIndexed { index, card ->
            order.line(kit.row().apply {
                kit.pad(this, 16, 0, 8, 0)
                addView(kit.text(Store.CARD_NAMES.getValue(card), 17f), kit.size(0, WRAP, 1f))
                for (step in listOf(-1, 1)) {
                    val arrow = kit.glyph(if (step < 0) "Ui Up" else "Ui Down", 26)
                    arrow.contentDescription = "Move ${Store.CARD_NAMES[card]} ${if (step < 0) "up" else "down"}"
                    if (index + step in cards.indices) kit.pressable(arrow, null) {
                        store.cards = cards.toMutableList().apply { removeAt(index); add(index + step, card) }
                        home.rebuild()
                    } else arrow.alpha = .25f
                    addView(arrow, kit.size(48, 48))
                }
            }, 56)
        }
        section("Look")
        val looks = card()
        looks.line(choices("Theme", listOf("light" to "E-ink", "warm" to "Warm", "dark" to "Dark", "color" to "Colour", "colorDark" to "Colour dark"), store.paper) { store.paper = it; home.rebuild() })
        looks.line(choices("Text size", listOf("regular" to "Normal", "large" to "Large"), store.size) { store.size = it; home.rebuild() })
        looks.line(choices("Letters", listOf("narrow" to "Condensed", "normal" to "Wide"), store.width) { store.width = it; home.rebuild() })
        looks.line(choices("App icons", listOf("original" to "Original", "color" to "Drawn, colour", "ink" to "Drawn, ink"), store.icons) { if (it == "original") AppIcons.renew(home); store.icons = it; home.rebuild() })
        looks.line(choices("All apps page", listOf("list" to "List", "grid" to "Icon grid"), store.allApps) { store.allApps = it; home.rebuild() })
        section("Apps and phone")
        val more = card()
        more.line(choices("Target steps for a day", listOf("5000", "8000", "10000", "12000").map { it to HomePage.count(it.toLong()) }, store.goal) { store.goal = it; home.rebuild() })
        more.line(choices("Home and Work open in", listOf("Maps" to "Maps", "RouteFinderX" to "RouteFinderX"), store.routeApp) { store.routeApp = it; home.rebuild() })
        more.line(link("Edit quick dial") { home.show("dial") }, 56)
        more.line(link("Info in the steps row") { home.show("extra") }, 56)
        more.line(link("Edit favourites") { home.show("favs") }, 56)
        more.line(link("Edit quick buttons") { home.show("quick") }, 56)
        more.line(link("Permissions") { home.show("permissions") }, 56)
        more.line(link("Phone settings") { home.openSettings() }, 56)
        more.line(link("Choose default launcher") { home.chooseLauncher() }, 56)
        body.addView(kit.small("Weather by Open-Meteo.com").apply { kit.pad(this, 4, 12, 4, 0) })
    }

    private fun status() {
        val data = home.data
        val list = card()
        val readings = listOf(
            Triple("Battery", "${data.batteryHeat}, ${data.batteryTime}", "${data.batteryPercent}%"),
            Triple("RAM", "of ${data.ramTotal}", data.ramUsed), Triple("Storage", "of ${data.storageTotal}", data.storageUsed),
            Triple("CPU", "Fastest core, of ${data.cpuTop}", data.cpuSpeed),
            Triple("Internet", "Download right now, on ${data.networkName}", "${data.internet.value} ${data.internet.unit}"),
            Triple("Calling", "Network used for calls", data.calling.value),
            Triple("Signal", "Green from -90, red below -105", "${data.signal.value} ${data.signal.unit}"),
            Triple("SNR", "Green from 13, red below 3", "${data.signalToNoise.value} ${data.signalToNoise.unit}"),
            Triple("Data today", "Mobile data, counted by this launcher", data.dataToday),
            Triple("Steps", "of ${HomePage.count(store.goal.toLong())}", if (data.canCountSteps) HomePage.count(data.steps) else "–"),
            Triple("Walked", "Estimated from steps", if (data.canCountSteps) data.distance else "–"),
            Triple("Weather", data.weather("sky"), data.weather("heat")), Triple("AQI", "US scale, for your area", data.weather("air")),
            Triple("Humidity", "Outside", data.weather("damp")), Triple("Rain", "Chance today", data.weather("rain")), Triple("Sunset", "At your location", data.weather("sunset")),
        )
        readings.forEach { (name, note, value) -> list.line(reading(name, note, value)) }
    }

    private fun quick() {
        val list = card()
        val chosen = store.quick
        Store.QUICK_NAMES.forEach { name ->
            val isOn = name in chosen
            val note = when (name) { "Torch" -> "Works right away"; "Rotate", "Silent" -> "Works right away, after one permission"; "Scan QR" -> "Opens Google Lens"; "Hotspot" -> "Opens the phone's own screen"; else -> "Slides down the phone's quick panel" }
            list.line(reading(name, note, "", isOn, name, if (isOn) chosen.size <= 1 else chosen.size >= Store.MAX_QUICK) {
                store.quick = Store.QUICK_NAMES.filter { if (it == name) !isOn else it in chosen }
                home.rebuild()
            })
        }
    }

    private fun dial() {
        val people = store.dial
        val list = card()
        people.forEachIndexed { index, (name, number) ->
            list.line(reading(name, number, "Remove") { store.dial = people.filterIndexed { place, _ -> place != index }; home.rebuild() })
        }
        if (people.size < Store.MAX_DIAL) list.line(link("Add a contact") { home.pickContact() }, 62)
    }

    private fun extra() {
        val list = card()
        Store.EXTRAS.forEach { (name, note) ->
            list.line(reading(name, note, "", store.extra == name) { store.extra = name; if (name == "Next meeting") home.askCalendar(); home.rebuild() })
        }
    }

    private fun permissions() {
        val list = card()
        home.permissions().forEach { item -> list.line(reading(item.name, item.reason, if (item.isAllowed) "On" else "Allow", action = item.ask)) }
        body.addView(kit.small("Each one is optional. What it reads stays on this phone, except the weather: your position goes to Open-Meteo rounded to about 11 km, and to the phone's own map service to find the place name.").apply { maxLines = 6; kit.pad(this, 4, 12, 4, 0) })
    }
}
