package com.goodcontent.perliferpgstats.common.event

import com.goodcontent.perliferpgstats.RpgStatsMod
import com.goodcontent.perliferpgstats.diagnostics.PlaytestDiagnostics
import com.goodcontent.perliferpgstats.diagnostics.ProgressionOutcomes
import com.goodcontent.perliferpgstats.common.attribute.AirCapacityScaling
import com.goodcontent.perliferpgstats.common.attribute.MiningSpeedScaling
import com.goodcontent.perliferpgstats.common.attribute.ModAttributes
import com.goodcontent.perliferpgstats.common.attribute.StatAttributeProjector
import com.goodcontent.perliferpgstats.common.data.PlayerStatsProvider
import com.goodcontent.perliferpgstats.common.data.StatsCap
import com.goodcontent.perliferpgstats.common.item.FragmentDeliveryRetry
import com.goodcontent.perliferpgstats.common.item.ModItems
import com.goodcontent.perliferpgstats.common.item.StillBeatingHeartData
import com.goodcontent.perliferpgstats.common.item.HeartFragmentEntitlements
import com.goodcontent.perliferpgstats.common.network.Network
import com.goodcontent.perliferpgstats.common.points.PointAwarder
import com.goodcontent.perliferpgstats.common.reload.RegistryState
import com.goodcontent.perliferpgstats.common.reload.StatReloadListener
import com.goodcontent.perliferpgstats.common.network.packets.S2CStatDefsSync
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraftforge.event.AddReloadListenerEvent
import net.minecraftforge.event.AttachCapabilitiesEvent
import net.minecraftforge.event.TickEvent
import net.minecraftforge.event.entity.living.LivingDeathEvent
import net.minecraftforge.event.entity.living.LivingDropsEvent
import net.minecraftforge.event.entity.player.PlayerEvent
import net.minecraftforge.eventbus.api.EventPriority
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod

@Mod.EventBusSubscriber(modid = RpgStatsMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
object CommonForgeEvents {
    private const val LOST_ALLOCATION_TAG = "per_life_rpg_stats_pending_allocation_loss"
    private val fragmentRetry = FragmentDeliveryRetry<ServerPlayer>()

    @SubscribeEvent
    fun onAttachCaps(event: AttachCapabilitiesEvent<Entity>) {
        val e = event.`object`
        if (e is Player) {
            val provider = PlayerStatsProvider()
            event.addCapability(StatsCap.KEY, provider)
            event.addListener(provider::invalidate)
        }
    }

    @SubscribeEvent
    fun onAddReloadListeners(event: AddReloadListenerEvent) {
        event.addListener(StatReloadListener())
    }

    @SubscribeEvent
    fun onClone(event: PlayerEvent.Clone) {
        val oldP = event.original
        val newP = event.entity

        // Forge invalidates the original player's capabilities before the clone event.
        // Read them while revived, then restore the original's invalid lifecycle state.
        oldP.reviveCaps()
        try {
            oldP.getCapability(StatsCap.CAP).ifPresent { oldStats ->
                newP.getCapability(StatsCap.CAP).ifPresent { newStats ->
                    newStats.copyForRespawnFrom(oldStats, event.isWasDeath,
                        (newP as? ServerPlayer)?.experienceLevel ?: 0)
                }
            }
        } finally {
            oldP.invalidateCaps()
        }

        if (event.isWasDeath) {
            newP.getCapability(StatsCap.CAP).ifPresent { _ ->
                if (newP is ServerPlayer && oldP.persistentData.getBoolean(LOST_ALLOCATION_TAG)) {
                    oldP.persistentData.remove(LOST_ALLOCATION_TAG)
                    com.goodcontent.perliferpgstats.common.points.LifeAllocationEvents.post(newP,
                        com.goodcontent.perliferpgstats.api.event.LifeAllocationEvent.State.LOST_ON_DEATH,
                        com.goodcontent.perliferpgstats.common.points.LifeAllocationEvents.newEpisode(newP))
                }
            }
        }

        if (newP is ServerPlayer) {
            (oldP as? ServerPlayer)?.let(fragmentRetry::forget)
            HeartFragmentEntitlements.copyPlayerData(oldP.persistentData, newP.persistentData)
            if (event.isWasDeath) confirmHeartEntitlement(newP)
            StatAttributeProjector.reapply(newP)
            Network.syncTo(newP)
        }
    }

    @SubscribeEvent
    fun onRespawn(event: PlayerEvent.PlayerRespawnEvent) {
        val player = event.entity as? ServerPlayer ?: return
        migrateLegacyPendingHearts(player)
    }

    @SubscribeEvent
    fun onLogin(event: PlayerEvent.PlayerLoggedInEvent) {
        val p = event.entity
        if (p is ServerPlayer) {
            val stats = StatsCap.get(p)
            stats?.rebaselineInvalidPeak(p.experienceLevel)
            if (stats != null && stats.lifePeakLevel == 0 && stats.totalPointsThisLife() == 0) {
                // Baseline to current (prevents retro points for existing worlds)
                stats.lifePeakLevel = p.experienceLevel
            }

            // Send defs first, then stats snapshot
            Network.sendTo(p, S2CStatDefsSync.fromDefs(RegistryState.activeSnapshot().values.toList(), p.attributes))
            StatAttributeProjector.reapply(p)
            Network.syncTo(p)
            migrateLegacyPendingHearts(p)
        }
    }

    @SubscribeEvent
    fun onLogout(event: PlayerEvent.PlayerLoggedOutEvent) {
        (event.entity as? ServerPlayer)?.let(fragmentRetry::forget)
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onBreakSpeed(event: PlayerEvent.BreakSpeed) {
        // Power's Life mining bonus applies only when the held tool is correct for drops.
        if (!event.entity.mainHandItem.isCorrectToolForDrops(event.state)) return
        val multiplier = event.entity.getAttributeValue(ModAttributes.MINING_SPEED.get())
        event.newSpeed = MiningSpeedScaling.scale(event.newSpeed, multiplier)
    }

    @SubscribeEvent
    fun onPlayerTick(event: TickEvent.PlayerTickEvent) {
        if (event.phase != TickEvent.Phase.END) return
        val p = event.player
        if (p is ServerPlayer) {
            PointAwarder.tick(p)
            // An event cancelled later in its dispatch can leave an XP snapshot even though
            // the player survived. Clearing it must not affect previously earned obligations.
            if (p.isAlive) {
                val air = p.airSupply
                val clamped = AirCapacityScaling.clampCurrent(air, p.maxAirSupply)
                if (clamped < air) p.airSupply = clamped
                HeartFragmentEntitlements.discardCapturedDeath(p.persistentData)
                deliverPendingFragments(p)
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    fun onLivingDeathCaptureLevel(event: LivingDeathEvent) {
        val player = event.entity as? ServerPlayer ?: return
        if (player.level().isClientSide || player.isSpectator) return
        if (!StillBeatingHeartAltarHandler.isBloodMagicLoaded()) return

        // Configurable Death can clear XP before default handlers. This early snapshot
        // is provisional until native death drops or a death-only clone confirms it.
        HeartFragmentEntitlements.captureFinalDeath(player.persistentData, player.experienceLevel,
            recordedPeak = StatsCap.get(player)?.lifePeakLevel ?: 0)
        if (PlaytestDiagnostics.LOG.enabled("entitlement")) PlaytestDiagnostics.LOG.event(
            "entitlement", "heart.death", "server", "captured", "before_native_xp_removal", null)
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun recordAllocationLoss(event: LivingDeathEvent) {
        val player = event.entity as? ServerPlayer ?: return
        if (event.isCanceled) return
        player.persistentData.putBoolean(LOST_ALLOCATION_TAG, (StatsCap.get(player)?.totalAllocated() ?: 0) > 0)
    }

    @SubscribeEvent(receiveCanceled = true)
    fun onNativeDeathDrops(event: LivingDropsEvent) {
        val player = event.entity as? ServerPlayer ?: return
        // Native ServerPlayer.die reaches this Forge hook only after LivingDeathEvent
        // dispatch accepts death. Cancelling drops is not cancelling death.
        if (player.isDeadOrDying) confirmHeartEntitlement(player)
    }

    private fun confirmHeartEntitlement(player: ServerPlayer) {
        if (player.level().isClientSide || player.isSpectator || !StillBeatingHeartAltarHandler.isBloodMagicLoaded()) return
        HeartFragmentEntitlements.finalizeCapturedDeath(player.persistentData)?.let { entitlement ->
            val enqueued = HeartFragmentEntitlements.enqueue(player.persistentData, entitlement)
            if (PlaytestDiagnostics.LOG.enabled("entitlement")) PlaytestDiagnostics.LOG.event(
                "entitlement", "heart.entitlement", "server", ProgressionOutcomes.entitlement(enqueued),
                if (enqueued) "final_death_confirmed" else "duplicate_or_empty", null)
        }
    }

    private fun migrateLegacyPendingHearts(player: ServerPlayer) {
        val data = player.persistentData
        if (!data.contains(HeartFragmentEntitlements.LEGACY_PENDING_HEARTS_TAG)) return
        val scale = try {
            com.goodcontent.perliferpgstats.common.config.HeartFragmentConfig.entitlementScale()
        } catch (_: RuntimeException) {
            return // No configured value: leave every source row intact for a later login.
        }
        HeartFragmentEntitlements.migrateLegacyPending(data, scale) { saved ->
            val stack = ItemStack.of(saved)
            if (stack.`is`(ModItems.STILL_BEATING_HEART.get()) && StillBeatingHeartData.fragments(stack) == 0L) {
                StillBeatingHeartData.getLevel(stack)
            } else null
        }
    }

    private fun deliverPendingFragments(player: ServerPlayer) {
        // Inventory.add can discard an uninserted remainder for instabuild players.
        // Keep the earned entitlement pending until ordinary inventory insertion applies.
        if (player.abilities.instabuild || player.isSpectator) return
        if (!fragmentRetry.mayAttempt(player, player.tickCount)) return
        // One ordinary stack per tick while insertion makes progress. An empty or
        // invalid ledger never attempts inventory work or incurs a no-capacity delay.
        HeartFragmentEntitlements.deliverPending(player.persistentData, 64) { offered ->
            val stack = ItemStack(ModItems.HEART_FRAGMENT.get(), offered)
            player.inventory.add(stack)
            (offered - stack.count).also { inserted ->
                if (inserted == 0) fragmentRetry.noCapacity(player, player.tickCount)
            }
        }
    }

}

/** Retained for the old personalized-heart slot policy tests; fragment delivery now uses normal merging. */
internal object PendingHeartSlotPolicy {
    fun lastEmptySlot(emptySlots: List<Boolean>): Int? = emptySlots.indices.reversed().firstOrNull { emptySlots[it] }
}
