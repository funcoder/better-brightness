package com.betterbrightness

/** One light sensor reading. The sensor only reports changes, so a reading holds until the next one. */
data class LightSample(val timeMs: Long, val lux: Float)

/**
 * Decides which light level to trust. Immutable: every call returns a new filter.
 *
 * Brightens after [BRIGHTEN_MS] of steady light, darkens only after [DARKEN_MS],
 * so a hand passing over the sensor is ignored and the screen always recovers.
 */
data class LightFilter(
    val stableLux: Float? = null,
    val samples: List<LightSample> = emptyList(),
) {
    fun add(sample: LightSample): LightFilter =
        copy(stableLux = stableLux ?: sample.lux, samples = samples + sample).evaluate(sample.timeMs)

    fun evaluate(nowMs: Long): LightFilter {
        val stable = stableLux ?: return this
        val kept = heldSince(nowMs - DARKEN_MS)
        val darkest = lastWindow(nowMs, BRIGHTEN_MS)?.minOf { it.lux }
        val brightest = lastWindow(nowMs, DARKEN_MS)?.maxOf { it.lux }
        val next = when {
            darkest != null && darkest > stable * BRIGHTEN_RATIO + BRIGHTEN_MIN_LUX -> darkest
            brightest != null && brightest < stable * DARKEN_RATIO -> brightest
            else -> stable
        }
        return LightFilter(next, kept)
    }

    /** True when no further change can happen without a new reading. */
    val isSettled: Boolean get() = samples.size <= 1

    /** Readings in force during the last [windowMs], or null if we have not watched for that long. */
    private fun lastWindow(nowMs: Long, windowMs: Long): List<LightSample>? {
        val start = nowMs - windowMs
        if (samples.isEmpty() || samples.first().timeMs > start) return null
        return heldSince(start)
    }

    private fun heldSince(startMs: Long): List<LightSample> {
        val heldAtStart = samples.indexOfLast { it.timeMs <= startMs }
        return if (heldAtStart <= 0) samples else samples.drop(heldAtStart)
    }

    companion object {
        const val BRIGHTEN_MS = 1_000L
        const val DARKEN_MS = 4_000L
        const val BRIGHTEN_RATIO = 1.3f
        const val BRIGHTEN_MIN_LUX = 1f
        const val DARKEN_RATIO = 0.6f
    }
}
