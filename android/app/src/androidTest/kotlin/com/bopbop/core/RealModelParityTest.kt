package com.bopbop.core

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * The REAL model (assets/model/, not in git) on SYNTHETIC signals: emulator must match the PC within 0.01.
 * This checks plumbing and numerics only. It is NOT an accuracy test: no real audio has been used.
 */
class RealModelParityTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun testAsset(n: String) = inst.context.assets.open(n).use { it.readBytes() }
    private fun appAsset(n: String) = inst.targetContext.assets.open(n).use { it.readBytes() }
    private fun floats(b: ByteArray): FloatArray {
        val fb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(fb.remaining()).also { fb.get(it) }
    }

    @Test fun realModelOnEmulatorMatchesPc_within_0_01() {
        val mpk = File(inst.targetContext.cacheDir, "durian_android.mpk").apply { writeBytes(appAsset("model/durian_android.mpk")) }
        val meta = String(appAsset("model/durian_android.meta.json"))
        val engine = CoreEngine.create()
        try {
            val t0 = System.nanoTime()
            engine.load(mpk.absolutePath, meta).get()
            val loadMs = (System.nanoTime() - t0) / 1e6
            var worst = 0f
            var spread = 0f
            for (name in listOf("taps5_22k", "taps3_44k", "taps14_48k")) {
                val exp = JSONObject(String(testAsset("TEST_ONLY_real_exp_$name.json")))
                val a = engine.analyze(floats(testAsset("TEST_ONLY_sig_$name.pcm")), exp.getInt("sample_rate")).get()
                assertEquals(exp.getInt("n_taps"), a.validTaps)
                val tp = exp.getJSONArray("tap_probs")
                for (k in 0 until a.validTaps) for (c in 0..2) worst = maxOf(worst, abs(a.tapProbs[k][c] - tp.getJSONArray(k).getDouble(c).toFloat()))
                val rp = exp.getJSONArray("recording_probs")
                for (c in 0..2) {
                    worst = maxOf(worst, abs(a.recordingProbs[c] - rp.getDouble(c).toFloat()))
                    spread = maxOf(spread, abs(rp.getDouble(c).toFloat() - 1f / 3f))
                }
            }
            Log.i("BOPBOP_BENCH", "real_model load_ms=$loadMs prob_parity worst_abs=$worst max_distance_from_uniform=$spread")
            assertTrue("prob diff $worst", worst <= 0.01f)
            assertTrue("real model should give non-uniform probabilities on these signals: $spread", spread > 0.1f)
        } finally { engine.close() }
    }
}
