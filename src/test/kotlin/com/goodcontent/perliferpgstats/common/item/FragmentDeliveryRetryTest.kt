package com.goodcontent.perliferpgstats.common.item

import net.minecraft.nbt.CompoundTag
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.math.BigInteger
import java.util.UUID

class FragmentDeliveryRetryTest {
    @Test fun `full inventory probes once then retains the entire entitlement until retry`() {
        val ledger = CompoundTag()
        val entitlement = HeartFragmentEntitlements.Entitlement(UUID.randomUUID(), BigInteger.valueOf(75))
        assertTrue(HeartFragmentEntitlements.enqueue(ledger, entitlement))
        val actor = Any()
        val retry = FragmentDeliveryRetry<Any>()
        var attempts = 0
        for (tick in 0..21) {
            if (!retry.mayAttempt(actor, tick)) continue
            HeartFragmentEntitlements.deliverPending(ledger, 64) { offered ->
                attempts++
                if (tick == 0) { retry.noCapacity(actor, tick); 0 } else offered
            }
            if (tick == 0) assertEquals(entitlement.fragments, HeartFragmentEntitlements.nextPending(ledger)?.fragments)
        }
        assertEquals(3, attempts, "only the initial failure and two consecutive productive ticks")
        assertNull(HeartFragmentEntitlements.nextPending(ledger))
    }

    @Test fun `retry remains bounded through tick wrap and never follows a different player`() {
        val retry = FragmentDeliveryRetry<Any>(3)
        val actor = Any()
        retry.noCapacity(actor, Int.MAX_VALUE)
        assertFalse(retry.mayAttempt(actor, Int.MIN_VALUE))
        assertTrue(retry.mayAttempt(Any(), Int.MIN_VALUE))
        assertTrue(retry.mayAttempt(actor, Int.MIN_VALUE + 2))
        retry.noCapacity(actor, 5)
        retry.forget(actor)
        assertTrue(retry.mayAttempt(actor, 6))
    }
}
