package com.bopbop.app.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Release default until Phase 3: reports that there is no model. Never produces a ripeness result. */
class NoModelSource : MeasureSource {
    override val isFake: Boolean = false
    override val availability: Availability = Availability.NO_MODEL
    override fun measure(targetTaps: Int): Flow<ListenEvent> = flowOf(ListenEvent.Failed(ListenFailure.NO_MODEL))
}
