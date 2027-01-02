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
    data class State(val sum: RetroBag.Sum, val taken: Long, /** Newer saves than the copy taken last. */ val newer: Boolean, /** The games that have them, as they are in the library. */ val games: List<RetroLibrary.Game> = emptyList())

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun home(context: Context) = File(context.applicationContext.cacheDir, "saves").apply { mkdirs() }

    /** The saves beside the games; the CI's own few, in the app's folder. */
    private fun copy(context: Context): String = if (OsGames.demo) demo(context).path else RetroStage.lower("${GameDrop.ROOT_PATH}/${RetroCommand.SAVES_FOLDER}")
    /** Dolphin's own folder: its memory cards and the Wii's memory are in it. Null where there is no Dolphin. */
    private fun dolphin(context: Context): String? = if (OsGames.demo) null else
        OsGames.services.firstOrNull { it.name == "Dolphin" }?.packages?.firstOrNull { p -> runCatching { context.packageManager.getPackageInfo(p, 0) }.isSuccess }?.let { DolphinPads.configDir(it).substringBeforeLast('/') }

    private fun shell(script: String, waitMs: Long): String? = if (!OsGames.demo) RootShell.run(script, waitMs) else runCatching {
        ProcessBuilder("/system/bin/sh", "-c", script).redirectErrorStream(true).start().let { p -> p.inputStream.bufferedReader().readText().also { p.waitFor() } }
    }.getOrNull()

    /** RetroArch's own newest saves copied beside the games first, so the file has this minute's. */
    private fun fresh(context: Context) {
        if (OsGames.demo) return
        for (pkg in players) if (RetroLibrary.savesAreIn(context, pkg)) synchronized(RetroPeople.files) { RootShell.run(RetroStage.savesSync(pkg, copy(context), restore = false) + "echo synced", 120_000) }
    }

    /** Every RetroArch there may be here, a game started in it yet or not. */
    private val players: List<String> get() = OsGames.services.first { it.name == "RetroArch" }.packages

    /** What there is to take; null where the box can't reach the saves. */
    fun state(context: Context): State? {
        val out = shell(RetroBag.sumScript(copy(context), dolphin(context)), 20_000)
        val sum = RetroBag.sumOf(out) ?: return null
        val here = RetroBag.namesOf(out).toHashSet()
        val games = RetroLibrary.now.games.filter { g -> RetroStage.folderOf(g.console.short).let { c -> (c to File(g.path).nameWithoutExtension) in here || (c to g.name) in here } }
        val at = prefs(context).getLong("taken", 0L)
        // (a minute either way: a game left just before is copied beside the games with its own time)
        return State(sum, at, sum.newest > prefs(context).getLong("newest", 0L) + 60_000L, games)
    }

    /**
     * Every save on the box as one zip, sent as it is made: a console at a time is copied to the app's own
     * folder and packed, so the phone has its first bytes at once, the box needs room for one console, and a
     * game started meanwhile waits for one at most. [ended] says how it went: null with the last byte sent,
     * else why not. A file broken off breaks off for the phone too, never one that looks whole.
     */
    fun take(context: Context, /** To a phone or a computer: when they were taken there last is noted. */ phone: Boolean = true, heard: () -> Unit, /** A copy nobody waits for: once this says so it makes way, within a file. */ stop: (() -> Boolean)? = null, ended: (String?) -> Unit): InputStream {
        val out = java.io.PipedOutputStream()
        val pipe = java.io.PipedInputStream(out, 1 shl 17)
        var whole = false
        var newest = 0L
        var why: String? = null
        val packed = java.util.concurrent.atomic.AtomicBoolean(false)
        kotlin.concurrent.thread(name = "saves-pack") {
            val dir = File(home(context), "out")
            val halt = if (stop == null) null else File(home(context), "stop").apply { delete() }
            // (asked while a console is being copied too: a game's start waits for the files)
            if (stop != null) kotlin.concurrent.thread(name = "saves-way") {
                while (!packed.get()) { if (stop()) { runCatching { halt!!.createNewFile() }; break }; Thread.sleep(200L) }
            }
            try {
                synchronized(lane) {
                    RetroBag.Packer(out, people(context)).use { zip ->
                        fresh(context)
                        val parts = shell(RetroBag.partsScript(copy(context), dolphin(context)), 20_000)?.takeIf { "parts" in it } ?: throw java.io.IOException("the saves can't be read")
                        for (part in parts.lines().filter { it.startsWith("part|") }.map { it.removePrefix("part|").trim() }.distinct()) {
                            val said = synchronized(RetroPeople.files) { shell(RetroBag.outScript(copy(context), dolphin(context), part, dir.path, home(context).path, halt?.path), 180_000) }?.trim()
                            if (said?.endsWith("bagged") != true) { if (said == "full") why = "The box is too full to pack them" else if (said == "stopped") why = STOPPED; throw java.io.IOException("$part: ${said?.take(80)}") }
                            zip.add(dir)
                            dir.deleteRecursively()
                        }
                        newest = zip.newest
                        whole = true
                    }
                }
                Log.i(TAG, "taken")
            } catch (e: Exception) {
                whole = false
                Log.w(TAG, "taking them: ${e.message}")
                runCatching { out.close() }
            } finally {
                packed.set(true)
                halt?.delete()
                dir.deleteRecursively()
            }
        }
        return object : java.io.FilterInputStream(pipe) {
            private var done = false
            private fun end(n: Int): Int {
                if (n >= 0) { heard(); return n }
                if (!whole) throw java.io.IOException("broken off")
                if (!done) { done = true; if (phone) prefs(context).edit().putLong("taken", System.currentTimeMillis()).putLong("newest", newest).apply(); ended(null) }
                return n
            }
            override fun read(): Int = end(super.read())
            override fun read(b: ByteArray, off: Int, len: Int): Int = end(super.read(b, off, len))
            override fun close() { super.close(); if (!done) { done = true; ended(why ?: "The copy was broken off. Take it again") } }
        }
    }

    /** What [take] says of one that made way for a game. */
    const val STOPPED = "A game began"

    /** What came of a file put back: [plan] as it was done, or why not in [problem]. */
    data class Back(val plan: RetroBag.Plan?, val problem: String?)

    /** What the last file put back had another of, to change for the file's ([change]); and how to change it back. */
    private var others: List<RetroBag.Other> = emptyList()
    private var changed: List<RetroBag.Put> = emptyList()

    /** What is in the copy [file], each by its own name. */
    fun unitsIn(file: File): List<RetroBag.In> = RetroBag.unitsIn(file).let { l -> if (l.none { it.console == "Wii" }) l else wiiNames().let { n -> l.map { if (it.console == "Wii") it.copy(name = n[it.name] ?: it.name) else it } } }

    /** Puts the saves in the zip [input] among the box's own; nothing here is written over. */
    fun putBack(context: Context, input: InputStream): Back = putBack(context) { dir, number -> RetroBag.unpack(input, dir, number) }

    /** Those of a copy on the box, or [only] one thing of it. */
    fun putBack(context: Context, file: File, only: String?): Back = putBack(context) { dir, number -> RetroBag.unpack(file, dir, only, number) }

    private fun putBack(context: Context, unpack: (File, (Int, String?, Boolean) -> Int) -> RetroBag.Bag?): Back = synchronized(lane) {
        val dir = File(home(context), "in")
        others = emptyList(); changed = emptyList()
        try {
            dir.deleteRecursively()
            dir.mkdirs()
            val bag = try {
                unpack(dir) { was, name, alone -> numberFor(context, was, name, alone) } ?: return Back(null, "This isn\u2019t a file of saves from the box")
            } catch (e: java.io.IOException) {
                Log.w(TAG, "putting them back: ${e.message}")
                return Back(null, if (home(context).usableSpace < RetroBag.ROOM * 11 / 10) "The box is too full for it. Nothing was changed" else "It stopped arriving. Nothing was changed")
            }
            if (bag.box.files.isEmpty()) return Back(null, "There are no saves in it")
            if (bag.box.files.keys.any { it.startsWith("${RetroBag.DOLPHIN}/") } && running(dolphinPackages)) return Back(null, "Close Dolphin on the TV first, then put it back again")
            fresh(context)
            val first = RetroPeople.household(context)
            val done = synchronized(RetroPeople.files) {
                val box = RetroBag.boxOf(shell(RetroBag.listScript(copy(context), dolphin(context)), 120_000)) ?: return Back(null, "The box couldn\u2019t read its own saves. Nothing was changed")
                val plan = RetroBag.plan(bag.box, box, first, bag.first ?: first, { g -> players.firstNotNullOfOrNull { RetroPeople.noted(context, it, g) } }) { n -> RetroPeople.nameOf(context, RetroSaveFiles.by(n)) }
                plan to put(context, dir, plan.puts, null)
            }
            val (made, said) = done
            val plan = named(made, dir)
            if (RetroBag.putOf(said) == null) return Back(null, "The box couldn\u2019t put them all back. Nothing here was written over")
            for ((game, who) in plan.took) players.forEach { RetroPeople.leftBy(context, it, game, who) }
            others = plan.left.filter { it.puts.isNotEmpty() }
            Log.i(TAG, "put back ${plan.puts.size} files: ${plan.games} games, ${plan.beside} beside, ${plan.same} same, ${plan.left.size} left")
            if (plan.puts.isNotEmpty() && !OsGames.demo) { RetroLibrary.dropped(context) }
            return Back(plan, if (RetroBag.short(said)) "The box is full: not all of them had room" else null)
        } catch (e: Exception) {
            Log.w(TAG, "putting them back: $e")
            return Back(null, "The box couldn\u2019t put them all back. Nothing here was written over")
        } finally {
            // (kept while there is something in it to change for, until the next one or the app's end)
            if (others.isEmpty()) dir.deleteRecursively()
        }
    }

    /** A Wii game said by its own name, where it is among the games here (its folder has only its disc's letters), and a PSP's by what its save in [dir] calls it. */
    private fun named(p: RetroBag.Plan, dir: File): RetroBag.Plan {
        val has = (p.rows.map { it.console } + p.left.map { it.console }).toSet()
        if ("Wii" !in has && "PSP" !in has) return p
        val names = if ("Wii" in has) wiiNames() else emptyMap()
        val psp = if ("PSP" !in has) emptyMap() else File(dir, "PSP").walkTopDown().filter { it.name == "PARAM.SFO" }
            .mapNotNull { f -> runCatching { RetroBag.saveName(f.readBytes()) }.getOrNull()?.let { RetroBag.title(f.parentFile!!.name) to it.first } }.toMap()
        fun of(name: String, console: String) = when (console) { "Wii" -> names[name] ?: name; "PSP" -> psp[name] ?: name; else -> name }
        return p.copy(rows = p.rows.map { it.copy(name = of(it.name, it.console)) }, left = p.left.map { it.copy(name = of(it.name, it.console)) })
    }

    private fun wiiNames(): Map<String, String> = runCatching { RetroLibrary.now.games.filter { it.console.short == "Wii" }.mapNotNull { g -> DolphinLook.idOf(File(g.path))?.take(4)?.let { it to g.name } }.toMap() }.getOrDefault(emptyMap())

    private fun put(context: Context, from: File, puts: List<RetroBag.Put>, keep: Long?): String? {
        val list = File(home(context), "list").apply { writeText(RetroBag.lines(puts, keep)) }
        val own = if (keep == null || OsGames.demo) emptyList() else players.filter { RetroLibrary.savesAreIn(context, it) }.map { RetroStage.saves(it) }
        return shell(RetroBag.putScript(from.path, list.path, copy(context), dolphin(context), own, if (keep == null || OsGames.demo) emptyList() else players + dolphinPackages), 180_000).also { list.delete() }
    }
    private val dolphinPackages: List<String> get() = OsGames.services.firstOrNull { it.name == "Dolphin" }?.packages.orEmpty()
    private fun running(pkgs: List<String>): Boolean = !OsGames.demo && pkgs.any { RootShell.run("pidof ${RootShell.quote(it)} >/dev/null && echo runs || echo no", 4_000)?.contains("runs") == true }

    /** The file's own of what the box had another of, in the box's place; the box's kept, and back again with [undo]. What to say. */
    fun change(context: Context, undo: Boolean): Pair<Boolean, String> = synchronized(lane) {
        val puts = if (undo) changed else others.flatMap { it.puts }
        if (puts.isEmpty()) return false to "Send the file again first"
        val keep = System.currentTimeMillis() / 1000
        val said = synchronized(RetroPeople.files) { put(context, if (undo) File(copy(context)) else File(home(context), "in"), puts, keep) }
        if (said?.trim() == "busy") return false to "Close the game on the TV first, then press it again"
        if ((RetroBag.putOf(said) ?: 0) == 0) return false to "The box couldn\u2019t change them. They are as they were"
        changed = RetroBag.back(puts, keep)
        Log.i(TAG, "changed ${puts.size} files, undo=$undo")
        return true to if (undo) "The box\u2019s own are back" else "Changed for the file\u2019s. The box\u2019s own are kept"
    }

    private fun people(context: Context): List<Pair<Int, String>> {
        val first = RetroPeople.household(context)
        return HomeProfiles.get(context).profiles.value.mapNotNull { p -> RetroPeople.knownNumber(context, p.id)?.let { it to p.name } }.sortedBy { it.first != first }
    }

    /** The number here of the one called [name] there: the profile of that name, the only one here for the only one there, else one that waits for a profile of that name. */
    private fun numberFor(context: Context, was: Int, name: String?, alone: Boolean): Int {
        val all = HomeProfiles.get(context).profiles.value
        val p = all.firstOrNull { name != null && it.name.trim().equals(name.trim(), ignoreCase = true) } ?: all.singleOrNull()?.takeIf { alone }
        return if (p != null) RetroPeople.numberOf(context, p.id) else RetroPeople.stranger(context, was, name)
    }

    /** What it came to, in the page's and the sheet's words. */
    fun words(p: RetroBag.Plan, /** One game alone, by its name. */ one: String? = null): String {
        if (one != null) return when {
            p.left.isNotEmpty() && p.games + p.beside > 0 -> "$one is back. What differs from the box\u2019s own stays as it is here"
            p.games > 0 -> "$one is back"
            p.beside > 0 -> "$one: ${if (p.beside == 1) "an older save is" else "${p.beside} older saves are"} set under Saves"
            p.left.isNotEmpty() -> "$one differs from the box\u2019s own, which stays"
            else -> "$one is already as it was that day"
        }
        fun games(n: Int) = if (n == 1) "1 game" else "$n games"
        val parts = listOfNotNull(
            p.games.takeIf { it > 0 }?.let { "${games(it)} put back" },
            p.beside.takeIf { it > 0 }?.let { "${if (it == 1) "1 older save" else "$it older saves"} set under Saves" },
            p.left.size.takeIf { it > 0 }?.let { "${if (it == 1) "1\u00A0differs" else "$it\u00A0differ"} from the box\u2019s own, which stay" }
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
