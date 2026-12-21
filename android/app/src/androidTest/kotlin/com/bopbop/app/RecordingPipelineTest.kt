package com.bopbop.app

import androidx.test.platform.app.InstrumentationRegistry
import com.bopbop.app.audio.MicInput
import com.bopbop.app.audio.MicUnavailableException
import com.bopbop.app.audio.PcmInput
import com.bopbop.app.audio.RealMeasureSource
import com.bopbop.app.audio.RealSources
import com.bopbop.app.audio.RecordingInfo
import com.bopbop.app.debug.RecordingHook
import com.bopbop.app.debug.SyntheticInput
import com.bopbop.app.debug.SyntheticScenario
import com.bopbop.app.debug.WavFile
import com.bopbop.app.domain.Availability
import com.bopbop.app.domain.ListenEvent
import com.bopbop.app.domain.ListenFailure
import com.bopbop.app.domain.MeasureOutcome
import com.bopbop.core.DetectionMode
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Phase 3 on the emulator. Synthetic signals are played through EXACTLY the code the microphone uses
 * (RealMeasureSource: live counter + auto-stop + final Strict analysis of the whole recording).
 * The class that the real model gives to synthetic tones means nothing; only the plumbing is tested.
 */
class RecordingPipelineTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app get() = inst.targetContext.applicationContext as BopBopApp
    private lateinit var saved: Thresholds

    @Before fun setUp() {
        app.modelLoad?.get()
        saved = app.thresholds
        // same values as thresholds.json except shorter waits so the "nothing heard" cases finish quickly
        app.thresholds = saved.copy(maxWaitSeconds = 6f, maxRecordSeconds = 30f)
    }

    @After fun tearDown() { app.thresholds = saved }

    private fun synth(s: SyntheticScenario, speed: Double = 4.0) =
        RealSources.withInput(app) { SyntheticInput(s, speed = speed) }

    private fun run(source: com.bopbop.app.domain.MeasureSource) = runBlocking { source.measure(app.thresholds.targetTaps).toList() }

    @Test fun cleanTaps_countsFive_stopsAfterTail_andResultIsFromWholeRecording() {
        val events = run(synth(SyntheticScenario.CLEAN_TAPS))
        val started = events.filterIsInstance<ListenEvent.Started>().single()
        assertTrue(started.info, "SYNTHETIC" in started.info)
        val taps = events.filterIsInstance<ListenEvent.Tap>().map { it.heard }
        assertEquals("live count goes up to the target", 5, taps.last())
        assertEquals("count never goes down", taps.sorted(), taps)
        assertTrue(events.any { it is ListenEvent.Analyzing })
        val done = events.last() as ListenEvent.Done

        // auto-stop: at least 0.8 s of audio after the 5th tap (taps at 0.8 + 1.2 k s -> 5th at 5.6 s)
        val rec = RecordingHook.last!!
        val seconds = rec.pcm.size.toFloat() / rec.sampleRate
        assertTrue("recorded $seconds s, expected >= 6.4 s after the last tap", seconds >= 5.6f + app.thresholds.tailSeconds)
        assertTrue("it must not keep recording for long: $seconds s", seconds < 9f)

        // the outcome equals what the core says about the WHOLE saved recording
        val a = app.engine.analyze(rec.pcm, rec.sampleRate, DetectionMode.STRICT).get()
        assertEquals(5, a.validTaps)
        assertEquals(RealMeasureSource.decide(a, app.thresholds), done.outcome)
    }

    @Test fun tapsInsideNoise_areStillCounted() {
        val events = run(synth(SyntheticScenario.NOISY_TAPS))
        assertEquals(5, events.filterIsInstance<ListenEvent.Tap>().last().heard)
        assertTrue("noisy taps must still give a result, got ${events.last()}", events.last() is ListenEvent.Done)
    }

    @Test fun steadyLoudNoise_isNotATap_warnsAndEndsAsTooNoisy() {
        val events = run(synth(SyntheticScenario.LOUD_NOISE_ONLY))
        assertTrue("no tap may be counted from noise", events.none { it is ListenEvent.Tap })
        assertTrue("a live warning must be shown", events.any { it is ListenEvent.Noise && it.tooLoud })
        assertEquals(ListenEvent.Failed(ListenFailure.TOO_NOISY), events.last())
    }

    @Test fun quietNoTaps_endsAsTimeout() {
        val events = run(synth(SyntheticScenario.QUIET_NO_TAPS))
        assertTrue(events.none { it is ListenEvent.Tap })
        assertEquals(ListenEvent.Failed(ListenFailure.TIMEOUT), events.last())
    }

    // ------------------------------------------------------------ failures of the stream itself
    private class Scripted(
        override val info: RecordingInfo = RecordingInfo("TEST", 44_100, null, null, null, synthetic = true),
        private val onRead: (FloatArray, Int) -> Int,
    ) : PcmInput {
        val closed = AtomicBoolean(false)
        @Volatile override var interruption: ListenFailure? = null
        private var calls = 0
        override fun start() {}
        override fun read(buffer: FloatArray): Int = onRead(buffer, calls++)
        override fun close() { closed.set(true) }
    }

    private fun with(input: PcmInput) = RealSources.withInput(app) { input }

    @Test fun micBusy_whenOpeningFails() {
        val src = RealSources.withInput(app) { throw MicUnavailableException("busy") }
        assertEquals(listOf<ListenEvent>(ListenEvent.Failed(ListenFailure.MIC_BUSY)), run(src))
    }

    @Test fun micBusy_whenStreamDies() {
        val input = Scripted { b, n -> if (n < 3) { b.fill(0.001f); b.size } else -1 }
        assertEquals(ListenEvent.Failed(ListenFailure.MIC_BUSY), run(with(input)).last())
        assertTrue("input must be closed", input.closed.get())
    }

    @Test fun incomingCall_orFocusLoss_interrupts() {
        val input = Scripted { b, n -> b.fill(0.001f); Thread.sleep(20); if (n == 5) { /* below */ }; b.size }
        val src = with(input)
        val t = Thread { Thread.sleep(300); input.interruption = ListenFailure.INTERRUPTED }
        t.start()
        assertEquals(ListenEvent.Failed(ListenFailure.INTERRUPTED), run(src).last())
        assertTrue(input.closed.get())
    }

    @Test fun clippedAudio_isReported() {
        val input = Scripted { b, _ -> for (i in b.indices) b[i] = if ((i / 20) % 2 == 0) 1f else -1f; Thread.sleep(10); b.size }
        assertEquals(ListenEvent.Failed(ListenFailure.CLIPPED), run(with(input)).last())
    }

    @Test fun cancelling_closesTheMicrophone() {
        val input = Scripted { b, _ -> b.fill(0.001f); Thread.sleep(50); b.size }
        runBlocking { with(input).measure(5).take(1).toList() } // takes Started, then the collector cancels
        assertTrue("input must be closed after cancel", input.closed.get())
    }

    @Test fun noModel_reportsNoModel() {
        val src = RealMeasureSource(app.engine, { app.thresholds }, { null }, Availability.NO_MODEL, false, false) { error("never opened") }
        assertEquals(listOf<ListenEvent>(ListenEvent.Failed(ListenFailure.NO_MODEL)), run(src))
    }

    // ------------------------------------------------------------ real microphone (emulator's virtual mic)
    @Test fun realMicrophone_opens_and_streams_samples() {
        inst.uiAutomation.executeShellCommand("pm grant ${app.packageName} android.permission.RECORD_AUDIO").close()
        Thread.sleep(500)
        val mic = MicInput(app)
        mic.use {
            it.start()
            val buf = FloatArray(it.info.sampleRate / 10)
            var total = 0
            var peak = 0f
            repeat(20) { _ -> val n = it.read(buf); assertTrue("read returned $n", n > 0); total += n; for (i in 0 until n) peak = maxOf(peak, kotlin.math.abs(buf[i])) }
            android.util.Log.i("BOPBOP_BENCH", "mic info=${it.info.describe()} samples=$total peak=$peak")
            assertTrue(it.info.source == "UNPROCESSED" || it.info.source == "VOICE_RECOGNITION")
            assertTrue(it.info.sampleRate in listOf(48_000, 44_100, 32_000, 22_050, 16_000))
            assertTrue(total >= it.info.sampleRate) // >= 1 s in ~2 s
        }
    }

    @Test fun realMicrophone_wholeMeasurement_endsCleanly_withoutCrash() {
        inst.uiAutomation.executeShellCommand("pm grant ${app.packageName} android.permission.RECORD_AUDIO").close()
        Thread.sleep(500)
        app.thresholds = app.thresholds.copy(maxWaitSeconds = 3f)
        val events = run(RealSources.microphone(app))
        android.util.Log.i("BOPBOP_BENCH", "mic measurement events=${events.map { it::class.simpleName }} last=${events.last()}")
        assertTrue(events.first() is ListenEvent.Started)
        // the emulator's virtual mic is silent/noise: it must end as a clear failure or (if noise looked like taps) a result, never hang
        assertTrue(events.last() is ListenEvent.Failed || events.last() is ListenEvent.Done)
    }

    // ------------------------------------------------------------ debug: WAV saving
    @Test fun wavFile_has_a_valid_header_and_all_samples() {
        run(synth(SyntheticScenario.CLEAN_TAPS, speed = 8.0))
        val rec = RecordingHook.last!!
        val out = ByteArrayOutputStream()
        WavFile.write(rec.pcm, rec.sampleRate, out)
        val b = out.toByteArray()
        assertEquals("RIFF", String(b, 0, 4)); assertEquals("WAVE", String(b, 8, 4)); assertEquals("data", String(b, 36, 4))
        assertEquals(44 + rec.pcm.size * 2, b.size)
        val sr = (b[24].toInt() and 0xff) or ((b[25].toInt() and 0xff) shl 8) or ((b[26].toInt() and 0xff) shl 16)
        assertEquals(rec.sampleRate, sr)
        val path = WavFile.save(inst.targetContext, rec)
        android.util.Log.i("BOPBOP_BENCH", "wav saved to $path")
        assertTrue(path.endsWith(".wav"))
    }
}
