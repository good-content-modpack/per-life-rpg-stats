package com.goodcontent.perliferpgstats.common.attribute

import com.goodcontent.perliferpgstats.common.config.json.AttributeEffect
import com.goodcontent.perliferpgstats.common.config.json.CurveDef
import com.goodcontent.perliferpgstats.common.config.json.StatDefinition
import com.goodcontent.perliferpgstats.common.network.packets.S2CStatDefsSync
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.ai.attributes.AttributeMap
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraft.world.entity.ai.attributes.AttributeSupplier
import net.minecraft.world.entity.ai.attributes.RangedAttribute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EffectAvailabilityTest {
    private val attributeId = ResourceLocation("example", "optional_attribute")
    private val effect = AttributeEffect(
        attributeId = attributeId,
        operation = AttributeModifier.Operation.ADDITION,
        curve = CurveDef(cap = 1.0, k = 20.0),
        requiredMod = "optional_mod"
    )

    @Test
    fun `optional projection requires both its owner mod and a supported attribute`() {
        assertFalse(EffectAvailability.isAvailable(effect, { false }, { true }))
        assertFalse(EffectAvailability.isAvailable(effect, { true }, { false }))
        assertTrue(EffectAvailability.isAvailable(effect, { true }, { true }))
    }

    @Test fun `definition sync does not advertise registered attributes absent on the recipient`() {
        val registered = RangedAttribute("test.nonplayer", 0.0, 0.0, 1.0)
        val without = AttributeMap(AttributeSupplier.builder().build())
        val with = AttributeMap(AttributeSupplier.builder().add(registered).build())
        val def = StatDefinition(ResourceLocation("example", "stat"), "test.stat", effects = listOf(effect))
        fun advertised(map: AttributeMap) = S2CStatDefsSync.fromDefs(listOf(def)) { row ->
            EffectAvailability.isAvailable(row, { true }, { id -> id == attributeId && map.hasAttribute(registered) })
        }.defs.single().effects.single().available
        assertFalse(advertised(without))
        assertTrue(advertised(with))
    }

    @Test fun `optional cold API is registered only for exactly the verified provider`() {
        var registered = 0
        val warnings = mutableListOf<String>()
        for (provider in listOf(null, "2.4.4", "2.4.5-unknown", "2.4.5", "2.5.0")) {
            ColdSweatVersion.registerIfSupported(provider, { registered++ }, { warnings.add(it) })
        }
        assertEquals(1, registered)
        assertEquals(listOf("2.4.4", "2.4.5-unknown", "2.5.0"), warnings)
    }
}
