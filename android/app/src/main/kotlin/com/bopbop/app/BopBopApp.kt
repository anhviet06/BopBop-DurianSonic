package com.bopbop.app

import android.app.Application
import com.bopbop.app.audio.RealSources
import com.bopbop.app.data.HistoryStore
import com.bopbop.app.data.JsonHistoryStore
import com.bopbop.app.data.SettingsStore
import com.bopbop.app.domain.MeasureSource
import com.bopbop.core.CoreEngine
import com.bopbop.core.GateConfig
import java.io.File
import java.util.concurrent.Future

/**
 * Process-wide singletons. The [engine] lives here (not in an Activity) so it survives screen rotation and the
 * model is never reloaded because of a configuration change.
 */
class BopBopApp : Application() {
    val engine: CoreEngine by lazy { CoreEngine.create() }

    @Volatile
    lateinit var thresholds: Thresholds

    /** True when assets/model/durian_android.{mpk,meta.json} are in the APK. */
    var modelBundled: Boolean = false
        private set

    /** Completes when the bundled model is loaded into [engine] (null if there is no model). */
    var modelLoad: Future<*>? = null
        private set

    lateinit var settings: SettingsStore
        private set
    lateinit var historyStore: HistoryStore
        private set

    /** The source the UI measures with. Debug builds can switch it; tests may replace it before launch. */
    @Volatile
    lateinit var measureSource: MeasureSource

    override fun onCreate() {
        super.onCreate()
        instance = this
        thresholds = Thresholds.load(this)
        engine.gate = GateConfig(thresholds.gatePeakToFloor, thresholds.gateMinPeakRms)
        settings = SettingsStore(this)
        historyStore = JsonHistoryStore(File(filesDir, "history.json"))
        startLoadingModel()
        measureSource = com.bopbop.app.debug.createDefaultMeasureSource(this)
    }

    private fun startLoadingModel() {
        val names = assets.list("model")?.toSet().orEmpty()
        modelBundled = "durian_android.mpk" in names && "durian_android.meta.json" in names
        if (!modelBundled) return
        val dir = File(filesDir, "model").apply { mkdirs() }
        val mpk = File(dir, "durian_android.mpk")
        modelLoad = java.util.concurrent.Executors.newSingleThreadExecutor().submit {
            // copy again whenever the APK was (re)installed, so an updated model is never shadowed by an old copy
            val stamp = File(dir, "durian_android.stamp")
            val current = packageManager.getPackageInfo(packageName, 0).lastUpdateTime.toString()
            if (!mpk.exists() || !stamp.exists() || stamp.readText() != current) {
                assets.open("model/durian_android.mpk").use { i -> mpk.outputStream().use { o -> i.copyTo(o) } }
                stamp.writeText(current)
            }
            val meta = assets.open("model/durian_android.meta.json").use { String(it.readBytes(), Charsets.UTF_8) }
            engine.load(mpk.absolutePath, meta).get()
        }
    }

    companion object {
        lateinit var instance: BopBopApp
            private set
    }
}
