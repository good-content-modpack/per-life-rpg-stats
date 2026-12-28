package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.RpgStatsMod
import com.goodcontent.perliferpgstats.client.cache.ClientCache
import com.goodcontent.perliferpgstats.client.cache.ClientStatDef
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.network.chat.Component
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.client.event.ContainerScreenEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod

@Mod.EventBusSubscriber(modid = RpgStatsMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = [Dist.CLIENT])
object InventoryStatsOverlay {
    private var journalPanelHost = java.util.function.Predicate<net.minecraft.client.gui.screens.Screen> { false }

    /** Optional presentation cooperation; native inventory and gameplay remain untouched. */
    @JvmStatic
    fun setJournalPanelHost(host: java.util.function.Predicate<net.minecraft.client.gui.screens.Screen>) {
        journalPanelHost = host
    }

    @SubscribeEvent
    fun onInventoryForeground(event: ContainerScreenEvent.Render.Foreground) {
        val screen = event.containerScreen
        if (screen !is InventoryScreen) return
        if (journalPanelHost.test(screen)) return

        val defs = ClientCache.defs
        if (defs.isEmpty()) return

        val stats = ClientCache.stats

        val mc = Minecraft.getInstance()
        val font = mc.font
        val rows = defs.map { def -> StatRow(def, stats.allocations[def.id] ?: 0) }
        val rowHeight = 10
        val paddingX = 4
        val paddingY = 3
        val plusText = "+"
        val plusSpace = if (stats.unspent > 0) font.width(plusText) + 4 else 0
        val contentWidth = rows.maxOfOrNull { font.width(it.label) } ?: 0
        val boxWidth = contentWidth + paddingX * 2 + plusSpace
        val boxHeight = rows.size * rowHeight + paddingY * 2

        val effects = mc.player?.activeEffects?.isNotEmpty() == true && screen.canSeeEffects()
        val x = overlayX(screen.width, screen.guiLeft, screen.xSize, boxWidth, effects) ?: return
        val y = 6
        if (screen.guiTop + y + boxHeight + 1 > screen.height) return

        val guiGraphics = event.guiGraphics
        guiGraphics.fill(x - 1, y - 1, x + boxWidth + 1, y + boxHeight + 1, 0x70000000)
        guiGraphics.fill(x, y, x + boxWidth, y + boxHeight, 0x90202020.toInt())

        rows.forEachIndexed { index, row ->
            val rowY = y + paddingY + index * rowHeight
            guiGraphics.drawString(font, row.abbreviation, x + paddingX, rowY, row.color, false)
            guiGraphics.drawString(font, row.pointsText, x + boxWidth - paddingX - plusSpace - font.width(row.pointsText), rowY, 0xE0E0E0, false)
        }

        if (stats.unspent > 0) {
            guiGraphics.drawString(font, plusText, x + boxWidth - paddingX - font.width(plusText), y + paddingY, 0xFFFF55, false)
        }
    }

    internal fun overlayX(viewport: Int, inventoryLeft: Int, inventoryWidth: Int, boxWidth: Int, hasEffects: Boolean): Int? {
        // Vanilla starts the effect panel two pixels after the actual (recipe-book-adjusted)
        // inventory position, draws compact at 32 pixels, and switches to wide at 120.
        val rightSpace = viewport - inventoryLeft - inventoryWidth
        val effectSpace = if (hasEffects && rightSpace - 2 >= 32) 2 + if (rightSpace - 2 >= 120) 120 else 32 else 0
        val desiredX = inventoryWidth + effectSpace + 6
        return desiredX.takeIf { inventoryLeft + it + boxWidth + 1 <= viewport }
    }

    private data class StatRow(
        val abbreviation: String,
        val points: Int,
        val color: Int
    ) {
        val pointsText: String = points.toString()
        val label: String = "$abbreviation $pointsText"

        constructor(def: ClientStatDef, points: Int) : this(
            abbreviation = abbreviate(Component.translatable(def.nameKey).string),
            points = points,
            color = def.color or 0xFF000000.toInt()
        )
    }

    private fun abbreviate(name: String): String {
        val words = name.split(Regex("\\s+")).filter { it.isNotBlank() }
        val initials = words.mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("")
        return if (initials.length >= 2) {
            initials.take(3)
        } else {
            name.filter { it.isLetterOrDigit() }.take(3).uppercase()
        }.ifEmpty { "STAT" }
    }
}
