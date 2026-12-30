package com.goodcontent.perliferpgstats

import com.goodcontent.perliferpgstats.common.item.ModItems
import com.goodcontent.perliferpgstats.common.event.StillBeatingHeartAltarHandler
import com.goodcontent.perliferpgstats.common.config.HeartFragmentConfig
import com.goodcontent.perliferpgstats.common.attribute.ColdSweatVersion
import net.minecraftforge.fml.ModLoadingContext
import net.minecraftforge.fml.config.ModConfig
import com.goodcontent.perliferpgstats.common.attribute.ModAttributes
import com.goodcontent.perliferpgstats.common.data.StatsCap
import com.goodcontent.perliferpgstats.common.network.Network
import com.goodcontent.perliferpgstats.common.sound.ModSounds
import net.minecraftforge.fml.common.Mod
import thedarkcolour.kotlinforforge.KotlinModLoadingContext

@Mod(RpgStatsMod.MODID)
object RpgStatsMod {
    const val MODID: String = "per_life_rpg_stats"

    init {
        val modBus = KotlinModLoadingContext.get().getKEventBus()
        com.goodcontent.perliferpgstats.diagnostics.PlaytestDiagnostics.register(modBus)
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, HeartFragmentConfig.SPEC)
        ModAttributes.register(modBus)
        modBus.addListener(StatsCap::register)
        ModItems.register(modBus)
        ModSounds.register(modBus)
        Network.init()
        if (StillBeatingHeartAltarHandler.isBloodMagicLoaded()) {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(StillBeatingHeartAltarHandler)
        }
        ColdSweatVersion.registerIfSupported(ColdSweatVersion.installed(),
            register = {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                    com.goodcontent.perliferpgstats.common.attribute.ColdSweatLifeCompat)
            },
            incompatible = { version -> com.mojang.logging.LogUtils.getLogger().warn(
                "Per-Life Cold Sweat effects disabled: installed {}, supported {}", version, ColdSweatVersion.PINNED_VERSION) })
        // The previous Air Slash/stamina-use Life hook is not a five-choice effect.
        // Everything else is registered via @EventBusSubscriber objects.
    }
}
