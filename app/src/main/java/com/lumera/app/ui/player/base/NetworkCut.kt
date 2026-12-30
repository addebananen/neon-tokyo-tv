package com.lumera.app.ui.player.base

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.PlaybackException
import com.lumera.app.data.Online
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What a player does when the network goes in the middle of a film or a channel: it waits for it and
 * plays on where it was. One quick try was all there was, so a router starting again, or the box
 * moving from Wi-Fi to the cable, ended the film with a page of buttons.
 *
 * Told of every error with [lost] and of the picture being back with [back]; both, and what it calls
 * in return, on the main thread.
 */
internal class NetworkCut(context: Context, private val scope: CoroutineScope) {
    private val app = context.applicationContext
    private var since = 0L
    private var tries = 0
    private var job: Job? = null

    /** Waiting for the network, the player standing still. */
    val waiting: Boolean get() = job?.isActive == true

    /**
     * Whether [error] is the network's and there is still hope: [again] is then called once the box
     * is on a network again, or after a wait that grows. False when it is something else, or when it
     * has gone on for too long.
     */
    fun lost(error: PlaybackException, again: () -> Unit): Boolean {
        if (error.errorCode != PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED &&
            error.errorCode != PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        ) return false
        val now = SystemClock.elapsedRealtime()
        if (since == 0L) since = now
        // (with the internet there it is the source that is silent: it gets less time)
        if (now - since > (if (Online.answered(app)) SOURCE_MS else NETWORK_MS)) {
            back()
            return false
        }
        job?.cancel()
        job = scope.launch {
            if (Online.connected(app)) delay(waitMs(tries++))
            else {
                Log.i("NetworkCut", "no network: waiting for it")
                while (!Online.connected(app) && SystemClock.elapsedRealtime() - since < NETWORK_MS) delay(1_000L)
                // (its first moment on a new network has no names looked up yet)
                delay(1_000L)
                tries = 0
            }
            Log.i("NetworkCut", "playing on, ${(SystemClock.elapsedRealtime() - since) / 1000} s after the cut")
            again()
        }
        return true
    }

    /** It plays, or something else is to play: the next cut starts from the beginning. */
    fun back() {
        since = 0L
        tries = 0
        job?.cancel()
        job = null
    }

    companion object {
        private const val NETWORK_MS = 10 * 60_000L
        private const val SOURCE_MS = 3 * 60_000L

        /** 2, 4, 8, 16 and then 30 seconds. */
        fun waitMs(tries: Int): Long = (2_000L shl tries.coerceIn(0, 4)).coerceAtMost(30_000L)
    }
}
