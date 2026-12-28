package com.goodcontent.perliferpgstats.mixin;

import com.goodcontent.perliferpgstats.common.event.MilkPreservation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntity.class)
abstract class MilkCureEffectMixin {
    @Redirect(method = "curePotionEffects", remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/world/effect/MobEffectInstance;isCurativeItem(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean perLife$curativeForMilk(MobEffectInstance effect, ItemStack cure) {
        return MilkPreservation.isCurative((LivingEntity) (Object) this, cure, effect);
    }
}
