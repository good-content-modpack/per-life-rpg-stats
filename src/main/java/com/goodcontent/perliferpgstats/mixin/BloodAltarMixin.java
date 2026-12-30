package com.goodcontent.perliferpgstats.mixin;

import com.goodcontent.perliferpgstats.common.event.StillBeatingHeartAltarHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Tick with the loaded altar, not once per nearby player or via a world scan.
@Pseudo
@Mixin(targets = "wayoftime.bloodmagic.common.tile.TileAltar", remap = false)
abstract class BloodAltarMixin {
    // Blood Magic passes true for a victim, false for the player's own knife/incense.
    // Keep the native execution, existing items, and Axiom recipe, but mint no mob LP.
    @Inject(method = "sacrificialDaggerCall(IZ)V", at = @At("HEAD"), cancellable = true, remap = false)
    private void perLife$rejectMobLP(int amount, boolean victim, CallbackInfo ci) {
        if (victim) ci.cancel();
    }

    @Inject(method = "tick", at = @At("TAIL"), remap = false)
    private static void betterRpgProgression$heart(Level level, BlockPos pos, BlockState state,
                                                    BlockEntity altar, CallbackInfo ci) {
        if (!level.isClientSide) StillBeatingHeartAltarHandler.INSTANCE.tickAltar(altar);
    }
}
