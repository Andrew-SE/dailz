package app.daily.habits.extreme

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import app.daily.habits.data.deviceProtected
import java.io.File
import java.util.Locale

/**
 * Shouted lines are synthesised to WAV files ahead of time, so ringing never depends on the phone's
 * speech service being reachable. Files sit in device-protected storage to be playable before first unlock.
 */
object VoiceLines {
    fun file(context: Context): File = File(context.deviceProtected().filesDir, "voice/line.wav")

    /** [onResult] gets null on success or a short reason on failure; it runs on the main thread. */
    fun render(context: Context, text: String, locale: Locale, onResult: (String?) -> Unit) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val target = file(app).apply { parentFile?.mkdirs() }
        var engine: TextToSpeech? = null
        var finished = false

        fun finish(error: String?) {
            main.post {
                if (finished) return@post
                finished = true
                engine?.shutdown()
                if (error != null) target.delete()
                onResult(error)
            }
        }

        engine = TextToSpeech(app) { status ->
            // Posted so that `engine` is assigned even if an engine reports its status synchronously.
            main.post {
                val tts = engine ?: return@post
                if (status != TextToSpeech.SUCCESS) {
                    finish("speech engine did not start")
                    return@post
                }
                val language = tts.setLanguage(locale)
                if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
                    finish("no voice data for ${locale.toLanguageTag()}")
                    return@post
                }
                tts.setSpeechRate(SPEECH_RATE)
                tts.setPitch(PITCH)
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        finish(null)
                    }

                    @Deprecated("Deprecated in the platform; still called by older engines")
                    override fun onError(utteranceId: String?) {
                        finish("synthesis failed")
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        finish("synthesis failed (code $errorCode)")
                    }
                })
                if (tts.synthesizeToFile(text, Bundle(), target, UTTERANCE_ID) != TextToSpeech.SUCCESS) {
                    finish("synthesis could not be queued")
                }
            }
        }
    }

    private const val UTTERANCE_ID = "voice-line"
    private const val SPEECH_RATE = 1.15f
    private const val PITCH = 0.85f
}
