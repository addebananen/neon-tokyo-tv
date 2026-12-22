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

    /** The first controller connected, as Dolphin will name it, or null. */
    private fun pad(): InputDevice? =
        InputDevice.getDeviceIds().asSequence().mapNotNull { InputDevice.getDevice(it) }
            .filter { OsGames.isPad(it) && (it.sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD }
            .sortedBy { if (it.controllerNumber > 0) it.controllerNumber else Int.MAX_VALUE }
            .firstOrNull()

    /**
     * Sets up the pad in hand for a game of [console] in Dolphin [pkg], where Dolphin's own mappings
     * allow. False only when Dolphin has never run (its folder isn't there yet to write into).
     */
    fun ensure(context: Context, pkg: String, console: String): Boolean {
        if (!RootShell.possible) return true
        val pad = pad() ?: run { Log.i(TAG, "$console in $pkg: no controller connected"); return true }
        val device = DolphinPads.device(pad.controllerNumber, pad.name)
        val files = DolphinPads.files(console, device)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val written = files.keys.mapNotNull { n -> prefs.getString(n, null)?.let { n to it } }.toMap()
        val out = RootShell.run(DolphinPads.script(pkg, files, written), 8_000) ?: return true
        val edit = prefs.edit()
        for ((name, text) in files) if (out.contains("wrote $name")) edit.putString(name, DolphinPads.md5(text))
        edit.apply()
        Log.i(TAG, "$console in $pkg for $device: " + out.lines().filter { it.isNotBlank() }.joinToString(", "))
        return !out.contains("no dolphin folder")
    }

    /** Whether Dolphin [pkg] has made its own folder (it does as it first runs), as root. */
    fun hasRun(pkg: String): Boolean =
        RootShell.run("if [ -d ${RootShell.quote(DolphinPads.configDir(pkg).substringBeforeLast('/'))} ]; then echo yes; else echo no; fi", 4_000)?.contains("yes") == true
}
