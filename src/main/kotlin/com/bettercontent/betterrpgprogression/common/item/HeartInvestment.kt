package com.bettercontent.betterrpgprogression.common.item

import net.minecraft.nbt.CompoundTag

/** Fragment count in a Still Beating Heart's item data. */
internal object HeartInvestment {
    const val FRAGMENTS_TAG = "fragments"
    fun add(value: Long, amount: Long): Long? {
        val current = value.coerceAtLeast(0)
        return if (amount <= 0 || amount > Long.MAX_VALUE - current) null else current + amount
    }
    fun write(tag: CompoundTag, fragments: Long) = tag.putLong(FRAGMENTS_TAG, fragments.coerceAtLeast(0))
    fun read(tag: CompoundTag): Long = tag.getLong(FRAGMENTS_TAG).coerceAtLeast(0)
}

/** Stop as soon as the altar accepts less than requested, without narrowing the stored count. */
internal object HeartEmission {
    inline fun fill(installedFragments: Long, fillAltar: (Int) -> Int): Long {
        var remaining = installedFragments.coerceAtLeast(0)
        var inserted = 0L
        while (remaining > 0) {
            val request = minOf(remaining, Int.MAX_VALUE.toLong()).toInt()
            val accepted = fillAltar(request).coerceIn(0, request)
            inserted += accepted.toLong()
            if (accepted < request) break
            remaining -= request.toLong()
        }
        return inserted
    }
}
