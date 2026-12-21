package com.bopbop.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bopbop.app.debug.FakeMeasureSource
import com.bopbop.app.debug.FakeScenario
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/** Phase 5: Vietnamese and English are both complete, and the language can be changed in Settings. */
class LanguageTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app get() = inst.targetContext.applicationContext as BopBopApp
    private val shots = File(inst.targetContext.filesDir, "shots").apply { mkdirs() }
    private var sc: ActivityScenario<MainActivity>? = null
    private lateinit var fake: FakeMeasureSource

    @Before fun setUp() {
        fake = FakeMeasureSource(tapDelayMs = 40, analyzeDelayMs = 80)
        app.measureSource = fake
        app.settings.guideSeen = true
        app.historyStore.save(emptyList())
    }

    @After fun tearDown() { sc?.close(); app.settings.language = null }

    private fun ctxFor(lang: String): android.content.Context {
        val cfg = android.content.res.Configuration(inst.targetContext.resources.configuration).apply { setLocale(Locale(lang)) }
        return inst.targetContext.createConfigurationContext(cfg)
    }

    private fun shot(name: String) {
        rule.waitForIdle(); Thread.sleep(500)
        val bmp = inst.uiAutomation.takeScreenshot() ?: return
        FileOutputStream(File(shots, "$name.png")).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun everyString_exists_inBothLanguages_andEnglishIsReallyEnglish() {
        val vi = ctxFor("vi"); val en = ctxFor("en")
        val same = mutableListOf<String>()
        for (f in R.string::class.java.fields) {
            val id = f.getInt(null)
            val v = vi.getString(id); val e = en.getString(id)
            assertTrue("${f.name} empty", v.isNotBlank() && e.isNotBlank())
            if (v == e) same += f.name
        }
        // only names that are the same in both languages by nature
        assertEquals("untranslated: $same", setOf("app_name", "home_title", "settings_language_vi", "settings_language_en", "history_item_desc" /* only "%1$s, %2$s, %3$s, %4$s" */), same.toSet())
        assertEquals("Very ripe", en.getString(R.string.result_overripe))
        assertEquals("Già", vi.getString(R.string.result_overripe))
        assertEquals("Trái già rồi, bổ ra ăn ngay được đó, đừng để lâu nghen.", vi.getString(R.string.advice_overripe))
    }

    @Test fun settings_switchesLanguage_andItSticks() {
        app.settings.language = "vi"
        sc = ActivityScenario.launch(MainActivity::class.java)
        rule.onNodeWithText("Gõ thử").assertIsDisplayed()
        rule.onNodeWithTag("btn_settings").performClick()
        rule.onNodeWithTag("lang_en").performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("screen_settings").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onNodeWithText("Settings").assertIsDisplayed()
        assertEquals("en", app.settings.language)
        shot("en-16-settings")
        rule.onNodeWithTag("lang_vi").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Cài đặt").assertIsDisplayed()
        assertEquals("vi", app.settings.language)
        // a brand new Activity keeps the choice
        sc!!.close()
        sc = ActivityScenario.launch(MainActivity::class.java)
        rule.onNodeWithText("Gõ thử").assertIsDisplayed()
    }

    @Test fun english_fullFlow_withScreenshots() {
        app.settings.language = "en"
        sc = ActivityScenario.launch(MainActivity::class.java)
        rule.onNodeWithText("Knock").assertIsDisplayed()
        shot("en-01-home")
        for ((s, tag, name, label) in listOf(
            listOf(FakeScenario.UNRIPE, "result_ripeness_UNRIPE", "en-02-result-unripe", "Unripe"),
            listOf(FakeScenario.RIPE, "result_ripeness_RIPE", "en-03-result-ripe", "Ripe"),
            listOf(FakeScenario.OVERRIPE, "result_ripeness_OVERRIPE", "en-04-result-very-ripe", "Very ripe"),
            listOf(FakeScenario.UNCERTAIN, "result_uncertain", "en-05-result-not-sure", "Not sure"),
        ).map { Quad(it[0] as FakeScenario, it[1] as String, it[2] as String, it[3] as String) }) {
            fake.next = s
            rule.onNodeWithTag("btn_start").performClick()
            rule.waitUntil(15_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(label).assertIsDisplayed()
            shot(name)
            rule.onNodeWithTag("btn_again").performScrollTo()
            if (s == FakeScenario.OVERRIPE) {
                rule.onNodeWithTag("btn_wrong").performScrollTo().performClick()
                shot("en-06-true-ripeness-dialog")
                rule.onNodeWithTag("true_kind_RIPE").performClick()
                rule.onNodeWithTag("feedback_reported").assertIsDisplayed()
                rule.onNodeWithText("Reported: Wrong (really: Ripe)").assertIsDisplayed()
            }
            rule.onNodeWithContentDescriptionBack().performClick()
        }
        rule.onNodeWithTag("btn_history").performClick()
        shot("en-07-history")
        fake.next = FakeScenario.NOISY
        rule.onNodeWithContentDescriptionBack().performClick()
        rule.onNodeWithTag("btn_start").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("result_failure_TOO_NOISY").fetchSemanticsNodes().isNotEmpty() }
        shot("en-08-error-too-noisy")
    }

    private data class Quad(val a: FakeScenario, val b: String, val c: String, val d: String)

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onNodeWithContentDescriptionBack() =
        onNode(androidx.compose.ui.test.hasContentDescription(ctxFor("en").getString(R.string.back)))
}
