package com.griffinboris.griffboard

import com.griffinboris.griffboard.voice.AudioSignal
import com.griffinboris.griffboard.voice.VoiceBands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class VoiceBandsTest {
    private val chunk = 512
    private fun tone(hertz: Int, amplitude: Float, from: Int = 0) = ShortArray(chunk) {
        (sin(2 * PI * hertz * (from + it) / AudioSignal.SAMPLE_RATE) * amplitude * 32767).toInt().toShort()
    }
    private fun VoiceBands.hear(hertz: Int, amplitude: Float): FloatArray {
        var levels = floatArrayOf()
        repeat(10) { levels = levels(tone(hertz, amplitude, it * chunk), chunk) }
        return levels
    }

    @Test fun eachPartOfTheVoiceMovesItsOwnBand() {
        listOf(150, 1000, 5000).forEachIndexed { band, hertz ->
            val levels = VoiceBands().hear(hertz, 0.2f)
            assertTrue("$hertz Hz should fill band $band", levels[band] > 0.9f)
            levels.forEachIndexed { other, level ->
                if (other != band) assertTrue("$hertz Hz should move band $other less than half as much: $level",
                    level < levels[band] / 2)
            }
        }
    }

    @Test fun silenceAndSteadyBackgroundHissStayFlat() {
        assertTrue(VoiceBands().levels(ShortArray(chunk), chunk).all { it == 0f })
        val bands = VoiceBands()
        val random = Random(1)
        repeat(100) {
            val hiss = ShortArray(chunk) { ((random.nextFloat() - 0.5f) * 0.007f * 32767).toInt().toShort() }
            val levels = bands.levels(hiss, chunk)
            assertTrue("Hiss moved a ribbon: ${levels.toList()}", levels.all { level -> level < 0.1f })
        }
    }

    @Test fun aVoiceAtPhoneLevelMovesItsBandEvenAfterTheTapThatStartsRecording() {
        val bands = VoiceBands()
        bands.levels(tone(150, 0.15f), chunk)
        repeat(10) { bands.levels(ShortArray(chunk), chunk) }
        assertTrue(bands.hear(150, 0.006f)[0] > 0.6f)
    }

    @Test fun quietVoicesMoveLikeLoudOnesAndPausesRegisterInOneRead() {
        for (amplitude in listOf(0.03f, 0.5f)) {
            val bands = VoiceBands()
            assertEquals(1f, bands.hear(1000, amplitude)[1], 0.05f)
            bands.levels(ShortArray(chunk), chunk)
            assertEquals(0f, bands.levels(ShortArray(chunk), chunk)[1], 0f)
        }
    }
}
