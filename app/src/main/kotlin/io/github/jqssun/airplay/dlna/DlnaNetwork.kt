package io.github.jqssun.airplay.dlna

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** 本地网络工具：获取本机 IP 与用于组播的网卡 */
object DlnaNetwork {

    fun localIp(): String? {
        var fallback: String? = null
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val name = iface.name.lowercase()
                        if (name.startsWith("wlan") || name.startsWith("eth")) return ip
                        if (fallback == null) fallback = ip
                    }
                }
            }
        }
        return fallback
    }

    fun interfaceFor(ip: String?): NetworkInterface? {
        if (ip == null) return null
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    if (addrs.nextElement().hostAddress == ip) return iface
                }
            }
            null
        }.getOrNull()
    }

    fun interfaceForAddress(address: InetAddress): NetworkInterface? = interfaceFor(address.hostAddress)
}
