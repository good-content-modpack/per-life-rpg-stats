package com.goodcontent.perliferpgstats.common.network.packets

import com.goodcontent.perliferpgstats.client.cache.ClientCache
import com.goodcontent.perliferpgstats.client.ui.AllocationRecap
import io.netty.handler.codec.DecoderException
import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.fml.DistExecutor
import net.minecraftforge.network.NetworkDirection
import net.minecraftforge.network.NetworkEvent
import java.util.UUID
import java.util.function.Supplier

data class ManualAllocationReceipt(val requestId: UUID, val accepted: Boolean)

data class S2CAllocationResult(val deltas: Map<String, Int>, val manualReceipt: ManualAllocationReceipt? = null) {
    companion object {
        fun encode(msg: S2CAllocationResult, buf: FriendlyByteBuf) {
            buf.writeVarInt(msg.deltas.size)
            msg.deltas.forEach { (id, amount) -> buf.writeUtf(id); buf.writeVarInt(amount) }
            buf.writeBoolean(msg.manualReceipt != null)
            msg.manualReceipt?.let { buf.writeUUID(it.requestId); buf.writeBoolean(it.accepted) }
        }

        fun decode(buf: FriendlyByteBuf): S2CAllocationResult {
            val result = StatsWireBounds.readPositiveAllocations(buf)
            val receipt = if (buf.readBoolean()) ManualAllocationReceipt(buf.readUUID(), buf.readBoolean()) else null
            if (receipt != null && receipt.accepted != result.isNotEmpty()) throw DecoderException("Inconsistent manual allocation result")
            StatsWireBounds.requireFrameEnd(buf)
            return S2CAllocationResult(result, receipt)
        }

        fun handle(msg: S2CAllocationResult, contextSupplier: Supplier<NetworkEvent.Context>) {
            val context = contextSupplier.get()
            context.packetHandled = true
            if (context.direction != NetworkDirection.PLAY_TO_CLIENT) return
            context.enqueueWork {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT) { Runnable {
                    msg.manualReceipt?.let { ClientCache.manualReceipt = it }
                    if (msg.deltas.isNotEmpty()) AllocationRecap.accept(msg.deltas)
                } }
            }
        }
    }
}
