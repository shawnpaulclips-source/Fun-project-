package com.funproject.tvstudio.discovery

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.Net.getText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

data class Found(
    val host: String,
    val name: String,
    val platform: String,
    val kind: String,
    val model: String? = null,
    val year: Int? = null,
    val mac: String? = null,
    val extra: Map<String, String> = emptyMap(),
    val via: Set<String> = emptySet(),
) {
    fun merge(o: Found): Found = copy(
        name = if (name.isBlank() || name == host) o.name else name,
        platform = if (platform == "unknown") o.platform else platform,
        kind = if (platform == "unknown") o.kind else kind,
        model = model ?: o.model, year = year ?: o.year, mac = mac ?: o.mac,
        extra = o.extra + extra, via = via + o.via,
    )
}

/** SSDP + mDNS + a port sweep of the local /24, merged per host. */
class Discovery(private val context: Context) {

    fun scan(sweep: Boolean = true): Flow<List<Found>> = channelFlow {
        val byHost = LinkedHashMap<String, Found>()
        val mutex = Mutex()
        suspend fun add(f: Found) {
            val snapshot = mutex.withLock {
                byHost[f.host] = byHost[f.host]?.merge(f) ?: f
                byHost.values.filter { it.platform != "unknown" }.toList()
            }
            send(snapshot)
        }
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        val lock = wifi.createMulticastLock("tvstudio-discovery").apply { setReferenceCounted(false); acquire() }
        try {
            coroutineScope {
                launch { ssdp().forEach { add(it) } }
                launch { mdns { add(it) } }
                if (sweep) launch { delay(600); sweep { add(it) } }
            }
        } finally {
            lock.release()
        }
    }

    // ---------------- SSDP ----------------

    private suspend fun ssdp(): List<Found> = withContext(Dispatchers.IO) {
        val targets = listOf(
            "ssdp:all", "roku:ecp", "urn:schemas-upnp-org:device:MediaRenderer:1", "urn:dial-multiscreen-org:service:dial:1",
            "urn:samsung.com:device:RemoteControlReceiver:1", "urn:lge-com:service:webos-second-screen:1",
            "urn:schemas-sony-com:service:ScalarWebAPI:1", "urn:schemas-upnp-org:device:ZonePlayer:1",
            "urn:panasonic-com:device:p00RemoteController:1",
        )
        val responses = HashMap<String, MutableMap<String, String>>() // location → headers
        val sock = DatagramSocket(null).apply { reuseAddress = true; soTimeout = 400; bind(InetSocketAddress(0)) }
        try {
            val group = InetAddress.getByName("239.255.255.250")
            repeat(2) {
                targets.forEach { st ->
                    val msg = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $st\r\n\r\n".toByteArray()
                    sock.send(DatagramPacket(msg, msg.size, group, 1900))
                }
                val until = System.currentTimeMillis() + 1_600
                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < until) {
                    val p = DatagramPacket(buf, buf.size)
                    try { sock.receive(p) } catch (_: SocketTimeoutException) { continue }
                    val text = String(p.data, 0, p.length)
                    val headers = text.split("\r\n").drop(1).mapNotNull { l ->
                        val i = l.indexOf(':'); if (i <= 0) null else l.substring(0, i).trim().uppercase() to l.substring(i + 1).trim()
                    }.toMap()
                    val loc = headers["LOCATION"] ?: continue
                    responses.getOrPut(loc) { mutableMapOf("HOST_IP" to (p.address.hostAddress ?: "")) }.putAll(headers)
                }
            }
        } finally { sock.close() }

        coroutineScope {
            responses.entries.map { (loc, h) -> async { runCatching { describe(loc, h) }.getOrNull() } }.awaitAll().filterNotNull()
        }
    }

    private suspend fun describe(location: String, h: Map<String, String>): Found? {
        val host = h["HOST_IP"]?.takeIf { it.isNotBlank() } ?: return null
        val st = h["ST"].orEmpty(); val server = h["SERVER"].orEmpty()
        if (st == "roku:ecp" || server.contains("Roku", true)) {
            val info = runCatching { Net.plain.getText("http://$host:8060/query/device-info") }.getOrDefault("")
            fun tag(t: String) = Regex("<$t>([^<]*)</$t>").find(info)?.groupValues?.get(1)
            return Found(host, tag("user-device-name") ?: tag("friendly-device-name") ?: "Roku", "roku", "tv",
                tag("friendly-model-name"), null, tag("wifi-mac") ?: tag("ethernet-mac"), via = setOf("ssdp"))
        }
        val xml = runCatching { Net.plain.getText(location) }.getOrNull() ?: return null
        fun tag(t: String) = Regex("<$t>([^<]*)</$t>").find(xml)?.groupValues?.get(1)?.trim()
        val manufacturer = tag("manufacturer").orEmpty()
        val model = tag("modelName") ?: tag("modelNumber")
        val friendly = tag("friendlyName") ?: model ?: host
        val baseUrl = tag("URLBase") ?: location.substringBefore("/", "").let { Regex("^(https?://[^/]+)").find(location)?.value } ?: "http://$host"
        val extra = HashMap<String, String>()
        serviceControl(xml, "RenderingControl")?.let { extra["rcUrl"] = absolutize(baseUrl, it) }
        serviceControl(xml, "AVTransport")?.let { extra["avUrl"] = absolutize(baseUrl, it) }
        val (platform, kind) = Classifier.fromUpnp(manufacturer, model.orEmpty(), friendly, xml, server)
        if (platform == "unknown" && extra["rcUrl"] == null) return null
        return Found(host, friendly, platform, kind, model, Classifier.year(platform, model), extra = extra, via = setOf("ssdp"))
    }

    private fun serviceControl(xml: String, service: String): String? =
        Regex("<service>(.*?)</service>", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { it.groupValues[1] }
            .firstOrNull { it.contains("service:$service:") }
            ?.let { Regex("<controlURL>([^<]*)</controlURL>").find(it)?.groupValues?.get(1) }

    private fun absolutize(base: String, path: String): String = when {
        path.startsWith("http") -> path
        path.startsWith("/") -> base.trimEnd('/').let { Regex("^(https?://[^/]+)").find(it)?.value ?: it } + path
        else -> base.trimEnd('/') + "/" + path
    }

    // ---------------- mDNS ----------------

    private suspend fun mdns(onFound: suspend (Found) -> Unit) = coroutineScope {
        val nsd = context.getSystemService(NsdManager::class.java)
        val types = listOf("_androidtvremote2._tcp.", "_googlecast._tcp.", "_sonos._tcp.", "_amzn-wplay._tcp.", "_airplay._tcp.", "_spotify-connect._tcp.")
        val resolveLock = Mutex() // pre-34 NsdManager resolves one service at a time
        types.forEach { type ->
            launch {
                withTimeoutOrNull(6_000) {
                    services(nsd, type).collect { info ->
                        launch {
                            val resolved = resolveLock.withLock { resolve(nsd, info) } ?: return@launch
                            Classifier.fromMdns(type, resolved)?.let { onFound(it) }
                        }
                    }
                }
            }
        }
    }

    private fun services(nsd: NsdManager, type: String): Flow<NsdServiceInfo> = callbackFlow {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { close() }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) { trySend(info) }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
        }
        nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
        awaitClose { runCatching { nsd.stopServiceDiscovery(listener) } }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(nsd: NsdManager, info: NsdServiceInfo): NsdServiceInfo? = withTimeoutOrNull(3_000) {
        val d = CompletableDeferred<NsdServiceInfo?>()
        nsd.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { d.complete(null) }
            override fun onServiceResolved(serviceInfo: NsdServiceInfo) { d.complete(serviceInfo) }
        })
        d.await()
    }

    // ---------------- port sweep ----------------

    private suspend fun sweep(onFound: suspend (Found) -> Unit) = withContext(Dispatchers.IO) {
        val (base, self) = localSubnet() ?: return@withContext
        val gate = Semaphore(96)
        coroutineScope {
            (1..254).map { "$base.$it" }.filter { it != self }.forEach { host ->
                launch {
                    val open = Classifier.PROBE_PORTS.filter { p -> gate.withPermit { tcpOpen(host, p, 220) } }.toSet()
                    if (open.isEmpty()) return@launch
                    Classifier.fromPorts(host, open)?.let { onFound(it) }
                }
            }
        }
    }

    private fun tcpOpen(host: String, port: Int, timeout: Int): Boolean = runCatching {
        Socket(java.net.Proxy.NO_PROXY).use { it.connect(InetSocketAddress(host, port), timeout); true }
    }.getOrDefault(false)

    private fun localSubnet(): Pair<String, String>? {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val lp: LinkProperties = cm.getLinkProperties(cm.activeNetwork) ?: return null
        val addr = lp.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress } ?: return null
        val ip = addr.hostAddress ?: return null
        return ip.substringBeforeLast('.') to ip
    }

    fun broadcastAddress(): InetAddress {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val lp = cm.getLinkProperties(cm.activeNetwork)
        val la = lp?.linkAddresses?.firstOrNull { it.address is Inet4Address }
        if (la != null) {
            val ip = la.address.address
            val mask = if (la.prefixLength == 0) 0 else (-1 shl (32 - la.prefixLength))
            val ipInt = ((ip[0].toInt() and 0xFF) shl 24) or ((ip[1].toInt() and 0xFF) shl 16) or ((ip[2].toInt() and 0xFF) shl 8) or (ip[3].toInt() and 0xFF)
            val bc = ipInt or mask.inv()
            return InetAddress.getByAddress(byteArrayOf((bc ushr 24).toByte(), (bc ushr 16).toByte(), (bc ushr 8).toByte(), bc.toByte()))
        }
        return InetAddress.getByName("255.255.255.255")
    }

    companion object {
        val isApi34 get() = Build.VERSION.SDK_INT >= 34
    }
}

object WakeOnLan {
    /** Magic packet: 6×0xFF then the MAC 16 times, to the subnet broadcast on UDP 9 and 7. */
    suspend fun wake(mac: String, broadcast: InetAddress) = withContext(Dispatchers.IO) {
        val hex = mac.replace(Regex("[^0-9A-Fa-f]"), "")
        require(hex.length == 12) { "Bad MAC address: $mac" }
        val macBytes = ByteArray(6) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        val payload = ByteArray(6 + 16 * 6)
        for (i in 0 until 6) payload[i] = 0xFF.toByte()
        for (i in 0 until 16) System.arraycopy(macBytes, 0, payload, 6 + i * 6, 6)
        DatagramSocket().use { s ->
            s.broadcast = true
            repeat(3) {
                listOf(9, 7).forEach { port -> s.send(DatagramPacket(payload, payload.size, broadcast, port)) }
                delay(120)
            }
        }
    }
}
