package com.lumera.app.os

import android.content.Context
import android.util.Log
import com.lumera.app.launcher.HomeProfiles

/**
 * Neon Tokyo OS: whose place in a classic game is whose. RetroArch keeps one moment a game was left
 * at, the last one's, so whoever sat down next went on from somebody else's evening and wrote over it.
 * Here each person of the household (Home's profiles) has their own: the box notes who a game was
 * started by, and as another one starts it, the place it was left at stands aside as that one's and
 * their own is put where the game opens ([RetroSaveFiles.handOverScript]). Everybody's stands under
 * Saves in the game's channel by name, to go on from as well. The menu's slots are the household's.
 *
 * To everything that shows a game, [RetroSaveFiles.AUTO] is the place of the one at the TV now;
 * [fileOf] says which file that is.
 */
internal object RetroPeople {
    private const val TAG = "RetroPeople"
    private const val PREFS = "neon_retro_people"

    /** The CI's other person at the TV, who has left a game (`--es leftby "Super Mario World"`). */
    internal const val DEMO_OTHER = 99

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Whether the box can keep them apart at all: the files are RetroArch's, so as root. */
    private val can: Boolean get() = RootShell.possible || OsGames.demo

    /** Who is at the TV now, by the number their files carry; kept, so what only draws can ask without a context. */
    @Volatile var now = 1
        private set
    @Volatile private var nowId: String? = null

    /** The number of the profile Home is in now: given once, never to another. */
    fun me(context: Context): Int {
        val id = HomeProfiles.get(context).active().id
        if (id == nowId) return now
        synchronized(this) {
            val p = prefs(context)
            var n = p.getInt("person:$id", 0)
            if (n == 0) {
                n = (p.getInt("persons", 0) + 1).coerceAtMost(98)
                p.edit().putInt("person:$id", n).putInt("persons", n).apply()
            }
            now = n
            nowId = id
            return n
        }
    }

    private fun key(game: RetroLibrary.Game) = "left:${game.path}"

    /** Who left [game] last, or null where the box never saw. */
    fun owner(context: Context, game: RetroLibrary.Game): Int? = prefs(context).getInt(key(game), 0).takeIf { it > 0 && can }

    /** Whether where [game] was left is the place of the one at the TV (or nobody's yet: then it is theirs). */
    fun mine(context: Context, game: RetroLibrary.Game): Boolean = owner(context, game).let { it == null || it == me(context) }

    /** [game] is started by the one at the TV. */
    fun took(context: Context, game: RetroLibrary.Game) {
        val me = me(context)
        if (prefs(context).getInt(key(game), 0) != me) prefs(context).edit().putInt(key(game), me).apply()
    }
    internal fun leftBy(context: Context, game: RetroLibrary.Game, person: Int) = prefs(context).edit().putInt(key(game), person).apply()

    /** The file [slot] of [game] is in now, as a slot: the owner's place and mine change names while the game is somebody else's. */
    fun fileOf(context: Context, game: RetroLibrary.Game, slot: Int): Int {
        val o = owner(context, game) ?: return slot
        val me = me(context)
        return if (o == me) slot else when (slot) {
            RetroSaveFiles.AUTO -> RetroSaveFiles.by(me)
            RetroSaveFiles.by(o) -> RetroSaveFiles.AUTO
            else -> slot
        }
    }

    /** The places of the others there may be, as slots. */
    fun others(context: Context): List<Int> {
        if (!can) return emptyList()
        val me = me(context)
        val known = (1..prefs(context).getInt("persons", 0)) + (if (OsGames.demo) listOf(DEMO_OTHER) else emptyList())
        return known.filter { it != me }.map { RetroSaveFiles.by(it) }
    }

    /** The name of the one whose place [slot] is; null for no person's, or one who has left the household. */
    fun nameOf(context: Context, slot: Int): String? {
        val n = RetroSaveFiles.personOf(slot) ?: return null
        if (n == DEMO_OTHER && OsGames.demo) return "Emma"
        val p = prefs(context)
        return HomeProfiles.get(context).profiles.value.firstOrNull { p.getInt("person:${it.id}", 0) == n }?.name
    }

    /**
     * [game], about to open, made the one's at the TV: false where another's place is there and could not
     * be put aside (a full box): the game must not open then, or it is written over. Never on the main thread.
     */
    fun handOver(context: Context, game: RetroLibrary.Game): Boolean {
        val from = owner(context, game) ?: return true
        val me = me(context)
        if (from == me || !RetroLeft.keeps(game)) return true
        if (!OsGames.demo) {
            val out = RootShell.run(
                RetroSaveFiles.handOverScript(
                    RetroStage.lower(RetroLibrary.savesFolder(context, game)), RetroSaveFiles.base(game.path), from, me,
                    game.pkg.takeIf { it.isNotEmpty() }, listOf(RetroStage.lower(RetroLibrary.savesCopy(game)))
                ), 12_000
            )
            if (out?.lineSequence()?.lastOrNull { it.isNotBlank() }?.trim() != "yours") { Log.w(TAG, "${game.name}: person $from's place could not be put aside"); return false }
        }
        took(context, game)
        Log.i(TAG, "${game.name}: person $from's place stands aside, person $me's turn")
        return true
    }
}
