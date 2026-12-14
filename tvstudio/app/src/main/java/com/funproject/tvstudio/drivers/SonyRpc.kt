package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.capability.Opt
import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.Net.send
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class SonyRpcError(val code: Int, message: String) : IOException("Sony error $code: $message")

/**
 * Sony's JSON-RPC-over-HTTP dialect, shared by the BRAVIA REST API (/sony/<service> on :80)
 * and the Audio Control API on soundbars/AVRs (/sony/<service> on :10000 or :54480).
 * Settings services answer [ [ {target, currentValue, candidate:[...]}, ... ] ].
 */
class SonyRpc(private val base: String, private val headers: () -> Map<String, String>) {
    private val ids = AtomicInteger(1)

    suspend fun call(service: String, method: String, version: String = "1.0", params: JsonElement = buildJsonArray { }): JsonArray {
        val body = buildJsonObject {
            put("method", method); put("id", ids.getAndIncrement()); put("version", version)
            put("params", params)
        }
        val (code, text) = Net.plain.send("POST", "$base/sony/$service", body.toString(), Net.JSON_TYPE, headers(), allowError = true)
        if (code == 403 || code == 401) throw SonyRpcError(40100, "Authentication required (pre-shared key)")
        if (code >= 400) throw IOException("HTTP $code from /sony/$service")
        val o = Net.json.parseToJsonElement(text).jsonObject
        (o["error"] as? JsonArray)?.let { e ->
            val c = (e.getOrNull(0) as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: -1
            throw SonyRpcError(c, (e.getOrNull(1) as? JsonPrimitive)?.contentOrNull ?: "unknown")
        }
        return o["result"] as? JsonArray ?: JsonArray(emptyList())
    }

    /** Fetch every setting a settings-getter knows about, keyed by target. */
    suspend fun settings(service: String, getter: String, version: String): Map<String, JsonObject> {
        val res = call(service, getter, version, buildJsonArray { add(buildJsonObject { put("target", "") }) })
        val list = res.firstOrNull() as? JsonArray ?: return emptyMap()
        return list.mapNotNull { it as? JsonObject }.mapNotNull { o -> o.str("target")?.let { it to o } }.toMap()
    }

    suspend fun setSetting(service: String, setter: String, version: String, target: String, value: String) {
        call(service, setter, version, buildJsonArray {
            add(buildJsonObject {
                put("settings", buildJsonArray { add(buildJsonObject { put("target", target); put("value", value) }) })
            })
        })
    }

    companion object {
        /** Turn a Sony settings entry's candidate list into a ValueSpec. */
        fun specOf(entry: JsonObject): ValueSpec? {
            val cands = (entry["candidate"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: return null
            if (cands.isEmpty()) return null
            val first = cands.first()
            if (first.containsKey("min") && first.containsKey("max")) {
                return ValueSpec("range", min = first.str("min")?.toDoubleOrNull(), max = first.str("max")?.toDoubleOrNull(), step = first.str("step")?.toDoubleOrNull() ?: 1.0)
            }
            val opts = cands.filter { it.str("isAvailable") != "false" }.mapNotNull { c ->
                val v = c.str("value") ?: return@mapNotNull null
                Opt(v, c.str("title")?.takeIf { it.isNotBlank() } ?: prettify(v))
            }
            if (opts.map { it.value }.toSet() == setOf("on", "off")) return ValueSpec("toggle", on = "on", off = "off")
            return ValueSpec("enum", options = opts)
        }

        fun prettify(v: String) = v.replace(Regex("([a-z])([A-Z])"), "$1 $2").replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}
