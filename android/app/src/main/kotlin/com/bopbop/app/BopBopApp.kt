package com.bopbop.app

import android.app.Application
import com.bopbop.app.domain.MeasureSource
import com.bopbop.app.debug.createDefaultMeasureSource
import com.bopbop.core.CoreEngine

/**
 * Process-wide singletons. The [engine] lives here (not in an Activity) so it survives screen rotation and the
 * model is never reloaded because of a configuration change.
 */
class BopBopApp : Application() {
    val engine: CoreEngine by lazy { CoreEngine.create() }

    /** Debug builds: a fake source. Release builds: NoModelSource until Phase 3. Tests may replace it before launch. */
    @Volatile
    var measureSource: MeasureSource = createDefaultMeasureSource()

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    companion object {
        lateinit var instance: BopBopApp
            private set
    }
}
