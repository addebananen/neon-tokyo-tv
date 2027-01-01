package com.lumera.app.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.lumera.app.launcher.Glyph
import com.lumera.app.os.GameDrop
import com.lumera.app.os.GameUsb
import com.lumera.app.os.RootShell

/**
 * Neon Tokyo OS: a USB stick put in the box with games on it is noticed wherever the player is,
 * not only while the Add games sheet is up (function critic 8). Its games not on the box yet are
 * counted as root; on Home, Add games opens with the stick in it, ready to bring them in with one
 * press; over a game or an app a banner says so and nothing takes the screen.
 */
internal class UsbGames(
    private val context: Context,
    /** Whether Home itself is in front (not the film app or a game). */
    private val onHome: () -> Boolean,
    private val banner: (BannerNote) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null
    @Volatile private var lastAt = 0L

    fun start() {
        stop()
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action != Intent.ACTION_MEDIA_MOUNTED) return
                // (a stick with two volumes mounts twice in a moment: said once)
                val now = SystemClock.uptimeMillis()
                if (now - lastAt < 10_000L) return
                lastAt = now
                kotlin.concurrent.thread(name = "usb-games") { look() }
            }
        }
        val filter = IntentFilter(Intent.ACTION_MEDIA_MOUNTED).apply { addDataScheme("file") }
        // (sent by the system itself, which reaches a receiver that isn't exported, as the sheet's does)
        runCatching { ContextCompat.registerReceiver(context, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED) }
            .onSuccess { receiver = r }
    }

    fun stop() {
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
    }

    private fun look() {
        // (root reads the stick in the box's own mount space; without it, the sheet's own way,
        // Android's folder picker, is the one way in, so nothing is said here)
        if (!RootShell.possible) return
        // (a stick's files can be read a moment after it says it is in)
        Thread.sleep(2_500L)
        // (a copy of the saves that waited for it, and one from a box before this)
        com.lumera.app.os.RetroStick.again(context, 60_000L)
        runCatching { com.lumera.app.os.RetroStick.met(context) }
        val found = runCatching { GameUsb.scanAsRoot() }.getOrNull() ?: return
        val have = runCatching { GameDrop.list(context).map { it.name to it.bytes }.toSet() }.getOrDefault(emptySet())
        val fresh = found.filter { (GameDrop.safeName(it.name) to it.bytes) !in have }
        Log.i(TAG, "stick in: ${found.size} games on it, ${fresh.size} not on the box")
        if (fresh.isEmpty()) return
        main.post {
            if (onHome()) {
                // (on Home: Add games, where the stick's row brings them in)
                runCatching {
                    context.startActivity(
                        Intent(context, com.lumera.app.launcher.NeonHomeActivity::class.java)
                            .putExtra("tab", "games").putExtra("gamedrop", "usb")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                }.onFailure { Log.w(TAG, "no Add games: ${it.message}") }
            } else if (!com.lumera.app.control.Quiet.on(context)) {
                val n = fresh.size
                banner(BannerNote(Glyph.Stick, "USB stick", "$n ${if (n == 1) "game" else "games"} to add · Games › Add games"))
            }
        }
    }

    private companion object {
        const val TAG = "GameUsb"
    }
}
