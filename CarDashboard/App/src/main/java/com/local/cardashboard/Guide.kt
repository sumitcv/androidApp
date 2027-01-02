package com.local.cardashboard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Leads the driver to one place: finds the way, follows it, speaks, and finds a new way after a wrong turn. */
class Guide(private val context: Context, private val drive: DriveSource, private val onChange: () -> Unit, private val onEnd: (End) -> Unit) {
    enum class End { Arrived, NoWay }
    var target: Spot? = null; private set
    var tracker: RouteTracker? = null; private set
    var isLost = false; private set
    private var kind = Kind.Car
    private var caller = TurnCaller()
    private var isFinding = false; private var askedAt = 0L; private var pause = FIRST_PAUSE; private var isStarted = false
    private var turn = 0 // tells an old answer from a new one
    private val speaker = Speaker(context)
    var isSilent = false
        set(value) { field = value; if (value) speaker.stop() }

    val isOn get() = target != null
    /** The way is found and waits for the Start button. */
    val isReady get() = tracker != null && !isStarted
    /** On the way: turns are shown and spoken. */
    val isDriving get() = tracker != null && isStarted
    val metersLeft get() = tracker?.let { it.route.meters - it.done } ?: 0.0
    val secondsLeft get() = tracker?.let { it.route.getSecondsLeft(it.done) } ?: 0.0

    fun start(spot: Spot, kind: Kind) {
        val here = drive.position ?: return
        stop(); target = spot; this.kind = kind
        ask(here.latitude, here.longitude)
    }
    fun stop() {
        if (!isOn) return
        turn++; target = null; tracker = null; isLost = false; isFinding = false; isStarted = false; pause = FIRST_PAUSE
        speaker.close(); context.stopService(Intent(context, GuideService::class.java)); onChange()
    }

    private fun ask(latitude: Double, longitude: Double) {
        val spot = target ?: return; val mine = ++turn
        isFinding = true; askedAt = SystemClock.elapsedRealtime(); onChange()
        val heading = drive.heading.takeIf { drive.hasHeading && (drive.speed ?: 0.0) > 10 }
        Finder.findRoute(kind, latitude, longitude, heading, spot) { route ->
            if (mine != turn || target !== spot) return@findRoute
            isFinding = false
            val isFirst = tracker == null
            if (route == null) {
                if (isFirst) { target = null; onChange(); onEnd(End.NoWay) } else { pause = minOf(pause * 2, LONGEST_PAUSE); onChange() }
                return@findRoute
            }
            pause = FIRST_PAUSE; tracker = RouteTracker(route); caller = TurnCaller(); isLost = false
            if (isFirst) {
                if ((drive.speed ?: 0.0) > MOVING) begin() // already driving: nothing to press
                else say("रास्ता मिल गया। ${speakDistance(route.meters, true)}, लगभग ${speakTime(secondsLeft, true)}। चलने के लिए Start दबाएँ", "Way found. ${speakDistance(route.meters, false)}, about ${speakTime(secondsLeft, false)}. Press Start to go")
            } else say("नया रास्ता", "New way")
            onChange()
        }
    }

    /** The Start button. */
    fun begin() {
        val current = tracker ?: return; if (isStarted) return
        isStarted = true; startService(); caller = TurnCaller()
        val next = current.next; val away = next.at - current.done
        say("चलिए। " + if (away < 30) sayInHindi(TurnCaller.Call(next, null, null)) else "${speakDistance(away, true)} सीधे चलें, फिर ${next.turn.hindi}", "Let's go. " + if (away < 30) sayInEnglish(TurnCaller.Call(next, null, null)) else "Go straight for ${speakDistance(away, false)}, then ${next.turn.english.lowercase()}")
        caller.skip(current); onChange()
    }

    /** After each GPS reading, also while another app is in front. */
    fun move() {
        val current = tracker ?: return; val here = drive.position ?: return; val speed = drive.speed ?: return
        if (!isStarted) { if (speed > MOVING) begin() else return }
        when (current.move(here.latitude, here.longitude, speed, drive.heading.takeIf { drive.hasHeading }, here.accuracy)) {
            RouteTracker.State.Arrived -> { say("आप पहुँच गए", "You have arrived"); val last = speaker; turn++; target = null; tracker = null; isLost = false; isStarted = false; last.closeWhenDone(); context.stopService(Intent(context, GuideService::class.java)); onEnd(End.Arrived) }
            RouteTracker.State.Lost -> { isLost = true; if (!isFinding && speed > 3 && SystemClock.elapsedRealtime() - askedAt > pause) ask(here.latitude, here.longitude) }
            RouteTracker.State.Following -> { isLost = false; caller.check(current, speed)?.let { say(sayInHindi(it), sayInEnglish(it)) } }
        }
    }
    private fun say(hindi: String, english: String) { spoken = hindi; if (!isSilent) speaker.say(hindi, english) }
    var spoken = ""; private set

    private fun startService() {
        try { context.startForegroundService(Intent(context, GuideService::class.java).putExtra(GuideService.NAME, target?.name)) } catch (error: RuntimeException) { /* then it guides only while the app is in front */ }
    }
    private fun speakDistance(meters: Double, isHindi: Boolean) = if (meters < 1000) "${roundMeters(meters)} ${if (isHindi) "मीटर" else "metres"}" else "${formatNumber(roundMeters(meters) / 1000.0)} ${if (isHindi) "किलोमीटर" else "kilometres"}"
    private fun speakTime(seconds: Double, isHindi: Boolean): String { val minutes = maxOf(1, Math.round(seconds / 60).toInt()); val hours = minutes / 60
        return (if (hours > 0) "$hours ${if (isHindi) "घंटा" else "hours"} " else "") + "${minutes % 60} ${if (isHindi) "मिनट" else "minutes"}" }

    companion object { private const val MOVING = 12.0; private const val FIRST_PAUSE = 8_000L; private const val LONGEST_PAUSE = 60_000L }
}

/** The phone's own voice. Music gets quieter while it speaks. */
class Speaker(private val context: Context) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(sound).build()
    private var voice: TextToSpeech? = null; private var isReady = false; private var isHindi = true; private var waiting: Pair<String, String>? = null
    private var isClosing = false

    fun say(hindi: String, english: String) {
        isClosing = false
        if (voice == null) { waiting = hindi to english; voice = TextToSpeech(context.applicationContext) { if (it == TextToSpeech.SUCCESS) prepare() }; return }
        if (!isReady) { waiting = hindi to english; return }
        audio.requestAudioFocus(focus); voice?.speak(if (isHindi) hindi else english, TextToSpeech.QUEUE_FLUSH, null, "turn")
    }
    private fun prepare() {
        val current = voice ?: return
        isHindi = current.setLanguage(Locale("hi", "IN")) >= TextToSpeech.LANG_AVAILABLE
        if (!isHindi) current.setLanguage(Locale.ENGLISH)
        current.setAudioAttributes(sound)
        current.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) = finish()
            override fun onStop(id: String?, interrupted: Boolean) = Unit
            @Deprecated("Old name of the same call") override fun onError(id: String?) = finish()
        })
        isReady = true; waiting?.let { waiting = null; say(it.first, it.second) }
    }
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private fun finish() { main.post { audio.abandonAudioFocusRequest(focus); if (isClosing) close() } }
    fun stop() { waiting = null; voice?.stop(); audio.abandonAudioFocusRequest(focus) }
    fun closeWhenDone() { if (voice?.isSpeaking == true || waiting != null) isClosing = true else close() }
    fun close() { stop(); voice?.shutdown(); voice = null; isReady = false; isClosing = false }
}

/** Keeps GPS and the voice running while another app, such as the music player, is in front. Runs only during guidance. */
class GuideService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("guide", "Showing the way", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this, "guide").setSmallIcon(R.drawable.icon_maps).setContentTitle("On the way to ${intent?.getStringExtra(NAME) ?: "your place"}").setContentText("Tap to open Car Dashboard").setContentIntent(open).setOngoing(true).build()
        try { if (Build.VERSION.SDK_INT >= 29) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(1, note) } catch (error: RuntimeException) { stopSelf() }
        return START_NOT_STICKY
    }
    companion object { const val NAME = "name" }
}
