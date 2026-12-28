package com.goodcontent.perliferpgstats.common.reload

import com.goodcontent.perliferpgstats.common.config.json.StatDefinition
import net.minecraft.resources.ResourceLocation
import java.util.Collections

object RegistryState {
    @Volatile private var defs: Map<ResourceLocation, StatDefinition> = emptyMap()

    fun set(newDefs: Map<ResourceLocation, StatDefinition>): Map<ResourceLocation, StatDefinition> {
        val owned = LinkedHashMap<ResourceLocation, StatDefinition>(newDefs.size)
        for ((id, definition) in newDefs) {
            owned[id] = definition.copy(effects = Collections.unmodifiableList(ArrayList(definition.effects)))
        }
        val snapshot = Collections.unmodifiableMap(owned)
        defs = snapshot
        return snapshot
    }

    fun snapshot(): Map<ResourceLocation, StatDefinition> = defs

    /** Keep every canonical Life choice visible; individual optional effects show unavailable. */
    fun activeSnapshot(): Map<ResourceLocation, StatDefinition> = defs
}
