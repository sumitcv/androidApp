package com.routefinderx.app

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class HTTPStatusException(val status: Int) : IOException("Server answered $status")

object NetworkClient {
    private const val TIMEOUT_MILLIS = 15_000

    // The OpenStreetMap-based servers ask each app to identify itself.
    private const val USER_AGENT = "RouteFinderX/1.0 (Android)"

    suspend fun getJSON(address: String): JSONObject = withContext(Dispatchers.IO) {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw HTTPStatusException(connection.responseCode)
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}
