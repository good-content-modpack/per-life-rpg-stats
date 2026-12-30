package com.goodcontent.perliferpgstats.common.event

import com.goodcontent.perliferpgstats.common.item.HeartEmission
import com.goodcontent.perliferpgstats.common.item.HeartFragmentData
import com.goodcontent.perliferpgstats.common.item.ModItems
import com.goodcontent.perliferpgstats.common.item.StillBeatingHeartData
import net.minecraft.world.Container
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.ModList
import wayoftime.bloodmagic.event.RitualEvent
import wayoftime.bloodmagic.ritual.types.RitualFeatheredKnife
import wayoftime.bloodmagic.ritual.types.RitualWellOfSuffering
import wayoftime.bloodmagic.altar.IBloodAltar

object StillBeatingHeartAltarHandler {
    fun isBloodMagicLoaded(): Boolean = ModList.get().isLoaded("bloodmagic")

    // Stop new activations before charging the crystal and already-running rituals
    // before damage or upkeep. Manual knife and incense are not ritual events.
    @SubscribeEvent
    fun onRitual(event: RitualEvent) {
        if (event !is RitualEvent.RitualActivatedEvent && event !is RitualEvent.RitualRunEvent) return
        if (event.ritual is RitualWellOfSuffering || event.ritual is RitualFeatheredKnife) {
            event.isCanceled = true
        }
    }

    fun tickAltar(altar: BlockEntity) {
        if (altar !is Container || altar !is IBloodAltar) return
        val now = altar.level?.gameTime ?: return
        val inserted = fillHeartContainer(altar, now, { it.`is`(ModItems.STILL_BEATING_HEART.get()) }, altar::fillMainTank)
        if (inserted > 0) altar.setChanged()
    }

    internal fun fillHeartContainerForTests(container: Container, fill: (Int) -> Int): Int =
        fillHeartContainer(container, 0L, isHeartItem = { true }, fill = fill)

    private inline fun fillHeartContainer(container: Container, gameTime: Long, isHeartItem: (ItemStack) -> Boolean, fill: (Int) -> Int): Int {
        if (container.containerSize <= 0) return 0
        val stack = container.getItem(0)
        if (stack.isEmpty || !isHeartItem(stack)) return 0
        val fragments = StillBeatingHeartData.fragments(stack)
        val output = if (fragments > 0) fragments else StillBeatingHeartData.lpPerTick(StillBeatingHeartData.getLevel(stack)).toLong()
        // Pulse the full investment. Never divide a small heart down to zero.
        val pulse = HeartFragmentData.lpAtTick(output, gameTime)
        if (pulse == 0L) return 0
        return HeartEmission.fill(pulse, fill).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}
