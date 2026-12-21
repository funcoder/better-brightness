package com.betterbrightness

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Converts a 0-100 level to Android's 1-255 brightness setting.
 * Uses the same HLG curve as Android's own slider, so steps look even to the eye.
 */
object BrightnessScale {
    private const val A = 0.17883277f
    private const val B = 0.28466892f
    private const val C = 0.55991073f
    private const val R = 0.5f

    /** Above this the panel is in sunlight mode, which only Android's auto mode can use. */
    private const val MAX_LINEAR = 0.61f

    fun toSetting(level: Float): Int {
        val g = level.coerceIn(0f, 100f) / 100f
        val hlg = if (g <= R) (g / R) * (g / R) else exp((g - C) / A) + B
        return (1 + hlg / 12f * MAX_LINEAR * 254f).roundToInt().coerceIn(1, 255)
    }

    fun toLevel(setting: Int): Float {
        val hlg = (setting.coerceIn(1, 255) - 1) / 254f / MAX_LINEAR * 12f
        val g = if (hlg <= 1f) sqrt(hlg) * R else A * ln(hlg - B) + C
        return (g * 100f).coerceIn(0f, 100f)
    }
}
