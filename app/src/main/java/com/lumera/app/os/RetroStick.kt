package com.lumera.app.os

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Neon Tokyo OS: the classic saves copied by themselves to a USB stick or memory card left in the box,
 * a while after a game has been played ([soon]), and put back from it. A phone's copy is only as new as
 * the day somebody thought of it. Only to a stick chosen for it in the saves' sheet; a copy a day, the
 * last [MOST] days', each the same file the phone gets ([RetroBags.take]), read back before it counts.
 * Never on the main thread.
 */
internal object RetroStick {
    private const val TAG = "RetroStick"
    private const val FOLDER = "Neon Tokyo saves"
    /** How many days' copies are kept. */
    const val MOST = 7
    /** How long after a game was left: another evening's game isn't made to wait for it. */
    private const val AFTER_MS = 5 * 60_000L

    private val lane = Any()
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("neon_retro_stick", Context.MODE_PRIVATE)

    /** What the sheet shows of it. */
    data class State(
        /** The stick in the box now: the chosen one if it is there, else the first; null with none. */ val stick: GameUsb.Stick?,
        /** It copies to that stick by itself. */ val on: Boolean,
        /** When the newest copy on it is from (ms), 0 for none. */ val newest: Long,
        /** The chosen stick's name where it isn't in the box now. */ val missing: String?,
        /** Why the last one didn't come about, or null. */ val problem: String?
    )

    fun state(context: Context): State {
        val p = prefs(context)
        val chosen = p.getString("stick", null)
        val all = GameUsb.sticks(context).filter { it.uuid != null }
        val stick = all.firstOrNull { it.uuid == chosen } ?: all.firstOrNull()
        val on = stick != null && stick.uuid == chosen
        return State(
            stick, on, if (stick == null) 0L else RetroBag.stickNewest(shell(RetroBag.stickList(dir(context, stick.uuid!!)), 15_000)),
            p.getString("name", null).takeIf { chosen != null && !on }, p.getString("problem", null).takeIf { on }
        )
    }

    /** It copies to [stick] by itself from now on, or (null) no more. What is on it stays. */
    fun choose(context: Context, stick: GameUsb.Stick?) {
        prefs(context).edit().apply { if (stick == null) { remove("stick"); remove("name") } else { putString("stick", stick.uuid); putString("name", stick.label) }; remove("newest"); remove("problem") }.apply()
        Log.i(TAG, if (stick == null) "off" else "to ${stick.label}")
    }

    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val later = HashMap<String, Runnable>()

    /** A game's saves were just copied beside the games: on the stick too, once nobody has played for a while. */
    fun soon(context: Context) {
        val app = context.applicationContext
        if (prefs(app).getString("stick", null) == null) return
        main.post {
            later.remove("one")?.let(main::removeCallbacks)
            val r = Runnable { if (OsGames.inFront == null) kotlin.concurrent.thread(name = "saves-stick", priority = Thread.MIN_PRIORITY) { now(app) } }
            later["one"] = r
            main.postDelayed(r, AFTER_MS)
        }
    }

    /** A copy on the chosen stick now, where there is anything newer than the last one. Null when it is there, else why not. */
    fun now(context: Context): String? = synchronized(lane) {
        val p = prefs(context)
        val stick = GameUsb.sticks(context).firstOrNull { it.uuid != null && it.uuid == p.getString("stick", null) } ?: return "The stick isn\u2019t in the box"
        val sum = RetroBags.state(context)?.sum ?: return "The saves can\u2019t be read"
        if (sum.bytes == 0L) return "There are no saves yet"
        if (sum.newest <= p.getLong("newest", 0L) && RetroBag.stickNewest(shell(RetroBag.stickList(dir(context, stick.uuid!!)), 15_000)) > 0L) return null
        val zip = File(File(context.cacheDir, "saves").apply { mkdirs() }, "stick.zip")
        val why = try {
            var said: String? = null
            RetroBags.take(context, phone = false, heard = {}) { said = it }.use { i -> zip.outputStream().use { o -> i.copyTo(o, 1 shl 16); o.fd.sync() } }
            said ?: run {
                val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ENGLISH).format(java.util.Date())
                when (val out = shell(RetroBag.stickKeep(zip.path, dir(context, stick.uuid!!), "Saves $day.zip", MOST), 600_000)?.trim()?.lines()?.lastOrNull()) {
                    "kept" -> null
                    "full" -> "${stick.label} is full"
                    else -> { Log.w(TAG, "not kept: $out"); "${stick.label} couldn\u2019t be written to" }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "not kept: $e")
            if (zip.parentFile!!.usableSpace < 50_000_000L) "The box is too full to pack them" else "The saves couldn\u2019t be packed"
        } finally {
            zip.delete()
        }
        p.edit().apply { if (why == null) { putLong("newest", sum.newest); remove("problem") } else putString("problem", why) }.apply()
        Log.i(TAG, why ?: "kept on ${stick.label}")
        why
    }

    /** The newest copy on the stick put back among the box's own, as a phone's file is ([RetroBags.putBack]). */
    fun putBack(context: Context): RetroBags.Back = synchronized(lane) {
        val stick = state(context).stick ?: return RetroBags.Back(null, "The stick isn\u2019t in the box")
        val home = File(context.cacheDir, "saves").apply { mkdirs() }
        val zip = File(home, "back.zip")
        try {
            val out = shell(RetroBag.stickFetch(dir(context, stick.uuid!!), zip.path, home.path), 600_000)?.trim()
            if (out?.endsWith("fetched") != true) return RetroBags.Back(null, "${stick.label} couldn\u2019t be read. Nothing was changed")
            zip.inputStream().use { RetroBags.putBack(context, it) }
        } finally {
            zip.delete()
        }
    }

    private fun dir(context: Context, uuid: String): String = if (OsGames.demo) File(context.filesDir, "stick-demo/$FOLDER").path else "/mnt/media_rw/$uuid/$FOLDER"

    /** As root in the box's own mount space, where the sticks are ([GameUsb]); the CI's in the app's folder. */
    private fun shell(script: String, waitMs: Long): String? =
        if (OsGames.demo) runCatching { ProcessBuilder("/system/bin/sh", "-c", script).redirectErrorStream(true).start().let { p -> p.inputStream.bufferedReader().readText().also { p.waitFor() } } }.getOrNull()
        else RootShell.run(GameUsb.inGlobal(script), waitMs)
}
