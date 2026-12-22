package com.bettercontent.betterrpgprogression.client.ui

import com.bettercontent.betterrpgprogression.RpgStatsMod
import com.bettercontent.betterrpgprogression.client.cache.ClientCache
import com.bettercontent.betterrpgprogression.client.input.KeybindRegister
import com.bettercontent.gameplaynotices.NoticeTheme
import com.bettercontent.gameplaynotices.PersistentNotices
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod

@Mod.EventBusSubscriber(modid = RpgStatsMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = [Dist.CLIENT])
object UnspentPointsOverlay {
    // Kotlin for Forge registers the object instance, so Forge needs a non-static listener.
    @SubscribeEvent
    fun contribute(event: PersistentNotices) {
        val mc = Minecraft.getInstance()
        val points = ClientCache.stats.unspent
        if (mc.level == null || mc.player?.isSpectator != false || points <= 0) return
        event.put(PersistentNotices.Side.LEFT, "better_rpg_progression:unspent",
            PersistentNotices.Row(Component.translatable("overlay.better_rpg_progression.unspent_points", points),
                KeybindRegister.mapping().translatedKeyMessage, NoticeTheme.LIFE))
    }
}
