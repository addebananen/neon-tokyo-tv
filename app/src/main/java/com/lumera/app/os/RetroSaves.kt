package com.lumera.app.os

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Neon Tokyo OS: a classic game's save states, for the game menu: which slots hold one, when it
 * was made and the picture RetroArch kept of that moment. RetroArch writes them in the folder
 * the OS gives it ([RetroLibrary.savesFolder]: in its own data where the box put the game there,
 * else beside the games), as its own files, so they are read as root in one call (Magisk asks once
 * on the TV). Never on the main thread.
 */
object RetroSaves {
    private const val TAG = "RetroSaves"

    /**
     * One slot: [slot] (see [RetroSaveFiles.SLOTS]), when it was saved (0 = empty), its picture.
     * [known] false: the box couldn't look, so it may hold a save (function critic 13: a read that
     * failed showed four empty slots, and Save wrote over one without asking).
     */
    data class Slot(val slot: Int, val at: Long, val picture: ImageBitmap?, val known: Boolean = true, /** Whose place it is, where it is another's ([RetroPeople]). */ val whose: String? = null) {
        val empty: Boolean get() = known && at == 0L
        /** The game's own memory as it was an earlier day ([RetroVault]). */
        val earlier: Boolean get() = RetroVault.secondsOf(slot) != null
        val name: String get() = if (earlier) "The game\u2019s own save" else if (whose != null) "Where $whose left it" else RetroSaveFiles.slotName(slot)
    }

    /** The menu's slots with nothing known of them. */
    fun unknown(): List<Slot> = RetroSaveFiles.SLOTS.map { Slot(it, 0L, null, known = false) }

    /**
     * The slots of [game] with when each was saved and no pictures yet: one light look, so the
     * menu can say what is where at once while the pictures (megabytes, through root) are read.
     * Null where the box can't look.
     */
    fun stamps(context: Context, game: RetroLibrary.Game): List<Slot>? {
        if (OsGames.demo) return null
        val base = RetroSaveFiles.base(game.path)
        val folder = RetroLibrary.savesFolder(context, game)
        val out = if (RootShell.possible) RootShell.run(RetroSaveFiles.script(folder, base, pictures = false), 3_000) else null
        val found = when {
            out != null && RetroSaveFiles.whole(out) -> RetroSaveFiles.parse(out)
            else -> readPlain(folder, base, pictures = false)
        } ?: return null
        return RetroSaveFiles.SLOTS.map { s -> Slot(s, found.firstOrNull { it.slot == s }?.at ?: 0L, null) }
    }

    /**
     * The moments of [game] its channel can start it at (where it was left, its saves, where it stood
     * before one of them was gone back to, its own save as it was earlier days), only those there are, with
     * when and no pictures. Null where the box can't look.
     */
    fun moments(context: Context, game: RetroLibrary.Game): List<Slot>? =
        found(context, game, RetroSaveFiles.MOMENTS + RetroPeople.others(context), pictures = false)?.let { it + earlier(context, game).orEmpty() }

    /** [slots] of [game] that hold one, their pictures up to [wide] across. */
    fun found(context: Context, game: RetroLibrary.Game, slots: List<Int>, pictures: Boolean, wide: Int = SLOT_PICTURE_MIN_WIDE): List<Slot>? {
        slots.singleOrNull()?.takeIf { RetroVault.secondsOf(it) != null }?.let { return earlier(context, game, it, pictures, wide) }
        if (OsGames.demo) return demoMoments(context, game, pictures).filter { it.slot in slots }
        // (each asked for in the file it is in now: where it was left may be another's)
        val file = slots.associateWith { RetroPeople.fileOf(context, game, it) }
        val base = RetroSaveFiles.base(game.path)
        val folder = RetroLibrary.savesFolder(context, game)
        val out = if (RootShell.possible) RootShell.run(RetroSaveFiles.script(folder, base, pictures, file.values.toList()), if (pictures) 8_000 else 3_000) else null
        val found = when {
            out != null && RetroSaveFiles.whole(out) -> RetroSaveFiles.parse(out)
            else -> readPlain(folder, base, pictures, file.values.toList())
        } ?: return null
        return slots.mapNotNull { s -> found.firstOrNull { it.slot == file[s] && it.at > 0L }?.let { f -> Slot(s, f.at, f.picture?.let { decode(it, wide) }, whose = RetroPeople.nameOf(context, s)) } }
    }

    /**
     * [game]'s own memory as it was earlier days, the latest first, the one at the TV's alone ([only]: that
     * one). Null where the box can't look.
     */
    fun earlier(context: Context, game: RetroLibrary.Game, only: Int? = null, pictures: Boolean = false, wide: Int = SLOT_PICTURE_MIN_WIDE): List<Slot>? {
        if (OsGames.demo) return demoEarlier(context, game, pictures).filter { only == null || it.slot == only }
        if (!RootShell.possible) return null
        val base = RetroSaveFiles.base(game.path)
        val stem = RetroSaveFiles.stateName(base, RetroPeople.fileOf(context, game, RetroSaveFiles.AUTO)).let { if (it == RetroSaveFiles.stateName(base, RetroSaveFiles.AUTO)) base else it }
        val out = RootShell.run(
            RetroVault.script(RetroStage.lower(RetroLibrary.savesFolder(context, game)), RetroStage.lower(RetroLibrary.savesCopy(game)), base, stem, people(context), pictures, only), if (pictures) 8_000 else 4_000
        )?.takeIf { RetroSaveFiles.whole(it) } ?: return null
        val all = RetroSaveFiles.parse(out)
        val now = System.currentTimeMillis()
        val worth = if (only != null) null else RetroVault.worth(all.map { it.at }, now, java.util.TimeZone.getDefault().getOffset(now).toLong()).toSet()
        return all.filter { worth == null || it.at in worth }.map { f -> Slot(f.slot, f.at, f.picture?.let { decode(it, wide) }) }
    }

    /** Whose earlier memories are the one's at the TV: their own, and for the household's first those from before anybody was noted. */
    private fun people(context: Context): List<Int> = listOfNotNull(RetroPeople.me(context), 0.takeIf { RetroPeople.isFirst(context) })

    /**
     * [slot]'s moment is the one [game] opens at from now on; where it was left stands by beside it.
     * Its RetroArch is ended first ([stop]). Whether it is so. Never on the main thread.
     */
    fun startAt(context: Context, game: RetroLibrary.Game, slot: Int, stop: Boolean = true): Boolean {
        if (OsGames.demo) return true
        if (!RootShell.possible) return false
        if (RetroVault.secondsOf(slot) != null) {
            val out = synchronized(RetroPeople.files) {
                RootShell.run(RetroVault.startScript(RetroStage.lower(RetroLibrary.savesFolder(context, game)), RetroStage.lower(RetroLibrary.savesCopy(game)), RetroSaveFiles.base(game.path), slot, people(context), game.pkg.takeIf { it.isNotEmpty() }), 12_000)
            }
            return (out?.lineSequence()?.lastOrNull { it.isNotBlank() }?.trim() == "set").also { Log.i(TAG, "${game.name}: opens with an earlier memory=$it") }
        }
        val out = synchronized(RetroPeople.files) { RootShell.run(RetroSaveFiles.startAtScript(RetroStage.lower(RetroLibrary.savesFolder(context, game)), RetroSaveFiles.base(game.path), slot, game.pkg.takeIf { stop && it.isNotEmpty() }, listOf(RetroStage.lower(RetroLibrary.savesCopy(game)))), 12_000) }
        return (out?.lineSequence()?.lastOrNull { it.isNotBlank() }?.trim() == "set").also { Log.i(TAG, "${game.name}: opens at slot $slot=$it") }
    }

    /** [game] opens from its beginning from now on; where it was left stands by. Whether it is so. Never on the main thread. */
    fun setAside(context: Context, game: RetroLibrary.Game): Boolean {
        if (OsGames.demo) return true
        if (RootShell.possible) {
            // (the copy underneath, where root sees the shared storage whatever view it was given)
            val out = synchronized(RetroPeople.files) { RootShell.run(
                RetroSaveFiles.asideScript(RetroStage.lower(RetroLibrary.savesFolder(context, game)), listOf(RetroStage.lower(RetroLibrary.savesCopy(game))), RetroSaveFiles.base(game.path), game.pkg.takeIf { it.isNotEmpty() }), 12_000
            ) }
            // (never taken off instead: then the game is started over once it runs, and where it was left stands)
            return (out?.lineSequence()?.lastOrNull { it.isNotBlank() }?.trim() == "aside").also { Log.i(TAG, "${game.name}: set aside=$it") }
        }
        // (without root: only where the box may move them itself)
        return listOf(RetroLibrary.savesFolder(context, game), RetroLibrary.savesCopy(game)).distinct().all { dir ->
            fun f(slot: Int, end: String = "") = java.io.File(dir, RetroSaveFiles.stateName(RetroSaveFiles.base(game.path), slot) + end)
            if (java.io.File(dir).list() == null) return@all false
            if (!f(RetroSaveFiles.AUTO).exists()) return@all true
            for ((to, from) in RetroSaveFiles.PLACES.reversed().zipWithNext()) for (end in listOf("", ".png") + RetroSaveFiles.OWN) if (f(from, end).exists()) f(from, end).renameTo(f(to, end))
            f(RetroSaveFiles.AUTO, ".png").renameTo(f(RetroSaveFiles.WAS, ".png"))
            f(RetroSaveFiles.AUTO).renameTo(f(RetroSaveFiles.WAS))
        }
    }

    /** Every slot of [game] (empty ones too), in the menu's order; null where the box can't look. */
    fun read(context: Context, game: RetroLibrary.Game): List<Slot>? {
        if (OsGames.demo) return demo(context, game)
        val base = RetroSaveFiles.base(game.path)
        val folder = RetroLibrary.savesFolder(context, game)
        val out = if (RootShell.possible) RootShell.run(RetroSaveFiles.script(folder, base), 8_000) else null
        // (only a look that came to its end counts: cut off half way it would call the rest empty)
        val found = when {
            out != null && RetroSaveFiles.whole(out) -> RetroSaveFiles.parse(out)
            else -> readPlain(folder, base, pictures = true)
        }
        if (found == null) { Log.w(TAG, "${game.name}: its saves couldn't be read"); return null }
        Log.i(TAG, "${game.name}: ${found.size} saves")
        return RetroSaveFiles.SLOTS.map { s ->
            val f = found.firstOrNull { it.slot == s }
            Slot(s, f?.at ?: 0L, f?.picture?.let { decode(it) })
        }
    }

    /**
     * Takes [slots]' save states of [game] off the box, the copies beside the games with them
     * (else they come back as the game is next made ready); its battery save stays. [stop]: ends
     * its RetroArch first. Whether they are gone. Never on the main thread.
     */
    fun forget(context: Context, game: RetroLibrary.Game, slots: List<Int>, stop: Boolean = false): Boolean {
        if (OsGames.demo) return true
        val base = RetroSaveFiles.base(game.path)
        val folders = listOf(RetroLibrary.savesFolder(context, game), RetroLibrary.savesCopy(game)).distinct()
        // (one's own place, never another's)
        @Suppress("NAME_SHADOWING") val slots = slots.map { RetroPeople.fileOf(context, game, it) }
        if (RootShell.possible) {
            // (underneath, where root sees the shared storage whatever view it was given: a copy
            // left there came back at the next start; function critic 14)
            val out = RootShell.run(RetroSaveFiles.forgetScript(folders.map { RetroStage.lower(it) }, base, slots, game.pkg.takeIf { stop && it.isNotEmpty() }), 8_000)
            Log.i(TAG, "${game.name}: slots $slots forgotten=${out?.contains("forgotten") == true}")
            if (out?.contains("forgotten") == true) return true
        }
        // (without root: only where the box may write there itself)
        return folders.all { dir ->
            java.io.File(dir).list() != null && slots.all { s ->
                val f = java.io.File(dir, RetroSaveFiles.stateName(base, s))
                java.io.File(f.path + ".png").delete()
                !f.exists() || f.delete()
            }
        }
    }

    /**
     * When [slot]'s save of [game] was made (ms), 0 for none; null where the box can't tell (no
     * root and a folder the OS can't read). Light enough to ask again and again as a save is written.
     */
    fun savedAt(context: Context, game: RetroLibrary.Game, slot: Int): Long? {
        if (OsGames.demo) return null
        val base = RetroSaveFiles.base(game.path)
        val folder = RetroLibrary.savesFolder(context, game)
        if (RootShell.possible) RootShell.run(RetroSaveFiles.stampScript(folder, base, slot), 3_000)?.let { out ->
            RetroSaveFiles.parseStamp(out)?.let { return it }
        }
        return runCatching {
            val f = java.io.File(folder, RetroSaveFiles.stateName(base, slot))
            if (f.canRead()) f.lastModified() else if (java.io.File(folder).canRead()) 0L else null
        }.getOrNull()
    }

    /** Without root, where the box lets the OS read the folder itself; null where it doesn't. */
    private fun readPlain(folder: String, base: String, pictures: Boolean, slots: List<Int> = RetroSaveFiles.SLOTS): List<RetroSaveFiles.Found>? = runCatching {
        // (a folder it can't list isn't an empty one)
        if (java.io.File(folder).list() == null) return null
        slots.mapNotNull { s ->
            val f = java.io.File(folder, RetroSaveFiles.stateName(base, s))
            if (!f.canRead()) return@mapNotNull null
            val png = if (pictures) java.io.File(f.path + ".png").takeIf { it.canRead() }?.readBytes() else null
            RetroSaveFiles.Found(s, f.lastModified(), png?.let { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) })
        }
    }.getOrNull()

    /**
     * A slot's picture, halved to under twice [SLOT_PICTURE_MIN_WIDE] pixels across: RetroArch takes it from the
     * screen it drew (the whole 4K TV where it reads the GPU's picture back), and the menu's slot
     * tiles are a few hundred pixels wide, so eight slots of 4K pictures would be some 260 MB
     * kept for nothing (function critic 8). Halved by whole steps, so the pixels stay sharp.
     */
    private fun decode(b64: String, wide: Int = SLOT_PICTURE_MIN_WIDE): ImageBitmap? = runCatching {
        val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        // (halved while the half is still as wide as a slot's tile at 4K: a 4K or 1080p picture
        // comes to 960 px, never under 640, so the tile, some 700 px wide on the 4K TV, is never
        // drawn from a smaller picture blown up)
        while (bounds.outWidth / (sample * 2) >= wide) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }.getOrNull()

    /** The narrowest a slot's picture is halved to (pixels): about a slot tile's width on the 4K TV. */
    private const val SLOT_PICTURE_MIN_WIDE = 640

    /** The CI's moments: the game's own picture in another light for each, so they can be told apart. */
    private fun demoMoments(context: Context, game: RetroLibrary.Game, pictures: Boolean): List<Slot> {
        val now = System.currentTimeMillis()
        // (only the games played there have any)
        if (RetroLibrary.now.recent.none { it.path == game.path } && RetroLibrary.lastGame(context)?.path != game.path) return emptyList()
        val scene = if (pictures) RetroLibrary.scene(context, game) else null
        fun one(slot: Int, ago: Long, n: Int) = Slot(slot, now - ago, scene?.let { com.lumera.app.launcher.CaptureDemo.graded(it, n) })
        // (somebody else had it last: their place, and none of one's own yet)
        if (!RetroPeople.mine(context, game)) return listOf(one(RetroSaveFiles.by(RetroPeople.DEMO_OTHER), 41 * 60_000L, 1).copy(whose = "Emma"))
        return listOf(one(RetroSaveFiles.AUTO, 12 * 60_000L, 1), one(0, 3 * 3_600_000L, 2), one(1, 26 * 3_600_000L, 3), one(RetroSaveFiles.WAS, 50 * 3_600_000L, 5))
    }

    /** The CI's earlier days of a game's own memory: three evenings, each with its picture. */
    private fun demoEarlier(context: Context, game: RetroLibrary.Game, pictures: Boolean): List<Slot> {
        if (!RetroPeople.mine(context, game) || demoMoments(context, game, false).isEmpty()) return emptyList()
        val scene = if (pictures) RetroLibrary.scene(context, game) else null
        val midnight = java.util.Calendar.getInstance().apply { for (f in listOf(java.util.Calendar.HOUR_OF_DAY, java.util.Calendar.MINUTE, java.util.Calendar.SECOND, java.util.Calendar.MILLISECOND)) set(f, 0) }.timeInMillis
        return listOf(1 to 21 * 60 + 14, 3 to 19 * 60 + 52, 8 to 20 * 60 + 37).mapIndexed { i, (days, minute) ->
            val at = midnight - days * 86_400_000L + minute * 60_000L
            Slot(RetroVault.slot(at / 1000), at, scene?.let { com.lumera.app.launcher.CaptureDemo.graded(it, i + 6) })
        }
    }

    /**
     * The CI's stand-ins (no RetroArch there): where the game was left and a quick save, both with
     * the game's own picture (libretro's, fetched by name), the other slots empty.
     */
    private fun demo(context: Context, game: RetroLibrary.Game): List<Slot> {
        RetroLibrary.fetchArt(context, listOf(game))
        val picture = RetroLibrary.scene(context, game)
        val now = System.currentTimeMillis()
        Log.i(TAG, "${game.name}: demo saves, picture ${if (picture != null) "${picture.width}x${picture.height}" else "none"}")
        return RetroSaveFiles.SLOTS.map { s ->
            when (s) {
                RetroSaveFiles.AUTO -> Slot(s, now - 12 * 60_000L, picture)
                0 -> Slot(s, now - 12 * 60_000L, picture)
                1 -> Slot(s, now - 26 * 3_600_000L, picture)
                else -> Slot(s, 0L, null)
            }
        }
    }
}
