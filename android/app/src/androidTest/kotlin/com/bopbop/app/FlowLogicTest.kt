package com.bopbop.app

import androidx.test.platform.app.InstrumentationRegistry
import com.bopbop.app.data.JsonHistoryStore
import com.bopbop.app.domain.Availability
import com.bopbop.app.domain.Confidence
import com.bopbop.app.domain.Feedback
import com.bopbop.app.domain.HistoryEntry
import com.bopbop.app.domain.ListenEvent
import com.bopbop.app.domain.MeasureOutcome
import com.bopbop.app.domain.MeasureSource
import com.bopbop.app.domain.RipenessKind
import com.bopbop.app.ui.AppViewModel
import com.bopbop.app.ui.PermissionUi
import com.bopbop.app.ui.ResultUi
import com.bopbop.app.ui.Screen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Logic of the view model (permission flow, background, history storage). Run on the main thread like the UI. */
class FlowLogicTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app get() = inst.targetContext.applicationContext as BopBopApp

    /** A source we control: needsMic and fake flags are settable, events are scripted. */
    private class Scripted(
        override val needsMicrophone: Boolean,
        override val isFake: Boolean,
        val outcome: MeasureOutcome? = MeasureOutcome.Ripeness(RipenessKind.RIPE, Confidence.HIGH),
        val slow: Boolean = false,
    ) : MeasureSource {
        override val availability = Availability.AVAILABLE
        @Volatile var started = 0
        override fun measure(targetTaps: Int): Flow<ListenEvent> = flow {
            started++
            emit(ListenEvent.Started("TEST", targetTaps))
            if (slow) delay(60_000)
            emit(ListenEvent.Tap(targetTaps, targetTaps))
            emit(ListenEvent.Done(outcome!!))
        }
    }

    @Before fun setUp() {
        app.settings.guideSeen = true
        app.settings.micAsked = false
        app.historyStore.save(emptyList())
    }

    @After fun tearDown() { app.settings.micAsked = false; app.historyStore.save(emptyList()) }

    private fun <T> main(block: () -> T): T { var r: Result<T>? = null; inst.runOnMainSync { r = runCatching(block) }; return r!!.getOrThrow() }
    private fun settle() { Thread.sleep(400); inst.waitForIdleSync() }
    private fun newVm(src: MeasureSource): AppViewModel { app.measureSource = src; return main { AppViewModel() } }

    // ------------------------------------------------------------ microphone permission
    @Test fun permission_firstTime_asksWhy_thenSystemDialog_thenStarts() {
        val src = Scripted(needsMicrophone = true, isFake = false)
        val vm = newVm(src)
        main { vm.onStartClicked(micGranted = false) }
        assertTrue("short explanation first", vm.state.value.showRationale)
        assertEquals(0, src.started)
        main { vm.onPermissionResult(granted = true, shouldShowRationale = false) }
        settle()
        assertFalse(vm.state.value.showRationale)
        assertEquals(1, src.started)
        assertTrue(app.settings.micAsked)
    }

    @Test fun permission_denied_canAskAgain_thenPermanent_andGoesToSettings() {
        val src = Scripted(needsMicrophone = true, isFake = false)
        val vm = newVm(src)
        main { vm.onStartClicked(false) }
        main { vm.onPermissionResult(granted = false, shouldShowRationale = true) } // first "Don't allow"
        assertEquals(Screen.PERMISSION, vm.state.value.screen)
        assertEquals(PermissionUi.DENIED, vm.state.value.permission)
        assertEquals(0, src.started)
        main { vm.back() }
        main { vm.onStartClicked(false) }
        assertTrue("can still ask", vm.state.value.showRationale)
        main { vm.onPermissionResult(granted = false, shouldShowRationale = false) } // "Don't ask again" / second denial
        assertEquals(PermissionUi.PERMANENT, vm.state.value.permission)
        main { vm.back() }
        main { vm.onStartClicked(false) }
        assertEquals("permanent: no more rationale dialog, straight to Settings help", Screen.PERMISSION, vm.state.value.screen)
        assertFalse(vm.state.value.showRationale)
        // the user enables it in the phone's Settings and comes back
        main { vm.onResumed(micGranted = true) }
        assertEquals(Screen.HOME, vm.state.value.screen)
        assertNull(vm.state.value.permission)
        main { vm.onStartClicked(true) }
        settle()
        assertEquals(1, src.started)
    }

    @Test fun sourcesWithoutMicrophone_neverAskForPermission() {
        val src = Scripted(needsMicrophone = false, isFake = true)
        val vm = newVm(src)
        main { vm.onStartClicked(micGranted = false) }
        settle()
        assertFalse(vm.state.value.showRationale)
        assertEquals(1, src.started)
    }

    // ------------------------------------------------------------ app to background
    @Test fun appGoingToBackground_stopsListening_andExplainsWhy() {
        val src = Scripted(needsMicrophone = false, isFake = true, slow = true)
        val vm = newVm(src)
        main { vm.onStartClicked(true) }
        settle()
        assertEquals(Screen.LISTENING, vm.state.value.screen)
        main { vm.onAppBackgrounded() }
        assertEquals(Screen.RESULT, vm.state.value.screen)
        assertEquals(ResultUi.Failure(com.bopbop.app.domain.ListenFailure.BACKGROUNDED), vm.state.value.result)
        // a later event from the cancelled job must not change the screen
        Thread.sleep(500)
        assertEquals(Screen.RESULT, vm.state.value.screen)
        // not listening: backgrounding on another screen does nothing
        main { vm.back() }
        main { vm.onAppBackgrounded() }
        assertEquals(Screen.HOME, vm.state.value.screen)
    }

    // ------------------------------------------------------------ history storage
    @Test fun realResults_areStored_fakeResults_never_andNeverMix() {
        val real = Scripted(needsMicrophone = false, isFake = false)
        var vm = newVm(real)
        main { vm.onStartClicked(true) }; settle()
        assertEquals(1, app.historyStore.load().size)
        assertEquals(1, vm.state.value.shownHistory.size)

        val fake = Scripted(needsMicrophone = false, isFake = true)
        app.measureSource = fake
        main { vm.refreshSource() }
        main { vm.onStartClicked(true) }; settle()
        assertEquals("fake results must not be stored", 1, app.historyStore.load().size)
        assertEquals("fake mode shows only fake entries", 1, vm.state.value.shownHistory.size)
        assertEquals(1, vm.state.value.fakeHistory.size)

        // a new process (new view model, same files) sees only the real entry
        app.measureSource = real
        vm = main { AppViewModel() }
        assertEquals(1, vm.state.value.history.size)
        assertEquals(0, vm.state.value.fakeHistory.size)
    }

    @Test fun feedback_wrongAsksRealRipeness_isEditable_andStored() {
        val vm = newVm(Scripted(needsMicrophone = false, isFake = false))
        main { vm.onStartClicked(true) }; settle()
        val id = vm.state.value.history.single().id
        main { vm.setFeedback(id, Feedback.WRONG, RipenessKind.OVERRIPE) }
        var e = app.historyStore.load().single()
        assertEquals(Feedback.WRONG, e.feedback); assertEquals(RipenessKind.OVERRIPE, e.trueKind)
        main { vm.setFeedback(id, Feedback.WRONG, RipenessKind.UNRIPE) } // change the answer
        assertEquals(RipenessKind.UNRIPE, app.historyStore.load().single().trueKind)
        main { vm.setFeedback(id, Feedback.CORRECT) } // changing to "Đúng" forgets the old "thật ra"
        e = app.historyStore.load().single()
        assertEquals(Feedback.CORRECT, e.feedback); assertNull(e.trueKind)
    }

    @Test fun delete_oneEntry_andAll() {
        val vm = newVm(Scripted(needsMicrophone = false, isFake = false))
        repeat(3) { main { vm.onStartClicked(true) }; settle() }
        assertEquals(3, app.historyStore.load().size)
        val id = vm.state.value.history[1].id
        main { vm.deleteEntry(id) }
        assertEquals(2, app.historyStore.load().size)
        assertTrue(app.historyStore.load().none { it.id == id })
        main { vm.clearHistory() }
        assertEquals(0, app.historyStore.load().size)
    }

    @Test fun historyFile_roundTrip_andDamagedFileDoesNotCrash() {
        val f = File(inst.targetContext.cacheDir, "h_test.json").apply { delete() }
        val store = JsonHistoryStore(f)
        val list = listOf(
            HistoryEntry(2, 2000, RipenessKind.OVERRIPE, Confidence.MEDIUM, Feedback.WRONG, RipenessKind.RIPE),
            HistoryEntry(1, 1000, RipenessKind.UNRIPE, Confidence.HIGH),
        )
        store.save(list)
        assertEquals(list, JsonHistoryStore(f).load())
        f.writeText("{ this is not json")
        assertEquals(emptyList<HistoryEntry>(), JsonHistoryStore(f).load())
        store.save(list) // a damaged file is replaced by the next save
        assertEquals(list, JsonHistoryStore(f).load())
    }

    @Test fun guide_showsOnFirstRun_only() {
        app.settings.guideSeen = false
        var vm = newVm(Scripted(false, true))
        assertEquals(Screen.GUIDE, vm.state.value.screen)
        main { vm.finishGuide() }
        assertEquals(Screen.HOME, vm.state.value.screen)
        assertTrue(app.settings.guideSeen)
        vm = main { AppViewModel() }
        assertEquals(Screen.HOME, vm.state.value.screen)
    }

    @Test fun noInternetPermission_onlyMicrophone() {
        val info = inst.targetContext.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        val perms = info.requestedPermissions?.toList().orEmpty()
        assertTrue(perms.toString(), "android.permission.RECORD_AUDIO" in perms)
        assertFalse(perms.toString(), "android.permission.INTERNET" in perms)
    }
}
