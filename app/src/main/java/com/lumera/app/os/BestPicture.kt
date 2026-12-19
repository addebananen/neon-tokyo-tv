package com.lumera.app.os

import android.content.Context
import android.util.Log
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * "Best picture for your TV" in the Control Center's Picture page (Neon Tokyo OS only): one press
 * sets the box up for Adrian's TCL (4K at 60 Hz for the menus, films at their own frame rate with
 * Neon switching instead of Ugoos AFR, and the box's own picture "improvements" off).
 *
 * The Ugoos firmware keeps its picture choices in the system properties below (read out of
 * firmware v1.0.0 in CI). Which values each one takes is only certain on the box itself, so
 * [PRESET] stays empty until they have been read there: until then the button sets what Neon
 * owns, and [report] writes what the box has now to files/picture-settings.txt (no root needed),
 * which is what box day reads before anything else is written.
 */
object BestPicture {
    private const val TAG = "NeonPicture"
    private const val FILE = "neon_os_picture"

    /** Where the Ugoos firmware keeps its picture settings (names only; values read on the box). */
    val PROPS = listOf(
        "persist.vendor.resolution.main",
        "persist.vendor.display.hdr",
        "persist.vendor.display.hdr.prefer",
        "persist.sys.display.hdr",
        "persist.sys.display.hdr.prefer",
        "persist.vendor.dovi.prefer_mode",
        "persist.vendor.dovi.priority_mode",
        "persist.vendor.dovi.hdr10_with_mapping",
        "persist.vendor.vivid.hdr_mode",
        "persist.vendor.hwc.hdr_force_disable",
        "persist.hwc.hdr_force_disable",
        "persist.sys.memc.mode",
        "persist.sys.memc.enable_sr",
        "persist.sys.memc.contrast_mode",
        "persist.sys.svep.mode",
        "persist.sys.svep.contrast_mode",
        "persist.sys.svep.disable_sr_osd",
        "persist.sys.sf.color_mode",
        "persist.sys.sf.color_saturation",
        "persist.sys.sf.native_mode",
        "persist.sys.afr_enable",
        "persist.sys.hdcp_checking",
        "persist.sys.current_resolution",
        "persist.sys.framebuffer.width",
        "persist.sys.framebuffer.height",
        "vendor.hwc.hdr_state"
    )

    /**
     * The box's own settings for the best picture on the TCL: prop to value. Filled in on box day
     * from the values the Ugoos settings write (HDR follows the content, Dolby Vision TV-led,
     * MEMC and AI super resolution off, YCbCr 4:2:2 12 bit); empty, nothing of Ugoos' is written.
     */
    val PRESET: Map<String, String> = emptyMap()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun applied(c: Context): Boolean = prefs(c).getBoolean("applied", false)

    /** Sets the best picture up. Off the main thread: it may ask for root and reads the system. */
    fun apply(context: Context) {
        if (!NeonOs.active) return
        DisplayPrefs.setUiPick(context, "")
        DisplayPrefs.setMatchRate(context, true)
        // Neon switches the frame rate only while Ugoos' own AFR is off (it sticks at 24 Hz after
        // Dolby Vision and drifts the sound); pm enable com.ugoos.afr brings it back
        if (!HdmiModeOwner.neonSwitches(context)) RootShell.run("pm disable com.ugoos.afr")
        PRESET.forEach { (key, value) -> RootShell.run("setprop $key $value") }
        prefs(context).edit().putBoolean("applied", true).apply()
        report(context)
        Log.i(TAG, "best picture set: 4K 60 Hz, frame-rate matching on, ${PRESET.size} box settings")
    }

    /** What the box's picture settings hold now, to files/picture-settings.txt and the log. */
    fun report(context: Context) {
        if (!NeonOs.active) return
        val lines = PROPS.map { "$it=${getprop(it)}" }
        runCatching {
            val dir = context.getExternalFilesDir(null) ?: context.filesDir
            File(dir, "picture-settings.txt").writeText(lines.joinToString("\n", postfix = "\n"))
        }
        lines.forEach { Log.i(TAG, it) }
    }

    /** Reads a system property as any app may (no root). */
    private fun getprop(key: String): String = runCatching {
        val p = ProcessBuilder("getprop", key).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        p.waitFor(1, TimeUnit.SECONDS)
        out
    }.getOrDefault("")
}
