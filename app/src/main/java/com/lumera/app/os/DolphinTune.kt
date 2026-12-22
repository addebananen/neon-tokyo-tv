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

    /** Sets up the pad in hand for a game of [console] in Dolphin [pkg], where Dolphin's own mappings allow. */
    fun ensure(context: Context, pkg: String, console: String) {
        if (!RootShell.possible) return
        val pad = pad() ?: run { Log.i(TAG, "$console in $pkg: no controller connected"); return }
        val device = DolphinPads.device(pad.controllerNumber, pad.name)
        val files = DolphinPads.files(console, device)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val written = files.keys.mapNotNull { n -> prefs.getString(n, null)?.let { n to it } }.toMap()
        val out = RootShell.run(DolphinPads.script(pkg, files, written), 8_000) ?: return
        val edit = prefs.edit()
        for ((name, text) in files) if (out.contains("wrote $name")) edit.putString(name, DolphinPads.md5(text))
        edit.apply()
        Log.i(TAG, "$console in $pkg for $device: " + out.lines().filter { it.isNotBlank() }.joinToString(", "))
    }
}
