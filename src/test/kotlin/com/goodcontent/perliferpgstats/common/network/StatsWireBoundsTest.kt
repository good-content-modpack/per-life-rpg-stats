package com.goodcontent.perliferpgstats.common.network

import com.goodcontent.perliferpgstats.client.cache.ClientStatDef
import com.goodcontent.perliferpgstats.common.data.ManualAllocationStamp
import com.goodcontent.perliferpgstats.common.network.packets.AutoPlanReceipt
import com.goodcontent.perliferpgstats.common.network.packets.C2SApplyStats
import com.goodcontent.perliferpgstats.common.network.packets.C2SAutoAllocationPlan
import com.goodcontent.perliferpgstats.common.network.packets.ManualAllocationReceipt
import com.goodcontent.perliferpgstats.common.network.packets.S2CAllocationResult
import com.goodcontent.perliferpgstats.common.network.packets.S2CStatDefsSync
import com.goodcontent.perliferpgstats.common.network.packets.S2CStatsSync
import io.netty.buffer.Unpooled
import io.netty.handler.codec.DecoderException
import net.minecraft.network.FriendlyByteBuf
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class StatsWireBoundsTest {
    private inline fun packet(body: FriendlyByteBuf.() -> Unit) {
        val buf = FriendlyByteBuf(Unpooled.buffer())
        try { buf.body() } finally { buf.release() }
    }

    @Test fun `plain frame decoding bounds both definition and effect rosters`() {
        val power = ClientStatDef("per_life_rpg_stats:power", "stat.power", -1, emptyList(), "", -1)
        packet {
            val expected = S2CStatDefsSync(listOf(power))
            S2CStatDefsSync.encode(expected, this)
            assertEquals(expected, S2CStatDefsSync.decode(this))
        }
        for (inventoryCount in listOf(-1, 6, 2)) packet {
            writeVarInt(inventoryCount)
            assertFailsWith<DecoderException> { S2CStatDefsSync.decode(this) }
        }
        for (effectCount in listOf(-1, 65, 1)) packet {
            writeVarInt(1)
            writeUtf(power.id)
            writeUtf(power.nameKey)
            writeVarInt(power.maxPoints)
            writeUtf(power.icon)
            writeVarInt(power.color)
            writeVarInt(effectCount)
            assertFailsWith<DecoderException> { S2CStatDefsSync.decode(this) }
        }
    }

    @Test fun `allocation result rejects duplicate entries instead of accepting last value`() {
        packet {
            writeVarInt(2)
            repeat(2) { writeUtf("per_life_rpg_stats:power"); writeVarInt(1) }
            assertFailsWith<DecoderException> { S2CAllocationResult.decode(this) }
        }
        val id = UUID.randomUUID()
        for (expected in listOf(
            S2CAllocationResult(mapOf("per_life_rpg_stats:power" to 2)),
            S2CAllocationResult(mapOf("per_life_rpg_stats:power" to 2), ManualAllocationReceipt(id, true)),
            S2CAllocationResult(emptyMap(), ManualAllocationReceipt(id, false))
        )) packet {
            S2CAllocationResult.encode(expected, this)
            assertEquals(expected, S2CAllocationResult.decode(this))
        }
        packet {
            S2CAllocationResult.encode(S2CAllocationResult(emptyMap(), ManualAllocationReceipt(id, true)), this)
            assertFailsWith<DecoderException> { S2CAllocationResult.decode(this) }
        }
    }

    @Test fun `maximum size plans retain gaps and cursor without truncating the frame`() {
        for (slots in listOf(64, 65, 256)) packet {
            val plan = List(slots) { if (it == slots - 1) "per_life_rpg_stats:power" else "" }
            val expected = S2CStatsSync(1, 2, mapOf("per_life_rpg_stats:power" to 2), true, plan, slots - 1,
                autoAllocationRevision = 19L, planReceipt = AutoPlanReceipt(UUID.randomUUID(), false),
                manualBasis = ManualAllocationStamp(UUID.randomUUID(), 7))
            S2CStatsSync.encode(expected, this)
            assertEquals(expected, S2CStatsSync.decode(this))
            assertEquals(0, readableBytes())
        }
        packet {
            S2CStatsSync.encode(S2CStatsSync(1, 2, emptyMap(), true, List(257) { "" }, 0), this)
            assertFailsWith<DecoderException> { S2CStatsSync.decode(this) }
        }
    }

    @Test fun `requests reject an otherwise valid prefix with unread trailing data`() {
        val manual = C2SApplyStats(mapOf("per_life_rpg_stats:power" to 2), ManualAllocationStamp(UUID.randomUUID(), 4), UUID.randomUUID())
        packet {
            C2SApplyStats.encode(manual, this)
            assertEquals(manual, C2SApplyStats.decode(this))
        }
        packet {
            C2SApplyStats.encode(manual, this)
            writeByte(0)
            val refused = C2SApplyStats.decode(this)
            assertEquals(-1, refused.requested[""])
            assertEquals(manual.requestId, refused.requestId)
        }
        packet {
            val request = UUID.randomUUID()
            C2SAutoAllocationPlan.encode(C2SAutoAllocationPlan(false, emptyList(), 2L, request), this)
            writeByte(0)
            val refused = C2SAutoAllocationPlan.decode(this)
            assertEquals(listOf("invalid"), refused.orderedIds)
            assertEquals(request, refused.requestId)
        }
    }
}
