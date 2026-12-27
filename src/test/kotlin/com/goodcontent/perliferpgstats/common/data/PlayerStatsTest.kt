package com.goodcontent.perliferpgstats.common.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlayerStatsTest {
    @Test
    fun `death erases the entire current Life ledger`() {
        val stats = PlayerStats().apply {
            lifePeakLevel = 42
            unspentPoints = 3
            allocations["per_life_rpg_stats:arms"] = 8
            allocations["per_life_rpg_stats:eyes"] = 5
        }

        stats.resetForDeath(7)

        assertEquals(7, stats.lifePeakLevel)
        assertEquals(0, stats.unspentPoints)
        assertTrue(stats.allocations.isEmpty())
    }

    @Test
    fun `death clone retains plan preferences but wipes Life state on the new instance`() {
        for (enabled in listOf(false, true)) {
            val original = PlayerStats().apply {
                autoAllocationEnabled = enabled
                autoAllocationCursor = 1
                autoAllocationPlan += listOf("per_life_rpg_stats:arms", "", "per_life_rpg_stats:hands")
                lifePeakLevel = 42
                unspentPoints = 3
                lifeAllocationEpisode = "old-life"
                allocations["per_life_rpg_stats:arms"] = 8
            }
            val replacement = PlayerStats()

            replacement.copyForRespawnFrom(original, wasDeath = true, currentLevel = 7)

            assertEquals(enabled, replacement.autoAllocationEnabled)
            assertEquals(1, replacement.autoAllocationCursor)
            assertEquals(original.autoAllocationPlan, replacement.autoAllocationPlan)
            assertEquals(7, replacement.lifePeakLevel)
            assertEquals(0, replacement.unspentPoints)
            assertEquals(null, replacement.lifeAllocationEpisode)
            assertTrue(replacement.allocations.isEmpty())
            replacement.autoAllocationPlan.clear()
            assertEquals(3, original.autoAllocationPlan.size)
            assertEquals(8, original.allocations["per_life_rpg_stats:arms"])
        }
    }

    @Test
    fun `non death clone preserves Life ledger and copies mutable collections`() {
        val original = PlayerStats().apply {
            autoAllocationEnabled = true
            autoAllocationCursor = 2
            autoAllocationPlan += "per_life_rpg_stats:arms"
            lifePeakLevel = 42
            unspentPoints = 3
            lifeAllocationEpisode = "same-life"
            allocations["per_life_rpg_stats:arms"] = 8
        }
        val replacement = PlayerStats()

        replacement.copyForRespawnFrom(original, wasDeath = false, currentLevel = 7)

        assertEquals(original.serializeNBT(), replacement.serializeNBT())
        replacement.allocations.clear()
        replacement.autoAllocationPlan.clear()
        assertEquals(8, original.allocations["per_life_rpg_stats:arms"])
        assertEquals(1, original.autoAllocationPlan.size)
    }

    @Test
    fun `invalid saved counters baseline against current XP without altering earned allocation`() {
        val good = PlayerStats().apply {
            lifePeakLevel = 42
            unspentPoints = 3
            allocations["per_life_rpg_stats:vanguard"] = 8
        }
        val invalid = good.serializeNBT().apply {
            putInt("lifePeakLevel", Int.MIN_VALUE)
            putInt("unspentPoints", -9)
        }
        val restored = PlayerStats().apply { deserializeNBT(invalid) }
        val reopened = PlayerStats().apply { deserializeNBT(restored.serializeNBT()) }
        reopened.rebaselineInvalidPeak(17)
        assertEquals(17, reopened.lifePeakLevel)
        assertEquals(0, reopened.unspentPoints)
        assertEquals(good.allocations, reopened.allocations)
        reopened.rebaselineInvalidPeak(18)
        assertEquals(17, reopened.lifePeakLevel, "the subsequent earned level must not be swallowed")
        val healthy = PlayerStats().apply { deserializeNBT(good.serializeNBT()); rebaselineInvalidPeak(24) }
        assertEquals(good.serializeNBT(), healthy.serializeNBT())
    }

    @Test
    fun `save round trip retains Life ledger and independent auto plan`() {
        val stats = PlayerStats().apply {
            lifePeakLevel = 42
            unspentPoints = 3
            lifeAllocationEpisode = "pending-episode"
            allocations["per_life_rpg_stats:vanguard"] = 8
            autoAllocationEnabled = true
            autoAllocationCursor = 1
            autoAllocationPlan += listOf("per_life_rpg_stats:vanguard", "", "per_life_rpg_stats:artisan")
        }
        val restored = PlayerStats().apply { deserializeNBT(stats.serializeNBT()) }

        assertEquals(stats.serializeNBT(), restored.serializeNBT())
        assertEquals(42, restored.lifePeakLevel)
        assertEquals(3, restored.unspentPoints)
        assertEquals("pending-episode", restored.lifeAllocationEpisode)
        assertEquals(mapOf("per_life_rpg_stats:vanguard" to 8), restored.allocations)
        assertTrue(restored.autoAllocationEnabled)
        assertEquals(1, restored.autoAllocationCursor)
        assertEquals(listOf("per_life_rpg_stats:vanguard", "", "per_life_rpg_stats:artisan"), restored.autoAllocationPlan)
        restored.allocations.clear()
        restored.autoAllocationPlan.clear()
        assertEquals(8, stats.allocations["per_life_rpg_stats:vanguard"])
        assertEquals(3, stats.autoAllocationPlan.size)
    }
}
