package com.griffinboris.griffboard.voice

/** Follows how high or low the voice is, by finding the delay at which the sound repeats itself. */
class VoicePitch {
    /** The latest 64 ms at half the sample rate, which is plenty for a voice and saves most of the work. */
    private val recent = FloatArray(512)
    private val likeness = FloatArray(LONGEST + 2)

    /** Returns the pitch in hertz, or 0 for silence, noise and consonants without a tone. */
    fun hertz(samples: ShortArray, count: Int): Float {
        val added = count / 2
        recent.copyInto(recent, 0, added, recent.size)
        for (index in 0 until added) {
            recent[recent.size - added + index] = (samples[2 * index] + samples[2 * index + 1]) / 65536f
        }

        for (delay in SHORTEST - 1..LONGEST + 1) likeness[delay] = likeness(delay)
        var best = 0f
        for (delay in SHORTEST..LONGEST) if (isPeak(delay)) best = maxOf(best, likeness[delay])
        if (best < CLEAR_TONE) return 0f
        // Two, three or more periods repeat just as well, so take the first good peak instead of the best one.
        val period = (SHORTEST..LONGEST).first { isPeak(it) && likeness[it] > 0.9f * best }
        val before = likeness[period - 1]
        val after = likeness[period + 1]
        val offset = 0.5f * (before - after) / (before - 2 * likeness[period] + after)
        return RATE / (period + offset)
    }

    private fun isPeak(delay: Int) = likeness[delay] > likeness[delay - 1] && likeness[delay] >= likeness[delay + 1]

    /** 1 when the sound repeats exactly after [delay] samples, near 0 when it does not. */
    private fun likeness(delay: Int): Float {
        var product = 0f
        var energy = 0f
        for (index in 0 until recent.size - LONGEST - 1) {
            val now = recent[index]
            val later = recent[index + delay]
            product += now * later
            energy += now * now + later * later
        }
        return if (energy == 0f) 0f else 2 * product / energy
    }

    private companion object {
        const val RATE = AudioSignal.SAMPLE_RATE / 2f
        /** 400 Hz, a high voice. */
        const val SHORTEST = 20
        /** 70 Hz, a deep voice. */
        const val LONGEST = 114
        const val CLEAR_TONE = 0.6f
    }
}
