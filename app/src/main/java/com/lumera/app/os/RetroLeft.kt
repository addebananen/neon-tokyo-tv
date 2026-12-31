package com.lumera.app.os

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

/**
 * Neon Tokyo OS: the very picture a classic game was left at, as RetroArch keeps it beside the moment
 * it goes back to. The game's own screen shows it in its channel, so Continue is what is already
 * seen there. Kept on the box once read (it lies in RetroArch's own data, megabytes through root),
 * and read again only when the game has been played since.
 */
internal object RetroLeft {
    private const val TAG = "RetroLeft"

    /** A moment of a game: which, when, and its picture without the black at its sides. */
    class Moment(val slot: Int, val at: Long, val picture: ImageBitmap?)

    /** Bumped as one is read, for what shows it. */
    var came by mutableIntStateOf(0)
        private set

    /** Bumped once a classic game has been left and has written where it was: what is in focus reads it again. */
    var due by mutableIntStateOf(0)
        private set
    fun left() { main.postDelayed({ due++ }, 1_200L) }
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    private val lefts = object : LruCache<String, Moment>(20 shl 20) {
        override fun sizeOf(key: String, value: Moment) = value.picture?.let { it.width * it.height * 4 } ?: 64
    }.also { OsMemory.keep(it) }

    /** Which moments a game has, as last seen: whether its channel offers them is known as it opens. */
    private val has = java.util.concurrent.ConcurrentHashMap<String, List<RetroSaves.Slot>>()

    private fun dir(context: Context) = File(context.cacheDir, "retro-left")
    // (each person's own: [RetroPeople.now] is asked anew by whatever looks)
    private fun name(game: RetroLibrary.Game) = "${game.path.hashCode().toUInt()}p${RetroPeople.now}"
    private fun key(game: RetroLibrary.Game) = "${RetroPeople.now}|${game.path}"
    private fun kept(context: Context, game: RetroLibrary.Game): File? =
        dir(context).listFiles { f -> f.name.startsWith("${name(game)}-") && f.name.endsWith(".png") }?.maxByOrNull { it.name }

    /** Whether [game] is one whose moments the box keeps (RetroArch's; Dolphin keeps only the game's own saves). */
    fun keeps(game: RetroLibrary.Game): Boolean = RetroLibrary.ownEngine(game.console.short) == null

    fun known(game: RetroLibrary.Game): Moment? = lefts.get(key(game))
    fun knownMoments(game: RetroLibrary.Game): List<RetroSaves.Slot>? = has[key(game)]

    /** What is kept on the box already: quick, no root. Not for the main thread. */
    fun fromBox(context: Context, game: RetroLibrary.Game): Moment? {
        RetroPeople.me(context)
        known(game)?.let { return it }
        val f = kept(context, game) ?: return null
        val pic = runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull()?.asImageBitmap() ?: return null.also { f.delete() }
        return Moment(RetroSaveFiles.AUTO, f.name.substringAfter('-').substringBefore('.').toLongOrNull() ?: 0L, pic).also { lefts.put(key(game), it); tell() }
    }

    /**
     * The moments of [game] as they are now, where it was left with its picture (read again only where
     * it is another one than was kept). Not for the main thread.
     */
    fun look(context: Context, game: RetroLibrary.Game): List<RetroSaves.Slot> {
        if (!keeps(game)) return emptyList()
        RetroPeople.me(context)
        val before = fromBox(context, game)
        // (it couldn't look: what was known stands)
        val now = RetroSaves.moments(context, game) ?: return has[key(game)].orEmpty()
        val same = has.put(key(game), now)?.let { a -> a.map { it.slot to it.at } == now.map { it.slot to it.at } } == true
        val left = now.firstOrNull { it.slot == RetroSaveFiles.AUTO }
        if (left == null) {
            if (before != null) { lefts.remove(key(game)); kept(context, game)?.delete(); tell() } else if (!same) tell()
            return now
        }
        if (before == null || (before.at != left.at && !OsGames.demo)) {
            // (no larger than its screen in the channel is on a 4K TV)
            // (it couldn't be read this time: the one before stands, and it is asked for again)
            val read = RetroSaves.found(context, game, listOf(RetroSaveFiles.AUTO), pictures = true, wide = 1280) ?: return now.also { tell() }
            val pic = read.firstOrNull()?.picture?.let(::trimmed)
            lefts.put(key(game), Moment(RetroSaveFiles.AUTO, left.at, pic))
            if (pic != null) runCatching {
                val old = kept(context, game)
                val to = File(dir(context).apply { mkdirs() }, "${name(game)}-${left.at}.png")
                com.lumera.app.data.WholeFile.picture(to, pic.asAndroidBitmap(), Bitmap.CompressFormat.PNG, 100)
                if (old != null && old != to) old.delete()
                // (the forty played last)
                dir(context).listFiles()?.sortedByDescending { it.lastModified() }?.drop(40)?.forEach { it.delete() }
            }.onFailure { Log.w(TAG, "not kept: ${it.message}") }
            Log.i(TAG, "${game.name}: left ${if (pic == null) "without a picture" else "at ${pic.width}x${pic.height}"}, ${now.size} moments")
            tell()
        } else if (!same) tell()
        return now
    }

    private val shots = object : LruCache<String, Moment>(20 shl 20) {
        override fun sizeOf(key: String, value: Moment) = value.picture?.let { it.width * it.height * 4 } ?: 64
    }.also { OsMemory.keep(it) }

    /** [s] of [game] with its picture, kept while it is the same one (each by itself: megabytes through root). Not for the main thread. */
    fun shot(context: Context, game: RetroLibrary.Game, s: RetroSaves.Slot): Moment? {
        val key = "${key(game)}|${s.slot}|${if (OsGames.demo) 0L else s.at}"
        shots.get(key)?.let { return it }
        val f = RetroSaves.found(context, game, listOf(s.slot), pictures = true, wide = 960)?.firstOrNull() ?: return null
        return Moment(f.slot, f.at, f.picture?.let(::trimmed)).also { shots.put(key, it) }
    }

    private fun trimmed(p: ImageBitmap): ImageBitmap = runCatching { com.lumera.app.launcher.CaptureUse.trimmed(p.asAndroidBitmap()).asImageBitmap() }.getOrDefault(p)

    private fun tell() { main.post { came++ } }
}
