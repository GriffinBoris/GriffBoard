package com.griffinboris.griffboard

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.ViewGroup
import android.view.Window
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.griffinboris.griffboard.settings.SettingsActivity
import com.griffinboris.griffboard.settings.dp
import com.griffinboris.griffboard.voice.VoiceBands
import com.griffinboris.griffboard.voice.VoiceController
import com.griffinboris.griffboard.voice.VoiceWaveform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class VoiceFeedbackInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var waveform: VoiceWaveform
    private lateinit var window: Window

    @Test fun ribbonsFollowSpeechAndKeepMovingWhileTranscribing() = withWaveform(night = true) {
        // Until recording starts the sky stands still, so only the ribbons can change the picture.
        val resting = frame()
        for (band in 0 until VoiceBands.COUNT) {
            speak(*FloatArray(VoiceBands.COUNT) { if (it == band) 1f else 0f })
            await("Voice band $band should lift its own ribbon") { movedRows(resting) > waveform.height / 4 }
            speak(0f, 0f, 0f)
            await("A pause should settle the ribbons") { resting.sameAs(frame()) }
        }

        show(VoiceController.State.RECORDING)
        await("The sky should drift through a pause") { movedRows(resting) > waveform.height / 10 }
        val silence = frame()
        speak(1f, 1f, 1f)
        await("Speech should light up the capsule") { brightness(frame()) > 1.25 * brightness(silence) }
        speak(0f, 0f, 0f)
        await("A pause should dim it again") { brightness(frame()) < 1.1 * brightness(silence) }

        show(VoiceController.State.TRANSCRIBING)
        await("Transcription should light up the capsule after a pause") { brightness(frame()) > 1.1 * brightness(silence) }
        val working = frame()
        await("Transcription must keep moving") { movedRows(working) > waveform.height / 10 }

        show(VoiceController.State.IDLE)
        await("Everything rests when dictation ends") {
            val last = frame()
            SystemClock.sleep(200)
            last.sameAs(frame())
        }
    }

    @Test fun lightCapsuleRunsFromNightToSunlight() = withWaveform(night = false) {
        val picture = frame()
        val edge = picture.width / 10
        val night = brightness(picture, 0 until edge)
        val sunlight = brightness(picture, picture.width - edge until picture.width)
        assertTrue("The left edge should be night behind the white X, but its brightness is $night", night < 130)
        assertTrue("The right edge should be sunlight behind the dark timer, but its brightness is $sunlight", sunlight > 230)
    }

    private fun withWaveform(night: Boolean, block: () -> Unit) {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val theme = Configuration(activity.resources.configuration).apply {
                    uiMode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                }
                window = activity.window
                waveform = VoiceWaveform(activity.createConfigurationContext(theme))
                waveform.setBackgroundColor(Color.BLACK)
                activity.setContentView(waveform, ViewGroup.LayoutParams(activity.dp(200), activity.dp(50)))
            }
            instrumentation.waitForIdleSync()
            block()
        }
    }

    // ActivityScenario.onActivity waits for an idle main thread, which a continuous animation may never allow.
    private fun show(state: VoiceController.State) = instrumentation.runOnMainSync { waveform.show(state) }
    private fun speak(vararg levels: Float) = instrumentation.runOnMainSync { waveform.follow(levels) }

    // The ribbon shader runs only on the GPU, so read back what the window shows.
    private fun frame(): Bitmap {
        val bitmap = Bitmap.createBitmap(waveform.width, waveform.height, Bitmap.Config.ARGB_8888)
        val (left, top) = IntArray(2).also(waveform::getLocationInWindow)
        val area = Rect(left, top, left + waveform.width, top + waveform.height)
        val result = CompletableFuture<Int>()
        PixelCopy.request(window, area, bitmap, result::complete, Handler(Looper.getMainLooper()))
        assertEquals(PixelCopy.SUCCESS, result.get(5, TimeUnit.SECONDS))
        return bitmap
    }

    private fun channels(color: Int) = intArrayOf(Color.red(color), Color.green(color), Color.blue(color))

    private fun movedRows(before: Bitmap): Int {
        val current = frame()
        fun moved(x: Int, y: Int) = channels(current.getPixel(x, y)).zip(channels(before.getPixel(x, y))) { now, then -> abs(now - then) }.sum() > 120
        return (0 until current.height).count { row -> (0 until current.width).count { moved(it, row) } > 4 }
    }

    /** Average of the strongest color channel, from 0 to 255. */
    private fun brightness(picture: Bitmap, columns: IntRange = 0 until picture.width) =
        columns.flatMap { x -> (0 until picture.height).map { y -> channels(picture.getPixel(x, y)).max() } }.average()

    private fun await(message: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (!condition() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50)
        assertTrue(message, condition())
    }
}
