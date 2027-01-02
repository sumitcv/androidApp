package com.local.cardashboard

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.Manifest
import android.app.Application
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/** Uses the app the way a person does: tapping, typing, swiping and turning the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h946dp-port-408dpi")
class UseTest {
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()
    private val root get() = activity.findViewById<ViewGroup>(android.R.id.content)
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun clean() { Store.vehicles = emptyList(); Store.places = emptyList(); Store.home = null; Store.work = null; Store.palette = "highway"; Store.currentId = 0; Store.isWarm = false; Store.reminderDays = 30; Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "")
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION); shadowOf(app.getSystemService(LocationManager::class.java)).setProviderEnabled(LocationManager.GPS_PROVIDER, true) }
    private fun open() { controller = Robolectric.buildActivity(MainActivity::class.java).setup(); idle() }
    private fun idle(millis: Long = 300) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    private fun all(view: View = root): List<View> = if (view.visibility != View.VISIBLE) emptyList() else listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    private fun has(words: String) = all().any { it is TextView && it.text.toString().contains(words) }
    private fun tap(words: String) {
        val found = all().last { it.contentDescription?.toString() == words || it is TextView && it !is EditText && it.text.toString() == words }
        var target: View = found; while (!target.hasOnClickListeners()) target = target.parent as View
        target.performClick(); idle()
    }
    private fun type(vararg words: String) { val fields = all().filterIsInstance<EditText>(); words.forEachIndexed { index, word -> fields[index].setText(word) } }
    private fun drive(speed: Float, latitude: Double = 28.47) { activity.drive.use(Location(LocationManager.GPS_PROVIDER).apply { this.latitude = latitude; longitude = 77.05; this.speed = speed / 3.6f; bearing = 90f; accuracy = 5f; elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() }); idle(100) }
    private fun name(words: String) { Store.vehicles = listOf(Vehicle(1, Kind.Car, words, "Petrol", 33, 33)) }

    @Test fun firstStartAsksForTheVehicle() {
        open(); assertTrue(has("Your car or bike"))
        tap("Save"); assertTrue(has("Give it a name first"))
        tap("Bike or scooter"); type("Metore 350"); tap("Save")
        assertEquals(1, Store.vehicles.size); assertEquals("Metore 350", activity.vehicle.name); assertEquals(Kind.Bike, activity.vehicle.kind); assertFalse(has("Air")); assertFalse(has("Your car or bike"))
    }
    @Test fun theSongIsShownOnceAllowed() {
        name("Swift"); open(); activity.openTab(Tab.Media); idle(); assertTrue(has("Song name is off")); assertFalse(has("No music yet")); tap("Show song names"); assertTrue(has("Turn on the switch"))
        controller.pause().stop(); val song = playSong(app, PlaybackState.STATE_PLAYING); controller.restart().start().resume(); idle(1500)
        assertTrue(has("Kesariya Balam")); assertTrue(has("Folk Singers")); assertTrue(has("Songs of the Road")); assertFalse(has("Show song names")); assertNotNull(activity.song.art); assertTrue(activity.song.isPlaying)
        // Pausing keeps the name on the screen.
        shadowOf(song).setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 65_000, 1f).build()); idle(1500)
        assertTrue(has("Kesariya Balam")); assertFalse(has("No music yet")); assertFalse(activity.song.isPlaying); activity.openTab(Tab.Home); idle(); assertTrue(has("Kesariya Balam"))
    }
    @Test fun firstStartCanBeSkipped() { open(); tap("Close"); assertEquals("My car", activity.vehicle.name); assertFalse(has("Your car or bike")); activity.rebuild(); idle(); assertFalse(has("Your car or bike")) }
    @Test fun turningThePhoneKeepsTheScreen() {
        name("Swift"); open(); tap("Papers"); assertTrue(has("Remind me before"))
        val window = activity.window.decorView // the test window does not turn by itself
        window.measure(View.MeasureSpec.makeMeasureSpec(2412, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)); window.layout(0, 0, 2412, 1080); shadowOf(Looper.getMainLooper()).runOneTask(); shadowOf(Looper.getMainLooper()).runOneTask()
        assertTrue("built sideways", activity.kit.isWide); assertTrue(has("Remind me before"))
    }
    @Test fun placeIsSavedOnceNamedAndDeletedWithUndo() {
        name("Swift"); open()
        tap("Save this place"); assertEquals(0, Store.places.size); assertTrue(has("No GPS signal"))
        drive(40f); tap("Save this place"); tap("Save this place"); assertEquals(1, Store.places.size); assertEquals(28.47, Store.places[0].latitude, 0.0)
        tap("Add name"); tap("Food"); type("Sharma Sweets", "Good samosa"); tap("Save"); assertEquals("Sharma Sweets", Store.places[0].name); assertEquals(PlaceKind.Food, Store.places[0].kind)
        activity.openPlaces(); idle(); assertTrue(has("1 saved"))
        activity.showPlaceForm(Store.places[0]); idle(); tap("Delete"); assertEquals(0, Store.places.size); assertTrue(has("No places yet")); tap("Undo"); assertEquals("Sharma Sweets", Store.places[0].name)
    }
    @Test fun fuelIsCheckedSavedAndUndone() {
        name("Swift"); open(); tap("Fuel"); activity.openTab(Tab.Fuel); idle()
        tap("Save fill-up"); assertTrue(has("Fill in odometer"))
        type("10000", "30", "3000", "HP"); tap("Save fill-up"); type("10500", "25", "2600"); tap("Save fill-up")
        assertEquals(2, activity.vehicle.fuelLogs.size); assertTrue(has("20.0")); assertEquals("HP", activity.vehicle.fuelLogs[0].pump)
        type("10500", "5", "100"); tap("Save fill-up"); assertTrue(has("already saved")); assertEquals(2, activity.vehicle.fuelLogs.size)
        type("10900", "20", "100"); tap("Save fill-up"); tap("Undo"); assertEquals(2, activity.vehicle.fuelLogs.size)
    }
    @Test fun vehiclesKeepTheirOwnData() {
        name("Swift"); Store.vehicles[0].papers = mapOf(PaperKind.PUC to Paper(LocalDate.now().plusDays(5).toString(), "")); open(); assertTrue(has("Swift: PUC, 5 days left"))
        tap("Change car or bike, Swift"); tap("Add a car or bike"); tap("Bike or scooter"); type("Pulsar"); tap("Save"); assertEquals("Pulsar", activity.vehicle.name); assertTrue(activity.vehicle.papers.isEmpty()); assertEquals(60, activity.vehicle.limit)
        activity.showVehicleForm(activity.vehicle); idle(); tap("Delete Pulsar"); assertEquals("Swift", activity.vehicle.name); tap("Undo"); assertEquals("Pulsar", activity.vehicle.name); assertEquals(2, Store.vehicles.size)
    }
    @Test fun swipeTurnsThePageAndTheSpeedGoesAwayWithoutSignal() {
        name("Swift"); open(); drive(62f); assertTrue(has("62"))
        idle(6000); assertFalse(has("62")); assertTrue(has("Waiting for GPS"))
        val y = root.height * .22f; val start = SystemClock.uptimeMillis()
        fun touch(action: Int, x: Float, after: Long) { MotionEvent.obtain(start, start + after, action, x, y, 0).also { root.dispatchTouchEvent(it); it.recycle() } }
        touch(MotionEvent.ACTION_DOWN, 900f, 0); for (step in 1..8) touch(MotionEvent.ACTION_MOVE, 900f - step * 80, step * 16L); touch(MotionEvent.ACTION_UP, 260f, 140); idle(600)
        assertTrue(has("Saved places"))
        controller.pause().stop(); val kept = Store.write().toString(); controller.restart().start().resume(); idle(); assertTrue(has("Saved places")); assertEquals(kept, Store.write().toString())
    }
    @Test fun everyColourOpensOnEveryPage() {
        name("Swift"); open(); Store.isWarm = true
        PALETTES.forEach { palette -> Store.palette = palette.id; activity.rebuild(); Tab.entries.forEach { activity.openTab(it); idle(20) } }
        activity.openTab(Tab.Home); @Suppress("DEPRECATION") activity.showColours(); idle(); @Suppress("DEPRECATION") activity.onBackPressed(); assertFalse(has("Blue light cut"))
    }
    @Test fun iconCanBeDrawn() {
        name("Swift"); open(); val icon = activity.getDrawable(R.drawable.app_icon)!!; icon.setBounds(0, 0, 432, 432)
        val picture = android.graphics.Bitmap.createBitmap(432, 432, android.graphics.Bitmap.Config.ARGB_8888); icon.draw(android.graphics.Canvas(picture))
        java.io.File("build/Screens").mkdirs(); java.io.File("build/Screens/Icon.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private val places = """{"features":[{"properties":{"name":"Humayun's Tomb","street":"Mathura Road","city":"Delhi"},"geometry":{"coordinates":[77.2507,28.5933]}}]}"""
    private fun work(seconds: Int = 2) { repeat(seconds * 10) { Thread.sleep(20); idle(20) } }
    private fun standAt(route: Route, index: Int, speed: Float) { activity.drive.use(Location(LocationManager.GPS_PROVIDER).apply { latitude = route.latitudes[index]; longitude = route.longitudes[index]; this.speed = speed / 3.6f; accuracy = 5f; elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() }); idle(1000) }
    @Test fun theWayIsShownInTheAppUntilArrival() {
        val answer = javaClass.getResource("/RouteDelhi.json")!!.readText(); val route = Route.parse(answer); val asked = java.util.Collections.synchronizedList(ArrayList<String>()); var isOffline = false
        org.robolectric.shadows.ShadowGeocoder.setIsPresent(false)
        Finder.fetch = { address, body -> asked += address + body.orEmpty(); if (isOffline) throw java.io.IOException(); if ("valhalla" in address) answer else places }
        try {
            name("Swift"); open(); standAt(route, 0, 0f);
            tap("Maps"); type("humayun tomb");
            tap("Search"); work();
            assertTrue(asked.toString() + all().filterIsInstance<TextView>().map { it.text }, has("Where to?"));
            assertTrue(has("Mathura Road"))
            tap("Humayun's Tomb"); work();
            assertTrue(activity.guide.isOn);
            assertTrue(activity.guide.spoken, "रास्ता मिल गया" in activity.guide.spoken);
            assertTrue(has("reach "));
            assertFalse(has("Saved places")); assertTrue(activity.guide.isReady); assertNull(shadowOf(app).nextStartedService); tap("Start"); assertTrue(activity.guide.isDriving); assertTrue(activity.guide.spoken, "चलिए" in activity.guide.spoken); assertFalse(has("Press Start"))
            assertTrue(asked.last().contains("\"costing\":\"auto\""));
            assertNull("Google Maps must not open", shadowOf(activity).nextStartedActivity)
            assertEquals("com.local.cardashboard.GuideService", shadowOf(app).nextStartedService.component!!.className)
            standAt(route, 100, 40f);
            assertTrue(activity.guide.metersLeft < route.meters - 1000);
            assertTrue(has("km/h"))
            tap("Home");
            assertTrue(has("reach ")); controller.pause().stop(); val left = activity.guide.metersLeft; standAt(route, 150, 40f);
            assertTrue("goes on behind another app", activity.guide.metersLeft < left)
            controller.restart().start().resume(); idle(); standAt(route, route.size - 1, 10f);
            assertFalse(activity.guide.isOn);
            assertTrue(has("You have arrived at Humayun's Tomb"))
            isOffline = true; activity.guideTo(Spot("X", "", 28.6, 77.2)); work();
            assertFalse(activity.guide.isOn);
            assertTrue(has("No way found"));
            assertTrue(has("Google Maps"))
            isOffline = false;
            tap("Try again"); work();
            assertTrue(activity.guide.isOn);
            tap("Stop showing the way");
            assertFalse(activity.guide.isOn);
            assertTrue(has("Saved places"))
            Store.work = Anchor("Humayun Tomb Delhi", 0.0, 0.0); activity.goTo(1); work();
            assertTrue(has("Which one is Work?"));
            tap("Humayun's Tomb"); work();
            assertTrue(activity.guide.isOn);
            assertEquals(28.5933, Store.work!!.latitude, 0.0)
        } finally { activity.guide.stop() }
    }
}

/** A music app that plays a song, with access to its name allowed. */
fun playSong(app: Application, state: Int): MediaController {
    Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", ComponentName(app, SongAccess::class.java).flattenToString())
    val cover = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { Canvas(this).apply { drawColor(0xFF7A3B1E.toInt()); drawCircle(150f, 190f, 110f, Paint().apply { color = 0xFFF0B04A.toInt() }) } }
    val song = MediaSession(app, "Music").controller
    shadowOf(song).setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Kesariya Balam, the long desert version").putString(MediaMetadata.METADATA_KEY_ARTIST, "Folk Singers").putString(MediaMetadata.METADATA_KEY_ALBUM, "Songs of the Road").putLong(MediaMetadata.METADATA_KEY_DURATION, 245_000).putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover).build())
    shadowOf(song).setPlaybackState(PlaybackState.Builder().setState(state, 65_000, 1f).build())
    shadowOf(app.getSystemService(MediaSessionManager::class.java)).addController(song)
    return song
}
