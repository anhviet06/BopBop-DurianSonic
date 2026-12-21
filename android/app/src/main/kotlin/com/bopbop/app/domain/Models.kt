package com.bopbop.app.domain

import kotlinx.coroutines.flow.Flow

enum class RipenessKind { UNRIPE, RIPE, OVERRIPE }

/** Shown as words (Cao / Vừa), never as a percentage. Thresholds wait for T1.5. */
enum class Confidence { HIGH, MEDIUM }

sealed interface MeasureOutcome {
    data class Ripeness(val kind: RipenessKind, val confidence: Confidence) : MeasureOutcome

    /** "Chưa chắc": no ripeness is given (spec US1.4). */
    data object Uncertain : MeasureOutcome
}

/** Why a measurement stopped without a ripeness result. */
enum class ListenFailure { NO_MODEL, TOO_NOISY, TIMEOUT, CLIPPED, MIC_BUSY, INTERRUPTED, BACKGROUNDED, ERROR }

sealed interface ListenEvent {
    /** Recording started; [info] says which source/rate/effects were really used (debug builds show it). */
    data class Started(val info: String, val targetTaps: Int) : ListenEvent

    /** Surroundings too loud right now (live warning, listening continues). */
    data class Noise(val tooLoud: Boolean) : ListenEvent
    data class Tap(val heard: Int, val target: Int) : ListenEvent
    data object Analyzing : ListenEvent
    data class Done(val outcome: MeasureOutcome) : ListenEvent
    data class Failed(val reason: ListenFailure) : ListenEvent
}

enum class Availability { AVAILABLE, NO_MODEL }

/**
 * Where measurements come from. The UI only knows this interface. Phase 3 supplies the real implementation
 * (microphone -> Rust core). Debug builds use a fake; release builds use [NoModelSource] until a real one exists.
 * Cancelling collection of [measure] stops listening.
 */
interface MeasureSource {
    /** True for simulated data; the UI then shows the "DỮ LIỆU GIẢ" banner on every screen. */
    val isFake: Boolean

    /** True when the source records from the microphone (needs the RECORD_AUDIO permission). */
    val needsMicrophone: Boolean get() = false
    val availability: Availability
    fun measure(targetTaps: Int): Flow<ListenEvent>
}

enum class Feedback { CORRECT, WRONG }

/** Real measurements are stored on the device (data/HistoryStore); entries from fake sources stay in memory only. */
data class HistoryEntry(
    val id: Long,
    val timeMillis: Long,
    val kind: RipenessKind,
    val confidence: Confidence,
    val feedback: Feedback? = null,
    /** Set when the user said "Sai" and chose what the fruit really was. */
    val trueKind: RipenessKind? = null,
)
