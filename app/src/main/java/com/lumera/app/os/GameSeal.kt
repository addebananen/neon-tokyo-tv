package com.lumera.app.os

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Neon Tokyo OS: a game just sent to the box stands in its shrink-wrap, on its shelf and in its
 * channel, until it is started the first time: then the film tears off it, once and never again.
 * By the file's name as it was kept ([GameDrop.keep]); games that were there before are open.
 */
internal object GameSeal {
    private var loaded = false
    private var now by mutableStateOf<Set<String>>(emptySet())

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("neon_game_seal", Context.MODE_PRIVATE)
    private fun name(path: String) = path.substringBefore('#').substringAfterLast('/').lowercase()

    /** Read once, as the games are (off the main thread). */
    fun load(context: Context) {
        if (loaded) return
        val kept = prefs(context).getStringSet("sealed", null).orEmpty().toSet()
        synchronized(this) { if (!loaded) { loaded = true; now = now + kept } }
    }

    fun sealed(path: String?): Boolean = path != null && name(path) in now

    /** [file] has just come to the box. One that has been played keeps its box open: it was only sent again. */
    fun arrived(context: Context, file: String) {
        load(context)
        if (RetroLibrary.now.recent.any { name(it.path) == name(file) }) return
        put(context, now + name(file))
    }

    /** [path] is started: open from here on. */
    fun opened(context: Context, path: String) { if (sealed(path)) put(context, now - name(path)) }

    /** The CI's: [path] as if it had just come. */
    fun demo(path: String) { loaded = true; now = setOf(name(path)) }

    private fun put(context: Context, to: Set<String>) = synchronized(this) {
        now = to
        if (!OsGames.demo) prefs(context).edit().putStringSet("sealed", to).apply()
    }
}
