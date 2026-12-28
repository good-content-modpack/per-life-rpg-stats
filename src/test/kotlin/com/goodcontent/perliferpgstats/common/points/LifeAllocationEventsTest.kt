package com.goodcontent.perliferpgstats.common.points

import com.goodcontent.perliferpgstats.common.data.PlayerStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LifeAllocationEventsTest {
    @Test fun `independent episodes for the same player never share an uptime token`() {
        val player = java.util.UUID(1, 1)
        val first = LifeAllocationEvents.newEpisode(player)
        val next = LifeAllocationEvents.newEpisode(player)
        kotlin.test.assertNotEquals(first, next)
        val original = PlayerStats().apply { unspentPoints = 1 }
        assertEquals(first, LifeAllocationEvents.beginEpisode(original, first))
        val recovered = PlayerStats().apply { deserializeNBT(original.serializeNBT()) }
        assertEquals(first, recovered.lifeAllocationEpisode)
        assertNull(LifeAllocationEvents.beginEpisode(recovered, next))
    }
    @Test
    fun `availability begins exactly one episode until it is spent`() {
        val stats = PlayerStats().apply { unspentPoints = 1 }

        assertEquals("player:life:40", LifeAllocationEvents.beginEpisode(stats, "player:life:40"))
        assertNull(LifeAllocationEvents.beginEpisode(stats, "player:life:41"))
        assertEquals("player:life:40", stats.lifeAllocationEpisode)
    }

    @Test fun `full automatic spend never occupies the next manual opportunity after reopen`() {
        val stat = "per_life_rpg_stats:motion"
        val stats = PlayerStats().apply { unspentPoints = 1 }
        val limits = mapOf(stat to 5)
        AutoAllocationPlan.replace(stats, true, listOf(stat, ""), limits)
        assertEquals(mapOf(stat to 1), AutoAllocationPlan.apply(stats, limits, 1, 1))
        assertNull(LifeAllocationEvents.beginEpisode(stats, "auto-filled"))
        val restored = PlayerStats().apply { deserializeNBT(stats.serializeNBT()) }
        assertNull(restored.lifeAllocationEpisode)
        restored.unspentPoints = 1
        assertEquals(emptyMap(), AutoAllocationPlan.apply(restored, limits, 2, 2))
        assertEquals("manual-gap", LifeAllocationEvents.beginEpisode(restored, "manual-gap"))
    }
}
