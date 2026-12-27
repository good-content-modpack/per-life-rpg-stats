package com.goodcontent.perliferpgstats.common.points

import com.goodcontent.perliferpgstats.common.data.PlayerStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LifeAllocationEventsTest {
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
