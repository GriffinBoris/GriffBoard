package com.griffinboris.griffboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.griffinboris.griffboard.settings.SettingsActivity
import com.griffinboris.griffboard.settings.dp
import com.griffinboris.griffboard.voice.VoiceController
import com.griffinboris.griffboard.voice.VoiceWaveform
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoiceFeedbackInstrumentedTest {
    @Test fun ribbonFollowsSpeechAndKeepsMovingWhileTranscribing() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var waveform: VoiceWaveform
            scenario.onActivity { activity ->
                waveform = VoiceWaveform(activity)
                activity.setContentView(waveform, ViewGroup.LayoutParams(activity.dp(200), activity.dp(50)))
                waveform.show(VoiceController.State.RECORDING)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            fun frame(): Bitmap {
                val bitmap = Bitmap.createBitmap(waveform.width, waveform.height, Bitmap.Config.ARGB_8888)
                scenario.onActivity { waveform.draw(Canvas(bitmap)) }
                return bitmap
            }
            fun drawnHeight(bitmap: Bitmap): Int {
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                val rows = pixels.indices.filter { Color.alpha(pixels[it]) > 0 }.map { it / bitmap.width }
                return rows.max() - rows.min() + 1
            }
            fun speak(peak: Float) = scenario.onActivity {
                waveform.addSamples(FloatArray(32) { if (it % 2 == 0) -peak else peak })
            }
            fun await(message: String, condition: () -> Boolean) {
                val deadline = SystemClock.uptimeMillis() + 5_000
                while (!condition() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50)
                assertTrue(message, condition())
            }
            val height = waveform.height

            await("Silence should be a thin line") { drawnHeight(frame()) < height / 4 }
            speak(0.2f)
            await("Speech should fill at least half of the view") { drawnHeight(frame()) > height / 2 }
            speak(0f)
            await("A pause should settle back to a line") { drawnHeight(frame()) < height / 4 }

            scenario.onActivity { waveform.show(VoiceController.State.TRANSCRIBING) }
            await("Transcription should fill the ribbon after a pause") { drawnHeight(frame()) > height / 3 }
            val first = frame()
            await("Transcription must keep moving") { !first.sameAs(frame()) }

            scenario.onActivity { waveform.show(VoiceController.State.IDLE) }
            val resting = frame()
            SystemClock.sleep(200)
            assertTrue("The ribbon rests when dictation ends", resting.sameAs(frame()))
            assertTrue(drawnHeight(resting) < height / 4)
        }
    }
}
