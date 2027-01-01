package com.lumera.app.dojo

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import java.time.LocalDate

/** What a level asks for: the lesson kind and its settings. */
internal sealed class Game {
    /** Find a note anywhere on [strings] between [frets]. */
    data class Fret(val strings: List<Int>, val frets: IntRange, val naturals: Boolean = true) : Game()
    /** The neck note by note: in order with the map, then shuffled without; [seconds] a limit per note. */
    data class Neck(val strings: List<Int> = listOf(0), val all: Boolean = false, val across: Boolean = false, val seconds: Float = 0f) : Game()
    /** A scale or an arpeggio, shown first, then from memory. */
    data class Pattern(val scales: List<String>? = null, val chords: List<String>? = null) : Game()
    /** Play by ear: the chords' roots. */
    data class EarBass(val degs: List<String>, val keys: List<String> = listOf("C", "G", "D", "A", "E"), val bass: Boolean = true, val first: Boolean = false) : Game()
    /** Echo a phrase. */
    data class Echo(val pool: List<String>, val len: Int, val step: Int, val minor: Boolean = false, val anyStart: Boolean = false) : Game()
    /** Hit on the click: [pattern] from [Theory.RHYTHMS] at [bpm] for [bars] bars. */
    data class Groove(val pattern: String, val bpm: Float, val bars: Int = 4) : Game()
    /** The chords' roots in time: [degs] one per bar in [key], [perBar] the notes in each bar. */
    data class Roots(val key: String, val degs: List<String>, val bpm: Float, val perBar: List<String> = listOf("1"), val hits: List<Float> = listOf(0f)) : Game()
}

internal class Level(private val said: String, private val aim: String, val game: Game, private val hint: String? = null) {
    /** (a five-string's player tunes and learns five; in Drop D the lowest string is a D) */
    val name: String get() = if (Neck.low < 0) said.replace("four strings", "five strings") else dropped(said) ?: said
    val goal: String get() = dropped(aim) ?: aim
    val tip: String? get() = hint?.let { dropped(it) ?: it }

    private fun dropped(s: String): String? = if (Theory.drop == 0) null else when (s) {
        "E string" -> "Low D string"
        "E and A" -> "Low D and A"
        "E and A, every note" -> "Low D and A, every note"
        "E F G A, frets 0 to 5" -> "D E F G, frets 0 to 5"
        "E F G A B C D on the lowest string" -> "D E F G A B C on the lowest string"
        "Landmarks: F at 1, G at 3, A at 5, B at 7, C at 8, D at 10." -> "Landmarks: E at 2, F at 3, G at 5, A at 7, B at 9, C at 10."
        "The same gaps as the E string, moved over." -> "Landmarks: B at 2, C at 3, D at 5, E at 7, F at 8, G at 10."
        "Octave shape: the same note two strings up and two frets up." -> "Octave shape: the same note two strings up and two frets up. From the low D: two strings up, same fret."
        "The same note is five frets lower on the next string up." -> "The same note is five frets lower on the next string up, seven from the low D."
        else -> null
    }
}

/** The strings of the player's own bass, low to high: a five-string's B is -1. */
internal object Neck {
    val low: Int get() = if (com.lumera.app.jam.MyAxe.bass.strings == 5) -1 else 0
    val all: IntRange get() = low..3
    val count: Int get() = 4 - low
    /** What a level asks of [strings]: where it is every string, the player's fifth with them. */
    fun of(strings: List<Int>): List<Int> = if (low < 0 && strings.size == 4) all.toList() else strings
}

internal class Skill(
    val id: String,
    val name: String,
    val line: String,
    val color: Color,
    val levels: List<Level>,
    /** Opens once these skills' levels have a star: (skill, level index). */
    val needs: List<Pair<String, Int>> = emptyList(),
)

/** The belts, from the first lesson to black: (name, colour, XP it starts at). */
internal class Belt(val name: String, val color: Color, val from: Int)

internal object DojoData {
    val BELTS = listOf(
        Belt("White belt", Color(0xFFF2F5FF), 0),
        Belt("Yellow belt", Color(0xFFFFE066), 300),
        Belt("Orange belt", Color(0xFFFFA94D), 800),
        Belt("Green belt", Color(0xFF63E6BE), 1600),
        Belt("Blue belt", Color(0xFF4DABF7), 2800),
        Belt("Purple belt", Color(0xFFB197FC), 4500),
        Belt("Brown belt", Color(0xFFC08A5B), 7000),
        Belt("Black belt", Color(0xFF2B2F3A), 10000),
    )

    val TUNE = Skill("tune", "Tune up", "Every string in tune before you play", Color(0xFF63E6BE), emptyList())

    /** Play in sync: the delay of what the bass plays through, measured and taken out. */
    val SYNC = Skill("sync", "Play in sync", "Your speakers’ delay, taken out of your timing", Color(0xFF8C9EFF), emptyList())

    val SKILLS: List<Skill> = listOf(
        TUNE,
        Skill(
            "notes", "Find the note", "Know where every note lives", Color(0xFF39C4FF), listOf(
                Level("E string", "E F G A, frets 0 to 5", Game.Fret(listOf(0), 0..5), "Between E and F, and between B and C, there is no fret between."),
                Level("E and A", "The low strings, frets 0 to 7", Game.Fret(listOf(0, 1), 0..7)),
                Level("All four strings", "Any string, frets 0 to 12", Game.Fret(listOf(0, 1, 2, 3), 0..12)),
                Level("Sharps and flats", "Every note, everywhere", Game.Fret(listOf(0, 1, 2, 3), 0..12, naturals = false), "F♯ is one fret above F. B♭ is one fret below B."),
            )
        ),
        Skill(
            "groove", "Groove", "Lock in with the click", Color(0xFFFF5FA2), listOf(
                Level("Quarter notes", "Even beats at 80 BPM", Game.Groove("quarters", 80f), "Play right on the click. Any note, or muted strings."),
                Level("Eighth notes", "Twice as many, 80 BPM", Game.Groove("eighths", 80f), "Count “one-and-two-and”."),
                Level("Rock groove", "One, two-and, three, four. 90 BPM", Game.Groove("rock", 90f)),
                Level("Syncopation", "Push the “ands”. 90 BPM", Game.Groove("push", 90f)),
                Level("Motown push", "The sixteenth before two. 96 BPM", Game.Groove("motown", 96f), "Think “one – e – and – a”: the push comes on the “a” before two."),
                Level("Steady eighths", "Eighths at 120 BPM, no drift", Game.Groove("eighths", 120f, bars = 6)),
            )
        ),
        Skill(
            "echo", "Echo the bass", "Hear a line, play it back", Color(0xFFFFB340), listOf(
                Level("Three notes", "Steps from the root: 1, 2, 3", Game.Echo(listOf("1", "2", "3"), 3, 1), "It always starts on the root. Listen: up or down?"),
                Level("Four in steps", "Degrees 1 to 5, a step at a time", Game.Echo(listOf("1", "2", "3", "4", "5"), 4, 1)),
                Level("Triad and octave", "Jumps between 1, 3, 5 and 8", Game.Echo(listOf("1", "3", "5", "8"), 4, 2)),
                Level("The major scale", "Steps and small jumps", Game.Echo(listOf("1", "2", "3", "4", "5", "6", "7", "8"), 4, 2)),
                Level("Minor rock riff", "Minor pentatonic: 1, ♭3, 4, 5, ♭7", Game.Echo(listOf("1", "b3", "4", "5", "b7", "8"), 4, 2, minor = true)),
                Level("Five notes, any start", "It can begin anywhere in the scale", Game.Echo(listOf("1", "2", "3", "4", "5", "6", "7", "8"), 5, 2, anyStart = true)),
            )
        ),
        Skill(
            "neck", "Whole neck", "Every fret to 12, from memory", Color(0xFF8FB8FF), listOf(
                Level("E string", "E F G A B C D on the lowest string", Game.Neck(listOf(0)), "Landmarks: F at 1, G at 3, A at 5, B at 7, C at 8, D at 10."),
                Level("A string", "A B C D E F G", Game.Neck(listOf(1)), "The same gaps as the E string, moved over."),
                Level("D string", "D E F G A B C", Game.Neck(listOf(2)), "Octave shape: the same note two strings up and two frets up."),
                Level("G string", "G A B C D E F", Game.Neck(listOf(3))),
                Level("E and A, every note", "All twelve on the two low strings", Game.Neck(listOf(0, 1), all = true)),
                Level("D and G, every note", "All twelve on the two high strings", Game.Neck(listOf(2, 3), all = true)),
                Level("Same note, every string", "Four notes across all strings", Game.Neck(across = true), "The same note is five frets lower on the next string up."),
                Level("Against the clock", "Four seconds a note, the whole neck", Game.Neck(listOf(0, 1, 2, 3), all = true, seconds = 4f), "Don’t hesitate. A wrong note is quicker to fix than a long pause."),
            ),
            needs = listOf("notes" to 1)
        ),
        Skill(
            "roots", "Root grooves", "Chords, roots, in the pocket", Color(0xFF4CD07D), listOf(
                Level("Pop in C", "C G Am F, a root per bar. 80 BPM", Game.Roots("C", listOf("I", "V", "vi", "IV"), 80f), "Play each chord’s root on beat one."),
                Level("Quarter roots in G", "G C D C, four per bar. 84 BPM", Game.Roots("G", listOf("I", "IV", "V", "IV"), 84f, hits = listOf(0f, 1f, 2f, 3f))),
                Level("Root and five", "A D E D: root, then the fifth. 90 BPM", Game.Roots("A", listOf("I", "IV", "V", "IV"), 90f, perBar = listOf("1", "5"), hits = listOf(0f, 2f))),
                Level("Eighths in E", "E C♯m A B, driving eighths. 100 BPM", Game.Roots("E", listOf("I", "vi", "IV", "V"), 100f, hits = listOf(0f, 0.5f, 1f, 1.5f, 2f, 2.5f, 3f, 3.5f))),
            ),
            needs = listOf("groove" to 0, "notes" to 0)
        ),
        Skill(
            "scales", "Scales", "Patterns under your fingers", Color(0xFFC3A6FF), listOf(
                Level("Major scale", "One octave from the root", Game.Pattern(scales = listOf("major")), "Fingers 2-4, 1-2-4, 1-3-4. Whole, whole, half, whole, whole, whole, half."),
                Level("Minor pentatonic", "The scale of rock and blues", Game.Pattern(scales = listOf("minPent"))),
                Level("Natural minor", "The minor scale", Game.Pattern(scales = listOf("minor"))),
                Level("Major pentatonic", "Country and soul", Game.Pattern(scales = listOf("majPent"))),
                Level("Modal colours", "Mixolydian, Dorian and blues", Game.Pattern(scales = listOf("mixo", "dorian", "blues"))),
            ),
            needs = listOf("notes" to 1)
        ),
        Skill(
            "arps", "Arpeggios", "The chord, one note at a time", Color(0xFFFF7EB6), listOf(
                Level("Major triad", "1 – 3 – 5 – 8", Game.Pattern(chords = listOf("maj"))),
                Level("Minor triad", "1 – ♭3 – 5 – 8", Game.Pattern(chords = listOf("min")), "The same shape as major, the third one fret closer to the root."),
                Level("Major or minor", "Mixed", Game.Pattern(chords = listOf("maj", "min"))),
                Level("Sevenths", "7, maj7 and m7", Game.Pattern(chords = listOf("dom7", "maj7", "min7"))),
            ),
            needs = listOf("scales" to 0)
        ),
        Skill(
            "ear", "Play by ear", "Hear the chords, find the roots", Color(0xFFFFD43B), listOf(
                Level("Three chords", "I, IV and V, the root under the piano", Game.EarBass(listOf("I", "IV", "V"), first = true), "The first chord is always the key’s own."),
                Level("Four chords", "Now vi too, a minor chord", Game.EarBass(listOf("I", "IV", "V", "vi"), first = true)),
                Level("Six chords", "Every chord of the key but the seventh", Game.EarBass(listOf("I", "ii", "iii", "IV", "V", "vi"))),
                Level("No bass note", "Only the chords: find the root yourself", Game.EarBass(listOf("I", "IV", "V", "vi"), bass = false)),
                Level("Every key", "Eight keys, six chords", Game.EarBass(listOf("I", "ii", "iii", "IV", "V", "vi"), keys = Theory.KEYS, bass = false)),
            ),
            needs = listOf("echo" to 0)
        ),
        SYNC,
    )

    fun skill(id: String) = SKILLS.first { it.id == id }
}

/**
 * What the player has done, kept on the box (prefs neon_os_dojo): the best stars of every level,
 * the XP and belt, the days in a row and today's lessons.
 */
internal object DojoProgress {
    private const val PREFS = "neon_os_dojo"
    private var app: Context? = null

    var xp by mutableIntStateOf(0)
        private set
    var streak by mutableIntStateOf(0)
        private set
    var today by mutableIntStateOf(0)
        private set
    /** Bumped whenever stars change, so screens that read them recompose. */
    var version by mutableIntStateOf(0)
        private set
    var lastBelt by mutableStateOf(0)
        private set

    const val DAILY_GOAL = 3

    /** The first look at the file waits for the disk: from a worker, before [init] on the main thread. */
    fun warm(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains("xp")
    }

    /** Read at least once ([init]). */
    var ready by mutableStateOf(false)
        private set

    fun init(context: Context) {
        val c = context.applicationContext
        app = c
        val sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        xp = sp.getInt("xp", 0)
        val day = LocalDate.now().toString()
        val last = sp.getString("day", null)
        streak = sp.getInt("streak", 0)
        today = if (last == day) sp.getInt("today", 0) else 0
        // (a day missed ends the streak)
        if (last != null && last != day && last != LocalDate.now().minusDays(1).toString()) streak = 0
        lastBelt = beltIndex(xp)
        ready = true
        version++
    }

    private fun prefs() = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun stars(skill: String, level: Int): Int { version; return prefs()?.getInt("s_${own(skill, level)}", 0) ?: 0 }

    /**
     * What a level is kept under. In Drop D the low string is another neck: the levels on it have their
     * own stars and best runs, and what is known of its places is its own too.
     */
    private fun own(skill: String, level: Int): String {
        if (Theory.drop == 0) return "${skill}_$level"
        val on = when (val g = DojoData.SKILLS.firstOrNull { it.id == skill }?.levels?.getOrNull(level)?.game) { is Game.Fret -> g.strings; is Game.Neck -> g.strings.takeIf { !g.across }; else -> null }
        return if (on != null && 0 in on && on.size < 4) "${skill}_${level}_d" else "${skill}_$level"
    }
    /** A star in either tuning opens what comes after. */
    private fun cleared(skill: String, level: Int) = stars(skill, level) > 0 || Theory.drop > 0 && (prefs()?.getInt("s_${skill}_$level", 0) ?: 0) > 0
    private fun at(s: Int, f: Int) = if (s == 0 && Theory.drop > 0) "n_0d_$f" else "n_${s}_$f"

    fun starsOf(skill: Skill): Int = skill.levels.indices.sumOf { stars(skill.id, it) }

    fun open(skill: Skill): Boolean = skill.needs.all { (id, lvl) -> cleared(id, lvl) }

    fun levelOpen(skill: Skill, i: Int): Boolean = open(skill) && (i == 0 || cleared(skill.id, i - 1))

    /** The first level without three stars that is open: where OK takes the player. */
    fun next(skill: Skill): Int {
        val i = skill.levels.indices.firstOrNull { levelOpen(skill, it) && stars(skill.id, it) == 0 }
        return i ?: skill.levels.indices.lastOrNull { levelOpen(skill, it) && stars(skill.id, it) < 3 } ?: 0
    }

    /**
     * Where Continue takes the player: the skill played last, at its next level, while it has
     * one without three stars; else the first open skill with a level to play (a new Dojo:
     * Find the note, level 1).
     */
    fun continueAt(): Pair<Skill, Int>? {
        version
        fun playable(s: Skill) = s.levels.isNotEmpty() && open(s) && s.levels.indices.any { levelOpen(s, it) && stars(s.id, it) < 3 }
        val last = prefs()?.getString("last", null)?.let { id -> DojoData.SKILLS.firstOrNull { it.id == id } }
        val s = last?.takeIf { playable(it) } ?: DojoData.SKILLS.firstOrNull { playable(it) } ?: return null
        return s to next(s)
    }

    // the neck, place by place ("n_string_fret": found, quickly, missed)
    private fun place(s: Int, f: Int): List<Int> = prefs()?.getString(at(s, f), null)?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 } ?: listOf(0, 0, 0)
    private fun keep(s: Int, f: Int, v: List<Int>) { prefs()?.edit()?.putString(at(s, f), v.joinToString(","))?.apply() }
    fun foundOnNeck(s: Int, f: Int, fast: Boolean) { val p = place(s, f); keep(s, f, listOf(p[0] + 1, p[1] + if (fast) 1 else 0, p[2])) }
    fun missedOnNeck(s: Int, f: Int) { val p = place(s, f); keep(s, f, listOf(p[0], p[1], p[2] + 1)) }

    /** How well a place on the neck is known: 0 never found, 1 found, 2 found three times over its misses, 3 quickly too. */
    fun knows(s: Int, f: Int): Int {
        version
        val (found, fast, missed) = place(s, f)
        return when {
            found == 0 -> 0
            found - missed < 3 -> 1
            fast < 3 -> 2
            else -> 3
        }
    }

    /** The place among [spots] missed most against its finds, or null when none has been missed more than found. */
    fun weakest(spots: List<Pair<Int, Int>>): Pair<Int, Int>? {
        version
        return spots.map { it to place(it.first, it.second).let { p -> p[2] * 2 - p[0] } }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    /** The delay measured for an output (OutKind's name), ms; null before it was. */
    fun syncMs(kind: String): Int? {
        version
        val p = prefs() ?: return null
        return if (p.contains("sync_$kind")) p.getInt("sync_$kind", 0) else null
    }

    fun setSync(kind: String, ms: Int) {
        prefs()?.edit()?.putInt("sync_$kind", ms)?.apply()
        version++
    }

    fun beltIndex(x: Int = xp) = DojoData.BELTS.indexOfLast { x >= it.from }.coerceAtLeast(0)
    fun belt() = DojoData.BELTS[beltIndex()]
    /** The belt's colour as the bass's neck carries it, from yellow on (the black belt's in gold); null before. */
    fun beltMark(): Color? = if (!ready) null else beltIndex().let { i -> if (i == 0) null else if (i == DojoData.BELTS.lastIndex) Gold else DojoData.BELTS[i].color }
    fun nextBelt() = DojoData.BELTS.getOrNull(beltIndex() + 1)

    /** A lesson finished: its stars (kept if better), the XP, today's count and the streak. */
    class Result(
        val stars: Int, val xp: Int, val firstClear: Boolean, val beltUp: Boolean, val newBest: Boolean,
        /** The level's best stars before this run. */
        val was: Int = 0,
        /** The XP before this run (the belt's bar fills from there). */
        val xpFrom: Int = 0,
        /** Today's lessons and the days in a row after it; -1 when nothing was kept (a demo). */
        val today: Int = -1,
        val streak: Int = -1,
    ) {
        /** Against the player's best run before it: whether it won, in words; null for a first run. */
        var run: Pair<Boolean, String>? = null
    }

    /**
     * The best run of a level, to play against: how accurate, and its steps. A note lesson's are the
     * times its notes were found, in ms of playing; a groove's the points after each note, with [errs]
     * how far each landed from the beat (ms, [MISSED] where none came).
     */
    class Best(val acc: Float, val steps: IntArray, val errs: IntArray = IntArray(0)) {
        /** When it had come [share] (0..1) of the way, ms. */
        fun at(share: Float): Float {
            val k = share.coerceIn(0f, 1f) * steps.size
            val i = k.toInt()
            val from = if (i == 0) 0f else steps[i - 1].toFloat()
            return if (i >= steps.size) steps.last().toFloat() else from + (steps[i] - from) * (k - i)
        }
        /** How much of the way (0..1) it had come after [ms]. */
        fun where(ms: Float): Float {
            val i = steps.indexOfFirst { it > ms }
            if (i < 0) return 1f
            val from = if (i == 0) 0f else steps[i - 1].toFloat()
            // (from note to note as the player goes, in the last quarter second before each: gliding
            // evenly it stood ahead of a player who was in fact ahead of it)
            val k = ((ms - (steps[i] - 250f).coerceAtLeast(from)) / 250f).coerceIn(0f, 1f)
            return (i + k * k * (3f - 2f * k)) / steps.size
        }
        companion object { const val MISSED = 9999 }
    }

    fun best(skill: String, level: Int): Best? {
        val v = prefs()?.getString("run_${own(skill, level)}", null)?.split('|') ?: return null
        fun list(i: Int) = v.getOrNull(i).orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toIntArray()
        return Best(v[0].toFloatOrNull() ?: return null, list(1).takeIf { it.isNotEmpty() } ?: return null, list(2))
    }

    fun keepRun(skill: String, level: Int, b: Best) {
        prefs()?.edit()?.putString("run_${own(skill, level)}", "${b.acc}|${b.steps.joinToString(",")}|${b.errs.joinToString(",")}")?.apply()
    }

    /** The CI's pictures keep demo results (set by its debug broadcast only). */
    @Volatile var demoSaves = false

    /** What a run would earn, kept nowhere (a demo: the Dojo playing itself). */
    fun preview(skill: String, level: Int, stars: Int, bestCombo: Int): Result {
        val before = prefs()?.getInt("s_${own(skill, level)}", 0) ?: 0
        val first = before == 0 && stars > 0
        return Result(stars, gainOf(stars, before, first, bestCombo), first, false, stars > before, was = before, xpFrom = xp)
    }

    /** Practice after a run: a little XP for the work, no stars (they are the level's), not one of the day's lessons. */
    fun drilled(stars: Int, keep: Boolean): Result {
        val from = xp
        val belt = beltIndex()
        if (keep) { xp += DRILL_XP; prefs()?.edit()?.putInt("xp", xp)?.apply(); lastBelt = beltIndex(); version++ }
        return Result(stars, DRILL_XP, false, beltIndex() > belt, false, xpFrom = from)
    }
    private const val DRILL_XP = 15

    private fun gainOf(stars: Int, before: Int, first: Boolean, bestCombo: Int) =
        if (stars == 0) 10 else 20 + 30 * stars + 2 * bestCombo + (if (first) 50 else 0) + (if (stars > before && !first) 25 else 0)

    /**
     * For the CI (through the bass mode's DUMP-protected debug broadcast, never an intent any app
     * can send): `fresh`, `xp:N`, `stars:skill:level:n,...`, `best:...`, `saves` (demo results kept), by `;`.
     */
    fun debug(context: Context, spec: String) {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        for (part in spec.split(';')) {
            val k = part.trim()
            when {
                k == "fresh" -> sp.edit().clear().commit()
                k == "saves" -> demoSaves = true
                // (the other player: they have waited N days; below nought nobody)
                k.startsWith("other:") -> OtherPlayer.debug(context, k.removePrefix("other:").toIntOrNull() ?: 1)
                // (a neck in use, for the pictures: the low strings known, the fifth fret quick, one place weak)
                k == "neck" -> {
                    val ed = sp.edit()
                    for (st in -1..1) for (f in 0..12) ed.putString("n_${st}_$f", if (f == 0 || f == 3 || f == 5) "6,5,0" else if (f < 8) "4,1,0" else "1,0,0")
                    ed.putString("n_1_10", "1,0,3")
                    ed.putString("n_2_0", "4,4,0").putString("n_2_2", "2,0,0").commit()
                }
                // (a best run to play against: `best:skill:level:accuracy:step:notes`, a groove's with `:err`)
                k.startsWith("best:") -> {
                    val f = k.split(':')
                    val n = f.getOrNull(5)?.toIntOrNull() ?: 8
                    val step = f.getOrNull(4)?.toIntOrNull() ?: 600
                    val err = f.getOrNull(6)?.toIntOrNull()
                    if (f.size > 2) sp.edit().putString("run_${f[1]}_${f[2]}", "${f.getOrNull(3) ?: "0.8"}|${(1..n).joinToString(",") { "${it * step}" }}|${if (err == null) "" else (0 until n).joinToString(",") { "${if (it % 2 == 0) err else -err}" }}").commit()
                }
                k.startsWith("xp:") -> sp.edit().putInt("xp", k.removePrefix("xp:").toIntOrNull() ?: 0).commit()
                k.startsWith("stars:") -> {
                    val ed = sp.edit()
                    for (p in k.removePrefix("stars:").split(',')) {
                        val f = p.split(':')
                        if (f.size == 3) ed.putInt("s_${f[0]}_${f[1]}", f[2].toIntOrNull() ?: 0)
                    }
                    ed.commit()
                }
            }
        }
        init(context)
    }

    fun finish(skill: String, level: Int, stars: Int, accuracy: Float, bestCombo: Int): Result {
        val sp = prefs() ?: return Result(stars, 0, false, false, false)
        val before = sp.getInt("s_${own(skill, level)}", 0)
        val first = before == 0 && stars > 0
        val gained = gainOf(stars, before, first, bestCombo)
        val beltBefore = beltIndex()
        val xpFrom = xp
        xp += gained
        val day = LocalDate.now().toString()
        val last = sp.getString("day", null)
        if (last != day) {
            streak = if (last == LocalDate.now().minusDays(1).toString()) streak + 1 else 1
            today = 0
        }
        today++
        sp.edit()
            .putInt("s_${own(skill, level)}", maxOf(before, stars))
            .putInt("xp", xp)
            .putInt("streak", streak)
            .putInt("today", today)
            .putString("day", day)
            .putString("last", skill)
            .putFloat("acc_${skill}_$level", maxOf(sp.getFloat("acc_${skill}_$level", 0f), accuracy))
            .apply()
        version++
        val up = beltIndex() > beltBefore
        lastBelt = beltIndex()
        return Result(stars, gained, first, up, stars > before, was = before, xpFrom = xpFrom, today = today, streak = streak)
    }
}
