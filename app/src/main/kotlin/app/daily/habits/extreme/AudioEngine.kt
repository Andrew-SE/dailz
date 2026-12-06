package app.daily.habits.extreme

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import app.daily.core.audio.SirenPattern
import app.daily.core.audio.SirenSynth
import java.io.File
import java.io.IOException

/**
 * Plays the siren loop and, on top of it, the pre-rendered shouted line. Everything goes out as alarm
 * audio: that is what lets it play from the background on Android 17 and follow the alarm volume.
 * Call from the main thread, and only from inside the foreground service.
 */
class AudioEngine(context: Context, private val log: (String) -> Unit) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val voiceTurn = Runnable { playVoice() }

    private var siren: AudioTrack? = null
    private var voice: MediaPlayer? = null
    private var voiceFile: File? = null
    private var focusRequest: AudioFocusRequest? = null
    private var playing = false

    fun start(pattern: SirenPattern, voiceLine: File?) {
        voiceFile = voiceLine?.takeIf { it.isFile && it.length() > 0 }
        log("audio: start, voice line ${if (voiceFile != null) "ready" else "missing"}")
        requestFocus()
        siren = buildSiren(pattern).also { it.play() }
        playing = true
        handler.postDelayed(voiceTurn, FIRST_VOICE_DELAY_MS)
    }

    fun pause() {
        if (!playing) return
        playing = false
        handler.removeCallbacks(voiceTurn)
        dropVoice()
        siren?.pause()
    }

    fun resume() {
        if (playing) return
        playing = true
        siren?.setVolume(FULL)
        siren?.play()
        handler.postDelayed(voiceTurn, FIRST_VOICE_DELAY_MS)
    }

    fun release() {
        playing = false
        handler.removeCallbacks(voiceTurn)
        dropVoice()
        siren?.run {
            pause()
            release()
        }
        siren = null
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    private fun buildSiren(pattern: SirenPattern): AudioTrack {
        val samples = SirenSynth.render(pattern)
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SirenSynth.DEFAULT_SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        return AudioTrack.Builder()
            .setAudioAttributes(SIREN_ATTRIBUTES)
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * BYTES_PER_SAMPLE)
            .build()
            .apply {
                write(samples, 0, samples.size)
                setLoopPoints(0, samples.size, LOOP_FOREVER)
            }
    }

    private fun playVoice() {
        val file = voiceFile ?: return
        if (!playing) return
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(VOICE_ATTRIBUTES)
            player.setDataSource(file.absolutePath)
            player.setOnCompletionListener { finishVoice(it) }
            player.setOnErrorListener { failed, what, extra ->
                log("audio: voice playback error $what/$extra")
                finishVoice(failed)
                true
            }
            player.prepare()
            siren?.setVolume(DUCKED)
            player.start()
            voice = player
        } catch (e: IOException) {
            log("audio: voice line unreadable: ${e.message}")
            player.release()
            handler.postDelayed(voiceTurn, VOICE_INTERVAL_MS)
        }
    }

    private fun finishVoice(player: MediaPlayer) {
        player.release()
        if (voice === player) voice = null
        if (!playing) return
        siren?.setVolume(FULL)
        handler.postDelayed(voiceTurn, VOICE_INTERVAL_MS)
    }

    private fun dropVoice() {
        voice?.release()
        voice = null
    }

    private fun requestFocus() {
        // Silences music and podcasts for the duration. Losing or not getting focus must not stop an alarm,
        // so the result is only logged and the change listener does nothing.
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(SIREN_ATTRIBUTES)
            .setOnAudioFocusChangeListener { }
            .build()
        val granted = audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!granted) log("audio: focus not granted, playing anyway")
        focusRequest = request
    }

    private companion object {
        const val FULL = 1f
        const val DUCKED = 0.12f
        const val BYTES_PER_SAMPLE = 2
        const val LOOP_FOREVER = -1
        const val FIRST_VOICE_DELAY_MS = 2_500L
        const val VOICE_INTERVAL_MS = 4_000L

        val SIREN_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val VOICE_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
}
