package com.bopbop.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bopbop.app.ui.BopBopRoot

/** The only Activity. All UI state lives in AppViewModel and the engine in BopBopApp, so rotation changes nothing. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        setContent { BopBopRoot(versionName = version) }
    }
}
