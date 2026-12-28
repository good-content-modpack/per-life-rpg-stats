package com.goodcontent.perliferpgstats.common.attribute

import kotlin.test.Test
import kotlin.test.assertEquals

class MiningSpeedScalingTest {
    @Test fun `huge multipliers preserve nonpositive upstream penalties and cap positive speed`() {
        assertEquals(-Float.MAX_VALUE, MiningSpeedScaling.scale(-Float.MAX_VALUE, Double.MAX_VALUE))
        assertEquals(-1f, MiningSpeedScaling.scale(-1f, 2.0))
        assertEquals(0f, MiningSpeedScaling.scale(0f, 2.0))
        assertEquals(Float.MAX_VALUE, MiningSpeedScaling.scale(Float.MAX_VALUE, Double.MAX_VALUE))
    }
    @Test
    fun `multiplies the tool speed already calculated by forge`() {
        assertEquals(7.975f, MiningSpeedScaling.scale(5.5f, 1.45), 0.0001f)
    }

    @Test
    fun `base multiplier leaves speed unchanged`() {
        assertEquals(5.5f, MiningSpeedScaling.scale(5.5f, 1.0), 0.0001f)
    }

    @Test
    fun `invalid multiplier cannot corrupt break speed`() {
        assertEquals(5.5f, MiningSpeedScaling.scale(5.5f, Double.NaN), 0.0001f)
        assertEquals(5.5f, MiningSpeedScaling.scale(5.5f, 0.0), 0.0001f)
    }
}
