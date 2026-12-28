package com.goodcontent.perliferpgstats.common.attribute

import com.goodcontent.perliferpgstats.common.curve.Curves
import com.goodcontent.perliferpgstats.common.config.json.CurveDef
import kotlin.test.Test
import kotlin.test.assertEquals

class AirCapacityScalingTest {
    @Test fun `decrease discards only excess and an increase never refills`() {
        val raised = AirCapacityScaling.maxAir(300, 1.5)
        val restored = AirCapacityScaling.maxAir(300, 1.0)
        assertEquals(raised, AirCapacityScaling.clampCurrent(raised, raised))
        assertEquals(restored, AirCapacityScaling.clampCurrent(raised, restored))
        assertEquals(120, AirCapacityScaling.clampCurrent(120, restored))
        assertEquals(120, AirCapacityScaling.clampCurrent(120, raised))
        assertEquals(-19, AirCapacityScaling.clampCurrent(-19, restored))
    }
    @Test
    fun `lungs raise underwater air capacity with diminishing returns`() {
        val curve = CurveDef(cap = 1.0, k = 20.0, min = 0.0, max = 1.0)
        assertEquals(300, AirCapacityScaling.maxAir(300, 1.0 + Curves.eval(0, curve)))
        assertEquals(450, AirCapacityScaling.maxAir(300, 1.0 + Curves.eval(20, curve)))
        assertEquals(600, AirCapacityScaling.maxAir(300, 2.0))
    }
}
