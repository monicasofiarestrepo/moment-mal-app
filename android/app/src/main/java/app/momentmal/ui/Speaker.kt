package app.momentmal.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/** Text-to-speech using the phone's TTS engine (Samsung/Google), in the language of each card (German by default). */
class Speaker(context: Context) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(context.applicationContext, this)
    private var ready = false
    private var current: String? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.setSpeechRate(0.92f)
            ready = true
        }
    }

    /** [lang] is a BCP-47 tag such as "de", "fr" or "fr-CA". */
    fun speak(text: String, lang: String = "de") {
        if (!ready) return
        if (lang != current) {
            val locale = if (lang == "de") Locale.GERMANY else Locale.forLanguageTag(lang)
            // Fall back to the base language when the regional voice (e.g. fr-CA) is not installed.
            if (tts.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) tts.language = Locale.forLanguageTag(locale.language)
            current = lang
        }
        tts.speak(text.replace("___", "…"), TextToSpeech.QUEUE_FLUSH, null, "mm")
    }

    fun shutdown() = tts.shutdown()
}

@Composable
fun rememberSpeaker(): Speaker {
    val ctx = LocalContext.current
    val speaker = remember { Speaker(ctx) }
    DisposableEffect(Unit) { onDispose { speaker.shutdown() } }
    return speaker
}
