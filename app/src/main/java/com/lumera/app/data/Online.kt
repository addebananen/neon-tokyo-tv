package com.lumera.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Whether the TV has a network now: a box just switched on, or just woken, has none for a while. */
internal object Online {
    /** On a network that leads out. */
    fun connected(context: Context): Boolean = has(context, NetworkCapabilities.NET_CAPABILITY_INTERNET)

    /** And Android has tried it and got an answer. */
    fun answered(context: Context): Boolean = has(context, NetworkCapabilities.NET_CAPABILITY_VALIDATED)

    private fun has(context: Context, what: Int): Boolean = runCatching {
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
        cm?.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(what) == true
    }.getOrDefault(false)
}
