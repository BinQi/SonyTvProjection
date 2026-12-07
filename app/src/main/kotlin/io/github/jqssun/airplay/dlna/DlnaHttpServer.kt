package io.github.jqssun.airplay.dlna

import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/** HTTP 应答封装 */
data class DlnaHttpReply(
    val status: Int = 200,
    val contentType: String = "text/xml; charset=\"utf-8\"",
    val body: ByteArray = ByteArray(0),
    val headers: Map<String, String> = emptyMap(),
) {
    companion object {
        fun xml(status: Int, xml: String) = DlnaHttpReply(status, "text/xml; charset=\"utf-8\"", xml.toByteArray(Charsets.UTF_8))
        fun notFound() = DlnaHttpReply(404, "text/plain; charset=utf-8", "Not Found".toByteArray())
    }
}

/** 由 DlnaServer 实现的业务回调 */
interface DlnaHttpHost {
    fun deviceDescription(): String
    fun scpd(service: String): String?
    fun onSoap(service: String, soapAction: String?, body: String, clientIp: String): DlnaHttpReply
    fun onSubscribe(service: String, headers: Map<String, String>): DlnaHttpReply
    fun onUnsubscribe(service: String, sid: String): DlnaHttpReply
}

/**
 * 极简 HTTP/1.1 服务：支持 GET/POST/SUBSCRIBE/UNSUBSCRIBE，逐请求短连接。
 * 自行实现是为了完全控制 GENA 使用的 SUBSCRIBE 方法。
 */
class DlnaHttpServer(private val port: Int, private val host: DlnaHttpHost) {

    companion object {
        private const val TAG = "DlnaHttp"
        private const val MAX_BODY = 1 shl 20
    }

    @Volatile
    private var running = false
    private var server: ServerSocket? = null
    private var acceptThread: Thread? = null

    val listeningPort: Int get() = server?.localPort ?: port

    @Synchronized
    fun start(): Boolean {
        if (running) return true
        return try {
            val s = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(port))
            }
            server = s
            running = true
            acceptThread = Thread({ acceptLoop(s) }, "dlna-http").apply {
                isDaemon = true
                start()
            }
            Log.i(TAG, "HTTP listening on ${s.localPort}")
            true
        } catch (e: Exception) {
            Log.w(TAG, "HTTP start failed", e)
            running = false
            false
        }
    }

    fun stop() {
        running = false
        runCatching { server?.close() }
        server = null
        acceptThread?.interrupt()
        acceptThread = null
    }

    private fun acceptLoop(s: ServerSocket) {
        while (running) {
            val socket = try {
                s.accept()
            } catch (_: Exception) {
                break
            }
            Thread({ handle(socket) }, "dlna-http-conn").apply {
                isDaemon = true
                start()
            }
        }
    }

    private fun handle(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = 10_000
                val input = BufferedInputStream(client.getInputStream())
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val path = parts[1].substringBefore('?')
                val headers = HashMap<String, String>()
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }
                val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY) ?: 0
                val body = if (length > 0) {
                    val buf = ByteArray(length)
                    var read = 0
                    while (read < length) {
                        val n = input.read(buf, read, length - read)
                        if (n < 0) break
                        read += n
                    }
                    String(buf, 0, read, Charsets.UTF_8)
                } else ""

                val clientIp = client.inetAddress?.hostAddress.orEmpty()
                val reply = route(method, path, headers, body, clientIp)
                write(client, reply)
            } catch (e: Exception) {
                Log.w(TAG, "request failed: ${e.message}")
            }
        }
    }

    private fun route(
        method: String,
        path: String,
        headers: Map<String, String>,
        body: String,
        clientIp: String,
    ): DlnaHttpReply = when {
        path == "/" || path == "/dd.xml" || path == "/description.xml" ->
            DlnaHttpReply.xml(200, host.deviceDescription())

        path.startsWith("/scpd/") && path.endsWith(".xml") -> {
            val service = path.removePrefix("/scpd/").removeSuffix(".xml")
            host.scpd(service)?.let { DlnaHttpReply.xml(200, it) } ?: DlnaHttpReply.notFound()
        }

        path.startsWith("/control/") -> {
            val service = path.removePrefix("/control/")
            if (method != "POST") DlnaHttpReply(405, "text/plain", "Method Not Allowed".toByteArray())
            else host.onSoap(service, headers["soapaction"], body, clientIp)
        }

        path.startsWith("/event/") -> {
            val service = path.removePrefix("/event/")
            when (method) {
                "SUBSCRIBE" -> host.onSubscribe(service, headers)
                "UNSUBSCRIBE" -> host.onUnsubscribe(service, headers["sid"].orEmpty())
                else -> DlnaHttpReply(405, "text/plain", "Method Not Allowed".toByteArray())
            }
        }

        else -> DlnaHttpReply.notFound()
    }

    private fun write(client: Socket, reply: DlnaHttpReply) {
        val out = BufferedOutputStream(client.getOutputStream())
        val reason = when (reply.status) {
            200 -> "OK"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            500 -> "Internal Server Error"
            else -> "OK"
        }
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ${reply.status} $reason\r\n")
        sb.append("Content-Type: ${reply.contentType}\r\n")
        sb.append("Content-Length: ${reply.body.size}\r\n")
        sb.append("Connection: close\r\n")
        reply.headers.forEach { (k, v) -> sb.append("$k: $v\r\n") }
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(Charsets.UTF_8))
        out.write(reply.body)
        out.flush()
    }

    private fun readLine(input: BufferedInputStream): String? {
        val sb = StringBuilder(128)
        while (true) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            if (c == '\r'.code) continue
            sb.append(c.toChar())
            if (sb.length > 8192) return null
        }
    }
}
