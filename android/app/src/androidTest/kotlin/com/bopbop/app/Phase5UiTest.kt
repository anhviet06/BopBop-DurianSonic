package com.bopbop.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bopbop.app.debug.DebugMode
import com.bopbop.app.debug.DebugSources
import com.bopbop.app.debug.FakeMeasureSource
import com.bopbop.app.debug.FakeScenario
import com.bopbop.app.domain.Availability
import com.bopbop.app.domain.Confidence
import com.bopbop.app.domain.ListenEvent
import com.bopbop.app.domain.MeasureOutcome
import com.bopbop.app.domain.MeasureSource
import com.bopbop.app.domain.RipenessKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/** Phase 5 on the emulator: history kept on the device, feedback flow, first-run guide. */
class Phase5UiTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app get() = inst.targetContext.applicationContext as BopBopApp
    private val shots = File(inst.targetContext.filesDir, "shots").apply { mkdirs() }
    private var sc: ActivityScenario<MainActivity>? = null

    /** Behaves like a real source for storage purposes (not fake), without recording anything. */
    private class RealLike(val kind: RipenessKind, val conf: Confidence) : MeasureSource {
        override val isFake = false
        override val availability = Availability.AVAILABLE
        override fun measure(targetTaps: Int): Flow<ListenEvent> =
            flowOf(ListenEvent.Started("TEST", targetTaps), ListenEvent.Done(MeasureOutcome.Ripeness(kind, conf)))
    }

    @Before fun setUp() {
        app.settings.guideSeen = true
        app.settings.language = "vi"
        app.historyStore.save(emptyList())
    }

    @After fun tearDown() { sc?.close(); app.settings.language = null; app.historyStore.save(emptyList()); DebugSources.apply(app, DebugMode.MIC) }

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
    private fun back() = rule.onNode(hasContentDescription(vi(R.string.back))).performClick()

    @Test fun guide_opensByItself_firstTimeOnly() {
        app.settings.guideSeen = false
        app.measureSource = FakeMeasureSource(40, 80)
        launch()
        rule.onNodeWithTag("screen_guide").assertIsDisplayed()
        shot("40-huong-dan-lan-dau")
        rule.onNodeWithTag("btn_guide_done").performScrollTo().performClick()
        rule.onNodeWithTag("screen_home").assertIsDisplayed()
        sc!!.close(); launch()
        rule.onNodeWithTag("screen_home").assertIsDisplayed() // not shown again
        rule.onNodeWithTag("btn_guide").performClick() // but can be opened any time
        rule.onNodeWithTag("screen_guide").assertIsDisplayed()
    }

    @Test fun history_isKeptOnTheDevice_withRealRipenessFeedback_andDeletes() {
        app.measureSource = RealLike(RipenessKind.RIPE, Confidence.HIGH)
        launch()
        rule.onNodeWithTag("btn_start").performClick(); waitTag("result_ripeness_RIPE")
        rule.onNodeWithTag("btn_wrong").performScrollTo().performClick()
        waitTag("true_kind_UNRIPE")
        shot("41-sai-hoi-do-chin-that")
        rule.onNodeWithTag("true_kind_OVERRIPE").performClick()
        rule.onNodeWithText(vi(R.string.feedback_reported_wrong_true, vi(R.string.result_overripe))).performScrollTo().assertIsDisplayed()
        back()
        app.measureSource = RealLike(RipenessKind.UNRIPE, Confidence.MEDIUM)
        rule.onNodeWithTag("btn_start").performClick(); waitTag("result_ripeness_UNRIPE"); back()
        rule.onNodeWithTag("btn_history").performClick()
        assertEquals(2, rule.onAllNodesWithTag("history_item").fetchSemanticsNodes().size)
        assertEquals("stored on the device", 2, app.historyStore.load().size)
        shot("42-lich-su-luu-tren-may")

        // a new Activity (and a new view model) still shows it
        sc!!.close(); launch()
        rule.onNodeWithTag("btn_history").performClick()
        assertEquals(2, rule.onAllNodesWithTag("history_item").fetchSemanticsNodes().size)
        rule.onNodeWithText(vi(R.string.feedback_reported_wrong_true, vi(R.string.result_overripe))).assertExists()

        // change the answer: tap the entry, "Đúng"
        rule.onAllNodesWithTag("history_item").onFirst().performClick()
        shot("43-lich-su-hop-thoai-sua")
        // newest entry is the UNRIPE one (not reported yet): mark it right
        rule.onNodeWithTag("dlg_correct").performClick()
        assertEquals(com.bopbop.app.domain.Feedback.CORRECT, app.historyStore.load().first().feedback)

        // delete ONE entry, with a confirmation
        rule.onAllNodesWithTag("history_item").onFirst().performClick()
        rule.onNodeWithTag("dlg_delete").performClick()
        shot("44-hoi-xoa-mot-muc")
        rule.onNodeWithTag("btn_delete_confirm").performClick()
        assertEquals(1, rule.onAllNodesWithTag("history_item").fetchSemanticsNodes().size)
        assertEquals(1, app.historyStore.load().size)

        // delete all, with a confirmation
        rule.onNodeWithTag("btn_clear_history").performScrollTo().performClick()
        rule.onNodeWithTag("btn_clear_confirm").performClick()
        rule.onNodeWithTag("history_empty").assertIsDisplayed()
        assertEquals(0, app.historyStore.load().size)
    }

    @Test fun fakeData_neverAppearsInRealHistory() {
        app.measureSource = RealLike(RipenessKind.RIPE, Confidence.HIGH)
        launch()
        rule.onNodeWithTag("btn_start").performClick(); waitTag("result_ripeness_RIPE"); back()
        val fake = FakeMeasureSource(40, 80).also { it.next = FakeScenario.OVERRIPE }
        app.measureSource = fake
        rule.onNodeWithTag("btn_start").performClick(); waitTag("result_ripeness_OVERRIPE")
        assertEquals("only the real one is on the device", 1, app.historyStore.load().size)
        back()
        rule.onNodeWithTag("btn_history").performClick()
        assertEquals("fake mode shows fake entries only", 1, rule.onAllNodesWithTag("history_item").fetchSemanticsNodes().size)
        rule.onNodeWithText(vi(R.string.result_overripe)).assertExists()
        shot("45-lich-su-du-lieu-gia-chi-hien-khi-che-do-gia")
        back()
        app.measureSource = RealLike(RipenessKind.RIPE, Confidence.HIGH)
        sc!!.close(); launch()
        rule.onNodeWithTag("btn_history").performClick()
        assertEquals(1, rule.onAllNodesWithTag("history_item").fetchSemanticsNodes().size)
        assertTrue(rule.onAllNodesWithText(vi(R.string.result_overripe)).fetchSemanticsNodes().isEmpty())
    }
}
