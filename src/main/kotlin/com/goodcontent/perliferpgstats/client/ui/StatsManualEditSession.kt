package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.client.cache.ClientStatDef
import com.goodcontent.perliferpgstats.client.cache.ClientStatsSnapshot
import com.goodcontent.perliferpgstats.common.network.packets.C2SApplyStats
import com.goodcontent.perliferpgstats.common.network.packets.ManualAllocationReceipt
import java.util.UUID

/** Keeps unsent intent as deltas, and never substitutes a new Life or retries an uncertain commit. */
internal class StatsManualEditSession(initial: ClientStatsSnapshot, definitions: List<ClientStatDef>) {
    enum class Notice { UPDATED, CONFLICT, WAITING, REJECTED, UNCONFIRMED, NEW_LIFE }
    private data class Pending(val id: UUID, val deltas: Map<String, Int>)
    var snapshot = initial
        private set
    var definitions = definitions
        private set
    var draft = freshDraft()
        private set
    var notice: Notice? = null
        private set
    private var heldDeltas: Map<String, Int> = emptyMap()
    private var pending: Pending? = null
    val waiting: Boolean get() = pending != null
    val editable: Boolean get() = !waiting && heldDeltas.isEmpty()
    val resettable: Boolean get() = !waiting && (draft.spent > 0 || heldDeltas.isNotEmpty())
    val canSubmit: Boolean get() = editable && snapshot.manualBasis != null && draft.spent > 0

    fun observe(latest: ClientStatsSnapshot, defs: List<ClientStatDef>) {
        val oldSnapshot = snapshot
        val definitionsChanged = definitions != defs
        val changesDraft = definitionsChanged || oldSnapshot.unspent != latest.unspent ||
            oldSnapshot.allocations != latest.allocations || oldSnapshot.manualBasis != latest.manualBasis
        if (!changesDraft) { snapshot = latest; return }
        val newLife = oldSnapshot.manualBasis != null && oldSnapshot.manualBasis.epoch != latest.manualBasis?.epoch
        val deltas = pending?.deltas ?: heldDeltas.ifEmpty { draft.deltas() }
        snapshot = latest
        definitions = defs
        draft = freshDraft()
        if (newLife) {
            pending = null
            heldDeltas = emptyMap()
            notice = Notice.NEW_LIFE
        } else if (waiting || notice == Notice.UNCONFIRMED) {
            // Do not reinterpret or resubmit an intent already sent to the server.
        } else if (deltas.isNotEmpty()) {
            rebase(deltas, Notice.UPDATED)
        }
    }

    fun begin(requestId: UUID): C2SApplyStats? {
        if (!canSubmit) return null
        val basis = snapshot.manualBasis ?: return null
        pending = Pending(requestId, draft.deltas())
        notice = Notice.WAITING
        return C2SApplyStats(draft.allocations.toMap(), basis, requestId)
    }

    fun accept(receipt: ManualAllocationReceipt?): Boolean? {
        val submitted = pending ?: return null
        if (receipt == null || receipt.requestId != submitted.id) return null
        pending = null
        draft = freshDraft()
        if (receipt.accepted) notice = null else rebase(submitted.deltas, Notice.REJECTED)
        return receipt.accepted
    }

    fun timeout() {
        val submitted = pending ?: return
        pending = null
        heldDeltas = submitted.deltas
        draft = freshDraft()
        notice = Notice.UNCONFIRMED
    }

    fun reset() {
        if (waiting) return
        heldDeltas = emptyMap()
        draft = freshDraft()
        notice = null
    }

    private fun freshDraft() = StatsAllocationDraft(snapshot, definitions.mapTo(mutableSetOf()) { it.id })

    private fun rebase(deltas: Map<String, Int>, success: Notice) {
        if (draft.restoreDeltas(deltas, definitions.associate { it.id to it.maxPoints })) {
            heldDeltas = emptyMap()
            notice = success
        } else {
            heldDeltas = deltas
            notice = Notice.CONFLICT
        }
    }
}
