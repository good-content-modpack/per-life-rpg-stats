package com.goodcontent.perliferpgstats.common.item

import com.goodcontent.perliferpgstats.common.data.PlayerStats
import net.minecraft.nbt.CompoundTag
import java.util.UUID
import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HeartFragmentEntitlementsTest {
    @Test
    fun `spending then reconnecting preserves peak once while next life counts only its own gains`() {
        val saved = PlayerStats().apply { lifePeakLevel = 30 }.serializeNBT()
        val stats = PlayerStats().apply { deserializeNBT(saved) }
        val data = CompoundTag()
        HeartFragmentEntitlements.captureFinalDeath(data, 10, recordedPeak = stats.lifePeakLevel)
        HeartFragmentEntitlements.discardCapturedDeath(data) // revived, not a final death
        assertEquals(null, HeartFragmentEntitlements.finalizeCapturedDeath(data))
        HeartFragmentEntitlements.captureFinalDeath(data, 10, recordedPeak = stats.lifePeakLevel)
        val cloned = CompoundTag()
        HeartFragmentEntitlements.copyPlayerData(data, cloned)
        assertEquals(28.toBigInteger(), HeartFragmentEntitlements.finalizeCapturedDeath(cloned)!!.fragments)
        assertEquals(null, HeartFragmentEntitlements.finalizeCapturedDeath(cloned))
        val next = PlayerStats().apply { copyForRespawnFrom(stats, true, 0) }
        HeartFragmentEntitlements.captureFinalDeath(cloned, 10, recordedPeak = next.lifePeakLevel)
        assertEquals(4.toBigInteger(), HeartFragmentEntitlements.finalizeCapturedDeath(cloned)!!.fragments)
    }

    @Test
    fun `configured scale determines payout and a failed read produces no replacement reward`() {
        val available = CompoundTag()
        HeartFragmentEntitlements.captureFinalDeath(available, 10)
        assertEquals(BigInteger.valueOf(37), HeartFragmentEntitlements.finalizeCapturedDeath(available) { 37 }!!.fragments)
        val unavailable = CompoundTag()
        HeartFragmentEntitlements.captureFinalDeath(unavailable, 10)
        assertEquals(null, HeartFragmentEntitlements.finalizeCapturedDeath(unavailable) { error("config unavailable") })
        val reopened = unavailable.copy()
        assertEquals(listOf(10), HeartFragmentEntitlements.unresolvedLevels(reopened))
        assertEquals(emptyList(), HeartFragmentEntitlements.pending(reopened))
    }

    @Test
    fun `final death capture has one UUID entitlement across retry and reload`() {
        val playerData = CompoundTag()
        val id = UUID.randomUUID()
        HeartFragmentEntitlements.captureFinalDeath(playerData, 50, id)

        val entitlement = HeartFragmentEntitlements.finalizeCapturedDeath(playerData)!!
        assertEquals(id, entitlement.id)
        assertEquals(BigInteger.valueOf(124), entitlement.fragments)
        assertTrue(HeartFragmentEntitlements.enqueue(playerData, entitlement))
        assertFalse(HeartFragmentEntitlements.enqueue(playerData, entitlement))
        assertEquals(listOf(entitlement.copy(sequence = 1)), HeartFragmentEntitlements.pending(playerData.copy()))
    }

    @Test
    fun `confirmed deaths use the rounded down ten level curve with no minimum`() {
        for ((level, expected) in mapOf(0 to 0, 1 to 0, 2 to 0, 3 to 0, 4 to 1, 5 to 1, 8 to 2,
            10 to 4, 15 to 7, 20 to 12, 25 to 18, 30 to 28, 40 to 60, 60 to 252, 100 to 4092)) {
            val data = CompoundTag()
            HeartFragmentEntitlements.captureFinalDeath(data, level, UUID.randomUUID())
            val reward = HeartFragmentEntitlements.finalizeCapturedDeath(data)
            assertEquals(expected.takeIf { it > 0 }?.toBigInteger(), reward?.fragments, "level $level")
            assertEquals(null, HeartFragmentEntitlements.finalizeCapturedDeath(data))
        }
        assertEquals(BigInteger.valueOf(6), HeartFragmentData.fragmentsForLevelBig(20, 2))
    }

    @Test
    fun `partial inventory delivery retains only the undistributed amount`() {
        val playerData = CompoundTag()
        val entitlement = HeartFragmentEntitlements.Entitlement(UUID.randomUUID(), BigInteger.valueOf(80))
        assertTrue(HeartFragmentEntitlements.enqueue(playerData, entitlement))

        assertTrue(HeartFragmentEntitlements.recordDelivery(playerData, entitlement.id, BigInteger.valueOf(64)))
        assertEquals(listOf(entitlement.copy(fragments = BigInteger.valueOf(16), sequence = 1)), HeartFragmentEntitlements.pending(playerData.copy()))
        assertTrue(HeartFragmentEntitlements.recordDelivery(playerData, entitlement.id, BigInteger.valueOf(16)))
        assertEquals(emptyList(), HeartFragmentEntitlements.pending(playerData))
        assertEquals(1, playerData.getLong("per_life_rpg_stats_completed_heart_entitlement_through"))
        assertFalse(playerData.contains("per_life_rpg_stats_completed_heart_fragment_entitlements"))
    }

    @Test
    fun `malformed ordered head is preserved and cannot freeze following legitimate rewards`() {
        val data = CompoundTag()
        val first = HeartFragmentEntitlements.Entitlement(UUID.randomUUID(), BigInteger.valueOf(4))
        val second = HeartFragmentEntitlements.Entitlement(UUID.randomUUID(), BigInteger.valueOf(17))
        assertTrue(HeartFragmentEntitlements.enqueue(data, first))
        assertTrue(HeartFragmentEntitlements.enqueue(data, second))
        val malformed = data.getList("per_life_rpg_stats_pending_heart_fragment_entitlements", 10).getCompound(0)
        malformed.putString("count", "unreadable")
        val originalRow = malformed.copy()

        assertEquals(null, HeartFragmentEntitlements.nextPending(data))
        val reopened = data.copy()
        assertEquals(originalRow, reopened.getList(HeartFragmentEntitlements.QUARANTINED_PENDING_TAG, 10).getCompound(0))
        val offered = HeartFragmentEntitlements.nextPending(reopened)!!
        assertEquals(second.copy(sequence = 2), offered)
        assertTrue(HeartFragmentEntitlements.recordDelivery(reopened, offered.id, offered.fragments))
        assertEquals(null, HeartFragmentEntitlements.nextPending(reopened))
        assertEquals(originalRow, reopened.getList(HeartFragmentEntitlements.QUARANTINED_PENDING_TAG, 10).getCompound(0))
    }

    @Test
    fun `unknown queue type or sequence gap cannot cause payout or replace saved bytes`() {
        val data = CompoundTag()
        val key = "per_life_rpg_stats_pending_heart_fragment_entitlements"
        val item = HeartFragmentEntitlements.Entitlement(UUID.randomUUID(), BigInteger.ONE)
        data.putString(key, "future queue format")
        assertEquals(null, HeartFragmentEntitlements.nextPending(data))
        assertFalse(HeartFragmentEntitlements.enqueue(data, item))
        assertEquals("future queue format", data.getString(key))
        data.remove(key)
        assertTrue(HeartFragmentEntitlements.enqueue(data, item))
        data.getList(key, 10).getCompound(0).putLong("sequence", 7L)
        val before = data.copy()
        assertEquals(null, HeartFragmentEntitlements.nextPending(data))
        assertEquals(before, data)
    }

    @Test
    fun `mixed legacy migration is idempotent and preserves original failed row identity`() {
        val data = CompoundTag()
        val bad = CompoundTag().apply { putString("opaque", "unreadable but valuable") }
        val oversized = CompoundTag().apply { putInt("level", Int.MAX_VALUE) }
        val good = CompoundTag().apply { putInt("level", 20) }
        val legacy = net.minecraft.nbt.ListTag().apply { add(bad); add(good); add(oversized) }
        val key = HeartFragmentEntitlements.LEGACY_PENDING_HEARTS_TAG
        data.put(key, legacy.copy())
        val decode: (CompoundTag) -> Int? = { if (it.contains("level")) it.getInt("level") else null }

        assertEquals(1, HeartFragmentEntitlements.migrateLegacyPending(data, 4, decode))
        assertFalse(data.contains(key))
        val reopened = data.copy()
        assertEquals(0, HeartFragmentEntitlements.migrateLegacyPending(reopened, 4, decode))
        assertEquals(BigInteger.valueOf(124), HeartFragmentEntitlements.pending(reopened).single().fragments)
        val recovery = reopened.getList(HeartFragmentEntitlements.LEGACY_RECOVERY_TAG, 10)
        assertEquals(listOf(0, 2), recovery.map { (it as CompoundTag).getInt("source_index") })
        assertEquals(listOf(bad, oversized), recovery.map { (it as CompoundTag).getCompound("source") })
        assertEquals(data, reopened)
    }

    @Test
    fun `clone retains partial balance and completed watermark without sharing lists`() {
        val original = CompoundTag().apply { putString("foreign", "original") }
        val first = HeartFragmentEntitlements.Entitlement(UUID.randomUUID(), BigInteger.ONE)
        val second = HeartFragmentEntitlements.Entitlement(UUID.randomUUID(), BigInteger.valueOf(20))
        assertTrue(HeartFragmentEntitlements.enqueue(original, first))
        assertTrue(HeartFragmentEntitlements.enqueue(original, second))
        assertEquals(1, HeartFragmentEntitlements.deliverPending(original, 64) { it })
        assertEquals(3, HeartFragmentEntitlements.deliverPending(original, 64) { minOf(it, 3) })
        val replacement = CompoundTag().apply { putString("foreign", "replacement") }
        HeartFragmentEntitlements.copyPlayerData(original, replacement)
        assertEquals(second.copy(fragments = BigInteger.valueOf(17), sequence = 2), HeartFragmentEntitlements.nextPending(replacement))
        assertEquals(1L, replacement.getLong("per_life_rpg_stats_completed_heart_entitlement_through"))
        assertEquals(17, HeartFragmentEntitlements.deliverPending(replacement, 64) { it })
        assertEquals(BigInteger.valueOf(17), HeartFragmentEntitlements.nextPending(original)?.fragments)
        assertEquals("replacement", replacement.getString("foreign"))
    }

    @Test
    fun `delivery does not call inventory on missing or invalid sequence authority`() {
        val data = CompoundTag()
        val first = HeartFragmentEntitlements.Entitlement(UUID.randomUUID(), BigInteger.ONE)
        val second = HeartFragmentEntitlements.Entitlement(UUID.randomUUID(), BigInteger.valueOf(5))
        assertTrue(HeartFragmentEntitlements.enqueue(data, first))
        assertTrue(HeartFragmentEntitlements.enqueue(data, second))
        assertEquals(1, HeartFragmentEntitlements.deliverPending(data, 64) { it })
        val watermark = "per_life_rpg_stats_completed_heart_entitlement_through"
        data.remove(watermark)
        val missing = data.copy()
        assertEquals(0, HeartFragmentEntitlements.deliverPending(data, 64) { error("inventory not authorized") })
        assertEquals(missing, data)
        data.putString(watermark, "invalid")
        val corrupt = data.copy()
        assertEquals(0, HeartFragmentEntitlements.deliverPending(data, 64) { error("inventory not authorized") })
        assertFalse(HeartFragmentEntitlements.recordDelivery(data, second.id, BigInteger.ONE))
        assertEquals(corrupt, data)
    }


    @Test
    fun `old pending UUID rows compact to ordered watermark schema`() {
        val data = CompoundTag()
        val oldRow = CompoundTag()
        oldRow.putString("id", UUID.randomUUID().toString())
        oldRow.putLong("count", 7)
        net.minecraft.nbt.ListTag().also { rows ->
            rows.add(oldRow)
            data.put("per_life_rpg_stats_pending_heart_fragment_entitlements", rows)
        }
        data.put("per_life_rpg_stats_completed_heart_fragment_entitlements", net.minecraft.nbt.ListTag())

        assertEquals(1, HeartFragmentEntitlements.nextPending(data)!!.sequence)
        assertFalse(data.contains("per_life_rpg_stats_completed_heart_fragment_entitlements"))
    }

    @Test
    fun `cancelled death capture mutates no entitlement state`() {
        val data = CompoundTag()
        HeartFragmentEntitlements.captureFinalDeath(data, 20, UUID.randomUUID())
        HeartFragmentEntitlements.discardCapturedDeath(data)

        assertEquals(emptyList(), HeartFragmentEntitlements.pending(data))
        assertEquals(null, HeartFragmentEntitlements.finalizeCapturedDeath(data))
    }

    @Test
    fun `unrepresentable high level is durably unresolved instead of throwing in death handling`() {
        val data = CompoundTag()
        HeartFragmentEntitlements.captureFinalDeath(data, 650, UUID.randomUUID())

        val entitlement = HeartFragmentEntitlements.finalizeCapturedDeath(data)!!
        assertEquals(BigInteger("147573952589676412924"), entitlement.fragments)
        assertTrue(HeartFragmentEntitlements.enqueue(data, entitlement))
        assertTrue(HeartFragmentEntitlements.recordDelivery(data, entitlement.id, BigInteger.valueOf(64)))
        assertEquals(BigInteger("147573952589676412860"), HeartFragmentEntitlements.nextPending(data)!!.fragments)
    }

}
