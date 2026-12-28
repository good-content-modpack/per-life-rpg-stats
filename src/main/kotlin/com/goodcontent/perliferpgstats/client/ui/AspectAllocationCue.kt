package com.goodcontent.perliferpgstats.client.ui

import com.goodcontent.perliferpgstats.common.salience.AspectIdentity
import com.goodcontent.perliferpgstats.common.sound.ModSounds
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance

/** The same existing allocation cue and gain for gameplay and any review UI. */
object AspectAllocationCue {
    const val VOLUME = .25f
    const val PITCH = 1f

    fun play(minecraft: Minecraft?, aspect: AspectIdentity) {
        minecraft?.soundManager?.play(SimpleSoundInstance.forUI(ModSounds.forAspect(aspect), PITCH, VOLUME))
    }
}
