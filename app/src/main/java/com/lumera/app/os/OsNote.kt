package com.lumera.app.os

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.lumera.app.R
import com.lumera.app.overlay.NeonOverlayService

/**
 * Neon Tokyo OS: a word in passing, said in one place and one shape wherever it comes from: top
 * centre, [TOP] dp down, on the panels' own night, a lamp at its left that is amber when something
 * didn't go through. It takes no focus, a new one takes the last one's place at once, and it
 * stands as long as it takes to read. (Whole-OS critic round 62: notes stood in five places, on
 * pictures and words; what went through Android's own came grey at the foot.) A screen that draws
 * its own note in Compose puts it at the same [TOP]. In the Google TV app this is Android's toast.
 */
object OsNote {
    /** Where every note stands, in dp from the top of the screen. */
    const val TOP = 48

    /** The CI's picture: a note held this long, as its emulator can take seconds to draw one. */
    @Volatile internal var held = 0L

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var shown: View? = null
    private var toast: Toast? = null

    fun say(context: Context, words: String, long: Boolean = false) {
        if (!NeonOs.active) {
            Toast.makeText(context, words, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
            return
        }
        Log.i("OsNote", words)
        if (Looper.myLooper() == Looper.getMainLooper()) show(context, words, long) else main.post { show(context, words, long) }
    }

    /** What didn't go through, by its words. */
    internal fun refuses(words: String): Boolean = REFUSED.containsMatchIn(words)
    private val REFUSED = Regex("n[\u2019']t\\b|\\bno longer\\b|\\bcould not\\b|^nothing\\b", RegexOption.IGNORE_CASE)

    /** How long [words] stand: two and a half seconds and a twentieth for each letter past twenty, six at most. */
    internal fun standsMs(words: String, long: Boolean): Long =
        (2_500L + 50L * (words.length - 20).coerceAtLeast(0)).coerceIn(if (long || refuses(words)) 4_000L else 2_500L, 6_000L)

    private fun show(context: Context, words: String, long: Boolean) {
        clear()
        val service = NeonOverlayService.current
        if (service == null) return android(context, words, long)
        val wm = service.getSystemService(WindowManager::class.java) ?: return android(context, words, long)
        val d = service.resources.displayMetrics.density
        val plate = plate(service, words)
        // (room round the plate for its shadow, and for the way it comes down)
        val room = FrameLayout(service).apply {
            clipChildren = false; clipToPadding = false
            setPadding((24 * d).toInt(), (20 * d).toInt(), (24 * d).toInt(), (28 * d).toInt())
            addView(plate)
        }
        val at = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = ((TOP - 20) * d).toInt()
            title = "OsNote"
        }
        if (runCatching { wm.addView(room, at) }.isFailure) return android(context, words, long)
        shown = room
        plate.alpha = 0f
        if (!OsAccess.still) plate.translationY = -10f * d
        plate.animate().alpha(1f).translationY(0f).setDuration(200).setInterpolator(EASE).withEndAction { Log.i("OsNote", "stands") }.start()
        main.postDelayed({
            if (shown !== room) return@postDelayed
            plate.animate().alpha(0f).translationY(if (OsAccess.still) 0f else -6f * d).setDuration(170).withEndAction { if (shown === room) clear() }.start()
        }, maxOf(standsMs(words, long), held).also { held = 0L })
    }

    private fun clear() {
        shown?.let { v -> runCatching { v.context.getSystemService(WindowManager::class.java)?.removeViewImmediate(v) } }
        shown = null
        runCatching { toast?.cancel() }
        toast = null
    }

    /** Without the overlay service: Android's own window, with the same plate in the same place while the app is in front. */
    @Suppress("DEPRECATION")
    private fun android(context: Context, words: String, long: Boolean) {
        val app = context.applicationContext
        val length = if (long || standsMs(words, false) > 3_000L) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
        val t = runCatching {
            Toast(app).apply {
                duration = length
                view = plate(app, words)
                setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, (TOP * app.resources.displayMetrics.density).toInt())
            }
        }.getOrElse { Toast.makeText(app, words, length) }
        toast = t
        t.show()
    }

    private fun plate(context: Context, words: String): View {
        val d = context.resources.displayMetrics.density
        val lamp = if (refuses(words)) 0xFFFFB86B.toInt() else 0xFF39C4FF.toInt()
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((18 * d).toInt(), (11 * d).toInt(), (20 * d).toInt(), (11 * d).toInt())
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xF5142A5C.toInt(), 0xF5091334.toInt())).apply {
                cornerRadius = 22 * d
                setStroke(d.toInt().coerceAtLeast(1), if (OsAccess.contrast) 0x99FFFFFF.toInt() else 0x2EFFFFFF)
            }
            elevation = 10 * d
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, 22 * d)
            }
            addView(View(context).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(lamp); setStroke((3 * d).toInt(), lamp and 0x00FFFFFF or 0x55000000) }
            }, LinearLayout.LayoutParams((12 * d).toInt(), (12 * d).toInt()).apply { marginEnd = (11 * d).toInt() })
            addView(TextView(context).apply {
                text = words
                textSize = 15f
                setTextColor(Color.WHITE)
                typeface = runCatching { context.resources.getFont(if (OsAccess.bold) R.font.outfit_bold else R.font.outfit_medium) }.getOrNull() ?: typeface
                maxLines = 2
                maxWidth = (440 * d).toInt()
            })
        }
    }

    private val EASE by lazy { PathInterpolator(0.2f, 0f, 0f, 1f) }
}
