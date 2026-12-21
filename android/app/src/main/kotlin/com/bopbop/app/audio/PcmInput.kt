package com.bopbop.app.audio

import com.bopbop.app.domain.ListenFailure
import java.io.Closeable

/** What was really used to record (Android may not honour what we ask for). */
data class RecordingInfo(
    val source: String,
    val sampleRate: Int,
    val agcDisabled: Boolean?,
    val noiseSuppressorDisabled: Boolean?,
    val echoCancelerDisabled: Boolean?,
    val synthetic: Boolean = false,
) {
    fun describe(): String =
        "$source @ ${sampleRate} Hz, AGC ${fx(agcDisabled)}, NS ${fx(noiseSuppressorDisabled)}, AEC ${fx(echoCancelerDisabled)}" +
            if (synthetic) " [SYNTHETIC]" else ""

    private fun fx(off: Boolean?) = when (off) {
        null -> "n/a"
        true -> "off"
        false -> "ON(could not disable)"
    }
}

/** The microphone could not be opened (busy, in a call, blocked). */
class MicUnavailableException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * A stream of mono PCM floats in [-1, 1]. The real implementation is [MicInput]; debug builds also have a synthetic
 * one that is played through exactly the same session code.
 */
interface PcmInput : Closeable {
    val info: RecordingInfo
    fun start()

    /** Blocks until some samples are available. Returns the count, or -1 when the stream is dead. */
    fun read(buffer: FloatArray): Int

    /** Set by callbacks when the stream was taken away (call, other app, focus loss). */
    val interruption: ListenFailure?
}
