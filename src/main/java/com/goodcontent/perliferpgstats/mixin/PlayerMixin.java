package com.goodcontent.perliferpgstats.mixin;

import com.goodcontent.perliferpgstats.common.attribute.EfficiencyScaling;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Player.class)
abstract class PlayerMixin {
    @ModifyArg(
        method = "causeFoodExhaustion",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/food/FoodData;addExhaustion(F)V"),
        index = 0
    )
    private float per_life_rpg_stats$scaleActionExhaustion(float amount) {
        return EfficiencyScaling.scaleHunger(amount, (Player) (Object) this);
    }
}
