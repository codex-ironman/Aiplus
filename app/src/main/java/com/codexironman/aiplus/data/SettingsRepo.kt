package com.codexironman.aiplus.data

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf

/** Simple observable key/value settings (theme, default models...). */
class SettingsRepo(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = mutableStateMapOf<String, String>()

    init {
        for ((k, v) in prefs.all) if (v is String) state[k] = v
    }

    operator fun get(key: String): String = state[key] ?: ""

    operator fun set(key: String, value: String) {
        state[key] = value
        prefs.edit().putString(key, value).apply()
    }
}
