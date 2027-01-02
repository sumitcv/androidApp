package com.local.cardashboard

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** A tile that opens another app. [ids] are tried first, then an installed app whose name contains [word]. */
class AppTile(val name: String, val icon: Int, val color: Int, val ids: List<String> = emptyList(), val word: String = name, val intent: Intent? = null)

private val BLUE = 0xFF2456B8.toInt()
private val GREEN = 0xFF157A3C.toInt()
private val RED = 0xFFC4261D.toInt()
private val SPOTIFY = AppTile("Spotify", R.drawable.icon_headphones, GREEN, listOf("com.spotify.music"))
private val YT_MUSIC = AppTile("YT Music", R.drawable.icon_play, RED, listOf("com.google.android.apps.youtube.music"))
private val MAPS = AppTile("Google Maps", R.drawable.icon_maps, 0xFF14694B.toInt(), listOf("com.google.android.apps.maps"), "Maps")
private val PHONE = AppTile("Phone", R.drawable.icon_phone, BLUE, intent = Intent(Intent.ACTION_DIAL))
private val CAMERA = AppTile("Dashcam", R.drawable.icon_camera, 0xFF5B4B9A.toInt(), listOf("com.local.drivepulsecam", "com.local.drivepulse"), "cam")
private fun listen(last: AppTile) = listOf(SPOTIFY, YT_MUSIC, AppTile("Amazon Music", R.drawable.icon_media, 0xFF0B6E8F.toInt(), listOf("com.amazon.mp3")),
    AppTile("FM Radio", R.drawable.icon_radio, 0xFFA65A00.toInt(), word = "radio"), AppTile("JioSaavn", R.drawable.icon_media, 0xFF14694B.toInt(), listOf("com.jio.media.jiobeats")), last)
fun getListenTiles(kind: Kind) = listen(AppTile(if (kind == Kind.Bike) "Bluetooth helmet" else "Bluetooth", R.drawable.icon_bluetooth, BLUE, intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
val WATCH_TILES = listOf(AppTile("YouTube", R.drawable.icon_play, RED, listOf("com.google.android.youtube")), AppTile("Netflix", R.drawable.icon_film, 0xFF8E1218.toInt(), listOf("com.netflix.mediaclient")),
    AppTile("Prime Video", R.drawable.icon_screen, 0xFF0B6E8F.toInt(), listOf("com.amazon.avod.thirdpartyclient")), AppTile("Gallery", R.drawable.icon_folder, 0xFF5B4B9A.toInt(), listOf("com.google.android.apps.photos"), "gallery"))
fun getAppTiles(kind: Kind) = if (kind == Kind.Bike) listOf(MAPS, PHONE, AppTile("Weather", R.drawable.icon_sun, 0xFF0B6E8F.toInt()), CAMERA, SPOTIFY, YT_MUSIC)
else listOf(MAPS, PHONE, AppTile("WhatsApp", R.drawable.icon_chat, GREEN, listOf("com.whatsapp", "com.whatsapp.w4b")), CAMERA, SPOTIFY, YT_MUSIC)

class AppLinks(private val activity: Activity, private val say: (String) -> Unit) {
    fun open(tile: AppTile) {
        val manager = activity.packageManager
        val found = tile.intent ?: tile.ids.firstNotNullOfOrNull { manager.getLaunchIntentForPackage(it) } ?: findByName(tile.word)
        if (found != null && start(found)) return
        say("${tile.name} is not installed here")
    }
    private fun findByName(word: String): Intent? {
        val manager = activity.packageManager
        val apps = manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val match = apps.firstOrNull { it.activityInfo.packageName != activity.packageName && it.loadLabel(manager).contains(word, ignoreCase = true) } ?: return null
        return manager.getLaunchIntentForPackage(match.activityInfo.packageName)
    }
    fun start(intent: Intent) = try { activity.startActivity(intent); true } catch (error: ActivityNotFoundException) { false } catch (error: SecurityException) { false }

    /** Only for when the app finds no way itself: opens Google Maps with the way already set. A bike gets the two-wheeler route. */
    fun navigate(query: String, kind: Kind) {
        val target = Uri.encode(query)
        val guide = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$target" + if (kind == Kind.Bike) "&mode=l" else "")).setPackage("com.google.android.apps.maps")
        if (!start(guide) && !start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$target&travelmode=driving")))) say("Google Maps is not installed here")
    }
}
