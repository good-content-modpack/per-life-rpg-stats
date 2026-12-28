package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.RpgStatsMod
import com.goodcontent.perliferpgstats.client.cache.ClientCache
import com.goodcontent.perliferpgstats.common.salience.AspectIdentity
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.client.event.RenderGuiOverlayEvent
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay
import net.minecraftforge.event.TickEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod

internal class AllocationRecapState {
    var ticks = 0
        private set
    var deltas: Map<String, Int> = emptyMap()
        private set

    fun accept(accepted: Map<String, Int>) {
        deltas = accepted.filterValues { it > 0 }
        ticks = if (deltas.isEmpty()) 0 else 80
    }

    fun tick() { if (ticks > 0) ticks-- }
    fun clear() { accept(emptyMap()) }
}

internal fun recapRows(widths: List<Int>, available: Int, separator: Int): List<List<Int>> {
    if (available <= 0) return emptyList()
    val lines = mutableListOf<MutableList<Int>>()
    var used = 0L
    for ((index, width) in widths.withIndex()) {
        if (lines.isEmpty() || used + separator + width > available) { lines.add(mutableListOf()); used = 0 }
        val line = lines.last()
        if (line.isNotEmpty()) used += separator
        line.add(index)
        used += width
    }
    return lines
}

internal fun allocationRecapEntry(name: Component, aspect: AspectIdentity?, amount: Int): Component {
    val entry = Component.empty()
    if (aspect != null) {
        entry.append(Component.literal(aspect.badge).withStyle { it.withFont(AspectIdentity.FONT) })
        entry.append(" ")
    }
    return entry.append(name.copy().append(" +$amount").withStyle { it.withColor(aspect?.color ?: 0xFFFFFF) })
}

@Mod.EventBusSubscriber(modid = RpgStatsMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = [Dist.CLIENT])
object AllocationRecap {
    private val state = AllocationRecapState()
    fun accept(accepted: Map<String, Int>) = state.accept(accepted)
    fun clear() = state.clear()

    @SubscribeEvent
    fun tick(event: TickEvent.ClientTickEvent) {
        if (event.phase == TickEvent.Phase.END) state.tick()
    }

    @SubscribeEvent
    fun render(event: RenderGuiOverlayEvent.Post) {
        if (state.ticks <= 0 || !event.overlay.id().equals(VanillaGuiOverlay.HOTBAR.id())) return
        val minecraft = Minecraft.getInstance()
        if (minecraft.player == null || minecraft.options.hideGui) return
        val available = event.window.guiScaledWidth - 24
        if (available <= 0) return
        val font = minecraft.font
        val defs = ClientCache.defs.associateBy { it.id }
        val entries = state.deltas.entries.sortedBy { AspectIdentity.fromStatId(it.key)?.index ?: 99 }.map { (id, amount) ->
            val name = defs[id]?.let { Component.translatable(it.nameKey) } ?: Component.literal(id.substringAfter(':'))
            allocationRecapEntry(name, AspectIdentity.fromStatId(id), amount)
        }
        val separator = Component.literal(" · ").withStyle { it.withColor(0x777777) }
        val lines = mutableListOf<Component>(Component.translatable("screen.per_life_rpg_stats.recap_increased").withStyle { it.withColor(0xB8BEC7) })
        for (indices in recapRows(entries.map(font::width), available, font.width(separator))) {
            val line = Component.empty()
            indices.forEachIndexed { offset, i -> if (offset > 0) line.append(separator.copy()); line.append(entries[i]) }
            lines += line
        }
        val fade = if (state.ticks < 20) state.ticks / 20f else 1f
        val width = lines.maxOf(font::width).coerceAtMost(available) + 12
        val x = (event.window.guiScaledWidth - width) / 2
        val step = font.lineHeight + 2
        val fullHeight = lines.size * step + 8
        val viewportHeight = event.window.guiScaledHeight
        if (viewportHeight <= 0) return
        val verticalScale = minOf(1f, (viewportHeight - 4).coerceAtLeast(1).toFloat() / fullHeight)
        val height = kotlin.math.ceil(fullHeight * verticalScale).toInt().coerceAtMost(viewportHeight)
        val bottom = (viewportHeight - 78 - ((1f - fade) * 8).toInt()).coerceIn(height, viewportHeight)
        val y = bottom - height
        val graphics = event.guiGraphics
        graphics.fill(x, y, x + width, bottom, ((170 * fade).toInt() shl 24) or 0x101318)
        lines.forEachIndexed { row, line ->
            val scale = minOf(1f, (width - 12).toFloat() / font.width(line).coerceAtLeast(1))
            graphics.pose().pushPose()
            try {
                graphics.pose().translate((x + 6).toFloat(), y + (4 + row * step) * verticalScale, 0f)
                graphics.pose().scale(scale, verticalScale, 1f)
                graphics.drawString(font, line, 0, 0, ((255 * fade).toInt() shl 24) or 0xFFFFFF, false)
            } finally { graphics.pose().popPose() }
        }
    }
}
