package com.lumera.app.os

import android.content.Context
import android.util.Log

/**
 * Neon Tokyo OS: Moonlight set up for this box by the box itself, so a PC game streams at its best
 * from the first press with nothing typed into Moonlight's own settings. Moonlight on its own
 * starts at 720p; on this box (4K TV, a decoder for HEVC and AV1, HDR) the stream should be 4K 60
 * on a cable, 1080p 60 on Wi-Fi, with HDR when the game has it, both controllers' motion sensors
 * for the PC (a DualSense's gyro), and 5.1 sound where the TV or the sound system takes it.
 *
 * Written into Moonlight's own settings file as root (one su call to read it, one to write it, only
 * when what the box wants has changed: the first time, or when the box moves between a cable and
 * Wi-Fi), so whatever else was set in Moonlight stays, and a change made in Moonlight itself holds
 * until the box's network changes. Moonlight is stopped first when it runs (it keeps its settings
 * in memory and would write its old ones back). Nothing happens without root.
 */
object MoonlightTune {
    private const val TAG = "MoonlightTune"
    private const val PREFS = "neon_os_moonlight"
    private const val SURROUND_KEPT = "surround_kept"

    private fun wanted(cable: Boolean?, surround: Int, fastWifi: Boolean, hdr: Boolean) = MoonlightSettings.wanted(cable, surround, fastWifi, hdr)

    /** Whether the TV on the HDMI shows HDR (the box's own display says so); true when it can't be told. */
    fun hdr(context: Context): Boolean = runCatching {
        if (OsGames.demo) return@runCatching true
        context.getSystemService(android.hardware.display.DisplayManager::class.java)
            ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.isHdr ?: true
    }.getOrDefault(true)
    private fun stamp(e: List<MoonlightSettings.Entry>) = MoonlightSettings.stamp(e)
    fun words(e: List<MoonlightSettings.Entry>) = MoonlightSettings.words(e)
    fun tags(e: List<MoonlightSettings.Entry>) = MoonlightSettings.tags(e)

    /** The HDMI output's most channels (2 when it says nothing). */
    fun surround(context: Context): Int = runCatching {
        val audio = context.getSystemService(android.media.AudioManager::class.java)
        audio.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type == android.media.AudioDeviceInfo.TYPE_HDMI || it.type == android.media.AudioDeviceInfo.TYPE_HDMI_ARC || it.type == android.media.AudioDeviceInfo.TYPE_HDMI_EARC }
            .flatMap { it.channelCounts.toList() }
            .maxOrNull() ?: 2
    }.getOrDefault(2)

    /**
     * The most channels the HDMI output has told, kept: a receiver asleep tells 2 for a while, and
     * the settings then went from 5.1 to stereo and back, each change a write with Moonlight
     * stopped (the speed critic, round 10). A count once seen stays until a bigger one comes.
     */
    private fun surroundKept(context: Context): Int {
        val now = surround(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val kept = prefs.getInt(SURROUND_KEPT, 0)
        if (now > kept) prefs.edit().putInt(SURROUND_KEPT, now).apply()
        return maxOf(now, kept)
    }

    /** What the box wants now (the network it is on, the sound it has). */
    fun wantedNow(context: Context): List<MoonlightSettings.Entry> = wanted(PcFinder.boxOnCable(context), surroundKept(context), PcFinder.fastWifi(context), hdr(context))

    /**
     * The stamp kept for [pkg]: what the box wants, and when this Moonlight was installed (one put
     * on again starts from its own settings, so the box's are written again).
     */
    private fun stampFor(context: Context, pkg: String, want: List<MoonlightSettings.Entry>): String {
        val installed = runCatching { context.packageManager.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0L)
        return stamp(want) + "@" + installed
    }

    /** Whether Moonlight [pkg] has the box's settings as they are now (the last write's stamp). */
    fun isTuned(context: Context, pkg: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(pkg, null) == stampFor(context, pkg, wantedNow(context))

    /** Moonlight's settings are being written before a game (Magisk may ask first): the game is on its way. */
    @Volatile var busy = false
        private set

    /** Counts the starts called off: one that waited for its settings when it rose doesn't open. */
    private val calledOff = java.util.concurrent.atomic.AtomicInteger()

    /** The owner went back while the settings were still being written: the game doesn't open over something else later. */
    fun cancelStart() { if (busy) { calledOff.incrementAndGet(); busy = false; Log.i(TAG, "the start was called off") } }

    /**
     * Runs [start] (on the main thread) once Moonlight [pkg] has the box's settings: at once when it
     * already has them, else after they are written behind (a second or so, the first time only).
     */
    fun thenStart(context: Context, pkg: String, start: () -> Unit) {
        val app = context.applicationContext
        if (isTuned(app, pkg) || !RootShell.possible) { start(); return }
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val mine = calledOff.get()
        busy = true
        kotlin.concurrent.thread(name = "moonlight-tune") {
            runCatching { ensure(app, pkg, beforeStart = true) }
            main.post { if (calledOff.get() == mine) { busy = false; start() } }
        }
    }

    /**
     * Sets Moonlight [pkg] up for the box when what the box wants has changed since it last did.
     * True when Moonlight has the box's settings (now or already). Never on the main thread.
     */
    fun ensure(context: Context, pkg: String, beforeStart: Boolean = false): Boolean {
        val want = wantedNow(context)
        val s = stampFor(context, pkg, want)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(pkg, null) == s) return true
        if (OsGames.demo) {
            prefs.edit().putString(pkg, s).apply()
            Log.i(TAG, "tuned $pkg (demo): ${words(want)}")
            return true
        }
        if (!RootShell.possible) return false
        // (never while Moonlight runs, unless it is about to be started anyway: a write stops it
        // first, and the Games tab or the PC sheet opened over a game streaming behind Home ended
        // that stream; the settings are written at the next start instead)
        if (!beforeStart && RootShell.run("pidof ${RootShell.quote(pkg)}", 3_000)?.isNotBlank() == true) {
            Log.i(TAG, "$pkg is running: its settings are written at its next start")
            return false
        }
        // (read as root: Moonlight's file is its own; nothing there yet is fine)
        val old = RootShell.run("cat ${RootShell.quote(MoonlightSettings.file(pkg))} 2>/dev/null; echo '<!--end-->'", 6_000) ?: return false
        val xml = old.substringBefore("<!--end-->").takeIf { it.isNotBlank() }
        val out = RootShell.run(MoonlightSettings.writeScript(pkg, MoonlightSettings.merged(xml, want)), 8_000)
        val ok = out?.contains("tuned") == true
        if (ok) prefs.edit().putString(pkg, s).apply()
        Log.i(TAG, "tuned $pkg: ${words(want)} ok=$ok")
        return ok
    }
}
