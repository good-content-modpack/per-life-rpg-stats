package com.goodcontent.perliferpgstats.common.network

import com.goodcontent.perliferpgstats.RpgStatsMod
import com.goodcontent.perliferpgstats.common.data.PlayerStats
import com.goodcontent.perliferpgstats.common.data.StatsCap
import com.goodcontent.perliferpgstats.common.network.packets.AutoPlanReceipt
import com.goodcontent.perliferpgstats.common.network.packets.C2SApplyStats
import com.goodcontent.perliferpgstats.common.network.packets.C2SAutoAllocationPlan
import com.goodcontent.perliferpgstats.common.network.packets.S2CStatDefsSync
import com.goodcontent.perliferpgstats.common.network.packets.S2CStatsSync
import com.goodcontent.perliferpgstats.common.network.packets.S2CAllocationResult
import com.goodcontent.perliferpgstats.common.points.AutoAllocationPlan
import com.goodcontent.perliferpgstats.common.reload.RegistryState
import com.goodcontent.perliferpgstats.common.salience.AspectIdentity
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.network.NetworkDirection
import net.minecraftforge.network.NetworkRegistry
import net.minecraftforge.network.PacketDistributor
import net.minecraftforge.network.simple.SimpleChannel
import java.util.Optional

object Network {
    private const val PROTOCOL = "6"

    val CHANNEL: SimpleChannel = NetworkRegistry.newSimpleChannel(
        ResourceLocation(RpgStatsMod.MODID, "main"),
        { PROTOCOL },
        PROTOCOL::equals,
        PROTOCOL::equals
    )

    fun init() {
        var id = 0
        val toClient = Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        val toServer = Optional.of(NetworkDirection.PLAY_TO_SERVER)
        CHANNEL.registerMessage(id++, S2CStatDefsSync::class.java, S2CStatDefsSync::encode, S2CStatDefsSync::decode, S2CStatDefsSync::handle, toClient)
        CHANNEL.registerMessage(id++, S2CStatsSync::class.java, S2CStatsSync::encode, S2CStatsSync::decode, S2CStatsSync::handle, toClient)
        CHANNEL.registerMessage(id++, C2SApplyStats::class.java, C2SApplyStats::encode, C2SApplyStats::decode, C2SApplyStats::handle, toServer)
        CHANNEL.registerMessage(id++, C2SAutoAllocationPlan::class.java, C2SAutoAllocationPlan::encode, C2SAutoAllocationPlan::decode, C2SAutoAllocationPlan::handle, toServer)
        CHANNEL.registerMessage(id++, S2CAllocationResult::class.java, S2CAllocationResult::encode, S2CAllocationResult::decode, S2CAllocationResult::handle, toClient)
    }

    fun sendToServer(msg: Any) {
        CHANNEL.sendToServer(msg)
    }

    fun sendTo(player: ServerPlayer, msg: Any) {
        CHANNEL.send(PacketDistributor.PLAYER.with { player }, msg)
    }

    fun sendToAll(msg: Any) {
        CHANNEL.send(PacketDistributor.ALL.noArg(), msg)
    }

    // Legacy hidden investments remain in the ledger but don't affect the current wire basis.
    internal fun visibleAllocations(stats: PlayerStats) =
        stats.allocations.filter { (id, points) -> AspectIdentity.fromStatId(id) != null && points > 0 }

    fun syncTo(player: ServerPlayer, planReceipt: AutoPlanReceipt? = null) {
        val stats = StatsCap.get(player) ?: return
        val allocations = visibleAllocations(stats)
        sendTo(
            player,
            S2CStatsSync(
                unspent = stats.unspentPoints,
                lifePeak = stats.lifePeakLevel,
                allocations = allocations,
                autoAllocationEnabled = stats.autoAllocationEnabled,
                autoAllocationPlan = stats.autoAllocationPlan.take(AutoAllocationPlan.MAX_ENTRIES),
                autoAllocationCursor = stats.autoAllocationCursor,
                autoAllocationRevision = stats.autoAllocationRevision,
                planReceipt = planReceipt,
                manualBasis = stats.manualAllocationBasis.observe(stats.unspentPoints, allocations, RegistryState.activeSnapshot())
            )
        )
    }
}
