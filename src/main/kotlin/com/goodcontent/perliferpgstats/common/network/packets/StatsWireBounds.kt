package com.goodcontent.perliferpgstats.common.network.packets

import com.goodcontent.perliferpgstats.common.salience.AspectIdentity
import io.netty.handler.codec.DecoderException
import net.minecraft.network.FriendlyByteBuf

internal object StatsWireBounds {
    const val MAX_FIELD = 256
    const val MAX_EFFECTS_PER_STAT = 64
    const val MAX_CURVE_TYPE = 32
    val statCount: Int get() = AspectIdentity.entries.size

    fun readCount(buf: FriendlyByteBuf, maximum: Int, minimumBytesPerRow: Int, field: String): Int {
        val count = buf.readVarInt()
        if (count !in 0..maximum || count > buf.readableBytes() / minimumBytesPerRow) {
            throw DecoderException("Invalid $field count: $count")
        }
        return count
    }

    fun requireFrameEnd(buf: FriendlyByteBuf) {
        if (buf.isReadable) throw DecoderException("Unexpected trailing stats packet data")
    }

    fun readPositiveAllocations(buf: FriendlyByteBuf): Map<String, Int> {
        val n = readCount(buf, statCount, 2, "allocation")
        val result = LinkedHashMap<String, Int>(n)
        repeat(n) {
            val id = buf.readUtf(MAX_FIELD)
            val points = buf.readVarInt()
            if (AspectIdentity.fromStatId(id) == null || points <= 0 || result.putIfAbsent(id, points) != null) {
                throw DecoderException("Invalid or repeated allocation row")
            }
        }
        return result
    }
}
