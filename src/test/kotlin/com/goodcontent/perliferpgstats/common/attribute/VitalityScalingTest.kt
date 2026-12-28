package com.goodcontent.perliferpgstats.common.attribute

import com.goodcontent.perliferpgstats.TestMinecraftBootstrap
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.effect.MobEffectCategory
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals

class VitalityScalingTest {
    @Test fun `neutral category never reads harmful or beneficial modifiers`() {
        assertEquals(0.0, VitalityScaling.adjustment(MobEffectCategory.NEUTRAL,
            { error("neutral queried beneficial") }, { error("neutral queried harmful") }))
        assertEquals(-0.25, VitalityScaling.adjustment(MobEffectCategory.HARMFUL,
            { error("harmful queried beneficial") }, { 0.25 }))
        assertEquals(0.25, VitalityScaling.adjustment(MobEffectCategory.BENEFICIAL,
            { 0.25 }, { error("beneficial queried harmful") }))
    }
    @Test
    fun `duration copy preserves hidden effect curatives and separate visual flags`() {
        TestMinecraftBootstrap.bootstrap()
        val hidden = MobEffectInstance(MobEffects.MOVEMENT_SPEED, 160, 1, true, false, true)
        val original = MobEffectInstance(MobEffects.MOVEMENT_SPEED, 80, 2, false, true, false, hidden, Optional.empty())
        original.setCurativeItems(listOf(ItemStack(Items.HONEY_BOTTLE)))

        val expected = original.save(CompoundTag()).also { it.putInt("Duration", 120) }
        val copied = VitalityScaling.withDuration(original, 120) { effect -> if (effect === original) hidden else null }

        assertEquals(expected, copied.save(CompoundTag()))
        assertEquals(80, original.duration)
    }

    @Test
    fun `native amplifiers are not narrowed to the signed saved byte in visible or hidden effects`() {
        TestMinecraftBootstrap.bootstrap()
        for (amplifier in listOf(127, 128, 255, 1024)) {
            val hidden = MobEffectInstance(MobEffects.MOVEMENT_SPEED, 160, 255, true, false, true)
            val original = MobEffectInstance(MobEffects.MOVEMENT_SPEED, 80, amplifier, false, true, false, hidden, Optional.empty())
            val copied = VitalityScaling.withDuration(original, 120) { effect -> if (effect === original) hidden else null }
            assertEquals(amplifier, copied.amplifier)
            assertEquals(120, copied.duration)
            assertEquals(80, original.duration)
            val savedHidden = copied.save(CompoundTag()).getCompound("HiddenEffect")
            assertEquals(255.toByte(), savedHidden.getByte("Amplifier"))
            assertEquals(160, savedHidden.getInt("Duration"))
        }
    }
}
