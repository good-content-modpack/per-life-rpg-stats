package com.goodcontent.perliferpgstats.common.points

import com.goodcontent.perliferpgstats.common.data.StatsCap
import com.goodcontent.perliferpgstats.api.event.LifeAllocationEvent
import com.goodcontent.perliferpgstats.common.network.Network
import com.goodcontent.perliferpgstats.common.network.packets.S2CAllocationResult
import com.goodcontent.perliferpgstats.common.attribute.StatAttributeProjector
import com.goodcontent.perliferpgstats.common.reload.RegistryState
import net.minecraft.server.level.ServerPlayer

object PointAwarder {

    /**
     * Award +1 point for each level above the lifePeakLevel.
     * This runs on server tick.
     */
    fun tick(player: ServerPlayer) {
        val stats = StatsCap.get(player) ?: return
        val cur = player.experienceLevel
        stats.rebaselineInvalidPeak(cur)
        if (cur > stats.lifePeakLevel) {
            val previousPeak = stats.lifePeakLevel
            // A previous full auto-spend or old saved phantom token does not own the next opportunity.
            if (stats.unspentPoints <= 0) stats.lifeAllocationEpisode = null
            val diff = cur - previousPeak
            stats.lifePeakLevel = cur
            stats.unspentPoints += diff
            val spent = AutoAllocationPlan.apply(stats, RegistryState.activeSnapshot().mapKeys { it.key.toString() }
                .mapValues { it.value.maxPoints }, previousPeak + 1, cur)
            if (spent.isNotEmpty()) {
                StatAttributeProjector.reapply(player)
                Network.sendTo(player, S2CAllocationResult(spent))
            }
            LifeAllocationEvents.beginEpisode(stats, LifeAllocationEvents.newEpisode(player))?.let { episodeId ->
                LifeAllocationEvents.post(player, LifeAllocationEvent.State.AVAILABLE, episodeId)
            }
            Network.syncTo(player)
        }
    }
}
