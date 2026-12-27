package com.goodcontent.perliferpgstats.common.item

import java.util.WeakHashMap

/** Server-thread, per player-instance delay. Never persisted or copied to another life. */
internal class FragmentDeliveryRetry<Player : Any>(private val retryTicks: Int = 20) {
    private val retryAt = WeakHashMap<Player, Int>()

    init { require(retryTicks > 0) }

    fun mayAttempt(player: Player, tick: Int): Boolean {
        val due = retryAt[player] ?: return true
        // Tick counters wrap; subtraction is safe for this short interval.
        if (tick - due < 0) return false
        retryAt.remove(player)
        return true
    }

    fun noCapacity(player: Player, tick: Int) { retryAt[player] = tick + retryTicks }

    fun forget(player: Player) { retryAt.remove(player) }
}
