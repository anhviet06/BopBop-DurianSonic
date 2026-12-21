package com.bopbop.app.audio

import com.bopbop.app.Thresholds
import com.bopbop.app.debug.RecordingHook
import com.bopbop.app.domain.Availability
import com.bopbop.app.domain.Confidence
import com.bopbop.app.domain.ListenEvent
import com.bopbop.app.domain.ListenFailure
import com.bopbop.app.domain.MeasureOutcome
import com.bopbop.app.domain.MeasureSource
import com.bopbop.app.domain.RipenessKind
import com.bopbop.core.Analysis
import com.bopbop.core.CoreEngine
import com.bopbop.core.CoreException
import com.bopbop.core.DetectionMode
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.ExecutionException
import java.util.concurrent.Future
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Real measurement: [PcmInput] -> growing buffer -> (a) cheap live counter in the Rust core, only to show the number
 * and to stop automatically, and (b) when enough taps were heard, the final Strict analysis of the WHOLE recording.
 * The result never comes from the live counter.
 */
class RealMeasureSource(
    private val engine: CoreEngine,
    private val thresholds: () -> Thresholds,
    private val modelReady: () -> Future<*>?,
    override val availability: Availability,
    private val needsMic: Boolean,
    override val isFake: Boolean,
    private val openInput: () -> PcmInput,
) : MeasureSource {
    override val needsMicrophone: Boolean get() = needsMic

    override fun measure(targetTaps: Int): Flow<ListenEvent> = flow {
        val t = thresholds()
        val target = t.targetTaps
        RecordingHook.clear()
        if (availability != Availability.AVAILABLE) {
            emit(ListenEvent.Failed(ListenFailure.NO_MODEL)); return@flow
        }
        try {
            modelReady()?.get()
        } catch (e: ExecutionException) {
            emit(ListenEvent.Failed(ListenFailure.NO_MODEL)); return@flow
        }
        val input = try {
            openInput()
        } catch (e: MicUnavailableException) {
            emit(ListenEvent.Failed(ListenFailure.MIC_BUSY)); return@flow
        }
        input.use {
            try {
                it.start()
            } catch (e: MicUnavailableException) {
                emit(ListenEvent.Failed(ListenFailure.MIC_BUSY)); return@flow
            }
            val sr = it.info.sampleRate
            emit(ListenEvent.Started(it.info.describe(), target))

            var buf = FloatArray(sr * 12)
            var n = 0
            val chunk = FloatArray(sr / 10)
            var clipped = 0L
            var counted = 0
            var lastCenterSec = 0f
            var lastProgressSec = 0f
            var nextCountAt = (t.countEverySeconds * sr).toInt()
            val recent = ArrayDeque<Float>() // RMS of the last 100 ms chunks
            var noisySinceSec = -1f
            var noisy = false

            while (true) {
                currentCoroutineContext().ensureActive()
                it.interruption?.let { why -> emit(ListenEvent.Failed(why)); return@flow }
                val got = it.read(chunk)
                if (got < 0) { emit(ListenEvent.Failed(ListenFailure.MIC_BUSY)); return@flow }
                if (got == 0) continue
                if (n + got > buf.size) {
                    if (n + got > (t.maxRecordSeconds * sr).toInt()) break
                    buf = buf.copyOf(buf.size * 2)
                }
                var sumSq = 0.0
                for (i in 0 until got) {
                    val v = chunk[i]
                    buf[n + i] = v
                    sumSq += v * v
                    if (abs(v) >= 0.99f) clipped++
                }
                n += got
                val sec = n.toFloat() / sr
                recent.addLast(sqrt(sumSq / got).toFloat())
                while (recent.size > 20) recent.removeFirst()

                // live noise warning: the quiet half of the last 2 s is still loud
                if (recent.size >= 10) {
                    val floor = recent.sorted()[recent.size / 2]
                    val loud = floor > t.noisyFloorRms
                    if (loud && noisySinceSec < 0) noisySinceSec = sec
                    if (!loud) noisySinceSec = -1f
                    val now = loud && sec - noisySinceSec >= t.noisyForSeconds
                    if (now != noisy) { noisy = now; emit(ListenEvent.Noise(noisy)) }
                }

                if (n >= nextCountAt) {
                    nextCountAt = n + (t.countEverySeconds * sr).toInt()
                    val c = engine.countTaps(buf.copyOf(n), sr).get()
                    if (c.count > counted) {
                        counted = c.count
                        lastProgressSec = sec
                        emit(ListenEvent.Tap(minOf(counted, target), target))
                    }
                    if (c.count > 0) lastCenterSec = c.lastCenter22k / 22_050f
                }
                val enough = counted >= target && sec >= lastCenterSec + t.tailSeconds
                val stalled = sec - lastProgressSec >= t.maxWaitSeconds
                if (enough || stalled || sec >= t.maxRecordSeconds) break
            }

            val pcm = buf.copyOf(n)
            RecordingHook.onRecorded(pcm, sr, it.info.describe())
            if (clipped.toFloat() / n > t.clippedFraction) { emit(ListenEvent.Failed(ListenFailure.CLIPPED)); return@flow }
            if (counted < t.minValidTaps) {
                emit(ListenEvent.Failed(if (noisy) ListenFailure.TOO_NOISY else ListenFailure.TIMEOUT)); return@flow
            }
            emit(ListenEvent.Analyzing)
            val a = try {
                engine.analyze(pcm, sr, DetectionMode.STRICT).get()
            } catch (e: ExecutionException) {
                val code = (e.cause as? CoreException)?.code
                emit(ListenEvent.Failed(if (code == "NO_TAPS" || code == "TOO_SHORT") (if (noisy) ListenFailure.TOO_NOISY else ListenFailure.TIMEOUT) else ListenFailure.ERROR))
                return@flow
            }
            emit(ListenEvent.Done(decide(a, t)))
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        /** Provisional decision rule (thresholds.json): too few taps or a weak top probability -> "Chưa chắc". */
        fun decide(a: Analysis, t: Thresholds): MeasureOutcome {
            val p = a.recordingProbs
            val top = p.max()
            if (a.validTaps < t.minValidTaps || top < t.uncertainBelow) return MeasureOutcome.Uncertain
            val kind = when (p.indices.maxByOrNull { p[it] }) {
                0 -> RipenessKind.UNRIPE
                1 -> RipenessKind.RIPE
                else -> RipenessKind.OVERRIPE
            }
            return MeasureOutcome.Ripeness(kind, if (top >= t.highConfidenceAtLeast) Confidence.HIGH else Confidence.MEDIUM)
        }
    }
}
