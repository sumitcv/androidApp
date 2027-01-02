package com.local.cardashboard

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Tab(val title: String, val icon: Int) {
    Home("Home", R.drawable.icon_home), Maps("Maps", R.drawable.icon_maps), Media("Media", R.drawable.icon_media), Fuel("Fuel", R.drawable.icon_fuel),
    Air("Air", R.drawable.icon_air), Papers("Papers", R.drawable.icon_papers), Apps("Apps", R.drawable.icon_apps),
}
val LIMITS = listOf(40, 60, 80, 100, 120)
val AUTO_LEVELS = listOf(20 to 15, 50 to 35, 80 to 70)

/** Holds the screens together. Everything that costs power (GPS, clock, music link) stops when the app leaves the screen. */
class MainActivity : Activity() {
    lateinit var kit: Kit private set
    lateinit var tiles: TileStore private set
    lateinit var drive: DriveSource private set
    lateinit var song: SongLink private set
    lateinit var links: AppLinks private set
    lateinit var guide: Guide private set
    val vehicle: Vehicle get() = Store.current!!
    private val clock = Handler(Looper.getMainLooper())
    private lateinit var root: FrameLayout
    private lateinit var pager: Pager
    private var tabs = listOf<Tab>(); private var pages = listOf<Page>()
    private var tab = Tab.Home
    private var places: PlacesPage? = null
    private var isVisible = false; private var isNew = false
    private var builtWidth = 0; private var builtHeight = 0
    private var safe = intArrayOf(0, 0, 0, 0); private var keyboard = 0

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Store.load(this)
        isNew = Store.vehicles.isEmpty()
        if (isNew) Store.vehicles = listOf(Vehicle(1, Kind.Car, "My car", "Petrol", 33, 33))
        tab = Tab.entries.firstOrNull { it.name == state?.getString("tab") } ?: Tab.Home
        tiles = TileStore(this); drive = DriveSource(this, ::onDrive); guide = Guide(this, drive, ::refreshAll, ::endGuide); song = SongLink(this, ::refreshPage); links = AppLinks(this) { say(it) }
        tiles.onArrived = { pages.getOrNull(pager.index)?.view?.let(::redrawMaps) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root = Root(); setContentView(root); goFullScreen()
        if (!drive.hasPermission) requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), ASK_LOCATION)
    }
    override fun onSaveInstanceState(state: Bundle) { super.onSaveInstanceState(state); state.putString("tab", tab.name) }
    override fun onStart() { super.onStart(); isVisible = true; drive.start(); song.start(); if (::kit.isInitialized) { tick.run(); showPaperNotice() } }
    override fun onStop() {
        super.onStop(); isVisible = false; clock.removeCallbacks(tick); if (!guide.isDriving) drive.stop(); song.stop(); tiles.clearMemory()
        if (!isNew) Store.save()
    }
    override fun onDestroy() { guide.stop(); drive.stop(); super.onDestroy() }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); tiles.clearMemory() }
    override fun onRequestPermissionsResult(code: Int, names: Array<String>, results: IntArray) { if (code == ASK_LOCATION) { if (isVisible) drive.start(); refreshAll() } }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) goFullScreen() }

    private val tick = object : Runnable {
        private var seconds = 0
        override fun run() {
            clock.removeCallbacks(this)
            if (!isVisible) return
            refreshAll()
            if (++seconds % 60 == 0 && !isNew) Store.save() // a flat battery costs at most a minute of the trip
            clock.postDelayed(this, 1000 - System.currentTimeMillis() % 1000)
        }
    }
    fun soon() { clock.postDelayed(::refreshPage, 250) }

    /* ---------- window ---------- */
    private inner class Root : FrameLayout(this@MainActivity) {
        init {
            clipToPadding = false
            setOnApplyWindowInsetsListener { _, insets -> readInsets(insets); insets }
        }
        override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) { super.onSizeChanged(width, height, oldWidth, oldHeight); post { if (width != builtWidth || height != builtHeight && currentFocus !is android.widget.EditText) rebuild() } }
        /** Blue light cut: the finished picture is multiplied with a warm colour. */
        override fun dispatchDraw(canvas: Canvas) { super.dispatchDraw(canvas); if (Store.isWarm) canvas.drawColor(WARM, PorterDuff.Mode.MULTIPLY) }
    }
    @Suppress("DEPRECATION")
    private fun readInsets(insets: WindowInsets) {
        val edges: IntArray; val typing: Int
        if (Build.VERSION.SDK_INT >= 30) {
            // The bars are hidden, so only the camera hole matters, except beside another app.
            val bars = insets.getInsets(if (isInMultiWindowMode) WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() else WindowInsets.Type.displayCutout()); edges = intArrayOf(bars.left, bars.top, bars.right, bars.bottom)
            typing = insets.getInsets(WindowInsets.Type.ime()).bottom
        } else {
            val cut = if (Build.VERSION.SDK_INT >= 28) insets.displayCutout else null
            edges = intArrayOf(cut?.safeInsetLeft ?: 0, cut?.safeInsetTop ?: 0, cut?.safeInsetRight ?: 0, cut?.safeInsetBottom ?: 0)
            typing = insets.systemWindowInsetBottom.takeIf { it > root.height / 5 } ?: 0
        }
        val hasMoved = !edges.contentEquals(safe)
        safe = edges; keyboard = typing
        if (hasMoved && builtWidth > 0) root.post(::rebuild) else applyInsets()
    }
    private fun applyInsets() {
        root.setPadding(safe[0], safe[1], safe[2], maxOf(safe[3], keyboard))
        if (::kit.isInitialized && !kit.isWide) bottomBar?.showIf(keyboard == 0)
    }
    @Suppress("DEPRECATION")
    private fun goFullScreen() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { it.hide(WindowInsets.Type.systemBars()); it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        } else window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    /* ---------- building ---------- */
    private var bottomBar: View? = null
    private var tabButtons = listOf<LinearLayout>(); private var paperDot: View? = null
    private lateinit var clockText: TextView; private lateinit var dateText: TextView; private lateinit var nameText: TextView
    private var statusTexts = listOf<TextView>()
    private lateinit var body: FrameLayout

    /** Chooses the sizes for this screen and builds it again: after turning the device, a new colour, or another vehicle. */
    fun rebuild() {
        if (root.width == 0) return
        builtWidth = root.width; builtHeight = root.height
        val width = (root.width - safe[0] - safe[2]).toFloat(); val height = (root.height - safe[1] - safe[3]).toFloat()
        val density = resources.displayMetrics.density; val isWide = width > height
        val isPhone = minOf(width, height) / density < 500
        val unit = if (isWide) {
            minOf(height / (if (isPhone) 640 else 720), width / 1180) // a phone on its side gets slightly larger text
        } else width / (width / density / .757f).coerceIn(560f, 800f)
        val palette = PALETTES.first { it.id == Store.palette }
        val hadPlaces = places != null
        closeSheet(); pages.forEach { it.hide() }; places = null; message?.let(root::removeView); message = null; notice = null
        kit = Kit(this, palette, unit, isWide, isWide && isPhone)
        setLightBars(!palette.isDark)
        tabs = Tab.entries.filter { it != Tab.Air || vehicle.kind == Kind.Car }; if (tab !in tabs) tab = Tab.Home
        pages = tabs.map { when (it) { Tab.Home -> HomePage(this); Tab.Maps -> MapsPage(this); Tab.Media -> MediaPage(this); Tab.Fuel -> FuelPage(this); Tab.Air -> AirPage(this); Tab.Papers -> PapersPage(this); Tab.Apps -> AppsPage(this) } }
        root.removeAllViews(); root.setBackgroundColor(palette.page); applyInsets()
        pager = Pager(this, pages, kit.px(24), palette.isInk, ::markTab)
        body = FrameLayout(this).apply { addView(pager, FILL, FILL) }
        root.addView(with(kit) { if (isWide) column(14) { pad(this, 22, 14, 22, 18); put(wideHeader(), FILL, 76); put(body, FILL, 0, 1f) }
            else column(14) { pad(this, 20, 12, 20, 12); put(tallHeader()); put(body, FILL, 0, 1f); bottomBar = put(tabBar(), FILL, 80) } }, FILL, FILL)
        pager.show(tabs.indexOf(tab)); if (hadPlaces && tab == Tab.Maps) openPlaces()
        if (isVisible) tick.run()
        if (isNew) showVehicleForm(vehicle, isFirst = true, typed = "") else showPaperNotice()
    }
    @Suppress("DEPRECATION")
    private fun setLightBars(isLight: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) { val flag = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS; window.insetsController?.setSystemBarsAppearance(if (isLight) flag else 0, flag) }
    }
    private fun clockBlock() = with(kit) { clockText = text("", 38, isBold = true); dateText = text("", 18, palette.muted); column(6) { put(clockText, WRAP); put(dateText, WRAP) } }
    private fun vehicleButton() = with(kit) { nameText = text(vehicle.name, 21, isBold = true); press(row(10) { pad(this, 16, 0, 18, 0); gravity = Gravity.CENTER; addView(icon(if (vehicle.kind == Kind.Bike) R.drawable.icon_bike else R.drawable.icon_car)); nameText.maxWidth = px(if (isWide) 130 else 190); put(nameText, WRAP) }, palette.surface, 32, palette.edge) { showVehicles() }.apply { contentDescription = "Change car or bike, ${vehicle.name}" } }
    private fun statusItem(icon: Int) = with(kit) { val value = text("", 17, palette.muted); statusTexts += value; row(7) { addView(icon(icon, 20, palette.muted)); put(value, WRAP) } }
    private fun headerButtons(size: Int): List<View> = with(kit) { listOf(
        roundButton(R.drawable.icon_save_place, "Save this place", size, edge = palette.edge) { savePlace() }.also { saveButton = it },
        roundButton(if (palette.isDark) R.drawable.icon_moon else R.drawable.icon_sun, "Colours, day and night", size, edge = palette.edge) { showColours() },
        roundButton(R.drawable.icon_sliders, "Sound and display", size, edge = palette.edge) { showControls() },
        roundButton(R.drawable.icon_mic, "Voice", size, palette.ink, palette.page) { listen() }) }
    private fun wideHeader() = with(kit) { statusTexts = emptyList(); row(12) {
        put(clockBlock(), 96); put(vehicleButton(), WRAP, 64); put(tabBar(), 0, 76, 1f)
        put(column(8) { put(statusItem(R.drawable.icon_satellite), WRAP); put(row(14) { put(statusItem(R.drawable.icon_signal), WRAP); put(statusItem(R.drawable.icon_battery), WRAP) }, WRAP) }, WRAP)
        headerButtons(64).forEach { put(it, 64, 64) }
    } }
    private fun tallHeader() = with(kit) { statusTexts = emptyList(); column(10) {
        put(row(10) { put(clockBlock(), 92); space(); headerButtons(64).forEach { put(it, 64, 64) } })
        put(row(16) { put(vehicleButton(), WRAP, 56); space(); put(statusItem(R.drawable.icon_satellite), WRAP); put(statusItem(R.drawable.icon_signal), WRAP); put(statusItem(R.drawable.icon_battery), WRAP) })
    } }
    private fun tabBar(): View = with(kit) { row(if (isWide) 4 else 2) {
        background = shape(palette.surface, 28, palette.edge); pad(this, 6, 6)
        tabButtons = tabs.map { item ->
            val holder = FrameLayout(this@MainActivity).apply { place(icon(item.icon), 28, 28, Gravity.CENTER); if (item == Tab.Papers) { val dot = View(this@MainActivity).apply { background = shape(0xFFC62F27.toInt(), 8, palette.surface) }; paperDot = dot; place(dot, 14, 14, Gravity.TOP or Gravity.END) } }
            column(2) { gravity = Gravity.CENTER; put(holder, 48, 30); put(text(item.title, 17), WRAP); contentDescription = item.title }.also { put(it, 0, FILL, 1f) }
        }
    } }
    private fun markTab(index: Int) {
        tab = tabs[index]; closePlaces(); hideKeyboard()
        tabButtons.forEachIndexed { place, button ->
            val isCurrent = place == index; val ink = if (isCurrent) kit.palette.accentInk else kit.palette.muted
            kit.press(button, if (isCurrent) kit.palette.accent else 0, 22) { if (tabs[place] == tab) closePlaces() else pager.show(place) }; button.isSelected = isCurrent
            ((button.getChildAt(0) as FrameLayout).getChildAt(0) as android.widget.ImageView).imageTintList = android.content.res.ColorStateList.valueOf(ink); (button.getChildAt(1) as TextView).ink(ink)
        }
    }
    fun openTab(target: Tab) { val index = tabs.indexOf(target); if (index >= 0) pager.show(index) }
    fun tile(item: AppTile) = tile(item.name, item.icon, item.color) { links.open(item) }
    fun tile(name: String, icon: Int, color: Int, action: () -> Unit): View = with(kit) { press(column(if (isWide) 12 else 10) {
        gravity = Gravity.CENTER; pad(this, 6, 6)
        val size = if (isWide) 70 else 64
        put(icon(icon, 36, if (palette.isInk) palette.page else WHITE).apply { background = shape(if (palette.isInk) palette.ink else color, 20); scaleType = android.widget.ImageView.ScaleType.FIT_CENTER; val inset = px((size - 36) / 2); setPadding(inset, inset, inset, inset) }, size, size)
        put(text(name, 20, lines = 2).apply { gravity = Gravity.CENTER }, WRAP)
    }, palette.surface, 24, palette.edge, action) }

    /* ---------- refreshing ---------- */
    private var moves = 0
    private fun onDrive() { guide.move(); if (!isVisible && ++moves % 60 == 0) Store.save(); refreshAll() }
    fun refreshAll() {
        if (!::pager.isInitialized || !isVisible) return
        val now = LocalTime.now()
        clockText.show("${now.hour}:${now.minute.toString().padStart(2, '0')}"); dateText.show(LocalDate.now().format(DATE))
        statusTexts.getOrNull(0)?.show(if (drive.satellitesSeen > 0 && drive.hasPermission) "${drive.satellitesUsed} of ${drive.satellitesSeen}" else if (drive.isFresh) "GPS" else "No GPS"); statusTexts.getOrNull(1)?.show(getNetworkName())
        val battery = (getSystemService(BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        statusTexts.getOrNull(2)?.show(if (battery in 1..100) "$battery%" else "–") // some car screens have no battery
        paperDot?.showIf(getDuePapers(vehicle, Store.reminderDays, LocalDate.now()).isNotEmpty())
        applyAutoVolume(false); refreshPage()
    }
    private fun refreshPage() { if (isVisible && ::pager.isInitialized) pages.getOrNull(pager.index)?.refresh() }
    private fun redrawMaps(view: View) { if (view is MapPane) view.invalidate() else if (view is android.view.ViewGroup) for (child in 0 until view.childCount) redrawMaps(view.getChildAt(child)) }
    fun refreshPapers() { pages.filterIsInstance<PapersPage>().forEach { it.fill() }; refreshAll() }
    fun refreshPlaces() { places?.fill(); refreshPage() }
    private fun getNetworkName(): String {
        val manager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.getNetworkCapabilities(manager.activeNetwork) ?: return "Offline"
        return if (network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) "Wi-Fi" else if (network.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) "Mobile" else "Online"
    }
    fun getSpeedNote() = when { !drive.hasPermission -> "Allow location"; !drive.isSwitchedOn -> "Turn on GPS"; !drive.isFresh -> "Waiting for GPS"; else -> "km/h" }
    fun getPlaceNote() = when { !drive.hasPermission -> "Tap the speed to allow"; !drive.isSwitchedOn -> "GPS is switched off"; !drive.isFresh -> "Waiting for GPS"; else -> "Street name needs internet" }
    fun getMapNote() = when { !drive.hasPermission -> "Allow location to see the map"; else -> "Waiting for GPS" }
    fun getDistanceText(latitude: Double, longitude: Double): String? { val here = drive.position ?: return null; val meters = getMeters(here.latitude, here.longitude, latitude, longitude); return if (meters < 950) "${Math.round(meters / 50) * 50} m away" else "${formatNumber(meters / 1000)} km away" }

    /* ---------- actions ---------- */
    fun fixGPS() {
        if (!drive.hasPermission) {
            if (shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), ASK_LOCATION)
            else links.start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } else if (!drive.isSwitchedOn) links.start(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
    }
    fun changeLimit() { vehicle.limit = LIMITS[(LIMITS.indexOf(vehicle.limit) + 1) % LIMITS.size]; Store.save(); refreshPage() }
    fun askNewTrip() { val owner = vehicle; val old = owner.trip.copy(); owner.trip = Trip(); Store.save(); refreshPage(); say("New trip started", "Undo" to { owner.trip = old; Store.save(); refreshPage() }) }
    fun goTo(index: Int) {
        val anchor = if (index == 0) Store.home else Store.work
        when {
            index == 2 -> findNear("Fuel pumps", "Fuel pump", listOf("amenity:fuel"))
            index == 3 -> if (vehicle.kind == Kind.Bike) findNear("Bike service", "Bike service", listOf("shop:motorcycle_repair", "shop:motorcycle")) else findNear("Car service", "Car service", listOf("shop:car_repair"))
            anchor == null -> editAnchor(index)
            anchor.latitude == 0.0 -> findAnchor(index, isGoing = true)
            else -> guideTo(Spot(if (index == 0) "Home" else "Work", anchor.address, anchor.latitude, anchor.longitude))
        }
    }

    /* ---------- the way ---------- */
    /** Shows the way on the app's own map. */
    fun guideTo(spot: Spot) {
        if (drive.position == null) return say(if (drive.hasPermission) "Waiting for GPS. Try again in a moment" else "Allow location first")
        closePlaces(); openTab(Tab.Maps); dismiss.run(); guide.start(spot, vehicle.kind); lastSpot = spot
    }
    private var lastSpot: Spot? = null
    fun stopGuide() { guide.stop(); if (!isVisible) drive.stop(); refreshAll(); say("Stopped showing the way") }
    private fun endGuide(end: Guide.End) {
        if (!isVisible) drive.stop()
        refreshAll(); val spot = lastSpot ?: return
        if (end == Guide.End.Arrived) say("You have arrived at ${spot.name}")
        else say("No way found. Check the internet", "Try again" to { guideTo(spot) }, "Google Maps" to { links.navigate("${spot.latitude},${spot.longitude}", vehicle.kind) })
    }
    private var searching = 0
    private fun show(title: String, mine: Int, spots: List<Spot>?, onPick: (Spot) -> Unit) {
        if (mine != searching || isFinishing) return
        dismiss.run()
        if (spots == null) say("No internet, so nothing could be searched") else if (spots.isEmpty()) say("Nothing found. Try other words or add the city") else showSpots(title, spots, onPick)
    }
    fun search(words: String) { val here = drive.position; val mine = ++searching; say("Searching…"); Finder.findPlaces(this, words, here?.latitude, here?.longitude) { show("Where to?", mine, it, ::guideTo) } }
    private fun findNear(title: String, name: String, tags: List<String>) {
        val here = drive.position ?: return say("Waiting for GPS. Try again in a moment")
        val mine = ++searching; say("Searching…"); Finder.findNear(tags, name, here.latitude, here.longitude) { show(title, mine, it, ::guideTo) }
    }
    /** An address typed for Home or Work gets its spot on the map once; after that one tap is enough. */
    fun findAnchor(index: Int, isGoing: Boolean) {
        val anchor = (if (index == 0) Store.home else Store.work) ?: return; val title = if (index == 0) "Home" else "Work"
        val here = drive.position; val mine = ++searching; say("Searching…")
        Finder.findPlaces(this, anchor.address, here?.latitude, here?.longitude) { found -> show("Which one is $title?", mine, found) { spot ->
            val exact = Anchor(anchor.address, spot.latitude, spot.longitude); if (index == 0) Store.home = exact else Store.work = exact
            Store.save(); refreshAll(); if (isGoing) goTo(index) else say("$title saved")
        } }
    }
    fun useVehicle(item: Vehicle) { isNew = false; Store.currentId = item.id; Store.save(); autoLevel = -1; rebuild() }

    private var saveButton: android.widget.ImageView? = null; private var lastSave = -SAVE_PAUSE
    /** One tap while driving. The name can wait until later. */
    private fun savePlace() {
        val now = SystemClock.elapsedRealtime(); val spot = drive.position
        if (now - lastSave < SAVE_PAUSE) return // the first tap already saved it
        if (spot == null || !drive.isFresh) return say("No GPS signal, so this place could not be saved")
        lastSave = now
        val place = Place((Store.places.maxOfOrNull { it.id } ?: 0) + 1, PlaceKind.Other, "", "", drive.addressText, spot.latitude, spot.longitude, getTimeNow())
        Store.places = listOf(place) + Store.places; Store.save(); refreshPlaces()
        DriveSource.findAddress(this, spot.latitude, spot.longitude) { road, area -> val found = listOf(road, area).filter { it.isNotEmpty() }.distinct().joinToString(", "); if (found.isNotEmpty()) { place.area = found; Store.save(); refreshPlaces() } }
        saveButton?.let { button -> button.setImageResource(R.drawable.icon_check); clock.postDelayed({ button.setImageResource(R.drawable.icon_save_place) }, SAVE_PAUSE) }
        val tone = try { android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 60) } catch (error: RuntimeException) { null }
        tone?.startTone(android.media.ToneGenerator.TONE_PROP_ACK, 150); clock.postDelayed({ tone?.release() }, 400)
        say("Place saved", "Add name" to { showPlaceForm(place) }, "Undo" to { Store.places -= place; Store.save(); lastSave = -SAVE_PAUSE; refreshPlaces() })
    }
    fun openPlaces() {
        openTab(Tab.Maps); if (places != null) return
        val page = PlacesPage(this); places = page; body.addView(page.view, FILL, FILL)
        if (!kit.palette.isInk && isVisible) { page.view.translationX = body.width.toFloat(); page.view.animate().translationX(0f).setDuration(180) }
        // Places saved without internet get their street name now.
        Store.places.filter { it.area.isEmpty() }.take(10).forEach { place -> DriveSource.findAddress(this, place.latitude, place.longitude) { road, area -> val found = listOf(road, area).filter { it.isNotEmpty() }.distinct().joinToString(", "); if (found.isNotEmpty() && place.area.isEmpty()) { place.area = found; Store.save(); places?.fill() } } }
    }
    fun closePlaces() { val page = places ?: return; places = null; body.removeView(page.view) }

    fun stepVolume(direction: Int) { vehicle.isAutoVolume = false; song.stepVolume(direction); say("Volume ${song.volume}%") }
    private var autoLevel = -1
    /** Changes the sound only when the speed enters another step, so the user's own change is not fought. */
    fun applyAutoVolume(isForced: Boolean) {
        val now = drive.speed
        if (!vehicle.isAutoVolume || now == null) { autoLevel = -1; return }
        val level = AUTO_LEVELS.indexOfLast { now >= it.first - if (AUTO_LEVELS.indexOf(it) <= autoLevel) 5 else 0 } // 5 km/h of slack stops it flipping back and forth
        if (level != autoLevel || isForced) { autoLevel = level; if (level >= 0) song.volume = AUTO_LEVELS[level].second }
    }
    var brightness: Int
        get() = window.attributes.screenBrightness.let { if (it < 0) Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128).coerceIn(0, 255) * 100 / 255 else Math.round(it * 100) }
        set(value) { window.attributes = window.attributes.apply { screenBrightness = value / 100f } }
    fun askSongAccess() {
        if (song.hasAccess) return
        say("Switch on Car Dashboard in the list", "Open list" to {
            val list = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            if (Build.VERSION.SDK_INT < 30 || !links.start(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(this, SongAccess::class.java).flattenToString()))) links.start(list)
        })
    }

    /* ---------- voice ---------- */
    private fun listen() {
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN").putExtra(RecognizerIntent.EXTRA_PROMPT, "बोलिए… जैसे “घर ले चलो”")
        try { @Suppress("DEPRECATION") startActivityForResult(ask, ASK_VOICE) } catch (error: RuntimeException) { say("Voice typing is not installed here") }
    }
    @Deprecated("The plain Activity has no newer way without a library")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        if (code == ASK_VOICE && result == RESULT_OK) data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(::obey)
    }
    private fun obey(words: String) {
        when (val order = readOrder(words)) {
            Order.Home -> goTo(0); Order.Work -> goTo(1); Order.Fuel -> goTo(2); Order.Save -> savePlace(); Order.Stop -> stopGuide()
            Order.Play -> if (!song.isPlaying) { song.press(KeyEvent.KEYCODE_MEDIA_PLAY); soon() }
            Order.Pause -> { song.press(KeyEvent.KEYCODE_MEDIA_PAUSE); soon() }
            Order.Next -> { song.press(KeyEvent.KEYCODE_MEDIA_NEXT); soon() }
            null -> search(words)
        }
    }

    /* ---------- windows and messages ---------- */
    private var scrim: FrameLayout? = null; private var message: View? = null; private var notice: View? = null
    private val dismiss = Runnable { message?.let(root::removeView); message = null; notice = null }
    val dialogTheme get() = if (kit.palette.isDark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert

    @SuppressLint("ClickableViewAccessibility")
    fun openSheet(content: View, width: Int) {
        closeSheet()
        val dark = FrameLayout(this).apply { setBackgroundColor(0x8C080E0C.toInt()); setOnClickListener { dismissSheet() } }
        with(kit) {
            card(content, palette.surface, 32); content.isClickable = true
            val holder = android.widget.ScrollView(this@MainActivity).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(content, FILL, WRAP) }
            val free = ((root.width - root.paddingLeft - root.paddingRight) / unit).toInt()
            dark.place(holder, minOf(width, free - 24), WRAP, Gravity.CENTER, 0, 12, 0, 12)
        }
        dark.setPadding(safe[0], safe[1], safe[2], 0)
        root.addView(dark, FrameLayout.LayoutParams(FILL, FILL).apply { setMargins(-safe[0], -safe[1], -safe[2], 0) }); scrim = dark
        message?.bringToFront()
    }
    /** Closed by the user. On the very first start that means: go on with "My car". */
    fun dismissSheet() { if (isNew) { isNew = false; Store.save() }; closeSheet() }
    fun closeSheet() { scrim?.let { hideKeyboard(); root.removeView(it) }; scrim = null }

    /** A short line at the bottom, with up to two things to do about it. */
    fun say(words: String, vararg actions: Pair<String, () -> Unit>) = showMessage(words, kit.palette.ink, kit.palette.page, if (actions.isEmpty()) 2800 else 6500, *actions)
    private fun showMessage(words: String, color: Int, ink: Int, time: Long, vararg actions: Pair<String, () -> Unit>) {
        clock.removeCallbacks(dismiss); dismiss.run()
        val bar = with(kit) { row(4) {
            background = shape(color, 20, if (palette.isInk) palette.page else 0); pad(this, 24, 8, if (actions.isEmpty()) 24 else 8, 8); minimumHeight = px(68); isClickable = true
            put(text(words, 21, ink, lines = 3), WRAP, WRAP, 1f)
            actions.forEach { (name, action) -> put(press(text(name, 21, ink, true).apply { gravity = Gravity.CENTER; minHeight = px(60); pad(this, 16, 0); paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG }, corner = 16) { clock.removeCallbacks(dismiss); dismiss.run(); action() }, WRAP) }
        } }
        with(kit) { root.place(bar, WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 20, 0, 20, if (isWide) 32 else 108) }
        message = bar; clock.postDelayed(dismiss, time)
    }
    /** Quiet, at most once a day for each vehicle. The label on Home stays. */
    private fun showPaperNotice() {
        val today = LocalDate.now(); val worst = getDuePapers(vehicle, Store.reminderDays, today).firstOrNull() ?: return
        if (vehicle.paperNoticeDay == today.toString() || !isVisible || message != null || scrim != null) return
        vehicle.paperNoticeDay = today.toString(); Store.save()
        val isPast = worst.days < 0
        showMessage("${vehicle.name}: ${worst.kind.title}, ${describePaper(worst.kind, worst.days).lowercase(Locale.ENGLISH)}", if (isPast) kit.palette.danger else WARNING, if (isPast) WHITE else WARNING_INK, 15_000, "See papers" to { openTab(Tab.Papers) })
    }
    fun hideKeyboard() { currentFocus?.let { it.clearFocus(); (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(root.windowToken, 0) } }
    @Suppress("DEPRECATION")
    @Deprecated("Simple and works on every Android version this app supports")
    override fun onBackPressed() { if (scrim != null) dismissSheet() else if (places != null) closePlaces() else if (tab != Tab.Home) openTab(Tab.Home) else super.onBackPressed() }

    companion object {
        private const val ASK_LOCATION = 1; private const val ASK_VOICE = 2; private const val SAVE_PAUSE = 4_000L
        private val WARM = Color.rgb(255, 197, 135)
        private val DATE = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
    }
}
