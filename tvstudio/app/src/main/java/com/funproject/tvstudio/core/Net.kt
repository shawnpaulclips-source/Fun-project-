package com.funproject.tvstudio.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object Net {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        encodeDefaults = true
    }

    val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    val XML_TYPE = "text/xml; charset=\"utf-8\"".toMediaType()

    /** Plain LAN client: short timeouts, no proxy (a phone VPN/proxy must not see TV traffic). */
    val plain: OkHttpClient = OkHttpClient.Builder()
        .proxy(java.net.Proxy.NO_PROXY)
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    /** Cloud client (SmartThings). Uses the system proxy and normal PKI. */
    val cloud: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /**
     * LAN TLS client with trust-on-first-use pinning. TVs present self-signed certificates with
     * arbitrary CNs, so PKI validation is meaningless; instead the first leaf certificate seen for
     * [pinKey] is pinned in [store] and any later mismatch fails the handshake.
     */
    fun tofu(store: SecureStore, pinKey: String, keyManagers: Array<KeyManager>? = null): OkHttpClient {
        val tm = TofuTrustManager(store, pinKey)
        val ctx = SSLContext.getInstance("TLS").apply { init(keyManagers, arrayOf(tm), SecureRandom()) }
        return plain.newBuilder()
            .sslSocketFactory(ctx.socketFactory, tm)
            .hostnameVerifier { _, _ -> true }
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    fun tofuContext(store: SecureStore, pinKey: String, keyManagers: Array<KeyManager>? = null): Pair<SSLContext, TofuTrustManager> {
        val tm = TofuTrustManager(store, pinKey)
        val ctx = SSLContext.getInstance("TLS").apply { init(keyManagers, arrayOf(tm), SecureRandom()) }
        return ctx to tm
    }

    suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (!cont.isCancelled) cont.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) { cont.resume(response) }
        })
        cont.invokeOnCancellation { runCatching { cancel() } }
    }

    suspend fun OkHttpClient.getText(url: String, headers: Map<String, String> = emptyMap()): String {
        val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        return newCall(req).await().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code} for $url")
            r.body?.string().orEmpty()
        }
    }

    suspend fun OkHttpClient.send(
        method: String,
        url: String,
        body: String? = null,
        type: okhttp3.MediaType = JSON_TYPE,
        headers: Map<String, String> = emptyMap(),
        allowError: Boolean = false,
    ): Pair<Int, String> {
        val rb = body?.toRequestBody(type) ?: if (method == "GET" || method == "DELETE") null else ByteArray(0).toRequestBody(null)
        val req = Request.Builder().url(url).method(method, rb).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        return newCall(req).await().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful && !allowError) throw IOException("HTTP ${r.code} for $url: ${text.take(200)}")
            r.code to text
        }
    }

    suspend fun OkHttpClient.postJson(url: String, body: JsonElement, headers: Map<String, String> = emptyMap()): JsonElement {
        val (_, text) = send("POST", url, json.encodeToString(JsonElement.serializer(), body), JSON_TYPE, headers)
        return json.parseToJsonElement(text.ifBlank { "{}" })
    }

    suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }
}

class TofuTrustManager(private val store: SecureStore, private val pinKey: String) : X509TrustManager {
    @Volatile var lastLeaf: X509Certificate? = null
        private set

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit

    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        val leaf = chain.firstOrNull() ?: throw CertificateException("empty chain")
        lastLeaf = leaf
        val fp = MessageDigest.getInstance("SHA-256").digest(leaf.encoded).toHex()
        val key = "pin:$pinKey"
        val known = store.get(key)
        when {
            known == null -> store.put(key, fp)
            known != fp -> throw CertificateException(
                "Certificate for $pinKey changed since pairing. Forget the device and pair again if this was a firmware update."
            )
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

fun String.hexToBytes(): ByteArray {
    val s = if (length % 2 == 1) "0$this" else this
    return ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
