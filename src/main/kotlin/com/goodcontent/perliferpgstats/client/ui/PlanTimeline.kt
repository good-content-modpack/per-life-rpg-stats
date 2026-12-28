package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.client.cache.ClientStatDef
import com.goodcontent.perliferpgstats.common.points.AutoAllocationPlan

internal data class PlanCard(val level: Int, val x: Int, val y: Int, val width: Int, val height: Int) {
    fun hit(mouseX: Double, mouseY: Double) = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height
}

internal object PlanTimeline {
    const val STEP = 48
    private const val WIDTH = STEP - 3
    private const val HEIGHT = 34
    fun cards(pageLeft: Int, pageWidth: Int, centerX: Int, y: Int, centeredLevel: Int): List<PlanCard> = buildList {
        val half = ((pageWidth - 24) / STEP).coerceAtLeast(0) / 2
        for (offset in -half..half) {
            val level = centeredLevel + offset
            if (level !in 1..AutoAllocationPlan.MAX_ENTRIES) continue
            val x = centerX + offset * STEP - WIDTH / 2
            if (x >= pageLeft + 10 && x + WIDTH <= pageLeft + pageWidth - 10) add(PlanCard(level, x, y, WIDTH, HEIGHT))
        }
    }
}

internal class PlanWheel {
    private var remainder = 0.0
    fun move(level: Int, delta: Double): Int {
        if (!delta.isFinite()) return level
        val limit = AutoAllocationPlan.MAX_ENTRIES
        val total = remainder + delta.coerceIn(-limit.toDouble(), limit.toDouble())
        val steps = total.toInt()
        val next = (level - steps).coerceIn(1, limit)
        remainder = if (next == 1 && total > 0 || next == limit && total < 0) 0.0 else total - steps
        return next
    }
}

/** One definition basis for chooser widgets, card labels and validation, never the draft owner. */
internal class PlanDefinitions {
    private var basis: List<ClientStatDef>? = null
    var byId: Map<String, ClientStatDef> = emptyMap()
        private set

    fun refresh(definitions: List<ClientStatDef>): Boolean {
        if (basis === definitions) return false
        basis = definitions
        byId = definitions.associateBy { it.id }
        return true
    }

    fun obsolete(plan: List<String>) = plan.any { it.isNotEmpty() && it !in byId }
}
