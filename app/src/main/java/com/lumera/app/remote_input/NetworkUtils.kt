package com.lumera.app.remote_input

import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Utility to get the device's local IPv4 address for the web server.
 */
object NetworkUtils {

    /**
     * Finds the first non-loopback IPv4 address on the device.
     * Returns null if no suitable address is found.
     */
    fun getLocalIpAddress(): String? {
        // On the OS box the home network's own address, never Wi-Fi Direct's (192.168.49.1 while
        // an Android phone shares its screen) or a VPN's: a phone given that address in a QR code
        // or a bookmark can't reach the box (function critic, phone features)
        if (com.lumera.app.os.NeonOs.active) homeNetworkAddress()?.let { return it }
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (networkInterface in interfaces) {
                // Skip loopback and down interfaces
                if (networkInterface.isLoopback || !networkInterface.isUp) continue

                for (address in networkInterface.inetAddresses) {
                    // Only consider IPv4 addresses
                    if (address is Inet4Address && !address.isLoopbackAddress) {
                        return address.hostAddress
                    }
                }
            }
        } catch (e: Exception) {
            if (com.lumera.app.BuildConfig.DEBUG) android.util.Log.w("NetworkUtils", "Failed to get local IP", e)
        }
        return null
    }

    /** Cable first, then Wi-Fi (wlan, not p2p): the address phones on the home network reach. */
    private fun homeNetworkAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual && (it.name.startsWith("eth") || it.name.startsWith("wlan")) }
            .sortedBy { if (it.name.startsWith("eth")) 0 else 1 }
            .firstNotNullOfOrNull { nic -> nic.inetAddresses.toList().firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress }
    }.getOrNull()
}
