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
    data class Slot(val slot: Int, val at: Long, val picture: ImageBitmap?, val known: Boolean = true) {
        val empty: Boolean get() = known && at == 0L
        val name: String get() = RetroSaveFiles.slotName(slot)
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
    private fun readPlain(folder: String, base: String, pictures: Boolean): List<RetroSaveFiles.Found>? = runCatching {
        // (a folder it can't list isn't an empty one)
        if (java.io.File(folder).list() == null) return null
        RetroSaveFiles.SLOTS.mapNotNull { s ->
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
    private fun decode(b64: String): ImageBitmap? = runCatching {
        val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        // (halved while the half is still as wide as a slot's tile at 4K: a 4K or 1080p picture
        // comes to 960 px, never under 640, so the tile, some 700 px wide on the 4K TV, is never
        // drawn from a smaller picture blown up)
        while (bounds.outWidth / (sample * 2) >= SLOT_PICTURE_MIN_WIDE) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }.getOrNull()

    /** The narrowest a slot's picture is halved to (pixels): about a slot tile's width on the 4K TV. */
    private const val SLOT_PICTURE_MIN_WIDE = 640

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
