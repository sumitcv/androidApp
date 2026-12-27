package com.nearpulse.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.util.Locale

/** Hand-offs to the dialer and Google Maps. */
object IntentActions {
    private const val MAPS_PACKAGE = "com.google.android.apps.maps"

    fun dial(context: Context, phone: String) {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' }))
        launch(context, intent, "No dialer app found")
    }

    /** Turn-by-turn navigation from the current GPS position (Maps uses "my location" as the start). */
    fun navigate(context: Context, place: Place) {
        val coords = String.format(Locale.US, "%.6f,%.6f", place.lat, place.lng)
        val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$coords&mode=d")).setPackage(MAPS_PACKAGE)
        if (tryStart(context, nav)) return
        val web = Uri.parse(
            "https://www.google.com/maps/dir/?api=1&destination=$coords" +
                "&destination_place_id=${Uri.encode(place.id)}&travelmode=driving"
        )
        launch(context, Intent(Intent.ACTION_VIEW, web), "No maps app found")
    }

    /** Opens the place itself in Google Maps (reviews, photos). */
    fun openInMaps(context: Context, place: Place) {
        val coords = String.format(Locale.US, "%.6f,%.6f", place.lat, place.lng)
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$coords?q=$coords(${Uri.encode(place.name)})")).setPackage(MAPS_PACKAGE)
        if (tryStart(context, geo)) return
        val web = Uri.parse("https://www.google.com/maps/search/?api=1&query=$coords&query_place_id=${Uri.encode(place.id)}")
        launch(context, Intent(Intent.ACTION_VIEW, web), "No maps app found")
    }

    private fun tryStart(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    private fun launch(context: Context, intent: Intent, failMessage: String) {
        if (!tryStart(context, intent)) Toast.makeText(context, failMessage, Toast.LENGTH_SHORT).show()
    }
}
