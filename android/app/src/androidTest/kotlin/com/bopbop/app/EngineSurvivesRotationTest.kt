package com.bopbop.app

import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The engine lives in Application: recreating the Activity (rotation) must not reload the model. */
class EngineSurvivesRotationTest {
    private val inst = InstrumentationRegistry.getInstrumentation()

    @Test fun rotation_keepsSameEngine_andDoesNotReloadModel() {
        val app = inst.targetContext.applicationContext as BopBopApp
        app.modelLoad?.get() // the bundled real model is loaded once, at app start
        val engine = app.engine
        val loadsBefore = engine.loadCount
        assertTrue("the real model should be loaded at start", loadsBefore >= 1)

        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            repeat(3) { sc.recreate() } // what a rotation does to the Activity
            assertSame("engine must be the same object", engine, app.engine)
            assertEquals("model must not be reloaded by rotation", loadsBefore, app.engine.loadCount)
            assertEquals(false, app.engine.isClosed)
        }
        assertEquals(false, app.engine.isClosed)
    }
}
