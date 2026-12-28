package com.goodcontent.perliferpgstats.common.attribute

import com.goodcontent.perliferpgstats.common.config.json.AttributeEffect
import net.minecraft.world.entity.ai.attributes.AttributeMap
import net.minecraftforge.fml.ModList
import net.minecraftforge.registries.ForgeRegistries

object EffectAvailability {
    fun isAvailable(effect: AttributeEffect, attributes: AttributeMap): Boolean =
        isAvailable(
            effect = effect,
            isModLoaded = { if (it == ColdSweatVersion.MOD_ID) ColdSweatVersion.supported(ColdSweatVersion.installed())
                else ModList.get().isLoaded(it) },
            isAttributeSupported = { id -> ForgeRegistries.ATTRIBUTES.getValue(id)?.let(attributes::hasAttribute) == true }
        )

    internal fun isAvailable(
        effect: AttributeEffect,
        isModLoaded: (String) -> Boolean,
        isAttributeSupported: (net.minecraft.resources.ResourceLocation) -> Boolean
    ): Boolean =
        (effect.requiredMod == null || isModLoaded(effect.requiredMod)) &&
            isAttributeSupported(effect.attributeId)
}
