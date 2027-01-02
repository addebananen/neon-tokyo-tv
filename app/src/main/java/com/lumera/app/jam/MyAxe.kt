package com.lumera.app.jam

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlin.math.pow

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
internal enum class AxeBoard(
    val id: String, val label: String, val top: Color, val foot: Color, val real: Color, val inlay: Color,
    /** Where years of fingers have been: the stain gone and the raw wood showing; on maple the lacquer gone, the wood dark. */
    val worn: Color,
    /** How soft the rub under its scratches is: on a dark, open wood it is mostly grain. */
    val rub: Float = 0.5f,
) {
    Ebony("ebony", "Ebony", Color(0xFF141B2E), Color(0xFF0D1324), Color(0xFF20222B), Color(0xFFDCE6F7), Color(0xFFA9845E)),
    Rosewood("rosewood", "Rosewood", Color(0xFF38221B), Color(0xFF22130F), Color(0xFF4F2F22), Color(0xFFF0E3CC), Color(0xFFB4835A)),
    Maple("maple", "Maple", Color(0xFF5B4329), Color(0xFF3B2A18), Color(0xFFDDAF6E), Color(0xFF1B130B), Color(0xFF6F4E2C), rub = 1f),
}

/** How it is tuned: every string [down] half steps from standard, and the lowest one [low] more. */
internal enum class AxeTune(val id: String, val label: String, val down: Int = 0, val low: Int = 0, val short: String = label) {
    Standard("std", "Standard"),
    DropD("dropd", "Drop D", low = 2),
    Half("half", "Half step down", down = 1, short = "Half"),
    Whole("whole", "Whole step down", down = 2, short = "Whole"),
}

/** The player's own bass or guitar, as they have made it: every place it is drawn follows. */
internal data class Axe(val finish: AxeFinish, val shape: Int, val board: AxeBoard, val strings: Int, val tune: AxeTune = AxeTune.Standard)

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
    /** How it can be tuned (a five-string has its low notes on the B: no Drop D). */
    fun tunes(guitar: Boolean) = AxeTune.values().filter { it.low == 0 || guitar || bass.strings == 4 }
    /** Half steps the whole instrument is under standard: what Bass Dojo writes is played that much lower. */
    fun down(guitar: Boolean) = of(guitar).tune.down

    fun init(sp: SharedPreferences) {
        kept = sp
        bass = read(sp, "b", BASS, counts(false))
        guitar = read(sp, "g", GUITAR, counts(true))
        ms[0] = sp.getLong("axe_ms_b", 0L); ms[1] = sp.getLong("axe_ms_g", 0L)
        since[0] = sp.getLong("axe_since_b", 0L); since[1] = sp.getLong("axe_since_g", 0L)
        // (the strings it came with are as old as what is known of it)
        for ((i, k) in listOf("b", "g").withIndex()) { setMs[i] = sp.getLong("axe_set_ms_$k", ms[i]); setDay[i] = sp.getLong("axe_set_day_$k", 0L) }
        for ((i, k) in listOf("axe_wear_b", "axe_wear_g").withIndex()) {
            wear[i].fill(0)
            sp.getString(k, null)?.split(',')?.forEachIndexed { at, v -> if (at < wear[i].size) wear[i][at] = v.toIntOrNull() ?: 0 }
        }
        for ((i, k) in listOf("axe_last_b", "axe_last_g").withIndex()) sp.getString(k, null)?.split(',')?.let { v ->
            last[i] = v.getOrNull(0)?.toIntOrNull() ?: -1; lastDay[i] = v.getOrNull(1)?.toLongOrNull() ?: 0L
        }
        worn++
    }

    private fun read(sp: SharedPreferences, k: String, own: Axe, counts: List<Int>): Axe {
        return parse(sp.getString("axe_$k", null) ?: return own, own, counts)
    }

    /** An instrument in one line, as it is kept: "sunburst,0,rosewood,4". */
    fun line(axe: Axe) = "${axe.finish.id},${axe.shape},${axe.board.id},${axe.strings},${axe.tune.id}"

    /** The bass such a line says (what it doesn't, as the player's own is now). */
    fun bassOf(line: String?): Axe = if (line.isNullOrEmpty()) bass else parse(line, bass, counts(false))

    private fun parse(line: String, own: Axe, counts: List<Int>): Axe {
        val v = line.split(',')
        return Axe(
            AxeFinish.values().firstOrNull { it.id == v.getOrNull(0) } ?: own.finish,
            v.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 2) ?: own.shape,
            AxeBoard.values().firstOrNull { it.id == v.getOrNull(2) } ?: own.board,
            v.getOrNull(3)?.toIntOrNull()?.takeIf { it in counts } ?: own.strings,
            AxeTune.values().firstOrNull { it.id == v.getOrNull(4) } ?: AxeTune.Standard,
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
        setMs[i] += more
        unsaved += more
        if (unsaved >= 30_000L) keepPlayed()
    }

    fun keepPlayed() {
        if (unsaved <= 0L) return
        unsaved = 0L
        kept?.edit()?.putLong("axe_ms_b", ms[0])?.putLong("axe_ms_g", ms[1])?.putLong("axe_since_b", since[0])?.putLong("axe_since_g", since[1])
            ?.putString("axe_wear_b", wear[0].joinToString(","))?.putString("axe_wear_g", wear[1].joinToString(","))
            ?.putLong("axe_set_ms_b", setMs[0])?.putLong("axe_set_ms_g", setMs[1])
            ?.putString("axe_last_b", "${last[0]},${lastDay[0]}")?.putString("axe_last_g", "${last[1]},${lastDay[1]}")?.apply()
        worn++
    }

    // ---------------------------------------------------------------- the strings on it

    /** How long the strings that are on it have been played, and the day they were put on (0: before the box knew it). */
    private val setMs = longArrayOf(0L, 0L)
    private val setDay = longArrayOf(0L, 0L)
    private var old: Pair<Long, Long>? = null

    /** How new they shine, 1 as they come out of their bag; half of it is gone after six hours, as on a real set. */
    fun shine(guitar: Boolean): Float { worn; return kotlin.math.exp(-setMs[if (guitar) 1 else 0] / (8.7f * 3_600_000f)) }

    /** "New strings today", "12 h on these strings", or null while nothing is known. */
    fun setLine(guitar: Boolean): String? {
        worn
        val i = if (guitar) 1 else 0
        val min = setMs[i] / 60_000L
        val long = if (min < 60L) "$min min" else "${min / 60L} h"
        return when {
            setDay[i] == today() && min < 60L -> "New strings today"
            min < 5L -> null
            min >= 40 * 60L -> "$long on these strings · they sound dull by now"
            else -> "$long on these strings"
        }
    }

    /** A new set goes on; the one it had is kept aside until the page is left ([oldSet]). */
    fun newSet(guitar: Boolean) {
        val i = if (guitar) 1 else 0
        val had = old
        if (had != null) { setMs[i] = had.first; setDay[i] = had.second; old = null }
        else { old = setMs[i] to setDay[i]; setMs[i] = 0L; setDay[i] = today() }
        val k = if (guitar) "g" else "b"
        kept?.edit()?.putLong("axe_set_ms_$k", setMs[i])?.putLong("axe_set_day_$k", setDay[i])?.apply()
        worn++
    }
    /** The old set can still go back on. */
    val changedSet: Boolean get() { worn; return old != null }
    fun keepSet() { if (old != null) { old = null; worn++ } }
    /** For the CI's pictures alone. */
    fun debugSet(guitar: Boolean, hours: Int) { val i = if (guitar) 1 else 0; setMs[i] = hours * 3_600_000L; setDay[i] = today() - hours / 2; worn++ }

    // ---------------------------------------------------------------- where it has been played

    /** How often each place on the neck has been played: a string's frets after another's, the bass's B first. */
    private val wear = arrayOf(IntArray(5 * WEAR_FRETS), IntArray(6 * WEAR_FRETS))
    /** Bumped as the wear is kept (every half minute of playing): the drawing takes it then, never in the middle of a note. */
    var worn by mutableStateOf(0)
        private set
    /** Where the hand is on the neck (a fret): a pitch has several places, and it is played where the hand already is. */
    private val hand = floatArrayOf(3f, 3f)

    private fun rowOf(guitar: Boolean, s: Int) = if (guitar || bass.strings == 5) s else s + 1

    /** A note was played: the neck wears a little there. Its place is the one nearest the hand. */
    fun touched(guitar: Boolean, midi: Int) {
        val i = if (guitar) 1 else 0
        val open = open(guitar)
        val h = hand[i]
        // (an open string costs the hand nothing while it is low on the neck)
        val s = open.indices.filter { midi - open[it] in 0 until WEAR_FRETS }.minByOrNull { val f = midi - open[it]; if (f == 0) (h - 4f).coerceAtLeast(0f) else kotlin.math.abs(f - h) } ?: return
        val f = midi - open[s]
        if (f > 0) hand[i] = h + (f - h) * 0.4f
        wear[i][rowOf(guitar, s) * WEAR_FRETS + f]++
        if (last[i] < 0 || lastDay[i] != today()) woken[i] = today()
        last[i] = midi
        lastDay[i] = today()
        lastAt = android.os.SystemClock.uptimeMillis()
    }

    // ---------------------------------------------------------------- the last note played on it

    private val last = intArrayOf(-1, -1)
    private val lastDay = longArrayOf(0L, 0L)
    /** The day the note from the day before was given back (once a day). */
    private val woken = longArrayOf(0L, 0L)
    private var lastAt = -1L

    private fun today() = java.time.LocalDate.now().toEpochDay()

    /** The note it was left on, played within the last [ms]; -1 for none. */
    fun lastWithin(guitar: Boolean, ms: Long): Int = if (lastAt > 0L && android.os.SystemClock.uptimeMillis() - lastAt < ms) last[if (guitar) 1 else 0] else -1

    /** The note it was left on another day, and how many days ago: given once, the first time it is seen today. */
    fun leftOn(guitar: Boolean): Pair<Int, Int>? {
        val i = if (guitar) 1 else 0
        val ago = (today() - lastDay[i]).toInt()
        if (last[i] < 0 || lastDay[i] == 0L || ago < 1 || woken[i] == today()) return null
        woken[i] = today()
        return last[i] to ago
    }

    /** For the CI's pictures alone: it was left on [midi], [days] days ago. */
    fun debugLeft(guitar: Boolean, midi: Int, days: Int) { val i = if (guitar) 1 else 0; last[i] = midi; lastDay[i] = today() - days; woken[i] = 0L; lastAt = android.os.SystemClock.uptimeMillis() }

    /** Where [midi] lies for the hand on the neck now: its string and fret, as [touched] has it. */
    fun placeOf(guitar: Boolean, midi: Int): Pair<Int, Int>? {
        val h = hand[if (guitar) 1 else 0]
        val open = open(guitar)
        val s = open.indices.filter { midi - open[it] in 0 until WEAR_FRETS }.minByOrNull { val f = midi - open[it]; if (f == 0) (h - 4f).coerceAtLeast(0f) else kotlin.math.abs(f - h) } ?: return null
        return s to midi - open[s]
    }

    /**
     * How worn string [s] is at fret [f], 0..1: the first marks come in an evening, the last take
     * years, and each place by its share of the most played one's (all alike, they said nothing).
     */
    fun wornAt(guitar: Boolean, s: Int, f: Int): Float {
        if (f !in 0 until WEAR_FRETS) return 0f
        return wornOf(wear[if (guitar) 1 else 0], rowOf(guitar, s) * WEAR_FRETS + f)
    }

    /** The bass's wear in one line, to be kept with what was played on it that day. */
    fun wearLine(): String = wear[0].joinToString(",")

    /** How worn a bass kept that way was, at a string and a fret; as new where nothing was kept. */
    fun wornThen(line: String?, axe: Axe): (Int, Int) -> Float {
        val w = line?.split(',')?.map { it.toIntOrNull() ?: 0 }?.toIntArray()?.takeIf { it.isNotEmpty() } ?: return { _, _ -> 0f }
        return { s, f -> if (f in 0 until WEAR_FRETS) wornOf(w, (if (axe.strings == 5) s else s + 1) * WEAR_FRETS + f) else 0f }
    }

    private fun wornOf(w: IntArray, at: Int): Float {
        val n = w.getOrElse(at) { 0 }
        if (n < 12) return 0f
        val most = w.max()
        val age = (kotlin.math.ln(most / 12f) / kotlin.math.ln(3_000f / 12f)).coerceIn(0.1f, 1f)
        return age * (n / most.toFloat())
    }

    /** The place played most (its string and fret), once the neck shows it. */
    fun wornPlace(guitar: Boolean): Pair<Int, Int>? {
        worn
        return open(guitar).indices.flatMap { s -> (1 until WEAR_FRETS).map { s to it } }.maxByOrNull { (s, f) -> wornAt(guitar, s, f) }?.takeIf { (s, f) -> wornAt(guitar, s, f) > 0.2f }
    }

    /** "The neck is worn most at A, fret 5 on the E string", or null while it is as new. */
    fun wornMost(guitar: Boolean): String? {
        val (s, f) = wornPlace(guitar) ?: return null
        val note = arrayOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B")[Math.floorMod(open(guitar)[s] + f, 12)]
        return "The neck is worn most at $note, fret $f on the ${names(guitar)[s]} string"
    }

    /** For the CI's pictures alone: a neck played for months, low on the E and the A. */
    fun debugWorn(guitar: Boolean) {
        val w = wear[if (guitar) 1 else 0]
        w.fill(0)
        for ((s, frets) in listOf(0 to intArrayOf(0, 90, 15, 900, 25, 3_600, 18, 700, 200, 0, 60), 1 to intArrayOf(0, 40, 700, 2_400, 20, 1_500, 15, 800), 2 to intArrayOf(0, 0, 900, 60, 0, 700, 0, 240), 3 to intArrayOf(0, 0, 160, 0, 90)))
            for ((f, n) in frets.withIndex()) w[(if (guitar) s else s + 1) * WEAR_FRETS + f] = n
        worn++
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
        kept?.edit()?.putString(if (guitar) "axe_g" else "axe_b", line(axe))?.apply()
        JamWidgets.newLook()
    }

    // ---------------------------------------------------------------- its strings

    private const val WEAR_FRETS = 21
    private val BASS_MIDI = intArrayOf(23, 28, 33, 38, 43)
    private val BASS_NAMES = arrayOf("B", "E", "A", "D", "G")
    private val GUITAR_MIDI = intArrayOf(40, 45, 50, 55, 59, 64)
    private val GUITAR_NAMES = arrayOf("E", "A", "D", "G", "B", "e")
    private val FOUR = BASS_MIDI.copyOfRange(1, 5)
    private val FOUR_NAMES = BASS_NAMES.copyOfRange(1, 5)

    private fun standard(guitar: Boolean): IntArray = if (guitar) GUITAR_MIDI else if (bass.strings == 5) BASS_MIDI else FOUR
    /** Each tuning's strings, made once: they are asked for on every frame of a string's swing. */
    private val tuned = HashMap<Triple<Boolean, Int, AxeTune>, Pair<IntArray, Array<String>>>()
    private fun tunedOf(guitar: Boolean): Pair<IntArray, Array<String>> {
        val a = of(guitar)
        return tuned.getOrPut(Triple(guitar, a.strings, a.tune)) {
            val open = IntArray(a.strings) { standard(guitar)[it] - a.tune.down - if (it == 0) a.tune.low else 0 }
            open to if (a.tune == AxeTune.Standard) (if (guitar) GUITAR_NAMES else if (a.strings == 5) BASS_NAMES else FOUR_NAMES)
            else Array(a.strings) { NOTES[open[it] % 12].let { n -> if (guitar && it == 5) n.lowercase() else n } }
        }
    }
    private val NOTES = arrayOf("C", "D♭", "D", "E♭", "E", "F", "G♭", "G", "A♭", "A", "B♭", "B")

    /** The open strings' pitches as it is tuned, low to high, and their names. */
    fun open(guitar: Boolean): IntArray = tunedOf(guitar).first
    fun names(guitar: Boolean): Array<String> = tunedOf(guitar).second
    /** The lowest pitch to listen for, Hz: the lowest string with room under it. */
    fun lowHz(guitar: Boolean): Float = if (guitar) 70f * 2f.pow(-maxOf(of(true).tune.down, of(true).tune.low) / 12f) else if (bass.strings == 5) 28f * 2f.pow(-bass.tune.down / 12f) else 28f
}

/** The rows of the instrument's own page, the same in the panel and in Bass Dojo. */
internal enum class AxeRow(val label: String) { Finish("Colour"), Shape("Body"), Board("Neck"), Strings("Strings"), Tune("Tuning"), Knock("Knock") }

/**
 * The remote on that page: up and down the rows, left and right try the next one on at once (the
 * instrument above wears it in the same frame), and Back puts it down. [moved]: when it last
 * changed, for the light that runs over it.
 */
internal class AxeEditor(private val strung: () -> Unit = {}, private val knocks: Boolean = false, private val snd: (com.lumera.app.os.OsSounds.Kind) -> Unit) {
    var row by mutableStateOf(AxeRow.Finish)
        private set
    var moved by mutableStateOf(0)
        private set

    fun rows(guitar: Boolean) = AxeRow.values().filter { if (it == AxeRow.Knock) knocks && !guitar else it != AxeRow.Strings || MyAxe.counts(guitar).size > 1 }

    fun begin() { row = AxeRow.Finish; heldAt = 0L; wound = false; MyAxe.keepSet() }

    // ---- OK held: a new set of strings goes on, wound from the head to the bridge

    /** When OK went down (0: it is up), and whether this press has wound them on. */
    var heldAt by mutableStateOf(0L)
        private set
    private var wound = false

    fun okDown() { heldAt = android.os.SystemClock.uptimeMillis(); wound = false }

    /** How far the new set is on, 0..1; at the end of it the strings are changed. */
    fun winding(guitar: Boolean): Float {
        if (heldAt == 0L || wound) return 0f
        val w = ((android.os.SystemClock.uptimeMillis() - heldAt - HOLD_FROM) / HOLD_MS).coerceIn(0f, 1f)
        if (w >= 1f) { wound = true; MyAxe.newSet(guitar); moved++; snd(com.lumera.app.os.OsSounds.Kind.Select); strung() }
        return w
    }

    /**
     * OK is let go: true when it was only pressed (the page is done with). Held to the end they are on,
     * also where no frame was drawn in time to see it (run 1096).
     */
    fun okUp(guitar: Boolean): Boolean { winding(guitar); val short = heldAt > 0L && android.os.SystemClock.uptimeMillis() - heldAt < HOLD_FROM + 120L && !wound; heldAt = 0L; return short }

    /** OK is held: they are being wound on (the page's line says so). */
    val windsOn: Boolean get() = heldAt > 0L && !wound

    private companion object { const val HOLD_FROM = 260L; const val HOLD_MS = 1_100f }

    /** What stands in [row], and which of them the instrument wears. */
    fun choices(row: AxeRow, guitar: Boolean): Pair<List<String>, Int> {
        val a = MyAxe.of(guitar)
        return when (row) {
            AxeRow.Finish -> AxeFinish.values().map { it.label } to a.finish.ordinal
            AxeRow.Shape -> MyAxe.shapes(guitar) to a.shape
            AxeRow.Board -> AxeBoard.values().map { it.label } to a.board.ordinal
            AxeRow.Tune -> MyAxe.tunes(guitar).map { it.label } to MyAxe.tunes(guitar).indexOf(a.tune).coerceAtLeast(0)
            AxeRow.Knock -> JamKnock.places to JamKnock.place
            AxeRow.Strings -> MyAxe.counts(guitar).map { "$it" } to MyAxe.counts(guitar).indexOf(a.strings).coerceAtLeast(0)
        }
    }

    fun move(dx: Int, dy: Int, guitar: Boolean): Boolean {
        if (dy != 0) {
            val rows = rows(guitar)
            val to = rows.getOrNull(rows.indexOf(row) + dy)
            if (to == null) { snd(com.lumera.app.os.OsSounds.Kind.Edge); return false }
            // (the row left: what is played on is trying the bass, not teaching it)
            if (row == AxeRow.Knock) JamKnock.leave()
            row = to
            snd(com.lumera.app.os.OsSounds.Kind.Move)
            return true
        }
        val (all, now) = choices(row, guitar)
        val to = now + dx
        if (to !in all.indices) { snd(com.lumera.app.os.OsSounds.Kind.Edge); return false }
        val a = MyAxe.of(guitar)
        if (row == AxeRow.Knock) { JamKnock.pick(to); snd(com.lumera.app.os.OsSounds.Kind.Select); return true }
        MyAxe.set(
            guitar,
            when (row) {
                AxeRow.Finish -> a.copy(finish = AxeFinish.values()[to])
                AxeRow.Shape -> a.copy(shape = to)
                AxeRow.Board -> a.copy(board = AxeBoard.values()[to])
                // (a five-string has no Drop D: it goes back to standard)
                AxeRow.Strings -> a.copy(strings = MyAxe.counts(guitar)[to]).let { if (it.strings == 5 && it.tune.low > 0) it.copy(tune = AxeTune.Standard) else it }
                AxeRow.Tune -> a.copy(tune = MyAxe.tunes(guitar)[to])
                AxeRow.Knock -> a
            }
        )
        moved++
        snd(com.lumera.app.os.OsSounds.Kind.Select)
        return true
    }
}
