package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.common.network.packets.AutoPlanReceipt
import java.util.UUID

/** Keeps an edit open until the server acknowledges this exact submission. */
internal class AutoPlanEditSession(initialRevision: Long) {
    private var revision = initialRevision
    private var pending: UUID? = null
    val waiting: Boolean get() = pending != null
    var needsReview: Boolean = false
        private set

    fun begin(request: UUID, observedRevision: Long): Long? {
        if (waiting || needsReview) return null
        if (revision != observedRevision) {
            needsReview = true
            return null
        }
        pending = request
        return revision
    }

    fun accept(receipt: AutoPlanReceipt?): Boolean? {
        if (receipt == null || receipt.requestId != pending) return null
        pending = null
        needsReview = !receipt.accepted
        return receipt.accepted
    }

    fun timeout() {
        if (waiting) {
            pending = null
            needsReview = true
        }
    }

    fun useLatestBasis(observedRevision: Long) {
        if (!waiting && needsReview) {
            revision = observedRevision
            needsReview = false
        }
    }
}
