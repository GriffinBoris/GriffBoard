package com.griffinboris.griffboard.voice

import kotlin.math.sqrt

object AudioSignal {
    const val SAMPLE_RATE = 16_000
    /** Samples per microphone read. 32 ms keep the ribbons in step with speech. */
    const val FRAME_SAMPLES = 512
    const val FRAME_SECONDS = FRAME_SAMPLES / SAMPLE_RATE.toFloat()

    fun hasSpeech(samples: FloatArray): Boolean {
        if (samples.size < SAMPLE_RATE / 3) return false
        return sqrt(samples.sumOf { (it * it).toDouble() } / samples.size) > 0.002
    }
}
