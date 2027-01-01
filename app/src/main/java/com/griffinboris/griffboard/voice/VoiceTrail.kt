package com.griffinboris.griffboard.voice

import kotlin.math.ln
import kotlin.math.tanh

/**
 * What the voice did since recording started: how loud each band was, how high the voice was, and where its beats fell.
 * It holds no sound. Running totals give the average over any stretch of time at once, so a long dictation costs no more
 * to draw than a short one.
 */
class VoiceTrail {
    /** One burst of voice, about one syllable. [seconds] is its loudest moment. */
    class Beat(val start: Float, var seconds: Float)

    private var totals = DoubleArray(CHANNELS * 256)
    private var frames = 0
    private val heard = mutableListOf<Beat>()
    private var voice = 0f
    private var quietest = 0f
    private var loudest = 0f
    val beats: List<Beat> get() = heard
    val seconds get() = frames * AudioSignal.FRAME_SECONDS

    fun clear() {
        frames = 0
        heard.clear()
        voice = 0f
        quietest = 0f
        loudest = 0f
    }

    /** Adds the next [AudioSignal.FRAME_SECONDS]. [hertz] is 0 when the voice had no clear pitch. */
    fun add(levels: FloatArray, hertz: Float) {
        if (totals.size < CHANNELS * (frames + 2)) totals = totals.copyOf(totals.size * 2)
        val before = CHANNELS * frames
        val after = before + CHANNELS
        for (band in 0 until VoiceBands.COUNT) totals[after + band] = totals[before + band] + levels[band]
        val loudness = maxOf(levels[0], levels[1])
        val weight = if (hertz > 0f) loudness else 0f
        totals[after + PITCHED] = totals[before + PITCHED] + weight
        totals[after + PITCH] = totals[before + PITCH] + if (weight > 0f) weight * 12 * ln(hertz / 100.0) / ln(2.0) else 0.0
        frames++
        listenForBeat(loudness)
    }

    private fun listenForBeat(loudness: Float) {
        voice += (loudness - voice) * 0.5f
        val current = heard.lastOrNull()
        if (loudest == 0f) {
            quietest = minOf(quietest, voice)
            val spaced = seconds - (current?.seconds ?: 0f) > SHORTEST_GAP
            if (voice > quietest + RISE && spaced) {
                loudest = voice
                heard += Beat(seconds, seconds)
            }
        } else if (voice > loudest) {
            loudest = voice
            current!!.seconds = seconds
        } else if (voice < loudest - RISE) {
            loudest = 0f
            quietest = voice
        }
    }

    /**
     * Average loudness of one voice band within [reach] seconds of a moment. Nearby moments count more. The time before the
     * recording counts as silence, so that its first sound fades in instead of starting with a hard edge.
     */
    fun level(band: Int, moment: Float, reach: Float): Float {
        var sum = 0f
        for (step in 1..3) {
            val from = (moment - reach * step / 3) / AudioSignal.FRAME_SECONDS
            val to = position(moment + reach * step / 3)
            if (to > 0f) sum += ((total(band, to) - total(band, from.coerceAtLeast(0f))) / (to - from)).toFloat()
        }
        return sum / 3
    }

    /** Pitch within [reach] seconds of a moment: 0.5 is the speaker's own middle, 0 is low and 1 is high. */
    fun pitch(moment: Float, reach: Float): Float {
        if (overall(PITCHED) == 0.0) return 0.5f
        val middle = overall(PITCH) / overall(PITCHED)
        // A little of the middle keeps the line steady through pauses, where nothing has a pitch.
        var weight = reach / AudioSignal.FRAME_SECONDS * 0.3
        var sum = weight * middle
        for (step in 1..3) {
            val from = position(moment - reach * step / 3)
            val to = position(moment + reach * step / 3)
            weight += total(PITCHED, to) - total(PITCHED, from)
            sum += total(PITCH, to) - total(PITCH, from)
        }
        return 0.5f + 0.5f * tanh((sum / weight - middle) / SEMITONES).toFloat()
    }

    /** The part of the recording that holds the message, without the silence around it. */
    fun message(): ClosedFloatingPointRange<Float> {
        if (beats.isEmpty()) return 0f..maxOf(seconds, SHORTEST_MESSAGE)
        val from = (beats.first().start - 0.3f).coerceAtLeast(0f)
        return from..maxOf(minOf(beats.last().seconds + 0.6f, seconds), from + SHORTEST_MESSAGE)
    }

    /** The moment up to which the text is written. Whisper does not say where a piece of text was spoken, so count one beat for each. */
    fun written(progress: WritingProgress): Float {
        val earlier = beats.count { it.seconds < progress.seconds }
        val latest = beats.getOrNull(earlier + progress.pieces - 1) ?: beats.lastOrNull()
        return if (earlier + progress.pieces == 0 || latest == null) progress.seconds else maxOf(progress.seconds, latest.seconds)
    }

    private fun overall(channel: Int) = totals[CHANNELS * frames + channel]
    private fun position(moment: Float) = (moment / AudioSignal.FRAME_SECONDS).coerceIn(0f, frames.toFloat())
    private fun total(channel: Int, position: Float): Double {
        val frame = position.toInt().coerceAtMost(maxOf(0, frames - 1))
        val before = totals[CHANNELS * frame + channel]
        if (frames == 0) return before
        return before + (totals[CHANNELS * (frame + 1) + channel] - before) * (position - frame)
    }

    private companion object {
        /** The voice bands, then the pitch in semitones weighted by loudness, and that weight. */
        const val PITCHED = VoiceBands.COUNT
        const val PITCH = PITCHED + 1
        const val CHANNELS = PITCH + 1
        /** How much louder the voice must get for a beat, and how much quieter before the next one. */
        const val RISE = 0.22f
        const val SHORTEST_GAP = 0.12f
        const val SHORTEST_MESSAGE = 1.5f
        /** Distance from the speaker's middle that bends the line most of the way up or down. */
        const val SEMITONES = 7.0
    }
}
