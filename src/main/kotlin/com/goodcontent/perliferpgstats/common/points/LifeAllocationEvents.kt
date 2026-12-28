package com.goodcontent.perliferpgstats.common.points

import com.goodcontent.perliferpgstats.api.event.LifeAllocationEvent
import com.goodcontent.perliferpgstats.common.data.PlayerStats
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.common.MinecraftForge
import java.util.UUID

internal object LifeAllocationEvents {
    fun newEpisode(player: ServerPlayer): String = newEpisode(player.uuid)
    internal fun newEpisode(playerId: UUID): String = "$playerId:life:${UUID.randomUUID()}"

    fun beginEpisode(stats: PlayerStats, episodeId: String): String? {
        if (stats.unspentPoints <= 0) {
            stats.lifeAllocationEpisode = null
            return null
        }
        if (stats.lifeAllocationEpisode != null) return null
        stats.lifeAllocationEpisode = episodeId
        return episodeId
    }

    fun post(player: ServerPlayer, state: LifeAllocationEvent.State, episodeId: String) {
        MinecraftForge.EVENT_BUS.post(LifeAllocationEvent(player, state, episodeId))
    }
}
