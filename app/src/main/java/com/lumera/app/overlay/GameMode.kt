package com.lumera.app.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.lumera.app.launcher.Glyph
import com.lumera.app.os.OsGames

/**
 * Neon Tokyo OS: game mode. While a game is in front the box asks the TV for its own low-latency
 * mode (HDMI ALLM, Android's "minimal post-processing"): Android asks for it as long as any window
 * on the screen prefers it, so a window of a single clear pixel that prefers it is enough, whatever
 * the game itself asks. It goes as soon as something that isn't a game comes to the front, and the
 * TV returns to the picture it had.
 */
internal class GameMode(private val context: Context, private val banner: (BannerNote) -> Unit) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private var game: String? = null

    /** What is in front changed: a game takes game mode, anything else lets it go. */
    fun front(pkg: String) {
        if (pkg == context.packageName || pkg == "com.android.systemui" || pkg == "android") return
        // (a classic game the game menu left paused carries on as its RetroArch comes back)
        GameBar.cameBack(pkg)
        // (and an app game quit from the menu, started again before its end came, is kept)
        GameBar.calledOff(pkg)
        // (Dolphin in front is never left held still: a menu of an OS app that ended while it
        // held it can't let it go itself)
        // (root possible, not only granted in this run: after the OS app has started again, a
        // Dolphin it held still under its menu is let go as it comes to the front; function critic 8)
        if (pkg == com.lumera.app.os.RetroLibrary.DOLPHIN && com.lumera.app.os.RootShell.possible && !GameBar.anyOpen) kotlin.concurrent.thread(name = "dolphin-go") {
            com.lumera.app.os.RootShell.run("for p in \$(pidof '${pkg}'); do kill -CONT \$p; done; echo ok")
        }
        if (com.lumera.app.os.PcLibrary.isMoonlight(pkg)) com.lumera.app.os.PcLibrary.stale()
        if (OsGames.isGame(context, pkg)) {
            OsGames.played(context, pkg)
            if (game == pkg) return
            val first = game == null
            // the time on the game before, as another takes the front
            game?.let { addTime(it) }
            if (!first) OsGames.since = android.os.SystemClock.elapsedRealtime()
            game = pkg
            OsGames.inFront = pkg
            if (first) { OsGames.since = android.os.SystemClock.elapsedRealtime(); OsGames.pausedMs = 0L }
            hear(true)
            follow()
            apply(announce = first)
            // (the assistant's ears and voice, most of a gigabyte, go back to the game; its button still brings them)
            if (first) com.lumera.app.assist.Assist.rest()
            // Instant replay keeps the last half minute of it from now on; not of a PC's stream,
            // whose 4K HDR picture mirrored again weighs on the box and records washed out (the
            // PC keeps its own; function critic 4)
            GameClips.gameChanged(context, pkg.takeUnless { com.lumera.app.os.PcLibrary.isMoonlight(it) })
        } else if (game != null) {
            release()
        }
    }

    /** Holds or lets go of the TV's low-latency mode for the game in front, as the mode says now. */
    private fun apply(announce: Boolean) {
        // (the game's own choice where it has one, else the box's)
        val on = OsGames.modeFor(context, game) == OsGames.Mode.Auto
        if (on) {
            OsGames.playing = game
            hold()
        } else {
            OsGames.playing = null
            unhold()
        }
        // The controllers' light bars go neon pink for the game
        OsGames.lightAll(context)
        // Said once as a game starts, not again on every screen inside it
        if (announce && on) banner(BannerNote(Glyph.Pulse, "Game mode", if (lowLatencyOnTv()) "On · low latency" else "On"))
        Log.i(TAG, "${if (on) "on" else "off (by choice)"} for $game")
    }

    /** Game mode was turned on or off from the game bar: the game in front follows at once. */
    fun modeChanged() {
        if (game != null) apply(announce = false)
    }

    /** True where the screen says it can switch to the TV's low-latency mode. */
    private fun lowLatencyOnTv(): Boolean = Build.VERSION.SDK_INT >= 30 && runCatching {
        context.getSystemService(android.hardware.display.DisplayManager::class.java)
            ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.isMinimalPostProcessingSupported == true
    }.getOrDefault(false)

    private fun hold() {
        if (view != null || Build.VERSION.SDK_INT < 30) return
        val pixel = View(context)
        val params = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.START or Gravity.TOP
            title = "NeonGameMode"
            preferMinimalPostProcessing = true
        }
        runCatching { windows.addView(pixel, params) }
            .onSuccess { view = pixel }
            .onFailure { Log.w(TAG, "could not hold game mode", it) }
    }

    /**
     * [ms] of play added to [pkg], and to the classic game it was playing (RetroArch's or Dolphin's
     * game started last from Home): each classic game its own time, not every one RetroArch's
     * (function critic 10).
     */
    private fun addPlayed(pkg: String, ms: Long) {
        OsGames.addPlay(context, pkg, ms)
        com.lumera.app.os.RetroLibrary.timed(context, pkg)?.let { OsGames.addPlay(context, OsGames.classicKey(it.path), ms) }
    }

    fun release() {
        GameBar.wentAway()
        // (a classic game left: its saves copied out of RetroArch's own data, beside the games)
        game?.takeIf { OsGames.serviceOf(it)?.name == "RetroArch" }?.let { com.lumera.app.os.RetroLibrary.backupSaves(context, it); com.lumera.app.os.RetroLeft.left() }
        // (Dolphin writes its own where the copies take them from; and after any other, what was owed)
        game?.let { if (OsGames.serviceOf(it)?.name == "Dolphin") com.lumera.app.os.RetroStick.soon(context) else com.lumera.app.os.RetroStick.again(context) }
        hear(false)
        clock.removeCallbacks(ask)
        clock.removeCallbacks(keep)
        game?.let { addTime(it) }
        if (game != null) GameClips.gameChanged(context, null)
        game = null
        OsGames.inFront = null
        OsGames.since = 0L
        OsGames.playing = null
        OsGames.lightAll(context)
        if (unhold()) Log.i(TAG, "off")
        com.lumera.app.assist.Assist.warm()
    }

    /** The play time so far put down to the game known now, and counted afresh from here: RetroArch turned to another. */
    private fun bank() {
        val pkg = game ?: return
        if (OsGames.since <= 0L) return
        addTime(pkg)
        OsGames.since = android.os.SystemClock.elapsedRealtime()
    }

    // Asks RetroArch once a minute what it plays: a game changed in its own menu got none of its
    // time, all of it going to the one started from Home (function critic 14). A word over the
    // box's own loopback, answered in a millisecond, off the main thread
    private val clock = android.os.Handler(android.os.Looper.getMainLooper())
    private val ask = object : Runnable {
        override fun run() {
            val pkg = game?.takeIf { OsGames.serviceOf(it)?.name == "RetroArch" } ?: return
            clock.postDelayed(this, ASK_EVERY_MS)
            if (OsGames.demo || OsGames.since <= 0L) return
            kotlin.concurrent.thread(name = "retro-ask") {
                val s = com.lumera.app.os.RetroCommand.status() ?: return@thread
                val said = s.game ?: return@thread
                clock.post { if (game == pkg) com.lumera.app.os.RetroLibrary.heard(context, pkg, said, s.system) { bank() } }
            }
        }
    }

    // Keeps where the game is after ten minutes of play, the next time it stands still under the menu, or in
    // play once twenty have gone, at a moment no button is down (a breath of the game goes to it, and a quick
    // save made in the same breath would land in the wrong slot), and the saves copied beside the games
    // after: the box losing its power costs minutes, not the evening
    private var keptAt = 0L
    private val keep = object : Runnable {
        override fun run() {
            val pkg = game?.takeIf { OsGames.serviceOf(it)?.name == "RetroArch" } ?: return
            val quiet = { keysDown.isEmpty() && android.os.SystemClock.uptimeMillis() - keyAt > QUIET_MS }
            // (the screen off: nothing plays)
            if (OsGames.demo || OsGames.since <= 0L || !quiet()) { clock.postDelayed(this, if (OsGames.since <= 0L) KEEP_EVERY_MS else QUIET_MS); return }
            GameBar.keepOn(playing = android.os.SystemClock.uptimeMillis() - keptAt > 2 * KEEP_EVERY_MS, quiet) { kept ->
                if (kept) com.lumera.app.os.RetroLibrary.backupSaves(context, pkg)
                if (kept) keptAt = android.os.SystemClock.uptimeMillis()
                clock.post { if (game == pkg) { clock.removeCallbacks(this); clock.postDelayed(this, if (kept) KEEP_EVERY_MS else QUIET_MS * 2) } }
            }
        }
    }

    private fun follow() {
        clock.removeCallbacks(ask)
        clock.removeCallbacks(keep)
        banker = { bank() }
        if (game?.let { OsGames.serviceOf(it)?.name } == "RetroArch") { clock.postDelayed(ask, ASK_EVERY_MS); keptAt = android.os.SystemClock.uptimeMillis(); clock.postDelayed(keep, KEEP_EVERY_MS) }
    }

    private fun addTime(pkg: String) {
        if (OsGames.since > 0L) addPlayed(pkg, (android.os.SystemClock.elapsedRealtime() - OsGames.since - OsGames.pausedMs).coerceAtLeast(0L))
        OsGames.pausedMs = 0L
    }

    // The screen off with the game still in front (the box put to sleep from it) isn't play: its time
    // is added as the screen goes and runs on from the wake. A night of it was "Played 10 h this week",
    // and past a day the evening's own play was lost with it (the speed critic, round 16)
    private val screen = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, intent: android.content.Intent) {
            val pkg = game ?: return
            if (intent.action == android.content.Intent.ACTION_SCREEN_OFF) {
                addTime(pkg)
                OsGames.since = 0L
            } else if (OsGames.since == 0L) OsGames.since = android.os.SystemClock.elapsedRealtime()
        }
    }
    private var hearing = false

    /** Follows the screen while a game is in front. */
    private fun hear(on: Boolean) {
        if (on == hearing) return
        hearing = on
        runCatching {
            if (on) androidx.core.content.ContextCompat.registerReceiver(
                context, screen,
                android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF).apply { addAction(android.content.Intent.ACTION_SCREEN_ON) },
                androidx.core.content.ContextCompat.RECEIVER_EXPORTED
            ) else context.unregisterReceiver(screen)
        }.onFailure { Log.w(TAG, "the screen can't be followed: ${it.message}") }
    }

    private fun unhold(): Boolean {
        val pixel = view ?: return false
        view = null
        runCatching { windows.removeViewImmediate(pixel) }
        return true
    }

    companion object {
        private const val TAG = "GameMode"
        private const val ASK_EVERY_MS = 60_000L
        private const val KEEP_EVERY_MS = 10 * 60_000L
        private const val QUIET_MS = 1_300L
        /** When a key last went down or up, of any remote or pad (the service hears them all), and those held. */
        @Volatile private var keyAt = 0L
        private val keysDown: MutableSet<Long> = java.util.concurrent.ConcurrentHashMap.newKeySet()

        /** Every key the service hears. (One whose going up was never heard is let go of as its pad presses it again, or after a minute.) */
        fun key(e: android.view.KeyEvent, now: Long) {
            if (now - keyAt > 60_000L) keysDown.clear()
            keyAt = now
            val k = e.deviceId.toLong() shl 32 or e.keyCode.toLong()
            if (e.action == android.view.KeyEvent.ACTION_DOWN) keysDown += k else keysDown -= k
        }

        /** Puts the play time so far down to the game known now (the game menu finds RetroArch in another). */
        internal var banker: (() -> Unit)? = null
    }
}
