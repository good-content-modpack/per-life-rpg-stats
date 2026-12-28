package com.goodcontent.perliferpgstats.mixin;

import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MobEffectInstance.class)
public interface MobEffectInstanceAccess {
    @Accessor("hiddenEffect")
    MobEffectInstance perLifeHiddenEffect();
}
