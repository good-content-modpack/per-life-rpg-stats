package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.common.network.packets.AutoPlanReceipt
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutoPlanEditSessionTest {
    @Test fun `only the matching receipt unlocks the editor and refusal requires an explicit latest basis`() {
        val edit = AutoPlanEditSession(4)
        val first = UUID.randomUUID()
        assertEquals(4L, edit.begin(first, 4))
        assertTrue(edit.waiting)
        assertNull(edit.accept(AutoPlanReceipt(UUID.randomUUID(), true)))
        assertNull(edit.begin(UUID.randomUUID(), 5))
        assertFalse(edit.accept(AutoPlanReceipt(first, false))!!)
        assertTrue(edit.needsReview)
        assertNull(edit.begin(UUID.randomUUID(), 5))
        edit.useLatestBasis(5)
        val retry = UUID.randomUUID()
        assertEquals(5L, edit.begin(retry, 5))
        assertTrue(edit.accept(AutoPlanReceipt(retry, true))!!)
        assertFalse(edit.waiting)
    }

    @Test fun `timeout or a changed snapshot never implicitly rebases a draft`() {
        val edit = AutoPlanEditSession(1)
        assertNull(edit.begin(UUID.randomUUID(), 2))
        edit.useLatestBasis(2)
        val request = UUID.randomUUID()
        assertEquals(2L, edit.begin(request, 2))
        edit.timeout()
        assertNull(edit.accept(AutoPlanReceipt(request, true)))
        assertTrue(edit.needsReview)
        assertNull(edit.begin(UUID.randomUUID(), 3))
    }
}
