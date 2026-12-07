package io.github.jqssun.airplay.dlna

import android.util.Log
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * SSDP 广播/发现服务：响应 M-SEARCH，并周期性发送 ssdp:alive。
 * 端口固定 1900，使用 SO_REUSEADDR 与系统自带 DLNA 共存。
 */
class SsdpServer(
    private val udn: String,
    private val location: () -> String,
    private val networkInterface: () -> NetworkInterface?,
) {
    companion object {
        private const val TAG = "DlnaSsdp"
        private const val GROUP = "239.255.255.250"
        private const val PORT = 1900
        private const val SERVER = "Android/9 UPnP/1.0 TVCast/1.0"
        private const val MAX_AGE = 1800
    }

    @Volatile
    private var running = false
    private var socket: MulticastSocket? = null
    private var thread: Thread? = null
    private var notifier: Thread? = null

    private val uuid = udn.removePrefix("uuid:")

    private val targets: List<Pair<String, String>> by lazy {
        listOf(
            "upnp:rootdevice" to "$udn::upnp:rootdevice",
            udn to udn,
            "urn:schemas-upnp-org:device:MediaRenderer:1" to "$udn::urn:schemas-upnp-org:device:MediaRenderer:1",
            DlnaXml.TYPE_AVT to "$udn::${DlnaXml.TYPE_AVT}",
            DlnaXml.TYPE_RCS to "$udn::${DlnaXml.TYPE_RCS}",
            DlnaXml.TYPE_CMS to "$udn::${DlnaXml.TYPE_CMS}",
        )
    }

    fun start(): Boolean {
        if (running) return true
        return try {
            val group = InetAddress.getByName(GROUP)
            val s = MulticastSocket(null).apply {
                reuseAddress = true
                bind(InetSocketAddress(PORT))
                timeToLive = 4
                networkInterface()?.let { iface ->
                    runCatching { setNetworkInterface(iface) }
                    runCatching { joinGroup(InetSocketAddress(group, PORT), iface) }
                }
            }
            socket = s
            running = true
            thread = Thread({ receiveLoop(s) }, "dlna-ssdp-rx").apply {
                isDaemon = true
                start()
            }
            notifier = Thread({ notifyLoop(s) }, "dlna-ssdp-tx").apply {
                isDaemon = true
                start()
            }
            Log.i(TAG, "SSDP started on :$PORT")
            true
        } catch (e: Exception) {
            Log.w(TAG, "SSDP start failed", e)
            runCatching { socket?.close() }
            socket = null
            running = false
            false
        }
    }

    fun stop() {
        if (!running) return
        running = false
        runCatching { sendNotify(byebye = true) }
        runCatching { socket?.close() }
        socket = null
        thread?.interrupt()
        notifier?.interrupt()
        thread = null
        notifier = null
        Log.i(TAG, "SSDP stopped")
    }

    private fun receiveLoop(s: MulticastSocket) {
        val buf = ByteArray(8192)
        while (running) {
            try {
                val packet = DatagramPacket(buf, buf.size)
                s.receive(packet)
                val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                if (!text.startsWith("M-SEARCH", ignoreCase = true)) continue
                val headers = parseHeaders(text)
                // 少数控制点不带 MAN 头，仍按 M-SEARCH 处理以提高兼容性
                val st = headers["st"] ?: continue
                val matches = when {
                    st == "ssdp:all" -> targets
                    else -> targets.filter { it.first == st }
                }
                matches.forEach { (targetSt, usn) ->
                    reply(s, packet.address, packet.port, targetSt, usn)
                }
            } catch (_: InterruptedException) {
                break
            } catch (e: Exception) {
                if (running) Log.w(TAG, "SSDP receive error: ${e.message}")
            }
        }
    }

    private fun reply(socket: MulticastSocket, address: InetAddress, port: Int, st: String, usn: String) {
        val message = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("CACHE-CONTROL: max-age=$MAX_AGE\r\n")
            append("DATE: ${httpDate()}\r\n")
            append("EXT:\r\n")
            append("LOCATION: ${location()}\r\n")
            append("SERVER: $SERVER\r\n")
            append("ST: $st\r\n")
            append("USN: $usn\r\n")
            append("\r\n")
        }.toByteArray(Charsets.UTF_8)
        runCatching { socket.send(DatagramPacket(message, message.size, address, port)) }
    }

    private fun notifyLoop(s: MulticastSocket) {
        // 稍微延迟，避开绑定后立即发送导致的丢包
        Thread.sleep(800)
        while (running) {
            sendNotify(byebye = false)
            Thread.sleep(30_000)
        }
    }

    private fun sendNotify(byebye: Boolean) {
        val socket = socket ?: return
        val group = InetAddress.getByName(GROUP)
        val nts = if (byebye) "ssdp:byebye" else "ssdp:alive"
        targets.forEach { (nt, usn) ->
            val message = buildString {
                append("NOTIFY * HTTP/1.1\r\n")
                append("HOST: $GROUP:$PORT\r\n")
                if (!byebye) {
                    append("CACHE-CONTROL: max-age=$MAX_AGE\r\n")
                    append("LOCATION: ${location()}\r\n")
                    append("SERVER: $SERVER\r\n")
                }
                append("NT: $nt\r\n")
                append("NTS: $nts\r\n")
                append("USN: $usn\r\n")
                append("\r\n")
            }.toByteArray(Charsets.UTF_8)
            runCatching {
                socket.send(DatagramPacket(message, message.size, group, PORT))
            }
        }
    }

    private fun parseHeaders(text: String): Map<String, String> {
        val map = HashMap<String, String>()
        text.lineSequence().drop(1).forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) map[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
        }
        return map
    }

    private fun httpDate(): String =
        SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
        }.format(Date())
}
