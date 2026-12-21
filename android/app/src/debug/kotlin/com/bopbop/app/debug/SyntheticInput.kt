package com.bopbop.app.debug

import com.bopbop.app.audio.PcmInput
import com.bopbop.app.audio.RecordingInfo
import com.bopbop.app.domain.ListenFailure
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** DEBUG BUILDS ONLY. Signals that are played, in real time, through exactly the same recording session as the mic. */
enum class SyntheticScenario { CLEAN_TAPS, NOISY_TAPS, LOUD_NOISE_ONLY, QUIET_NO_TAPS }

class SyntheticInput(
    private val scenario: SyntheticScenario,
    sampleRate: Int = 44_100,
    /** 1.0 = real time. Tests use more than 1 to stay fast. */
    private val speed: Double = 1.0,
) : PcmInput {
    private val sr = sampleRate
    private var produced = 0L
    private var rng = 12345u
    private var startNs = 0L

    override val info = RecordingInfo("SYNTHETIC:${scenario.name}", sampleRate, null, null, null, synthetic = true)
    override val interruption: ListenFailure? = null

    override fun start() { startNs = System.nanoTime(); produced = 0 }

    private fun noise(): Double {
        rng = rng * 1664525u + 1013904223u
        return ((rng shr 8).toDouble() / (1 shl 24).toDouble()) * 2.0 - 1.0
    }

    private fun tapAt(t: Double): Double {
        // taps every 1.2 s starting at 0.8 s: damped 900 Hz + 2.3x partial, like testsig in the Rust tests
        if (t < 0.8) return 0.0
        val d = (t - 0.8) % 1.2
        val env = 0.8 * exp(-d / 0.08)
        return env * (sin(2 * PI * 900 * d) + 0.4 * sin(2 * PI * 900 * 2.3 * d))
    }

    override fun read(buffer: FloatArray): Int {
        val n = buffer.size
        // pace to real time
        val dueNs = ((produced + n).toDouble() / sr / speed * 1e9).toLong()
        val wait = (startNs + dueNs - System.nanoTime()) / 1_000_000
        if (wait > 0) Thread.sleep(wait)
        for (i in 0 until n) {
            val t = (produced + i).toDouble() / sr
            val v = when (scenario) {
                SyntheticScenario.CLEAN_TAPS -> tapAt(t) + 0.003 * noise()
                SyntheticScenario.NOISY_TAPS -> tapAt(t) + 0.08 * noise()
                SyntheticScenario.LOUD_NOISE_ONLY -> 0.30 * noise()
                SyntheticScenario.QUIET_NO_TAPS -> 0.001 * noise()
            }
            buffer[i] = v.coerceIn(-1.0, 1.0).toFloat()
        }
        produced += n
        return n
    }

    override fun close() {}
}
