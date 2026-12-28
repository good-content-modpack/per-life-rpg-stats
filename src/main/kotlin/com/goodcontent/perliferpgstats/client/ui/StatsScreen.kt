package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.client.cache.ClientCache
import com.goodcontent.perliferpgstats.client.cache.ClientEffectDef
import com.goodcontent.perliferpgstats.client.cache.ClientStatDef
import com.goodcontent.perliferpgstats.client.input.KeybindRegister
import com.goodcontent.perliferpgstats.client.ui.StatsScreenLayoutPolicy.CARD_PADDING
import com.goodcontent.perliferpgstats.client.ui.StatsScreenLayoutPolicy.EFFECT_GAP
import com.goodcontent.perliferpgstats.client.ui.StatsScreenLayoutPolicy.LINE_HEIGHT
import com.goodcontent.perliferpgstats.client.ui.StatsScreenLayoutPolicy.PURPOSE_TOP
import com.goodcontent.perliferpgstats.client.ui.StatsScreenLayoutPolicy.VALUE_WIDTH
import com.goodcontent.perliferpgstats.common.network.Network
import com.goodcontent.perliferpgstats.common.salience.AspectIdentity
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.narration.NarratedElementType
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.resources.language.I18n
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraftforge.registries.ForgeRegistries
import java.util.UUID

/** Compare outcomes first; inspect the underlying provider rows without leaving the draft. */
class StatsScreen @JvmOverloads constructor(private val returnTo: Screen? = null) :
    Screen(Component.translatable("screen.per_life_rpg_stats.title")) {
    private companion object {
        const val CARD = 0xFF1D3028.toInt()
        const val CARD_HOVER = 0xFF22382E.toInt()
        const val BORDER = 0xFF415346.toInt()
        const val INK = 0xFFF2E8D0.toInt()
        const val MUTED = 0xFFAFBDAE.toInt()
        const val GOLD = 0xFFC4AA79.toInt()
        const val GAIN = 0xFFA9D5B0.toInt()
        const val DISABLED = 0xFF718275.toInt()
    }

    private data class Card(val def: ClientStatDef, val purpose: List<FormattedCharSequence>, val effects: List<EffectRow>) {
        val properties = LifeProperties.forStat(def)
        val requiredHeight get() = StatsScreenLayoutPolicy.requiredCardHeight(purpose.size,
            effects.map { it.lineCount }.ifEmpty { listOf(1) })
    }
    private data class EffectRow(val effect: ClientEffectDef, val label: List<FormattedCharSequence>, val group: Component?,
                                 val range: Boolean, val equipped: Boolean) {
        val lineCount get() = label.size + (if (group != null) 1 else 0) + 1 +
            (if (range) 2 else if (equipped) 1 else 0)
    }
    private data class Controls(val def: ClientStatDef, val minus: Button, val plus: Button)
    private val edit = StatsManualEditSession(ClientCache.stats, ClientCache.defs)
    private val snapshot get() = edit.snapshot
    private val draft get() = edit.draft
    private var waitTicks = 0
    private lateinit var layout: StatsScreenLayout
    private var showDetails = false
    private var overview = false
    private var cards: List<Card> = emptyList()
    private var controls: List<Controls> = emptyList()
    private var commit: Button? = null
    private var reset: Button? = null
    private var autoPlan: Button? = null
    private val pulses = mutableMapOf<String, Int>()

    override fun init() {
        super.init()
        edit.observe(ClientCache.stats, ClientCache.defs)
        val defs = edit.definitions
        val minCardWidth = StatsScreenLayoutPolicy.cardWidth(StatsScreenLayoutPolicy.MIN_WIDTH,
            StatsScreenLayoutPolicy.columns(defs.size))
        // Measure on the narrowest canvas so the footer and controls never cover any effect rows.
        val measured = defs.map { makeCard(it, minCardWidth) }
        val hasOverview = measured.isNotEmpty() && measured.all { it.properties != null }
        overview = hasOverview && !showDetails
        layout = StatsScreenLayoutPolicy.calculate(width, height, measured.map {
            if (overview) StatsScreenLayoutPolicy.MIN_CARD_HEIGHT else it.requiredHeight
        }, overview)
        cards = if (overview || layout.cardWidth == minCardWidth) measured else defs.map { makeCard(it, layout.cardWidth) }
        controls = cards.mapIndexed { index, card ->
            val def = card.def
            val x = layout.cardX(index)
            val y = layout.controlsY(index)
            val name = Component.translatable(def.nameKey)
            val narrate = { cardNarration(card) }
            val minus = addRenderableWidget(button(text("decrease", name), x + CARD_PADDING, y, 18, 18,
                Component.literal("−"), narration = narrate) {
                if (!updateAuthority() && edit.editable && draft.remove(def.id)) refreshButtons()
            })
            val plus = addRenderableWidget(button(text("increase", name), x + layout.cardWidth - CARD_PADDING - 18, y,
                18, 18, Component.literal("+"), narration = narrate) { addPoint(def) })
            Controls(def, minus, plus)
        }
        val actionY = layout.footerTop + StatsScreenLayoutPolicy.FOOTER_HEIGHT - 32
        autoPlan = addRenderableWidget(button(text("auto_plan"), 16, actionY, 88, 20) {
            minecraft?.setScreen(AutoAllocationScreen(this))
        })
        reset = addRenderableWidget(button(text("reset_draft"), 112, actionY, 88, 20) {
            updateAuthority()
            edit.reset()
            refreshButtons()
        })
        if (hasOverview) addRenderableWidget(button(text(if (overview) "show_details" else "show_properties"), 208, actionY, 104, 20) {
            showDetails = !showDetails
            rebuildWidgets()
        })
        addRenderableWidget(button(text("back"), layout.width - 204, actionY, 64, 20) { onClose() })
        commit = addRenderableWidget(button(text("commit"), layout.width - 132, actionY, 116, 20, primary = true) {
            // Do not submit a just-rebased draft from the same click that first notices
            // the new basis. Render its updated preview before another Commit.
            if (!updateAuthority()) edit.begin(UUID.randomUUID())?.let { request ->
                waitTicks = 0
                Network.sendToServer(request)
                refreshButtons()
            }
        })
        refreshButtons()
    }

    private fun addPoint(def: ClientStatDef) {
        if (!updateAuthority() && edit.editable && draft.add(def.id, def.maxPoints)) {
            AspectIdentity.fromStatId(def.id)?.let { aspect ->
                pulses[def.id] = 8
                AspectAllocationCue.play(minecraft, aspect)
            }
            refreshButtons()
        }
    }

    private fun refreshButtons() {
        controls.forEach { row ->
            row.plus.active = edit.editable && draft.canAdd(row.def.id, row.def.maxPoints)
            row.minus.active = edit.editable && draft.pending(row.def.id) > 0
        }
        commit?.active = edit.canSubmit
        autoPlan?.active = !edit.waiting
        commit?.message = when (draft.spent) {
            0 -> text("commit")
            1 -> text("commit_one", draft.spent)
            else -> text("commit_count", draft.spent)
        }
        reset?.active = edit.resettable
    }

    private fun updateAuthority(): Boolean {
        val definitionsChanged = edit.definitions != ClientCache.defs
        val prior = edit.draft
        edit.observe(ClientCache.stats, ClientCache.defs)
        if (definitionsChanged) rebuildWidgets() else if (prior !== edit.draft) refreshButtons()
        return definitionsChanged || prior !== edit.draft
    }

    override fun tick() {
        super.tick()
        updateAuthority()
        when (edit.accept(ClientCache.manualReceipt)) {
            true -> { onClose(); return }
            false -> refreshButtons()
            null -> if (edit.waiting && ++waitTicks >= 100) { edit.timeout(); refreshButtons() }
        }
        pulses.replaceAll { _, ticks -> ticks - 1 }
        pulses.entries.removeIf { it.value <= 0 }
    }

    override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        val mx = layout.logical(mouseX.toDouble()).toInt()
        val my = layout.logical(mouseY.toDouble()).toInt()
        // In game the world is already rendered behind this screen. Only menus need a backdrop.
        if (minecraft?.level == null) renderBackground(graphics)
        graphics.pose().pushPose()
        graphics.pose().scale(layout.scale, layout.scale, 1f)
        graphics.pose().pushPose()
        graphics.pose().translate(0.0, layout.headerTop.toDouble(), 0.0)
        drawHeader(graphics, layout)
        graphics.pose().popPose()
        val movementBase = movementBase()
        cards.forEachIndexed { index, card -> drawCard(graphics, index, card, mx, my, movementBase) }
        graphics.fill(16, layout.footerTop, layout.width - 16, layout.footerTop + 1, BORDER)
        graphics.drawString(font, text(if (overview) "properties_hint" else "effects_hint"), 16, layout.footerTop + 7, MUTED, true)
        if (!overview) graphics.drawString(font, text("legend"), 16, layout.footerTop + 20, MUTED, true)
        val permanence = text("life_rule")
        graphics.drawString(font, permanence, layout.width - 16 - font.width(permanence), layout.footerTop + 20, MUTED, true)
        super.render(graphics, mx, my, partialTick)
        graphics.pose().popPose()
    }

    private fun drawHeader(graphics: GuiGraphics, layout: StatsScreenLayout) {
        graphics.drawString(font, text("record"), 16, 12, GOLD, true)
        graphics.pose().pushPose()
        graphics.pose().translate(16.0, 28.0, 0.0)
        graphics.pose().scale(1.5f, 1.5f, 1f)
        graphics.drawString(font, text("learning_title"), 0, 0, INK, true)
        graphics.pose().popPose()
        val notice = edit.notice
        if (notice == null) graphics.drawString(font, text("learning_hint"), 16, 53, MUTED, true)
        else drawFitted(graphics, text("manual_${notice.name.lowercase(java.util.Locale.ROOT)}"), 16, 53, layout.width - 32, GOLD)
        val available = text("budget", draft.unspent, draft.spent).string
        graphics.drawString(font, available, layout.width - 16 - font.width(available), 20, GAIN, true)
        val peak = text("life_peak", snapshot.lifePeak).string
        graphics.drawString(font, peak, layout.width - 16 - font.width(peak), 36, MUTED, true)
    }

    private fun makeCard(def: ClientStatDef, cardWidth: Int): Card {
        val labelWidth = StatsScreenLayoutPolicy.effectLabelWidth(cardWidth)
        var previousGroup: String? = null
        val effects = def.effects.map { effect ->
            val group = StatsEffectPresentation.group(effect.attributeId)
            val heading = if (group != previousGroup) text("group_$group") else null
            previousGroup = group
            EffectRow(effect, font.split(effectName(effect.attributeId), labelWidth), heading,
                range = effect.available && StatsEffectPresentation.usesIntegerRange(effect),
                equipped = effect.available && def.id.substringAfter(':') in setOf("endurance", "renewal"))
        }
        return Card(def, font.split(purpose(def), cardWidth - 2 * CARD_PADDING), effects)
    }

    private fun drawCard(graphics: GuiGraphics, index: Int, card: Card, mouseX: Int, mouseY: Int, movementBase: Double) {
        val def = card.def
        val x = layout.cardX(index)
        val y = layout.cardY(index)
        val w = layout.cardWidth
        val bottom = y + layout.cardHeight(index)
        val left = x + CARD_PADDING
        val right = x + w - CARD_PADDING
        val hovered = mouseX in x until (x + w) && mouseY in y until bottom
        graphics.fill(x, y, x + w, bottom, BORDER)
        graphics.fill(x + 1, y + 1, x + w - 1, bottom - 1, if (hovered) CARD_HOVER else CARD)
        graphics.fill(x + 1, y + 1, x + w - 1, y + 3, def.color or 0xFF000000.toInt())
        val accent = readableAccent(def.color)
        if ((pulses[def.id] ?: 0) > 0) graphics.fill(x + 1, y + 3, x + 3, bottom - 1, accent)
        AspectIdentity.fromStatId(def.id)?.let { aspect ->
            graphics.blit(AspectIdentity.BADGES, x + 9, y + 9, (aspect.index * 18).toFloat(), 0f,
                18, 18, 18 * AspectIdentity.BADGE_ATLAS_COLUMNS, 18)
        }
        drawFitted(graphics, Component.translatable(def.nameKey), x + 33, y + 13, w - 43, accent)
        val pending = draft.pending(def.id)
        if (overview) {
            drawFitted(graphics, text(if (pending > 0) "draft_change" else "single_change"), left, y + PURPOSE_TOP, right - left, GOLD)
            card.properties.orEmpty().forEachIndexed { slot, property ->
                val top = y + PURPOSE_TOP + 17 + slot * 25
                val value = propertyValue(def, property, movementBase)
                drawFitted(graphics, Component.translatable(property.key), left, top, right - left, INK)
                drawFitted(graphics, value, left + 6, top + LINE_HEIGHT, right - left - 6, if (pending > 0) GAIN else MUTED)
            }
        } else drawDetails(graphics, card, left, right, y, w, accent, movementBase)
        val controlsY = layout.controlsY(index)
        graphics.fill(left, controlsY - 6, right, controlsY - 5, BORDER)
        val count = text("card_points", committedPoints(def), draft.points(def.id), pending)
        val countSpace = right - left - 2 * (18 + 3)
        drawFitted(graphics, count, x + (w - minOf(countSpace, font.width(count))) / 2, controlsY + 5,
            countSpace, if (pending > 0) GAIN else MUTED)
    }

    private fun propertyValue(def: ClientStatDef, property: LifeProperties.Property, movementBase: Double): Component {
        val active = property.ids.mapNotNull { id -> def.effects.find { it.attributeId == id && it.available } }
        if (active.isEmpty()) return text("unavailable_short")
        val points = draft.points(def.id)
        val pending = draft.pending(def.id) > 0
        if (!pending && !StatsEffectPresentation.canPreviewNext(points, def.maxPoints)) return text("at_cap")
        val values = active.map { effect ->
            val proposed = effectReading(def, effect, points, movementBase) ?: return@map text("reading_unknown").string
            val delta = if (pending) {
                val current = effectReading(def, effect, committedPoints(def), movementBase) ?: return@map text("reading_unknown").string
                proposed.bonus - current.bonus
            } else proposed.next
            StatsEffectPresentation.format(delta, proposed.percent)
        }.distinct().joinToString(" / ")
        return Component.literal(if (active.size < property.ids.size) "$values *" else values)
    }

    private fun drawDetails(graphics: GuiGraphics, card: Card, left: Int, right: Int, y: Int, w: Int, accent: Int, movementBase: Double) {
        val def = card.def
        card.purpose.forEachIndexed { line, formatted ->
            graphics.drawString(font, formatted, left, y + PURPOSE_TOP + line * LINE_HEIGHT, INK, false)
        }

        val points = draft.points(def.id)
        val committed = committedPoints(def)
        val pending = draft.pending(def.id)
        var rowY = y + StatsScreenLayoutPolicy.effectsTop(card.purpose.size)
        if (card.effects.isEmpty()) {
            graphics.drawString(font, text("no_active_effects"), left, rowY, MUTED, false)
        } else {
            graphics.drawString(font, text("effect_column"), left, rowY - LINE_HEIGHT, MUTED, false)
            listOf("current_column", "draft_column", "next_column").forEachIndexed { column, key ->
                drawFitted(graphics, text(key), right - (2 - column) * VALUE_WIDTH, rowY - LINE_HEIGHT,
                    VALUE_WIDTH - 5, MUTED, rightAligned = true)
            }
        }
        card.effects.forEachIndexed { effectIndex, row ->
            row.group?.let {
                drawFitted(graphics, it, left, rowY, right - left, GOLD)
                rowY += LINE_HEIGHT
            }
            val effect = row.effect
            val labelColor = if (effect.available) INK else DISABLED
            if (effect.isPrimary) graphics.fill(left - 4, rowY, left - 2, rowY + font.lineHeight, accent)
            row.label.forEachIndexed { line, label ->
                graphics.drawString(font, label, left, rowY + line * LINE_HEIGHT, labelColor, false)
            }
            if (effect.available) {
                effectValues(def, effect, committed, points, movementBase).forEachIndexed { column, value ->
                    val color = when (column) { 0 -> MUTED; 1 -> if (pending > 0) GAIN else INK; else -> GAIN }
                    drawFitted(graphics, Component.literal(value), right - (2 - column) * VALUE_WIDTH, rowY,
                        VALUE_WIDTH - 5, color, rightAligned = true)
                }
            } else {
                drawFitted(graphics, text("unavailable_short"), right, rowY, 3 * VALUE_WIDTH - 5, DISABLED, rightAligned = true)
            }
            rowY += row.label.size * LINE_HEIGHT
            effectNotes(def, row, committed, points, movementBase).forEachIndexed { line, note ->
                val color = if (!effect.available) DISABLED else if (line == 0) GOLD else MUTED
                drawFitted(graphics, note, left, rowY, right - left, color)
                rowY += LINE_HEIGHT
            }
            if (effectIndex < card.effects.lastIndex) graphics.fill(left, rowY + 1, right, rowY + 2, BORDER)
            rowY += EFFECT_GAP
        }
    }

    // Keep variable-width bonus numbers and localized notes intact instead of cutting them off.
    private fun drawFitted(graphics: GuiGraphics, label: Component, anchorX: Int, y: Int, maxWidth: Int,
                           color: Int, rightAligned: Boolean = false) {
        val width = font.width(label)
        val left = anchorX - if (rightAligned) minOf(width, maxWidth) else 0
        if (width <= maxWidth) {
            graphics.drawString(font, label, left, y, color, false)
        } else {
            graphics.pose().pushPose()
            graphics.pose().translate(left.toDouble(), y.toDouble(), 0.0)
            graphics.pose().scale(maxWidth.toFloat() / width, 1f, 1f)
            graphics.drawString(font, label, 0, 0, color, false)
            graphics.pose().popPose()
        }
    }

    private fun effectValues(def: ClientStatDef, effect: ClientEffectDef, committed: Int, points: Int,
                             movementBase: Double): List<String> {
        val current = effectReading(def, effect, committed, movementBase)
        val proposed = effectReading(def, effect, points, movementBase)
        val unknown = text("reading_unknown").string
        return listOf(current?.let { StatsEffectPresentation.format(it.bonus, it.percent) } ?: unknown,
            proposed?.let { StatsEffectPresentation.format(it.bonus, it.percent) } ?: unknown,
            if (!StatsEffectPresentation.canPreviewNext(points, def.maxPoints)) "—"
            else proposed?.let { StatsEffectPresentation.format(it.next, it.percent) } ?: unknown)
    }

    private fun effectNotes(def: ClientStatDef, row: EffectRow, committed: Int, points: Int,
                            movementBase: Double): List<Component> = buildList {
        val effect = row.effect
        StatsEffectPresentation.milestonePoint(def.maxPoints)?.let { point ->
            val milestone = if (row.range) spellRangeAt(def, effect, point) else StatsEffectPresentation.read(effect, point, movementBase)
            if (milestone != null) add(text(if (effect.available) "landmark_points" else "landmark_points_unavailable",
                point, StatsEffectPresentation.format(milestone.bonus, milestone.percent)))
        }
        if (row.range) {
            val raw = StatsEffectPresentation.read(effect, points)
            val value = StatsEffectPresentation.format(raw.bonus, false)
            val canAdvance = StatsEffectPresentation.canPreviewNext(points, def.maxPoints)
            add(if (canAdvance) text("range_progress", value, StatsEffectPresentation.format(raw.next, false))
                else text("range_progress_at_cap", value))
            val live = liveAttribute(effect.attributeId)?.takeIf(Double::isFinite)
            val cap = def.maxPoints.takeIf { it >= 0 }
            if (live == null) add(text("range_unknown"))
            else if (canAdvance) {
                val threshold = StatsEffectPresentation.nextSpellRangePoint(effect, points, committed, live, cap)
                add(threshold?.let { text("range_threshold", it) } ?: if (cap != null) text("range_no_threshold")
                    else text("range_no_threshold_window", StatsEffectPresentation.UNCAPPED_RANGE_LOOKAHEAD))
            }
        } else if (row.equipped) {
            val equipped = StatsEffectPresentation.formatEquipped(liveAttribute(effect.attributeId))
            add(if (equipped == null) text("equipped_unknown") else text("equipped_total", equipped))
        }
    }

    /** The canvas is not a widget; read the same breakdown when focusing its allocation controls. */
    private fun cardNarration(card: Card): Component {
        val def = card.def
        val committed = committedPoints(def)
        val points = draft.points(def.id)
        val movementBase = movementBase()
        val summary = Component.translatable(def.nameKey).append(". ").append(purpose(def)).append(". ")
            .append(text("detail_points", committed, points, draft.pending(def.id)))
        if (overview) {
            summary.append(". ").append(text(if (draft.pending(def.id) > 0) "draft_change" else "single_change"))
            card.properties.orEmpty().forEach { summary.append(". ").append(Component.translatable(it.key))
                .append(": ").append(propertyValue(def, it, movementBase)) }
            return summary
        }
        if (card.effects.isEmpty()) summary.append(". ").append(text("no_active_effects"))
        card.effects.forEach { row ->
            val effect = row.effect
            summary.append(". ").append(effectName(effect.attributeId)).append(": ")
            val values = if (effect.available) text("narrated_effect", *effectValues(def, effect, committed, points, movementBase).toTypedArray())
                else text("unavailable_short")
            summary.append(values)
            effectNotes(def, row, committed, points, movementBase).forEach { summary.append(". ").append(it) }
        }
        return summary
    }

    override fun getNarrationMessage(): Component {
        val message = super.getNarrationMessage().copy().append(". ").append(text(if (overview) "properties_hint" else "effects_hint"))
            .append(". ").append(text("life_rule"))
        // When neither control on a card can receive focus, retain its breakdown in screen narration.
        cards.zip(controls).forEach { (card, buttons) ->
            if (!buttons.minus.active && !buttons.plus.active) message.append(". ").append(cardNarration(card))
        }
        return message
    }

    private fun committedPoints(def: ClientStatDef) = snapshot.allocations[def.id] ?: 0

    private fun effectReading(def: ClientStatDef, effect: ClientEffectDef, points: Int, movementBase: Double) =
        if (StatsEffectPresentation.usesIntegerRange(effect)) spellRangeAt(def, effect, points)
        else StatsEffectPresentation.read(effect, points, movementBase)

    private fun spellRangeAt(def: ClientStatDef, effect: ClientEffectDef, points: Int) =
        StatsEffectPresentation.effectiveRangeIfKnown(effect, points, snapshot.allocations[def.id] ?: 0,
            liveAttribute(effect.attributeId))

    private fun liveAttribute(id: String): Double? {
        val attribute = ForgeRegistries.ATTRIBUTES.getValue(ResourceLocation.tryParse(id) ?: return null) ?: return null
        return minecraft?.player?.getAttribute(attribute)?.value
    }

    private fun movementBase() = minecraft?.player?.getAttribute(Attributes.MOVEMENT_SPEED)?.baseValue ?: 0.1
    private fun purpose(def: ClientStatDef): Component {
        val key = "${def.nameKey}.purpose"
        return if (I18n.exists(key)) Component.translatable(key) else text("generic_purpose")
    }

    private fun button(message: Component, x: Int, y: Int, width: Int, height: Int,
                       symbol: Component? = null, primary: Boolean = false, narration: (() -> Component)? = null,
                       action: (Button) -> Unit): Button =
        AllocationButton(x, y, width, height, message, Button.OnPress { action(it) }, symbol, primary, narration)

    private class AllocationButton(x: Int, y: Int, width: Int, height: Int, message: Component,
                                   onPress: OnPress, private val symbol: Component?, private val primary: Boolean,
                                   private val narration: (() -> Component)?) :
        Button(x, y, width, height, message, onPress, DEFAULT_NARRATION) {
        override fun updateWidgetNarration(output: NarrationElementOutput) {
            super.updateWidgetNarration(output)
            narration?.let { output.nest().add(NarratedElementType.HINT, it()) }
        }

        override fun renderWidget(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
            val font = Minecraft.getInstance().font
            val highlighted = active && (isHovered || isFocused)
            graphics.fill(x, y, x + width, y + height,
                if (primary && active) 0xFF466B4D.toInt() else if (highlighted) 0xFF3A5541.toInt() else 0xFF293E31.toInt())
            graphics.fill(x, y, x + width, y + 1, if (highlighted || primary && active) GOLD else BORDER)
            val label = symbol ?: message
            graphics.drawString(font, label, x + (width - font.width(label)) / 2,
                y + (height - font.lineHeight) / 2, if (active) INK else DISABLED, false)
        }
    }

    private fun effectName(id: String): Component {
        val location = ResourceLocation.tryParse(id) ?: return Component.literal(id)
        val shortKey = "effect.per_life_rpg_stats.${location.namespace}.${location.path}"
        return Component.translatable(if (I18n.exists(shortKey)) shortKey else "attr.${location.namespace}.${location.path}")
    }

    private fun readableAccent(color: Int): Int {
        fun channel(shift: Int) = ((((color shr shift) and 255) * .55 + 255 * .45).toInt() shl shift)
        return 0xFF000000.toInt() or channel(16) or channel(8) or channel(0)
    }

    private fun text(key: String, vararg args: Any) = Component.translatable("screen.per_life_rpg_stats.$key", *args)
    override fun onClose() { if (!edit.waiting) minecraft?.setScreen(returnTo) }
    override fun isPauseScreen() = false

    // IN_GAME conflict context is intentionally retained for opening. Screen input matches
    // the configured physical binding directly, so a rebind closes through this screen's owner.
    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (KeybindRegister.mapping().matches(keyCode, scanCode)) { onClose(); return true }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (KeybindRegister.mapping().matchesMouse(button)) { onClose(); return true }
        return super.mouseClicked(layout.logical(mouseX), layout.logical(mouseY), button)
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) =
        super.mouseReleased(layout.logical(mouseX), layout.logical(mouseY), button)

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double) =
        super.mouseDragged(layout.logical(mouseX), layout.logical(mouseY), button, layout.logical(dragX), layout.logical(dragY))

    override fun mouseMoved(mouseX: Double, mouseY: Double) =
        super.mouseMoved(layout.logical(mouseX), layout.logical(mouseY))

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollDelta: Double) =
        super.mouseScrolled(layout.logical(mouseX), layout.logical(mouseY), scrollDelta)
}
