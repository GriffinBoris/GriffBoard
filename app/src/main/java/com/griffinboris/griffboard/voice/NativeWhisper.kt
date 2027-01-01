package com.griffinboris.griffboard.voice

object NativeWhisper {
    init { System.loadLibrary("griffboard") }
    external fun create(): Long
    external fun cancel(handle: Long)
    external fun release(handle: Long)
    /** How much of the audio is finished. It moves once per 30 seconds of speech. */
    external fun percent(handle: Long): Int
    /** Pieces of text, about one word each, written for the part after [percent]. */
    external fun pieces(handle: Long): Int
    external fun transcribe(handle: Long, path: String, samples: FloatArray, language: String, threads: Int): ByteArray
}
