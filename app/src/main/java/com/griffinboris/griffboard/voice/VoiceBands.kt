package com.griffinboris.griffboard.voice

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Splits speech into the low body of the voice, vowels, and crisp consonants. Each level runs from 0 to 1
 * relative to the speaker's own loudness and the room's background noise, so quiet and loud voices move alike.
 * Android asks phones to record 90 dB at a level of 0.076, so ordinary speech is only about 0.002 to 0.008.
 */
class VoiceBands {
    private class Band(vararg val filters: Filter, val typicalSpeech: Float) {
        var loudest = typicalSpeech
        var previous = 0f
        var earlier = 0f
        var noise = QUIET_ROOM
    }

    private val bands = listOf(
        Band(Filter(BODY_HZ, false), Filter(BODY_HZ, false), typicalSpeech = 0.004f),
        Band(Filter(BODY_HZ, true), Filter(BODY_HZ, true), Filter(CONSONANT_HZ, false), Filter(CONSONANT_HZ, false),
            typicalSpeech = 0.003f),
        Band(Filter(CONSONANT_HZ, true), Filter(CONSONANT_HZ, true), typicalSpeech = 0.002f),
    )

    fun levels(samples: ShortArray, count: Int) = FloatArray(COUNT) { level(bands[it], samples, count) }

    private fun level(band: Band, samples: ShortArray, count: Int): Float {
        var energy = 0.0
        for (index in 0 until count) {
            var value = samples[index] / 32768f
            for (filter in band.filters) value = filter.next(value)
            energy += value * value
        }
        val loudness = sqrt(energy / count).toFloat().coerceAtLeast(SILENCE)

        // Noise drops at once and rises slowly, so speech does not count as background.
        val seconds = count / AudioSignal.SAMPLE_RATE.toFloat()
        band.noise = minOf(loudness, band.noise * 1.36f.pow(seconds))
        // Only a sound that lasts counts as loud. Otherwise the tap that starts recording would make the voice look quiet.
        val lasting = minOf(loudness, band.previous, band.earlier)
        band.earlier = band.previous
        band.previous = loudness
        band.loudest = maxOf(lasting, band.loudest * 0.8f.pow(seconds), band.typicalSpeech, band.noise * 10f)
        val quietest = maxOf(band.noise * 2.5f, band.loudest / 20f)
        return (ln(loudness / quietest) / ln(band.loudest / quietest)).coerceIn(0f, 1f).pow(1.4f)
    }

    /** Second-order Butterworth low-pass or high-pass filter. */
    private class Filter(frequency: Double, highPass: Boolean) {
        private val angle = 2 * PI * frequency / AudioSignal.SAMPLE_RATE
        private val alpha = sin(angle) / sqrt(2.0)
        private val edge = if (highPass) 1 + cos(angle) else 1 - cos(angle)
        private val outer = (edge / 2 / (1 + alpha)).toFloat()
        private val inner = ((if (highPass) -edge else edge) / (1 + alpha)).toFloat()
        private val feedback1 = (-2 * cos(angle) / (1 + alpha)).toFloat()
        private val feedback2 = ((1 - alpha) / (1 + alpha)).toFloat()
        private var delay1 = 0f
        private var delay2 = 0f

        fun next(input: Float): Float {
            val output = outer * input + delay1
            delay1 = inner * input - feedback1 * output + delay2
            delay2 = outer * input - feedback2 * output
            return output
        }
    }

    companion object {
        const val COUNT = 3
        private const val BODY_HZ = 400.0
        private const val CONSONANT_HZ = 3000.0
        private const val QUIET_ROOM = 0.001f
        private const val SILENCE = 0.0001f
    }
}
