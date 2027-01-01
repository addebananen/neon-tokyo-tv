package com.lumera.app.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.WindowManager
import com.lumera.app.os.NeonOs

/**
 * Neon Tokyo OS: Home was asked for over a classic game, which is kept where it is first: half a
 * second, up to four, in which the press showed nothing (speed critic, round 30). Night comes down
 * over the game at the press and lifts from Home as it stands there. The veil takes no key and no
 * focus, so RetroArch goes on being asked under it.
 */
internal class HomeVeil(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var view: View? = null
    private val tooLong = Runnable { lift() }

    fun down() {
        if (!NeonOs.box || view != null) return
        val v = View(context).apply { setBackgroundColor(Color.rgb(3, 7, 18)); alpha = 0f }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { title = "NeonHomeVeil" }
        runCatching { windows.addView(v, params) }.onFailure { Log.w("GameBar", "no veil over the game", it) }.onSuccess {
            view = v
            v.animate().alpha(1f).setDuration(180L).start()
            Log.i("GameBar", "home asked for: night over the game")
        }
        main.removeCallbacks(tooLong)
        main.postDelayed(tooLong, LONGEST_MS)
    }

    /** Home stands under it (or nothing came): away. */
    fun lift() {
        main.removeCallbacks(tooLong)
        val v = view ?: return
        view = null
        v.animate().alpha(0f).setStartDelay(60L).setDuration(220L).withEndAction { runCatching { windows.removeViewImmediate(v) } }.start()
    }

    fun gone() {
        main.removeCallbacks(tooLong)
        view?.let { runCatching { windows.removeViewImmediate(it) } }
        view = null
    }

    private companion object {
        /** The keep's own longest wait and a moment for Home. */
        const val LONGEST_MS = 4_800L
    }
}
