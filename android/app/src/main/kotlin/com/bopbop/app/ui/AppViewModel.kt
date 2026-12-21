package com.bopbop.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bopbop.app.BopBopApp
import com.bopbop.app.domain.Availability
import com.bopbop.app.domain.Feedback
import com.bopbop.app.domain.HistoryEntry
import com.bopbop.app.domain.ListenEvent
import com.bopbop.app.domain.ListenFailure
import com.bopbop.app.domain.MeasureOutcome
import com.bopbop.app.domain.MeasureSource
import com.bopbop.app.domain.RipenessKind
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Screen { HOME, GUIDE, LISTENING, RESULT, HISTORY, SETTINGS, PERMISSION }

/** What the permission screen says. */
enum class PermissionUi { DENIED, PERMANENT }

data class ListeningUi(val heard: Int = 0, val target: Int = 5, val analyzing: Boolean = false, val noisy: Boolean = false)

sealed interface ResultUi {
    /** Ripeness result; [entryId] points to the history entry (feedback is stored there). */
    data class Ripeness(val entryId: Long) : ResultUi
    data object Uncertain : ResultUi
    data class Failure(val reason: ListenFailure) : ResultUi
}

data class UiState(
    val stack: List<Screen> = listOf(Screen.HOME),
    val listening: ListeningUi = ListeningUi(),
    val result: ResultUi? = null,
    /** REAL measurements, stored on the device. */
    val history: List<HistoryEntry> = emptyList(),
    /** Entries produced by fake sources: memory only, never stored, never mixed into [history]. */
    val fakeHistory: List<HistoryEntry> = emptyList(),
    val isFake: Boolean = false,
    val availability: Availability = Availability.AVAILABLE,
    val recordingInfo: String? = null,
    /** Home shows a short "why we need the microphone" dialog before the system permission dialog. */
    val showRationale: Boolean = false,
    val permission: PermissionUi? = null,
    val language: String? = null,
) {
    val screen: Screen get() = stack.last()

    /** The list the History screen shows: real data, or the session-only fake list while a fake source is active. */
    val shownHistory: List<HistoryEntry> get() = if (isFake) fakeHistory else history
}

/** Holds all UI state, so rotation keeps the back stack, the running measurement and the history. */
class AppViewModel : ViewModel() {
    private val app get() = BopBopApp.instance
    private val _state = MutableStateFlow(initial())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var job: Job? = null
    private var nextId = (_state.value.history.maxOfOrNull { it.id } ?: 0L) + 1

    private fun source(): MeasureSource = app.measureSource

    private fun initial(): UiState {
        val src = source()
        return UiState(
            stack = if (app.settings.guideSeen) listOf(Screen.HOME) else listOf(Screen.HOME, Screen.GUIDE),
            history = app.historyStore.load(),
            isFake = src.isFake,
            availability = src.availability,
            language = app.settings.language,
        )
    }

    /** Re-read the active source (the debug panel can switch it). */
    fun refreshSource() {
        val src = source()
        _state.update { it.copy(isFake = src.isFake, availability = src.availability) }
    }

    fun navigate(screen: Screen) = _state.update { it.copy(stack = it.stack + screen) }

    /** Back button / system back. Leaving the listening screen cancels the measurement. */
    fun back() {
        if (_state.value.screen == Screen.LISTENING) cancelMeasure()
        _state.update { if (it.stack.size > 1) it.copy(stack = it.stack.dropLast(1)) else it }
    }

    fun finishGuide() {
        app.settings.guideSeen = true
        back()
    }

    // ------------------------------------------------------------ permission
    /** "Gõ thử" was pressed. [micGranted] is the current state of RECORD_AUDIO. */
    fun onStartClicked(micGranted: Boolean) {
        val src = source()
        if (!src.needsMicrophone || micGranted) { startMeasure(); return }
        if (app.settings.micAsked && _state.value.permission == PermissionUi.PERMANENT) {
            _state.update { it.copy(stack = listOf(Screen.HOME, Screen.PERMISSION)) }
        } else {
            _state.update { it.copy(showRationale = true) }
        }
    }

    fun dismissRationale() = _state.update { it.copy(showRationale = false) }

    /** Result of the system permission dialog. [shouldShowRationale] is Activity.shouldShowRequestPermissionRationale. */
    fun onPermissionResult(granted: Boolean, shouldShowRationale: Boolean) {
        app.settings.micAsked = true
        if (granted) {
            _state.update { it.copy(permission = null, showRationale = false) }
            startMeasure()
        } else {
            // asked at least once and Android will not ask again -> permanent (only the phone's Settings can fix it)
            val kind = if (shouldShowRationale) PermissionUi.DENIED else PermissionUi.PERMANENT
            _state.update { it.copy(permission = kind, showRationale = false, stack = listOf(Screen.HOME, Screen.PERMISSION)) }
        }
    }

    /** Called when the app comes back to the foreground. If the user enabled the microphone in Settings, leave the permission screen. */
    fun onResumed(micGranted: Boolean) {
        if (micGranted && _state.value.screen == Screen.PERMISSION) {
            _state.update { it.copy(permission = null, stack = listOf(Screen.HOME)) }
        }
    }

    /** The app went to the background. Android blocks background recording, so stop and say why. */
    fun onAppBackgrounded() {
        if (_state.value.screen == Screen.LISTENING) {
            cancelMeasure()
            showResult(ResultUi.Failure(ListenFailure.BACKGROUNDED))
        }
    }

    // ------------------------------------------------------------ measuring
    fun startMeasure() {
        job?.cancel()
        val src = source()
        _state.update {
            it.copy(
                stack = listOf(Screen.HOME, Screen.LISTENING),
                listening = ListeningUi(target = app.thresholds.targetTaps),
                result = null,
                isFake = src.isFake,
                availability = src.availability,
                recordingInfo = null,
                showRationale = false,
            )
        }
        job = viewModelScope.launch {
            src.measure(app.thresholds.targetTaps).collect { onEvent(it) }
        }
    }

    fun cancelMeasure() {
        job?.cancel()
        job = null
    }

    private fun onEvent(e: ListenEvent) {
        when (e) {
            is ListenEvent.Started -> _state.update { it.copy(recordingInfo = e.info, listening = it.listening.copy(target = e.targetTaps)) }
            is ListenEvent.Noise -> _state.update { it.copy(listening = it.listening.copy(noisy = e.tooLoud)) }
            is ListenEvent.Tap -> _state.update { it.copy(listening = it.listening.copy(heard = e.heard, target = e.target, analyzing = false)) }
            ListenEvent.Analyzing -> _state.update { it.copy(listening = it.listening.copy(analyzing = true)) }
            is ListenEvent.Failed -> showResult(ResultUi.Failure(e.reason))
            is ListenEvent.Done -> when (val o = e.outcome) {
                MeasureOutcome.Uncertain -> showResult(ResultUi.Uncertain)
                is MeasureOutcome.Ripeness -> {
                    val entry = HistoryEntry(nextId++, System.currentTimeMillis(), o.kind, o.confidence)
                    if (_state.value.isFake) {
                        _state.update { it.copy(fakeHistory = listOf(entry) + it.fakeHistory) }
                    } else {
                        val updated = listOf(entry) + _state.value.history
                        app.historyStore.save(updated)
                        _state.update { it.copy(history = updated) }
                    }
                    showResult(ResultUi.Ripeness(entry.id))
                }
            }
        }
    }

    private fun showResult(r: ResultUi) =
        _state.update { it.copy(stack = listOf(Screen.HOME, Screen.RESULT), result = r) }

    // ------------------------------------------------------------ history / feedback
    private fun mutateHistory(change: (List<HistoryEntry>) -> List<HistoryEntry>) {
        val s = _state.value
        if (s.isFake) {
            _state.update { it.copy(fakeHistory = change(it.fakeHistory)) }
        } else {
            val updated = change(s.history)
            app.historyStore.save(updated)
            _state.update { it.copy(history = updated) }
        }
    }

    /** "Đúng" clears any earlier "thật ra" answer; "Sai" stores what the fruit really was. */
    fun setFeedback(entryId: Long, fb: Feedback, trueKind: RipenessKind? = null) = mutateHistory { list ->
        list.map { if (it.id == entryId) it.copy(feedback = fb, trueKind = if (fb == Feedback.WRONG) trueKind else null) else it }
    }

    fun deleteEntry(entryId: Long) = mutateHistory { list -> list.filter { it.id != entryId } }

    fun clearHistory() = mutateHistory { emptyList() }

    // ------------------------------------------------------------ settings
    fun setLanguage(lang: String?) {
        app.settings.language = lang
        _state.update { it.copy(language = lang) }
    }

    override fun onCleared() {
        job?.cancel()
    }
}
