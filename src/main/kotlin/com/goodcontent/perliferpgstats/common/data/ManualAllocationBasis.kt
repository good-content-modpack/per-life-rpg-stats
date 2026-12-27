package com.goodcontent.perliferpgstats.common.data

import java.util.UUID

/** Not a credential: a transient comparison basis for the current player instance's ledger. */
data class ManualAllocationStamp(val epoch: UUID, val revision: Long)

internal class ManualAllocationBasis {
    private var epoch = UUID.randomUUID()
    private var revision = 0L
    private var previousDefinitions: Any? = null
    private var previousBudget = -1
    private var previousAllocations: Map<String, Int> = emptyMap()

    fun observe(unspent: Int, allocations: Map<String, Int>, definitions: Any): ManualAllocationStamp {
        if (previousDefinitions !== definitions || previousBudget != unspent || previousAllocations != allocations) {
            if (revision == Long.MAX_VALUE) invalidate()
            revision++
            previousDefinitions = definitions
            previousBudget = unspent
            previousAllocations = allocations.toMap()
        }
        return ManualAllocationStamp(epoch, revision)
    }

    fun invalidate() {
        epoch = UUID.randomUUID()
        revision = 0
        previousDefinitions = null
        previousAllocations = emptyMap()
        previousBudget = -1
    }
}
