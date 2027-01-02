package com.local.cardashboard

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Draws the real app into App/build/Screens, and checks that no text or button is cut off. */
@RunWith(RobolectricTestRunner::class)
abstract class ScreenTest {
    private var pace: Float? = null
    private var place = 28.47 to 77.05
    private val problems = ArrayList<String>()
    private val kept = File("build/Tiles")
    private fun fill(kind: Kind) {
        val car = Vehicle(1, Kind.Car, "Swift", "Petrol", 33, 33).apply {
            trip = Trip(18_400.0, 2_040_000, 78.0, System.currentTimeMillis()); fuelLogs = listOf(FuelLog("Petrol", 48_210.0, 32.5, 3120.0, "Indian Oil, Sector 29", "2026-12-28T18:10"), FuelLog("Petrol", 47_700.0, 30.0, 2880.0, "HP, NH 48", "2026-12-15T09:10"), FuelLog("Petrol", 47_180.0, 28.0, 2690.0, "Bharat Petroleum", "2026-12-02T09:10"))
            papers = mapOf(PaperKind.Insurance to Paper(LocalDate.now().plusDays(120).toString(), "ICICI Lombard"), PaperKind.PUC to Paper(LocalDate.now().plusDays(6).toString(), ""), PaperKind.Service to Paper(LocalDate.now().minusDays(4).toString(), "")); paperNoticeDay = LocalDate.now().toString()
        }
        val bike = Vehicle(2, Kind.Bike, "Metore 350", "Petrol", 28, 32).apply { paperNoticeDay = LocalDate.now().toString() }
        Store.vehicles = listOf(car, bike); Store.currentId = if (kind == Kind.Car) 1 else 2
        Store.places = (1..40).map { Place(it, PlaceKind.entries[it % 5], if (it % 3 == 0) "" else "Sharma Sweets $it", if (it % 4 == 0) "Good samosa" else "", "MG Road, Gurugram", 28.47 + it * .01, 77.05, "2026-12-28T18:10") }
        Store.home = Anchor("Sector 45, Gurugram", 0.0, 0.0); Store.work = null; Store.isWarm = false; Store.reminderDays = 30
    }
    private fun idle() { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300)) }
    protected fun run(name: String, palette: String, kind: Kind = Kind.Car, speed: Float = 62f, work: (MainActivity, (String) -> Unit) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION); shadowOf(app.getSystemService(LocationManager::class.java)).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        kept.mkdirs(); val cache = File(app.cacheDir, "Tiles"); kept.copyRecursively(cache, true)
        fill(kind); Store.palette = palette
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup(); val activity = controller.get(); idle()
        fun drive() = activity.drive.use(Location(LocationManager.GPS_PROVIDER).apply { latitude = place.first; longitude = place.second; this.speed = (pace ?: speed) / 3.6f; bearing = 40f; accuracy = 5f; elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() })
        work(activity) { screen ->
            drive(); idle()
            val root = activity.findViewById<ViewGroup>(android.R.id.content)
            fun draw(): Bitmap { root.measure(View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY)); root.layout(0, 0, root.width, root.height); return Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) } }
            draw()
            if (screen in listOf("Home", "Maps", "GuideWhole", "GuideMaps", "GuideHome")) { Thread.sleep(1500); idle(); drive() }
            val picture = draw()
            File("build/Screens").mkdirs(); File("build/Screens/$name$screen.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            check(root, "$name$screen", activity.kit.px(44))
        }
        cache.copyRecursively(kept, true)
        controller.pause().stop().destroy()
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
    private fun check(view: View, where: String, smallest: Int) {
        if (view.visibility != View.VISIBLE) return
        if (view is TextView && view.text.isNotEmpty() && view.layout != null) {
            val isCut = (0 until view.layout.lineCount).any { view.layout.getEllipsisCount(it) > 0 }
            val isLow = view.height < view.layout.height * .9 && view.width > 0
            if (!view.text.startsWith("Kesariya") && isCut || isLow || view.width == 0) problems += "$where: \"${view.text}\" ${if (isCut) "shortened" else "squeezed ${view.width}x${view.height}"}" // a long song name may end with dots
        }
        if (view.isClickable && view.hasOnClickListeners() && (view.width < smallest || view.height < smallest)) problems += "$where: small button ${view.contentDescription ?: (view as? TextView)?.text} ${view.width}x${view.height}"
        val parent = view.parent
        if (parent is ViewGroup && parent !is android.widget.ScrollView && parent !is android.widget.ListView && view !is android.widget.ScrollView && parent.id != android.R.id.content && view.parent.parent !is android.widget.ListView &&
            (view.bottom > parent.height + 2 || view.right > parent.width + 2)) problems += "$where: ${(view as? TextView)?.text ?: view.javaClass.simpleName} sticks out of its box, ${view.right}x${view.bottom} in ${parent.width}x${parent.height}"
        if (view is ViewGroup) for (index in 0 until view.childCount) check(view.getChildAt(index), where, smallest)
    }
    protected val everything: (MainActivity, (String) -> Unit) -> Unit = { activity, shoot ->
        Tab.entries.filter { it != Tab.Air || activity.vehicle.kind == Kind.Car }.forEach { activity.openTab(it); shoot(it.name) }
        activity.openPlaces(); shoot("Places")
        activity.openTab(Tab.Home)
        activity.showControls(); shoot("Controls"); activity.showColours(); shoot("Colours"); activity.showTyres(); shoot("Tyres"); activity.showVehicles(); shoot("Vehicles"); activity.showVehicleForm(null); shoot("VehicleForm")
        activity.showPaperForm(PaperKind.PUC); shoot("PaperForm"); activity.showPlaceForm(Store.places[0]); shoot("PlaceForm"); activity.editAnchor(1); shoot("Anchor"); activity.closeSheet()
        Finder.fetch = { address, _ -> if ("valhalla" in address) javaClass.getResource("/RouteDelhi.json")!!.readText() else error("") }
        place = 28.6318 to 77.2166; activity.openTab(Tab.Maps); pace = 0f; shoot("Start"); activity.guideTo(Spot("Humayun's Tomb", "", 28.5933, 77.2507)); repeat(8) { Thread.sleep(40); idle() }; shoot("GuideWhole"); activity.guide.begin(); pace = null
        place = 28.62 to 77.2252; val route = activity.guide.tracker!!.route; val middle = (0 until route.size).first { route.along[it] > 2450 }; place = route.latitudes[middle] to route.longitudes[middle]; shoot("GuideMaps"); activity.openTab(Tab.Home); shoot("GuideHome"); activity.stopGuide(); place = 28.47 to 77.05; shoot("After")
        activity.showSpots("Where to?", listOf(Spot("Humayun's Tomb", "Mathura Road, Nizamuddin East, Delhi", 28.5933, 77.2507), Spot("Indian Oil", "Hanuman Lane, Connaught Place", 28.64, 77.21))) {}; shoot("Spots"); activity.closeSheet()
        repeat(30) { idle() } // the last message goes away
        playSong(activity.application, android.media.session.PlaybackState.STATE_PLAYING); activity.song.start(); activity.openTab(Tab.Media); shoot("SongMedia"); activity.openTab(Tab.Home); shoot("SongHome")
        activity.say("Place saved", "Add name" to {}, "Undo" to {}); shoot("Message")
    }
}

class PhoneScreenTest : ScreenTest() {
    @Test @Config(qualifiers = "w424dp-h946dp-port-408dpi") fun phoneTall() = run("PhoneTall", "highway", work = everything)
    @Test @Config(qualifiers = "w946dp-h424dp-land-408dpi") fun phoneWide() = run("PhoneWide", "gold", work = everything)
}

class TabletScreenTest : ScreenTest() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi") fun tabletWide() = run("TabletWide", "highway", work = everything)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-mdpi") fun tabletTall() = run("TabletTall", "ocean", work = everything)
}

class TabA8ScreenTest : ScreenTest() {
    @Test @Config(qualifiers = "w1097dp-h686dp-land-280dpi") fun tabA8Wide() = run("TabA8Wide", "highway", work = everything)
}

class BikeScreenTest : ScreenTest() {
    @Test @Config(qualifiers = "w424dp-h946dp-port-408dpi") fun bikeTall() = run("BikeTall", "gold", Kind.Bike, 72f, everything)
    @Test @Config(qualifiers = "w960dp-h600dp-land-mdpi") fun smallTablet() = run("SmallTablet", "eink", Kind.Bike, 41f, everything)
}
