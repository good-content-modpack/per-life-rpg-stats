package com.goodcontent.perliferpgstats.common.item

import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import java.nio.charset.StandardCharsets
import java.math.BigInteger
import java.util.UUID

/**
 * Durable final-death rewards. Pending rows live with the inventory in playerdata, so normal
 * player saves commit fragment insertion and row mutation together. Completed history compacts
 * to one monotonic watermark; delivery always processes the oldest pending row first.
 */
object HeartFragmentEntitlements {
    private const val CAPTURE_TAG = "per_life_rpg_stats_captured_heart_entitlement"
    private const val UNRESOLVED_TAG = "per_life_rpg_stats_unresolved_heart_entitlement"
    private const val PENDING_TAG = "per_life_rpg_stats_pending_heart_fragment_entitlements"
    internal const val QUARANTINED_PENDING_TAG = "per_life_rpg_stats_quarantined_heart_fragment_entitlements"
    internal const val NORMALIZED_PENDING_TAG = "per_life_rpg_stats_pending_entitlements_sequenced"
    private const val NEXT_SEQUENCE_TAG = "per_life_rpg_stats_next_heart_entitlement_sequence"
    private const val COMPLETED_THROUGH_TAG = "per_life_rpg_stats_completed_heart_entitlement_through"
    private const val ID_TAG = "id"
    private const val COUNT_TAG = "count"
    private const val SEQUENCE_TAG = "sequence"
    private const val LEVEL_TAG = "level"
    private const val LEGACY_PREFIX = "legacy-personalized-heart-v1:"
    internal const val LEGACY_PENDING_HEARTS_TAG = "per_life_rpg_stats_pending_hearts"
    internal const val LEGACY_RECOVERY_TAG = "per_life_rpg_stats_unresolved_legacy_hearts"
    private const val LEGACY_COMPLETED_TAG = "per_life_rpg_stats_completed_heart_fragment_entitlements"
    private val ownedKeys = listOf(CAPTURE_TAG, UNRESOLVED_TAG, PENDING_TAG, QUARANTINED_PENDING_TAG,
        NORMALIZED_PENDING_TAG, NEXT_SEQUENCE_TAG, COMPLETED_THROUGH_TAG, LEGACY_PENDING_HEARTS_TAG,
        LEGACY_RECOVERY_TAG, LEGACY_COMPLETED_TAG)

    internal fun copyPlayerData(from: CompoundTag, to: CompoundTag) {
        ownedKeys.forEach { key -> from.get(key)?.let { to.put(key, it.copy()) } }
    }

    data class Entitlement(val id: UUID, val fragments: BigInteger, val sequence: Long = 0)

    fun captureFinalDeath(data: CompoundTag, heldLevel: Int, id: UUID = UUID.randomUUID(), recordedPeak: Int = 0) {
        val capture = CompoundTag()
        capture.putString(ID_TAG, id.toString())
        // A gain between the last PointAwarder tick and death still counts.
        capture.putInt(LEVEL_TAG, maxOf(0, heldLevel, recordedPeak))
        data.put(CAPTURE_TAG, capture)
    }

    fun discardCapturedDeath(data: CompoundTag) {
        data.remove(CAPTURE_TAG)
    }

    /** Called only after the low-priority death event confirms this life actually ended. */
    fun finalizeCapturedDeath(data: CompoundTag): Entitlement? =
        finalizeCapturedDeath(data, com.goodcontent.perliferpgstats.common.config.HeartFragmentConfig::entitlementScale)

    internal fun finalizeCapturedDeath(data: CompoundTag, scale: () -> Int): Entitlement? {
        if (!data.contains(CAPTURE_TAG, Tag.TAG_COMPOUND.toInt())) return null
        val capture = data.getCompound(CAPTURE_TAG)
        val id = capture.uuid(ID_TAG) ?: run {
            data.remove(CAPTURE_TAG)
            return null
        }
        val fragments = try {
            HeartFragmentData.fragmentsForLevelBig(capture.getInt(LEVEL_TAG), scale())
        } catch (_: Exception) {
            // An unavailable configured scale or an unrepresentable payout isn't zero.
            // Preserve the captured UUID and payout level for explicit recovery.
            val unresolved = if (data.contains(UNRESOLVED_TAG, Tag.TAG_LIST.toInt())) {
                data.getList(UNRESOLVED_TAG, Tag.TAG_COMPOUND.toInt())
            } else ListTag()
            unresolved.add(capture.copy())
            data.put(UNRESOLVED_TAG, unresolved)
            data.remove(CAPTURE_TAG)
            return null
        }
        data.remove(CAPTURE_TAG)
        return Entitlement(id, fragments).takeIf { it.fragments > BigInteger.ZERO }
    }

    /** An active UUID can only occupy one pending row. Completed history is a bounded sequence. */
    fun enqueue(data: CompoundTag, entitlement: Entitlement): Boolean {
        if (entitlement.fragments <= BigInteger.ZERO) return false
        val pending = normalizedPending(data) ?: return false
        if (pending.any { (it as CompoundTag).uuid(ID_TAG) == entitlement.id }) return false
        val next = data.getLong(NEXT_SEQUENCE_TAG)
        if (next !in 0 until Long.MAX_VALUE || next < data.getLong(COMPLETED_THROUGH_TAG) ||
            (!pending.isEmpty() && next != pending.getCompound(pending.size - 1).getLong(SEQUENCE_TAG))) return false
        val sequence = next + 1
        pending.add(row(entitlement.id, entitlement.fragments, sequence))
        data.put(PENDING_TAG, pending)
        data.putLong(NEXT_SEQUENCE_TAG, sequence)
        return true
    }

    /** Pending rows remain in creation order; only the oldest is eligible to deliver. */
    fun nextPending(data: CompoundTag): Entitlement? {
        val pending = normalizedPending(data) ?: return null
        if (pending.isEmpty()) return null
        val first = pending.getCompound(0)
        val provided = first.getLong(SEQUENCE_TAG)
        // A gap or duplicate sequence cannot prove what is still owed. In particular,
        // never let normal inventory delivery proceed before an unverifiable head.
        if (!isNextSequence(data, first)) return null
        first.toEntitlement()?.let { return it }
        val preserved = when (val existing = data.get(QUARANTINED_PENDING_TAG)) {
            null -> ListTag()
            is ListTag -> if (existing.isEmpty() || existing.elementType == Tag.TAG_COMPOUND) existing else return null
            else -> return null
        }
        // The sequence is proven not to overlap another delivery. Retire exactly
        // this malformed head from the active queue, retaining every byte of its row
        // for explicit recovery. The next tick can pay the following valid row.
        preserved.add(first.copy())
        data.put(QUARANTINED_PENDING_TAG, preserved)
        pending.removeAt(0)
        data.putLong(COMPLETED_THROUGH_TAG, provided)
        return null
    }

    fun pending(data: CompoundTag): List<Entitlement> = normalizedPending(data)?.mapNotNull { (it as CompoundTag).toEntitlement() }.orEmpty()

    /** Reserve a validated head before modifying the inventory; both changes save in one player record. */
    internal fun deliverPending(data: CompoundTag, maxStack: Int, insert: (Int) -> Int): Int {
        require(maxStack > 0)
        val head = nextPending(data) ?: return 0
        val pending = normalizedPending(data) ?: return 0
        // No provider/user callback runs between resolving the head and reserving its row.
        val row = pending.getCompound(0)
        val offered = head.fragments.min(BigInteger.valueOf(maxStack.toLong())).intValueExact()
        val inserted = insert(offered) // Synchronous inventory operation owned by the caller, not a ledger hook.
        require(inserted in 0..offered)
        if (inserted > 0) applyDelivery(data, pending, row, head, BigInteger.valueOf(inserted.toLong()))
        return inserted
    }

    /** Replaces the oldest row after a partial insert or advances the bounded receipt watermark. */
    fun recordDelivery(data: CompoundTag, id: UUID, delivered: BigInteger): Boolean {
        if (delivered <= BigInteger.ZERO) return false
        val pending = normalizedPending(data) ?: return false
        if (pending.isEmpty()) return false
        val row = pending.getCompound(0)
        val head = row.toEntitlement() ?: return false
        if (head.id != id || delivered > head.fragments || !isNextSequence(data, row)) return false
        applyDelivery(data, pending, row, head, delivered)
        return true
    }

    private fun isNextSequence(data: CompoundTag, row: CompoundTag): Boolean {
        val completed = data.getLong(COMPLETED_THROUGH_TAG)
        return row.contains(SEQUENCE_TAG, Tag.TAG_LONG.toInt()) && completed in 0 until Long.MAX_VALUE &&
            row.getLong(SEQUENCE_TAG) == completed + 1 && row.getLong(SEQUENCE_TAG) <= data.getLong(NEXT_SEQUENCE_TAG)
    }

    private fun applyDelivery(data: CompoundTag, pending: ListTag, row: CompoundTag, head: Entitlement, delivered: BigInteger) {
        if (delivered == head.fragments) {
            pending.removeAt(0)
            data.putLong(COMPLETED_THROUGH_TAG, head.sequence)
        } else {
            row.putString(COUNT_TAG, head.fragments.subtract(delivered).toString())
        }
        data.put(PENDING_TAG, pending)
    }

    /** Exposes durable source states for admin recovery when exact count exceeds the current carrier. */
    fun unresolvedLevels(data: CompoundTag): List<Int> =
        if (!data.contains(UNRESOLVED_TAG, Tag.TAG_LIST.toInt())) emptyList()
        else (0 until data.getList(UNRESOLVED_TAG, Tag.TAG_COMPOUND.toInt()).size)
            .map { index -> data.getList(UNRESOLVED_TAG, Tag.TAG_COMPOUND.toInt()).getCompound(index).getInt(LEVEL_TAG) }

    /** Convert good legacy rows independently; preserve raw failed rows and their original positions. */
    internal fun migrateLegacyPending(data: CompoundTag, scale: Int, decodeLevel: (CompoundTag) -> Int?): Int {
        val legacy = compoundList(data, LEGACY_PENDING_HEARTS_TAG) ?: return 0
        if (legacy.isEmpty()) return 0
        val staged = CompoundTag().also { copyPlayerData(data, it) }
        val recovery = compoundList(staged, LEGACY_RECOVERY_TAG) ?: return 0
        if (normalizedPending(staged) == null) return 0
        var migrated = 0
        legacy.forEachIndexed { sourceIndex, element ->
            val source = element as CompoundTag
            val id = UUID.nameUUIDFromBytes((LEGACY_PREFIX + sourceIndex + ':' + source).toByteArray(StandardCharsets.UTF_8))
            val amount = try {
                val level = decodeLevel(source.copy())
                level?.takeIf { it > 0 }?.let { HeartFragmentData.legacyRedemption(it, scale) }
            } catch (_: RuntimeException) { null }
            if (amount == null || amount <= BigInteger.ZERO) {
                recovery.add(CompoundTag().also {
                    it.putString(ID_TAG, id.toString()); it.putInt("source_index", sourceIndex); it.put("source", source.copy())
                })
            } else if (enqueue(staged, Entitlement(id, amount))) {
                migrated++
            } else if (pending(staged).none { it.id == id }) {
                // Unknown ledger state/capacity: do not remove any legacy sources or publish a partial migration.
                return 0
            }
        }
        if (!recovery.isEmpty()) staged.put(LEGACY_RECOVERY_TAG, recovery)
        copyPlayerData(staged, data)
        data.remove(LEGACY_PENDING_HEARTS_TAG)
        if (!staged.contains(LEGACY_COMPLETED_TAG)) data.remove(LEGACY_COMPLETED_TAG)
        return migrated
    }

    private fun compoundList(data: CompoundTag, key: String): ListTag? = when (val saved = data.get(key)) {
        null -> ListTag()
        is ListTag -> if (saved.isEmpty() || saved.elementType == Tag.TAG_COMPOUND) saved else null
        else -> null
    }

    /** Migrates the short-lived UUID receipt-list schema without treating old IDs as rewards. */
    private fun normalizedPending(data: CompoundTag): ListTag? {
        for (key in listOf(NEXT_SEQUENCE_TAG, COMPLETED_THROUGH_TAG)) {
            if (data.contains(key) && (!data.contains(key, Tag.TAG_LONG.toInt()) || data.getLong(key) < 0)) return null
        }
        val pending = compoundList(data, PENDING_TAG) ?: return null
        if (data.getBoolean(NORMALIZED_PENDING_TAG)) return pending
        var sequence = maxOf(data.getLong(NEXT_SEQUENCE_TAG), data.getLong(COMPLETED_THROUGH_TAG))
        val migrated = pending.copy()
        for (index in 0 until migrated.size) {
            val row = migrated.getCompound(index)
            if (row.contains(SEQUENCE_TAG)) {
                if (!row.contains(SEQUENCE_TAG, Tag.TAG_LONG.toInt()) || row.getLong(SEQUENCE_TAG) <= 0) return null
                sequence = maxOf(sequence, row.getLong(SEQUENCE_TAG))
                continue
            }
            if (sequence == Long.MAX_VALUE) return null
            row.putLong(SEQUENCE_TAG, ++sequence)
        }
        if (!migrated.isEmpty()) data.put(PENDING_TAG, migrated)
        if (sequence != data.getLong(NEXT_SEQUENCE_TAG)) data.putLong(NEXT_SEQUENCE_TAG, sequence)
        // Prior source revisions retained an ever-growing UUID completion list. Its values are
        // already materialized inventory delivery, so discard only the obsolete receipt cache.
        data.remove(LEGACY_COMPLETED_TAG)
        data.putBoolean(NORMALIZED_PENDING_TAG, true)
        return migrated
    }

    private fun row(id: UUID, count: BigInteger, sequence: Long): CompoundTag = CompoundTag().also {
        it.putString(ID_TAG, id.toString())
        it.putString(COUNT_TAG, count.max(BigInteger.ZERO).toString())
        it.putLong(SEQUENCE_TAG, sequence)
    }

    private fun CompoundTag.toEntitlement(): Entitlement? = uuid(ID_TAG)?.let { id ->
        Entitlement(id, count(), getLong(SEQUENCE_TAG))
            .takeIf { it.fragments > BigInteger.ZERO && it.sequence > 0 }
    }

    private fun CompoundTag.count(): BigInteger = runCatching {
        if (contains(COUNT_TAG, Tag.TAG_STRING.toInt())) BigInteger(getString(COUNT_TAG))
        else BigInteger.valueOf(getLong(COUNT_TAG))
    }.getOrDefault(BigInteger.ZERO).max(BigInteger.ZERO)

    private fun CompoundTag.uuid(key: String): UUID? = runCatching { UUID.fromString(getString(key)) }.getOrNull()
}
