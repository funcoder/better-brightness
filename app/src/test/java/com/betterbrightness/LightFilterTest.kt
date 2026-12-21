package com.betterbrightness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LightFilterTest {
    private fun run(vararg samples: Pair<Long, Float>) =
        samples.fold(LightFilter()) { f, (t, lux) -> f.add(LightSample(t, lux)) }

    @Test fun `first reading is used at once`() = assertEquals(9.7f, run(0L to 9.7f).stableLux)

    @Test fun `quick shadow is ignored`() {
        val f = run(0L to 9.7f, 3_000L to 0.4f, 5_000L to 9f).evaluate(20_000)
        assertEquals(9.7f, f.stableLux)
    }

    @Test fun `long shadow dims then recovers - the original Pixel bug`() {
        val dimmed = run(0L to 9.7f, 3_000L to 0.44f).evaluate(7_000)
        assertEquals(0.44f, dimmed.stableLux)
        val back = dimmed.add(LightSample(8_000, 4.6f)).evaluate(9_000)
        assertEquals(4.6f, back.stableLux)
    }

    @Test fun `does not brighten on a short flash`() {
        val f = run(0L to 5f, 1_000L to 500f, 1_300L to 5f).evaluate(10_000)
        assertEquals(5f, f.stableLux)
    }

    @Test fun `darkens without new readings because sensor only reports changes`() {
        val f = run(0L to 100f, 1_000L to 2f)
        assertEquals(100f, f.evaluate(4_900).stableLux)
        assertEquals(2f, f.evaluate(5_000).stableLux)
    }

    @Test fun `small wobble changes nothing and history stays short`() {
        val f = (0..500).fold(LightFilter()) { acc, i -> acc.add(LightSample(i * 200L, if (i % 2 == 0) 5f else 4f)) }
        assertEquals(5f, f.stableLux)
        assertTrue(f.samples.size < 30)
        assertTrue(f.evaluate(200_000).isSettled)
    }
}
