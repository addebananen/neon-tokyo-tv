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
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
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
    /** However long the app takes: then whatever is under it is seen (the software emulator takes ten seconds over a first frame). */
    private val LONGEST_MS = if (com.lumera.app.tvtune.TvTune.isEmulator) 20_000L else 8_000L
    /** What opens says nothing of itself for this long: [say] comes up on the picture. */
    private const val QUIET_MS = 1_400L
    /** The same thing asked for again this soon is the same press. */
    private const val TWICE_MS = 900L
    /** The picture fades in over this long ([R.style.Animation_NeonHold]): what opens may take its place after it. */
    private const val IN_MS = 200L

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var view: FrameLayout? = null
    private var windows: WindowManager? = null
    private var since = 0L
    private var target: String? = null
    private var asked: String? = null
    private var askedAt = 0L
    private val tooLong = Runnable { lift("nothing came") }

    val up: Boolean get() = view != null

    /**
     * Opens [what] (its own id: the same one pressed again while it opens is the same press, and is
     * not begun twice) with [start], under the first of [pictures] that is in memory: the ones on the
     * screen, or that it opens on. None there, it opens as usual. [start] is told whether a picture
     * is held, and says whether anything opened. [say]: what the picture says if it takes its time.
     */
    fun open(context: Context, what: String, pictures: List<String?>, activity: Class<out Activity>, say: String? = null, start: (held: Boolean) -> Boolean) {
        val now = SystemClock.uptimeMillis()
        if (NeonOs.box && asked == what && (now - askedAt < TWICE_MS || (view != null && target == activity.name))) {
            Log.i(TAG, "pressed again, it is opening: $what")
            return
        }
        asked = what
        askedAt = now
        if (!pictures.any { over(context, it, activity, say) }) { if (!start(false)) asked = null; return }
        then { if (!start(true)) { asked = null; lift("could not open") } }
    }

    /** Whether [url]'s picture (the one on the screen) is now held over the opening of [activity]; false: open as usual. */
    private fun over(context: Context, url: String?, activity: Class<out Activity>, say: String?): Boolean {
        if (!NeonOs.box || url.isNullOrBlank()) return false
        val service = NeonOverlayService.current ?: return false
        val still = pictureOf(context, url) ?: return false
        if (view != null) lift("another opens")
        val wm = service.getSystemService(WindowManager::class.java) ?: return false
        // (cropped, as Home shows it: a wide film's picture with its bars cut off stood stretched, run 1095)
        val v = FrameLayout(service)
        v.addView(ImageView(service).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(still) }, FrameLayout.LayoutParams(-1, -1))
        if (say != null) words(v, say)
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

    /** [say] at the foot of [on], in the OS's own letters, once it has been quiet for a while. */
    private fun words(on: FrameLayout, say: String) {
        val dp = on.resources.displayMetrics.density
        val t = TextView(on.context).apply {
            text = say
            setTextColor(android.graphics.Color.WHITE)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 15f)
            setShadowLayer(10f * dp, 0f, 1f * dp, 0xB0000000.toInt())
            runCatching { typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.outfit_medium) }
            alpha = 0f
        }
        on.addView(t, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { leftMargin = (48 * dp).toInt(); bottomMargin = (40 * dp).toInt() })
        t.animate().alpha(0.92f).setStartDelay(QUIET_MS).setDuration(240L).start()
    }

    /** The picture is on the glass: [open] what it is held over (two frames on, so it is drawn before the thread is busy). */
    private fun then(open: () -> Unit) {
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

    /** A key goes down while the picture stands ([code]; any thread): whoever pressed it is done looking at it. The press that opened it, made again, is not one. */
    fun key(code: Int) {
        if (view == null || code in OPENS) return
        main.post { lift("a key") }
    }

    @Volatile private var taken = 0

    /**
     * An OK or a play made again while the picture stands goes no further than this: the page being
     * built under it took it as a new press of its own Play, and began looking for the film's sources
     * all over (speed critic, round 33). True: it is ours, and so is its release. Any thread.
     */
    fun takes(event: android.view.KeyEvent): Boolean {
        val code = event.keyCode
        if (code !in OPENS || code in VOLUME) return false
        if (event.action == android.view.KeyEvent.ACTION_DOWN) {
            val ours = view != null && (event.repeatCount == 0 || taken == code)
            taken = if (ours) code else 0
            return ours
        }
        return (taken == code).also { if (it) taken = 0 }
    }

    private val VOLUME = setOf(android.view.KeyEvent.KEYCODE_VOLUME_UP, android.view.KeyEvent.KEYCODE_VOLUME_DOWN, android.view.KeyEvent.KEYCODE_VOLUME_MUTE)
    private val OPENS = setOf(
        android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_NUMPAD_ENTER, android.view.KeyEvent.KEYCODE_BUTTON_A,
        android.view.KeyEvent.KEYCODE_MEDIA_PLAY, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        android.view.KeyEvent.KEYCODE_VOLUME_UP, android.view.KeyEvent.KEYCODE_VOLUME_DOWN, android.view.KeyEvent.KEYCODE_VOLUME_MUTE
    )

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
        asked = null
        val stood = SystemClock.uptimeMillis() - since
        Log.i(TAG, "lifted after $stood ms: $why")
        com.lumera.app.os.OsWay.seen()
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
