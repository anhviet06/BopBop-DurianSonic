package com.bopbop.app

import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.File

/** The engine lives in Application: recreating the Activity (rotation) must not reload the model. */
class EngineSurvivesRotationTest {
    private val inst = InstrumentationRegistry.getInstrumentation()

    @Test fun rotation_keepsSameEngine_andDoesNotReloadModel() {
        val app = inst.targetContext.applicationContext as BopBopApp
        val f = File(inst.targetContext.cacheDir, "TEST_ONLY_random_init.mpk")
        f.writeBytes(inst.context.assets.open("TEST_ONLY_random_init.mpk").use { it.readBytes() })
        val engine = app.engine
        val loadsBefore = engine.loadCount
        engine.load(f.absolutePath, String(inst.context.assets.open("TEST_ONLY_random_init.meta.json").use { it.readBytes() })).get()
        assertEquals(loadsBefore + 1, engine.loadCount)

        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            repeat(3) { sc.recreate() } // what a rotation does to the Activity
            assertSame("engine must be the same object", engine, app.engine)
            assertEquals("model must not be reloaded by rotation", loadsBefore + 1, app.engine.loadCount)
            assertEquals(false, app.engine.isClosed)
        }
        // still usable after the Activity is gone
        assertEquals(false, app.engine.isClosed)
    }
}
