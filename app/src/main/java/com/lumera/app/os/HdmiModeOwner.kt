package com.lumera.app.os

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Display
import kotlin.math.abs

/**
 * Neon Tokyo OS: the one owner of the HDMI mode (resolution x refresh rate).
 *
 * On the SK3 two things want to switch the mode: Ugoos' own AFR service (com.ugoos.afr) and our
 * players. Two owners fight, and owners report Ugoos' AFR getting stuck on 24 Hz after a Dolby
 * Vision film. So:
 *  - When Ugoos' AFR is off (the Magisk module turns it off with `afr=neon`), Neon switches:
 *    the film gets its own rate (23.976/24/25/50/59.94/60, or 2x / 3:2 pulldown), never above
 *    60 Hz for Dolby Vision (the SK3 drops DV at 120 Hz).
 *  - When Ugoos' AFR is on, Neon leaves the switch to it and only takes the mode back.
 *  - Either way the UI mode (biggest size, 60 Hz) comes back when the film ends and every time
 *    Home shows, so a stuck 24 Hz never stays on screen.
 *
 * Only the OS app uses this (NeonOs.active); the Google TV app keeps its own FrameRateManager.
 */
object HdmiModeOwner {
    private const val TAG = "NeonMode"
    const val UGOOS_AFR = "com.ugoos.afr"

    private var holder: String? = null

    /** What the holder last asked for, to ask again when it is the whole screen once more. */
    private class Asked(val fps: Float, val dolbyVision: Boolean, val width: Int, val height: Int)
    private var asked: Asked? = null

    /** The holder's film plays in a corner of the UI, which keeps its own mode ([rest]). */
    private var resting = false

    /** When the box last asked for another mode (elapsedRealtime). */
    @Volatile private var switchedAt = 0L

    /** A mode was asked for in the last few seconds: the TV may still be taking it in. */
    fun justSwitched(): Boolean = switchedAt != 0L && SystemClock.elapsedRealtime() - switchedAt < 8_000L

    /** A display mode, without Android types so the choice is testable. */
    data class Mode(val id: Int, val width: Int, val height: Int, val hz: Float)

    /** True when Neon picks the film's refresh rate itself (Ugoos' AFR missing or turned off). */
    fun neonSwitches(context: Context): Boolean {
        val pm = context.packageManager
        return try {
            !pm.getApplicationInfo(UGOOS_AFR, 0).enabled
        } catch (_: PackageManager.NameNotFoundException) {
            true
        } catch (_: Throwable) {
            true
        }
    }

    /** The film starts: switch to its rate (if Neon owns switching). Returns true if a switch was asked. */
    fun claim(activity: Activity, tag: String, fps: Float, dolbyVision: Boolean, sourceWidth: Int = 0, sourceHeight: Int = 0): Boolean {
        if (holder != tag) resting = false
        asked = Asked(fps, dolbyVision, sourceWidth, sourceHeight)
        if (resting) return false
        val display = displayOf(activity) ?: return false
        val modes = modesOf(display)
        val current = display.mode.let { Mode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
        val upscale = DisplayPrefs.upscale(activity)
        // Upscaling by the box: the firmware's own AI super resolution on for a film under 4K only
        BestPicture.enhance(upscale == "box" && sourceHeight in 1..1100 && !dolbyVision)
        // Upscaling by the TV: a film under 4K goes out at its own size, for the TV to bring up
        val home = uiMode(modes, DisplayPrefs.uiPick(activity)) ?: current
        val sized = if (upscale == "tv") sourceSized(modes, home, sourceWidth, sourceHeight) else null
        val ui = sized ?: home
        if (upscale != "off") Log.i(TAG, "$tag ${sourceWidth}x$sourceHeight: upscaling by $upscale, out at ${ui.width}x${ui.height}")
        holder = tag
        // (the film's own size still goes out where the rate isn't Neon's to switch)
        fun sizeOnly(): Boolean {
            if (sized == null || sized.id == current.id) return false
            prefer(activity, sized.id)
            return true
        }
        if (!DisplayPrefs.matchRate(activity)) {
            Log.i(TAG, "$tag ${fps}fps: frame rate matching is off in the Control Center")
            return sizeOnly()
        }
        if (!neonSwitches(activity)) {
            Log.i(TAG, "$tag ${fps}fps dv=$dolbyVision: Ugoos AFR owns the switch")
            return sizeOnly()
        }
        val target = filmMode(modes, ui, fps, dolbyVision) ?: return false
        Log.i(TAG, "$tag ${fps}fps dv=$dolbyVision: ${current.hz}Hz -> ${target.hz}Hz (${target.width}x${target.height})")
        if (target.id == current.id) return false
        prefer(activity, target.id)
        return true
    }

    /** The film ends: back to the UI mode. */
    fun release(activity: Activity, tag: String) {
        if (holder != null && holder != tag) return
        holder = null
        asked = null
        resting = false
        BestPicture.enhance(false)
        restoreUi(activity, "release $tag")
    }

    /**
     * The film plays on in a corner: the pages round it move at the UI's own rate. A 24 Hz film
     * left Home and the whole film app at 24 Hz for as long as it stood there (the speed critic,
     * round 22).
     */
    fun rest(activity: Activity, tag: String) {
        if (holder != tag || resting) return
        resting = true
        BestPicture.enhance(false)
        restoreUi(activity, "$tag in the corner")
    }

    /** The film is the whole screen again: its own mode back. */
    fun wake(activity: Activity, tag: String) {
        if (holder != tag || !resting) return
        resting = false
        asked?.let { claim(activity, tag, it.fps, it.dolbyVision, it.width, it.height) }
    }

    /** Home is on screen: whatever happened in other apps, the UI mode is back. */
    fun home(activity: Activity) {
        if (holder != null) return
        restoreUi(activity, "home")
    }

    private fun restoreUi(activity: Activity, why: String) {
        val display = displayOf(activity) ?: return
        val ui = uiMode(modesOf(display), DisplayPrefs.uiPick(activity)) ?: return
        if (display.mode.modeId != ui.id) Log.i(TAG, "$why: ${display.mode.refreshRate}Hz -> ${ui.hz}Hz")
        prefer(activity, ui.id)
    }

    private fun prefer(activity: Activity, modeId: Int) {
        val window = activity.window ?: return
        val params = window.attributes
        if (params.preferredDisplayModeId == modeId) return
        params.preferredDisplayModeId = modeId
        window.attributes = params
        switchedAt = SystemClock.elapsedRealtime()
    }

    private fun displayOf(activity: Activity): Display? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) runCatching { activity.display }.getOrNull() else null

    private fun modesOf(display: Display): List<Mode> =
        display.supportedModes.map { Mode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }

    /** The modes the TV offers and the one showing now, for the Control Center's Picture page. */
    fun read(context: Context): Pair<List<Mode>, Mode?> {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY) ?: return emptyList<Mode>() to null
        val now = display.mode.let { Mode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
        return modesOf(display) to now
    }

    // ---- the choice, pure ----

    /** The owner's pick from the Control Center if the TV still offers it, else [uiMode]. */
    fun uiMode(modes: List<Mode>, pick: String?): Mode? =
        pick?.takeIf { it.isNotEmpty() }?.let { p -> modes.firstOrNull { DisplayPrefs.key(it) == p } } ?: uiMode(modes)

    /**
     * For upscaling by the TV: the size the film goes out at, the smallest the TV offers that holds
     * the film whole (720p for a 720p film where the TV takes 720p, else 1080p), at the rate
     * closest to [ui]'s. Null where the film is 4K (or its size unknown), or the TV offers nothing
     * smaller than [ui].
     */
    fun sourceSized(modes: List<Mode>, ui: Mode, sourceWidth: Int, sourceHeight: Int): Mode? {
        if (sourceHeight <= 0 || sourceHeight > 1100) return null
        val fits = modes.filter { it.height >= sourceHeight && it.width >= minOf(sourceWidth, it.width) && it.height < ui.height }
            // (a TV's odd sizes, 576p and 480p, only ever for films that small)
            .filter { it.height >= 700 }
        val height = fits.minOfOrNull { it.height } ?: return null
        return fits.filter { it.height == height }.minByOrNull { abs(it.hz - ui.hz) }
    }

    /** The UI's mode: the biggest picture, at 60 Hz (59.94 only if there is no 60). */
    fun uiMode(modes: List<Mode>): Mode? {
        val area = modes.maxOfOrNull { it.width.toLong() * it.height } ?: return null
        val biggest = modes.filter { it.width.toLong() * it.height == area }
        return biggest.minByOrNull { abs(it.hz - 60f) + if (it.hz > 61f) 100f else 0f }
    }

    /**
     * The film's mode, same size as the UI: the exact rate, else twice it, else 3:2 pulldown (2.5x),
     * else the UI mode. Dolby Vision never goes above 61 Hz.
     */
    fun filmMode(modes: List<Mode>, ui: Mode, fps: Float, dolbyVision: Boolean): Mode? {
        if (fps < 10f || fps > 121f) return null
        val rate = snap(fps)
        val sameSize = modes.filter { it.width == ui.width && it.height == ui.height }
            .filter { !dolbyVision || it.hz <= 61f }
        if (sameSize.isEmpty()) return ui
        fun near(target: Float): Mode? {
            val best = sameSize.minByOrNull { abs(it.hz - target) } ?: return null
            val tol = maxOf(0.08f, target * 0.003f)
            return best.takeIf { abs(it.hz - target) <= tol }
        }
        return near(rate) ?: near(rate * 2f) ?: near(rate * 2.5f) ?: ui.takeIf { !dolbyVision || it.hz <= 61f }
            ?: sameSize.minByOrNull { abs(it.hz - 60f) }
    }

    /** Containers report 23.98 or 29.971; snap to the broadcast rates. */
    fun snap(raw: Float): Float = when (raw) {
        in 23.90f..23.988f -> 24000f / 1001f
        in 23.988f..24.1f -> 24f
        in 24.9f..25.1f -> 25f
        in 29.90f..29.985f -> 30000f / 1001f
        in 29.985f..30.1f -> 30f
        in 47.9f..48.1f -> 48f
        in 49.9f..50.1f -> 50f
        in 59.9f..59.97f -> 60000f / 1001f
        in 59.97f..60.1f -> 60f
        else -> raw
    }
}
