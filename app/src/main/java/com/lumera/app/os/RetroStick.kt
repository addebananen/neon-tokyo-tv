package com.lumera.app.os

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Neon Tokyo OS: the classic saves copied by themselves to a USB stick or memory card left in the box,
 * a while after a game has been played ([soon]), and put back from it. A phone's copy is only as new as
 * the day somebody thought of it. Only to a stick chosen for it in the saves' sheet; a copy a day, the
 * last [MOST] days', each the same file the phone gets ([RetroBags.take]), read back before it counts.
 * What is owed is remembered until it has been made: a game that began, the power gone or the stick
 * out only put it off. Never on the main thread.
 */
internal object RetroStick {
    private const val TAG = "RetroStick"
    private const val FOLDER = "Neon Tokyo saves"
    /** How many days' copies are kept. */
    const val MOST = 7
    /** How long after a game was left: another evening's game isn't made to wait for it. */
    private const val AFTER_MS = 5 * 60_000L
    /** How many days may go by without one before the box says so. */
    private const val PATIENCE = 3
    /** Before this the clock hasn't been set yet (a box just started, with no network). */
    private const val A_REAL_DAY = 1_790_000_000_000L
    const val NONE_YET = "There are no saves yet"

    private val lane = Any()
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("neon_retro_stick", Context.MODE_PRIVATE)

    /** What the sheet shows of it. */
    data class State(
        /** The stick in the box now: the chosen one if it is there, else the first; null with none. */ val stick: GameUsb.Stick?,
        /** It copies to that stick by itself. */ val on: Boolean,
        /** The copies on it, the newest day first. */ val copies: List<RetroBag.Copy>,
        /** This box's own mark in a copy's name. */ val box: String,
        /** The chosen stick's name where it isn't in the box now. */ val missing: String?,
        /** Why the last one didn't come about, or null. */ val problem: String?
    ) {
        /** When this box's newest copy on it is from (ms), 0 for none. */
        val newest: Long get() = copies.firstOrNull { it.box == box }?.at ?: 0L
    }

    /** This box, in the names of its copies: another one from the day it starts over, so the old ones are never in its way. */
    private fun box(context: Context): String = synchronized(this) {
        val p = prefs(context)
        p.getString("box", null) ?: "%04x".format(java.util.Random().nextInt(0x10000)).also { p.edit().putString("box", it).commit() }
    }

    private fun copies(context: Context, stick: GameUsb.Stick) = RetroBag.copiesOf(shell(RetroBag.stickList(dir(context, stick.uuid!!)), 15_000))

    fun state(context: Context): State {
        val p = prefs(context)
        val chosen = p.getString("stick", null)
        val all = GameUsb.sticks(context).filter { it.uuid != null }
        val stick = all.firstOrNull { it.uuid == chosen } ?: all.firstOrNull()
        val on = stick != null && stick.uuid == chosen
        return State(
            stick, on, if (stick == null) emptyList() else copies(context, stick), box(context),
            p.getString("name", null).takeIf { chosen != null && !on }, p.getString("problem", null).takeIf { on }
        )
    }

    /** It copies to [stick] by itself from now on, or (null) no more. What is on it stays. */
    fun choose(context: Context, stick: GameUsb.Stick?) {
        prefs(context).edit().apply {
            if (stick == null) { remove("stick"); remove("name") } else { putString("stick", stick.uuid); putString("name", stick.label) }
            for (k in listOf("newest", "problem", "due", "at", "bad", "badDay")) remove(k)
        }.apply()
        Log.i(TAG, if (stick == null) "off" else "to ${stick.label}")
    }

    /** How the copies go, for the foot of the games' view: null where none are asked for. Read off the main thread. */
    fun line(context: Context): String? {
        val p = prefs(context)
        val name = p.getString("name", null)?.takeIf { p.getString("stick", null) != null } ?: return null
        val at = p.getLong("at", 0L)
        return when {
            p.getInt("bad", 0) >= PATIENCE -> if (at > 0L) "No copy on $name since ${com.lumera.app.launcher.momentSaid(at)}" else "Your saves aren\u2019t reaching $name"
            at > 0L -> "Saves copied to $name ${com.lumera.app.launcher.momentSaid(at)}"
            else -> null
        }
    }

    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val go = HashMap<String, Runnable>()
    private fun busy() = OsGames.inFront != null || RetroLibrary.underWay

    /** A game's saves were just copied beside the games, or Dolphin was left: a copy is owed, once nobody has played for a while. */
    fun soon(context: Context) {
        if (prefs(context).getString("stick", null) == null) return
        prefs(context).edit().putBoolean("due", true).apply()
        again(context)
    }

    /** What is owed, looked at again: any game left, the box started, a stick put in. Nothing where nothing is. */
    fun again(context: Context, afterMs: Long = AFTER_MS) {
        val app = context.applicationContext
        val p = prefs(app)
        if (!NeonOs.active || OsGames.demo || !p.getBoolean("due", false) || p.getString("stick", null) == null) return
        main.post {
            go.remove("one")?.let(main::removeCallbacks)
            // (a game on now: looked at again as it is left)
            val r = Runnable { if (!busy()) kotlin.concurrent.thread(name = "saves-stick", priority = Thread.MIN_PRIORITY) { now(app, ::busy) } }
            go["one"] = r
            main.postDelayed(r, afterMs)
        }
    }

    /**
     * A copy on the chosen stick now, where there is anything newer than the last one. Null when it is there,
     * else why not. [stop]: it was asked for by nobody, and makes way for a game.
     */
    fun now(context: Context, stop: (() -> Boolean)? = null): String? = synchronized(lane) {
        val p = prefs(context)
        val name = p.getString("name", null) ?: "The stick"
        val stick = GameUsb.sticks(context).firstOrNull { it.uuid != null && it.uuid == p.getString("stick", null) } ?: return failed(context, "$name isn\u2019t in the box")
        if (!OsGames.demo && System.currentTimeMillis() < A_REAL_DAY) return "The box doesn\u2019t know what day it is yet"
        val sum = RetroBags.state(context)?.sum ?: return failed(context, "The saves can\u2019t be read")
        if (sum.bytes == 0L) { p.edit().remove("due").apply(); return NONE_YET }
        val there = copies(context, stick)
        val mark = box(context)
        if (sum.newest <= p.getLong("newest", 0L) && there.any { it.box == mark }) { p.edit().remove("due").remove("problem").remove("bad").apply(); return null }
        val zip = File(File(context.cacheDir, "saves").apply { mkdirs() }, "stick.zip")
        val why = try {
            var said: String? = null
            RetroBags.take(context, phone = false, heard = {}, stop = stop) { said = it }.use { i -> zip.outputStream().use { o -> i.copyTo(o, 1 shl 16); o.fd.sync() } }
            said ?: run {
                val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ENGLISH).format(java.util.Date())
                val (drop, spare) = RetroBag.stickPlan(there, mark, day, sum.games, MOST)
                val script = RetroBag.stickKeep(zip.path, dir(context, stick.uuid!!), RetroBag.copyName(day, mark, sum.games), drop, spare, if (OsGames.demo) null else "/mnt/media_rw/${stick.uuid}")
                when (val out = shell(script, 600_000)?.trim()?.lines()?.lastOrNull()) {
                    "kept" -> null
                    "full" -> "${stick.label} is full"
                    "gone" -> "${stick.label} was pulled out"
                    else -> if (zip.length() >= 0xFFFFFFFFL) "${stick.label} takes no file over 4 GB. Format it as exFAT" else { Log.w(TAG, "not kept: $out"); "${stick.label} couldn\u2019t be written to" }
                }
            }
        } catch (e: Exception) {
            if (stop?.invoke() == true) RetroBags.STOPPED
            else {
                Log.w(TAG, "not kept: $e")
                if (zip.parentFile!!.usableSpace < 50_000_000L) "The box is too full to pack them" else "The saves couldn\u2019t be packed"
            }
        } finally {
            zip.delete()
        }
        // (still owed: looked at again as that game is left)
        if (why == RetroBags.STOPPED) { Log.i(TAG, "makes way for a game"); return why }
        if (why != null) return failed(context, why)
        p.edit().putLong("newest", sum.newest).putLong("at", System.currentTimeMillis()).remove("due").remove("problem").remove("bad").remove("badDay").apply()
        Log.i(TAG, "kept on ${stick.label}")
        null
    }

    /** [why] kept for the sheet; the third day it goes wrong the box says so, once: a copy thought to be there is worse than none. */
    private fun failed(context: Context, why: String): String {
        val p = prefs(context)
        val today = System.currentTimeMillis() / 86_400_000L
        val bad = p.getInt("bad", 0) + (if (p.getLong("badDay", 0L) == today) 0 else 1)
        val first = bad == PATIENCE && p.getInt("bad", 0) < PATIENCE
        p.edit().putString("problem", why).putBoolean("due", true).putInt("bad", bad).putLong("badDay", today).apply()
        Log.w(TAG, "$why ($bad)")
        if (first && !com.lumera.app.control.Quiet.on(context)) main.post {
            com.lumera.app.overlay.NeonOverlayService.current?.showBanner(com.lumera.app.overlay.BannerNote(com.lumera.app.launcher.Glyph.Stick, "Your saves aren\u2019t being copied", why), holdMs = 9_000L)
        }
        return why
    }

    /** A stick just put in with another box's saves on it and none of this one's: said once for that stick. Off the main thread. */
    fun met(context: Context) {
        val s = state(context)
        val stick = s.stick ?: return
        val from = s.copies.firstOrNull() ?: return
        if (s.newest > 0L || prefs(context).getString("met", null) == stick.uuid) return
        prefs(context).edit().putString("met", stick.uuid).apply()
        Log.i(TAG, "${from.games} games from another box on ${stick.label}")
        main.post {
            com.lumera.app.overlay.NeonOverlayService.current?.showBanner(
                com.lumera.app.overlay.BannerNote(com.lumera.app.launcher.Glyph.Stick, "Saves from another box", "${from.games} ${if (from.games == 1) "game" else "games"} \u00B7 Options on a classic game brings them home"), holdMs = 10_000L
            )
        }
    }

    /** The copy fetched last, kept while its games are looked at ([looked] lets it go). */
    private var here: Pair<String, File>? = null

    /** [copy] brought from the stick to the app's own folder; why it couldn't be, else null. */
    private fun fetch(context: Context, copy: RetroBag.Copy): Pair<File?, String?> {
        here?.let { (name, f) -> if (name == copy.name && f.length() == copy.bytes) return f to null }
        val stick = state(context).stick ?: return null to "The stick isn\u2019t in the box"
        val home = File(context.cacheDir, "saves").apply { mkdirs() }
        val zip = File(home, "back.zip")
        here = null
        if (home.usableSpace < copy.bytes + RetroBag.ROOM) return null to "The box is too full to bring it in. Nothing was changed"
        val out = shell(RetroBag.stickFetch(dir(context, stick.uuid!!), copy.name, zip.path, home.path), 600_000)?.trim()
        if (out?.endsWith("fetched") != true) { zip.delete(); return null to "${stick.label} couldn\u2019t be read. Nothing was changed" }
        here = copy.name to zip
        return zip to null
    }

    /** What is in [copy], each game by itself; null where the stick can't be read. */
    fun gamesIn(context: Context, copy: RetroBag.Copy): List<RetroBag.In>? = synchronized(lane) {
        val zip = fetch(context, copy).first ?: return null
        runCatching { RetroBags.unitsIn(zip) }.getOrNull()?.also { Log.i(TAG, "in it: ${it.size}") }
    }

    /** The day's page was left: its copy goes, unless it is being put back right now (that lets it go itself). */
    fun leftAlone() { Thread.sleep(300); looked() }

    /** The copy looked at isn't any more. */
    fun looked() = synchronized(lane) { here?.second?.delete(); here = null }

    /** [copy] on the stick put back among the box's own, as a phone's file is ([RetroBags.putBack]), or [only] one game of it. */
    fun putBack(context: Context, copy: RetroBag.Copy, only: String? = null): RetroBags.Back = synchronized(lane) {
        val (zip, why) = fetch(context, copy)
        if (zip == null) return RetroBags.Back(null, why)
        try { RetroBags.putBack(context, zip, only) } finally { looked() }
    }

    private fun dir(context: Context, uuid: String): String = if (OsGames.demo) File(context.filesDir, "stick-demo").apply { mkdirs() }.resolve(FOLDER).path else "/mnt/media_rw/$uuid/$FOLDER"

    /** As root in the box's own mount space, where the sticks are ([GameUsb]); the CI's in the app's folder. */
    private fun shell(script: String, waitMs: Long): String? =
        if (OsGames.demo) runCatching { ProcessBuilder("/system/bin/sh", "-c", script).redirectErrorStream(true).start().let { p -> p.inputStream.bufferedReader().readText().also { p.waitFor() } } }.getOrNull()
        else RootShell.run(GameUsb.inGlobal(script), waitMs)
}
