package com.lumera.app.os.share

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Neon Tokyo OS: tells the box's listeners for the network's own calls (the Cast list's searches,
 * neontokyo.local) that the box is on another network now, or on one at last. They join a multicast
 * group, which is one network card's: joined before the box had a network it fails, and joined on
 * Wi-Fi it hears nothing once the cable is in.
 */
internal object NetChange {
    private val again = CopyOnWriteArraySet<() -> Unit>()
    private var watching = false
    @Volatile private var last: Network? = null

    /** [rejoin] is called (on Android's connectivity thread: only close or wake something) when the network is another. */
    @Synchronized
    fun watch(context: Context, rejoin: () -> Unit) {
        again += rejoin
        if (watching) return
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
        // (the network the listeners joined on already is no change)
        last = runCatching { cm.activeNetwork }.getOrNull()
        watching = runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (last == network) return
                    last = network
                    again.forEach { runCatching(it) }
                }

                override fun onLost(network: Network) {
                    // (the same network back is a new Network, so nothing is missed by keeping it)
                    if (last == network) last = null
                }
            })
        }.onFailure { Log.w("NetChange", "not told of the network: ${it.message}") }.isSuccess
    }

    fun unwatch(rejoin: () -> Unit) {
        again -= rejoin
    }
}

/**
 * How long a listener that couldn't start (no network yet, the port still taken) waits before it
 * tries again: longer each time up to a minute, and at once when [poke]d.
 */
internal class RetryWait {
    private val lock = Object()
    private var tries = 0
    private var poked = false

    /** The network is another: whoever waits tries now, and the waits start short again. */
    fun poke() = synchronized(lock) { poked = true; tries = 0; lock.notifyAll() }

    /** It started: the next failure waits the shortest time. */
    fun worked() = synchronized(lock) { tries = 0 }

    fun nextMs(): Long = synchronized(lock) { (2_000L shl tries.coerceAtMost(5)).coerceAtMost(60_000L).also { tries++ } }

    fun await() {
        val ms = nextMs()
        synchronized(lock) {
            if (!poked) lock.wait(ms)
            poked = false
        }
    }
}
