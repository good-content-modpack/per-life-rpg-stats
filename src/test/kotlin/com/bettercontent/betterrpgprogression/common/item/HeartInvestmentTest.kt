package com.bettercontent.betterrpgprogression.common.item

import net.minecraft.nbt.CompoundTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HeartInvestmentTest {
    @Test
    fun `investment survives heart item save and reload tag`() {
        val saved = CompoundTag()
        HeartInvestment.write(saved, 37)

        assertEquals(37, HeartInvestment.read(saved))
    }

    @Test
    fun `corrupt negative investment cannot create LP`() {
        val saved = CompoundTag()
        saved.putLong(HeartInvestment.FRAGMENTS_TAG, -7)

        assertEquals(0, HeartInvestment.read(saved))
    }

    @Test
    fun `one-fragment insertion rejects only representational overflow`() {
        assertEquals(4, HeartInvestment.add(3, 1))
        assertEquals(1, HeartInvestment.add(-4, 1))
        assertNull(HeartInvestment.add(Long.MAX_VALUE, 1))
        assertNull(HeartInvestment.add(Long.MAX_VALUE - 2, 3))
    }
}
