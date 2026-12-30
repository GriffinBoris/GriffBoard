package com.griffinboris.griffboard

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.griffinboris.griffboard.voice.VoiceWaveform
import com.griffinboris.griffboard.settings.SettingsActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoiceFeedbackInstrumentedTest {
    @Test fun transcriptionPulsesTheRecordedBarsAndRecordingRestoresTheirHeight() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var waveform: VoiceWaveform
            scenario.onActivity { activity ->
                waveform = VoiceWaveform(activity, android.graphics.Color.BLUE)
                activity.setContentView(waveform)
                waveform.addSamples(FloatArray(512) { if (it % 2 == 0) -0.2f else 0.2f })
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            lateinit var original: Bitmap
            scenario.onActivity {
                original = Bitmap.createBitmap(waveform.width, waveform.height, Bitmap.Config.ARGB_8888)
                waveform.draw(Canvas(original))
                waveform.setTranscribing(true)
            }
            val pulsing = Bitmap.createBitmap(original.width, original.height, Bitmap.Config.ARGB_8888)
            val deadline = android.os.SystemClock.uptimeMillis() + 5_000
            do {
                android.os.SystemClock.sleep(50)
                scenario.onActivity {
                    pulsing.eraseColor(android.graphics.Color.TRANSPARENT)
                    waveform.draw(Canvas(pulsing))
                }
            } while (original.sameAs(pulsing) && android.os.SystemClock.uptimeMillis() < deadline)
            assertTrue("Transcription must visibly animate the recorded waveform", !original.sameAs(pulsing))
            scenario.onActivity {
                waveform.setTranscribing(false)
                val restored = Bitmap.createBitmap(waveform.width, waveform.height, Bitmap.Config.ARGB_8888)
                waveform.draw(Canvas(restored))
                assertTrue("Leaving transcription must restore the captured waveform", original.sameAs(restored))
                original.recycle()
                pulsing.recycle()
                restored.recycle()
            }
        }
    }

}
