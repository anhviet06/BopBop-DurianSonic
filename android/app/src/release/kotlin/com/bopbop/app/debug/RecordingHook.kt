package com.bopbop.app.debug

/** Release: recordings are never kept or saved. */
object RecordingHook {
    fun clear() {
    }

    @Suppress("UNUSED_PARAMETER")
    fun onRecorded(pcm: FloatArray, sampleRate: Int, info: String) {
    }
}
