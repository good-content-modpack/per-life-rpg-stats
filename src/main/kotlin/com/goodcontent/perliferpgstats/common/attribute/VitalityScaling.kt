package com.goodcontent.perliferpgstats.common.attribute

import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.effect.MobEffectCategory
import net.minecraft.world.effect.MobEffectInstance
import com.goodcontent.perliferpgstats.mixin.MobEffectInstanceAccess
import net.minecraft.world.entity.player.Player
import net.minecraft.nbt.NbtOps

object VitalityScaling {
    @JvmStatic
    fun scale(entity: LivingEntity, original: MobEffectInstance): MobEffectInstance {
        val player = entity as? Player ?: return original
        val adjustment = adjustment(original.effect.category,
            { player.getAttributeValue(ModAttributes.BENEFICIAL_EFFECT_DURATION.get()) },
            { player.getAttributeValue(ModAttributes.HARMFUL_EFFECT_DURATION_REDUCTION.get()) })
        if (adjustment == 0.0 || original.duration <= 1) return original
        val duration = (original.duration * (1.0 + adjustment)).toInt().coerceAtLeast(1)
        return withDuration(original, duration)
    }

    internal fun adjustment(category: MobEffectCategory, beneficial: () -> Double, harmful: () -> Double): Double =
        when (category) {
            MobEffectCategory.BENEFICIAL -> beneficial()
            MobEffectCategory.HARMFUL -> -harmful()
            MobEffectCategory.NEUTRAL -> 0.0
        }

    /** Copy live instances: vanilla persistence narrows amplifiers to signed bytes. */
    internal fun withDuration(
        original: MobEffectInstance, duration: Int,
        hiddenEffect: (MobEffectInstance) -> MobEffectInstance? = { (it as MobEffectInstanceAccess).perLifeHiddenEffect() },
    ): MobEffectInstance {
        val chain = ArrayDeque<MobEffectInstance>()
        var current: MobEffectInstance? = original
        while (current != null) {
            chain.addLast(current)
            current = hiddenEffect(current)
        }
        var copy: MobEffectInstance? = null
        for (effect in chain.asReversed()) {
            val factor = effect.factorData.map { source ->
                val codec = MobEffectInstance.FactorData.CODEC
                val tag = codec.encodeStart(NbtOps.INSTANCE, source).result().orElseThrow()
                codec.parse(NbtOps.INSTANCE, tag).result().orElseThrow()
            }
            copy = MobEffectInstance(effect.effect, if (effect === original) duration else effect.duration,
                effect.amplifier, effect.isAmbient, effect.isVisible, effect.showIcon(), copy, factor).also {
                it.setCurativeItems(effect.getCurativeItems().map { stack -> stack.copy() })
            }
        }
        return requireNotNull(copy)
    }
}
