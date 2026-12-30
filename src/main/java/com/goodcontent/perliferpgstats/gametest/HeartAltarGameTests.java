package com.goodcontent.perliferpgstats.gametest;

import com.goodcontent.perliferpgstats.RpgStatsMod;
import com.goodcontent.perliferpgstats.common.item.ModItems;
import com.goodcontent.perliferpgstats.common.item.StillBeatingHeartData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.common.MinecraftForge;
import wayoftime.bloodmagic.common.tile.TileAltar;
import wayoftime.bloodmagic.event.RitualEvent;
import wayoftime.bloodmagic.ritual.Ritual;
import wayoftime.bloodmagic.ritual.types.RitualFeatheredKnife;
import wayoftime.bloodmagic.ritual.types.RitualMagnetic;
import wayoftime.bloodmagic.ritual.types.RitualWellOfSuffering;

@GameTestHolder(RpgStatsMod.MODID)
@PrefixGameTestTemplate(false)
public final class HeartAltarGameTests {
    private static ItemStack craft(GameTestHelper helper, NonNullList<ItemStack> inputs) {
        var level = helper.getLevel();
        var grid = new TransientCraftingContainer(null, 3, 3, inputs);
        return level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level)
                .map(recipe -> recipe.assemble(grid, level.registryAccess())).orElse(ItemStack.EMPTY);
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void craftCombineAndFillOnlyInSlot(GameTestHelper helper) {
        // Both native events are cancellable; existing rituals can run without reactivation.
        var owner = java.util.UUID.randomUUID();
        for (Ritual ritual : new Ritual[]{new RitualWellOfSuffering(), new RitualFeatheredKnife(), new RitualMagnetic()}) {
            boolean blocked = !(ritual instanceof RitualMagnetic);
            helper.assertTrue(MinecraftForge.EVENT_BUS.post(new RitualEvent.RitualActivatedEvent(
                    null, owner, ritual, null, ItemStack.EMPTY, 1)) == blocked, "Activation: " + ritual);
            helper.assertTrue(MinecraftForge.EVENT_BUS.post(new RitualEvent.RitualRunEvent(
                    null, owner, ritual)) == blocked, "Running: " + ritual);
        }
        var data = StillBeatingHeartData.INSTANCE;
        var fragment = new ItemStack(ModItems.INSTANCE.getHEART_FRAGMENT().get(), 64);
        var grid = NonNullList.withSize(9, ItemStack.EMPTY);
        for (int i : new int[]{1, 3, 5, 7}) grid.set(i, fragment.copy());
        helper.assertTrue(craft(helper, grid).isEmpty(), "Loose fragments alone must not make a heart");
        grid.set(4, new ItemStack(Items.ROTTEN_FLESH));
        var base = craft(helper, grid);
        helper.assertTrue(base.is(ModItems.INSTANCE.getSTILL_BEATING_HEART().get()) && data.fragments(base) == 4,
                "Cross recipe must produce a four-fragment heart");
        grid.clear();
        grid.set(2, base);
        helper.assertTrue(craft(helper, grid).isEmpty(), "A lone heart must not convert");
        for (int i = 0; i < 9; i++) grid.set(i, base.copy());
        var merged = craft(helper, grid);
        helper.assertTrue(data.fragments(merged) == 36, "Nine hearts must retain all fragments");
        grid.clear();
        grid.set(2, merged);
        grid.set(3, fragment.copy());
        var upgraded = craft(helper, grid);
        helper.assertTrue(data.fragments(upgraded) == 37, "Single-fragment upgrade lost investment");
        grid.clear();
        grid.set(2, upgraded);
        grid.set(6, base);
        grid.set(8, fragment);
        var combined = craft(helper, grid);
        helper.assertTrue(data.fragments(combined) == 42, "Count each occupied slot once");
        grid.set(2, data.createWithFragments(Long.MAX_VALUE, base.getItem()));
        helper.assertTrue(craft(helper, grid).isEmpty(), "Overflow must reject the craft");

        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, ForgeRegistries.BLOCKS.getValue(ResourceLocation.fromNamespaceAndPath("bloodmagic", "altar")));
        var altar = (TileAltar) helper.getBlockEntity(pos);
        altar.setItem(0, combined);
        var saved = altar.saveWithFullMetadata();
        altar.removeItemNoUpdate(0);
        altar.load(saved);
        var returned = altar.removeItemNoUpdate(0);
        helper.assertTrue(returned.getCount() == 1 && data.fragments(returned) == 42, "Heart changed during reload");
        altar.sacrificialDaggerCall(100, true);
        helper.assertTrue(altar.getCurrentBlood() == 0, "A victim supplied LP");
        helper.runAfterDelay(10 - helper.getLevel().getGameTime() % 10, () -> {
            TileAltar.tick(helper.getLevel(), altar.getBlockPos(), altar.getBlockState(), altar);
            helper.assertTrue(altar.getCurrentBlood() == 0, "Empty altar generated on a heartbeat");
            altar.setItem(0, returned);
            TileAltar.tick(helper.getLevel(), altar.getBlockPos(), altar.getBlockState(), altar);
            helper.assertTrue(altar.getCurrentBlood() == 42, "One heartbeat must supply exactly 42 LP");
            helper.runAfterDelay(12, () -> {
                helper.assertTrue(altar.getCurrentBlood() > 42, "Loaded server altar did not tick automatically");
                helper.assertTrue(data.fragments(altar.getItem(0)) == 42, "Repeated ticks consumed the heart");
                int before = altar.getCurrentBlood();
                altar.sacrificialDaggerCall(100, false);
                helper.assertTrue(altar.getCurrentBlood() == before + 100, "Self-sacrifice stopped working");
                helper.succeed();
            });
        });
    }
}
