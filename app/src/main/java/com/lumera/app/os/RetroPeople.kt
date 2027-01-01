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
 * Saves in the game's channel by name, to go on from as well. So do the quick save, the slots and the places before: the whole game is one's own.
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
            val n = numberOf(context, id)
            now = n
            nowId = id
            return n
        }
    }

    internal fun numberOf(context: Context, id: String): Int = synchronized(this) {
        val p = prefs(context)
        // (somebody whose saves came back before they had a profile here: theirs are waiting for them)
        val waits = HomeProfiles.get(context).profiles.value.firstOrNull { it.id == id }?.let { awayKey(it.name) }
        p.getInt("person:$id", 0).takeIf { it > 0 } ?: waits?.let { w -> p.getInt(w, 0).takeIf { it > 0 }?.also { n -> p.edit().putInt("person:$id", n).remove(w).apply() } } ?: (p.getInt("persons", 0) + 1).coerceAtMost(98).also { n -> p.edit().putInt("person:$id", n).putInt("persons", n).apply() }
    }

    /** The number of the profile [id], or null for one who has played nothing. */
    internal fun knownNumber(context: Context, id: String): Int? = prefs(context).getInt("person:$id", 0).takeIf { it > 0 }

    /** A number for somebody of a file of saves ([RetroBags]) who has no profile here, the same each time: their places stand aside, and are nobody else's. */
    internal fun stranger(context: Context, was: Int, name: String?): Int = synchronized(this) {
        val p = prefs(context)
        val k = awayKey(name ?: "$was")
        p.getInt(k, 0).takeIf { it > 0 } ?: (p.getInt("persons", 0) + 1).coerceAtMost(98).also { n -> p.edit().putInt(k, n).putInt("persons", n).apply() }
    }
    private fun awayKey(name: String) = "away:${name.trim().lowercase()}"

    /** The number of the household's first. */
    internal fun household(context: Context): Int = first(context)
    /** Who is noted for the game "console/name" in [pkg], or null. */
    internal fun noted(context: Context, pkg: String, game: String): Int? = prefs(context).getInt("left:$pkg|$game", 0).takeIf { it > 0 }

    /** The household's first: what nobody has been noted for (a game played before this) is theirs. */
    private fun first(context: Context): Int = HomeProfiles.get(context).profiles.value.let { all -> if (all.size < 2) me(context) else numberOf(context, all.first().id) }
    /** The one at the TV as [RetroStage.memory] knows them: null for the household's first, and where they can't be kept apart. */
    fun apart(context: Context): Int? = if (!able(context) || first(context) == me(context)) null else me(context)

    /** Whether the one at the TV is the household's first (or alone in it). */
    fun isFirst(context: Context): Boolean = OsGames.demo || first(context) == me(context)

    // (by the name its saves go by: two files of one game, a .sfc and a .smc, share them)
    private fun key(game: RetroLibrary.Game) = "left:${game.pkg}|${RetroStage.folderOf(game.console.short)}/${RetroSaveFiles.base(game.path)}"

    /** Whether the box's shell moves saves as it should ([RetroSaveFiles.proofScript]); where it doesn't, the household shares them, as RetroArch has it. */
    private fun able(context: Context): Boolean = can && prefs(context).getString("proof", null) != "no|${android.os.Build.VERSION.INCREMENTAL}"
    private fun proven(context: Context, dir: String): Boolean {
        val here = android.os.Build.VERSION.INCREMENTAL
        when (prefs(context).getString("proof", null)) { "yes|$here" -> return true; "no|$here" -> return false }
        val out = RootShell.run(RetroSaveFiles.proofScript(dir), 12_000)?.lineSequence()?.lastOrNull { it.isNotBlank() }?.trim()
        Log.i(TAG, "saves can be moved here: $out")
        if (out == "proven") prefs(context).edit().putString("proof", "yes|$here").apply()
        if (out == "no") prefs(context).edit().putString("proof", "no|$here").apply()
        return out != "no"
    }

    /** One hand on the saves at a time: they are not copied beside the games while they change names. */
    val files = Any()

    /** Who left [game] last: the one noted, else the household's first. Null where they can't be kept apart. */
    fun owner(context: Context, game: RetroLibrary.Game): Int? {
        if (!able(context)) return null
        return prefs(context).getInt(key(game), 0).takeIf { it > 0 } ?: if (OsGames.demo) null else first(context)
    }

    /** Whether where [game] was left is the place of the one at the TV. */
    fun mine(context: Context, game: RetroLibrary.Game): Boolean = owner(context, game).let { it == null || it == me(context) }

    /** [game] is started by the one at the TV. */
    fun took(context: Context, game: RetroLibrary.Game) {
        val me = me(context)
        if (prefs(context).getInt(key(game), 0) != me) prefs(context).edit().putInt(key(game), me).apply()
    }
    /** The same by [pkg] and the game as its saves' folder has it, "console/name" ([RetroBags]). */
    internal fun leftBy(context: Context, pkg: String, game: String, person: Int) = prefs(context).edit().putInt("left:$pkg|$game", person).apply()
    internal fun leftBy(context: Context, game: RetroLibrary.Game, person: Int) = prefs(context).edit().putInt(key(game), person).apply()

    /** The file [slot] of [game] is in now, as a slot: all that is mine stands aside while the game is somebody else's. */
    fun fileOf(context: Context, game: RetroLibrary.Game, slot: Int): Int {
        val o = owner(context, game) ?: return slot
        val me = me(context)
        return when {
            o == me -> slot
            slot == RetroSaveFiles.by(o) -> RetroSaveFiles.AUTO
            slot in RetroSaveFiles.ALL_SLOTS -> RetroSaveFiles.aside(me, slot)
            else -> slot
        }
    }

    /** The places of the others there may be, as slots. */
    fun others(context: Context): List<Int> {
        if (!able(context)) return emptyList()
        val me = me(context)
        val known = (1..prefs(context).getInt("persons", 0)) + (if (OsGames.demo) listOf(DEMO_OTHER) else emptyList())
        return known.filter { it != me }.map { RetroSaveFiles.by(it) }
    }

    /** The profile of the one whose place [slot] is, or null. */
    fun profileOf(context: Context, slot: Int): com.lumera.app.launcher.HomeProfile? {
        val n = RetroSaveFiles.personOf(slot) ?: return null
        val p = prefs(context)
        return HomeProfiles.get(context).profiles.value.firstOrNull { p.getInt("person:${it.id}", 0) == n }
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
            val dir = RetroStage.lower(RetroLibrary.savesFolder(context, game))
            if (!proven(context, dir)) { took(context, game); return true }
            val out = synchronized(files) {
                RootShell.run(
                    RetroSaveFiles.handOverScript(
                        dir, RetroSaveFiles.base(game.path), from, me,
                        game.pkg.takeIf { it.isNotEmpty() }, listOf(RetroStage.lower(RetroLibrary.savesCopy(game)))
                    ), 15_000
                )
            }
            if (out?.lineSequence()?.lastOrNull { it.isNotBlank() }?.trim() != "yours") { Log.w(TAG, "${game.name}: person $from's place could not be put aside"); return false }
        }
        took(context, game)
        Log.i(TAG, "${game.name}: person $from's place stands aside, person $me's turn")
        return true
    }
}
