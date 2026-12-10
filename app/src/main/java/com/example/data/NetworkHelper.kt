package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkHelper {

    fun inspectNetwork(context: Context): NetworkSnapshot {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = if (activeNetwork != null) cm.getNetworkCapabilities(activeNetwork) else null

        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val isCaptivePortal = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true
        val ip = resolveLocalIpv4(context, cm)

        var isOpenWifi = isCaptivePortal
        var summary = when {
            isWifi -> "Wi-Fi Local ($ip)"
            ip != "127.0.0.1" -> "Rede Local / Hotspot ($ip)"
            else -> "Sem conexão Wi-Fi ativa"
        }

        if (isWifi) {
            try {
                val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val wifiInfo = caps.transportInfo as? WifiInfo ?: @Suppress("DEPRECATION") wifiManager?.connectionInfo
                    if (wifiInfo != null) {
                        val secType = wifiInfo.currentSecurityType
                        if (secType == WifiInfo.SECURITY_TYPE_OPEN || secType == WifiInfo.SECURITY_TYPE_OWE) {
                            isOpenWifi = true
                        }
                    }
                }
                if (isOpenWifi) {
                    summary = "Wi-Fi Aberta / Pública ($ip)"
                }
            } catch (_: SecurityException) {
                // Fine/nearby wifi permission not requested; rely on NetworkCapabilities
            } catch (_: Throwable) {
                // Ignore device-specific OEM errors
            }
        }

        return NetworkSnapshot(
            localIp = ip,
            isWifiConnected = isWifi || ip != "127.0.0.1",
            isPublicOrOpenWifi = isOpenWifi,
            networkSummary = summary
        )
    }

    private fun resolveLocalIpv4(context: Context, cm: ConnectivityManager?): String {
        // Prefer LinkProperties of active Wi-Fi or Ethernet network on Android 10+
        try {
            if (cm != null) {
                val networks = cm.allNetworks
                for (network in networks) {
                    val caps = cm.getNetworkCapabilities(network) ?: continue
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    ) {
                        val linkProps = cm.getLinkProperties(network)
                        val addr = linkProps?.linkAddresses
                            ?.map { it.address }
                            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && it.isSiteLocalAddress }
                        if (addr != null) {
                            return addr.hostAddress ?: "127.0.0.1"
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // Fallback scanning NetworkInterfaces (handles Wi-Fi Hotspot / AP mode)
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            val candidates = mutableListOf<Pair<String, String>>()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (addr.isSiteLocalAddress) {
                            candidates.add(iface.name to host)
                        }
                    }
                }
            }
            val preferred = candidates.firstOrNull { (name, _) ->
                name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("eth")
            } ?: candidates.firstOrNull()
            if (preferred != null) return preferred.second
        } catch (_: Throwable) {
        }

        return "127.0.0.1"
    }
}
