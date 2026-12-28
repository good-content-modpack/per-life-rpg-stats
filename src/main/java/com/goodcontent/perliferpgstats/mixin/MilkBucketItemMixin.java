package com.goodcontent.perliferpgstats.mixin;

import com.goodcontent.perliferpgstats.common.event.MilkPreservation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MilkBucketItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

@Mixin(MilkBucketItem.class)
abstract class MilkBucketItemMixin {
    // Takes a Pillage redirects this call to preserve Bad Omen. Wrap the
    // selected operation so both policies run exactly once.
    @WrapOperation(method = "finishUsingItem", require = 1, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/world/entity/LivingEntity;curePotionEffects(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean perLife$completedMilkCure(LivingEntity drinker, ItemStack cure, Operation<Boolean> original) {
        return MilkPreservation.finishMilkCure(drinker, cure, () -> original.call(drinker, cure));
    }
}
