package com.bettercontent.betterrpgprogression.common.item

import com.bettercontent.betterrpgprogression.common.config.HeartFragmentConfig
import java.math.BigInteger

/** Death-reward math. Counts are never stored on ordinary fragment stacks. */
object HeartFragmentData {
    const val DEFAULT_ENTITLEMENT_SCALE: Int = HeartFragmentConfig.DEFAULT_ENTITLEMENT_SCALE
    const val LEVELS_PER_DOUBLING = 10
    const val LP_PER_FRAGMENT_PER_TICK: Int = 1
    const val MAX_EXACT_CARRIER_LEVEL: Int = 4096

    fun fragmentsForLevel(level: Int): Long = fragmentsForLevelBig(level).longValueExact()
    internal fun fragmentsForLevel(level: Int, scale: Int): Long = fragmentsForLevelBig(level, scale).longValueExact()
    fun fragmentsForLevelBig(level: Int): BigInteger = fragmentsForLevelBig(level, HeartFragmentConfig.entitlementScale())
    internal fun fragmentsForLevelBig(level: Int, scale: Int): BigInteger =
        reward(level, scale, LEVELS_PER_DOUBLING, roundUp = false)

    /** Only for pre-existing level-tagged items and pending personalized hearts. */
    fun legacyRedemption(level: Int, scale: Int = HeartFragmentConfig.entitlementScale()): BigInteger =
        reward(level, scale, 4, roundUp = true)

    /** Round scale * (2^(level / interval) - 1) exactly. Compare integer powers instead of
     * using floating point near a payout boundary or beyond the range of a Long. */
    private fun reward(level: Int, scale: Int, interval: Int, roundUp: Boolean): BigInteger {
        require(scale > 0 && level <= MAX_EXACT_CARRIER_LEVEL)
        if (level <= 0) return BigInteger.ZERO
        val base = BigInteger.valueOf(scale.toLong())
        var low = base.shiftLeft(level / interval)
        if (level % interval == 0) return low - base
        var high = low.shiftLeft(1)
        val target = base.pow(interval).shiftLeft(level)
        while (high - low > BigInteger.ONE) {
            val mid = (high + low).shiftRight(1)
            if (mid.pow(interval) <= target) low = mid else high = mid
        }
        return (if (roundUp) high else low) - base
    }

    fun lpPerTick(installedFragments: Long): Long {
        require(installedFragments >= 0) { "Installed heart fragments cannot be negative" }
        return Math.multiplyExact(installedFragments, LP_PER_FRAGMENT_PER_TICK.toLong())
    }
}
