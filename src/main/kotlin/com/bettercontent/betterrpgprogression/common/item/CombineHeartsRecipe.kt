package com.bettercontent.betterrpgprogression.common.item

import net.minecraft.core.RegistryAccess
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.inventory.CraftingContainer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.CraftingBookCategory
import net.minecraft.world.item.crafting.CustomRecipe
import net.minecraft.world.item.crafting.RecipeSerializer
import net.minecraft.world.level.Level

class CombineHeartsRecipe(id: ResourceLocation, category: CraftingBookCategory) : CustomRecipe(id, category) {
    override fun getSerializer(): RecipeSerializer<*> = ModItems.COMBINE_HEARTS.get()
    override fun canCraftInDimensions(width: Int, height: Int) = width * height >= 2
    override fun matches(grid: CraftingContainer, level: Level) = investment(grid) > 0

    override fun assemble(grid: CraftingContainer, access: RegistryAccess): ItemStack {
        val count = investment(grid)
        return if (count > 0) StillBeatingHeartData.createWithFragments(count) else ItemStack.EMPTY
    }

    // Crafting consumes one item per occupied slot, not the entire stack.
    private fun investment(grid: CraftingContainer): Long {
        var total = 0L
        var slots = 0
        var heart = false
        for (index in 0 until grid.containerSize) {
            val stack = grid.getItem(index)
            if (stack.isEmpty) continue
            slots++
            val value = when {
                stack.`is`(ModItems.HEART_FRAGMENT.get()) -> 1L
                stack.`is`(ModItems.STILL_BEATING_HEART.get()) -> {
                    heart = true
                    StillBeatingHeartData.fragments(stack)
                }
                else -> return 0
            }
            total = HeartInvestment.add(total, value) ?: return 0
        }
        return if (heart && slots >= 2) total else 0
    }
}
