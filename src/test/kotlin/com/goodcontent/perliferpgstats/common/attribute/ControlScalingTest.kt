package com.goodcontent.perliferpgstats.common.attribute

import net.minecraft.world.entity.ai.attributes.AttributeMap
import net.minecraft.world.entity.ai.attributes.AttributeSupplier
import net.minecraft.world.entity.ai.attributes.RangedAttribute

import kotlin.test.Test
import kotlin.test.assertEquals

class ControlScalingTest {
    @Test fun `an attribute map without the player-only attribute keeps base spread`() {
        val reduction = RangedAttribute("test.dispersion", 0.0, 0.0, 1.0)
        val nonPlayer = AttributeMap(AttributeSupplier.builder().build())
        val player = AttributeMap(AttributeSupplier.builder().add(reduction, .2).build())
        assertEquals(10f, ControlScaling.scale(10f, nonPlayer, reduction))
        assertEquals(8f, ControlScaling.scale(10f, player, reduction))
    }

    @Test
    fun `Control reduction is bounded and preserves non finite sentinels`() {
        assertEquals(10.0f, ControlScaling.scale(10.0f, -1.0))
        assertEquals(8.0f, ControlScaling.scale(10.0f, 0.2))
        assertEquals(6.0f, ControlScaling.scale(10.0f, 0.4))
        assertEquals(6.0f, ControlScaling.scale(10.0f, 1.0))
        assertEquals(Float.POSITIVE_INFINITY, ControlScaling.scale(Float.POSITIVE_INFINITY, 0.4))
    }
}
