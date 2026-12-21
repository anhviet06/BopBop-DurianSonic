package com.bopbop.app.debug

import com.bopbop.app.BopBopApp
import com.bopbop.app.audio.RealSources
import com.bopbop.app.domain.MeasureSource

/** Release: the real microphone, or "Chưa có mô hình" when no model is bundled. No fake source exists in this build. */
fun createDefaultMeasureSource(app: BopBopApp): MeasureSource = RealSources.microphone(app)
