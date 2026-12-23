package com.lumera.app.launcher

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** How the box is connected: by cable, Wi-Fi, something else, or not at all. */
internal enum class BoxLink { None, Wifi, Cable, Other }

/** How the box is connected now, and whether the internet answers. */
internal data class LinkNow(val link: BoxLink, val online: Boolean)

internal fun linkOf(context: Context): LinkNow {
    // (the app's own: one made for a screen is kept by ConnectivityManager.sInstance past the
    // screen's end, the health pass's heap read, run 51347074934)
    val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return LinkNow(BoxLink.None, false)
    val caps = runCatching { cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } }.getOrNull() ?: return LinkNow(BoxLink.None, false)
    val link = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> BoxLink.Cable
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> BoxLink.Wifi
        // (the default network another kind, a VPN or a test emulator's mobile one, while the box
        // is on Wi-Fi or a cable as well: named by that, so Settings says what the Control Center's
        // Wi-Fi page shows; round 47 read "Connected" here and "Wi-Fi" there)
        else -> {
            @Suppress("DEPRECATION")
            val all = runCatching { cm.allNetworks.mapNotNull { cm.getNetworkCapabilities(it) } }.getOrDefault(emptyList())
            when {
                all.any { it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) } -> BoxLink.Cable
                all.any { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) } -> BoxLink.Wifi
                else -> BoxLink.Other
            }
        }
    }
    return LinkNow(link, caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
}

/** The connection, kept up to date while the step shows. */
@Composable
internal fun rememberLink(): LinkNow {
    val context = LocalContext.current
    var now by remember { mutableStateOf(linkOf(context)) }
    DisposableEffect(Unit) {
<<<<<<< ours
=======
        // (through the app, not the screen: see rememberNetLink)
>>>>>>> theirs
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { now = linkOf(context) }
            override fun onLost(network: Network) { now = linkOf(context) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { now = linkOf(context) }
        }
        val on = runCatching { cm?.registerDefaultNetworkCallback(callback, Handler(Looper.getMainLooper())) }.isSuccess && cm != null
        onDispose { if (on) runCatching { cm?.unregisterNetworkCallback(callback) } }
    }
    return now
}

