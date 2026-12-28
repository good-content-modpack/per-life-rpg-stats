package com.goodcontent.perliferpgstats.common.reload

import com.goodcontent.perliferpgstats.common.config.json.AttributeEffect
import com.goodcontent.perliferpgstats.common.config.json.StatDefinition
import com.goodcontent.perliferpgstats.common.config.json.StatEffect
import com.goodcontent.perliferpgstats.common.curve.Curves
import com.google.gson.JsonParser
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class StatReloadAuthorityTest {
    private val power = ResourceLocation.fromNamespaceAndPath("per_life_rpg_stats", "power")
    private val motion = ResourceLocation.fromNamespaceAndPath("per_life_rpg_stats", "motion")
    private fun definition(curve: String) = JsonParser.parseString(
        """{"effects":[{"type":"attribute","attribute":"minecraft:generic.movement_speed","curve":$curve}]}""",
    )

    @Test fun `publication owns an ordered map and its effect lists`() {
        val saved = RegistryState.snapshot()
        try {
            val parsed = StatReloadListener().installDefinitions(mapOf(power to definition("""{"type":"linear","per_point":1}""")))
            val effects = parsed.getValue(power).effects.toMutableList()
            val caller = linkedMapOf(motion to StatDefinition(motion, "motion"), power to StatDefinition(power, "power", effects = effects))
            val owned = RegistryState.set(caller)
            caller.clear()
            effects.clear()
            assertEquals(listOf(motion, power), RegistryState.activeSnapshot().keys.toList())
            assertEquals(1, RegistryState.activeSnapshot().getValue(power).effects.size)
            assertFailsWith<UnsupportedOperationException> { (RegistryState.snapshot() as MutableMap<ResourceLocation, StatDefinition>).clear() }
            assertFailsWith<UnsupportedOperationException> { (owned.getValue(power).effects as MutableList<StatEffect>).clear() }
            assertSame(owned, RegistryState.activeSnapshot())
        } finally { RegistryState.set(saved) }
    }

    @Test fun `omission supplies the default operation but repeated targets or explicit typos reject the transaction`() {
        val listener = StatReloadListener()
        val saved = RegistryState.snapshot()
        try {
            val active = listener.installDefinitions(mapOf(power to definition("""{"type":"linear","per_point":1}""")))
            val effect = active.getValue(power).effects.single() as AttributeEffect
            assertEquals(AttributeModifier.Operation.ADDITION, effect.operation)
            for (rows in listOf("""[{"type":"attribute","attribute":"minecraft:generic.movement_speed","operation":"multply_base"}]""",
                """[{"type":"attribute","attribute":"minecraft:generic.movement_speed","operation":"addition"}, {"type":"attribute","attribute":"minecraft:generic.movement_speed","operation":"multiply_base"}]""")) {
                assertFailsWith<IllegalArgumentException> {
                    listener.installDefinitions(mapOf(power to JsonParser.parseString("""{"effects":$rows}""")))
                }
                assertSame(active, RegistryState.activeSnapshot())
            }
        } finally { RegistryState.set(saved) }
    }

    @Test fun `invalid reload does not replace any part of the active snapshot`() {
        val listener = StatReloadListener()
        val saved = RegistryState.snapshot()
        try {
            val active = listener.installDefinitions(mapOf(power to definition("""{"type":"linear","per_point":1}"""),
                motion to definition("""{"type":"exponential","cap":3,"k":0}""")))
            val curve = (active.getValue(power).effects.single() as AttributeEffect).curve
            assertEquals(2.0, Curves.eval(2, curve))
            assertEquals(Double.NEGATIVE_INFINITY, curve.min)
            for (bad in listOf("""{"type":"linear","min":2,"max":1}""", """{"type":"linear","max":1e400}""",
                """{"type":"hyperbola","cap":1e350}""", """{"type":"linear","per_point":"NaN"}""",
                """{"type":"unknown","min":1,"max":3}""")) {
                assertFailsWith<IllegalArgumentException> {
                    listener.installDefinitions(mapOf(power to definition("""{"type":"linear","per_point":99}"""), motion to definition(bad)))
                }
                assertSame(active, RegistryState.activeSnapshot())
                assertEquals(2.0, Curves.eval(2, (RegistryState.activeSnapshot().getValue(power).effects.single() as AttributeEffect).curve))
            }
        } finally { RegistryState.set(saved) }
    }
}
