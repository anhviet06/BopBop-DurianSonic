package com.bopbop.core

import android.os.Debug
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutionException
import java.util.concurrent.Future
import kotlin.math.abs

/**
 * TEST_ONLY: uses a RANDOM-INIT model (assets/TEST_ONLY_random_init.*). It proves that Kotlin<->JNI<->Rust gives the
 * same numbers as the PC. It says nothing about ripeness accuracy and is never packaged in the main APK.
 */
class CoreParityTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val testAssets = inst.context.assets
    private val cache = inst.targetContext.cacheDir
    private lateinit var engine: CoreEngine
    private lateinit var mpkPath: String
    private lateinit var metaJson: String

    private fun asset(name: String): ByteArray = testAssets.open(name).use { it.readBytes() }
    private fun floats(b: ByteArray): FloatArray {
        val fb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(fb.remaining()).also { fb.get(it) }
    }

    @Before fun setUp() {
        val f = File(cache, "TEST_ONLY_random_init.mpk")
        f.writeBytes(asset("TEST_ONLY_random_init.mpk"))
        mpkPath = f.absolutePath
        metaJson = String(asset("TEST_ONLY_random_init.meta.json"))
        engine = CoreEngine.create()
    }

    @After fun tearDown() { engine.close() }

    private fun <T> Future<T>.getOrCoreException(): T = try { get() } catch (e: ExecutionException) { throw (e.cause ?: e) }

    private fun expect(name: String) = JSONObject(String(asset("TEST_ONLY_exp_$name.json")))
    private fun pcm(name: String) = floats(asset("TEST_ONLY_sig_$name.pcm"))

    @Test fun nativeLibraryLoadsAndReportsVersion() {
        val v = engine.version().getOrCoreException()
        Log.i("BOPBOP_BENCH", "version=$v abi=${android.os.Build.SUPPORTED_ABIS.joinToString()}")
        assertTrue(v, v.startsWith("durian-sonic-android"))
    }

    @Test fun dspMatchesPc_tapCount_and_features_within_1e4() {
        var worstPhys = 0f
        var worstMel = 0f
        for (name in listOf("taps5_22k", "taps3_44k", "taps14_48k")) {
            val exp = expect(name)
            val sr = exp.getInt("sample_rate")
            val ex = engine.extractTaps(pcm(name), sr).getOrCoreException()
            assertEquals("$name tap count", exp.getInt("n_taps"), ex.taps.size)
            assertEquals("$name onsets", exp.getInt("onsets_found"), ex.onsetsFound)
            val phys = exp.getJSONArray("physics")
            val centers = exp.getJSONArray("centers")
            val mel = floats(asset("TEST_ONLY_exp_$name.mel"))
            ex.taps.forEachIndexed { k, t ->
                assertEquals("$name center $k", centers.getInt(k), t.center)
                for (j in 0 until 4) worstPhys = maxOf(worstPhys, abs(t.physics[j] - phys.getJSONArray(k).getDouble(j).toFloat()))
                for (i in 0 until 128 * 128) worstMel = maxOf(worstMel, abs(t.mel[i] - mel[k * 128 * 128 + i]))
            }
        }
        Log.i("BOPBOP_BENCH", "dsp_parity worst_physics_abs=$worstPhys worst_mel_abs=$worstMel")
        assertTrue("physics diff $worstPhys", worstPhys <= 1e-4f)
        assertTrue("mel diff $worstMel", worstMel <= 1e-4f)
    }

    @Test fun probabilitiesMatchPc_within_0_01() {
        engine.load(mpkPath, metaJson).getOrCoreException()
        var worst = 0f
        var spread = 0f
        for (name in listOf("taps5_22k", "taps3_44k", "taps14_48k")) {
            val exp = expect(name)
            val a = engine.analyze(pcm(name), exp.getInt("sample_rate")).getOrCoreException()
            assertEquals(exp.getInt("n_taps"), a.validTaps)
            val tp = exp.getJSONArray("tap_probs")
            for (k in 0 until a.validTaps) for (c in 0..2) worst = maxOf(worst, abs(a.tapProbs[k][c] - tp.getJSONArray(k).getDouble(c).toFloat()))
            val rp = exp.getJSONArray("recording_probs")
            for (c in 0..2) {
                worst = maxOf(worst, abs(a.recordingProbs[c] - rp.getDouble(c).toFloat()))
                spread = maxOf(spread, abs(rp.getDouble(c).toFloat() - 1f / 3f))
            }
        }
        Log.i("BOPBOP_BENCH", "prob_parity worst_abs=$worst max_distance_from_uniform=$spread")
        assertTrue("prob diff $worst", worst <= 0.01f)
        // NOTE: a random-init model gives near-uniform probabilities (spread is tiny), so this check has LOW power;
        // the strong evidence is the DSP/mel parity above. Reported in reports/phase-1b-2a.md.
    }

    private fun code(f: () -> Unit): String = try { f(); "NO_EXCEPTION" } catch (e: CoreException) { e.code }

    @Test fun errorsBecomeKotlinExceptions_notCrashes() {
        engine.load(mpkPath, metaJson).getOrCoreException()
        assertEquals("EMPTY_AUDIO", code { engine.analyze(FloatArray(0), 22050).getOrCoreException() })
        assertEquals("TOO_SHORT", code { engine.analyze(FloatArray(1000) { 0.1f }, 22050).getOrCoreException() })
        assertEquals("NO_TAPS", code { engine.analyze(FloatArray(3 * 22050), 22050).getOrCoreException() })
        assertEquals("INVALID_SAMPLE_RATE", code { engine.analyze(FloatArray(30000) { 0.1f }, 0).getOrCoreException() })
        assertEquals("INVALID_SAMPLES", code { engine.analyze(FloatArray(30000) { Float.NaN }, 22050).getOrCoreException() })
        val e = CoreEngine.create()
        try {
            assertEquals("MODEL_LOAD", code { e.load(File(cache, "missing.mpk").absolutePath, metaJson).getOrCoreException() })
            val bad = File(cache, "bad.mpk").apply { writeText("not a model") }
            assertEquals("MODEL_LOAD", code { e.load(bad.absolutePath, metaJson).getOrCoreException() })
            assertEquals("META_INVALID", code { e.load(mpkPath, "{}").getOrCoreException() })
        } finally { e.close() }
    }

    @Test fun rustPanicBecomesException_andEngineSurvives() {
        engine.load(mpkPath, metaJson).getOrCoreException()
        assertEquals("PANIC", code { engine.debugPanic().getOrCoreException() })
        val a = engine.analyze(pcm("taps5_22k"), 22050).getOrCoreException()
        assertEquals(5, a.validTaps)
    }

    private fun vmKb(key: String): Long =
        File("/proc/self/status").readLines().first { it.startsWith(key) }.filter { it.isDigit() }.toLong()

    @Test fun measure_load_and_analyze12Taps() {
        val sig = pcm("taps14_48k")
        val loads = (0 until 3).map {
            val t0 = System.nanoTime()
            engine.load(mpkPath, metaJson).getOrCoreException()
            (System.nanoTime() - t0) / 1e6
        }
        val rssAfterLoad = vmKb("VmRSS:")
        val first = engine.analyze(sig, 48000).getOrCoreException()
        assertEquals(12, first.validTaps)
        val ms = ArrayList<Double>()
        val rustMs = ArrayList<Double>()
        repeat(20) {
            val t0 = System.nanoTime()
            val a = engine.analyze(sig, 48000).getOrCoreException()
            ms.add((System.nanoTime() - t0) / 1e6)
            rustMs.add(a.rustElapsedUs / 1000.0)
        }
        val s = ms.sorted()
        val r = rustMs.sorted()
        val json = JSONObject()
            .put("abi", android.os.Build.SUPPORTED_ABIS[0]).put("model", android.os.Build.MODEL)
            .put("is_emulator", android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.HARDWARE.contains("ranchu"))
            .put("load_ms_each", JSONArray(loads)).put("analyze12_ms_median", s[s.size / 2]).put("analyze12_ms_max", s.last())
            .put("analyze12_ms_min", s.first()).put("rust_ms_median", r[r.size / 2]).put("rust_ms_max", r.last())
            .put("vmrss_kb_after_load", rssAfterLoad).put("vmrss_kb_after_analyze", vmKb("VmRSS:")).put("vmhwm_kb_peak", vmKb("VmHWM:"))
            .put("native_heap_kb", Debug.getNativeHeapAllocatedSize() / 1024)
        Log.i("BOPBOP_BENCH", "bench=$json")
        File(inst.targetContext.filesDir, "bench.json").writeText(json.toString())
    }
}
