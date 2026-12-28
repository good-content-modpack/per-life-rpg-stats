package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.client.cache.ClientStatsSnapshot
import kotlin.test.*

class StatsAllocationDraftTest {
    @Test fun `uncapped stat at integer ceiling does not change other pending work`() {
        val draft = StatsAllocationDraft(ClientStatsSnapshot(unspent = 3,
            allocations = mapOf("power" to Int.MAX_VALUE, "motion" to 4)))
        assertTrue(draft.add("motion", -1))
        assertFalse(draft.canAdd("power", -1))
        assertFalse(draft.add("power", -1))
        assertEquals(Int.MAX_VALUE, draft.points("power"))
        assertEquals(2, draft.unspent)
        assertEquals(mapOf("motion" to 1), draft.deltas())
    }
    @Test
    fun `draft spends only available points and never refunds committed points`() {
        val source = ClientStatsSnapshot(unspent = 2, allocations = mapOf("arms" to 4))
        val draft = StatsAllocationDraft(source)
        assertFalse(draft.remove("arms"))
        assertTrue(draft.add("arms", -1))
        assertTrue(draft.add("eyes", -1))
        assertFalse(draft.add("eyes", -1))
        assertEquals(0, draft.unspent)
        assertEquals(2, draft.spent)
        assertEquals(1, draft.pending("arms"))
        assertTrue(draft.remove("arms"))
        assertFalse(draft.remove("arms"))
        assertEquals(1, draft.unspent)
        assertEquals(4, source.allocations["arms"])
        draft.reset()
        assertEquals(source.allocations, draft.allocations)
        assertEquals(2, draft.unspent)
        assertEquals(0, draft.spent)
    }

    @Test
    fun `obsolete persisted allocations are not resent by a five choice draft`() {
        val snapshot = ClientStatsSnapshot(unspent = 3, allocations = mapOf(
            "per_life_rpg_stats:vanguard" to 9, "per_life_rpg_stats:power" to 2))
        val draft = StatsAllocationDraft(snapshot, setOf("per_life_rpg_stats:power"))
        assertEquals(mapOf("per_life_rpg_stats:power" to 2), draft.allocations)
        assertTrue(draft.add("per_life_rpg_stats:power", -1))
        assertEquals(2, draft.unspent)
        assertEquals(9, snapshot.allocations["per_life_rpg_stats:vanguard"])
    }

    @Test
    fun `capped and exhausted attributes cannot be incremented`() {
        val draft = StatsAllocationDraft(ClientStatsSnapshot(unspent = 1, allocations = mapOf("arms" to 4)))
        assertFalse(draft.add("arms", 4))
        assertTrue(draft.add("arms", 5))
        assertFalse(draft.add("arms", 5))
        assertFalse(draft.add("eyes", -1))
        assertTrue(draft.remove("arms"))
        assertTrue(draft.add("eyes", -1))
    }
}
