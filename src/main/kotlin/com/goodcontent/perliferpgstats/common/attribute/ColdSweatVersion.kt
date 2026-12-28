package com.goodcontent.perliferpgstats.common.attribute

import net.minecraftforge.fml.ModList

/** The checked Cold Sweat API artifact is optional, but not interchangeable with an unverified version. */
internal object ColdSweatVersion {
    const val MOD_ID = "cold_sweat"
    const val PINNED_VERSION = "2.4.5" // CurseForge file 9391559, the compile and active pack provider.

    fun installed(): String? = ModList.get().getModContainerById(MOD_ID).orElse(null)?.modInfo?.version?.toString()

    fun supported(version: String?): Boolean = version == PINNED_VERSION

    fun registerIfSupported(version: String?, register: () -> Unit, incompatible: (String) -> Unit) {
        when {
            supported(version) -> register()
            version != null -> incompatible(version)
        }
    }
}
