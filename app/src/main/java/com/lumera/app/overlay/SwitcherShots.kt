package com.lumera.app.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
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
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Display
import androidx.annotation.RequiresApi
import com.lumera.app.launcher.AppLeave
import com.lumera.app.launcher.RecentApps
import com.lumera.app.os.NeonOs
import java.util.concurrent.Executors

/**
 * The app switcher's pictures: while an app is in front, the overlay service takes a small
 * picture of the screen now and then, so the app's card shows where it was left, as on Apple TV.
 * Pictures stay on the TV, in Neon Tokyo's cache, one per app, and go when the app is closed.
 *
 * A film behind copy protection comes out black; such a picture is not kept, and the card keeps
 * the last one that showed something, or the app's banner.
 */
internal class SwitcherShots(private val service: AccessibilityService) {
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            r.run()
        }, "switcher-shots").apply { isDaemon = true }
    }
    // Read from the key thread too (Home pressed), written on the main thread
    @Volatile private var current: String? = null
    private var busy = false
    private val tick = Runnable { capture() }

    /** Neon Tokyo OS: a picture taken as Home goes down has its own thread, never behind a periodic one. */
    private val leaveWorkerLazy = lazy {
        Executors.newSingleThreadExecutor { r -> Thread(r, "switcher-leave").apply { isDaemon = true } }
    }
    private val leaveWorker by leaveWorkerLazy
    private var leftAt = 0L

    /**
     * [pkg] came to the front ([className] its window): the app is recorded, and its pictures
     * start a moment later. Neon Tokyo OS: Neon Tokyo's own film app and YouTube are apps here
     * too (YouTube with a card of its own); a window of Neon Tokyo's that is neither one of them
     * nor Home (a dialog, a panel) leaves what is in front as it was.
     */
    fun foreground(pkg: String, className: String? = null) {
        val key = keyOf(pkg, className)
        // (each person's week on Home's board: what the evenings go to)
        if (NeonOs.active && (if (pkg == service.packageName) className?.endsWith("Activity") == true else !passing(pkg))) com.lumera.app.launcher.HomeWeek.front(service, pkg, className)
        if (key == null && NeonOs.active && pkg == service.packageName && className != HOME) return
        // Neon Tokyo OS: the system's own windows over an app (a toast, the volume, a keyboard)
        // leave the app in front: had they cleared it, Home pressed then had nothing to zoom out of
        if (key == null && NeonOs.active && passing(pkg)) return
        if (key == current) return
        handler.removeCallbacks(tick)
        current = null
        if (NeonOs.active) Log.i(TAG, "In front: ${key ?: "$pkg (no card)"}")
        if (key == null) return
        if (key != service.packageName) RecentApps.seen(service, key)
        if (Build.VERSION.SDK_INT < 30) return
        current = key
        // Neon Tokyo's own windows (its films, its YouTube) only have their picture taken as Home
        // leaves them, never while a film plays
        if (key == pkg && pkg != service.packageName) handler.postDelayed(tick, if (NeonOs.active) OS_FIRST_MS else FIRST_MS)
    }

    /** A window of the system's that comes and goes over the app in front rather than replacing it. */
    private fun passing(pkg: String): Boolean {
        if (pkg == "com.android.systemui" || pkg == "android") return true
        val ime = android.provider.Settings.Secure.getString(service.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)
        return ime != null && ime.substringBefore('/') == pkg
    }

    /** The card [pkg]'s window belongs to, or null when it is not an app the switcher shows. */
    private fun keyOf(pkg: String, className: String?): String? {
        if (pkg != service.packageName) return pkg.takeIf { RecentApps.switchable(service, it) }
        if (!NeonOs.active) return null
        return when (className) {
            YOUTUBE -> RecentApps.NEON_YOUTUBE
            FILMS -> pkg
            // (an app inside Neon Tokyo, such as the Dojo: a card of its own)
            else -> com.lumera.app.launcher.HomeExtraApps.byActivity(className, pkg)?.key
        }
    }

    /**
     * Neon Tokyo OS: Home is going down over the app in front (called as the key comes, before
     * the system acts on it). Its screen is taken at once and handed whole to Home, whose first
     * frame on the way back is the app as it was left ([AppLeave]); it is also the card's picture.
     */
    fun leaving() {
        if (!NeonOs.active || Build.VERSION.SDK_INT < 30) return
        val key = current ?: return
        val now = SystemClock.uptimeMillis()
        // The second press of two finds Home, or the way there
        if (now - leftAt < 1_000L) return
        leftAt = now
        Log.i(TAG, "Home over $key: its picture now")
        AppLeave.asked(key, now)
        runCatching { takeLeaving(key) }.onFailure {
            Log.w(TAG, "No picture to leave $key: ${it.javaClass.simpleName}")
            AppLeave.failed(key)
        }
    }

    @RequiresApi(30)
    private fun takeLeaving(key: String) {
        service.takeScreenshot(Display.DEFAULT_DISPLAY, leaveWorker, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(shot: AccessibilityService.ScreenshotResult) {
                val buffer = shot.hardwareBuffer
                try {
                    // Kept whole and on the graphics chip: the picture fills the screen at first
                    val whole = Bitmap.wrapHardwareBuffer(buffer, shot.colorSpace)
                    val small = whole?.let { shrink(it) }
                    if (whole != null && small != null && !blank(small)) {
                        AppLeave.ready(key, whole)
                        RecentApps.keepShot(service, key, small)
                    } else {
                        whole?.recycle()
                        AppLeave.failed(key)
                    }
                    small?.recycle()
                } catch (e: Throwable) {
                    Log.w(TAG, "Leaving $key: ${e.javaClass.simpleName}")
                    AppLeave.failed(key)
                } finally {
                    buffer.close()
                }
            }

            override fun onFailure(errorCode: Int) {
                Log.i(TAG, "No picture to leave $key (error $errorCode)")
                AppLeave.failed(key)
            }
        })
    }

    fun stop() {
        handler.removeCallbacks(tick)
        current = null
        worker.shutdown()
        if (leaveWorkerLazy.isInitialized()) leaveWorker.shutdown()
    }

    private fun capture() {
        val pkg = current ?: return
        if (Build.VERSION.SDK_INT < 30 || busy) return
        busy = true
        // (asked from the worker: nobody waits for this one, and the question can take the system a while)
        runCatching {
            worker.execute {
                runCatching { take(pkg) }.onFailure {
                    Log.w(TAG, "No picture: ${it.javaClass.simpleName}")
                    handler.post { done(pkg, every()) }
                }
            }
        }.onFailure { busy = false }
    }

    @RequiresApi(30)
    private fun take(pkg: String) {
        service.takeScreenshot(Display.DEFAULT_DISPLAY, worker, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(shot: AccessibilityService.ScreenshotResult) {
                val buffer = shot.hardwareBuffer
                try {
                    val whole = Bitmap.wrapHardwareBuffer(buffer, shot.colorSpace)
                    val small = whole?.let { shrink(it) }
                    whole?.recycle()
                    if (small != null) {
                        if (!blank(small)) RecentApps.keepShot(service, pkg, small)
                        small.recycle()
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Picture of $pkg failed: ${e.javaClass.simpleName}")
                } finally {
                    buffer.close()
                }
                handler.post { done(pkg, every()) }
            }

            override fun onFailure(errorCode: Int) {
                // Asked too soon after the last one, or not allowed: try again later
                handler.post { done(pkg, if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) 2_000L else every() * 3) }
            }
        })
    }

    /**
     * Neon Tokyo OS: Home pressed over an app takes its picture then ([leaving]), so the card is
     * fresh where it matters; the periodic one is only for an app left some other way, and is
     * rare (a 4K screenshot and a JPEG every 15 s cost a film or a game a dropped frame each
     * time, and the box's flash about a gigabyte a day).
     */
    private fun every(): Long = if (NeonOs.active) OS_EVERY_MS else EVERY_MS

    private fun done(pkg: String, next: Long) {
        busy = false
        if (current == pkg) handler.postDelayed(tick, next)
    }

    /**
     * The picture at the size of a card, scaled on the graphics chip: copying a 4K screen into
     * memory whole first would take 33 MB each time on a TV that has little to spare.
     */
    @RequiresApi(30)
    private fun shrink(hardware: Bitmap): Bitmap? {
        val w = if (NeonOs.active) OS_WIDTH else WIDTH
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
        val node = RenderNode("switcher-shot")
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

    companion object {
        private const val TAG = "SwitcherShots"

        /** The width of a picture: about the size its card has on the screen. */
        private const val WIDTH = 768

        /** Neon Tokyo OS: wider, for a card on a 4K screen. */
        private const val OS_WIDTH = 1280

        private const val HOME = "com.lumera.app.launcher.NeonHomeActivity"
        private const val YOUTUBE = "com.lumera.app.youtube.YouTubeActivity"
        private const val FILMS = "com.lumera.app.MainActivity"

        /** The app has a moment to draw itself after coming to the front. */
        private const val FIRST_MS = 2_500L

        /** How often a picture is taken while the same app stays in front. */
        private const val EVERY_MS = 15_000L

        /** Neon Tokyo OS: the first picture once the app has settled, then one every five minutes. */
        private const val OS_FIRST_MS = 12_000L
        private const val OS_EVERY_MS = 5 * 60_000L
    }
}
