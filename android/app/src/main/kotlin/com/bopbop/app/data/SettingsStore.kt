package com.bopbop.app.data

import android.content.Context

/** Small preferences: has the guide been seen, and the chosen language ("vi", "en", or null = follow the phone). */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("bopbop_settings", Context.MODE_PRIVATE)

    var guideSeen: Boolean
        get() = prefs.getBoolean("guide_seen", false)
        set(v) { prefs.edit().putBoolean("guide_seen", v).apply() }

    var language: String?
        get() = prefs.getString("language", null)
        set(v) { prefs.edit().apply { if (v == null) remove("language") else putString("language", v) }.apply() }

    /** True once the microphone permission was requested at least once (to tell "denied" from "never asked"). */
    var micAsked: Boolean
        get() = prefs.getBoolean("mic_asked", false)
        set(v) { prefs.edit().putBoolean("mic_asked", v).apply() }

    companion object {
        /** Wraps [base] with the chosen language; no choice yet means the phone's language. */
        fun wrap(base: Context): Context {
            val lang = base.getSharedPreferences("bopbop_settings", Context.MODE_PRIVATE).getString("language", null) ?: return base
            val locale = java.util.Locale(lang)
            java.util.Locale.setDefault(locale)
            val config = android.content.res.Configuration(base.resources.configuration)
            config.setLocale(locale)
            return base.createConfigurationContext(config)
        }
    }
}
