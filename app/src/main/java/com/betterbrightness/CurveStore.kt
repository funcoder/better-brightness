package com.betterbrightness

import android.content.Context
import android.content.SharedPreferences

/** Saves the user's levels and the on/off choice. */
class CurveStore(context: Context) {
    private val prefs = context.getSharedPreferences("brightness", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var curve: BrightnessCurve
        get() = BrightnessCurve(BrightnessCurve.DEFAULT_LEVELS.mapIndexed { i, default ->
            prefs.getFloat("$KEY_LEVEL$i", default)
        })
        set(value) = prefs.edit().apply {
            value.levels.forEachIndexed { i, level -> putFloat("$KEY_LEVEL$i", level) }
        }.apply()

    fun addListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun removeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    private companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_LEVEL = "level_"
    }
}
