package com.local.cardashboard

import android.app.DatePickerDialog
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.time.LocalDate

/* The small windows that open over a screen. Each call builds a fresh one; nothing stays in memory after closing. */

private fun MainActivity.sheet(title: String, width: Int = 620, build: LinearLayout.() -> Unit): Unit = openSheet(with(kit) {
    column(16) {
        pad(this, 28, 24)
        put(row(12) { put(text(title, 30, isBold = true, lines = 2), 0, WRAP, 1f); put(roundButton(R.drawable.icon_close, "Close", color = palette.sunken) { dismissSheet() }, 64, 64) })
        build()
    }
}, width)

fun MainActivity.showControls(): Unit = sheet("Sound and display") { with(kit) {
    fun slider(name: String, read: () -> Int, step: (Int) -> Unit) {
        val value = text("", 21).apply { gravity = Gravity.END }
        val bar = ProgressBar(this@showControls, null, android.R.attr.progressBarStyleHorizontal).apply { progressTintList = android.content.res.ColorStateList.valueOf(palette.ink); progressBackgroundTintList = android.content.res.ColorStateList.valueOf(palette.line); progressBackgroundTintMode = android.graphics.PorterDuff.Mode.SRC }
        fun update() { value.show("${read()}%"); bar.progress = read() }
        put(row(12) {
            put(text(name, 21), if (isWide) 110 else 96)
            put(roundButton(R.drawable.icon_minus, "$name down", color = palette.sunken) { step(-1); update() }, 64, 64); put(bar, 0, 20, 1f)
            put(roundButton(R.drawable.icon_plus, "$name up", color = palette.sunken) { step(1); update() }, 64, 64); put(value, 62)
        }); update()
    }
    slider("Volume", { song.volume }) { vehicle.isAutoVolume = false; Store.save(); song.stepVolume(it) }
    slider("Brightness", { brightness }) { brightness = (brightness + it * 10).coerceIn(10, 100) }
    put(switchRow("Louder as you drive faster", "", vehicle.isAutoVolume) { vehicle.isAutoVolume = it; Store.save(); applyAutoVolume(true); showControls() })
    put(row(12) { AUTO_LEVELS.forEach { (speed, volume) -> put(column(4) { pad(this, 14, 12); background = shape(palette.sunken, 18, if (vehicle.isAutoVolume) palette.route else 0, 3); put(text("From $speed km/h", 18)); put(text("$volume%", 26, isBold = true)) }, 0, WRAP, 1f) } })
} }

fun MainActivity.switchRow(title: String, note: String, isOn: Boolean, onChange: (Boolean) -> Unit): View = with(kit) {
    val knob = FrameLayout(this@switchRow).apply {
        background = shape(if (isOn) palette.route else palette.muted, 21)
        place(View(this@switchRow).apply { background = shape(palette.surface, 16) }, 32, 32, Gravity.CENTER_VERTICAL or if (isOn) Gravity.END else Gravity.START, 5, 5, 5, 5)
    }
    press(row(14) { minimumHeight = px(64); contentDescription = "$title, ${if (isOn) "on" else "off"}"; put(column(2) { put(text(title, 22)); if (note.isNotEmpty()) put(text(note, 17, palette.muted)) }, 0, WRAP, 1f); put(knob, 72, 42) }, corner = 12) { onChange(!isOn) }
}

fun MainActivity.showColours(): Unit = sheet("Colours", 760) { with(kit) {
    fun swatch(item: Palette): View {
        val isPicked = item.id == Store.palette
        return press(column(8) {
            pad(this, 10, 10)
            put(row(8) {
                put(column(7) { gravity = Gravity.CENTER_VERTICAL; pad(this, 8, 8); background = shape(item.surface, 12); put(View(this@showColours).apply { background = shape(item.ink, 4) }, FILL, 7); put(View(this@showColours).apply { background = shape(item.route, 4) }, 24, 7) }, 0, FILL, 1f)
                put(text("44", 20, item.domeInk, true).apply { gravity = Gravity.CENTER; val high = px(20f); val low = px(8f); background = GradientDrawable().apply { setColor(item.dome); cornerRadii = floatArrayOf(high, high, high, high, low, low, low, low) } }, 0, FILL, .9f)
            }, FILL, 58)
            put(text(item.name, 18, item.ink, true))
        }, item.page, 18, if (isPicked) palette.route else palette.line) { Store.palette = item.id; Store.save(); rebuild(); showColours() }.apply { isSelected = isPicked; if (isPicked) background = android.graphics.drawable.LayerDrawable(arrayOf(shape(item.page, 18, palette.route, 5))) }
    }
    listOf("Day" to false, "Night" to true).forEach { (name, isDark) ->
        put(text(name, 20, isBold = true)); put(grid(if (isWide) 5 else 3, PALETTES.filter { it.isDark == isDark }.map(::swatch), 12, 112))
    }
    put(switchRow("Blue light cut", "Warmer screen, works with every colour", Store.isWarm) { Store.isWarm = it; Store.save(); rebuild(); showColours() })
} }

fun MainActivity.showTyres(): Unit = sheet("Tyre pressure") { with(kit) {
    val isBike = vehicle.kind == Kind.Bike
    put(text("No tyre sensor is connected to this app yet, so no pressure is shown.", 20, palette.muted, lines = 3))
    put(row { gravity = Gravity.CENTER; put(icon(if (isBike) R.drawable.bike_side else R.drawable.car_top, 100, palette.muted), 200, 170) })
    put(text("Normal for ${vehicle.name}: " + if (isBike) "${vehicle.tyreTarget} psi front, ${vehicle.rearTarget} psi rear" else "${vehicle.tyreTarget} psi", 22, lines = 2))
    put(button("Open SensAiry app", true) { links.open(AppTile("SensAiry", 0, 0, word = "sensairy")) })
} }

fun MainActivity.showVehicles(): Unit = sheet("Your cars and bikes") { with(kit) {
    Store.vehicles.forEach { item ->
        val isCurrent = item === vehicle; val summary = FuelSummary(item.fuelLogs, item.fuelType)
        val details = listOfNotNull(item.fuelType, summary.logs.firstOrNull()?.let { "${formatNumber(it.odometer)} km" }, summary.average?.let { "${formatNumber(it)} km/${if (item.fuelType == "CNG") "kg" else "L"}" }).joinToString(", ")
        put(row(4) {
            background = shape(palette.sunken, 20, if (isCurrent) palette.route else palette.edge, 3); pad(this, 4, 4, 8, 4)
            put(press(row(16) {
                pad(this, 16, 0); addView(icon(if (item.kind == Kind.Bike) R.drawable.icon_bike else R.drawable.icon_car)); put(column(3) { put(text(item.name, 24, isBold = true)); put(text(details, 17, palette.muted)) }, 0, WRAP, 1f)
                if (isCurrent) put(text("In use", 18, palette.route), WRAP)
            }) { useVehicle(item); closeSheet(); say("${item.name} is in use") }, 0, 76, 1f)
            put(roundButton(R.drawable.icon_edit, "Edit ${item.name}", color = 0, ink = palette.muted) { showVehicleForm(item) }, 64, 64)
        })
    }
    put(button("Add a car or bike", true) { showVehicleForm(null) })
} }

/** [isFirst]: the very first start, where the ready-made vehicle only needs its name. */
fun MainActivity.showVehicleForm(item: Vehicle?, isFirst: Boolean = false, startKind: Kind = item?.kind ?: Kind.Car, typed: String = item?.name.orEmpty(), startFuel: String = item?.fuelType ?: "Petrol") {
    val isNew = item == null || isFirst
    val fuel = startFuel.takeIf { it in startKind.fuelTypes } ?: "Petrol"
    sheet(if (isFirst) "Your car or bike" else if (isNew) "Add a vehicle" else "Edit ${item!!.name}") { with(kit) {
        val number = InputType.TYPE_CLASS_NUMBER
        val isBike = startKind == Kind.Bike
        val name = field(typed, if (isBike) "For example Pulsar" else "For example Swift", limit = 24)
        val front = field((item?.takeIf { it.kind == startKind }?.tyreTarget ?: if (isBike) 28 else 33).toString(), type = number, limit = 2); val rear = field((item?.takeIf { it.kind == startKind }?.rearTarget ?: 32).toString(), type = number, limit = 2)
        if (isNew) put(segment(listOf("Car", "Bike or scooter"), startKind.ordinal) { showVehicleForm(item, isFirst, Kind.entries[it], name.text.toString(), fuel) })
        put(labelled("Name", name))
        put(segment(startKind.fuelTypes, startKind.fuelTypes.indexOf(fuel)) { showVehicleForm(item, isFirst, startKind, name.text.toString(), startKind.fuelTypes[it]) })
        if (isBike) put(row(14) { put(labelled("Front tyre, psi", front), 0, WRAP, 1f); put(labelled("Rear tyre, psi", rear), 0, WRAP, 1f) }) else put(labelled("Normal tyre pressure, psi", front))
        put(button("Save", true) {
            val newName = name.text.toString().trim(); val frontTarget = front.text.toString().toIntOrNull() ?: 0; val rearTarget = if (isBike) rear.text.toString().toIntOrNull() ?: 0 else frontTarget
            when {
                newName.isEmpty() -> { name.requestFocus(); say("Give it a name first") }
                Store.vehicles.any { it !== item && it.name.equals(newName, true) } -> { name.requestFocus(); say("You already use this name") }
                frontTarget !in 15..80 || rearTarget !in 15..80 -> say("Tyre pressure should be 15 to 80 psi")
                isNew -> {
                    val added = Vehicle((Store.vehicles.maxOfOrNull { it.id } ?: 0) + 1, startKind, newName, fuel, frontTarget, rearTarget)
                    Store.vehicles = (if (isFirst) emptyList() else Store.vehicles) + added
                    useVehicle(added); closeSheet(); say("$newName added and in use")
                }
                else -> { item!!.name = newName; item.fuelType = fuel; item.tyreTarget = frontTarget; item.rearTarget = rearTarget; Store.save(); rebuild(); showVehicles(); say("$newName saved") }
            }
        })
        if (!isNew && Store.vehicles.size > 1) put(button("Delete ${item!!.name}", ink = palette.dangerText) {
            val before = Store.vehicles; val wasCurrent = Store.currentId
            Store.vehicles = before - item; if (Store.currentId == item.id) Store.currentId = Store.vehicles.first().id
            Store.save(); rebuild(); showVehicles()
            say("${item.name} deleted", "Undo" to { Store.vehicles = before; Store.currentId = wasCurrent; Store.save(); rebuild(); showVehicles() })
        })
    } }
}

fun MainActivity.showPaperForm(kind: PaperKind): Unit = sheet("${kind.title}, ${vehicle.name}") { with(kit) {
    val before = vehicle.papers[kind]; var date = before?.date
    var picker: TextView? = null
    picker = pickField(date?.let(::formatDay) ?: "Choose the date") {
        val start = date?.let(LocalDate::parse) ?: LocalDate.now()
        DatePickerDialog(this@showPaperForm, dialogTheme, { _, year, month, day -> date = LocalDate.of(year, month + 1, day).toString(); picker?.show(formatDay(date!!)) }, start.year, start.monthValue - 1, start.dayOfMonth).show()
    }
    val note = field(before?.note.orEmpty(), limit = 32)
    fun change(next: Map<PaperKind, Paper>, message: String) {
        val owner = vehicle; val old = owner.papers
        owner.papers = next; Store.save(); closeSheet(); refreshPapers(); say(message, "Undo" to { owner.papers = old; Store.save(); refreshPapers() })
    }
    put(labelled(kind.dateLabel, picker)); put(labelled("Company or number, if you want", note))
    put(button("Save", true) { val chosen = date; if (chosen == null) say("Choose the date") else change(vehicle.papers + (kind to Paper(chosen, note.text.toString().trim())), "${kind.title} saved for ${vehicle.name}") })
    if (before != null) put(button("Remove date", ink = palette.dangerText) { change(vehicle.papers - kind, "${kind.title} date removed") })
} }

fun MainActivity.showPlaceForm(item: Place, picked: PlaceKind = item.kind, typedName: String = item.name, typedNote: String = item.note): Unit = sheet("What is here?") { with(kit) {
    val name = field(typedName, "For example Sharma Sweets", limit = 32); val note = field(typedNote)
    put(text(listOf(item.area.ifEmpty { "Map spot saved" }, formatTime(item.savedAt)).joinToString(", "), 18, palette.muted, lines = 2))
    put(segment(PlaceKind.entries.map { it.title }, picked.ordinal, icons = PlaceKind.entries.map { it.icon }, textSize = 17) { showPlaceForm(item, PlaceKind.entries[it], name.text.toString(), note.text.toString()) })
    put(labelled("Name", name)); put(labelled("Note, if you want", note))
    put(row(14) {
        put(button("Show the way") { closeSheet(); guideTo(Spot(name.text.toString().trim().ifEmpty { item.area.ifEmpty { "Saved place" } }, item.area, item.latitude, item.longitude)) }, 0, 64, 1f)
        put(button("Delete", ink = palette.dangerText) {
            val before = Store.places
            Store.places = before - item; Store.save(); closeSheet(); refreshPlaces(); say("${item.name.ifEmpty { "Place" }} deleted", "Undo" to { Store.places = before; Store.save(); refreshPlaces() })
        }, 0, 64, 1f)
    })
    put(button("Save", true) { item.kind = picked; item.name = name.text.toString().trim(); item.note = note.text.toString().trim(); Store.save(); closeSheet(); refreshPlaces(); say("${item.name.ifEmpty { "Place" }} saved") })
} }

/** 0 = Home, 1 = Work. */
fun MainActivity.editAnchor(index: Int) { val title = if (index == 0) "Home" else "Work"; sheet("Where is $title?") { with(kit) {
    val old = if (index == 0) Store.home else Store.work
    fun set(anchor: Anchor) { if (index == 0) Store.home = anchor else Store.work = anchor; Store.save(); closeSheet(); refreshAll(); say("$title saved") }
    val address = field(old?.address.orEmpty(), "For example MG Road, Bengaluru", limit = 120)
    put(labelled("Address, area and city", address))
    put(button("Save address", true) { val typed = address.text.toString().trim(); if (typed.isEmpty()) say("Type the address first") else { set(Anchor(typed, 0.0, 0.0)); findAnchor(index, isGoing = false) } })
    put(button("I am there now, use this spot") { val spot = drive.position; if (spot == null || !drive.isFresh) say("No GPS signal yet. Try again outside") else set(Anchor("", spot.latitude, spot.longitude)) })
} } }

/** Places that were found; a tap on one goes on with it. */
fun MainActivity.showSpots(title: String, spots: List<Spot>, onPick: (Spot) -> Unit) = sheet(title) { with(kit) {
    spots.forEach { spot ->
        put(press(row(16) {
            pad(this, 16, 10); addView(icon(R.drawable.icon_maps)); put(column(3) { put(text(spot.name, 23, isBold = true)); if (spot.detail.isNotEmpty()) put(text(spot.detail, 17, palette.muted, lines = 2)) }, 0, WRAP, 1f)
            getDistanceText(spot.latitude, spot.longitude)?.let { put(text(it.removeSuffix(" away"), 19, palette.route, true), WRAP) }
        }, palette.sunken, 20, palette.edge) { closeSheet(); onPick(spot) }.apply { minimumHeight = px(76) })
    }
} }
