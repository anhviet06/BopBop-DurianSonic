package com.bopbop.core

/** Raw JNI declarations. Use [CoreEngine]; do not call these on the main thread. */
internal object NativeCore {
    init {
        System.loadLibrary("durian_sonic_android")
    }

    external fun nativeVersion(): String
    external fun nativeLoad(mpkPath: String, metaJson: String): Long
    external fun nativeFree(handle: Long)
    external fun nativeAnalyze(handle: Long, pcm: FloatArray, sampleRate: Int, mode: Int): String
    external fun nativeExtractTaps(pcm: FloatArray, sampleRate: Int, mode: Int): FloatArray
    external fun nativeDebugPanic()
}
