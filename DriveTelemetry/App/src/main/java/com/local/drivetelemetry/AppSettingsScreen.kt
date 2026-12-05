package com.local.drivetelemetry

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * The Settings tab: the speed alert (limit, beep, offline voice, cooldown), harsh-event detection (sensitivity and
 * sensor calibration), and Auto start/pause. On a wide screen the cards sit in two columns.
 */
@Composable
fun AppSettingsScreen(settings: TripSettings) {
    BoxWithConstraints(Modifier.fillMaxSize().background(AMOLED_BLACK)) {
        val isWide = maxWidth >= WIDE_WIDTH
        if (isWide) {
            Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SpeedAlertCard(settings)
                    AlertSoundCard(settings)
                }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    EventsCard(settings)
                    TripsCard(settings)
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SpeedAlertCard(settings)
                AlertSoundCard(settings)
                EventsCard(settings)
                TripsCard(settings)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

// ---- speed alert limit ---------------------------------------------------------------------------

@Composable
private fun SpeedAlertCard(settings: TripSettings) {
    val limit by settings.speedLimitKmh.collectAsStateWithLifecycle()
    // The slider moves smoothly while dragging; the value is saved when the finger lifts.
    var dragValue by remember(limit) { mutableStateOf(limit.coerceAtLeast(TripSettings.MIN_SPEED_LIMIT_KMH).toFloat()) }

    SettingsCard("SPEED ALERT") {
        SwitchRow(
            label = "Alert when over the limit",
            description = "Beeps and/or speaks when you go faster than the limit below.",
            isChecked = limit > 0,
            onChange = settings::setSpeedAlertEnabled,
        )
        Text(
            text = if (limit > 0) "$limit km/h" else "OFF",
            color = if (limit > 0) AMBER else MUTED_TEXT,
            fontSize = 44.sp,
            fontWeight = FontWeight.Black,
            style = TABULAR,
            modifier = Modifier.padding(vertical = 6.dp),
        )
        SpeedLimitStepper(limit, onAdjust = settings::adjustSpeedLimit, buttonHeight = 52.dp)
        Slider(
            value = dragValue,
            onValueChange = { dragValue = it },
            onValueChangeFinished = { settings.setSpeedLimitKmh(dragValue.toInt()) },
            valueRange = TripSettings.MIN_SPEED_LIMIT_KMH.toFloat()..TripSettings.MAX_SPEED_LIMIT_KMH.toFloat(),
            enabled = limit > 0,
            colors = SliderDefaults.colors(thumbColor = AMBER, activeTrackColor = AMBER),
            modifier = Modifier.padding(top = 8.dp),
        )
        Row(Modifier.fillMaxWidth()) {
            Text("${TripSettings.MIN_SPEED_LIMIT_KMH}", color = MUTED_TEXT, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text("${TripSettings.MAX_SPEED_LIMIT_KMH} km/h", color = MUTED_TEXT, fontSize = 12.sp)
        }
    }
}

// ---- beep, voice, cooldown -----------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertSoundCard(settings: TripSettings) {
    val context = LocalContext.current
    val isBeep by settings.isBeepEnabled.collectAsStateWithLifecycle()
    val isVoice by settings.isVoiceEnabled.collectAsStateWithLifecycle()
    val cooldown by settings.voiceCooldownSeconds.collectAsStateWithLifecycle()
    var dragCooldown by remember(cooldown) { mutableStateOf(cooldown.toFloat()) }

    // A voice engine for the "Test voice" button, alive only while the voice alert is switched on and this tab is open.
    val speaker = remember(isVoice) { if (isVoice) VoiceAlertSpeaker(context) else null }
    DisposableEffect(speaker) { onDispose { speaker?.release() } }
    val voiceStatus by (speaker?.status ?: remember { kotlinx.coroutines.flow.MutableStateFlow(VoiceStatus.STARTING) }).collectAsState()

    SettingsCard("HOW THE ALERT SOUNDS") {
        SwitchRow("Beep", "A short beep every few seconds while you are over the limit.", isBeep, settings::setBeepEnabled)
        SwitchRow(
            label = "Voice (works offline)",
            description = "Says your speed and the limit aloud, using a voice installed on the phone. No internet needed.",
            isChecked = isVoice,
            onChange = settings::setVoiceEnabled,
        )
        if (isVoice) {
            val (statusText, statusColor) = when (voiceStatus) {
                VoiceStatus.STARTING -> "Starting the voice…" to MUTED_TEXT
                VoiceStatus.READY -> "Voice ready." to SAFE_GREEN
                VoiceStatus.NO_OFFLINE_VOICE ->
                    "No English voice that works offline is installed. Install one in the phone's Text-to-speech settings. Until then the beep is used." to AMBER
                VoiceStatus.UNAVAILABLE -> "The phone's voice engine could not start. The beep is used instead." to ALERT_RED
            }
            Text(statusText, color = statusColor, fontSize = 14.sp, modifier = Modifier.padding(vertical = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("TEST VOICE", { speaker?.speak(SpeedAlertPhrase.TEST) }, isEnabled = voiceStatus == VoiceStatus.READY)
                if (voiceStatus == VoiceStatus.NO_OFFLINE_VOICE) {
                    ActionButton("VOICE SETTINGS", { openTextToSpeechSettings(context) }, isSolid = false)
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("REPEAT THE VOICE AT MOST EVERY", color = MUTED_TEXT, fontSize = 12.sp, letterSpacing = 1.sp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StepButton("−5s", 52.dp, { settings.setVoiceCooldownSeconds(cooldown - TripSettings.VOICE_COOLDOWN_STEP_SECONDS) })
                Text(
                    text = "$cooldown s",
                    color = AMBER,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    style = TABULAR,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                StepButton("+5s", 52.dp, { settings.setVoiceCooldownSeconds(cooldown + TripSettings.VOICE_COOLDOWN_STEP_SECONDS) })
            }
            Slider(
                value = dragCooldown,
                onValueChange = { dragCooldown = it },
                onValueChangeFinished = { settings.setVoiceCooldownSeconds(dragCooldown.toInt()) },
                valueRange = TripSettings.MIN_VOICE_COOLDOWN_SECONDS.toFloat()..TripSettings.MAX_VOICE_COOLDOWN_SECONDS.toFloat(),
                colors = SliderDefaults.colors(thumbColor = AMBER, activeTrackColor = AMBER),
            )
            Text("While you stay over the limit the voice repeats after this time, so it does not talk every second.", color = MUTED_TEXT, fontSize = 13.sp)
        }
    }
}

private fun openTextToSpeechSettings(context: Context) {
    val intents = listOf(Intent("com.android.settings.TTS_SETTINGS"), Intent(Settings.ACTION_SETTINGS))
    for (intent in intents) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: ActivityNotFoundException) {
            // Try the next one.
        }
    }
}

// ---- harsh driving events ------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventsCard(settings: TripSettings) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEnabled by settings.isEventDetectionEnabled.collectAsStateWithLifecycle()
    val sensitivity by settings.eventSensitivity.collectAsStateWithLifecycle()
    val useSensor by settings.useMotionSensor.collectAsStateWithLifecycle()
    val noiseFloor by settings.sensorNoiseFloor.collectAsStateWithLifecycle()

    val motionSensor = remember { MotionSensor(context) }
    DisposableEffect(motionSensor) { onDispose { motionSensor.stop() } }
    var isCalibrating by remember { mutableStateOf(false) }
    var calibrationNote by remember { mutableStateOf<String?>(null) }

    SettingsCard("HARSH DRIVING EVENTS") {
        SwitchRow(
            label = "Detect harsh braking, acceleration and sharp turns",
            description = "Logged during trips and shown in the trip details. Nothing is shown on the driving screen.",
            isChecked = isEnabled,
            onChange = settings::setEventDetectionEnabled,
        )
        if (isEnabled) {
            Text("SENSITIVITY", color = MUTED_TEXT, fontSize = 12.sp, letterSpacing = 1.sp, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EventSensitivity.entries.forEach { option ->
                    ActionButton(
                        label = option.label.uppercase(Locale.getDefault()),
                        onClick = { settings.setEventSensitivity(option) },
                        modifier = Modifier.weight(1f),
                        isSolid = option == sensitivity,
                        color = AMBER,
                    )
                }
            }
            Text(
                "High counts gentler braking, acceleration and turns too. Choose Low if you get events on smooth roads.",
                color = MUTED_TEXT,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 6.dp),
            )

            Spacer(Modifier.height(8.dp))
            SwitchRow(
                label = "Confirm with the motion sensor",
                description = if (motionSensor.isAvailable) {
                    "An event counts only if the phone also felt a jolt. Switch off if your mount is very soft."
                } else {
                    "This phone has no motion sensor, so events come from GPS alone."
                },
                isChecked = useSensor && motionSensor.isAvailable,
                onChange = settings::setUseMotionSensor,
                isEnabled = motionSensor.isAvailable,
            )

            if (motionSensor.isAvailable && useSensor) {
                Spacer(Modifier.height(8.dp))
                Text("CALIBRATION", color = MUTED_TEXT, fontSize = 12.sp, letterSpacing = 1.sp)
                Text(
                    "A loose or shaky phone mount makes noise that can look like a jolt. Put the phone in its holder, keep the car " +
                        "still with the engine running, and tap Calibrate. It listens for 5 seconds and raises the bar to match.",
                    color = MUTED_TEXT,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                Text(
                    text = if (noiseFloor > 0f) String.format(Locale.US, "Stored noise level: %.2f m/s²", noiseFloor) else "Not calibrated yet.",
                    color = if (noiseFloor > 0f) SAFE_GREEN else AMBER,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                calibrationNote?.let { Text(it, color = Color(0xFFB0BEC5), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp)) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    ActionButton(
                        label = if (isCalibrating) "LISTENING… KEEP STILL" else "CALIBRATE (5 s)",
                        onClick = {
                            isCalibrating = true
                            calibrationNote = null
                            scope.launch {
                                val measured = motionSensor.measureNoiseFloor()
                                isCalibrating = false
                                if (measured == null) {
                                    calibrationNote = "No readings came from the sensor. Try again."
                                } else {
                                    settings.setSensorNoiseFloor(measured.toFloat())
                                    calibrationNote = String.format(Locale.US, "Measured %.2f m/s² and stored.", measured)
                                }
                            }
                        },
                        isEnabled = !isCalibrating,
                    )
                    if (noiseFloor > 0f) {
                        ActionButton("RESET", { settings.setSensorNoiseFloor(0f); calibrationNote = "Calibration cleared." }, isSolid = false)
                    }
                }
            }
        }
    }
}

// ---- trips ---------------------------------------------------------------------------------------

@Composable
private fun TripsCard(settings: TripSettings) {
    val isAuto by settings.isAutoMode.collectAsStateWithLifecycle()
    SettingsCard("TRIPS") {
        SwitchRow(
            label = "Auto start / pause",
            description = "Starts a trip when the car moves above 10 km/h and pauses it after 3 minutes standing still.",
            isChecked = isAuto,
            onChange = settings::setAutoMode,
        )
    }
}
