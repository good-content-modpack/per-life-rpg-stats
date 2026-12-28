package com.goodcontent.perliferpgstats.common.network.packets

import com.goodcontent.perliferpgstats.client.cache.ClientCache
import com.goodcontent.perliferpgstats.client.cache.ClientCurveDef
import com.goodcontent.perliferpgstats.client.cache.ClientEffectDef
import com.goodcontent.perliferpgstats.client.cache.ClientStatDef
import com.goodcontent.perliferpgstats.common.config.json.AttributeEffect
import com.goodcontent.perliferpgstats.common.config.json.CurveDef
import com.goodcontent.perliferpgstats.common.config.json.StatDefinition
import com.goodcontent.perliferpgstats.common.attribute.EffectAvailability
import com.goodcontent.perliferpgstats.common.salience.AspectIdentity
import io.netty.handler.codec.DecoderException
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.ai.attributes.AttributeMap
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.fml.DistExecutor
import net.minecraftforge.network.NetworkDirection
import net.minecraftforge.network.NetworkEvent
import java.util.function.Supplier

data class S2CStatDefsSync(
    val defs: List<ClientStatDef>
) {
    companion object {
        private fun parseColor(hex: String): Int {
            return try {
                val cleanHex = hex.removePrefix("#")
                val rgb = cleanHex.toInt(16)
                // Add full alpha channel (0xFF) to the front for ARGB format
                0xFF000000.toInt() or rgb
            } catch (e: Exception) {
                0xFFFFFFFF.toInt() // White with full alpha
            }
        }

        fun fromDefs(defs: List<StatDefinition>, attributes: AttributeMap): S2CStatDefsSync =
            fromDefs(defs) { EffectAvailability.isAvailable(it, attributes) }

        internal fun fromDefs(defs: List<StatDefinition>, available: (AttributeEffect) -> Boolean): S2CStatDefsSync {
            val list = defs.map { d ->
                val effs = d.effects.mapNotNull { e ->
                    if (e is AttributeEffect) {
                        ClientEffectDef(
                            attributeId = e.attributeId.toString(),
                            operation = e.operation.ordinal,
                            curve = ClientCurveDef(
                                type = e.curve.type,
                                cap = e.curve.cap,
                                k = e.curve.k,
                                perPoint = e.curve.perPoint,
                                min = e.curve.min,
                                max = e.curve.max
                            ),
                            isPrimary = e.isPrimary,
                            displayAsPercent = e.displayAsPercent,
                            available = available(e)
                        )
                    } else null
                }
                ClientStatDef(
                    id = d.id.toString(),
                    nameKey = d.nameKey,
                    maxPoints = d.maxPoints,
                    effects = effs,
                    icon = d.icon,
                    color = parseColor(d.color)
                )
            }
            return S2CStatDefsSync(list)
        }

        fun encode(msg: S2CStatDefsSync, buf: FriendlyByteBuf) {
            buf.writeVarInt(msg.defs.size)
            msg.defs.forEach { d ->
                buf.writeUtf(d.id)
                buf.writeUtf(d.nameKey)
                buf.writeVarInt(d.maxPoints)
                buf.writeUtf(d.icon)
                buf.writeVarInt(d.color)
                buf.writeVarInt(d.effects.size)
                d.effects.forEach { e ->
                    buf.writeUtf(e.attributeId)
                    buf.writeVarInt(e.operation)
                    buf.writeBoolean(e.isPrimary)
                    buf.writeBoolean(e.displayAsPercent)
                    buf.writeBoolean(e.available)
                    buf.writeUtf(e.curve.type)
                    buf.writeDouble(e.curve.cap)
                    buf.writeDouble(e.curve.k)
                    buf.writeDouble(e.curve.perPoint)
                    buf.writeDouble(e.curve.min)
                    buf.writeDouble(e.curve.max)
                }
            }
        }

        fun decode(buf: FriendlyByteBuf): S2CStatDefsSync {
            // Six single-byte minima per definition; 46 per effect before UTF contents.
            val n = StatsWireBounds.readCount(buf, StatsWireBounds.statCount, 6, "stat definition")
            val list = ArrayList<ClientStatDef>(n)
            val seen = HashSet<String>(n)
            repeat(n) {
                val id = buf.readUtf(StatsWireBounds.MAX_FIELD)
                if (AspectIdentity.fromStatId(id) == null || !seen.add(id)) throw DecoderException("Invalid or repeated stat definition")
                val nameKey = buf.readUtf(StatsWireBounds.MAX_FIELD)
                val maxPoints = buf.readVarInt()
                if (maxPoints < -1) throw DecoderException("Invalid stat point limit")
                val icon = buf.readUtf(StatsWireBounds.MAX_FIELD)
                val color = buf.readVarInt()
                val eN = StatsWireBounds.readCount(buf, StatsWireBounds.MAX_EFFECTS_PER_STAT, 46, "stat effect")
                val effs = ArrayList<ClientEffectDef>(eN)
                val targets = HashSet<ResourceLocation>(eN)
                repeat(eN) {
                    val attr = buf.readUtf(StatsWireBounds.MAX_FIELD)
                    val parsedAttr = ResourceLocation.tryParse(attr)
                    val op = buf.readVarInt()
                    if (parsedAttr == null || parsedAttr.path.isEmpty() || op !in AttributeModifier.Operation.entries.indices || !targets.add(parsedAttr)) {
                        throw DecoderException("Invalid or repeated attribute effect")
                    }
                    val isPrimary = buf.readBoolean()
                    val displayAsPercent = buf.readBoolean()
                    val available = buf.readBoolean()
                    val t = buf.readUtf(StatsWireBounds.MAX_CURVE_TYPE)
                    val cap = buf.readDouble()
                    val k = buf.readDouble()
                    val per = buf.readDouble()
                    val min = buf.readDouble()
                    val max = buf.readDouble()
                    try { CurveDef(t, cap, k, per, min, max) }
                    catch (error: IllegalArgumentException) { throw DecoderException("Invalid stat effect curve", error) }
                    effs += ClientEffectDef(
                        attr,
                        op,
                        ClientCurveDef(t, cap, k, per, min, max),
                        isPrimary,
                        displayAsPercent,
                        available
                    )
                }
                list += ClientStatDef(id, nameKey, maxPoints, effs, icon, color)
            }
            StatsWireBounds.requireFrameEnd(buf)
            return S2CStatDefsSync(list)
        }

        fun handle(msg: S2CStatDefsSync, ctx: Supplier<NetworkEvent.Context>) {
            val context = ctx.get()
            context.packetHandled = true
            if (context.direction != NetworkDirection.PLAY_TO_CLIENT) return
            context.enqueueWork {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT) {
                    Runnable {
                        ClientCache.defs = msg.defs
                    }
                }
            }
        }
    }
}
