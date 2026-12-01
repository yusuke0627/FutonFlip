package com.futonflip.util

import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * 端末のローカルWi-Fi IPv4アドレスを取得するユーティリティ。
 */
object NetworkUtils {
    fun getLocalWifiIpAddress(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }

            // wlanインターフェースを最優先し、見つからなければ他の非ループバックIPv4を返す
            val prioritized = interfaces.sortedByDescending {
                it.name.startsWith("wlan", ignoreCase = true)
            }

            prioritized.firstNotNullOfOrNull { networkInterface ->
                networkInterface.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                    ?.hostAddress
            }
        }.getOrNull()
    }
}
