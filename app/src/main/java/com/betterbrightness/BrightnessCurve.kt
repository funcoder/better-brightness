package com.betterbrightness

import kotlin.math.ln

/** Screen level (0-100) the user wants in each kind of light. Immutable. */
data class BrightnessCurve(val levels: List<Float> = DEFAULT_LEVELS) {
    init {
        require(levels.size == ANCHOR_LUX.size) { "Expected ${ANCHOR_LUX.size} levels, got ${levels.size}" }
    }

    fun levelFor(lux: Float): Float =
        weightsFor(lux).zip(levels) { weight, level -> weight * level }.sum()

    /** Sets one level and pushes its neighbours so brighter light never means a dimmer screen. */
    fun withLevel(index: Int, level: Float): BrightnessCurve {
        val target = level.coerceIn(MIN_LEVEL, MAX_LEVEL)
        return BrightnessCurve(levels.mapIndexed { i, old ->
            when {
                i < index -> minOf(old, target)
                i > index -> maxOf(old, target)
                else -> target
            }
        })
    }

    /** Learns from the user: bends the curve so it gives [level] at [lux]. */
    fun learn(lux: Float, level: Float): BrightnessCurve {
        val weights = weightsFor(lux)
        val delta = level.coerceIn(MIN_LEVEL, MAX_LEVEL) - levelFor(lux)
        val scale = weights.sumOf { (it * it).toDouble() }.toFloat()
        return weights.foldIndexed(this) { i, curve, weight ->
            if (weight == 0f) curve else curve.withLevel(i, levels[i] + delta * weight / scale)
        }
    }

    /** How much each anchor counts at [lux]. Eyes respond to light on a log scale. */
    private fun weightsFor(lux: Float): List<Float> {
        val clamped = lux.coerceIn(ANCHOR_LUX.first(), ANCHOR_LUX.last())
        val upper = ANCHOR_LUX.indexOfFirst { it >= clamped }.coerceAtLeast(1)
        val lower = upper - 1
        val t = ln(clamped / ANCHOR_LUX[lower]) / ln(ANCHOR_LUX[upper] / ANCHOR_LUX[lower])
        return ANCHOR_LUX.indices.map { i ->
            when (i) {
                lower -> 1f - t
                upper -> t
                else -> 0f
            }
        }
    }

    companion object {
        const val MIN_LEVEL = 5f
        const val MAX_LEVEL = 100f
        val ANCHOR_LUX = listOf(1f, 6f, 200f, 2_000f)
        val DEFAULT_LEVELS = listOf(25f, 37f, 50f, 70f)
    }
}
