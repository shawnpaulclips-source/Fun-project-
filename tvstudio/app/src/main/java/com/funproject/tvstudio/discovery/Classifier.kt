package com.funproject.tvstudio.discovery

import android.net.nsd.NsdServiceInfo
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.Net.getText
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Maps whatever a device advertises (UPnP description, mDNS TXT, open ports) to a platform id. */
object Classifier {
    val PROBE_PORTS = listOf(8060, 3001, 3000, 8002, 8001, 6466, 7345, 9000, 1926, 1925, 55000, 36669, 1400, 60128, 10000, 8090, 9741, 23, 5555, 1255)

    fun fromUpnp(manufacturer: String, model: String, friendly: String, xml: String, server: String): Pair<String, String> {
        val m = manufacturer.lowercase(); val all = "$m $model $friendly $server".lowercase()
        return when {
            "sonos" in m -> "sonos" to "audio"
            "samsung" in m && ("soundbar" in all || model.startsWith("HW-")) -> "samsung_soundbar" to "audio"
            "samsung" in m && ("tizen" in server.lowercase() || "remotecontrolreceiver" in xml.lowercase() || "tv" in all) -> "samsung_tizen" to "tv"
            "lg electronics" in m && ("webos" in all || "tv" in all) -> "lg_webos" to "tv"
            "sony" in m && ("bravia" in all || "scalarwebapi" in xml.lowercase()) && ("tv" in all || "bravia" in all) -> "sony_bravia" to "tv"
            "sony" in m && ("ht-" in all || "str-" in all) -> "sony_audio" to "audio"
            "panasonic" in m && ("viera" in all || "p00remotecontroller" in xml.lowercase() || "tv" in all) -> "panasonic" to "tv"
            ("denon" in m || "marantz" in m) -> "denon_marantz" to "audio"
            "yamaha" in m -> "yamaha_musiccast" to "audio"
            ("onkyo" in m || "pioneer" in m || "integra" in m) -> "onkyo_pioneer" to "audio"
            "bose" in m -> "bose" to "audio"
            "philips" in m || "tp vision" in m -> "philips" to "tv"
            "vizio" in m && ("sb" in model.lowercase() || "soundbar" in all) -> "vizio_soundbar" to "audio"
            "vizio" in m -> "vizio" to "tv"
            "hisense" in m -> "hisense_vidaa" to "tv"
            "tcl" in m -> "tcl" to "tv"
            "amazon" in m -> "fire_tv" to "tv"
            else -> "unknown" to "tv"
        }
    }

    fun fromMdns(type: String, info: NsdServiceInfo): Found? {
        @Suppress("DEPRECATION") val host = info.host?.hostAddress ?: return null
        val txt = info.attributes.mapValues { (_, v) -> v?.decodeToString().orEmpty() }
        return when (type) {
            "_androidtvremote2._tcp." -> {
                val name = info.serviceName
                val model = txt["md"]
                val platform = when {
                    name.contains("bravia", true) || model?.contains("bravia", true) == true -> "sony_bravia"
                    name.contains("tcl", true) -> "tcl"
                    name.contains("philips", true) -> "philips"
                    name.contains("hisense", true) -> "android_tv"
                    name.contains("chromecast", true) || name.contains("google tv", true) || model?.contains("chromecast", true) == true -> "google_tv"
                    else -> "android_tv"
                }
                Found(host, name, platform, "tv", model, mac = txt["bt"], via = setOf("mdns"))
            }
            "_googlecast._tcp." -> {
                val model = txt["md"].orEmpty()
                val fn = txt["fn"] ?: info.serviceName
                val platform = when {
                    model.contains("Chromecast", true) || model.contains("Google TV", true) -> "google_tv"
                    model.contains("BRAVIA", true) -> "sony_bravia"
                    model.contains("TCL", true) -> "tcl"
                    model.contains("Philips", true) -> "philips"
                    model.contains("Vizio", true) || fn.contains("vizio", true) -> "vizio"
                    model.contains("Sonos", true) -> return null
                    else -> "unknown"
                }
                Found(host, fn, platform, if (platform == "unknown") "tv" else "tv", model.ifBlank { null }, via = setOf("mdns"))
            }
            "_sonos._tcp." -> Found(host, info.serviceName.substringAfter('@').ifBlank { "Sonos" }, "sonos", "audio", via = setOf("mdns"))
            "_amzn-wplay._tcp." -> Found(host, txt["n"] ?: info.serviceName, "fire_tv", "tv", txt["md"], via = setOf("mdns"))
            "_airplay._tcp." -> {
                val model = txt["model"].orEmpty()
                when {
                    model.startsWith("Sonos", true) -> Found(host, info.serviceName, "sonos", "audio", model, via = setOf("mdns"))
                    txt["manufacturer"]?.contains("LG", true) == true -> Found(host, info.serviceName, "lg_webos", "tv", model, via = setOf("mdns"))
                    txt["manufacturer"]?.contains("Samsung", true) == true -> Found(host, info.serviceName, "samsung_tizen", "tv", model, via = setOf("mdns"))
                    txt["manufacturer"]?.contains("Sony", true) == true -> Found(host, info.serviceName, "sony_bravia", "tv", model, via = setOf("mdns"))
                    txt["manufacturer"]?.contains("Vizio", true) == true -> Found(host, info.serviceName, "vizio", "tv", model, via = setOf("mdns"))
                    txt["manufacturer"]?.contains("Roku", true) == true -> Found(host, info.serviceName, "roku", "tv", model, via = setOf("mdns"))
                    txt["manufacturer"]?.contains("Denon", true) == true || txt["manufacturer"]?.contains("Marantz", true) == true ->
                        Found(host, info.serviceName, "denon_marantz", "audio", model, via = setOf("mdns"))
                    txt["manufacturer"]?.contains("Yamaha", true) == true -> Found(host, info.serviceName, "yamaha_musiccast", "audio", model, via = setOf("mdns"))
                    else -> null
                }
            }
            else -> null
        }
    }

    /** Port fingerprints, confirmed with one cheap identifying request where one exists. */
    suspend fun fromPorts(host: String, open: Set<Int>): Found? {
        fun f(platform: String, kind: String, name: String, model: String? = null, extra: Map<String, String> = emptyMap()) =
            Found(host, name, platform, kind, model, year(platform, model), extra = extra, via = setOf("sweep"))
        return when {
            8060 in open -> f("roku", "tv", "Roku")
            8002 in open || 8001 in open -> {
                val info = runCatching { Net.json.parseToJsonElement(Net.plain.getText("http://$host:8001/api/v2/")).jsonObject }.getOrNull()
                val d = info?.get("device") as? JsonObject
                val name = d?.get("name")?.jsonPrimitive?.content ?: "Samsung TV"
                val modelCode = d?.get("model")?.jsonPrimitive?.content
                val f0 = f("samsung_tizen", "tv", name, d?.get("modelName")?.jsonPrimitive?.content)
                f0.copy(year = samsungYearFromCode(modelCode) ?: f0.year, mac = d?.get("wifiMac")?.jsonPrimitive?.content)
            }
            3000 in open || 3001 in open -> f("lg_webos", "tv", "LG TV")
            1400 in open -> f("sonos", "audio", "Sonos")
            7345 in open -> f("vizio", "tv", "Vizio TV")
            9000 in open && 8008 !in open -> f("vizio_soundbar", "audio", "Vizio speaker")
            1926 in open || 1925 in open -> f("philips", "tv", "Philips TV")
            55000 in open -> f("panasonic", "tv", "Panasonic TV")
            36669 in open -> f("hisense_vidaa", "tv", "Hisense TV")
            60128 in open -> f("onkyo_pioneer", "audio", "Onkyo/Pioneer receiver")
            9741 in open -> f("lg_soundbar", "audio", "LG soundbar")
            8090 in open -> f("bose", "audio", "Bose speaker")
            10000 in open -> f("sony_audio", "audio", "Sony audio")
            1255 in open || 23 in open -> f("denon_marantz", "audio", "Denon/Marantz")
            6466 in open -> f("android_tv", "tv", "Android TV")
            5555 in open -> f("fire_tv", "tv", "Android device (ADB)")
            else -> null
        }
    }

    private fun samsungYearFromCode(code: String?): Int? = code?.take(2)?.toIntOrNull()?.let { 2000 + it }?.takeIf { it in 2016..2030 }

    /** Best-effort model-year from a model string. The user can always override it. */
    fun year(platform: String, model: String?): Int? {
        val m = model?.uppercase() ?: return null
        return when (platform) {
            "samsung_tizen" -> Regex("^[A-Z]{2}\\d{2}([A-Z])?([TABCDEFG])").find(m)?.groupValues?.get(2)?.let {
                mapOf("T" to 2020, "A" to 2021, "B" to 2022, "C" to 2023, "D" to 2024, "F" to 2025, "G" to 2026)[it]
            } ?: Regex("Q\\d{2}([TABCDFG])").find(m)?.groupValues?.get(1)?.let {
                mapOf("T" to 2020, "A" to 2021, "B" to 2022, "C" to 2023, "D" to 2024, "F" to 2025, "G" to 2026)[it]
            }
            "lg_webos" -> Regex("(?:OLED|QNED|NANO)\\d{2}[A-Z]{1,2}(\\d)").find(m)?.groupValues?.get(1)?.toIntOrNull()?.let { 2020 + it }
                ?: Regex("\\d{2}(?:UP|UQ|UR|UT|UA)").find(m)?.value?.let {
                    mapOf("UP" to 2021, "UQ" to 2022, "UR" to 2023, "UT" to 2024, "UA" to 2025)[it.takeLast(2)]
                }
            "sony_bravia" -> Regex("(?:XR|KD|KM)-\\d{2}[A-Z0-9]+([HJKLM])\\b").find(m)?.groupValues?.get(1)?.let {
                mapOf("H" to 2020, "J" to 2021, "K" to 2022, "L" to 2023, "M" to 2024)[it]
            }
            "vizio" -> Regex("-([HJKLMN])\\d").find(m)?.groupValues?.get(1)?.let {
                mapOf("H" to 2020, "J" to 2021, "K" to 2022, "L" to 2023, "M" to 2024, "N" to 2025)[it]
            }
            "tcl" -> Regex("\\d{2}[A-Z]?(\\d)\\d{2}").find(m)?.groupValues?.get(1)?.toIntOrNull()?.let { 2020 + it }?.takeIf { it <= 2026 }
            else -> null
        }
    }
}
