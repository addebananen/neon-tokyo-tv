package com.lumera.app.jam

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * A finish, as a builder would list it: the body's colour lit from above, its own, and at its edge;
 * [glow], the light it gives the whole bass mode (the string on the panel, the chords, the meter);
 * the guard over it.
 */
internal enum class AxeFinish(
    val id: String, val label: String, val top: Color, val body: Color, val edge: Color, val glow: Color, val guard: Color,
    val kind: Kind = Kind.Solid,
) {
    NeonBlue("neon", "Neon blue", Color(0xFF17305E), Color(0xFF0D1C3C), Color(0xFF060D20), Color(0xFF39C4FF), Color(0xFF0A1530), Kind.Neon),
    NeonPink("neonpink", "Neon pink", Color(0xFF4A1C4C), Color(0xFF29102F), Color(0xFF120617), Color(0xFFFF5FA2), Color(0xFF1D0A22), Kind.Neon),
    Sunburst("sunburst", "Sunburst", Color(0xFFFFC65C), Color(0xFFE88A2C), Color(0xFF2A0D07), Color(0xFFFF9A62), Color(0xFF3A1D14), Kind.Burst),
    Red("red", "Candy red", Color(0xFFFF5A52), Color(0xFFC91527), Color(0xFF5C0613), Color(0xFFFF6F6F), Color(0xFFF1ECE0)),
    Surf("surf", "Surf green", Color(0xFFB4F2DC), Color(0xFF6CC9B0), Color(0xFF2F7F6E), Color(0xFF7BE6CF), Color(0xFFF1ECE0)),
    Cream("cream", "Vintage cream", Color(0xFFFFF7DF), Color(0xFFEADDB6), Color(0xFFA8966A), Color(0xFFF4E6BC), Color(0xFF3A1D14)),
    Black("black", "Black", Color(0xFF4A5160), Color(0xFF15181F), Color(0xFF040507), Color(0xFFC4D2EA), Color(0xFFF1ECE0)),
    Natural("natural", "Natural ash", Color(0xFFF3CF9B), Color(0xFFCB955A), Color(0xFF6E4320), Color(0xFFEBC69C), Color(0xFF17130F), Kind.Wood),
    Violet("violet", "Violet sparkle", Color(0xFFA48BFF), Color(0xFF5E3DC8), Color(0xFF24115E), Color(0xFFB79BFF), Color(0xFFEDE9F6), Kind.Sparkle);

    enum class Kind { Solid, Neon, Burst, Wood, Sparkle }
}

/** The neck's board, wherever a neck is drawn: its wood lit and in shade, its inlays. */
internal enum class AxeBoard(val id: String, val label: String, val top: Color, val foot: Color, val real: Color, val inlay: Color) {
    Ebony("ebony", "Ebony", Color(0xFF141B2E), Color(0xFF0D1324), Color(0xFF20222B), Color(0xFFDCE6F7)),
    Rosewood("rosewood", "Rosewood", Color(0xFF38221B), Color(0xFF22130F), Color(0xFF4F2F22), Color(0xFFF0E3CC)),
    Maple("maple", "Maple", Color(0xFF5B4329), Color(0xFF3B2A18), Color(0xFFDDAF6E), Color(0xFF1B130B)),
}

/** The player's own bass or guitar, as they have made it: every place it is drawn follows. */
internal data class Axe(val finish: AxeFinish, val shape: Int, val board: AxeBoard, val strings: Int)

/**
 * The bass and the guitar that stand in this room (the box's own, not a profile's: the instrument
 * is one, whoever plays it). Main thread only.
 */
internal object MyAxe {
    private val BASS = Axe(AxeFinish.NeonBlue, 0, AxeBoard.Ebony, 4)
    private val GUITAR = Axe(AxeFinish.NeonPink, 0, AxeBoard.Ebony, 6)

    var bass by mutableStateOf(BASS)
        private set
    var guitar by mutableStateOf(GUITAR)
        private set

    private var kept: SharedPreferences? = null

    fun of(guitar: Boolean) = if (guitar) this.guitar else bass
    fun shapes(guitar: Boolean) = if (guitar) listOf("Twin cut", "Single cut", "Vee") else listOf("Classic", "Modern", "Single cut")
    /** How many strings it can have: a bass four or five, a guitar six. */
    fun counts(guitar: Boolean) = if (guitar) listOf(6) else listOf(4, 5)
    /** The player has made it theirs (the words that offer it step back). */
    fun own(guitar: Boolean) = of(guitar) != if (guitar) GUITAR else BASS

    fun init(sp: SharedPreferences) {
        kept = sp
        bass = read(sp, "b", BASS, counts(false))
        guitar = read(sp, "g", GUITAR, counts(true))
        ms[0] = sp.getLong("axe_ms_b", 0L); ms[1] = sp.getLong("axe_ms_g", 0L)
        since[0] = sp.getLong("axe_since_b", 0L); since[1] = sp.getLong("axe_since_g", 0L)
    }

    private fun read(sp: SharedPreferences, k: String, own: Axe, counts: List<Int>): Axe {
        val v = sp.getString("axe_$k", null)?.split(',') ?: return own
        return Axe(
            AxeFinish.values().firstOrNull { it.id == v.getOrNull(0) } ?: own.finish,
            v.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 2) ?: own.shape,
            AxeBoard.values().firstOrNull { it.id == v.getOrNull(2) } ?: own.board,
            v.getOrNull(3)?.toIntOrNull()?.takeIf { it in counts } ?: own.strings,
        )
    }

    // ---------------------------------------------------------------- how long it has been played

    private val ms = longArrayOf(0L, 0L)
    private val since = longArrayOf(0L, 0L)
    private var unsaved = 0L

    /** It has been played for [more] ms again (the demo never counts): kept every half minute. */
    fun played(guitar: Boolean, more: Long) {
        val i = if (guitar) 1 else 0
        if (since[i] == 0L) since[i] = System.currentTimeMillis()
        ms[i] += more
        unsaved += more
        if (unsaved >= 30_000L) keepPlayed()
    }

    fun keepPlayed() {
        if (unsaved <= 0L) return
        unsaved = 0L
        kept?.edit()?.putLong("axe_ms_b", ms[0])?.putLong("axe_ms_g", ms[1])?.putLong("axe_since_b", since[0])?.putLong("axe_since_g", since[1])?.apply()
    }

    /** "Yours since 31 December · 14 h played", or null until it has been played a few minutes. */
    fun story(guitar: Boolean): String? {
        val i = if (guitar) 1 else 0
        val min = ms[i] / 60_000L
        if (min < 5L) return null
        val long = if (min < 60L) "$min min" else "${min / 60L} h"
        return "Yours since ${java.text.SimpleDateFormat("d MMMM", java.util.Locale.ENGLISH).format(java.util.Date(since[i]))} · $long played"
    }

    /** For the CI's pictures alone. */
    fun debugPlayed(guitar: Boolean, minutes: Long, from: Long) { ms[if (guitar) 1 else 0] = minutes * 60_000L; since[if (guitar) 1 else 0] = from }

    fun set(guitar: Boolean, axe: Axe) {
        if (guitar) this.guitar = axe else bass = axe
        kept?.edit()?.putString(if (guitar) "axe_g" else "axe_b", "${axe.finish.id},${axe.shape},${axe.board.id},${axe.strings}")?.apply()
        JamWidgets.newLook()
    }

    // ---------------------------------------------------------------- its strings

    private val BASS_MIDI = intArrayOf(23, 28, 33, 38, 43)
    private val BASS_NAMES = arrayOf("B", "E", "A", "D", "G")
    private val GUITAR_MIDI = intArrayOf(40, 45, 50, 55, 59, 64)
    private val GUITAR_NAMES = arrayOf("E", "A", "D", "G", "B", "e")
    private val FOUR = BASS_MIDI.copyOfRange(1, 5)
    private val FOUR_NAMES = BASS_NAMES.copyOfRange(1, 5)

    /** The open strings' pitches, low to high. */
    fun open(guitar: Boolean): IntArray = if (guitar) GUITAR_MIDI else if (bass.strings == 5) BASS_MIDI else FOUR
    fun names(guitar: Boolean): Array<String> = if (guitar) GUITAR_NAMES else if (bass.strings == 5) BASS_NAMES else FOUR_NAMES
}

/** The rows of the instrument's own page, the same in the panel and in Bass Dojo. */
internal enum class AxeRow(val label: String) { Finish("Colour"), Shape("Body"), Board("Neck"), Strings("Strings") }

/**
 * The remote on that page: up and down the rows, left and right try the next one on at once (the
 * instrument above wears it in the same frame), and Back puts it down. [moved]: when it last
 * changed, for the light that runs over it.
 */
internal class AxeEditor(private val snd: (com.lumera.app.os.OsSounds.Kind) -> Unit) {
    var row by mutableStateOf(AxeRow.Finish)
        private set
    var moved by mutableStateOf(0)
        private set

    fun rows(guitar: Boolean) = AxeRow.values().filter { it != AxeRow.Strings || MyAxe.counts(guitar).size > 1 }

    fun begin() { row = AxeRow.Finish }

    /** What stands in [row], and which of them the instrument wears. */
    fun choices(row: AxeRow, guitar: Boolean): Pair<List<String>, Int> {
        val a = MyAxe.of(guitar)
        return when (row) {
            AxeRow.Finish -> AxeFinish.values().map { it.label } to a.finish.ordinal
            AxeRow.Shape -> MyAxe.shapes(guitar) to a.shape
            AxeRow.Board -> AxeBoard.values().map { it.label } to a.board.ordinal
            AxeRow.Strings -> MyAxe.counts(guitar).map { "$it" } to MyAxe.counts(guitar).indexOf(a.strings).coerceAtLeast(0)
        }
    }

    fun move(dx: Int, dy: Int, guitar: Boolean): Boolean {
        if (dy != 0) {
            val rows = rows(guitar)
            val to = rows.getOrNull(rows.indexOf(row) + dy)
            if (to == null) { snd(com.lumera.app.os.OsSounds.Kind.Edge); return false }
            row = to
            snd(com.lumera.app.os.OsSounds.Kind.Move)
            return true
        }
        val (all, now) = choices(row, guitar)
        val to = now + dx
        if (to !in all.indices) { snd(com.lumera.app.os.OsSounds.Kind.Edge); return false }
        val a = MyAxe.of(guitar)
        MyAxe.set(
            guitar,
            when (row) {
                AxeRow.Finish -> a.copy(finish = AxeFinish.values()[to])
                AxeRow.Shape -> a.copy(shape = to)
                AxeRow.Board -> a.copy(board = AxeBoard.values()[to])
                AxeRow.Strings -> a.copy(strings = MyAxe.counts(guitar)[to])
            }
        )
        moved++
        snd(com.lumera.app.os.OsSounds.Kind.Select)
        return true
    }
}
