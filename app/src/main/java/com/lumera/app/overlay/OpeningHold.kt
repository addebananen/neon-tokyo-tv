package com.lumera.app.overlay

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.widget.ImageView
import com.lumera.app.R
import com.lumera.app.os.NeonOs

/**
 * Neon Tokyo OS: the picture Home shows stays on the glass while the app it opens gets ready. A new
 * window has nothing to draw until its first page is composed (half a second on the box, more than
 * ten on the slow 4K emulator), and until then it was bare night under Android's own bars (shot
 * 4k-189; YouTube's critic, round 77). The picture lies over everything from the press, the words
 * and the shade melting off it, and melts away once the app under it has drawn. It takes no key and
 * no focus. Its fades are the window manager's own, so they run while this process is busy opening.
 * Main thread only.
 */
internal object OpeningHold {
    private const val TAG = "OpeningHold"
    /** However long the app takes: then whatever is under it is seen. */
    private const val LONGEST_MS = 20_000L
    /** The picture fades in over this long ([R.style.Animation_NeonHold]): what opens may take its place after it. */
    private const val IN_MS = 200L

    private val main = Handler(Looper.getMainLooper())
    private var view: ImageView? = null
    private var windows: WindowManager? = null
    private var since = 0L
    private var target: String? = null
    private val tooLong = Runnable { lift("nothing came") }

    /** Whether [url]'s picture (the one on the screen) is now held over the opening of [activity]; false: open as usual. */
    fun over(context: Context, url: String?, activity: Class<out Activity>): Boolean {
        if (!NeonOs.box || url.isNullOrBlank()) return false
        val service = NeonOverlayService.current ?: return false
        if (view != null) lift("another opens")
        val still = pictureOf(context, url) ?: return false
        val wm = service.getSystemService(WindowManager::class.java) ?: return false
        // (cropped, as Home shows it: a wide film's picture with its bars cut off stood stretched, run 1095)
        val v = ImageView(service).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(still) }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply { title = "NeonOpeningHold"; windowAnimations = R.style.Animation_NeonHold }
        return runCatching { wm.addView(v, params) }.onFailure { Log.w(TAG, "could not hold the picture", it) }.onSuccess {
            view = v
            windows = wm
            since = SystemClock.uptimeMillis()
            target = activity.name
            main.postDelayed(tooLong, LONGEST_MS)
            Log.i(TAG, "held: Home's picture over ${activity.simpleName}, ${still.width}x${still.height}")
        }.isSuccess
    }

    /** The picture is on the glass: [open] what it is held over (two frames on, so it is drawn before the thread is busy). */
    fun then(open: () -> Unit) {
        val c = android.view.Choreographer.getInstance()
        c.postFrameCallback { c.postFrameCallback { main.post(open) } }
    }

    /** [activity] is coming forward: the picture goes once its next frame is on the screen. */
    fun under(activity: Activity) {
        if (view == null || activity.javaClass.name != target) return
        val root = activity.window?.decorView ?: return
        val said = Runnable { lift("${activity.javaClass.simpleName} drew") }
        root.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                root.viewTreeObserver.removeOnPreDrawListener(this)
                if (Build.VERSION.SDK_INT >= 29 && root.isHardwareAccelerated) root.viewTreeObserver.registerFrameCommitCallback { main.post(said) }
                else main.postDelayed(said, 50L)
                return true
            }
        })
        root.invalidate()
    }

    /** A window came forward: another's than the one waited for (Home again, a dialog of Android's) has nothing to be held over. */
    fun front(pkg: String, className: String?, own: String) {
        if (view == null) return
        if (pkg == own && (className == target || className?.endsWith("Activity") != true)) return
        // (Home's own last word as the picture comes up is not it coming back)
        if (pkg == own && SystemClock.uptimeMillis() - since < 600L) return
        lift("$className came")
    }

    fun lift(why: String) {
        main.removeCallbacks(tooLong)
        val v = view ?: return
        view = null
        target = null
        val stood = SystemClock.uptimeMillis() - since
        Log.i(TAG, "lifted after $stood ms: $why")
        val wm = windows
        windows = null
        // (never pulled away halfway in)
        main.postDelayed({ runCatching { wm?.removeView(v) } }, (IN_MS - stood).coerceAtLeast(0L))
    }

    private fun pictureOf(context: Context, url: String): Bitmap? {
        val memory = coil.Coil.imageLoader(context).memoryCache ?: return null
        return memory.keys.filter { it.key == url }.mapNotNull { memory[it]?.bitmap }.filter { !it.isRecycled }.maxByOrNull { it.width }?.takeIf { it.width >= 640 }
    }
}
