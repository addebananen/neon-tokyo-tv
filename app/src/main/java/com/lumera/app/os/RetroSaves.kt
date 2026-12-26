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

    /** One slot: [slot] (see [RetroSaveFiles.SLOTS]), when it was saved (0 = empty), its picture. */
    data class Slot(val slot: Int, val at: Long, val picture: ImageBitmap?) {
        val empty: Boolean get() = at == 0L
        val name: String get() = RetroSaveFiles.slotName(slot)
    }

    /** Every slot of [game] (empty ones too), in the menu's order. */
    fun read(context: Context, game: RetroLibrary.Game): List<Slot> {
        if (OsGames.demo) return demo(context, game)
        val base = RetroSaveFiles.base(game.path)
        val folder = RetroLibrary.savesFolder(context, game)
        val out = RootShell.run(RetroSaveFiles.script(folder, base), 8_000)
        val found = if (out != null) RetroSaveFiles.parse(out) else readPlain(folder, base)
        Log.i(TAG, "${game.name}: ${found.size} saves")
        return RetroSaveFiles.SLOTS.map { s ->
            val f = found.firstOrNull { it.slot == s }
            Slot(s, f?.at ?: 0L, f?.picture?.let { decode(it) })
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

    /** Without root, where the box lets the OS read the folder itself. */
    private fun readPlain(folder: String, base: String): List<RetroSaveFiles.Found> = runCatching {
        RetroSaveFiles.SLOTS.mapNotNull { s ->
            val f = java.io.File(folder, RetroSaveFiles.stateName(base, s))
            if (!f.canRead()) return@mapNotNull null
            val png = java.io.File(f.path + ".png").takeIf { it.canRead() }?.readBytes()
            RetroSaveFiles.Found(s, f.lastModified(), png?.let { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) })
        }
    }.getOrDefault(emptyList())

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
