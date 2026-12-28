package com.goodcontent.perliferpgstats.common.reload

import com.goodcontent.perliferpgstats.RpgStatsMod
import com.goodcontent.perliferpgstats.common.attribute.StatAttributeProjector
import com.goodcontent.perliferpgstats.common.config.json.AttributeEffect
import com.goodcontent.perliferpgstats.common.config.json.CurveDef
import com.goodcontent.perliferpgstats.common.config.json.StatDefinition
import com.goodcontent.perliferpgstats.common.config.json.StatEffect
import com.goodcontent.perliferpgstats.common.network.Network
import com.goodcontent.perliferpgstats.common.network.packets.S2CStatDefsSync
import com.goodcontent.perliferpgstats.common.network.packets.StatsWireBounds
import com.goodcontent.perliferpgstats.common.salience.AspectIdentity
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener
import net.minecraft.util.profiling.ProfilerFiller
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraftforge.server.ServerLifecycleHooks
import org.apache.logging.log4j.LogManager

class StatReloadListener : SimpleJsonResourceReloadListener(GSON, "stats") {

    override fun apply(
        objects: MutableMap<ResourceLocation, JsonElement>,
        resourceManager: ResourceManager,
        profiler: ProfilerFiller
    ) {
        val parsed = try {
            installDefinitions(objects)
        } catch (error: RuntimeException) {
            // Never publish/reproject a partial roster on a malformed resource reload.
            LOGGER.error("Rejected stat reload; retaining the previous complete definition snapshot", error)
            return
        }
        val server = ServerLifecycleHooks.getCurrentServer()
        if (server != null) {
            server.execute {
                broadcastDefsAndReapply(server)
            }
        }
        LOGGER.info("Loaded ${parsed.size} stat definitions.")
    }

    internal fun installDefinitions(objects: Map<ResourceLocation, JsonElement>): Map<ResourceLocation, StatDefinition> {
        val parsed = mutableMapOf<ResourceLocation, StatDefinition>()
        for ((id, element) in objects) {
            // Old bundled/datapack definitions cannot resurrect a sixth Life choice.
            if (AspectIdentity.fromStatId(id.toString()) == null) {
                LOGGER.warn("Ignoring noncanonical Life stat $id (five-choice roster is fixed)")
                continue
            }
            try {
                parsed[id] = parseStat(id, element.asJsonObject)
            } catch (error: RuntimeException) {
                throw IllegalArgumentException("Invalid stat definition $id", error)
            }
        }
        return parsed.entries.sortedWith(compareBy({ it.value.order }, { it.key.toString() }))
            .associate { it.key to it.value }.let(RegistryState::set)
    }

    private fun finiteNumber(obj: JsonObject, field: String, omitted: Double): Double {
        val value = obj.get(field) ?: return omitted
        require(value.isJsonPrimitive && value.asJsonPrimitive.isNumber) { "Curve field $field is not numeric" }
        return value.asDouble.also { require(it.isFinite()) { "Curve field $field must be finite when supplied" } }
    }

    private fun broadcastDefsAndReapply(server: MinecraftServer) {
        val defs = RegistryState.activeSnapshot().values.toList()
        for (p in server.playerList.players) {
            Network.sendTo(p, S2CStatDefsSync.fromDefs(defs, p.attributes))
            StatAttributeProjector.reapply(p)
            Network.syncTo(p)
        }
    }

    private fun parseStat(id: ResourceLocation, obj: JsonObject): StatDefinition {
        val nameKey = obj.get("name_key")?.asString ?: "stat.${RpgStatsMod.MODID}.${id.path}"
        val order = obj.get("order")?.asInt ?: 0
        val maxPoints = obj.get("max_points")?.asInt ?: -1
        val icon = obj.get("icon")?.asString ?: ""
        val color = obj.get("color")?.asString ?: "#FFFFFF"
        require(nameKey.length <= StatsWireBounds.MAX_FIELD && icon.length <= StatsWireBounds.MAX_FIELD && maxPoints >= -1) {
            "Stat definition exceeds wire field limits"
        }

        val effects = mutableListOf<StatEffect>()
        val effArr = obj.getAsJsonArray("effects")
        if (effArr != null) {
            require(effArr.size() <= StatsWireBounds.MAX_EFFECTS_PER_STAT) { "Too many stat effects" }
            val targets = HashSet<ResourceLocation>()
            for ((index, e) in effArr.withIndex()) {
                val eo = e.asJsonObject
                val type = eo.get("type")?.asString?.lowercase() ?: continue
                if (type == "attribute") {
                    val attrId = ResourceLocation.tryParse(eo.get("attribute")?.asString ?: "")?.takeIf { it.path.isNotEmpty() }
                        ?: continue
                    require(attrId.toString().length <= StatsWireBounds.MAX_FIELD) { "Attribute ID exceeds wire field limits" }
                    require(targets.add(attrId)) { "Duplicate attribute $attrId in effect row $index" }
                    val opStr = eo.get("operation")?.let {
                        require(it.isJsonPrimitive && it.asJsonPrimitive.isString) { "Operation must be text in effect row $index" }
                        it.asString.lowercase()
                    } ?: "add"
                    val op = when (opStr) {
                        "add", "addition" -> AttributeModifier.Operation.ADDITION
                        "multiply_base" -> AttributeModifier.Operation.MULTIPLY_BASE
                        "multiply_total" -> AttributeModifier.Operation.MULTIPLY_TOTAL
                        else -> throw IllegalArgumentException("Unknown operation '$opStr' in effect row $index")
                    }
                    val curveObj = eo.getAsJsonObject("curve") ?: JsonObject()
                    val curve = CurveDef(
                        type = curveObj.get("type")?.asString ?: "hyperbola",
                        cap = finiteNumber(curveObj, "cap", 0.0),
                        k = finiteNumber(curveObj, "k", 1.0),
                        perPoint = finiteNumber(curveObj, "per_point", 0.0),
                        min = finiteNumber(curveObj, "min", Double.NEGATIVE_INFINITY),
                        max = finiteNumber(curveObj, "max", Double.POSITIVE_INFINITY)
                    )
                    require(curve.type.length <= StatsWireBounds.MAX_CURVE_TYPE) { "Curve type exceeds wire field limits" }
                    val isPrimary = eo.get("is_primary")?.asBoolean ?: true
                    val requiredMod = eo.get("requires_mod")?.asString?.takeIf(String::isNotBlank)
                    val displayAsPercent = eo.get("display_as_percent")?.asBoolean
                        ?: (op != AttributeModifier.Operation.ADDITION)
                    effects += AttributeEffect(attrId, op, curve, isPrimary, requiredMod, displayAsPercent)
                }
            }
        }

        return StatDefinition(
            id = id,
            nameKey = nameKey,
            order = order,
            maxPoints = maxPoints,
            effects = effects,
            icon = icon,
            color = color
        )
    }

    companion object {
        private val LOGGER = LogManager.getLogger("RPGStats/Reload")
        private val GSON = Gson()
    }
}
