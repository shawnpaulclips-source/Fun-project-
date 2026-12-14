package com.funproject.tvstudio.capture

import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Serves the live transport stream at http://<phone>:<port>/live.ts. Each client gets a bounded queue;
 * a client that falls behind drops whole chunks until the next keyframe instead of stalling the encoder.
 */
class StreamServer(bindAddress: InetAddress?, private val header: () -> ByteArray) {
    private val server = ServerSocket(0, 8, bindAddress)
    val port: Int get() = server.localPort
    private val clients = CopyOnWriteArrayList<Client>()
    @Volatile private var running = true

    val clientCount: Int get() = clients.size

    private inner class Client(val socket: Socket) {
        val queue = ArrayBlockingQueue<ByteArray>(240)
        @Volatile var waitingForKey = true

        fun offer(chunk: ByteArray, key: Boolean) {
            if (waitingForKey && !key) return
            if (waitingForKey) { waitingForKey = false; queue.offer(header()) }
            if (!queue.offer(chunk)) { queue.clear(); waitingForKey = true }
        }
    }

    init {
        thread(name = "ts-accept", isDaemon = true) {
            while (running) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                thread(name = "ts-client", isDaemon = true) { serve(s) }
            }
        }
    }

    private fun serve(s: Socket) {
        s.use { sock ->
            sock.tcpNoDelay = true
            sock.soTimeout = 5_000
            val reqLine = sock.getInputStream().bufferedReader().let { r ->
                val first = r.readLine() ?: return
                while (true) { val l = r.readLine() ?: break; if (l.isEmpty()) break }
                first
            }
            val out: OutputStream = sock.getOutputStream()
            val head = "HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nCache-Control: no-cache\r\nConnection: close\r\n" +
                "transferMode.dlna.org: Streaming\r\ncontentFeatures.dlna.org: DLNA.ORG_PN=MPEG_TS_HD_NA_ISO;DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n\r\n"
            out.write(head.toByteArray())
            out.flush()
            if (reqLine.startsWith("HEAD")) return
            val c = Client(sock)
            clients += c
            try {
                while (running && !sock.isClosed) {
                    val chunk = c.queue.poll(2, TimeUnit.SECONDS) ?: continue
                    out.write(chunk)
                }
            } catch (_: Exception) {
            } finally { clients -= c }
        }
    }

    fun push(chunk: ByteArray, key: Boolean) {
        if (chunk.isEmpty()) return
        clients.forEach { it.offer(chunk, key) }
    }

    fun close() {
        running = false
        runCatching { server.close() }
        clients.forEach { runCatching { it.socket.close() } }
        clients.clear()
    }
}
