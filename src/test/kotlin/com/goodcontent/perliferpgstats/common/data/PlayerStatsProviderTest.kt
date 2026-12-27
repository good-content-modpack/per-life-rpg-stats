package com.goodcontent.perliferpgstats.common.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class PlayerStatsProviderTest {
    @Test fun invalidationRevokesOldHandlesAndARevivedOwnerCanReadTheSameLedger() {
        val provider = PlayerStatsProvider()
        // Test the production handle lifecycle without Forge's CapabilityToken transformer.
        val original = provider.statsHandle()
        val ledger = original.orElseThrow { AssertionError("missing stats capability") }
        ledger.unspentPoints = 8
        var invalidated = 0
        original.addListener { invalidated++ }
        provider.invalidate()
        assertEquals(1, invalidated)
        assertFalse(original.isPresent)

        // Forge gates all accesses during invalidation and explicitly revives the old
        // dispatcher for the duration of the clone copy. This is its next lookup.
        val revived = provider.statsHandle()
        assertNotSame(original, revived)
        assertSame(ledger, revived.orElseThrow { AssertionError("missing revived ledger") })
        assertEquals(8, provider.serializeNBT().getInt("unspentPoints"))
        assertFalse(original.isPresent)
        provider.invalidate()
        assertFalse(revived.isPresent)
    }
}
