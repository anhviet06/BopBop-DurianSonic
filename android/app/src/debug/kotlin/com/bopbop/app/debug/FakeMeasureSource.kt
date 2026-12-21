package com.bopbop.app.debug

import com.bopbop.app.domain.Availability
import com.bopbop.app.domain.Confidence
import com.bopbop.app.domain.ListenEvent
import com.bopbop.app.domain.ListenFailure
import com.bopbop.app.domain.MeasureOutcome
import com.bopbop.app.domain.MeasureSource
import com.bopbop.app.domain.RipenessKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** DEBUG BUILDS ONLY (src/debug). Simulated measurements; the UI always shows "DỮ LIỆU GIẢ" while this is active. */
enum class FakeScenario { UNRIPE, RIPE, OVERRIPE, UNCERTAIN, NOISY, TIMEOUT }

class FakeMeasureSource(
    var tapDelayMs: Long = 450,
    var analyzeDelayMs: Long = 600,
) : MeasureSource {
    override val isFake: Boolean = true
    override val availability: Availability = Availability.AVAILABLE

    /** Scenario for the next measurement; null = go round the four results in turn. */
    @Volatile
    var next: FakeScenario? = null
    private var turn = 0
    private val roundRobin = listOf(FakeScenario.UNRIPE, FakeScenario.RIPE, FakeScenario.OVERRIPE, FakeScenario.UNCERTAIN)

    private fun pick(): FakeScenario = next ?: roundRobin[turn++ % roundRobin.size]

    override fun measure(targetTaps: Int): Flow<ListenEvent> = flow {
        val scenario = pick()
        if (scenario == FakeScenario.TIMEOUT) {
            delay(tapDelayMs * 3)
            emit(ListenEvent.Failed(ListenFailure.TIMEOUT))
            return@flow
        }
        for (i in 1..targetTaps) {
            delay(tapDelayMs)
            if (scenario == FakeScenario.NOISY && i == 3) {
                emit(ListenEvent.Failed(ListenFailure.TOO_NOISY))
                return@flow
            }
            emit(ListenEvent.Tap(i, targetTaps))
        }
        emit(ListenEvent.Analyzing)
        delay(analyzeDelayMs)
        emit(
            ListenEvent.Done(
                when (scenario) {
                    FakeScenario.UNRIPE -> MeasureOutcome.Ripeness(RipenessKind.UNRIPE, Confidence.HIGH)
                    FakeScenario.RIPE -> MeasureOutcome.Ripeness(RipenessKind.RIPE, Confidence.HIGH)
                    FakeScenario.OVERRIPE -> MeasureOutcome.Ripeness(RipenessKind.OVERRIPE, Confidence.MEDIUM)
                    else -> MeasureOutcome.Uncertain
                },
            ),
        )
    }
}
