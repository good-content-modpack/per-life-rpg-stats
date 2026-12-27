package com.goodcontent.perliferpgstats.common.attribute

import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.attributes.Attribute
import net.minecraft.world.entity.ai.attributes.AttributeMap

object ControlScaling {
    private const val MAX_REDUCTION = 0.4

    fun factor(reduction: Double): Double = 1.0 - reduction.coerceIn(0.0, MAX_REDUCTION)

    @JvmStatic
    fun scaleRecoil(value: Float, entity: LivingEntity): Float =
        scale(value, entity.attributes, ModAttributes.RECOIL_REDUCTION.get())

    @JvmStatic
    fun scaleDispersion(value: Float, entity: LivingEntity): Float =
        scale(value, entity.attributes, ModAttributes.DISPERSION_REDUCTION.get())

    internal fun scale(value: Float, attributes: AttributeMap, attribute: Attribute): Float =
        if (attributes.hasAttribute(attribute)) scale(value, attributes.getValue(attribute)) else value

    internal fun scale(value: Float, reduction: Double): Float {
        if (!value.isFinite()) return value
        return (value * factor(reduction)).toFloat()
    }
}
