package com.griffinboris.griffboard

import com.griffinboris.griffboard.voice.AudioSignal
import com.griffinboris.griffboard.voice.VoicePitch
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class VoicePitchTest {
    @Test fun findsThePitchOfVoicesFromDeepToHigh() {
        for (hertz in listOf(85.0, 120.0, 210.0, 340.0)) {
            val heard = lastPitch { time -> (1..5).sumOf { overtone -> sin(2 * PI * hertz * overtone * time) / overtone } * 0.2 }
            assertEquals(hertz, heard.toDouble(), 0.02 * hertz)
        }
    }

    @Test fun silenceAndNoiseHaveNoPitch() {
        val random = Random(7)
        assertEquals(0f, lastPitch { 0.0 })
        assertEquals(0f, lastPitch { random.nextDouble(-0.5, 0.5) })
    }

    private fun lastPitch(sound: (Double) -> Double): Float {
        val pitch = VoicePitch()
        return (0 until 6).map { frame ->
            val samples = ShortArray(AudioSignal.FRAME_SAMPLES) { index ->
                (sound((frame * AudioSignal.FRAME_SAMPLES + index).toDouble() / AudioSignal.SAMPLE_RATE) * Short.MAX_VALUE).toInt().toShort()
            }
            pitch.hertz(samples, samples.size)
        }.last()
    }
}
