package com.bopbop.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.bopbop.app.data.SettingsStore
import com.bopbop.app.ui.AppViewModel
import com.bopbop.app.ui.BopBopRoot

/** The only Activity. All UI state lives in AppViewModel and the engine in BopBopApp, so rotation changes nothing. */
class MainActivity : ComponentActivity() {
    private lateinit var vm: AppViewModel

    /** Applies the language chosen in Settings (no choice yet = the phone's language). */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(SettingsStore.wrap(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        vm = ViewModelProvider(this)[AppViewModel::class.java]
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        setContent { BopBopRoot(versionName = version, vm = vm) }
    }

    override fun onResume() {
        super.onResume()
        vm.onResumed(checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }

    override fun onStop() {
        super.onStop()
        // rotation also stops the Activity; only a real trip to the background ends the measurement
        if (!isChangingConfigurations) vm.onAppBackgrounded()
    }
}
