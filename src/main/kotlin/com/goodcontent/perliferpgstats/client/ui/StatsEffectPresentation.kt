package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.client.cache.ClientCurveDef
import com.goodcontent.perliferpgstats.client.cache.ClientEffectDef
import com.goodcontent.perliferpgstats.common.config.json.CurveDef
import com.goodcontent.perliferpgstats.common.curve.Curves
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

internal data class StatsEffectReading(val bonus: Double, val next: Double, val percent: Boolean)

/** Show outcomes (less spread, shorter harmful effects), not a positive internal reduction stat. */
internal object StatsEffectPresentation {
    const val UNCAPPED_RANGE_LOOKAHEAD = 256
    private val reductions = setOf(
        "per_life_rpg_stats:harmful_effect_duration_reduction",
        "per_life_rpg_stats:arrow_spread_reduction",
        "per_life_rpg_stats:recoil_reduction",
        "per_life_rpg_stats:dispersion_reduction"
    )

    fun read(effect: ClientEffectDef, points: Int, movementBase: Double = 0.1): StatsEffectReading {
        val curve = effect.curve.common()
        val current = projectedBonus(points, curve)
        val next = if (points == Int.MAX_VALUE) 0.0 else projectedBonus(points.coerceAtLeast(0) + 1, curve) - current
        val movement = effect.attributeId == "minecraft:generic.movement_speed" &&
            effect.operation == 0 && movementBase > 0.0
        val factor = when {
            effect.attributeId in reductions -> -1.0
            movement -> 1.0 / movementBase
            else -> 1.0
        }
        val resistance = effect.attributeId == "minecraft:generic.knockback_resistance"
        return StatsEffectReading(current * factor, next * factor, movement || resistance || effect.displayAsPercent)
    }

    private fun projectedBonus(points: Int, curve: CurveDef): Double = if (points <= 0) 0.0 else Curves.eval(points, curve)

    fun usesIntegerRange(effect: ClientEffectDef): Boolean = effect.attributeId == "goety:spell_range" && effect.operation == 0

    fun milestonePoint(cap: Int): Int? = if (cap == 0) null else if (cap < 0) 20 else minOf(20, cap)

    fun canPreviewNext(points: Int, cap: Int): Boolean = points < Int.MAX_VALUE && (cap < 0 || points < cap)

    fun effectiveRangeIfKnown(effect: ClientEffectDef, points: Int, committed: Int, liveAttribute: Double?): StatsEffectReading? =
        liveAttribute?.takeIf { it.isFinite() && usesIntegerRange(effect) }?.let { effectiveSpellRange(effect, points, committed, it) }
            ?.takeIf { it.bonus.isFinite() && it.next.isFinite() }

    /** Goety converts its range attribute to an integer before using it. The raw curve is
     * shown separately so sub-block progress is visible without promising extra cast range. */
    fun effectiveSpellRange(effect: ClientEffectDef, points: Int, committed: Int, liveAttribute: Double): StatsEffectReading {
        val raw = read(effect, points)
        val committedBonus = read(effect, committed).bonus
        val baseline = liveAttribute - committedBonus
        val baseRange = floor(baseline + 1e-9)
        val currentRange = floor(baseline + raw.bonus + 1e-9)
        val nextRange = floor(baseline + raw.bonus + raw.next + 1e-9)
        return StatsEffectReading(currentRange - baseRange, nextRange - currentRange, false)
    }

    /** Search to the actual cap, or a bounded future window when the stat is uncapped. */
    fun nextSpellRangePoint(effect: ClientEffectDef, points: Int, committed: Int,
                            liveAttribute: Double?, cap: Int? = null): Int? {
        if (!usesIntegerRange(effect) || points < 0 || liveAttribute == null || !liveAttribute.isFinite()) return null
        val end = cap ?: minOf(Int.MAX_VALUE.toLong(), points.toLong() + UNCAPPED_RANGE_LOOKAHEAD).toInt()
        if (end <= points) return null
        // CurveDef validates each supported type. Linear, hyperbola and exponential
        // with fixed coefficients are monotone (possibly decreasing); clamping and
        // integer conversion preserve monotonicity. Do not search unchecked types.
        val curve = runCatching { effect.curve.common() }.getOrNull() ?: return null
        val baseline = liveAttribute - projectedBonus(committed, curve)
        if (!baseline.isFinite()) return null
        fun rangeAt(point: Int) = floor(baseline + projectedBonus(point, curve) + 1e-9)
        val current = rangeAt(points)
        if (!current.isFinite() || rangeAt(end) == current) return null
        var lo = points + 1
        var hi = end
        while (lo < hi) {
            val mid = lo + (hi - lo) / 2
            if (rangeAt(mid) == current) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** Show actual equipment-adjusted attribute values without suggesting they include draft points. */
    fun formatEquipped(value: Double?): String? {
        if (value == null || !value.isFinite()) return null
        return String.format(Locale.ROOT, "%.3f", value).trimEnd('0').trimEnd('.').let {
            if (it == "-0") "0" else it
        }
    }

    /** Related integrations appear together, including unavailable rows. */
    fun group(attributeId: String): String = when {
        attributeId in setOf("per_life_rpg_stats:air_attack_stamina_reduction",
            "per_life_rpg_stats:air_slash_damage_bonus") -> "epicfight"
        attributeId in setOf("per_life_rpg_stats:heat_drift_reduction",
            "per_life_rpg_stats:cold_drift_reduction",
            "per_life_rpg_stats:freezing_boundary_offset",
            "per_life_rpg_stats:burning_boundary_offset") -> "cold_sweat"
        attributeId.startsWith("epicfight:") -> "epicfight"
        attributeId.startsWith("tconstruct:") -> "tconstruct"
        attributeId.startsWith("ars_nouveau:") -> "ars_nouveau"
        attributeId.startsWith("goety:") -> "goety"
        attributeId in setOf("per_life_rpg_stats:recoil_reduction",
            "per_life_rpg_stats:dispersion_reduction") -> "tacz"
        attributeId.startsWith("parcool:") -> "parcool"
        attributeId.startsWith("cold_sweat:") -> "cold_sweat"
        else -> "life"
    }

    fun format(value: Double, percent: Boolean): String {
        val number = value * if (percent) 100.0 else 1.0
        if (!number.isFinite() || number == 0.0) return "—"
        // Small next-point increments must not round to zero while the curve is still increasing.
        val decimals = when {
            abs(number) >= 0.01 -> 2
            abs(number) >= 0.0001 -> 4
            else -> 8
        }
        val fixed = String.format(Locale.ROOT, "%.${decimals}f", number).trimEnd('0').trimEnd('.')
        val text = if (fixed == "0" || fixed == "-0") String.format(Locale.ROOT, "%.3g", number) else fixed
        return "${if (number > 0) "+" else ""}$text${if (percent) "%" else ""}"
    }

    private fun ClientCurveDef.common() = CurveDef(type, cap, k, perPoint, min, max)
}
