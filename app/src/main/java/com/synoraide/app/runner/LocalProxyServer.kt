package com.synoraide.app.runner

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import kotlin.concurrent.thread

/**
 * Minimal local forward proxy (HTTP + HTTPS via CONNECT) bound to 127.0.0.1.
 *
 * Why this exists: the official arduino-cli binary is a static pure-Go build.
 * Go's built-in DNS resolver reads /etc/resolv.conf, which Android apps don't
 * have, so every hostname lookup fails ("lookup ... on [::1]:53: connection
 * refused"). Go's HTTP client honors HTTP_PROXY/HTTPS_PROXY, and when a proxy
 * is used Go only connects to the proxy's IP (127.0.0.1) and asks the proxy to
 * reach the real host. This proxy runs inside the app, so it resolves names
 * with Android's normal (working) resolver. TLS stays end-to-end through the
 * CONNECT tunnel, so certificates are still verified by arduino-cli itself.
 */
object LocalProxyServer {
    @Volatile
    private var server: ServerSocket? = null

    /** Starts the proxy if needed and returns the local port it listens on. */
    @Synchronized
    fun ensureStarted(): Int {
        server?.let { if (!it.isClosed) return it.localPort }
        val s = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        server = s
        thread(name = "local-proxy-accept", isDaemon = true) {
            while (!s.isClosed) {
                val client = try {
                    s.accept()
                } catch (e: Exception) {
                    break
                }
                thread(name = "local-proxy-conn", isDaemon = true) { handle(client) }
            }
        }
        return s.localPort
    }

    private fun handle(client: Socket) {
        var remote: Socket? = null
        try {
            client.soTimeout = 30_000
            val input = client.getInputStream()
            val output = client.getOutputStream()

            val headerBytes = readHeaders(input) ?: return
            val headerText = String(headerBytes, Charsets.ISO_8859_1)
            val requestLine = headerText.substringBefore("\r\n")
            val parts = requestLine.split(" ")
            if (parts.size < 3) return
            val method = parts[0]
            val target = parts[1]

            if (method.equals("CONNECT", ignoreCase = true)) {
                val host = target.substringBeforeLast(":")
                val port = target.substringAfterLast(":").toIntOrNull() ?: 443
                remote = Socket().apply { connect(InetSocketAddress(host, port), 15_000) }
                output.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                output.flush()
            } else {
                // Plain http:// request with an absolute URI.
                val url = URL(target)
                val port = if (url.port == -1) 80 else url.port
                remote = Socket().apply { connect(InetSocketAddress(url.host, port), 15_000) }
                val path = url.path.ifEmpty { "/" } + (url.query?.let { "?$it" } ?: "")
                val headers = headerText.substringAfter("\r\n")
                    .split("\r\n")
                    .filter {
                        it.isNotEmpty() &&
                            !it.startsWith("Proxy-", ignoreCase = true) &&
                            !it.startsWith("Connection:", ignoreCase = true)
                    }
                val rewritten = "$method $path ${parts[2]}\r\n" +
                    headers.joinToString("\r\n") + "\r\nConnection: close\r\n\r\n"
                remote.getOutputStream().write(rewritten.toByteArray(Charsets.ISO_8859_1))
                remote.getOutputStream().flush()
            }

            client.soTimeout = 0
            val r = remote
            val upstream = thread(isDaemon = true) {
                copy(input, r.getOutputStream())
                closeQuietly(r)
                closeQuietly(client)
            }
            copy(r.getInputStream(), output)
            closeQuietly(r)
            closeQuietly(client)
            upstream.join(1000)
        } catch (e: Exception) {
            // Connection-level failure: just drop it; the caller will see an error.
        } finally {
            closeQuietly(remote)
            closeQuietly(client)
        }
    }

    /** Reads bytes up to and including the blank line ending the HTTP headers. */
    private fun readHeaders(input: InputStream): ByteArray? {
        val buffer = ByteArrayOutputStream()
        var matched = 0
        val terminator = byteArrayOf(13, 10, 13, 10)
        while (buffer.size() < 64 * 1024) {
            val b = input.read()
            if (b == -1) return null
            buffer.write(b)
            matched = if (b.toByte() == terminator[matched]) matched + 1 else if (b.toByte() == terminator[0]) 1 else 0
            if (matched == 4) return buffer.toByteArray()
        }
        return null
    }

    private fun copy(from: InputStream, to: OutputStream) {
        try {
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = from.read(buf)
                if (n < 0) break
                to.write(buf, 0, n)
                to.flush()
            }
        } catch (e: Exception) {
            // Peer closed; nothing else to do.
        }
    }

    private fun closeQuietly(s: Socket?) {
        try {
            s?.close()
        } catch (e: Exception) {
        }
    }
}
