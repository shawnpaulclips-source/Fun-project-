package com.funproject.tvstudio.drivers

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A persistent TCP link to a receiver that speaks in delimited messages (Denon CR text, eISCP frames,
 * LG temescal packets). Incoming messages fan out to listeners; [query] waits for the first reply
 * that matches a predicate. Reconnects lazily on the next send after a drop.
 */
class LineLink(
    private val host: String,
    private val port: Int,
    private val reader: (InputStream) -> ByteArray?,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var socket: Socket? = null
    private var out: OutputStream? = null
    private var readJob: Job? = null
    private val listeners = CopyOnWriteArrayList<(ByteArray) -> Unit>()

    fun listen(l: (ByteArray) -> Unit) { listeners += l }

    private fun ensure() {
        if (socket?.isConnected == true && socket?.isClosed == false) return
        val s = Socket(java.net.Proxy.NO_PROXY)
        s.connect(InetSocketAddress(host, port), 3_000)
        s.tcpNoDelay = true
        socket = s
        out = s.getOutputStream()
        readJob?.cancel()
        readJob = scope.launch {
            val input = s.getInputStream()
            try {
                while (true) {
                    val msg = reader(input) ?: break
                    listeners.forEach { runCatching { it(msg) } }
                }
            } catch (_: Exception) {
            } finally {
                runCatching { s.close() }
                if (socket === s) socket = null
            }
        }
    }

    suspend fun open() = withContext(Dispatchers.IO) { mutex.withLock { ensure() } }

    suspend fun send(bytes: ByteArray) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensure()
            try { out!!.write(bytes); out!!.flush() }
            catch (e: Exception) { socket = null; ensure(); out!!.write(bytes); out!!.flush() }
        }
    }

    suspend fun query(bytes: ByteArray, timeoutMs: Long = 2_000, match: (ByteArray) -> Boolean): ByteArray? {
        val d = CompletableDeferred<ByteArray>()
        val l: (ByteArray) -> Unit = { if (!d.isCompleted && match(it)) d.complete(it) }
        listeners += l
        try {
            send(bytes)
            return withTimeoutOrNull(timeoutMs) { d.await() }
        } finally { listeners -= l }
    }

    fun close() {
        readJob?.cancel()
        runCatching { socket?.close() }
        socket = null
    }

    companion object {
        /** Reads one message terminated by [delim] (Denon uses \r). */
        fun delimited(delim: Int): (InputStream) -> ByteArray? = { input ->
            val buf = java.io.ByteArrayOutputStream()
            var eof = false
            while (true) {
                val b = input.read()
                if (b < 0) { eof = true; break }
                if (b == delim) break
                buf.write(b)
            }
            if (eof && buf.size() == 0) null else buf.toByteArray()
        }

        fun readFully(input: InputStream, n: Int): ByteArray? {
            val b = ByteArray(n)
            var off = 0
            while (off < n) { val r = input.read(b, off, n - off); if (r < 0) return null; off += r }
            return b
        }
    }
}
