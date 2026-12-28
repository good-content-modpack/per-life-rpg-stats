package com.goodcontent.perliferpgstats.mixin;

import com.goodcontent.perliferpgstats.common.attribute.EfficiencyScaling;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "dev.ghen.thirst.content.thirst.PlayerThirst", remap = false)
abstract class ThirstPlayerMixin {
    @ModifyVariable(
        method = "addExhaustion(Lnet/minecraft/world/entity/player/Player;F)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0,
        require = 0
    )
    private float per_life_rpg_stats$scaleThirstExhaustion(float amount, Player player, float originalAmount) {
        return EfficiencyScaling.scaleThirst(amount, player);
    }

    @ModifyArg(
        method = "updateExhaustion(Lnet/minecraft/world/entity/player/Player;)V",
        at = @At(
            value = "INVOKE",
            target = "Ldev/ghen/thirst/content/thirst/PlayerThirst;addExhaustion(Lnet/minecraft/world/entity/player/Player;F)V"
        ),
        index = 1,
        require = 0
    )
    private float per_life_rpg_stats$restoreHungerScale(Player player, float amount) {
        return EfficiencyScaling.restoreMirroredHungerScale(amount, player);
    }
}
