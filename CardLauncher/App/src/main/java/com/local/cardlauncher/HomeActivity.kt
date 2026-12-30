package com.local.cardlauncher

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.ContactsContract
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** The whole launcher is this one screen; pages are plain views that are thrown away when closed. */
class HomeActivity : Activity() {
    class Permission(val name: String, val reason: String, val isAllowed: Boolean, val ask: () -> Unit)

    lateinit var store: Store; private set
    lateinit var apps: Apps; private set
    lateinit var data: PhoneData; private set
    lateinit var quick: QuickControls; private set
    var homePage: HomePage? = null; private set
    private lateinit var kit: Kit
    private lateinit var root: SwipeLayout
    private lateinit var main: LinearLayout
    private lateinit var tabs: LinearLayout
    private var boxPage: BoxPage? = null
    private var listPage: ListPage? = null
    private var pageView: View? = null
    private var menuView: View? = null
    private var page = ""
    private var backTo = ""
    private var tab = "home"
    private var isShown = false
    private var insets = Rect()
    private val handler = Handler(Looper.getMainLooper())
    private val launcherApps by lazy { getSystemService(LauncherApps::class.java) }

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { homePage?.showTime() }
    }
    private val appWatcher = object : LauncherApps.Callback() {
        override fun onPackageAdded(id: String?, user: UserHandle?) = reload(id)
        override fun onPackageRemoved(id: String?, user: UserHandle?) = loadApps()
        override fun onPackageChanged(id: String?, user: UserHandle?) = reload(id)
        override fun onPackagesAvailable(ids: Array<out String>?, user: UserHandle?, isReplacing: Boolean) = loadApps()
        override fun onPackagesUnavailable(ids: Array<out String>?, user: UserHandle?, isReplacing: Boolean) = loadApps()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setDecorFitsSystemWindows(false)
        Glyphs.load(this)
        store = Store(this)
        apps = Apps(this, store)
        data = PhoneData(this, store) { if (isShown && page.isEmpty() && tab == "home") homePage?.refresh() }
        quick = QuickControls(this) { homePage?.refreshQuick() }
        root = SwipeLayout(this).apply { clipToPadding = false }
        setContentView(root)
        root.setOnApplyWindowInsetsListener { _, all ->
            val bars = all.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            val next = Rect(bars.left, bars.top, bars.right, bars.bottom)
            // With gestures the tabs would touch the screen edge, right where the Home swipe starts.
            next.bottom = maxOf(next.bottom, (MIN_BOTTOM * resources.displayMetrics.density).toInt())
            if (next != insets) { insets = next; root.setPadding(next.left, next.top, next.right, next.bottom) }
            WindowInsets.CONSUMED
        }
        launcherApps.registerCallback(appWatcher, handler)
        build()
        loadApps()
    }

    override fun onStart() {
        super.onStart()
        isShown = true
        registerReceiver(timeReceiver, IntentFilter(Intent.ACTION_TIME_TICK).apply { addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED) })
        NoticeService.onChange = { handler.post { homePage?.refreshNotices(); if (tab == "boxes") boxPage?.build() } }
        homePage?.showTime()
        quick.start()
        data.start()
    }

    /** The quick panel was closed again: show at once what was switched there. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) homePage?.refreshQuick()
    }

    override fun onStop() {
        isShown = false
        NoticeService.onChange = null
        data.stop()
        quick.stop()
        unregisterReceiver(timeReceiver)
        super.onStop()
    }

    override fun onDestroy() {
        launcherApps.unregisterCallback(appWatcher)
        super.onDestroy()
    }

    /** Home was pressed while the launcher is open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) goHome()
    }

    @Deprecated("The launcher is the last screen, so Back never closes it")
    override fun onBackPressed() {
        if (menuView != null) closeMenu()
        else if (page.isNotEmpty()) goBack()
        else if (tab != "home") goHome()
    }

    // region apps
    private var loadCount = 0
    private fun reload(id: String?) { id?.let(AppIcons::forget); loadApps() }
    private fun loadApps() {
        val mine = ++loadCount
        // Many updates can arrive together; wait a moment and read the list once.
        handler.postDelayed({
            if (mine == loadCount) Thread {
                val found = apps.read()
                handler.post {
                    if (mine != loadCount || isDestroyed) return@post
                    apps.publish(found)
                    homePage?.showFavs()
                    homePage?.refreshNotices()
                    if (tab == "boxes") boxPage?.build()
                    listPage?.refresh()
                }
            }.start()
        }, if (apps.all.isEmpty()) 0 else 500)
    }

    fun bind(cell: AppCell, pick: ((App) -> Unit)? = null) {
        cell.setOnClickListener { cell.app?.let { app -> if (pick != null) pick(app) else open(app, cell) } }
        if (pick == null) cell.setOnLongClickListener { cell.app?.let(::openMenu); true }
    }

    fun open(app: App, from: View? = null) {
        try {
            val area = from?.let { val place = IntArray(2); it.getLocationOnScreen(place); Rect(place[0], place[1], place[0] + it.width, place[1] + it.height) }
            launcherApps.startMainActivity(app.component, app.user, area, null)
        } catch (error: RuntimeException) { quick.say("${app.name} did not open") }
    }
    fun openPackage(id: String, name: String) { apps.find(id)?.let { open(it) } ?: quick.say("$name is not installed") }
    fun openPhone() = quick.open(Intent(Intent.ACTION_DIAL))
    fun openSettings() = quick.open(Intent(Settings.ACTION_SETTINGS))
    fun chooseLauncher() = quick.open(Intent(Settings.ACTION_HOME_SETTINGS), getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME))
    // endregion

    // region maps and calls
    private fun map(address: String) = Intent(Intent.ACTION_VIEW, Uri.parse(address)).setPackage("com.google.android.apps.maps")
    fun openMap() = Uri.encode(data.placeName).let { quick.open(map("geo:${data.point.ifEmpty { "0,0" }}?z=16"), Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$it"))) }
    fun searchMap() = quick.open(map("geo:${data.point.ifEmpty { "0,0" }}?q="), Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")))
    fun openRoute(place: String) {
        if (store.routeApp == "RouteFinderX") openPackage("com.routefinderx.app", "RouteFinderX")
        else quick.open(map("https://www.google.com/maps/dir/?api=1&destination=$place"), Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$place")))
    }

    fun pickContact() {
        if (store.dial.size >= Store.MAX_DIAL) return show("dial")
        try { @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), PICK_CONTACT) } catch (error: RuntimeException) { quick.say("No contacts app found") }
    }
    @Deprecated("Enough for one picker without extra libraries")
    override fun onActivityResult(request: Int, result: Int, intent: Intent?) {
        val address = intent?.data
        if (request != PICK_CONTACT || result != RESULT_OK || address == null) return
        // Android lends access to just the picked contact, so no contacts permission is needed.
        val columns = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER)
        contentResolver.query(address, columns, null, null, null)?.use {
            if (it.moveToFirst() && it.getString(1) != null) store.dial = store.dial + ((it.getString(0) ?: it.getString(1)).replace('\n', ' ') to it.getString(1))
        }
        rebuild()
    }
    fun call(number: String) {
        val address = Uri.fromParts("tel", number, null)
        if (data.can(Manifest.permission.CALL_PHONE)) quick.open(Intent(Intent.ACTION_CALL, address), Intent(Intent.ACTION_DIAL, address))
        else quick.open(Intent(Intent.ACTION_DIAL, address))
    }
    // endregion

    // region permissions
    private fun ask(vararg names: String) = requestPermissions(names, ASK)
    fun askLocation() = ask(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
    fun askSteps() = ask(Manifest.permission.ACTIVITY_RECOGNITION)
    fun askCalendar() { if (!data.can(Manifest.permission.READ_CALENDAR)) ask(Manifest.permission.READ_CALENDAR) }

    fun permissions(): List<Permission> {
        val notices = ComponentName(this, NoticeService::class.java)
        val policy = getSystemService(NotificationManager::class.java)
        fun normal(name: String, reason: String, vararg ids: String) = data.can(ids[0]).let { isOn -> Permission(name, reason, isOn) { if (isOn) openInfo() else ask(*ids) } }
        return listOf(
            normal("Location", "Place name and weather", Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
            normal("Physical activity", "Counts steps", Manifest.permission.ACTIVITY_RECOGNITION),
            Permission("Notification access", "Only counts missed calls and messages", policy.isNotificationListenerAccessGranted(notices)) {
                quick.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, notices.flattenToString()), Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            },
            normal("Phone calls", "Quick dial calls with one tap", Manifest.permission.CALL_PHONE),
            normal("Calendar", "Shows the next meeting", Manifest.permission.READ_CALENDAR),
            Permission("Change system settings", "Rotate button", Settings.System.canWrite(this), quick::askToWrite),
            Permission("Do Not Disturb access", "Silent button", policy.isNotificationPolicyAccessGranted, quick::askToSilence),
        )
    }
    private fun openInfo() = quick.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

    override fun onRequestPermissionsResult(request: Int, names: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(request, names, results)
        if (results.isEmpty()) return
        // Refused for good: Android will not ask again, so its own page is the only way.
        if (results.all { it != 0 } && names.none(::shouldShowRequestPermissionRationale)) openInfo()
        data.startSteps()
        data.refreshPlace(true)
        homePage?.refresh()
        if (page == "permissions") show(page)
    }
    // endregion

    // region pages
    private fun build() {
        val look = Look(this, store)
        kit = Kit(this, look)
        root.removeAllViews()
        pageView = null; menuView = null; listPage = null
        main = kit.column()
        kit.pad(main, 12, 0, 12, 4)
        val home = HomePage(this, kit)
        homePage = home
        val boxes = BoxPage(this, kit)
        boxPage = boxes
        main.addView(home.view, kit.size(FILL, 0, 1f))
        main.addView(boxes.view, kit.size(FILL, 0, 1f))
        tabs = kit.row().apply { clipToOutline = true }
        main.addView(tabs, kit.size(FILL, 46).apply { topMargin = look.px(HomePage.GAP) })
        root.addView(main, FrameLayout.LayoutParams(FILL, FILL))
        val light = if (look.isDark) 0 else WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(light, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        showTab(tab)
    }

    /** After a settings change: same page, new look. */
    fun rebuild() {
        val open = page
        val back = backTo
        val scroll = findScroll(pageView)?.scrollY ?: 0
        build()
        if (open.isNotEmpty()) { page = ""; show(open); backTo = back; findScroll(pageView)?.let { it.post { it.scrollY = scroll } } }
    }
    private fun findScroll(view: View?): android.widget.ScrollView? = (view as? LinearLayout)?.let { it.getChildAt(1) as? android.widget.ScrollView }

    private fun showTab(name: String) {
        tab = name
        val look = kit.look
        homePage?.view?.visibility = if (name == "home") View.VISIBLE else View.GONE
        boxPage?.view?.visibility = if (name == "boxes") View.VISIBLE else View.GONE
        if (name == "boxes") boxPage?.build() else { boxPage?.view?.removeAllViews(); homePage?.refresh() }
        root.setBackgroundColor(if (name == "boxes") look.card else look.page)
        tabs.background = kit.shape(if (name == "boxes") look.page else look.card)
        tabs.removeAllViews()
        for ((id, label) in listOf("home" to "Home", "boxes" to "Categories", "all" to "All apps")) {
            val isOn = id == name
            val button = kit.text(label, look.mid, if (isOn) look.onAccent else look.ink, look.medium).apply { gravity = Gravity.CENTER; isSelected = isOn }
            kit.pressable(button, if (isOn) kit.shape(if (look.paper == "colorDark") 0xFF2563C9.toInt() else look.accent) else null) { if (id == "all") show("all") else showTab(id) }
            tabs.addView(button, kit.size(0, FILL, 1f))
        }
    }

    fun show(name: String) {
        closeMenu()
        hideKeyboard()
        if (name != page) backTo = page
        page = name
        pageView?.let(root::removeView)
        listPage = null
        val view = if (name in LIST_PAGES || name.startsWith("box:")) ListPage(this, kit, name).also { listPage = it }.view else SettingsPages(this, kit).build(name)
        view.isClickable = true
        pageView = view
        main.visibility = View.INVISIBLE
        root.setBackgroundColor(kit.look.page)
        root.addView(view, FrameLayout.LayoutParams(FILL, FILL))
        if (name == "search") listPage?.input?.let { it.requestFocus(); it.post { getSystemService(InputMethodManager::class.java).showSoftInput(it, 0) } }
    }

    private fun hideKeyboard() { currentFocus?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0); it.clearFocus() } }

    private fun closePage() {
        hideKeyboard()
        pageView?.let(root::removeView)
        pageView = null; listPage = null; page = ""; backTo = ""
        main.visibility = View.VISIBLE
        root.setBackgroundColor(if (tab == "boxes") kit.look.card else kit.look.page)
        homePage?.refresh()
    }
    private fun goBack() { val target = backTo; if (target.isEmpty()) closePage() else { show(target); backTo = "" } }
    private fun goHome() { closeMenu(); if (page.isNotEmpty()) closePage(); if (tab != "home") showTab("home") }

    fun head(kit: Kit, title: String, note: String, onNote: (TextView) -> Unit): View = kit.row().apply {
        kit.pad(this, 6, 0, 16, 0)
        val back = kit.glyph("Ui Back", 26, weight = 2.5f)
        back.contentDescription = "Back"
        kit.pressable(back, null) { goBack() }
        addView(back, kit.size(48, 48))
        addView(kit.text(title, 30f, face = kit.look.narrowBold), kit.size(0, WRAP, 1f))
        addView(kit.small(note).also(onNote))
    }

    fun openMenu(app: App) {
        closeMenu()
        hideKeyboard()
        val look = kit.look
        val shade = FrameLayout(this).apply { setBackgroundColor(0xAA000000.toInt()); setOnClickListener { closeMenu() } }
        val sheet = kit.column().apply { isClickable = true; background = kit.shape(look.card, 20f); kit.pad(this, 20, 20, 20, 20); setPadding(paddingLeft, paddingTop, paddingRight, paddingBottom + insets.bottom) }
        sheet.addView(kit.text(app.name + if (app.isWork) " (Work)" else "", 26f, face = look.narrowBold))
        sheet.addView(kit.text("Show in category", 14f, look.soft).apply { kit.pad(this, 0, 14, 0, 0) })
        for (line in Apps.BOXES.keys.chunked(3)) {
            val row = kit.row()
            line.forEachIndexed { index, box ->
                val isOn = app.box == box
                val button = kit.text(box, 15f, if (isOn) look.onAccent else look.ink).apply { gravity = Gravity.CENTER }
                kit.pressable(button, kit.shape(if (isOn) look.accent else look.page)) { apps.move(app, box); closeMenu(); refreshPages() }
                row.addView(button, kit.size(0, FILL, 1f).apply { if (index > 0) marginStart = look.px(8) })
            }
            sheet.addView(row, kit.size(FILL, 44).apply { topMargin = look.px(8) })
        }
        val isFav = apps.isFav(app)
        val isFull = !isFav && apps.favs.size >= Store.MAX_FAVS
        val favourite = kit.text(if (isFav) "Remove from favourites" else if (isFull) "Favourites are full. Remove one first." else "Add to favourites", look.mid, look.onAccent, look.medium).apply { gravity = Gravity.CENTER }
        kit.pressable(favourite, kit.shape(look.accent)) { if (!isFull) { apps.toggleFav(app); closeMenu(); refreshPages() } }
        if (isFull) favourite.alpha = .6f
        sheet.addView(favourite, kit.size(FILL, 50).apply { topMargin = look.px(16) })
        val row = kit.row()
        listOf<Pair<String, () -> Unit>>(
            "App info" to { launcherApps.startAppDetailsActivity(app.component, app.user, null, null) },
            "Uninstall" to { quick.open(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageId}")).putExtra(Intent.EXTRA_USER, app.user)) },
        ).forEachIndexed { index, (name, action) ->
            val button = kit.text(name, look.mid, face = look.medium).apply { gravity = Gravity.CENTER }
            kit.pressable(button, kit.shape(look.page)) { closeMenu(); action() }
            row.addView(button, kit.size(0, FILL, 1f).apply { if (index > 0) marginStart = look.px(8) })
        }
        sheet.addView(row, kit.size(FILL, 48).apply { topMargin = look.px(8) })
        shade.addView(sheet, FrameLayout.LayoutParams(FILL, WRAP, Gravity.BOTTOM))
        // Negative margins carry the shade under the status and navigation bars.
        root.addView(shade, FrameLayout.LayoutParams(FILL, FILL).apply { setMargins(-insets.left, -insets.top, -insets.right, -insets.bottom) })
        menuView = shade
    }
    private fun closeMenu() { menuView?.let(root::removeView); menuView = null }
    private fun refreshPages() { homePage?.showFavs(); if (tab == "boxes") boxPage?.build(); listPage?.refresh() }
    // endregion

    /** Left and right change the page, up opens all apps. */
    @SuppressLint("ViewConstructor")
    private inner class SwipeLayout(context: Context) : FrameLayout(context) {
        private var startX = 0f
        private var startY = 0f
        private val slop = ViewConfiguration.get(context).scaledTouchSlop * 2

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            if (page.isNotEmpty() || menuView != null) return false
            if (event.actionMasked == MotionEvent.ACTION_DOWN) { startX = event.x; startY = event.y }
            return event.actionMasked == MotionEvent.ACTION_MOVE && maxOf(abs(event.x - startX), abs(event.y - startY)) > slop
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (page.isNotEmpty() || menuView != null) return false
            if (event.actionMasked == MotionEvent.ACTION_DOWN) { startX = event.x; startY = event.y }
            if (event.actionMasked != MotionEvent.ACTION_UP) return true
            val moveX = event.x - startX
            val moveY = event.y - startY
            val least = kit.look.px(60f)
            if (abs(moveX) > abs(moveY)) { if (abs(moveX) > least) showTab(if (moveX < 0) "boxes" else "home") } else if (moveY < -least) show("all")
            return true
        }
    }

    private companion object {
        private const val MIN_BOTTOM = 16
        const val PICK_CONTACT = 1
        const val ASK = 2
        val LIST_PAGES = setOf("all", "search", "favs")
    }
}
