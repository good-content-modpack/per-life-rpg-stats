package com.goodcontent.perliferpgstats.common.data

import kotlin.test.*

class ManualAllocationBasisTest {
    @Test fun `only a relevant ledger or definition change invalidates the current basis`() {
        val ledger = ManualAllocationBasis()
        val defs = Any()
        val allocations = mutableMapOf("power" to 1)
        val issued = ledger.observe(3, allocations, defs)
        assertEquals(issued, ledger.observe(3, allocations, defs))
        val award = ledger.observe(4, allocations, defs)
        assertNotEquals(issued, award)
        allocations["power"] = 2
        val revised = ledger.observe(4, allocations, defs)
        assertNotEquals(award, revised)
        assertNotEquals(revised, ledger.observe(4, allocations, Any()))
        assertEquals(issued.epoch, revised.epoch)
    }

    @Test fun `identical saved values never authorize packets from a previous life`() {
        val stats = PlayerStats()
        val defs = Any()
        val issued = stats.manualAllocationBasis.observe(0, emptyMap(), defs)
        stats.resetForDeath(0)
        assertNotEquals(issued.epoch, stats.manualAllocationBasis.observe(0, emptyMap(), defs).epoch)
        val clone = PlayerStats().also { it.copyForRespawnFrom(stats, false, 0) }
        assertNotEquals(stats.manualAllocationBasis.observe(0, emptyMap(), defs), clone.manualAllocationBasis.observe(0, emptyMap(), defs))
    }
}
