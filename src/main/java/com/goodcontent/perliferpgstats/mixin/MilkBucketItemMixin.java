package com.goodcontent.perliferpgstats.mixin;

import com.goodcontent.perliferpgstats.common.event.MilkPreservation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MilkBucketItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MilkBucketItem.class)
abstract class MilkBucketItemMixin {
    @Redirect(method = "finishUsingItem", at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/world/entity/LivingEntity;curePotionEffects(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean perLife$completedMilkCure(LivingEntity drinker, ItemStack cure) {
        return MilkPreservation.finishMilkCure(drinker, cure);
    }
}
