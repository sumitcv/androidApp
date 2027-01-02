package com.local.cardashboard

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent

/** Only here because Android ties "which song is playing" to this access. It reads no notifications. */
class SongAccess : NotificationListenerService()

/** Shows and controls whatever music app is playing, and the sound level. */
class SongLink(private val context: Context, private val onChange: () -> Unit) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val sessions = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val access = ComponentName(context, SongAccess::class.java)
    private var controller: MediaController? = null
    private var isRunning = false
    var title = ""; private set
    var artist = ""; private set
    var album = ""; private set
    var art: Bitmap? = null; private set
    var duration = 0L; private set

    val hasAccess get() = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")?.split(":")?.any { ComponentName.unflattenFromString(it) == access } == true
    val isPlaying get() = controller?.playbackState?.state?.let { it == PlaybackState.STATE_PLAYING } ?: audio.isMusicActive
    val position: Long get() {
        val state = controller?.playbackState ?: return 0
        val moved = if (state.state == PlaybackState.STATE_PLAYING) ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong() else 0
        return (state.position + moved).coerceIn(0, maxOf(0, duration))
    }

    private val listener = MediaSessionManager.OnActiveSessionsChangedListener { choose(it.orEmpty()) }
    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) { read(metadata); onChange() }
        // Paused or ended: another app may be the one that plays now.
        override fun onPlaybackStateChanged(state: PlaybackState?) { if (state?.state == PlaybackState.STATE_PLAYING) onChange() else look() }
        override fun onSessionDestroyed() = look()
    }
    fun start() {
        if (isRunning || !hasAccess) return
        try { sessions.addOnActiveSessionsChangedListener(listener, access); isRunning = true; look() } catch (error: SecurityException) { /* access was just taken away */ }
    }
    private fun look() { choose(try { sessions.getActiveSessions(access) } catch (error: SecurityException) { emptyList() }) }
    fun stop() {
        if (!isRunning) return
        sessions.removeOnActiveSessionsChangedListener(listener); isRunning = false
        controller?.unregisterCallback(callback); controller = null; art = null
    }
    private fun choose(all: List<MediaController>) {
        val next = all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: all.firstOrNull { it.metadata != null } ?: all.firstOrNull()
        if (next?.sessionToken != controller?.sessionToken) { controller?.unregisterCallback(callback); controller = next; next?.registerCallback(callback) }
        read(next?.metadata); onChange()
    }
    private fun read(data: MediaMetadata?) {
        // Apps fill in different fields; take the first one that says something.
        fun first(vararg keys: String) = keys.firstNotNullOfOrNull { key -> data?.getText(key)?.toString()?.takeIf { it.isNotBlank() } }.orEmpty()
        title = first(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        artist = first(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        album = first(MediaMetadata.METADATA_KEY_ALBUM).takeIf { it != title }.orEmpty()
        duration = data?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0
        val picture = data?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: data?.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: data?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        // Covers can be very large; a small copy is enough and saves memory.
        art = picture?.let { if (maxOf(it.width, it.height) <= 360) it else { val scale = 360f / maxOf(it.width, it.height); Bitmap.createScaledBitmap(it, (it.width * scale).toInt().coerceAtLeast(1), (it.height * scale).toInt().coerceAtLeast(1), true) } }
    }

    /** Play, pause, next and previous work without any access. */
    fun press(key: Int) {
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { audio.dispatchMediaKeyEvent(KeyEvent(it, key)) }
    }
    private val loudest = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    var volume: Int
        get() = Math.round(audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / loudest)
        set(value) { try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(value.coerceIn(0, 100) * loudest / 100f), 0) } catch (error: SecurityException) { /* Do not disturb forbids it */ } }
    /** One step on the device's own scale, so a tap always changes something. */
    fun stepVolume(direction: Int) { try { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (direction > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0) } catch (error: SecurityException) { /* as above */ } }
}
