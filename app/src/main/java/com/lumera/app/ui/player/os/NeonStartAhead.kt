package com.lumera.app.ui.player.os

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsAccess
import com.lumera.app.ui.player.base.NowPlayingMeta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Neon Tokyo OS: the film start's tube is lit by the press on Play, over the page. The page went
 * dark, the screen stood black until the player was there, and only then the tube caught (whole-OS
 * critic round 64: "three black frames, then the tube"). Now the spark is the answer to the press:
 * the tube runs out over the page as its signs go out, the street comes up round it, and the
 * player's own start ([NeonFilmStart]) goes on from the very same moment of the very same scene.
 *
 * The lights-out layer (ui/motion) keeps its clock until the player's screen has it.
 */
internal object NeonStartAhead {

    /** One start, lit before its screen is there. */
    class Lit(val title: String, val look: String) {
        /** The scene's clock, moved by whoever draws it. */
        val clock = mutableFloatStateOf(FROM)
        /** Made off the main thread; null for the first moment, when the page's own signs go out. */
        var scene by mutableStateOf<NeonStartScene?>(null)
        @Volatile var sound: NeonStartSound? = null
        /** The player's start draws it now. */
        @Volatile var taken = false

        /** The way out of the page, 0 to 1: the tube is whole as the page is gone. */
        fun way(d: Float) {
            clock.floatValue = FROM + (TO - FROM) * d.coerceIn(0f, 1f)
            tick()
        }

        /** The page is gone and the player not here yet: the street lives on. */
        fun on(ns: Long) {
            clock.floatValue += (ns / 1e9f).coerceAtMost(1f / 30f)
            tick()
        }

        private fun tick() {
            val s = scene ?: return
            sound?.tick(clock.floatValue, Float.POSITIVE_INFINITY, s.pre)
        }
    }

    /** The spark is there with the press. */
    private const val FROM = 0.24f

    /** The tube is whole (NeonStartScene's IGN + DRAW), the title about to strike. */
    private const val TO = 0.53f

    var lit by mutableStateOf<Lit?>(null)
        private set

    /** On the main thread, at the press: [show] is the series' name, or null for a film. */
    fun light(context: Context, scope: CoroutineScope, id: String, show: String?, title: String) {
        letGo()
        if (!NeonOs.box) return
        val app = context.applicationContext
        OsAccess.load(app)
        if (OsAccess.still) return
        // (as the player names it: PlayerScreen's pauseInfo)
        val meta = NowPlayingMeta.forId(id)
        val name = show?.takeIf { it.isNotBlank() } ?: meta?.name?.takeIf { it.isNotBlank() } ?: title
        val mood = meta?.genres?.firstOrNull()
        val mine = Lit(name, NeonStartScene.lookOf(mood))
        lit = mine
        scope.launch {
            withContext(Dispatchers.Default) {
                val scene = runCatching { NeonStartScene(app, name.ifBlank { " " }, mood) }.getOrNull()
                mine.sound = runCatching { NeonStartSound(app) }.getOrNull()
                mine.scene = scene
            }
            // (let go meanwhile: its sounds go too)
            if (lit !== mine && !mine.taken) quiet(mine)
        }
    }

    /** The player's start goes on from here; null when none was lit. */
    fun take(): Lit? = lit?.takeIf { it.scene != null }

    /** Its first frame is on the screen: the layer under it need not draw it any more. */
    fun here(l: Lit) {
        l.taken = true
        if (lit === l) lit = null
        Log.i("NeonStart", "the tube lit at the press goes on in the player at %.2f s".format(l.clock.floatValue))
    }

    /** No player came. */
    fun letGo() {
        val l = lit ?: return
        lit = null
        if (!l.taken) quiet(l)
    }

    private fun quiet(l: Lit) {
        l.sound?.let { it.quiet(); it.release() }
        l.sound = null
    }
}
