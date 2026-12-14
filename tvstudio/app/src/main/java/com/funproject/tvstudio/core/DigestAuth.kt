package com.funproject.tvstudio.core

import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger

/** RFC 2617 digest authenticator (MD5, qop=auth), as required by Philips JointSpace v6 after pairing. */
class DigestAuthenticator(private val user: String, private val pass: String) : Authenticator {
    private val nc = AtomicInteger(0)

    override fun authenticate(route: Route?, response: Response): Request? {
        if (response.request.header("Authorization") != null && responseCount(response) >= 2) return null
        val header = response.headers("WWW-Authenticate").firstOrNull { it.startsWith("Digest", ignoreCase = true) } ?: return null
        val p = parse(header.substringAfter(' '))
        val realm = p["realm"] ?: return null
        val nonce = p["nonce"] ?: return null
        val qop = p["qop"]?.split(',')?.map { it.trim() }?.firstOrNull { it == "auth" }
        val opaque = p["opaque"]
        val method = response.request.method
        val uri = response.request.url.encodedPath + (response.request.url.encodedQuery?.let { "?$it" } ?: "")
        val ha1 = md5("$user:$realm:$pass")
        val ha2 = md5("$method:$uri")
        val cnonce = ByteArray(8).also { SecureRandom().nextBytes(it) }.toHex()
        val count = "%08x".format(nc.incrementAndGet())
        val resp = if (qop != null) md5("$ha1:$nonce:$count:$cnonce:$qop:$ha2") else md5("$ha1:$nonce:$ha2")
        val sb = StringBuilder("Digest username=\"$user\", realm=\"$realm\", nonce=\"$nonce\", uri=\"$uri\", response=\"$resp\", algorithm=MD5")
        if (qop != null) sb.append(", qop=$qop, nc=$count, cnonce=\"$cnonce\"")
        if (opaque != null) sb.append(", opaque=\"$opaque\"")
        return response.request.newBuilder().header("Authorization", sb.toString()).build()
    }

    private fun responseCount(r: Response): Int {
        var n = 1
        var cur = r.priorResponse
        while (cur != null) { n++; cur = cur.priorResponse }
        return n
    }

    private fun parse(s: String): Map<String, String> {
        val out = HashMap<String, String>()
        Regex("""(\w+)=("([^"]*)"|[^,\s]+)""").findAll(s).forEach { m ->
            out[m.groupValues[1].lowercase()] = m.groupValues[3].ifEmpty { m.groupValues[2] }
        }
        return out
    }

    private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).toHex()
}
