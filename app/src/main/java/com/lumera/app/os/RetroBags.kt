package com.lumera.app.os

import android.content.Context
import android.util.Log
import com.lumera.app.launcher.HomeProfiles
import java.io.File
import java.io.InputStream

/**
 * Neon Tokyo OS: the classic saves taken to a phone or a computer as one file, and put back from it
 * ([RetroBag] says how), for the page "Add games" opens ([GameDropServer]) and its sheet on the TV.
 * The saves are RetroArch's, so all of it goes as root; the file itself is made and read by the app
 * in its own folder. Never on the main thread.
 */
internal object RetroBags {
    private const val TAG = "RetroBags"
    private const val PREFS = "neon_retro_bags"
    private val lane = Any()

    /** What the sheet and the page show: what there is to take, and when it was last taken (ms, 0 never). */
    data class State(val sum: RetroBag.Sum, val taken: Long, /** Newer saves than the copy taken last. */ val newer: Boolean)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun home(context: Context) = File(context.applicationContext.cacheDir, "saves").apply { mkdirs() }

    /** The saves beside the games; the CI's own few, in the app's folder. */
    private fun copy(context: Context): String = if (OsGames.demo) demo(context).path else RetroStage.lower("${GameDrop.ROOT_PATH}/${RetroCommand.SAVES_FOLDER}")

    private fun shell(script: String, waitMs: Long): String? = if (!OsGames.demo) RootShell.run(script, waitMs) else runCatching {
        ProcessBuilder("/system/bin/sh", "-c", script).redirectErrorStream(true).start().let { p -> p.inputStream.bufferedReader().readText().also { p.waitFor() } }
    }.getOrNull()

    /** RetroArch's own newest saves copied beside the games first, so the file has this minute's. */
    private fun fresh(context: Context) {
        if (OsGames.demo) return
        for (pkg in players(context)) synchronized(RetroPeople.files) { RootShell.run(RetroStage.savesSync(pkg, copy(context), restore = false) + "echo synced", 120_000) }
    }

    /** The RetroArchs here whose saves the box keeps in their own data. */
    private fun players(context: Context): List<String> = OsGames.services.first { it.name == "RetroArch" }.packages.filter { RetroLibrary.savesAreIn(context, it) }

    /** What there is to take; null where the box can't reach the saves. */
    fun state(context: Context): State? {
        val sum = RetroBag.sumOf(shell(RetroBag.sumScript(copy(context)), 20_000)) ?: return null
        val at = prefs(context).getLong("taken", 0L)
        // (a minute either way: a game left just before is copied beside the games with its own time)
        return State(sum, at, sum.newest > prefs(context).getLong("newest", 0L) + 60_000L)
    }

    /** Every save on the box as one zip in the app's own folder, or null: the caller deletes it once it is sent. */
    fun take(context: Context): File? = synchronized(lane) {
        fresh(context)
        val dir = File(home(context), "out")
        val zip = File(home(context), "saves-${System.nanoTime()}.zip")
        // (what an earlier one left behind, should the app have gone in the middle of it)
        home(context).listFiles()?.forEach { if (it.name.startsWith("saves-") && System.currentTimeMillis() - it.lastModified() > 60 * 60_000L) it.delete() }
        try {
            val said = synchronized(RetroPeople.files) { shell(RetroBag.outScript(copy(context), dir.path, home(context).path), 180_000) }
            if (said?.contains("bagged") != true) { Log.w(TAG, "the saves couldn't be read: ${said?.take(120)}"); return null }
            zip.outputStream().use { RetroBag.pack(dir, it, people(context)) }
            Log.i(TAG, "taken: ${zip.length() / 1024} KB")
            return zip
        } catch (e: Exception) {
            Log.w(TAG, "taking them: ${e.message}")
            zip.delete()
            return null
        } finally {
            dir.deleteRecursively()
        }
    }

    /** The file reached the phone whole: noted, so the sheet can say when, and whether there is newer since. */
    fun arrived(context: Context, newest: Long) {
        prefs(context).edit().putLong("taken", System.currentTimeMillis()).putLong("newest", newest).apply()
    }

    /** What came of a file put back: [merged], or why not in [problem]. */
    data class Back(val merged: RetroBag.Merged?, val problem: String?)

    /** Puts the saves in the zip [input] among the box's own; nothing here is written over. */
    fun putBack(context: Context, input: InputStream): Back = synchronized(lane) {
        val dir = File(home(context), "in")
        try {
            dir.deleteRecursively()
            dir.mkdirs()
            val n = RetroBag.unpack(input, dir) { was, name -> numberFor(context, was, name) } ?: return Back(null, "This isn\u2019t a file of saves from the box")
            if (n == 0) return Back(null, "There are no saves in it")
            fresh(context)
            val said = synchronized(RetroPeople.files) { shell(RetroBag.inScript(dir.path, copy(context)), 180_000) }
            val merged = RetroBag.mergedOf(said) ?: return Back(null, "The box couldn\u2019t put them all back. Nothing here was written over")
            for ((game, who) in RetroBag.tookOf(said)) players(context).forEach { RetroPeople.leftBy(context, it, game, who) }
            Log.i(TAG, "put back $n files: $merged")
            if (merged.any && !OsGames.demo) RetroLibrary.dropped(context)
            return Back(merged, if (RetroBag.short(said)) "The box is full: not all of them had room" else null)
        } catch (e: Exception) {
            Log.w(TAG, "putting them back: ${e.message}")
            return Back(null, "It stopped arriving. Nothing was changed")
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun people(context: Context): Map<Int, String> = HomeProfiles.get(context).profiles.value.mapNotNull { p -> RetroPeople.knownNumber(context, p.id)?.let { it to p.name } }.toMap()

    /** The number here of the one called [name] there: the profile of that name, else one of their own nobody here has. */
    private fun numberFor(context: Context, was: Int, name: String?): Int {
        val all = HomeProfiles.get(context).profiles.value
        val p = all.firstOrNull { name != null && it.name.equals(name, ignoreCase = true) } ?: all.singleOrNull()
        return if (p != null) RetroPeople.numberOf(context, p.id) else RetroPeople.stranger(context, was, name)
    }

    /** What the merge said, in the page's and the sheet's words. */
    fun words(m: RetroBag.Merged): String {
        fun games(n: Int) = if (n == 1) "1 game" else "$n games"
        val parts = listOfNotNull(
            (m.games + m.folders).takeIf { it > 0 }?.let { "${games(it)} put back" },
            m.earlier.takeIf { it > 0 }?.let { "${if (it == 1) "1 older save" else "$it older saves"} set under Saves" }
        )
        return if (parts.isEmpty()) "Everything in it is already here" else parts.joinToString(" \u00B7 ")
    }

    /** A few saves for the CI and the emulator, made once. */
    private fun demo(context: Context): File = File(home(context), "demo").also { d ->
        if (d.exists()) return@also
        val now = System.currentTimeMillis()
        fun put(path: String, kb: Int, hoursAgo: Int) = File(d, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(kb * 1024) { (it * 31 % 251).toByte() }); setLastModified(now - hoursAgo * 3_600_000L) }
        put("SNES/Super Mario World.srm", 8, 9); put("SNES/Super Mario World.state.auto", 480, 9)
        put("N64/Mario Kart 64.srm", 2, 40); put("N64/Mario Kart 64.state", 3_200, 40)
        put("NES/Nova the Squirrel.srm", 8, 3); put("PSP/PPSSPP/PSP/SAVEDATA/DEMO1/DATA.BIN", 96, 70)
    }
}
