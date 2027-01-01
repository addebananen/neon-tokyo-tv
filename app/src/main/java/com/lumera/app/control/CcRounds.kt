package com.lumera.app.control

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.launcher.HomeLights
import com.lumera.app.os.prefsOf

/*
 * The Control Center's eight round buttons are each person's own: OK held on one picks it up,
 * Left and Right move it along the two rows, Up and Down turn it into another button. Nothing else
 * on the panel changes place, so the hand always finds the sound, the network and the power.
 */

/** Which buttons can stand in the round places, and how one is moved or turned. */
object CcRoundRules {
    const val COUNT = 8
    private const val ACROSS = 4
    private const val TOP = 3f

    /** All there are; the first eight are where everybody begins. */
    val ALL = listOf(
        CcItem.Screensaver, CcItem.Diagnostics, CcItem.Gaming, CcItem.Settings,
        CcItem.AirPlay, CcItem.Inputs, CcItem.Bluetooth, CcItem.Motion,
        CcItem.Themes, CcItem.Photos, CcItem.Equalizer, CcItem.Lamps
    )
    val FIRST = ALL.take(COUNT)

    /** The way to the settings can move but never leaves the panel. */
    fun stays(item: CcItem) = item == CcItem.Settings

    /** What was kept, whatever a later version took away or a hand-edited file holds: eight, each once, the settings among them. */
    fun read(text: String?): List<CcItem> {
        val kept = text.orEmpty().split(',').mapNotNull { n -> ALL.firstOrNull { it.name == n.trim() } }.distinct().take(COUNT)
        if (kept.isEmpty()) return FIRST
        val full = (kept + FIRST.filter { it !in kept }).take(COUNT)
        return if (CcItem.Settings in full) full else full.dropLast(1) + CcItem.Settings
    }

    fun write(items: List<CcItem>): String = items.joinToString(",") { it.name }

    /** [item] one place on ([step] 1) or back (-1), the one that stood there in its old place; null at either end. */
    fun move(items: List<CcItem>, item: CcItem, step: Int): List<CcItem>? {
        val at = items.indexOf(item)
        val to = at + step
        if (at < 0 || to !in items.indices) return null
        return items.toMutableList().also { it[at] = it[to]; it[to] = item }
    }

    /** What [item]'s place turns to next: of all that [can] stand there, those not on the panel already. Null when there is none. */
    fun turn(items: List<CcItem>, item: CcItem, step: Int, can: (CcItem) -> Boolean = { true }): CcItem? {
        if (stays(item) || item !in items) return null
        val ring = ALL.filter { it == item || (it !in items && can(it)) }
        if (ring.size < 2) return null
        return ring[Math.floorMod(ring.indexOf(item) + step, ring.size)]
    }

    fun cells(items: List<CcItem>): List<CcCell> = items.take(COUNT).mapIndexed { i, item -> CcCell(item, (i % ACROSS).toFloat(), TOP + i / ACROSS, 1f, 1f) }
}

/** The round buttons of whoever is on the box now. */
object CcRounds {
    private const val PREFS = "neon_cc_rounds"
    private const val TIPS = "tips"
    /** So often is it said that a round button can be changed; then it is known. */
    private const val MOST_TIPS = 3

    var items by mutableStateOf(CcRoundRules.FIRST)
        private set
    /** Whether any of the home's lamps is lit; null: none are linked. */
    var lampsOn by mutableStateOf<Boolean?>(null)

    private var who: String? = null

    fun load(context: Context, profileId: String?) {
        who = profileId
        items = CcRoundRules.read(context.prefsOf(PREFS).getString(key(), null))
    }

    fun keep(context: Context, next: List<CcItem>) {
        items = next
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key(), CcRoundRules.write(next)).apply()
    }

    private fun key() = "rounds:${who ?: "box"}"

    /** A lamp button only where there are lamps. */
    fun can(context: Context, item: CcItem): Boolean = item != CcItem.Lamps || lampsOn != null || HomeLights.linked(context)

    fun tipLeft(context: Context): Boolean = context.prefsOf(PREFS).getInt(TIPS, 0) < MOST_TIPS

    /** It was said once more, or ([known]) somebody has held a button and needs no telling. */
    fun told(context: Context, known: Boolean = false) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putInt(TIPS, if (known) MOST_TIPS else p.getInt(TIPS, 0) + 1).apply()
    }
}
