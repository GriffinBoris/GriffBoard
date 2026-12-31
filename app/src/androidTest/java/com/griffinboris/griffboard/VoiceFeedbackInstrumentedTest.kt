package com.griffinboris.griffboard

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
    @Test fun ribbonFollowsSpeechAndKeepsMovingWhileTranscribing() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var waveform: VoiceWaveform
            lateinit var window: Window
            scenario.onActivity { activity ->
                window = activity.window
                waveform = VoiceWaveform(activity)
                activity.setContentView(waveform, ViewGroup.LayoutParams(activity.dp(200), activity.dp(50)))
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            // onActivity waits for an idle main thread, which a continuous animation may never allow.
            fun onMain(action: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(action)

            // The ribbon shader runs only on the GPU, so read back what the window shows.
            fun frame(): Bitmap {
                val bitmap = Bitmap.createBitmap(waveform.width, waveform.height, Bitmap.Config.ARGB_8888)
                val (left, top) = IntArray(2).also(waveform::getLocationInWindow)
                val area = Rect(left, top, left + waveform.width, top + waveform.height)
                val result = CompletableFuture<Int>()
                PixelCopy.request(window, area, bitmap, result::complete, Handler(Looper.getMainLooper()))
                assertEquals(PixelCopy.SUCCESS, result.get(5, TimeUnit.SECONDS))
                return bitmap
            }
            fun contrast(first: Int, second: Int) = abs(Color.red(first) - Color.red(second)) +
                abs(Color.green(first) - Color.green(second)) + abs(Color.blue(first) - Color.blue(second))
            // Rows that differ clearly from the resting ribbon. The nebula and its stars change too little to count.
            fun movedRows(resting: Bitmap): Int {
                val current = frame()
                return (0 until current.height).count { row ->
                    (0 until current.width).count { contrast(current.getPixel(it, row), resting.getPixel(it, row)) > 120 } > 4
                }
            }
            fun speak(vararg levels: Float) = onMain { waveform.follow(levels) }
            fun await(message: String, condition: () -> Boolean) {
                val deadline = SystemClock.uptimeMillis() + 5_000
                while (!condition() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50)
                assertTrue(message, condition())
            }
            val height = waveform.height
            onMain { waveform.show(VoiceController.State.RECORDING) }

            SystemClock.sleep(300)
            val silence = frame()
            assertTrue("Silence should still show a line",
                contrast(silence.getPixel(silence.width / 2, height / 2), silence.getPixel(0, 0)) > 120)
            for (band in 0 until VoiceBands.COUNT) {
                speak(*FloatArray(VoiceBands.COUNT) { if (it == band) 1f else 0f })
                await("Voice band $band should lift its own ribbon") { movedRows(silence) > height / 4 }
                speak(0f, 0f, 0f)
                await("A pause should settle back to a line") { movedRows(silence) < height / 10 }
            }

            onMain { waveform.show(VoiceController.State.TRANSCRIBING) }
            await("Transcription should fill the ribbon after a pause") { movedRows(silence) > height / 4 }
            val first = frame()
            await("Transcription must keep moving") { movedRows(first) > height / 10 }

            onMain { waveform.show(VoiceController.State.IDLE) }
            await("The ribbon settles when dictation ends") { movedRows(silence) < height / 10 }
            val resting = frame()
            SystemClock.sleep(200)
            assertTrue("The ribbon rests when dictation ends", resting.sameAs(frame()))
        }
    }
}
