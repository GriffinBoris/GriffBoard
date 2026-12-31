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
import com.griffinboris.griffboard.voice.VoiceWaveform
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoiceFeedbackInstrumentedTest {
    @Test fun transcriptionAnimatesBothPeaksAndPausesThenRestoresTheRecordedWaveform() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var waveform: VoiceWaveform
            scenario.onActivity { activity ->
                waveform = VoiceWaveform(activity)
                activity.setContentView(waveform, ViewGroup.LayoutParams(activity.dp(200), activity.dp(40)))
                waveform.addSamples(FloatArray(512) { if (it % 2 == 0) -0.2f else 0.2f })
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            fun frame() = Bitmap.createBitmap(waveform.width, waveform.height, Bitmap.Config.ARGB_8888)
            val original = frame()
            val first = frame()
            val next = frame()

            fun checkMotion() {
                scenario.onActivity {
                    waveform.setTranscribing(true)
                    first.eraseColor(Color.TRANSPARENT)
                    waveform.draw(Canvas(first))
                }
                val deadline = SystemClock.uptimeMillis() + 5_000
                do {
                    SystemClock.sleep(50)
                    scenario.onActivity {
                        next.eraseColor(Color.TRANSPARENT)
                        waveform.draw(Canvas(next))
                    }
                } while (first.sameAs(next) && SystemClock.uptimeMillis() < deadline)
                assertTrue("Loading must keep moving", !first.sameAs(next))
                scenario.onActivity { waveform.setTranscribing(false) }
            }

            scenario.onActivity { waveform.draw(Canvas(original)) }
            val y = original.height / 6
            assertTrue("Speech should fill at least two thirds of the view",
                (0 until original.width).any { Color.alpha(original.getPixel(it, y)) > 0 })
            checkMotion()
            scenario.onActivity {
                next.eraseColor(Color.TRANSPARENT)
                waveform.draw(Canvas(next))
                assertTrue("Recording restores the captured waveform", original.sameAs(next))
                waveform.clear()
            }
            checkMotion()
        }
    }
}
