package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.client.cache.ClientStatDef
import com.goodcontent.perliferpgstats.client.input.KeybindRegister
import com.goodcontent.perliferpgstats.common.salience.AspectIdentity
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.network.chat.Component
import kotlin.test.*

class PlanAndRecapBoundaryTest {
    @Test fun `inventory overlay respects actual recipe book shift and vanilla effect widths`() {
        val overlay = InventoryStatsOverlay
        assertEquals(182, overlay.overlayX(400, 112, 176, 40, false))
        assertNull(overlay.overlayX(400, 189, 176, 40, false)) // same window, open recipe book shifts right
        assertEquals(216, overlay.overlayX(419, 124, 176, 40, true)) // 119px total: compact effects
        assertEquals(304, overlay.overlayX(480, 152, 176, 20, true)) // enough for wide effects + a narrow box
        assertNull(overlay.overlayX(480, 152, 176, 40, true)) // never overlaps wide effects
        assertNull(overlay.overlayX(422, 124, 176, 20, true)) // exact 120px after the native gap switches to wide
    }

    @Test fun `timeline only selects rendered card bounds without swallowing gaps`() {
        val centered = 12
        val cards = PlanTimeline.cards(212, 600, 512, 210, centered)
        assertTrue(cards.isNotEmpty())
        assertEquals(centered, cards.single { it.hit(512.0, 220.0) }.level)
        assertTrue(cards.none { it.hit(900.0, 220.0) })
        val first = cards.first()
        assertTrue(cards.none { it.hit((first.x + first.width).toDouble(), 220.0) })
        assertTrue(cards.none { it.hit(512.0, 244.0) })
        assertTrue(PlanTimeline.cards(212, 600, 512, 210, 1).all { it.level in 1..256 })
    }

    @Test fun `fractional wheel steps match integral scroll and cannot store overscroll debt`() {
        val wheel = PlanWheel()
        var level = 6
        repeat(4) { level = wheel.move(level, 0.25) }
        assertEquals(5, level)
        assertEquals(level, PlanWheel().move(6, 1.0))
        repeat(100) { assertEquals(1, wheel.move(1, 0.25)) }
        assertEquals(2, wheel.move(1, -1.0))
        assertEquals(2, wheel.move(2, Double.NaN))
    }

    @Test fun `new definitions replace the chooser basis without mutating saved draft entries`() {
        val plan = mutableListOf("power", "", "motion")
        val initial = listOf(ClientStatDef("power", "power", -1, emptyList()), ClientStatDef("motion", "motion", -1, emptyList()))
        val definitions = PlanDefinitions()
        assertTrue(definitions.refresh(initial))
        assertFalse(definitions.refresh(initial))
        assertFalse(definitions.obsolete(plan))
        val next = listOf(initial[1].copy(nameKey = "motion.changed"))
        assertTrue(definitions.refresh(next))
        assertTrue(definitions.obsolete(plan))
        assertEquals("motion.changed", definitions.byId.getValue("motion").nameKey)
        assertEquals(listOf("power", "", "motion"), plan)
    }

    @Test fun `stats binding matches both default and new keyboard or mouse input`() {
        val mapping = KeybindRegister.mapping()
        val original = mapping.key
        try {
            mapping.key = InputConstants.Type.KEYSYM.getOrCreate(InputConstants.KEY_O)
            assertTrue(mapping.matches(InputConstants.KEY_O, 0))
            mapping.key = InputConstants.Type.KEYSYM.getOrCreate(InputConstants.KEY_P)
            assertFalse(mapping.matches(InputConstants.KEY_O, 0))
            assertTrue(mapping.matches(InputConstants.KEY_P, 0))
            mapping.key = InputConstants.Type.MOUSE.getOrCreate(4)
            assertTrue(mapping.matchesMouse(4))
            assertFalse(mapping.matchesMouse(0))
        } finally { mapping.key = original }
    }

    @Test fun `recap clears per connection and keeps whole localized entries in narrow rows`() {
        val state = AllocationRecapState()
        state.accept(mapOf("power" to 2, "empty" to 0))
        assertEquals(mapOf("power" to 2), state.deltas)
        assertEquals(80, state.ticks)
        state.clear()
        assertEquals(0, state.ticks)
        assertTrue(state.deltas.isEmpty())
        val widths = listOf(146, 139, 310, 129, 161)
        val lines = recapRows(widths, 296, 8)
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3), listOf(4)), lines)
        assertEquals(widths.indices.toList(), lines.flatten())
        val translated = allocationRecapEntry(Component.literal("Puissance"), AspectIdentity.entries.first(), 2).string
        assertTrue(translated.endsWith("Puissance +2"))
        assertFalse(translated.contains(" — "))
    }
}
