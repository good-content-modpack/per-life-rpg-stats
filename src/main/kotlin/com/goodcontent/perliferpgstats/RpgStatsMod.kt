package com.goodcontent.perliferpgstats

import com.goodcontent.perliferpgstats.common.item.ModItems
import com.goodcontent.perliferpgstats.common.config.HeartFragmentConfig
import net.minecraftforge.fml.ModList
import net.minecraftforge.fml.ModLoadingContext
import net.minecraftforge.fml.config.ModConfig
import com.goodcontent.perliferpgstats.common.attribute.ModAttributes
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
        ModItems.register(modBus)
        ModSounds.register(modBus)
        Network.init()
        // Kotlin-for-Forge discovers subscriber objects; register this Java static subscriber explicitly.
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
            com.goodcontent.perliferpgstats.common.event.MilkPreservation::class.java)
        // Optional compat classes are loaded only if their pinned mod is present.
        if (ModList.get().isLoaded("cold_sweat")) {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                com.goodcontent.perliferpgstats.common.attribute.ColdSweatLifeCompat)
        }
        // The previous Air Slash/stamina-use Life hook is not a five-choice effect.
        // Everything else is registered via @EventBusSubscriber objects.
    }
}
