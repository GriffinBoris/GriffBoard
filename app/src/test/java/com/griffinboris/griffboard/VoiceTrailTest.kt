package com.griffinboris.griffboard

import com.griffinboris.griffboard.voice.AudioSignal
import com.griffinboris.griffboard.voice.VoiceTrail
import com.griffinboris.griffboard.voice.WritingProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTrailTest {
    private val trail = VoiceTrail()

    @Test fun eachBurstOfVoiceLeavesOneBeatWhereItWasSpoken() {
        pause(0.5f)
        val spoken = List(4) {
            val start = trail.seconds
            speak(0.2f, loudness = 0.4f + 0.15f * it)
            pause(0.2f)
            start
        }
        pause(2f)

        assertEquals(4, trail.beats.size)
        trail.beats.zip(spoken).forEach { (beat, start) -> assertTrue(beat.seconds in start..start + 0.25f) }
    }

    @Test fun theClickOfStartingTheMicrophoneIsNotABeat() {
        speak(0.06f, loudness = 1f)
        pause(1f)
        assertTrue(trail.beats.isEmpty())
    }

    @Test fun pitchBendsAroundTheSpeakersOwnMiddle() {
        speak(0.5f, hertz = 180f)
        speak(1f, hertz = 200f)
        speak(0.5f, hertz = 260f)
        assertTrue(trail.pitch(0.25f, 0.2f) < 0.5f)
        assertTrue(trail.pitch(1.8f, 0.2f) > 0.6f)
    }

    @Test fun levelsStayWithTheirMomentInALongRecording() {
        pause(1800f)
        speak(0.5f)
        pause(1800f)
        assertEquals(0.8f, trail.level(0, 1800.25f, 0.1f), 0.01f)
        assertEquals(0f, trail.level(0, 1795f, 0.1f), 0.001f)
        assertEquals(0f, trail.level(0, 1805f, 0.1f), 0.001f)
    }

    @Test fun soundAtTheVeryStartFadesInWithoutAHardEdge() {
        speak(0.5f)
        val levels = List(100) { trail.level(0, -0.3f + 0.005f * it, 0.24f) }
        assertEquals(0f, levels.first(), 0.001f)
        assertTrue(levels.zipWithNext().all { (earlier, later) -> later - earlier < 0.05f })
    }

    @Test fun theMessageLeavesOutTheSilenceAroundIt() {
        pause(5f)
        repeat(5) { speak(0.2f); pause(0.2f) }
        pause(5f)
        val message = trail.message()
        assertTrue(message.start in 4.5f..5f)
        assertTrue(message.endInclusive in 6.8f..7.6f)
    }

    @Test fun writtenTextLightsUpOneBeatForEachPiece() {
        repeat(5) { pause(0.3f); speak(0.2f) }
        val beats = trail.beats.map { it.seconds }
        assertEquals(0f, trail.written(WritingProgress(0f, 0)))
        assertEquals(beats[1], trail.written(WritingProgress(0f, 2)))
        assertEquals("More text than beats stops at the last one", beats[4], trail.written(WritingProgress(0f, 20)))
        assertEquals("Pieces count from the part that is finished", beats[3], trail.written(WritingProgress(beats[2] + 0.1f, 1)))
    }

    @Test fun clearForgetsTheRecording() {
        pause(0.5f)
        speak(0.5f)
        trail.clear()
        assertEquals(0f, trail.seconds)
        assertTrue(trail.beats.isEmpty())
        pause(0.5f)
        assertEquals(0f, trail.level(0, 0.25f, 0.2f))
    }

    private fun pause(seconds: Float) = add(seconds, 0f, 0f)
    private fun speak(seconds: Float, loudness: Float = 0.8f, hertz: Float = 150f) = add(seconds, loudness, hertz)
    private fun add(seconds: Float, loudness: Float, hertz: Float) =
        repeat((seconds / AudioSignal.FRAME_SECONDS).toInt()) { trail.add(floatArrayOf(loudness, 0.5f * loudness, 0.2f * loudness), hertz) }
}
