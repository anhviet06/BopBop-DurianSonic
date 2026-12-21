package com.bopbop.app.audio

import android.content.Context
import com.bopbop.app.BopBopApp
import com.bopbop.app.domain.Availability
import com.bopbop.app.domain.MeasureSource
import com.bopbop.app.domain.NoModelSource

/** Builds the real microphone source, or [NoModelSource] when the model files are not in the APK. */
object RealSources {
    fun microphone(app: BopBopApp): MeasureSource {
        if (!app.modelBundled) return NoModelSource()
        return RealMeasureSource(
            engine = app.engine,
            thresholds = { app.thresholds },
            modelReady = { app.modelLoad },
            availability = Availability.AVAILABLE,
            needsMic = true,
            isFake = false,
            openInput = { MicInput(app as Context) },
        )
    }

    /** Debug only callers: same pipeline, different input, marked as fake data. */
    fun withInput(app: BopBopApp, openInput: () -> PcmInput): MeasureSource {
        if (!app.modelBundled) return NoModelSource()
        return RealMeasureSource(
            engine = app.engine,
            thresholds = { app.thresholds },
            modelReady = { app.modelLoad },
            availability = Availability.AVAILABLE,
            needsMic = false,
            isFake = true,
            openInput = openInput,
        )
    }
}
