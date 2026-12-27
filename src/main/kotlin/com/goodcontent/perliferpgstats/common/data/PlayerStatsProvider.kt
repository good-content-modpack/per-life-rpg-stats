package com.goodcontent.perliferpgstats.common.data

import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraftforge.common.capabilities.ICapabilityProvider
import net.minecraftforge.common.util.INBTSerializable
import net.minecraftforge.common.util.LazyOptional

class PlayerStatsProvider : ICapabilityProvider, INBTSerializable<CompoundTag> {
    private val stats = PlayerStats()
    private var opt = LazyOptional.of { stats }

    override fun <T> getCapability(cap: net.minecraftforge.common.capabilities.Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap === StatsCap.CAP) statsHandle().cast() else LazyOptional.empty()

    internal fun statsHandle(): LazyOptional<PlayerStats> {
        // Forge's entity dispatcher gates invalid owners. Its explicit clone-time
        // revive can ask again, but no previously invalidated handle is revived.
        if (!opt.isPresent) opt = LazyOptional.of { stats }
        return opt
    }

    internal fun invalidate() = opt.invalidate()

    override fun serializeNBT(): CompoundTag = stats.serializeNBT()

    override fun deserializeNBT(nbt: CompoundTag) {
        stats.deserializeNBT(nbt)
    }

    fun data(): PlayerStats = stats
}
