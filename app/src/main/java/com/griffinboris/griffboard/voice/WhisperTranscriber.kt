package com.griffinboris.griffboard.voice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WhisperTranscriber : VoiceTranscriber {
    private var handle = 0L

    override suspend fun transcribe(path: String, audio: FloatArray, language: String,
        onProgress: (WritingProgress) -> Unit): String {
        check(handle == 0L) { "Transcription is already active." }
        handle = NativeWhisper.create()
        try {
            return coroutineScope {
                val reports = launch {
                    val seconds = audio.size / AudioSignal.SAMPLE_RATE.toFloat()
                    while (isActive) {
                        onProgress(WritingProgress(seconds * NativeWhisper.percent(handle) / 100, NativeWhisper.pieces(handle)))
                        delay(REPORT_MILLIS)
                    }
                }
                val result = withContext(Dispatchers.IO) {
                    NativeWhisper.transcribe(handle, path, audio, language,
                        Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
                }
                reports.cancel()
                result.toString(Charsets.UTF_8)
            }
        } finally {
            NativeWhisper.release(handle)
            handle = 0L
        }
    }
    override fun cancel() { if (handle != 0L) NativeWhisper.cancel(handle) }

    private companion object { const val REPORT_MILLIS = 50L }
}
