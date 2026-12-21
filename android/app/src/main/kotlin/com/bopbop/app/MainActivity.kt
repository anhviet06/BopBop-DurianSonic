package com.bopbop.app

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import com.bopbop.core.CoreEngine

/** Phase 2a placeholder: proves the native library loads. No model ships in this APK. */
class MainActivity : Activity() {
    private val engine = CoreEngine.create()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tv = TextView(this).apply { textSize = 18f; setPadding(32, 64, 32, 32); text = "Bộp Bộp - đang kiểm tra lõi..." }
        setContentView(tv)
        Thread {
            val msg = try { engine.version().get() } catch (e: Exception) { "Lỗi lõi: ${e.cause ?: e}" }
            runOnUiThread { tv.text = "Bộp Bộp (Phase 2a)\n$msg\nChưa có mô hình thật trong bản này." }
        }.start()
    }

    override fun onDestroy() {
        engine.close()
        super.onDestroy()
    }
}
