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
        val isGame = OsGames.isGame(context, pkg)
        if (isGame) OsGames.played(context, pkg)
        if (isGame && OsGames.mode(context) == OsGames.Mode.Auto) {
            if (game == pkg) return
            val first = game == null
            game = pkg
            OsGames.playing = pkg
            hold()
            // The controllers' light bars go neon pink for the game
            if (first) OsGames.lightAll(context)
            // Said once as a game starts, not again on every screen inside it
            if (first) banner(BannerNote(Glyph.Gamepad, "Game mode", if (lowLatencyOnTv()) "Low latency on the TV" else "On"))
            Log.i(TAG, "on for $pkg")
        } else if (game != null) {
            release()
        }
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

    fun release() {
        game = null
        OsGames.playing = null
        OsGames.lightAll(context)
        val pixel = view ?: return
        view = null
        runCatching { windows.removeViewImmediate(pixel) }
        Log.i(TAG, "off")
    }

    companion object {
        private const val TAG = "GameMode"
    }
}
