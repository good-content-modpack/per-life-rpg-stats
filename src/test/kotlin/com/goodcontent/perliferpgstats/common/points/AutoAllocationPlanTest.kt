package com.goodcontent.perliferpgstats.common.points

import com.goodcontent.perliferpgstats.common.data.PlayerStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AutoAllocationPlanTest {
    private val admitted = mapOf("per_life_rpg_stats:power" to -1, "per_life_rpg_stats:motion" to 2)

    @Test fun `replacement can enable the same backing plan or use its own sublist`() {
        val power = "per_life_rpg_stats:power"
        val motion = "per_life_rpg_stats:motion"
        val stats = PlayerStats().apply { autoAllocationPlan += listOf(power, "", motion) }
        assertTrue(AutoAllocationPlan.replace(stats, true, stats.autoAllocationPlan, admitted))
        assertTrue(stats.autoAllocationEnabled)
        assertEquals(listOf(power, "", motion), stats.autoAllocationPlan)
        assertTrue(AutoAllocationPlan.replace(stats, true, stats.autoAllocationPlan.subList(1, 3), admitted))
        assertEquals(listOf("", motion), stats.autoAllocationPlan)
        assertTrue(stats.autoAllocationEnabled)
    }

    @Test
    fun `plan spends only points assigned to the levels earned`() {
        val stats = PlayerStats().apply { unspentPoints = 5 }
        assertTrue(AutoAllocationPlan.replace(stats, true,
            listOf("per_life_rpg_stats:motion", "", "per_life_rpg_stats:power", "per_life_rpg_stats:motion", "per_life_rpg_stats:motion"), admitted))
        assertEquals(mapOf("per_life_rpg_stats:motion" to 2, "per_life_rpg_stats:power" to 1),
            AutoAllocationPlan.apply(stats, admitted, 1, 5))
        assertEquals(2, stats.unspentPoints)
        assertEquals(mapOf("per_life_rpg_stats:motion" to 2, "per_life_rpg_stats:power" to 1), stats.allocations)
    }

    @Test fun `authoritative revision travels through save and clone and rejects delayed prior edits`() {
        val first = listOf("per_life_rpg_stats:motion")
        val second = listOf("", "per_life_rpg_stats:power")
        val original = PlayerStats()
        assertTrue(AutoAllocationPlan.replace(original, true, first, admitted, 0))
        val restored = PlayerStats().apply { deserializeNBT(original.serializeNBT()) }
        val clone = PlayerStats().apply { copyForRespawnFrom(restored, wasDeath = true, currentLevel = 0) }
        assertEquals(1L, clone.autoAllocationRevision)
        assertTrue(AutoAllocationPlan.replace(clone, true, second, admitted, 1))
        val current = clone.serializeNBT()
        assertFalse(AutoAllocationPlan.replace(clone, true, first, admitted, 1))
        assertTrue(AutoAllocationPlan.replace(clone, true, second, admitted, 2))
        assertEquals(current, clone.serializeNBT())
        assertEquals(second, clone.autoAllocationPlan)
    }

    @Test
    fun `invalid replacement cannot alter an existing plan`() {
        val stats = PlayerStats().apply { autoAllocationPlan += "per_life_rpg_stats:power"; autoAllocationEnabled = true }
        assertFalse(AutoAllocationPlan.replace(stats, true, listOf("per_life_rpg_stats:power", "missing:stat"), admitted))
        assertTrue(stats.autoAllocationEnabled)
        assertEquals(listOf("per_life_rpg_stats:power"), stats.autoAllocationPlan)
    }

    @Test
    fun `retired build and body part IDs are rejected instead of silently migrated`() {
        val stats = PlayerStats().apply { autoAllocationPlan += "per_life_rpg_stats:power" }
        assertFalse(AutoAllocationPlan.replace(stats, true, listOf("per_life_rpg_stats:vanguard"), admitted))
        assertFalse(AutoAllocationPlan.replace(stats, true, listOf("per_life_rpg_stats:arms"), admitted))
        assertEquals(listOf("per_life_rpg_stats:power"), stats.autoAllocationPlan)
    }

    @Test
    fun `death keeps the new character plan while wiping Life allocations`() {
        val stats = PlayerStats().apply {
            autoAllocationEnabled = true
            autoAllocationCursor = 1
            autoAllocationPlan += listOf("per_life_rpg_stats:power", "per_life_rpg_stats:motion")
            allocations["per_life_rpg_stats:power"] = 9
            unspentPoints = 2
        }
        stats.resetForDeath(0)
        assertTrue(stats.autoAllocationEnabled)
        assertEquals(1, stats.autoAllocationCursor)
        assertEquals(listOf("per_life_rpg_stats:power", "per_life_rpg_stats:motion"), stats.autoAllocationPlan)
        assertTrue(stats.allocations.isEmpty())
    }

    @Test
    fun `a new automatic award does not consume previously saved Life points`() {
        val stats = PlayerStats().apply { unspentPoints = 4 }
        assertTrue(AutoAllocationPlan.replace(stats, true, listOf("per_life_rpg_stats:power"), admitted))
        AutoAllocationPlan.apply(stats, admitted, 1, 1)
        assertEquals(3, stats.unspentPoints)
        assertEquals(1, stats.allocations["per_life_rpg_stats:power"])
    }

    @Test
    fun `old saved preference cannot spend or remap a point on new level`() {
        val stats = PlayerStats().apply {
            unspentPoints = 2; autoAllocationEnabled = true
            autoAllocationPlan += listOf("per_life_rpg_stats:vanguard", "per_life_rpg_stats:power")
        }
        assertEquals(mapOf("per_life_rpg_stats:power" to 1), AutoAllocationPlan.apply(stats, admitted, 1, 2))
        assertEquals(1, stats.unspentPoints)
        assertFalse(stats.allocations.containsKey("per_life_rpg_stats:vanguard"))
    }
}
