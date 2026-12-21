package com.bopbop.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bopbop.app.BopBopApp
import com.bopbop.app.debug.DebugHomePanel
import com.bopbop.app.domain.HistoryEntry

@Composable
fun BopBopRoot(versionName: String, vm: AppViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val activity = ctx as ComponentActivity
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.onPermissionResult(granted, activity.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO))
    }
    fun micGranted() = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val effectiveLang = if (LocalConfiguration.current.locales[0].language == "en") "en" else "vi"

    BopBopTheme {
        Column(Modifier.fillMaxSize().background(Pal.Paper).safeDrawingPadding()) {
            if (state.isFake) FakeBanner()
            BackHandler(enabled = state.stack.size > 1) { vm.back() }
            when (state.screen) {
                Screen.HOME -> HomeScreen(
                    availability = state.availability,
                    onStart = { vm.onStartClicked(micGranted()) },
                    onGuide = { vm.navigate(Screen.GUIDE) },
                    onHistory = { vm.navigate(Screen.HISTORY) },
                    onSettings = { vm.navigate(Screen.SETTINGS) },
                    debugPanel = { DebugHomePanel(BopBopApp.instance.measureSource, vm::refreshSource) },
                )
                Screen.GUIDE -> GuideScreen(BopBopApp.instance.thresholds.targetTaps, vm::finishGuide)
                Screen.LISTENING -> ListeningScreen(
                    state.listening.heard, state.listening.target, state.listening.analyzing,
                    state.listening.noisy, state.recordingInfo, vm::back,
                )
                Screen.RESULT -> {
                    val r = state.result
                    val entry: HistoryEntry? = (r as? ResultUi.Ripeness)?.let { rr -> state.shownHistory.firstOrNull { it.id == rr.entryId } }
                    ResultScreen(
                        entry = entry,
                        uncertain = r is ResultUi.Uncertain,
                        failure = (r as? ResultUi.Failure)?.reason,
                        onBack = vm::back,
                        onFeedback = { fb, kind -> entry?.let { vm.setFeedback(it.id, fb, kind) } },
                        onAgain = { vm.onStartClicked(micGranted()) },
                    )
                }
                Screen.HISTORY -> HistoryScreen(state.shownHistory, vm::back, vm::setFeedback, vm::deleteEntry, vm::clearHistory)
                Screen.SETTINGS -> SettingsScreen(
                    versionName = versionName,
                    language = state.language,
                    effectiveLanguage = effectiveLang,
                    onLanguage = { code -> vm.setLanguage(code); activity.recreate() },
                    onBack = vm::back,
                )
                Screen.PERMISSION -> PermissionScreen(
                    kind = state.permission ?: PermissionUi.DENIED,
                    onBack = vm::back,
                    onAllow = { launcher.launch(Manifest.permission.RECORD_AUDIO) },
                    onOpenSettings = {
                        ctx.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                )
            }
        }
        if (state.showRationale) {
            RationaleDialog(
                onContinue = { vm.dismissRationale(); launcher.launch(Manifest.permission.RECORD_AUDIO) },
                onLater = vm::dismissRationale,
            )
        }
    }
}
