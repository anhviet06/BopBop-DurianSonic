package com.bopbop.core

import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutionException

/** TEST_ONLY model (random init). Proves engine lifecycle behaviour only. */
class CoreEngineLifecycleTest {
    private val inst = InstrumentationRegistry.getInstrumentation()

    private fun asset(name: String) = inst.context.assets.open(name).use { it.readBytes() }
    private fun floats(b: ByteArray): FloatArray {
        val fb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(fb.remaining()).also { fb.get(it) }
    }

    private fun loadedEngine(): CoreEngine {
        val f = File(inst.targetContext.cacheDir, "TEST_ONLY_random_init.mpk").apply { writeBytes(asset("TEST_ONLY_random_init.mpk")) }
        return CoreEngine.create().also { it.load(f.absolutePath, String(asset("TEST_ONLY_random_init.meta.json"))).get() }
    }

    @Test fun closeOnUiThreadWhileAnalyzing_doesNotBlock_andQueuedWorkFinishes() {
        val engine = loadedEngine()
        val pcm = floats(asset("TEST_ONLY_sig_taps14_48k.pcm"))
        val running = engine.analyze(pcm, 48000) // ~0.4-1.7 s on the emulator
        Thread.sleep(50) // let it start
        var closeMs = -1.0
        inst.runOnMainSync {
            check(Looper.myLooper() == Looper.getMainLooper())
            val t0 = System.nanoTime()
            engine.close()
            closeMs = (System.nanoTime() - t0) / 1e6
        }
        assertTrue("close() took $closeMs ms on the UI thread", closeMs < 100.0)
        assertTrue(engine.isClosed)
        // the analysis that was already running still completes normally
        assertEquals(12, running.get().validTaps)
        // new work is refused with a failed future, not a crash
        try {
            engine.analyze(pcm, 48000).get()
            fail("expected failure after close")
        } catch (e: ExecutionException) {
            assertTrue(e.cause is IllegalStateException)
        }
        engine.close() // second close is harmless
    }

    @Test fun closeIsIdempotentAndSafeBeforeLoad() {
        val e = CoreEngine.create()
        e.close(); e.close()
        assertTrue(e.isClosed)
    }
}
