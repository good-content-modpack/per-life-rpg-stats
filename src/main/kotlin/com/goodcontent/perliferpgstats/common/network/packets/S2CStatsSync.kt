package com.goodcontent.perliferpgstats.common.network.packets

import com.goodcontent.perliferpgstats.client.cache.ClientCache
import com.goodcontent.perliferpgstats.client.cache.ClientStatsSnapshot
import com.goodcontent.perliferpgstats.common.data.ManualAllocationStamp
import com.goodcontent.perliferpgstats.common.points.AutoAllocationPlan
import io.netty.handler.codec.DecoderException
import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.fml.DistExecutor
import net.minecraftforge.network.NetworkDirection
import net.minecraftforge.network.NetworkEvent
import java.util.function.Supplier

data class S2CStatsSync(
    val unspent: Int,
    val lifePeak: Int,
    val allocations: Map<String, Int>,
    val autoAllocationEnabled: Boolean,
    val autoAllocationPlan: List<String>,
    val autoAllocationCursor: Int,
    val autoAllocationRevision: Long = 0L,
    val planReceipt: AutoPlanReceipt? = null,
    val manualBasis: ManualAllocationStamp? = null
) {
    companion object {
        fun encode(msg: S2CStatsSync, buf: FriendlyByteBuf) {
            buf.writeVarInt(msg.unspent)
            buf.writeVarInt(msg.lifePeak)
            buf.writeVarInt(msg.allocations.size)
            msg.allocations.forEach { (k, v) ->
                buf.writeUtf(k)
                buf.writeVarInt(v)
            }
            buf.writeBoolean(msg.autoAllocationEnabled)
            buf.writeVarInt(msg.autoAllocationPlan.size)
            msg.autoAllocationPlan.forEach(buf::writeUtf)
            buf.writeVarInt(msg.autoAllocationCursor)
            buf.writeVarLong(msg.autoAllocationRevision)
            buf.writeBoolean(msg.planReceipt != null)
            msg.planReceipt?.let { buf.writeUUID(it.requestId); buf.writeBoolean(it.accepted) }
            buf.writeBoolean(msg.manualBasis != null)
            msg.manualBasis?.let { buf.writeUUID(it.epoch); buf.writeVarLong(it.revision) }
        }

        fun decode(buf: FriendlyByteBuf): S2CStatsSync {
            val unspent = buf.readVarInt()
            val lifePeak = buf.readVarInt()
            val map = StatsWireBounds.readPositiveAllocations(buf)
            val enabled = buf.readBoolean()
            val size = StatsWireBounds.readCount(buf, AutoAllocationPlan.MAX_ENTRIES, 1, "auto-allocation plan")
            val plan = List(size) { buf.readUtf(128) }
            val cursor = buf.readVarInt()
            val revision = buf.readVarLong()
            val receipt = if (buf.readBoolean()) AutoPlanReceipt(buf.readUUID(), buf.readBoolean()) else null
            val basis = if (buf.readBoolean()) ManualAllocationStamp(buf.readUUID(), buf.readVarLong()) else null
            if (unspent < 0 || lifePeak < 0 || cursor < 0 || revision < 0 || (basis != null && basis.revision <= 0)) {
                throw DecoderException("Invalid stat snapshot counters")
            }
            StatsWireBounds.requireFrameEnd(buf)
            return S2CStatsSync(unspent, lifePeak, map, enabled, plan, cursor, revision, receipt, basis)
        }

        fun handle(msg: S2CStatsSync, ctx: Supplier<NetworkEvent.Context>) {
            val context = ctx.get()
            context.packetHandled = true
            if (context.direction != NetworkDirection.PLAY_TO_CLIENT) return
            context.enqueueWork {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT) {
                    Runnable {
                        ClientCache.stats = ClientStatsSnapshot(msg.unspent, msg.lifePeak, msg.allocations,
                            msg.autoAllocationEnabled, msg.autoAllocationPlan, msg.autoAllocationCursor, msg.autoAllocationRevision,
                            msg.manualBasis)
                        msg.planReceipt?.let { ClientCache.planReceipt = it }
                    }
                }
            }
        }
    }
}
