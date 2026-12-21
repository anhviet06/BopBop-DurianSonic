package com.bopbop.app.debug

/** DEBUG BUILDS ONLY: keeps the last raw recording so it can be saved as WAV for error analysis. */
object RecordingHook {
    class Recorded(val pcm: FloatArray, val sampleRate: Int, val info: String, val timeMillis: Long)

    @Volatile
    var last: Recorded? = null
        private set

    /** A new measurement starts: forget the previous recording so the save button never offers a stale one. */
    fun clear() { last = null }

    fun onRecorded(pcm: FloatArray, sampleRate: Int, info: String) {
        last = Recorded(pcm, sampleRate, info, System.currentTimeMillis())
    }
}
