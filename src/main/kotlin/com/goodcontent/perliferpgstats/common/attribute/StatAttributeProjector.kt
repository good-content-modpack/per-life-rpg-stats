package com.goodcontent.perliferpgstats.common.attribute

import com.goodcontent.perliferpgstats.common.config.json.AttributeEffect
import com.goodcontent.perliferpgstats.common.curve.Curves
import com.goodcontent.perliferpgstats.common.data.StatsCap
import com.goodcontent.perliferpgstats.common.reload.RegistryState
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.ai.attributes.AttributeInstance
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraftforge.registries.ForgeRegistries

object StatAttributeProjector {
    private const val PREFIX = "per_life_rpg_stats:"

    internal fun owns(modifier: AttributeModifier, attributeId: ResourceLocation): Boolean {
        val name = modifier.name
        if (!name.startsWith(PREFIX)) return false
        val stat = name.substring(PREFIX.length)
        val id = ResourceLocation.tryParse(stat) ?: return false
        return id.path.isNotEmpty() && modifier.id == ModifierUuids.uuidFor(stat, attributeId.toString())
    }

    internal fun clearOwned(instance: AttributeInstance, attributeId: ResourceLocation) {
        instance.modifiers.toList().filter { owns(it, attributeId) }.forEach { instance.removeModifier(it.id) }
    }

    internal data class EffectRow(val statId: String, val points: Int, val effect: AttributeEffect)

    /** Validate the entire projection before touching even one existing modifier. */
    internal fun installFiniteProjection(instances: Map<ResourceLocation, AttributeInstance>, rows: List<EffectRow>): Boolean {
        val desired = linkedMapOf<Pair<ResourceLocation, java.util.UUID>, AttributeModifier>()
        for ((statId, points, effect) in rows) {
            val instance = instances[effect.attributeId] ?: continue
            val uuid = ModifierUuids.uuidFor(statId, effect.attributeId.toString())
            val amount = Curves.eval(points, effect.curve)
            if (!amount.isFinite()) return false
            if (amount == 0.0) continue
            val existing = instance.getModifier(uuid)
            if (existing != null && !owns(existing, effect.attributeId)) continue
            val modifier = AttributeModifier(uuid, "$PREFIX$statId", amount, effect.operation)
            if (desired.putIfAbsent(effect.attributeId to uuid, modifier) != null) return false
        }
        // Do not derive cleanup from the new rows: a removed definition is not in them.
        instances.forEach { (id, instance) -> clearOwned(instance, id) }
        desired.forEach { (key, modifier) -> checkNotNull(instances[key.first]).addTransientModifier(modifier) }
        return true
    }

    fun reapply(player: ServerPlayer) {
        val stats = StatsCap.get(player) ?: return
        val defs = RegistryState.activeSnapshot()
        val instances = ForgeRegistries.ATTRIBUTES.values.mapNotNull { attribute ->
            val instance = player.getAttribute(attribute) ?: return@mapNotNull null
            val id = ForgeRegistries.ATTRIBUTES.getKey(attribute) ?: return@mapNotNull null
            id to instance
        }.toMap()
        val rows = buildList {
            for ((statId, points) in stats.allocations) {
                if (points <= 0) continue
                val id = ResourceLocation.tryParse(statId) ?: continue
                val def = defs[id] ?: continue
                for (effect in def.effects.filterIsInstance<AttributeEffect>()) {
                    if (EffectAvailability.isAvailable(effect, player.attributes)) add(EffectRow(statId, points, effect))
                }
            }
        }
        if (!installFiniteProjection(instances, rows)) {
            com.goodcontent.perliferpgstats.diagnostics.PlaytestDiagnostics.LOG.event(
                "allocation", "stats.reproject", "server", "rejected", "invalid_projection", null)
        }
    }
}
