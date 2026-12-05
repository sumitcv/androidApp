package com.local.drivetelemetry

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class VoiceStatus {
    /** The voice engine is still starting. */
    STARTING,

    /** An English voice that is installed on the phone (needs no internet) is ready. */
    READY,

    /** The phone has no English voice that works offline. Install one in the phone's Text-to-speech settings. */
    NO_OFFLINE_VOICE,

    /** The phone's voice engine could not be started. */
    UNAVAILABLE,
}

/**
 * Speaks the speed alert with Android's own `TextToSpeech`, using only voices that are installed on the phone, so
 * it never needs the internet. A voice that has to download its speech from a server is not used.
 * The sound is played as navigation guidance, which lowers music instead of cutting it off.
 */
class VoiceAlertSpeaker(context: Context) {

    private val mutableStatus = MutableStateFlow(VoiceStatus.STARTING)
    val status: StateFlow<VoiceStatus> = mutableStatus.asStateFlow()

    private var textToSpeech: TextToSpeech? = TextToSpeech(context.applicationContext) { code -> onInit(code) }

    private fun onInit(code: Int) {
        val engine = textToSpeech ?: return
        if (code != TextToSpeech.SUCCESS) {
            mutableStatus.value = VoiceStatus.UNAVAILABLE
            return
        }
        val voice = pickOfflineEnglishVoice(engine)
        if (voice == null) {
            mutableStatus.value = VoiceStatus.NO_OFFLINE_VOICE
            return
        }
        engine.voice = voice
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        mutableStatus.value = VoiceStatus.READY
    }

    /** Says [text] now, cutting off anything it was still saying. False when no offline voice is ready. */
    fun speak(text: String): Boolean {
        val engine = textToSpeech ?: return false
        if (mutableStatus.value != VoiceStatus.READY) return false
        return engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID) == TextToSpeech.SUCCESS
    }

    fun release() {
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
    }

    private fun pickOfflineEnglishVoice(engine: TextToSpeech): Voice? {
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val offline = voices.filter { voice ->
            !voice.isNetworkConnectionRequired &&
                !voice.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) &&
                voice.locale.language == Locale.ENGLISH.language
        }
        // The sentence is English, so prefer Indian English, then any English voice.
        return offline.firstOrNull { it.locale.country == "IN" } ?: offline.firstOrNull()
    }

    private companion object {
        const val UTTERANCE_ID = "speedAlert"
    }
}
