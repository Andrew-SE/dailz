package app.daily.core.audio

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SirenSynthTest {

    private fun largestStep(samples: ShortArray): Int =
        (1 until samples.size).maxOf { abs(samples[it] - samples[it - 1]) }

    @Test
    fun `loop length matches the pattern duration`() {
        assertEquals(52_920, SirenSynth.render(SirenPattern.WAIL).size)
        assertEquals(26_460, SirenSynth.render(SirenPattern.TWO_TONE).size)
        assertEquals(44_100, SirenSynth.render(SirenPattern.PULSE).size)
        assertEquals(9_600, SirenSynth.render(SirenPattern.WAIL, sampleRate = 8_000).size)
    }

    @Test
    fun `every pattern is loud but never clips`() {
        for (pattern in SirenPattern.entries) {
            val samples = SirenSynth.render(pattern)
            val peak = samples.maxOf { abs(it.toInt()) }
            assertTrue(peak <= Short.MAX_VALUE, "$pattern clips")
            assertTrue(peak > 0.85 * Short.MAX_VALUE, "$pattern is too quiet: peak $peak")
        }
    }

    @Test
    fun `continuous patterns stay loud for the whole loop`() {
        for (pattern in listOf(SirenPattern.WAIL, SirenPattern.TWO_TONE)) {
            val samples = SirenSynth.render(pattern)
            val rms = sqrt(samples.sumOf { it.toDouble() * it } / samples.size)
            assertTrue(rms > 0.7 * Short.MAX_VALUE, "$pattern rms $rms")
        }
    }

    @Test
    fun `the loop point does not click`() {
        for (pattern in SirenPattern.entries) {
            val samples = SirenSynth.render(pattern)
            val wrap = abs(samples.first() - samples.last())
            assertTrue(wrap <= largestStep(samples), "$pattern jumps by $wrap at the loop point")
        }
    }

    @Test
    fun `pulse has silence between beeps`() {
        val samples = SirenSynth.render(SirenPattern.PULSE)
        val silent = samples.count { it.toInt() == 0 }
        assertTrue(silent > samples.size / 3, "only $silent silent samples")
    }
}
