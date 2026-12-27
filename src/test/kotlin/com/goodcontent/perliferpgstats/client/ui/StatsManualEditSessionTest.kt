package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.client.cache.ClientStatDef
import com.goodcontent.perliferpgstats.client.cache.ClientStatsSnapshot
import com.goodcontent.perliferpgstats.common.data.ManualAllocationStamp
import com.goodcontent.perliferpgstats.common.network.packets.ManualAllocationReceipt
import java.util.UUID
import kotlin.test.*

class StatsManualEditSessionTest {
    private val power = ClientStatDef("per_life_rpg_stats:power", "stat.power", 5, emptyList())
    private val control = ClientStatDef("per_life_rpg_stats:control", "stat.control", 5, emptyList())
    private val defs = listOf(power, control)
    private val epoch = UUID.randomUUID()
    private fun snapshot(revision: Long, unspent: Int = 3, points: Int = 1) = ClientStatsSnapshot(unspent = unspent,
        allocations = mapOf(power.id to points), manualBasis = ManualAllocationStamp(epoch, revision))

    @Test fun `new awards and auto-spend rebase exact deltas on return from the planner`() {
        val editor = StatsManualEditSession(snapshot(1), defs)
        assertTrue(editor.draft.add(power.id, power.maxPoints))
        assertTrue(editor.draft.add(control.id, control.maxPoints))
        editor.observe(snapshot(2, unspent = 4, points = 2), defs)
        assertEquals(StatsManualEditSession.Notice.UPDATED, editor.notice)
        assertEquals(mapOf(power.id to 1, control.id to 1), editor.draft.deltas())
        assertEquals(2, editor.draft.unspent)
        val request = editor.begin(UUID.randomUUID())!!
        assertEquals(mapOf(power.id to 3, control.id to 1), request.requested)
        assertEquals(ManualAllocationStamp(epoch, 2), request.basis)
        assertNull(editor.begin(UUID.randomUUID()))
    }

    @Test fun `cap and roster changes hold the whole draft without partial spending`() {
        val editor = StatsManualEditSession(snapshot(1), defs)
        editor.draft.add(power.id, power.maxPoints)
        editor.draft.add(control.id, control.maxPoints)
        editor.observe(snapshot(2), listOf(power.copy(maxPoints = 1)))
        assertEquals(StatsManualEditSession.Notice.CONFLICT, editor.notice)
        assertFalse(editor.canSubmit)
        assertEquals(0, editor.draft.spent)
        assertTrue(editor.resettable)
        editor.observe(snapshot(3), defs)
        assertEquals(mapOf(power.id to 1, control.id to 1), editor.draft.deltas(), "held intent must not be pruned")
    }

    @Test fun `only matching rejection rebases the submitted intent and stays visible`() {
        val editor = StatsManualEditSession(snapshot(1), defs)
        editor.draft.add(power.id, power.maxPoints)
        val request = editor.begin(UUID.randomUUID())!!
        editor.observe(snapshot(2, unspent = 4, points = 2), defs)
        assertNull(editor.accept(ManualAllocationReceipt(UUID.randomUUID(), true)))
        assertTrue(editor.waiting)
        assertEquals(false, editor.accept(ManualAllocationReceipt(request.requestId, false)))
        assertEquals(StatsManualEditSession.Notice.REJECTED, editor.notice)
        assertEquals(3, editor.draft.points(power.id))
        val retry = editor.begin(UUID.randomUUID())!!
        assertEquals(true, editor.accept(ManualAllocationReceipt(retry.requestId, true)))
        assertEquals(0, editor.draft.spent)
    }

    @Test fun `timeout does not automatically retry and a new life discards prior intent`() {
        val editor = StatsManualEditSession(snapshot(1), defs)
        editor.draft.add(power.id, power.maxPoints)
        val request = editor.begin(UUID.randomUUID())!!
        editor.timeout()
        editor.observe(snapshot(2, points = 2), defs)
        assertEquals(StatsManualEditSession.Notice.UNCONFIRMED, editor.notice)
        assertFalse(editor.canSubmit)
        assertNull(editor.accept(ManualAllocationReceipt(request.requestId, true)))
        editor.observe(snapshot(1).copy(manualBasis = ManualAllocationStamp(UUID.randomUUID(), 1)), defs)
        assertEquals(StatsManualEditSession.Notice.NEW_LIFE, editor.notice)
        assertEquals(0, editor.draft.spent)
        assertTrue(editor.editable)
    }
}
