package com.goodcontent.perliferpgstats.common.network.packets

import com.goodcontent.perliferpgstats.common.data.StatsCap
import com.goodcontent.perliferpgstats.common.network.Network
import com.goodcontent.perliferpgstats.common.points.AutoAllocationPlan
import com.goodcontent.perliferpgstats.common.reload.RegistryState
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.network.NetworkEvent
import java.util.UUID
import java.util.function.Supplier

data class AutoPlanReceipt(val requestId: UUID, val accepted: Boolean)

/** Replaces a character's plan atomically. Invalid/replayed input has no side effects. */
data class C2SAutoAllocationPlan(val enabled: Boolean, val orderedIds: List<String>, val expectedRevision: Long, val requestId: UUID) {
    companion object {
        fun encode(msg: C2SAutoAllocationPlan, buf: FriendlyByteBuf) {
            buf.writeUUID(msg.requestId)
            buf.writeVarLong(msg.expectedRevision)
            buf.writeBoolean(msg.enabled)
            buf.writeVarInt(msg.orderedIds.size)
            msg.orderedIds.forEach(buf::writeUtf)
        }

        fun decode(buf: FriendlyByteBuf): C2SAutoAllocationPlan {
            val requestId = buf.readUUID()
            val expectedRevision = buf.readVarLong()
            val enabled = buf.readBoolean()
            val count = buf.readVarInt()
            val invalid = C2SAutoAllocationPlan(false, listOf("invalid"), expectedRevision, requestId)
            if (expectedRevision < 0 || count !in 0..AutoAllocationPlan.MAX_ENTRIES || count > buf.readableBytes()) return invalid
            val ids = List(count) { buf.readUtf(128) }
            return if (buf.isReadable) invalid else C2SAutoAllocationPlan(enabled, ids, expectedRevision, requestId)
        }

        fun handle(msg: C2SAutoAllocationPlan, ctx: Supplier<NetworkEvent.Context>) {
            val context = ctx.get()
            context.enqueueWork {
                val player: ServerPlayer = context.sender ?: return@enqueueWork
                if (player.server.playerList.getPlayer(player.uuid) !== player) return@enqueueWork
                val stats = StatsCap.get(player) ?: return@enqueueWork
                val admitted = RegistryState.activeSnapshot().mapKeys { it.key.toString() }.mapValues { it.value.maxPoints }
                val canonical = msg.orderedIds.mapNotNull { if (it.isEmpty()) "" else ResourceLocation.tryParse(it)?.toString() }
                val accepted = canonical.size == msg.orderedIds.size &&
                    AutoAllocationPlan.replace(stats, msg.enabled, canonical, admitted, msg.expectedRevision)
                Network.syncTo(player, AutoPlanReceipt(msg.requestId, accepted))
            }
            context.packetHandled = true
        }
    }
}
