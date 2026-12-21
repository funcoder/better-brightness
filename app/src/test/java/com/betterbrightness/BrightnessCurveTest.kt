package com.betterbrightness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrightnessCurveTest {
    private val curve = BrightnessCurve()

    @Test fun `gives set levels at anchors and clamps outside`() {
        BrightnessCurve.ANCHOR_LUX.zip(curve.levels).forEach { (lux, level) ->
            assertEquals(level, curve.levelFor(lux), 0.01f)
        }
        assertEquals(25f, curve.levelFor(0f), 0.01f)
        assertEquals(70f, curve.levelFor(100_000f), 0.01f)
    }

    @Test fun `learning hits the chosen level at that light`() {
        listOf(0f, 1f, 3f, 6f, 60f, 900f, 2_500f).forEach { lux ->
            assertEquals("lux $lux", 45f, curve.learn(lux, 45f).levelFor(lux), 0.6f)
        }
    }

    @Test fun `brighter light never means dimmer screen`() {
        listOf(curve.learn(1f, 90f), curve.learn(2_000f, 10f), curve.withLevel(1, 80f), curve.learn(30f, 5f))
            .forEach { c -> assertTrue("$c", c.levels.zipWithNext().all { (a, b) -> a <= b }) }
    }

    @Test fun `levels stay in range`() {
        val all = curve.learn(3f, 500f).levels + curve.learn(3f, -50f).levels
        assertTrue(all.all { it in BrightnessCurve.MIN_LEVEL..BrightnessCurve.MAX_LEVEL })
    }

    @Test fun `scale is within Android range and round trips`() {
        assertEquals(1, BrightnessScale.toSetting(0f))
        assertTrue(BrightnessScale.toSetting(100f) in 150..160)
        (2..155).forEach { assertEquals(it, BrightnessScale.toSetting(BrightnessScale.toLevel(it))) }
    }
}
