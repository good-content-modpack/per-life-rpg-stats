package com.goodcontent.perliferpgstats.common.points

import com.goodcontent.perliferpgstats.common.data.PlayerStats

/** Server-side plan validation and one-point-at-a-time application. */
object AutoAllocationPlan {
    const val MAX_ENTRIES = 256

    fun replace(stats: PlayerStats, enabled: Boolean, requested: List<String>, admitted: Map<String, Int>,
                expectedRevision: Long = stats.autoAllocationRevision): Boolean {
        if (expectedRevision != stats.autoAllocationRevision || expectedRevision < 0) return false
        if (requested.size > MAX_ENTRIES || requested.any { it.isNotEmpty() && it !in admitted }) return false
        val nextEnabled = enabled && requested.any(String::isNotEmpty)
        if (stats.autoAllocationPlan == requested && stats.autoAllocationEnabled == nextEnabled) return true
        if (expectedRevision == Long.MAX_VALUE) return false
        val owned = requested.toList()
        stats.autoAllocationPlan.clear()
        stats.autoAllocationPlan += owned
        stats.autoAllocationEnabled = nextEnabled
        stats.autoAllocationCursor = 0
        stats.autoAllocationRevision = expectedRevision + 1
        return true
    }

    /** The entry at index level - 1 owns only that level's point. Gaps remain unspent. */
    fun apply(stats: PlayerStats, admitted: Map<String, Int>, firstLevel: Int, lastLevel: Int): Map<String, Int> {
        if (!stats.autoAllocationEnabled || stats.unspentPoints <= 0 || stats.autoAllocationPlan.isEmpty()) return emptyMap()
        val spent = linkedMapOf<String, Int>()
        for (level in firstLevel..minOf(lastLevel, stats.autoAllocationPlan.size)) {
            if (level <= 0 || stats.unspentPoints <= 0) continue
            val id = stats.autoAllocationPlan[level - 1]
            if (id.isEmpty()) continue
            val maximum = admitted[id]
            val current = stats.allocations[id] ?: 0
            if (maximum == null || (maximum >= 0 && current >= maximum)) continue
            stats.allocations[id] = current + 1
            stats.unspentPoints--
            spent[id] = (spent[id] ?: 0) + 1
        }
        return spent
    }
}
