package com.bettercontent.betterrpgprogression.common.event

import com.bettercontent.betterrpgprogression.common.item.HeartEmission
import com.bettercontent.betterrpgprogression.common.item.ModItems
import com.bettercontent.betterrpgprogression.common.item.StillBeatingHeartData
import net.minecraft.world.Container
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraftforge.fml.ModList
import wayoftime.bloodmagic.altar.IBloodAltar

object StillBeatingHeartAltarHandler {
    fun isBloodMagicLoaded(): Boolean = ModList.get().isLoaded("bloodmagic")

    fun tickAltar(altar: BlockEntity) {
        if (altar !is Container || altar !is IBloodAltar) return
        val inserted = fillHeartContainer(altar, { it.`is`(ModItems.STILL_BEATING_HEART.get()) }, altar::fillMainTank)
        if (inserted > 0) altar.setChanged()
    }

    internal fun fillHeartContainerForTests(container: Container, fill: (Int) -> Int): Int =
        fillHeartContainer(container, isHeartItem = { true }, fill = fill)

    private inline fun fillHeartContainer(container: Container, isHeartItem: (ItemStack) -> Boolean, fill: (Int) -> Int): Int {
        if (container.containerSize <= 0) return 0
        val stack = container.getItem(0)
        if (stack.isEmpty || !isHeartItem(stack)) return 0
        val fragments = StillBeatingHeartData.fragments(stack)
        val output = if (fragments > 0) fragments else StillBeatingHeartData.lpPerTick(StillBeatingHeartData.getLevel(stack)).toLong()
        return HeartEmission.fill(output, fill).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}
