package com.goodcontent.perliferpgstats.common.config

import net.minecraftforge.common.ForgeConfigSpec
import net.minecraftforge.fml.ModList

/** Single server authority for final-death heart-fragment curve tuning. */
object HeartFragmentConfig {
    const val DEFAULT_ENTITLEMENT_SCALE = 4
    private val builder = ForgeConfigSpec.Builder()
    private val entitlementScaleValue = builder
        .comment("Multiplier for final-death heart fragments: floor(scale * (2^(level / 10) - 1)).")
        .defineInRange("heart_fragments.entitlement_scale", DEFAULT_ENTITLEMENT_SCALE, 1, 1_000_000)
    val SPEC: ForgeConfigSpec = builder.build()

    fun entitlementScale(): Int {
        if (!SPEC.isLoaded) {
            if (ModList.get() == null) return DEFAULT_ENTITLEMENT_SCALE // Plain JVM, no Forge environment.
            error("Heart fragment server config is not loaded")
        }
        return entitlementScaleValue.get().also { check(it in 1..1_000_000) { "Invalid heart fragment entitlement scale" } }
    }
}
