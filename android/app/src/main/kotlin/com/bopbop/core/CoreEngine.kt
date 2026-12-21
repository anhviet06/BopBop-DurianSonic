package com.bopbop.core

import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class DetectionMode(val code: Int) { STRICT(0), ORIGINAL_COMPAT(1) }

/** Strict noise-gate values (from thresholds.json). */
data class GateConfig(val minPeakToFloor: Float = 4.0f, val minPeakRms: Float = 0.002f)

/** Live counter output. Positions are in samples at 22,050 Hz. */
class TapCount(val count: Int, val lastCenter22k: Int, val samples22k: Int, val elapsedUs: Int)

class Analysis(
    val validTaps: Int,
    val onsetsFound: Int,
    val tapProbs: List<FloatArray>,
    val tapEntropy: FloatArray,
    val recordingProbs: FloatArray,
    val recordingEntropy: Float,
    val predictedClass: Int,
    val usedFallback: Boolean,
    val rustElapsedUs: Long,
)

/** Output of the DSP stage only. [mel] is row-major 128x128 per tap. */
class TapFeatures(val center: Int, val physics: FloatArray, val mel: FloatArray)
class Extraction(val usedFallback: Boolean, val onsetsFound: Int, val taps: List<TapFeatures>)

/**
 * Runs the Rust core on ONE dedicated background thread. All public blocking-free entry points return a
 * [Future]; the `*Blocking` variants refuse to run on the main thread. Native errors/panics surface as [CoreException].
 */
class CoreEngine private constructor(private val executor: ExecutorService) : Closeable {
    private var handle: Long = 0L
    private val closed = AtomicBoolean(false)
    private val loads = AtomicInteger(0)

    /** How many times a model was loaded into this engine (tests use it to prove a screen rotation does not reload). */
    val loadCount: Int get() = loads.get()
    val isClosed: Boolean get() = closed.get()

    /** Noise gate used by analyze/countTaps in Strict mode. Set once from thresholds.json at app start. */
    @Volatile
    var gate: GateConfig = GateConfig()

    /** Runs [block] on the engine thread. Fails the returned future (never throws) once the engine is closed. */
    internal fun <T> submit(block: () -> T): Future<T> = try {
        executor.submit(Callable { block() })
    } catch (e: RejectedExecutionException) {
        CompletableFuture<T>().also { it.completeExceptionally(IllegalStateException("engine closed", e)) }
    }

    private fun requireOffMainThread() {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Native core must not run on the UI thread" }
    }

    fun load(mpkPath: String, metaJson: String): Future<Unit> = submit {
        requireOffMainThread()
        if (handle != 0L) NativeCore.nativeFree(handle)
        handle = 0L
        handle = NativeCore.nativeLoad(mpkPath, metaJson)
        loads.incrementAndGet()
        Unit
    }

    fun analyze(pcm: FloatArray, sampleRate: Int, mode: DetectionMode = DetectionMode.STRICT): Future<Analysis> = submit {
        requireOffMainThread()
        check(handle != 0L) { "model not loaded" }
        val g = gate
        parse(NativeCore.nativeAnalyze(handle, pcm, sampleRate, mode.code, g.minPeakToFloor, g.minPeakRms))
    }

    fun extractTaps(pcm: FloatArray, sampleRate: Int, mode: DetectionMode = DetectionMode.STRICT): Future<Extraction> = submit {
        requireOffMainThread()
        val a = NativeCore.nativeExtractTaps(pcm, sampleRate, mode.code)
        val n = a[0].toInt()
        val stride = 5 + 128 * 128
        val taps = (0 until n).map { k ->
            val o = 3 + k * stride
            TapFeatures(a[o].toInt(), a.copyOfRange(o + 1, o + 5), a.copyOfRange(o + 5, o + stride))
        }
        Extraction(a[1] != 0f, a[2].toInt(), taps)
    }

    /** Cheap live counter (no model). Only for the on-screen number and auto-stop; the result comes from [analyze]. */
    fun countTaps(pcm: FloatArray, sampleRate: Int): Future<TapCount> = submit {
        requireOffMainThread()
        val g = gate
        val a = NativeCore.nativeCountTaps(pcm, sampleRate, g.minPeakToFloor, g.minPeakRms)
        TapCount(a[0], a[1], a[2], a[3])
    }

    fun version(): Future<String> = submit { NativeCore.nativeVersion() }

    /**
     * Non-blocking close: safe to call on the UI thread. Work already queued (including a running analysis) finishes
     * first, then the native model is freed on the engine thread and the thread stops. New work fails its future.
     */
    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try {
            executor.execute { if (handle != 0L) NativeCore.nativeFree(handle); handle = 0L }
        } catch (_: RejectedExecutionException) {
        }
        executor.shutdown()
    }

    companion object {
        fun create(): CoreEngine = CoreEngine(Executors.newSingleThreadExecutor { r -> Thread(r, "bopbop-core") })

        private fun floats(a: JSONArray) = FloatArray(a.length()) { a.getDouble(it).toFloat() }

        internal fun parse(json: String): Analysis {
            val o = JSONObject(json)
            val tp = o.getJSONArray("tap_probs")
            return Analysis(
                validTaps = o.getInt("valid_taps"),
                onsetsFound = o.getInt("onsets_found"),
                tapProbs = (0 until tp.length()).map { floats(tp.getJSONArray(it)) },
                tapEntropy = floats(o.getJSONArray("tap_entropy")),
                recordingProbs = floats(o.getJSONArray("recording_probs")),
                recordingEntropy = o.getDouble("recording_entropy").toFloat(),
                predictedClass = o.getInt("predicted_class"),
                usedFallback = o.getBoolean("used_fallback"),
                rustElapsedUs = o.getLong("rust_elapsed_us"),
            )
        }
    }
}
