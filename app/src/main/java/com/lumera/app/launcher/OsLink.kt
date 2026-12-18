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
internal enum class NetLink { None, Wifi, Cable, Other }

/** How the box is connected now, and whether the internet answers. */
internal data class LinkNow(val link: NetLink, val online: Boolean)

internal fun linkOf(context: Context): LinkNow {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return LinkNow(NetLink.None, false)
    val caps = runCatching { cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } }.getOrNull() ?: return LinkNow(NetLink.None, false)
    val link = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetLink.Cable
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetLink.Wifi
        else -> NetLink.Other
    }
    return LinkNow(link, caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
}

/** The connection, kept up to date while the step shows. */
@Composable
internal fun rememberLink(): LinkNow {
    val context = LocalContext.current
    var now by remember { mutableStateOf(linkOf(context)) }
    DisposableEffect(Unit) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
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

