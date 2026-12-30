package com.griffinboris.griffboard

import androidx.test.platform.app.InstrumentationRegistry
import com.griffinboris.griffboard.voice.RecordingProgress
import com.griffinboris.griffboard.voice.VoiceRecorder
import kotlinx.coroutines.CompletableDeferred
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SpeechFixture : VoiceRecorder {
    private val stopped = CompletableDeferred<Unit>()

    override suspend fun record(onProgress: suspend (RecordingProgress) -> Unit): FloatArray {
        stopped.await()
        return samples()
    }

    override fun stop() { stopped.complete(Unit) }

    fun samples(): FloatArray {
        val wav = InstrumentationRegistry.getInstrumentation().context.assets.open("jfk.wav").use { it.readBytes() }
        val buffer = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(12)
        while (true) {
            val tag = ByteArray(4).also { buffer.get(it) }.toString(Charsets.US_ASCII)
            val length = buffer.int
            if (tag == "data") return FloatArray(length / 2) { buffer.short / 32768f }
            buffer.position(buffer.position() + length + length % 2)
        }
    }
}
