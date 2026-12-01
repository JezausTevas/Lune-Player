/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.server

import java.net.Inet4Address
import java.net.NetworkInterface

object Network {
    /** The TV's LAN IPv4 address, preferring Ethernet/Wi-Fi interfaces. */
    fun lanAddress(): String? {
        val candidates = try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .flatMap { nif -> nif.inetAddresses.toList().filterIsInstance<Inet4Address>().map { nif.name to it } }
                .filter { (_, a) -> !a.isLoopbackAddress && !a.isLinkLocalAddress }
        } catch (e: Exception) {
            emptyList()
        }
        val preferred = candidates.sortedBy { (name, addr) ->
            when {
                name.startsWith("eth") -> 0
                name.startsWith("wlan") -> 1
                addr.isSiteLocalAddress -> 2
                else -> 3
            }
        }
        return preferred.firstOrNull()?.second?.hostAddress
    }
}
