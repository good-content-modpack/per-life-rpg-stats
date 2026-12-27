package com.goodcontent.perliferpgstats.common.data

import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag

class PlayerStats {
    var lifePeakLevel: Int = 0
    private var needsPeakBaseline = false
    var unspentPoints: Int = 0
    var lifeAllocationEpisode: String? = null
    val allocations: MutableMap<String, Int> = mutableMapOf()
    internal val manualAllocationBasis = ManualAllocationBasis()
    /** A durable, ordered spending preference. It belongs to the character, not a Life. */
    var autoAllocationEnabled: Boolean = false
    var autoAllocationCursor: Int = 0
    var autoAllocationRevision: Long = 0L
    val autoAllocationPlan: MutableList<String> = mutableListOf()

    fun totalAllocated(): Int = allocations.values.sum()

    fun totalPointsThisLife(): Int = unspentPoints + totalAllocated()

    /** Copy character preferences on every clone; only a final death wipes the Life ledger. */
    fun copyForRespawnFrom(original: PlayerStats, wasDeath: Boolean, currentLevel: Int) {
        autoAllocationEnabled = original.autoAllocationEnabled
        autoAllocationCursor = original.autoAllocationCursor
        autoAllocationRevision = original.autoAllocationRevision
        autoAllocationPlan.clear()
        autoAllocationPlan.addAll(original.autoAllocationPlan)
        if (wasDeath) {
            // Avoid instant refunds under keep-XP rules.
            resetForDeath(currentLevel)
        } else {
            lifePeakLevel = original.lifePeakLevel
            needsPeakBaseline = original.needsPeakBaseline
            unspentPoints = original.unspentPoints
            lifeAllocationEpisode = original.lifeAllocationEpisode
            allocations.clear()
            allocations.putAll(original.allocations)
        }
    }

    fun resetForDeath(currentLevel: Int) {
        manualAllocationBasis.invalidate()
        lifePeakLevel = currentLevel.coerceAtLeast(0)
        needsPeakBaseline = false
        unspentPoints = 0
        lifeAllocationEpisode = null
        allocations.clear()
    }

    /** A malformed stored peak does not prove that any XP was newly earned. */
    fun rebaselineInvalidPeak(currentLevel: Int) {
        if (!needsPeakBaseline) return
        lifePeakLevel = currentLevel.coerceAtLeast(0)
        needsPeakBaseline = false
    }

    fun serializeNBT(): CompoundTag {
        val tag = CompoundTag()
        // Retain the need to rebaseline if saved again before the player tick/login.
        tag.putInt("lifePeakLevel", if (needsPeakBaseline) -1 else lifePeakLevel)
        tag.putInt("unspentPoints", unspentPoints)
        lifeAllocationEpisode?.takeIf { it.isNotBlank() && it.length <= 128 }?.let { tag.putString("lifeAllocationEpisode", it) }

        val list = ListTag()
        allocations.forEach { (id, pts) ->
            val e = CompoundTag()
            e.putString("id", id)
            e.putInt("pts", pts)
            list.add(e)
        }
        tag.put("allocations", list)
        tag.putBoolean("autoAllocationEnabled", autoAllocationEnabled)
        tag.putInt("autoAllocationCursor", autoAllocationCursor.coerceAtLeast(0))
        tag.putLong("autoAllocationRevision", autoAllocationRevision)
        val plan = ListTag()
        autoAllocationPlan.take(256).forEach { id ->
            plan.add(net.minecraft.nbt.StringTag.valueOf(id.take(128)))
        }
        tag.put("autoAllocationPlan", plan)
        return tag
    }

    fun deserializeNBT(tag: CompoundTag) {
        manualAllocationBasis.invalidate()
        val rawPeak = tag.getInt("lifePeakLevel")
        needsPeakBaseline = rawPeak < 0 || tag.contains("lifePeakLevel") && !tag.contains("lifePeakLevel", Tag.TAG_INT.toInt())
        lifePeakLevel = if (needsPeakBaseline) 0 else rawPeak
        unspentPoints = if (tag.contains("unspentPoints", Tag.TAG_INT.toInt())) tag.getInt("unspentPoints").coerceAtLeast(0) else 0
        lifeAllocationEpisode = tag.getString("lifeAllocationEpisode").takeIf { it.isNotBlank() && it.length <= 128 }
        allocations.clear()

        val list = tag.getList("allocations", Tag.TAG_COMPOUND.toInt())
        for (i in 0 until list.size) {
            val e = list.getCompound(i)
            val id = e.getString("id")
            val pts = e.getInt("pts")
            if (id.isNotBlank() && pts > 0) allocations[id] = pts
        }
        autoAllocationEnabled = tag.getBoolean("autoAllocationEnabled")
        autoAllocationCursor = tag.getInt("autoAllocationCursor").coerceAtLeast(0)
        autoAllocationRevision = tag.getLong("autoAllocationRevision").coerceAtLeast(0L)
        autoAllocationPlan.clear()
        val plan = tag.getList("autoAllocationPlan", Tag.TAG_STRING.toInt())
        for (i in 0 until minOf(plan.size, 256)) {
            val id = plan.getString(i)
            autoAllocationPlan += id.take(128)
        }
        if (autoAllocationPlan.isEmpty()) autoAllocationCursor = 0
    }
}
