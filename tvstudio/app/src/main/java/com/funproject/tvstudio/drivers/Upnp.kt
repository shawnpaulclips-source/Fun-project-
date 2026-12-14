package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.Net.send
import okhttp3.OkHttpClient
import java.io.IOException

/** Minimal UPnP SOAP client: enough for RenderingControl, AVTransport and vendor services. */
object Soap {
    suspend fun call(
        url: String,
        serviceType: String,
        action: String,
        args: List<Pair<String, String>> = emptyList(),
        client: OkHttpClient = Net.plain,
        extraHeaders: Map<String, String> = emptyMap(),
    ): Map<String, String> {
        val body = buildString {
            append("""<?xml version="1.0" encoding="utf-8"?>""")
            append("""<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>""")
            append("<u:$action xmlns:u=\"$serviceType\">")
            args.forEach { (k, v) -> append("<$k>").append(xmlEscape(v)).append("</$k>") }
            append("</u:$action></s:Body></s:Envelope>")
        }
        val (code, text) = client.send(
            "POST", url, body, Net.XML_TYPE,
            mapOf("SOAPACTION" to "\"$serviceType#$action\"") + extraHeaders,
            allowError = true,
        )
        if (code >= 400) {
            val err = Regex("<errorDescription>(.*?)</errorDescription>").find(text)?.groupValues?.get(1)
                ?: Regex("<errorCode>(.*?)</errorCode>").find(text)?.groupValues?.get(1)?.let { "UPnP error $it" }
            throw IOException("$action failed: ${err ?: "HTTP $code"}")
        }
        val resp = Regex("<(?:\\w+:)?${action}Response[^>]*>(.*)</(?:\\w+:)?${action}Response>", RegexOption.DOT_MATCHES_ALL)
            .find(text)?.groupValues?.get(1).orEmpty()
        return Regex("<(\\w+)>(.*?)</\\1>", RegexOption.DOT_MATCHES_ALL).findAll(resp)
            .associate { it.groupValues[1] to xmlUnescape(it.groupValues[2]) }
    }

    fun xmlEscape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    fun xmlUnescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
}

/** UPnP MediaRenderer RenderingControl + AVTransport for one renderer. */
class RenderingControl(private val controlUrl: String, private val avTransportUrl: String? = null) {
    private val rc = "urn:schemas-upnp-org:service:RenderingControl:1"
    private val av = "urn:schemas-upnp-org:service:AVTransport:1"

    suspend fun volume(): Int = Soap.call(controlUrl, rc, "GetVolume", listOf("InstanceID" to "0", "Channel" to "Master"))["CurrentVolume"]?.toIntOrNull()
        ?: throw IOException("Renderer did not report a volume")

    suspend fun setVolume(v: Int) { Soap.call(controlUrl, rc, "SetVolume", listOf("InstanceID" to "0", "Channel" to "Master", "DesiredVolume" to v.toString())) }

    suspend fun mute(): Boolean = Soap.call(controlUrl, rc, "GetMute", listOf("InstanceID" to "0", "Channel" to "Master"))["CurrentMute"] == "1"

    suspend fun setMute(m: Boolean) { Soap.call(controlUrl, rc, "SetMute", listOf("InstanceID" to "0", "Channel" to "Master", "DesiredMute" to if (m) "1" else "0")) }

    suspend fun play(uri: String, title: String, mime: String) {
        val url = avTransportUrl ?: throw IOException("Renderer has no AVTransport")
        val meta = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>${Soap.xmlEscape(title)}</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo="http-get:*:$mime:DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000">${Soap.xmlEscape(uri)}</res></item></DIDL-Lite>"""
        runCatching { Soap.call(url, av, "Stop", listOf("InstanceID" to "0")) }
        Soap.call(url, av, "SetAVTransportURI", listOf("InstanceID" to "0", "CurrentURI" to uri, "CurrentURIMetaData" to meta))
        Soap.call(url, av, "Play", listOf("InstanceID" to "0", "Speed" to "1"))
    }

    suspend fun stop() {
        val url = avTransportUrl ?: return
        Soap.call(url, av, "Stop", listOf("InstanceID" to "0"))
    }
}
