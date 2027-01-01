package com.lumera.app.overlay

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.concurrent.Executors

/**
 * A still of the screen as the Control Center opens, for its glass to blur and bend: over another
 * app nothing can be blurred live, so the glass takes what lay there a moment before. It is made
 * small on the graphics chip (the blur needs no more), and kept only while the panel is open.
 *
 * A film behind copy protection comes out black: then there is no still, and the panel keeps its
 * smoked glass.
 */
internal object ScreenStill {
    private const val TAG = "ScreenStill"

    /** Wide enough for glass that bends sharp lines a little, small enough to cost nothing. */
    private const val WIDTH = 960

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "screen-still").apply { isDaemon = true } }

    /** Takes the still; [done] runs on the main thread with it, or with null. */
    fun take(service: AccessibilityService, wide: Int = WIDTH, done: (ImageBitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) return done(null)
        // (asked from the worker: the system can sit on the question itself, 5 s on a busy emulator in
        // run 784, and on the main thread the panel then missed its own "a moment later without it")
        worker.execute {
            runCatching { capture(service, wide, done) }.onFailure {
                Log.w(TAG, "No still: ${it.javaClass.simpleName}")
                main.post { done(null) }
            }
        }
    }

    /**
     * A still of our own window, film and glass included, without asking the system: the wallpaper's
     * surface and what is drawn over it are read each for themselves and laid on each other. Sooner
     * than [take], with no second's wait between two, and there without the service.
     * [done] runs on the main thread with it, or with null.
     */
    fun own(activity: Activity, wide: Int = WIDTH, done: (ImageBitmap?) -> Unit) {
        val window = activity.window
        val root = window.decorView
        if (root.width <= 0 || root.height <= 0) return done(null)
        val w = wide.coerceAtMost(root.width)
        val k = w / root.width.toFloat()
        val h = (root.height * k).toInt().coerceAtLeast(1)
        val film = surfaceIn(root)
        val at = IntArray(2).also { film?.getLocationInWindow(it) }
        fun refused(what: String, code: Int) { Log.i(TAG, "No still of our own: $what, code $code"); done(null) }
        runCatching {
            val over = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            PixelCopy.request(window, over, { r ->
                if (r != PixelCopy.SUCCESS) return@request refused("the window", r)
                if (film == null) return@request done(over.takeUnless { blank(it) }?.asImageBitmap())
                runCatching {
                    val under = Bitmap.createBitmap((film.width * k).toInt().coerceAtLeast(1), (film.height * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    PixelCopy.request(film, under, { s ->
                        if (s != PixelCopy.SUCCESS) return@request refused("the wallpaper", s)
                        // (two screenfuls to lay on each other: not on the main thread)
                        worker.execute {
                            val whole = runCatching {
                                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                                    val canvas = Canvas(it)
                                    canvas.drawColor(android.graphics.Color.BLACK)
                                    canvas.drawBitmap(under, at[0] * k, at[1] * k, null)
                                    canvas.drawBitmap(over, 0f, 0f, null)
                                }.takeUnless { blank(it) }?.asImageBitmap()
                            }.getOrNull()
                            under.recycle(); over.recycle()
                            main.post { done(whole) }
                        }
                    }, main)
                }.onFailure { refused(it.javaClass.simpleName, -1) }
            }, main)
        }.onFailure { refused(it.javaClass.simpleName, -1) }
    }

    /** The surface under the window that is on the screen (Home's wallpaper with its glass), if any. */
    private fun surfaceIn(view: View): SurfaceView? {
        if (view.visibility != View.VISIBLE) return null
        if (view is SurfaceView) return view.takeIf { it.width > 0 && it.height > 0 && it.holder.surface?.isValid == true }
        if (view is ViewGroup) for (i in 0 until view.childCount) surfaceIn(view.getChildAt(i))?.let { return it }
        return null
    }

    @RequiresApi(30)
    private fun capture(service: AccessibilityService, wide: Int, done: (ImageBitmap?) -> Unit) {
        service.takeScreenshot(Display.DEFAULT_DISPLAY, worker, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(shot: AccessibilityService.ScreenshotResult) {
                val buffer = shot.hardwareBuffer
                val still = try {
                    val whole = Bitmap.wrapHardwareBuffer(buffer, shot.colorSpace)
                    val small = whole?.let { shrink(it, wide) }
                    whole?.recycle()
                    small?.takeUnless { blank(it) }?.asImageBitmap()
                } catch (e: Throwable) {
                    Log.w(TAG, "Still failed: ${e.javaClass.simpleName}")
                    null
                } finally {
                    buffer.close()
                }
                main.post { done(still) }
            }

            override fun onFailure(errorCode: Int) {
                // Too soon after the app switcher's own picture, or not allowed
                Log.i(TAG, "No still, code $errorCode")
                main.post { done(null) }
            }
        })
    }

    @RequiresApi(30)
    private fun shrink(hardware: Bitmap, wide: Int): Bitmap? {
        val w = wide.coerceAtMost(hardware.width)
        val h = (w * hardware.height / hardware.width.coerceAtLeast(1)).coerceAtLeast(1)
        return runCatching { shrinkOnChip(hardware, w, h) }.getOrNull()
            ?: runCatching {
                val soft = hardware.copy(Bitmap.Config.ARGB_8888, false)
                Bitmap.createScaledBitmap(soft, w, h, true).also { if (it !== soft) soft.recycle() }
            }.getOrNull()
    }

    @RequiresApi(30)
    private fun shrinkOnChip(hardware: Bitmap, w: Int, h: Int): Bitmap? {
        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 1, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
        val node = RenderNode("screen-still")
        val renderer = HardwareRenderer()
        try {
            node.setPosition(0, 0, w, h)
            val canvas = node.beginRecording()
            canvas.drawBitmap(hardware, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
            node.endRecording()
            renderer.setSurface(reader.surface)
            renderer.setContentRoot(node)
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            val image = reader.acquireNextImage() ?: return null
            return image.use {
                val buffer = it.hardwareBuffer ?: return null
                try {
                    Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB))?.let { onChip ->
                        onChip.copy(Bitmap.Config.ARGB_8888, false).also { onChip.recycle() }
                    }
                } finally {
                    buffer.close()
                }
            }
        } finally {
            renderer.destroy()
            node.discardDisplayList()
            reader.close()
        }
    }

    /** All but black: a protected film, or the screen between two pages. */
    private fun blank(bitmap: Bitmap): Boolean {
        var brightest = 0
        for (gy in 1..7) for (gx in 1..11) {
            val c = bitmap.getPixel(bitmap.width * gx / 12, bitmap.height * gy / 8)
            val l = ((c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)) / 3
            if (l > brightest) brightest = l
        }
        return brightest < 14
    }
}
