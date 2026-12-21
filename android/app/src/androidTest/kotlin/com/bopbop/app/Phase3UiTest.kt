package com.bopbop.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bopbop.app.audio.RealSources
import com.bopbop.app.debug.DebugMode
import com.bopbop.app.debug.DebugSources
import com.bopbop.app.debug.RecordingHook
import com.bopbop.app.debug.SyntheticInput
import com.bopbop.app.debug.SyntheticScenario
import com.bopbop.app.domain.Availability
import com.bopbop.app.domain.ListenEvent
import com.bopbop.app.domain.ListenFailure
import com.bopbop.app.domain.MeasureSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/** Phase 3 screens on the emulator: failure screens, live noise warning, debug source switch and WAV button. */
class Phase3UiTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app get() = inst.targetContext.applicationContext as BopBopApp
    private val shots = File(inst.targetContext.filesDir, "shots").apply { mkdirs() }
    private var sc: ActivityScenario<MainActivity>? = null

    private class Script(val events: List<ListenEvent>, val holdMs: Long = 0, override val isFake: Boolean = true) : MeasureSource {
        override val availability = Availability.AVAILABLE
        override fun measure(targetTaps: Int): Flow<ListenEvent> = flow {
            events.forEach { emit(it); delay(30) }
            if (holdMs > 0) delay(holdMs)
        }
    }

    @Before fun setUp() {
        app.settings.guideSeen = true
        app.settings.language = "vi"
        app.historyStore.save(emptyList())
    }

    @After fun tearDown() { sc?.close(); app.settings.language = null; DebugSources.apply(app, DebugMode.MIC) }

    private fun launch() { sc = ActivityScenario.launch(MainActivity::class.java); rule.waitForIdle() }
    private fun vi(id: Int, vararg a: Any): String {
        val cfg = android.content.res.Configuration(inst.targetContext.resources.configuration).apply { setLocale(java.util.Locale("vi")) }
        return inst.targetContext.createConfigurationContext(cfg).getString(id, *a)
    }
    private fun shot(name: String) {
        rule.waitForIdle(); Thread.sleep(500)
        val bmp = inst.uiAutomation.takeScreenshot() ?: return
        FileOutputStream(File(shots, "$name.png")).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun waitTag(t: String, ms: Long = 20_000) = rule.waitUntil(ms) { rule.onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty() }

    @Test fun everyFailure_hasItsOwnScreen_andNoEstimateFootnote() {
        launch()
        val names = mapOf(
            ListenFailure.TOO_NOISY to "21-loi-qua-on", ListenFailure.TIMEOUT to "22-loi-cho-lau", ListenFailure.CLIPPED to "23-loi-am-bi-vo",
            ListenFailure.MIC_BUSY to "24-loi-micro-ban", ListenFailure.INTERRUPTED to "25-loi-bi-gian-doan",
            ListenFailure.BACKGROUNDED to "26-loi-xuong-nen", ListenFailure.ERROR to "27-loi-chung", ListenFailure.NO_MODEL to "28-loi-chua-co-mo-hinh",
        )
        for ((reason, shotName) in names) {
            app.measureSource = Script(listOf(ListenEvent.Started("TEST", 5), ListenEvent.Failed(reason)))
            rule.onNodeWithTag("btn_start").performClick()
            waitTag("result_failure_${reason.name}")
            rule.onNodeWithTag("result_failure_${reason.name}").assertIsDisplayed()
            assertTrue("no 'estimate' footnote on error screens", rule.onAllNodesWithText(vi(R.string.estimate_note)).fetchSemanticsNodes().isEmpty())
            shot(shotName)
            rule.onNode(hasContentDescription(vi(R.string.back))).performClick()
        }
        // the footnote is still on real results
        app.measureSource = Script(listOf(ListenEvent.Done(com.bopbop.app.domain.MeasureOutcome.Ripeness(com.bopbop.app.domain.RipenessKind.OVERRIPE, com.bopbop.app.domain.Confidence.MEDIUM))))
        rule.onNodeWithTag("btn_start").performClick()
        waitTag("result_ripeness_OVERRIPE")
        rule.onNodeWithText(vi(R.string.estimate_note)).assertExists()
        rule.onNodeWithText("Già").assertIsDisplayed()
        shot("29-ket-qua-gia")
    }

    @Test fun noisySurroundings_showALiveWarning_whileListening() {
        launch()
        app.measureSource = Script(listOf(ListenEvent.Started("TEST info", 5), ListenEvent.Tap(1, 5), ListenEvent.Noise(true)), holdMs = 6000)
        rule.onNodeWithTag("btn_start").performClick()
        waitTag("noisy_warning")
        rule.onNodeWithText(vi(R.string.listening_noisy_warning)).assertIsDisplayed()
        shot("30-dang-nghe-canh-bao-on")
        rule.onNodeWithTag("btn_cancel").performClick()
        rule.onNodeWithTag("screen_home").assertIsDisplayed()
    }

    @Test fun debugPanel_switchesSource_andFakeDataIsLabelled() {
        launch()
        shotIfPresent("31-trang-chinh-bang-debug")
        rule.onNodeWithTag("debug_mode_CLEAN").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue("a synthetic source is fake", app.measureSource.isFake)
        rule.onNode(hasContentDescription(vi(R.string.fake_banner_desc))).assertExists()
        rule.onNodeWithTag("debug_mode_MIC").performScrollTo().performClick()
        rule.waitForIdle()
        assertFalse("the real microphone is not fake", app.measureSource.isFake)
        assertTrue(app.measureSource.needsMicrophone)
        assertTrue(rule.onAllNodesWithText(vi(R.string.fake_banner)).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("debug_mode_QUIET").performScrollTo().performClick()
        shot("32-bang-debug-tin-hieu-im-lang")
    }

    private fun shotIfPresent(n: String) = shot(n)

    @Test fun debug_saveWav_buttonAppears_andSaves() {
        launch()
        app.measureSource = RealSources.withInput(app) { SyntheticInput(SyntheticScenario.CLEAN_TAPS, speed = 8.0) }
        rule.onNodeWithTag("btn_start").performClick()
        waitTag("screen_result", 60_000)
        rule.onNodeWithTag("btn_save_wav").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("btn_save_wav").performClick()
        waitTag("wav_message")
        rule.onNodeWithTag("wav_message").performScrollTo().assertIsDisplayed()
        shot("33-ket-qua-nut-luu-wav")
        assertTrue(RecordingHook.last != null)
    }

    @Test fun listeningScreen_showsRecordingInfo_inDebugBuilds() {
        launch()
        app.measureSource = Script(listOf(ListenEvent.Started("UNPROCESSED @ 48000 Hz, AGC off, NS n/a, AEC n/a", 5)), holdMs = 4000)
        rule.onNodeWithTag("btn_start").performClick()
        waitTag("recording_info")
        rule.onNodeWithText("UNPROCESSED @ 48000 Hz, AGC off, NS n/a, AEC n/a").assertIsDisplayed()
    }

    private class NeedsMic : MeasureSource {
        override val isFake = false
        override val needsMicrophone = true
        override val availability = Availability.AVAILABLE
        override fun measure(targetTaps: Int): Flow<ListenEvent> = flow { emit(ListenEvent.Failed(ListenFailure.TIMEOUT)) }
    }

    @Test fun permissionScreens_explainAndOfferTheRightButton() {
        app.measureSource = NeedsMic()
        launch()
        lateinit var vm: com.bopbop.app.ui.AppViewModel
        sc!!.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.bopbop.app.ui.AppViewModel::class.java] }
        fun main(b: () -> Unit) = inst.runOnMainSync { b() }

        main { vm.onStartClicked(micGranted = false) }
        waitTag("dialog_rationale")
        rule.onNodeWithText(vi(R.string.permission_rationale_body)).assertIsDisplayed()
        rule.onNodeWithTag("btn_rationale_continue").assertIsDisplayed()
        shot("34-quyen-micro-giai-thich")
        rule.onNodeWithTag("btn_rationale_later").performClick()
        rule.onNodeWithTag("screen_home").assertIsDisplayed()

        main { vm.onPermissionResult(granted = false, shouldShowRationale = true) }
        waitTag("screen_permission")
        rule.onNodeWithTag("btn_allow_mic").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithTag("btn_open_settings").fetchSemanticsNodes().isEmpty())
        shot("35-quyen-micro-bi-tu-choi")

        main { vm.back() }
        main { vm.onPermissionResult(granted = false, shouldShowRationale = false) }
        rule.onNodeWithTag("btn_open_settings").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithTag("btn_allow_mic").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText(vi(R.string.permission_permanent_body)).assertIsDisplayed()
        shot("36-quyen-micro-tu-choi-vinh-vien")
        rule.onNodeWithTag("btn_permission_later").performClick()
        rule.onNodeWithTag("screen_home").assertIsDisplayed()
    }
}
