package com.goodcontent.perliferpgstats.common.event;

import com.goodcontent.perliferpgstats.common.attribute.ModAttributes;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Consider beneficial effects non-curative only inside the native completed milk cure. */
public final class MilkPreservation {
    private record Cure(Object entity, Object stack) {}
    private static final ThreadLocal<Cure> MILK_CURE = new ThreadLocal<>();
    private MilkPreservation() {}

    public static boolean finishMilkCure(LivingEntity entity, ItemStack stack) {
        var attribute = entity instanceof ServerPlayer player
                ? player.getAttribute(ModAttributes.INSTANCE.getBENEFICIAL_EFFECT_DURATION().get()) : null;
        return withCure(entity, stack, attribute != null && attribute.getValue() > 0.0, () -> entity.curePotionEffects(stack));
    }

    public static boolean isCurative(LivingEntity entity, ItemStack stack, MobEffectInstance effect) {
        return !preserves(entity, stack, effect.getEffect().isBeneficial()) && effect.isCurativeItem(stack);
    }

    static boolean preserves(Object entity, Object stack, boolean beneficial) {
        Cure cure = MILK_CURE.get();
        return beneficial && cure != null && cure.entity == entity && cure.stack == stack;
    }

    static boolean withCure(Object entity, Object stack, boolean invested, BooleanSupplier cure) {
        Cure previous = MILK_CURE.get();
        if (invested) MILK_CURE.set(new Cure(entity, stack)); else MILK_CURE.remove();
        try { return cure.getAsBoolean(); }
        finally {
            if (previous == null) MILK_CURE.remove(); else MILK_CURE.set(previous);
        }
    }
}
