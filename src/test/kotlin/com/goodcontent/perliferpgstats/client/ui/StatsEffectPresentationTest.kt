package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.client.cache.ClientCurveDef
import com.goodcontent.perliferpgstats.client.cache.ClientEffectDef
import java.util.Locale
import kotlin.test.*

class StatsEffectPresentationTest {
    private fun effect(id: String, cap: Double = .25, percent: Boolean = true) =
        ClientEffectDef(id, 0, ClientCurveDef("hyperbola", cap, 20.0, 0.0, 0.0, cap), displayAsPercent = percent)

    @Test
    fun `zero invested points still have a useful next point reading`() {
        val read = StatsEffectPresentation.read(effect("per_life_rpg_stats:outgoing_damage", .6), 0)
        assertEquals("—", StatsEffectPresentation.format(read.bonus, read.percent))
        assertEquals("+2.86%", StatsEffectPresentation.format(read.next, read.percent))
    }

    @Test fun `zero points never applies positive floors or negative ceilings`() {
        for ((min, max, first) in listOf(Triple(0.5, 1.0, 0.5), Triple(-1.0, -0.5, -0.5))) {
            val curve = ClientCurveDef("linear", 0.0, 0.0, 0.1, min, max)
            val defined = ClientEffectDef("test:attribute", 0, curve)
            val initial = StatsEffectPresentation.read(defined, 0)
            assertEquals(0.0, initial.bonus)
            assertEquals(first, initial.next)
            assertEquals(first, StatsEffectPresentation.read(defined, 1).bonus)
        }
    }

    @Test fun `range projection requires additive operation and an actual finite reading`() {
        val range = ClientEffectDef("goety:spell_range", 0,
            ClientCurveDef("linear", 0.0, 0.0, .25, 0.0, 5.0), displayAsPercent = false)
        val multiplier = range.copy(operation = 1, displayAsPercent = true)
        assertFalse(StatsEffectPresentation.usesIntegerRange(multiplier))
        assertNull(StatsEffectPresentation.effectiveRangeIfKnown(multiplier, 1, 0, 5.0))
        assertEquals("+25%", StatsEffectPresentation.format(StatsEffectPresentation.read(multiplier, 1).bonus, true))
        assertNull(StatsEffectPresentation.effectiveRangeIfKnown(range, 1, 1, null))
        assertNull(StatsEffectPresentation.effectiveRangeIfKnown(range, 1, 1, Double.NaN))
        assertNull(StatsEffectPresentation.nextSpellRangePoint(range, 1, 1, null))
        assertEquals(0.25, StatsEffectPresentation.read(range, 1).bonus)
    }

    @Test fun `milestone and next point are bounded by the actual stat cap`() {
        assertEquals(4, StatsEffectPresentation.milestonePoint(4))
        assertNull(StatsEffectPresentation.milestonePoint(0))
        assertEquals(20, StatsEffectPresentation.milestonePoint(-1))
        assertTrue(StatsEffectPresentation.canPreviewNext(3, 4))
        assertFalse(StatsEffectPresentation.canPreviewNext(3 + 1, 4)) // pending point reaches cap
        assertFalse(StatsEffectPresentation.canPreviewNext(4, 4)) // already committed at cap
        assertFalse(StatsEffectPresentation.canPreviewNext(Int.MAX_VALUE, -1))
    }

    @Test
    fun `reductions read as less spread recoil and harmful duration`() {
        for (id in listOf("arrow_spread_reduction", "recoil_reduction", "dispersion_reduction", "harmful_effect_duration_reduction")) {
            val read = StatsEffectPresentation.read(effect("per_life_rpg_stats:$id"), 20)
            assertEquals(-.125, read.bonus, 1e-9)
            assertTrue(read.next < 0)
            assertEquals("-12.5%", StatsEffectPresentation.format(read.bonus, read.percent))
        }
        val helpful = StatsEffectPresentation.read(effect("per_life_rpg_stats:beneficial_effect_duration"), 20)
        assertEquals("+12.5%", StatsEffectPresentation.format(helpful.bonus, helpful.percent))
    }

    @Test
    fun `land speed uses the player's base speed not an unexplained tiny attribute scalar`() {
        val speed = effect("minecraft:generic.movement_speed", .05, false)
        val vanilla = StatsEffectPresentation.read(speed, 20, .1)
        assertTrue(vanilla.percent)
        assertEquals("+25%", StatsEffectPresentation.format(vanilla.bonus, vanilla.percent))
        assertEquals(.125, StatsEffectPresentation.read(speed, 20, .2).bonus, 1e-9)
        val zeroBase = StatsEffectPresentation.read(speed, 20, 0.0)
        assertFalse(zeroBase.percent)
        assertTrue(zeroBase.bonus.isFinite())
    }

    @Test
    fun `knockback resistance is a fraction and reads as a percentage`() {
        val read = StatsEffectPresentation.read(effect("minecraft:generic.knockback_resistance", .15, false), 20)
        assertTrue(read.percent)
        assertEquals("+7.5%", StatsEffectPresentation.format(read.bonus, read.percent))
    }

    @Test
    fun `small nonzero next point changes remain visible`() {
        assertEquals("+0.000025%", StatsEffectPresentation.format(.00000025, true))
        assertEquals("+0.00000025", StatsEffectPresentation.format(.00000025, false))
        assertEquals("—", StatsEffectPresentation.format(0.0, true))
        assertEquals("+0.00000005%", StatsEffectPresentation.format(5e-10, true))
        val tiny = StatsEffectPresentation.format(2e-9, false)
        assertEquals(2e-9, tiny.toDouble())
        assertEquals(-2e-9, StatsEffectPresentation.format(-2e-9, false).toDouble())
    }

    @Test
    fun `Goety spell range reflects integer cast distance and preserves raw progress`() {
        val range = ClientEffectDef("goety:spell_range", 0,
            ClientCurveDef("linear", 0.0, 0.0, .05, 0.0, 1.0), displayAsPercent = false)
        val early = StatsEffectPresentation.effectiveSpellRange(range, 1, 0, 0.0)
        assertEquals(0.0, early.bonus)
        assertEquals(0.0, early.next)
        val threshold = StatsEffectPresentation.effectiveSpellRange(range, 19, 0, 0.0)
        assertEquals(1.0, threshold.next)
        val committed = StatsEffectPresentation.effectiveSpellRange(range, 20, 20, 1.0)
        assertEquals(1.0, committed.bonus)
        assertEquals(0.0, committed.next)
        // A fractional equipment bonus can make a raw +.05 point cross the integer boundary earlier.
        assertEquals(1.0, StatsEffectPresentation.effectiveSpellRange(range, 1, 0, .95).bonus)
        assertEquals(20, StatsEffectPresentation.nextSpellRangePoint(range, 0, 0, 0.0))
        assertEquals(1, StatsEffectPresentation.nextSpellRangePoint(range, 0, 0, .95))
        assertNull(StatsEffectPresentation.nextSpellRangePoint(range, 20, 20, 1.0))
        assertEquals("+1", StatsEffectPresentation.format(
            StatsEffectPresentation.effectiveSpellRange(range, 20, 0, 0.0).bonus, false))
    }

    @Test
    fun `range threshold finds point 25 without inventing a cap and skips huge plateaus`() {
        val range = ClientEffectDef("goety:spell_range", 0,
            ClientCurveDef("linear", 0.0, 1.0, .04, 0.0, 1.0), displayAsPercent = false)
        assertEquals(25, StatsEffectPresentation.nextSpellRangePoint(range, 0, 0, 0.0))
        assertNull(StatsEffectPresentation.nextSpellRangePoint(range, 0, 0, 0.0, 24))
        assertEquals(25, StatsEffectPresentation.nextSpellRangePoint(range, 0, 0, 0.0, Int.MAX_VALUE))
        assertNull(StatsEffectPresentation.nextSpellRangePoint(range, 25, 0, 0.0, Int.MAX_VALUE))
        assertNull(StatsEffectPresentation.nextSpellRangePoint(range, Int.MAX_VALUE, 0, 0.0))
        assertEquals(0.0, StatsEffectPresentation.read(range, Int.MAX_VALUE).next)
        val distant = range.copy(curve = range.curve.copy(perPoint = .0001))
        assertNull(StatsEffectPresentation.nextSpellRangePoint(distant, 0, 0, 0.0))
        assertEquals(10_000, StatsEffectPresentation.nextSpellRangePoint(distant, 0, 0, 0.0, Int.MAX_VALUE))
        val negative = range.copy(curve = range.curve.copy(perPoint = -.04, min = -1.0))
        assertEquals(13, StatsEffectPresentation.nextSpellRangePoint(negative, 0, 0, .5, Int.MAX_VALUE))
    }

    @Test
    fun `equipped totals never imply a draft projection or invent an absent attribute`() {
        assertEquals("17.375", StatsEffectPresentation.formatEquipped(17.375))
        assertEquals("0", StatsEffectPresentation.formatEquipped(-0.0))
        assertNull(StatsEffectPresentation.formatEquipped(null))
        assertNull(StatsEffectPresentation.formatEquipped(Double.NaN))
    }

    @Test
    fun `paired optional integrations have stable presentation groups`() {
        assertEquals("goety", StatsEffectPresentation.group("goety:spell_range"))
        assertEquals("goety", StatsEffectPresentation.group("goety:casting_speed"))
        assertEquals("tacz", StatsEffectPresentation.group("per_life_rpg_stats:recoil_reduction"))
        assertEquals("tacz", StatsEffectPresentation.group("per_life_rpg_stats:dispersion_reduction"))
        assertEquals("parcool", StatsEffectPresentation.group("parcool:parcool.stamina_recovery"))
        assertEquals("cold_sweat", StatsEffectPresentation.group("per_life_rpg_stats:heat_drift_reduction"))
        assertEquals("epicfight", StatsEffectPresentation.group("per_life_rpg_stats:air_slash_damage_bonus"))
    }

    @Test
    fun `display is locale independent and does not hide units in a tooltip`() {
        val old = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("+1.25%", StatsEffectPresentation.format(.0125, true))
            assertEquals("+0.05", StatsEffectPresentation.format(.05, false))
        } finally { Locale.setDefault(old) }
    }
}
