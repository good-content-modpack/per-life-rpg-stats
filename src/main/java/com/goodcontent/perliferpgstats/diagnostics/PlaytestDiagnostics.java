package com.goodcontent.perliferpgstats.diagnostics;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/** Native lifecycle bridge only; the bounded sink retains no player, menu or world references. */
public final class PlaytestDiagnostics {
    public static final PlaytestLog LOG = new PlaytestLog("per_life_rpg_stats");
    private PlaytestDiagnostics() {}
    /** Kotlin-for-Forge owner registers these Java static subscribers explicitly. */
    public static void register(IEventBus modBus) {
        MinecraftForge.EVENT_BUS.register(PlaytestDiagnostics.class);
        modBus.register(Startup.class); // All aggregate producers are server-side; client teardown owns no summaries.
    }
    private static String version(String id) {
        return ModList.get().getModContainerById(id)
                .map(mod -> mod.getModInfo().getVersion().toString()).orElse("absent");
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && LOG.enabled("summary")) LOG.summary("server");
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { LOG.reset("server"); }

    private static String source() {
        var file = ModList.get().getModFileById("per_life_rpg_stats");
        return LOG.sourceIdentity(file == null || file.getFile() == null ? (java.nio.file.Path) null
                : file.getFile().findResource("META-INF", "better-content-source.properties"));
    }
    public static final class Startup {
        @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
            LOG.status("common", version("per_life_rpg_stats"), source(), () -> PlaytestLog.fields("enabled", true, "kotlinforforge_version", version("kotlinforforge"), "bloodmagic_version", version("bloodmagic")));
        }
    }
}
