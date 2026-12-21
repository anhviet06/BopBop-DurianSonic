package com.bopbop.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bopbop.app.BopBopApp
import com.bopbop.app.debug.DebugHomePanel
import com.bopbop.app.domain.HistoryEntry

@Composable
fun BopBopRoot(versionName: String, vm: AppViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    BopBopTheme {
        Column(Modifier.fillMaxSize().background(Pal.Paper).safeDrawingPadding()) {
            if (state.isFake) FakeBanner()
            BackHandler(enabled = state.stack.size > 1) { vm.back() }
            when (state.screen) {
                Screen.HOME -> HomeScreen(
                    availability = state.availability,
                    onStart = vm::startMeasure,
                    onGuide = { vm.navigate(Screen.GUIDE) },
                    onHistory = { vm.navigate(Screen.HISTORY) },
                    onSettings = { vm.navigate(Screen.SETTINGS) },
                    debugPanel = { DebugHomePanel(BopBopApp.instance.measureSource) },
                )
                Screen.GUIDE -> GuideScreen(vm::back)
                Screen.LISTENING -> ListeningScreen(state.listening.heard, state.listening.target, state.listening.analyzing, vm::back)
                Screen.RESULT -> {
                    val r = state.result
                    val entry: HistoryEntry? = (r as? ResultUi.Ripeness)?.let { rr -> state.history.firstOrNull { it.id == rr.entryId } }
                    ResultScreen(
                        entry = entry,
                        uncertain = r is ResultUi.Uncertain,
                        failure = (r as? ResultUi.Failure)?.reason,
                        onBack = vm::back,
                        onFeedback = { fb -> entry?.let { vm.setFeedback(it.id, fb) } },
                        onAgain = vm::startMeasure,
                    )
                }
                Screen.HISTORY -> HistoryScreen(state.history, vm::back, vm::setFeedback, vm::clearHistory)
                Screen.SETTINGS -> SettingsScreen(versionName, vm::back)
            }
        }
    }
}
