package com.bopbop.app.debug

import com.bopbop.app.BopBopApp
import com.bopbop.app.audio.RealSources
import com.bopbop.app.domain.MeasureSource

/** Debug default: the real microphone pipeline (switchable in the debug panel on the home screen). */
fun createDefaultMeasureSource(app: BopBopApp): MeasureSource = RealSources.microphone(app)
