package com.goodcontent.perliferpgstats.common.attribute

import com.goodcontent.perliferpgstats.TestMinecraftBootstrap
import com.goodcontent.perliferpgstats.common.config.json.AttributeEffect
import com.goodcontent.perliferpgstats.common.config.json.CurveDef
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.ai.attributes.AttributeInstance
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraft.world.entity.ai.attributes.Attributes
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatAttributeProjectionOwnershipTest {
    @Test fun invalidCandidateCannotRemoveAnEarlierFiniteProjection() {
        TestMinecraftBootstrap.bootstrap()
        val attr = ResourceLocation.fromNamespaceAndPath("minecraft", "generic.movement_speed")
        val instance = AttributeInstance(Attributes.MOVEMENT_SPEED) { }
        val stat = "per_life_rpg_stats:motion"
        val good = StatAttributeProjector.EffectRow(stat, 2,
            AttributeEffect(attr, AttributeModifier.Operation.ADDITION, CurveDef(type = "linear", perPoint = .25)))
        val instances = mapOf(attr to instance)
        assertTrue(StatAttributeProjector.installFiniteProjection(instances, listOf(good)))
        val goodId = ModifierUuids.uuidFor(stat, attr.toString())
        assertEquals(.5, instance.getModifier(goodId)?.amount)
        val overflow = good.copy(statId = "per_life_rpg_stats:power", effect = good.effect.copy(curve = CurveDef(type = "linear", perPoint = Double.MAX_VALUE)))
        assertFalse(StatAttributeProjector.installFiniteProjection(instances, listOf(good.copy(points = 4), overflow)))
        assertEquals(.5, instance.getModifier(goodId)?.amount)
        assertEquals(1, instance.modifiers.size)
    }

    @Test fun removedProjectionIsClearedButForeignPermanentModifierSurvivesAPlayerSave() {
        TestMinecraftBootstrap.bootstrap()
        val attribute = Attributes.MOVEMENT_SPEED
        val instance = AttributeInstance(attribute) { }
        val attributeId = ResourceLocation.fromNamespaceAndPath("minecraft", "generic.movement_speed")
        val stale = "per_life_rpg_stats:removed_definition"
        val label = "per_life_rpg_stats:$stale"
        val projected = ModifierUuids.uuidFor(stale, attributeId.toString())
        val foreign = UUID.randomUUID()
        val otherAttribute = ModifierUuids.uuidFor(stale, "minecraft:generic.max_health")
        val operation = AttributeModifier.Operation.ADDITION
        instance.addTransientModifier(AttributeModifier(projected, label, .2, operation))
        instance.addPermanentModifier(AttributeModifier(foreign, label, .3, operation))
        instance.addPermanentModifier(AttributeModifier(otherAttribute, label, .4, operation))
        val before = instance.save()

        StatAttributeProjector.clearOwned(instance, attributeId)
        assertNull(instance.getModifier(projected))
        assertNotNull(instance.getModifier(foreign))
        assertNotNull(instance.getModifier(otherAttribute))
        assertEquals(before, instance.save())
    }
}
