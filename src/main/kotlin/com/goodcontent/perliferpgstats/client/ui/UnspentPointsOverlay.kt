package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.RpgStatsMod
import com.goodcontent.perliferpgstats.client.cache.ClientCache
import com.goodcontent.perliferpgstats.client.input.KeybindRegister
import com.goodcontent.hudnotifications.NoticeTheme
import com.goodcontent.hudnotifications.PersistentNotices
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
        event.put(PersistentNotices.Side.LEFT, "per_life_rpg_stats:unspent",
            PersistentNotices.Row(Component.translatable("overlay.per_life_rpg_stats.unspent_points", points),
                KeybindRegister.mapping().translatedKeyMessage, NoticeTheme.LIFE))
    }
}
