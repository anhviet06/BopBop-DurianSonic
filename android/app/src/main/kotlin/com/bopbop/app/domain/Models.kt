package com.bopbop.app.domain

import kotlinx.coroutines.flow.Flow

/** Number of clear taps needed before the app stops listening and analyses. Provisional (spec section 10.2, T1.5). */
const val DEFAULT_TARGET_TAPS = 5

enum class RipenessKind { UNRIPE, RIPE, OVERRIPE }

/** Shown as words (Cao / Vừa), never as a percentage. Thresholds wait for T1.5. */
enum class Confidence { HIGH, MEDIUM }

sealed interface MeasureOutcome {
    data class Ripeness(val kind: RipenessKind, val confidence: Confidence) : MeasureOutcome

    /** "Chưa chắc": no ripeness is given (spec US1.4). */
    data object Uncertain : MeasureOutcome
}

enum class ListenFailure { NO_MODEL, TOO_NOISY, TIMEOUT }

sealed interface ListenEvent {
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
    val availability: Availability
    fun measure(targetTaps: Int): Flow<ListenEvent>
}

enum class Feedback { CORRECT, WRONG }

/** In-memory only (Phase 5 adds on-device storage). */
data class HistoryEntry(
    val id: Long,
    val timeMillis: Long,
    val kind: RipenessKind,
    val confidence: Confidence,
    val feedback: Feedback? = null,
)
