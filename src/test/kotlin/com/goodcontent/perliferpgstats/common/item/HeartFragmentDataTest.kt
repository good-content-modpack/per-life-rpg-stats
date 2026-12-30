package com.goodcontent.perliferpgstats.common.item

import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class HeartFragmentDataTest {
    @Test fun `legacy preview only admits actual level carriers`() {
        com.goodcontent.perliferpgstats.TestMinecraftBootstrap.bootstrap()
        val untagged = net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK)
        kotlin.test.assertNull(StillBeatingHeartData.legacyLevel(untagged))
        untagged.orCreateTag.put(StillBeatingHeartData.DATA_TAG, net.minecraft.nbt.CompoundTag().apply { putInt("level", 0) })
        kotlin.test.assertNull(StillBeatingHeartData.legacyLevel(untagged))
        val tagged = StillBeatingHeartData.createForLevel(20, net.minecraft.world.item.Items.STICK)
        assertEquals(20, StillBeatingHeartData.legacyLevel(tagged))
    }

    @Test fun `legacy value cache uses exact level and effective scale with bounded retention`() {
        val a = HeartFragmentData.legacyRedemption(261, 2)
        kotlin.test.assertSame(a, HeartFragmentData.legacyRedemption(261, 2))
        kotlin.test.assertNotEquals(a, HeartFragmentData.legacyRedemption(261, 4))
        repeat(80) { HeartFragmentData.legacyRedemption(261 + it, 4) }
        assertTrue(HeartFragmentData.legacyCacheSize() <= 32)
        assertEquals(a, HeartFragmentData.legacyRedemption(261, 2))
    }
    @Test fun `legacy heart redemption is zero at zero and strictly increases for reachable positive levels`() {
        assertEquals(BigInteger.ZERO, HeartFragmentData.legacyRedemption(0))
        val values = (1..30).map { HeartFragmentData.legacyRedemption(it).longValueExact() }
        values.zipWithNext().forEach { (lower, higher) -> assertTrue(higher > lower) }
        assertEquals(listOf(1L, 2L, 3L, 4L, 6L), values.take(5))
        assertEquals(124, HeartFragmentData.legacyRedemption(20).longValueExact())
        assertEquals(BigInteger("147573952589676412924"), HeartFragmentData.legacyRedemption(260))
        assertEquals(62, HeartFragmentData.legacyRedemption(20, 2).longValueExact())
        assertEquals(721, HeartFragmentData.legacyRedemption(30).longValueExact())
    }

    @Test fun `new curve floors at the exact threshold and rewards a developed life over level one farming`() {
        val values = (0..100).map(HeartFragmentData::fragmentsForLevel)
        assertEquals(listOf(0L, 0L, 0L, 0L, 1L, 1L), values.take(6))
        values.zipWithNext().forEach { (lower, higher) -> assertTrue(higher >= lower) }
        assertEquals(12L, values[20])
        assertEquals(6L, HeartFragmentData.fragmentsForLevel(20, 2))
        assertEquals(28L, values[30])
        assertTrue(values[30] > (1395 / 7) * values[1])
        assertEquals(BigInteger("147573952589676412924"), HeartFragmentData.fragmentsForLevelBig(650))
    }

    @Test fun `overflow is explicit instead of a silent fragment clamp`() {
        assertFailsWith<IllegalArgumentException> { HeartFragmentData.fragmentsForLevelBig(Int.MAX_VALUE) }
    }

    @Test fun `installed fragment output is linear`() {
        val ticks = 1L..2500L
        assertEquals((10L..2500L step 10).toList(), ticks.filter { HeartFragmentData.lpAtTick(4, it) == 4L })
        for (fragments in listOf(0L, 4L, 5L, 32L)) {
            assertEquals(fragments * 250, ticks.sumOf { HeartFragmentData.lpAtTick(fragments, it) })
        }
        assertFailsWith<IllegalArgumentException> { HeartFragmentData.lpAtTick(-1, 10) }
    }

    @Test fun `legacy developed hearts outperform equal XP shallow hearts including earlier LP`() {
        // Accounting model from blood-economics.md: earn XP evenly over one hour, with
        // shallow deaths evenly spaced throughout it; compare LP available through the
        // end of the following hour. This captures the extra production time from earlier
        // shallow payouts. Each reward remains installed for the rest of that two-hour window.
        val ticksPerHour = 20L * 60 * 60

        fun lpInWindow(levels: List<Int>): Long {
            val shallowDeathInterval = ticksPerHour / levels.size
            return levels.mapIndexed { index, level ->
                val fragments = HeartFragmentData.legacyRedemption(level).longValueExact()
                val ticksAvailable = ticksPerHour + (ticksPerHour - (index + 1) * shallowDeathInterval)
                (1L..ticksAvailable).sumOf { HeartFragmentData.lpAtTick(fragments, it) }
            }.sum()
        }

        // Vanilla cumulative XP: L20 = 550 = 10 * L5. L30 = 1395;
        // 25 * L5 spends 1375 XP, leaving 20 XP unused.
        val developedL20 = lpInWindow(listOf(20))
        val repeatedL5ForL20Xp = lpInWindow(List(10) { 5 })
        assertEquals(892_800L, developedL20)
        assertEquals(626_400L, repeatedL5ForL20Xp)
        assertTrue(developedL20 > repeatedL5ForL20Xp)

        val developedL30 = lpInWindow(listOf(30))
        val repeatedL5ForL30Xp = lpInWindow(List(25) { 5 })
        assertEquals(5_191_200L, developedL30)
        assertEquals(1_598_400L, repeatedL5ForL30Xp)
        assertTrue(developedL30 > repeatedL5ForL30Xp)
    }
}
