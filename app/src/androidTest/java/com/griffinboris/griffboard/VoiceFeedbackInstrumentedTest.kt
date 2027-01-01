package com.griffinboris.griffboard

import android.animation.ValueAnimator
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
import com.griffinboris.griffboard.voice.AudioSignal
import com.griffinboris.griffboard.voice.RecordingProgress
import com.griffinboris.griffboard.voice.VoiceController
import com.griffinboris.griffboard.voice.VoiceWaveform
import com.griffinboris.griffboard.voice.WritingProgress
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

    @Test fun ribbonsCarryTheVoiceToTheLeftAndLightUpAsTextIsWritten() = withWaveform(night = true) {
        show(VoiceController.State.RECORDING)
        val early = waveform.width / 8 until waveform.width * 3 / 8
        val late = waveform.width / 2 until waveform.width * 7 / 8
        val resting = brightness(frame(), late)
        speak(1.2f)
        await("New words should light up the right end at once") { brightness(frame(), late) > 1.15 * resting }
        val before = brightness(frame(), early)
        speak(2.4f)
        await("Older words should move to the left") { brightness(frame(), early) > 1.15 * before }

        val spoken = brightness(frame())
        show(VoiceController.State.TRANSCRIBING)
        await("The message should wait dimly for its text") { brightness(frame()) < 0.7 * spoken }
        if (ValueAnimator.areAnimatorsEnabled()) {
            val working = frame()
            await("Transcription must keep moving") { movedRows(working) > waveform.height / 10 }
        }
        val waiting = brightness(frame())
        instrumentation.runOnMainSync { waveform.follow(WritingProgress(0f, 6)) }
        await("Written words should light up") { brightness(frame(), early) > 1.3 * waiting && brightness(frame(), late) < 1.2 * waiting }
        instrumentation.runOnMainSync { waveform.finish() }
        await("The whole message should light up at the end") { brightness(frame(), late) > 1.3 * waiting }

        show(VoiceController.State.IDLE)
        await("Everything rests when dictation ends") {
            val last = frame()
            SystemClock.sleep(200)
            last.sameAs(frame())
        }
    }

    @Test fun higherVoiceDrawsHigherRibbons() = withWaveform(night = true) {
        show(VoiceController.State.RECORDING)
        speak(1.8f, hertz = 110f)
        speak(1.8f, hertz = 220f)
        fun height(picture: Bitmap, columns: IntRange): Double {
            val rows = (0 until picture.height).map { row -> columns.sumOf { x -> channels(picture.getPixel(x, row)).max().toDouble().let { it * it } } }
            return 1 - rows.withIndex().sumOf { (row, light) -> row * light } / rows.sum() / picture.height
        }
        // The ribbons wave up and down, so compare their average height over a few waves.
        val heights = List(20) {
            SystemClock.sleep(200)
            val picture = frame()
            height(picture, picture.width * 9 / 16 until picture.width * 13 / 16) - height(picture, picture.width * 3 / 16 until picture.width * 7 / 16)
        }
        assertTrue("The high words should sit above the low ones, but the difference is ${heights.average()}", heights.average() > 0.05)
    }

    @Test fun lightGalaxyLeavesWhiteAroundTheButtons() = withWaveform(night = false) {
        instrumentation.runOnMainSync {
            waveform.leftButton = 1f
            waveform.rightButton = 1f
            waveform.tail = waveform.height * 2f
            waveform.invalidate()
        }
        val button = waveform.height / 2
        await("Plain white should surround both buttons") {
            val picture = frame()
            val reach = button / 3
            listOf(button, picture.width - button).all { x ->
                (-reach..reach).all { channels(picture.getPixel(x + it, button + it)).min() > 250 && channels(picture.getPixel(x + it, button - it)).min() > 250 }
            }
        }
        val middle = brightness(frame(), waveform.width * 2 / 5..waveform.width * 3 / 5)
        assertTrue("The galaxy between the buttons should be dark, but its brightness is $middle", middle < 130)
    }

    private fun withWaveform(night: Boolean, block: () -> Unit) {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val theme = Configuration(activity.resources.configuration).apply {
                    uiMode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                }
                window = activity.window
                waveform = VoiceWaveform(activity.createConfigurationContext(theme))
                activity.setContentView(waveform, ViewGroup.LayoutParams(activity.dp(200), activity.dp(50)))
            }
            instrumentation.waitForIdleSync()
            block()
        }
    }

    // ActivityScenario.onActivity waits for an idle main thread, which a continuous animation may never allow.
    private fun show(state: VoiceController.State) = instrumentation.runOnMainSync { waveform.show(state) }
    /** Words of 0.2 seconds with short pauses between them. */
    private fun speak(seconds: Float, hertz: Float = 150f) = instrumentation.runOnMainSync {
        repeat((seconds / AudioSignal.FRAME_SECONDS).toInt()) { frame ->
            val levels = if (frame % 10 < 6) floatArrayOf(0.9f, 0.8f, 0.5f) else floatArrayOf(0.1f, 0.1f, 0.1f)
            waveform.follow(RecordingProgress(0, levels, if (frame % 10 < 6) hertz else 0f))
        }
    }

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
