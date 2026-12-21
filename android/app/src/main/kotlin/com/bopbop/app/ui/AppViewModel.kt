package com.bopbop.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bopbop.app.BopBopApp
import com.bopbop.app.domain.Availability
import com.bopbop.app.domain.DEFAULT_TARGET_TAPS
import com.bopbop.app.domain.Feedback
import com.bopbop.app.domain.HistoryEntry
import com.bopbop.app.domain.ListenEvent
import com.bopbop.app.domain.ListenFailure
import com.bopbop.app.domain.MeasureOutcome
import com.bopbop.app.domain.MeasureSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Screen { HOME, GUIDE, LISTENING, RESULT, HISTORY, SETTINGS }

data class ListeningUi(val heard: Int = 0, val target: Int = DEFAULT_TARGET_TAPS, val analyzing: Boolean = false)

sealed interface ResultUi {
    /** Ripeness result; [entryId] points to the in-memory history entry (feedback is stored there). */
    data class Ripeness(val entryId: Long) : ResultUi
    data object Uncertain : ResultUi
    data class Failure(val reason: ListenFailure) : ResultUi
}

data class UiState(
    val stack: List<Screen> = listOf(Screen.HOME),
    val listening: ListeningUi = ListeningUi(),
    val result: ResultUi? = null,
    val history: List<HistoryEntry> = emptyList(),
    val isFake: Boolean = false,
    val availability: Availability = Availability.AVAILABLE,
) {
    val screen: Screen get() = stack.last()
}

/** Holds all UI state, so rotation keeps the back stack, the running measurement and the in-memory history. */
class AppViewModel : ViewModel() {
    private val app get() = BopBopApp.instance
    private val _state = MutableStateFlow(initial())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var job: Job? = null
    private var nextId = 1L

    private fun source(): MeasureSource = app.measureSource
    private fun initial() = UiState(isFake = source().isFake, availability = source().availability)

    fun navigate(screen: Screen) = _state.update { it.copy(stack = it.stack + screen) }

    /** Back button / system back. Leaving the listening screen cancels the measurement. */
    fun back() {
        if (_state.value.screen == Screen.LISTENING) cancelMeasure()
        _state.update { if (it.stack.size > 1) it.copy(stack = it.stack.dropLast(1)) else it }
    }

    fun startMeasure() {
        job?.cancel()
        val src = source()
        _state.update {
            it.copy(
                stack = listOf(Screen.HOME, Screen.LISTENING),
                listening = ListeningUi(),
                result = null,
                isFake = src.isFake,
                availability = src.availability,
            )
        }
        job = viewModelScope.launch {
            src.measure(DEFAULT_TARGET_TAPS).collect { onEvent(it) }
        }
    }

    fun cancelMeasure() {
        job?.cancel()
        job = null
    }

    private fun onEvent(e: ListenEvent) {
        when (e) {
            is ListenEvent.Tap -> _state.update { it.copy(listening = ListeningUi(e.heard, e.target, false)) }
            ListenEvent.Analyzing -> _state.update { it.copy(listening = it.listening.copy(analyzing = true)) }
            is ListenEvent.Failed -> showResult(ResultUi.Failure(e.reason))
            is ListenEvent.Done -> when (val o = e.outcome) {
                MeasureOutcome.Uncertain -> showResult(ResultUi.Uncertain)
                is MeasureOutcome.Ripeness -> {
                    val entry = HistoryEntry(nextId++, System.currentTimeMillis(), o.kind, o.confidence)
                    _state.update { it.copy(history = listOf(entry) + it.history) }
                    showResult(ResultUi.Ripeness(entry.id))
                }
            }
        }
    }

    private fun showResult(r: ResultUi) =
        _state.update { it.copy(stack = listOf(Screen.HOME, Screen.RESULT), result = r) }

    fun setFeedback(entryId: Long, fb: Feedback) = _state.update { s ->
        s.copy(history = s.history.map { if (it.id == entryId) it.copy(feedback = fb) else it })
    }

    fun clearHistory() = _state.update { it.copy(history = emptyList()) }

    override fun onCleared() {
        job?.cancel()
    }
}
