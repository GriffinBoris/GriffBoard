package com.griffinboris.griffboard

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.griffinboris.griffboard.voice.NativeWhisper
import com.griffinboris.griffboard.voice.WhisperTranscriber
import com.griffinboris.griffboard.voice.WritingProgress
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class WhisperInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun nativeRuntimeCanCancelBeforeModelLoading() {
        val handle = NativeWhisper.create()
        try {
            NativeWhisper.cancel(handle)
            assertTrue(NativeWhisper.transcribe(handle, "/missing-model", FloatArray(16_000), "en", 2).isEmpty())
        } finally { NativeWhisper.release(handle) }
    }

    @Test fun nativeRuntimeRejectsMissingModelWithoutCrashing() {
        val handle = NativeWhisper.create()
        try {
            assertThrows(IllegalStateException::class.java) {
                NativeWhisper.transcribe(handle, "/missing-model", FloatArray(16_000), "en", 2)
            }
        } finally { NativeWhisper.release(handle) }
    }

    @Test fun transcribesKnownSpeechWithDownloadedTinyModel() {
        val model = File(instrumentation.targetContext.noBackupFilesDir, "models/ggml-tiny.en-q5_1.bin")
        assumeTrue("Install Tiny English before running the optional inference test", model.isFile)
        val updates = mutableListOf<WritingProgress>()
        val text = runBlocking { WhisperTranscriber().transcribe(model.absolutePath, SpeechFixture().samples(), "en", updates::add) }.lowercase()
        assertTrue("Expected JFK speech in transcript", text.contains("ask not") && text.contains("country"))
        assertTrue("Expected progress while Whisper writes", updates.any { it.pieces > 0 })
    }
}
