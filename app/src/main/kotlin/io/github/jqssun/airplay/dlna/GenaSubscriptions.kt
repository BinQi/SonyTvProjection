package io.github.jqssun.airplay.dlna

import android.util.Log
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** GENA 事件订阅管理：SUBSCRIBE / UNSUBSCRIBE / NOTIFY */
class GenaSubscriptions {
    companion object {
        private const val TAG = "DlnaGena"
        private const val DEFAULT_TIMEOUT_SEC = 1800
    }

    private data class Sub(
        val sid: String,
        val service: String,
        val callback: URL,
        var seq: Int,
        var expiresAt: Long,
    )

    private val subs = ConcurrentHashMap<String, Sub>()

    fun subscribe(service: String, headers: Map<String, String>): Pair<String, Int>? {
        val callbackHeader = headers["callback"] ?: return null
        val callback = Regex("<([^>]+)>").find(callbackHeader)?.groupValues?.get(1) ?: return null
        val url = runCatching { URL(callback) }.getOrNull() ?: return null
        val timeout = parseTimeout(headers["timeout"])
        val sid = "uuid:${UUID.randomUUID()}"
        subs[sid] = Sub(sid, service, url, 0, System.currentTimeMillis() + timeout * 1000L)
        Log.i(TAG, "subscribe $service -> $callback")
        return sid to timeout
    }

    fun unsubscribe(sid: String): Boolean = subs.remove(sid) != null

    fun notify(service: String, body: String) {
        val now = System.currentTimeMillis()
        subs.values.filter { it.expiresAt < now }.forEach { subs.remove(it.sid) }
        subs.values.filter { it.service == service }.forEach { send(it, body) }
    }

    fun notifyOne(sid: String, body: String) {
        subs[sid]?.let { send(it, body) }
    }

    fun clear() = subs.clear()

    private fun send(sub: Sub, body: String) {
        val payload = body.toByteArray(Charsets.UTF_8)
        val path = sub.callback.file.ifBlank { "/" } +
            (sub.callback.query?.let { "?$it" } ?: "")
        val host = sub.callback.host
        val port = if (sub.callback.port > 0) sub.callback.port else 80
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 3000)
                socket.soTimeout = 3000
                val head = buildString {
                    append("NOTIFY $path HTTP/1.1\r\n")
                    append("HOST: $host:$port\r\n")
                    append("CONTENT-TYPE: text/xml; charset=\"utf-8\"\r\n")
                    append("NT: upnp:event\r\n")
                    append("NTS: upnp:propchange\r\n")
                    append("SID: ${sub.sid}\r\n")
                    append("SEQ: ${sub.seq}\r\n")
                    append("CONTENT-LENGTH: ${payload.size}\r\n")
                    append("CONNECTION: close\r\n\r\n")
                }
                socket.getOutputStream().apply {
                    write(head.toByteArray(Charsets.UTF_8))
                    write(payload)
                    flush()
                }
                sub.seq = (sub.seq + 1) and 0x7FFFFFFF
            }
        }.onFailure { Log.w(TAG, "notify failed: ${it.message}") }
    }

    private fun parseTimeout(value: String?): Int {
        val v = value?.trim() ?: return DEFAULT_TIMEOUT_SEC
        if (v.equals("infinite", true)) return DEFAULT_TIMEOUT_SEC
        val n = v.substringAfter('-', "").toIntOrNull() ?: return DEFAULT_TIMEOUT_SEC
        return n.coerceIn(60, DEFAULT_TIMEOUT_SEC)
    }
}
