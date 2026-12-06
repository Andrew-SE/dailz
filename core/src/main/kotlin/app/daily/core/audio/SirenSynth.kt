package app.daily.core.audio

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

enum class SirenPattern { WAIL, TWO_TONE, PULSE }

/**
 * Renders alarm sounds as 16-bit mono PCM, so the app ships no audio files.
 * Every buffer is one seamless loop: the waveform's phase at the end lines up with the start.
 * Frequencies sit around 1–3 kHz, where hearing is most sensitive and phone speakers are loudest.
 */
object SirenSynth {
    const val DEFAULT_SAMPLE_RATE = 44_100

    private const val DRIVE = 3.0
    private const val PEAK = 0.92 * Short.MAX_VALUE
    private const val RAMP_SECONDS = 0.004

    fun render(pattern: SirenPattern, sampleRate: Int = DEFAULT_SAMPLE_RATE): ShortArray = when (pattern) {
        SirenPattern.WAIL -> synth(sampleRate, seconds = 1.2, frequency = { t -> wail(t / 1.2) })
        SirenPattern.TWO_TONE -> synth(sampleRate, seconds = 0.6, frequency = { t -> if (t < 0.3) 2400.0 else 3100.0 })
        SirenPattern.PULSE -> synth(sampleRate, seconds = 1.0, frequency = { 2900.0 }, gain = ::pulseGain)
    }

    private fun synth(
        sampleRate: Int,
        seconds: Double,
        frequency: (Double) -> Double,
        gain: (Double) -> Double = { 1.0 },
    ): ShortArray {
        val count = (seconds * sampleRate).roundToInt()
        val steps = DoubleArray(count) { i -> 2 * PI * frequency(i.toDouble() / sampleRate) / sampleRate }
        // Stretch the phase steps slightly so the loop closes on a whole number of cycles (no click).
        val total = steps.sum()
        val wholeCycles = (total / (2 * PI)).roundToInt().coerceAtLeast(1)
        val correction = wholeCycles * 2 * PI / total

        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            // A driven tanh rounds the sine towards a square wave: harsher and louder at the same peak.
            val shaped = tanh(DRIVE * sin(phase)) / tanh(DRIVE)
            out[i] = (shaped * gain(i.toDouble() / sampleRate) * PEAK).roundToInt().toShort()
            phase += steps[i] * correction
        }
        return out
    }

    /** Sweeps 700 Hz → 3200 Hz → 700 Hz, evenly in pitch; [position] runs 0..1 over one loop. */
    private fun wail(position: Double): Double {
        val triangle = if (position < 0.5) position * 2 else (1 - position) * 2
        return 700.0 * (3200.0 / 700.0).pow(triangle)
    }

    /** Four short beeps and then a gap, like a digital alarm clock. */
    private fun pulseGain(t: Double): Double {
        val beepPeriod = 0.18
        val beepOn = 0.11
        if (t >= 4 * beepPeriod) return 0.0
        val p = t % beepPeriod
        return when {
            p >= beepOn -> 0.0
            p < RAMP_SECONDS -> p / RAMP_SECONDS
            p > beepOn - RAMP_SECONDS -> (beepOn - p) / RAMP_SECONDS
            else -> 1.0
        }
    }
}
