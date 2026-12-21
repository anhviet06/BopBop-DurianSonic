package com.bopbop.app.debug

import com.bopbop.app.domain.MeasureSource
import com.bopbop.app.domain.NoModelSource

/** Release: no fake source exists in this build. */
fun createDefaultMeasureSource(): MeasureSource = NoModelSource()
