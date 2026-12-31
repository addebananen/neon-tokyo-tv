package com.lumera.app.os

import android.content.Context
import android.util.Log
import android.view.InputDevice

/**
 * Neon Tokyo OS: the controller in hand set up in Dolphin before a GameCube or Wii game starts
 * there ([DolphinPads] says what is written and when it is left alone). As root, in one call;
 * without root, or before Dolphin's first start, nothing is written. Never on the main thread.
 */
object DolphinTune {
    private const val TAG = "DolphinTune"
    private const val PREFS = "neon_os_dolphin"

    /** The controllers connected, in player order (Android's controller numbers), at most four. */
    private fun pads(): List<InputDevice> =
        InputDevice.getDeviceIds().asSequence().mapNotNull { InputDevice.getDevice(it) }
            .filter { OsGames.isPad(it) && (it.sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD }
            .sortedBy { if (it.controllerNumber > 0) it.controllerNumber else Int.MAX_VALUE }
            .distinctBy { it.descriptor }
            .take(4)
            .toList()

    /**
     * Sets up the pad in hand for a game of [console] in Dolphin [pkg], where Dolphin's own mappings
     * allow. False only when Dolphin has never run (its folder isn't there yet to write into).
     */
    fun ensure(context: Context, pkg: String, console: String): Boolean {
        if (!RootShell.possible) return true
        val pads = pads()
        if (pads.isEmpty()) { Log.i(TAG, "$console in $pkg: no controller connected"); return true }
        // (every pad in hand, player 1 to 4: a game for four plays with four; function critic 4)
        val devices = pads.map { DolphinPads.device(it.controllerNumber, it.name) }
        val device = devices.joinToString(", ")
        val rx = pads.filter { d ->
            fun has(axis: Int) = d.getMotionRange(axis) != null
            DolphinPads.rightOnRx(
                has(android.view.MotionEvent.AXIS_Z), has(android.view.MotionEvent.AXIS_RZ),
                has(android.view.MotionEvent.AXIS_RX), has(android.view.MotionEvent.AXIS_RY),
                has(android.view.MotionEvent.AXIS_LTRIGGER) || has(android.view.MotionEvent.AXIS_BRAKE)
            )
        }.map { DolphinPads.device(it.controllerNumber, it.name) }.toSet()
        // (pads whose triggers are only buttons, no axis: the GameCube click from the button)
        val buttonTriggers = pads.filter { d ->
            d.getMotionRange(android.view.MotionEvent.AXIS_LTRIGGER) == null && d.getMotionRange(android.view.MotionEvent.AXIS_BRAKE) == null
        }.map { DolphinPads.device(it.controllerNumber, it.name) }.toSet()
        val files = DolphinPads.files(console, devices, rx, buttonTriggers)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val written = files.keys.mapNotNull { n -> prefs.getString(n, null)?.let { n to it } }.toMap()
        val ports = (if (console == "Wii") "" else DolphinPads.portsScript(pkg, devices.size)) + DolphinPads.askedScript(pkg) + DolphinPads.gfxScript(pkg)
        val out = RootShell.run(DolphinPads.script(pkg, files, written, ports), 8_000) ?: return true
        val edit = prefs.edit()
        for ((name, text) in files) if (out.contains("wrote $name")) edit.putString(name, DolphinPads.md5(text))
        edit.apply()
        Log.i(TAG, "$console in $pkg for $device: " + out.lines().filter { it.isNotBlank() }.joinToString(", "))
        return !out.contains("no dolphin folder")
    }

    // ── How finely one game is drawn ([DolphinLook]) ──

    /** Whether [path]'s game is drawn at twice its console's resolution, as asked for in its options. */
    fun sharper(context: Context, path: String): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("sharper:$path", false)
    fun setSharper(context: Context, path: String, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("sharper:$path", on).apply()

    /** Dolphin's own settings for this one game brought in line with that, before it starts. Never on the main thread. */
    fun look(context: Context, pkg: String, path: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val on = sharper(context, path)
        // (never written: a line made in Dolphin itself is left as it is)
        if (!RootShell.possible || (!on && !prefs.getBoolean("sharped:$path", false))) return
        val id = DolphinLook.idOf(java.io.File(path)) ?: run { Log.w(TAG, "whose disc $path is can't be read"); return }
        val ok = RootShell.run(DolphinLook.script(DolphinPads.configDir(pkg).substringBeforeLast('/'), id, if (on) 2 else 1), 6_000)?.contains("look") == true
        if (ok) prefs.edit().putBoolean("sharped:$path", on).apply()
        Log.i(TAG, "$id drawn ${if (on) "twice as finely" else "as its console did"}: $ok")
    }

    /**
     * Whether Dolphin [pkg]'s first run has finished writing its own folder, as root: its
     * Dolphin.ini there and no file in the folder changed for [quietS] seconds (function critic 9:
     * stopped 2.5 s after the folder appeared, a slow first copy of its Sys files could be cut).
     */
    fun settled(pkg: String, quietS: Int = 3): Boolean {
        val user = DolphinPads.configDir(pkg).substringBeforeLast('/')
        return RootShell.run(settledScript(user, quietS), 8_000)?.contains("settled") == true
    }

    /** The script [settled] runs (no Android in it, for the tests). */
    internal fun settledScript(user: String, quietS: Int): String {
        val d = RootShell.quote(user)
        // (its Cache left out: the shaders it compiles as the game boots kept the folder from ever
        // settling; function critic 10)
        val cache = RootShell.quote("$user/Cache")
        return "if [ ! -f $d/Config/Dolphin.ini ]; then echo no; else " +
            "n=\$(find $d -path $cache -prune -o -type f -exec stat -c %Y {} + 2>/dev/null | sort -n | tail -n 1); " +
            "t=\$(date +%s); if [ -n \"\$n\" ] && [ \$((t - n)) -ge $quietS ]; then echo settled; else echo busy; fi; fi"
    }

    /** Whether Dolphin [pkg] has made its own folder (it does as it first runs), as root. */
    fun hasRun(pkg: String): Boolean =
        RootShell.run("if [ -d ${RootShell.quote(DolphinPads.configDir(pkg).substringBeforeLast('/'))} ]; then echo yes; else echo no; fi", 4_000)?.contains("yes") == true
}
