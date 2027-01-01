package com.lumera.app.dojo

import kotlin.random.Random

/**
 * Music theory for Bass Dojo, ported from Winter arc's bass branch (src/music-theory.js): spelled
 * notes, intervals, scales, chords, the four-string neck and the question makers. Pure Kotlin, no
 * Android, so it can be tested on its own.
 */
internal object Theory {
    private const val LETTERS = "CDEFGAB"
    private val NATURAL = intArrayOf(0, 2, 4, 5, 7, 9, 11)

    /** Interval = letter steps, semitones. */
    val INTERVALS: Map<String, Pair<Int, Int>> = mapOf(
        "1" to (0 to 0), "b2" to (1 to 1), "2" to (1 to 2), "b3" to (2 to 3), "3" to (2 to 4), "4" to (3 to 5),
        "#4" to (3 to 6), "b5" to (4 to 6), "5" to (4 to 7), "#5" to (4 to 8), "b6" to (5 to 8), "6" to (5 to 9),
        "b7" to (6 to 10), "7" to (6 to 11), "8" to (7 to 12),
    )

    fun semis(iv: String): Int = INTERVALS.getValue(iv).second

    /** A spelled note: letter 0..6, accidental -2..2, octave (C4 = 60). */
    data class Note(val l: Int, val a: Int, val o: Int) {
        val midi: Int get() = 12 * (o + 1) + NATURAL[l] + a
        /** Double sharps and flats as the simpler neighbour (easier to find on the neck). */
        val name: String get() {
            if (kotlin.math.abs(a) != 2) return "${LETTERS[l]}${acc(a)}"
            return pcName(midi)
        }
    }

    private fun acc(a: Int) = when (a) { -1 -> "♭"; 1 -> "♯"; -2 -> "♭♭"; 2 -> "♯♯"; else -> "" }

    fun parse(name: String): Note {
        val m = Regex("^([A-G])(♭|b|♯|#)?(-?\\d)?$").find(name) ?: error("not a note: $name")
        val a = when (m.groupValues[2]) { "♭", "b" -> -1; "♯", "#" -> 1; else -> 0 }
        return Note(LETTERS.indexOf(m.groupValues[1][0]), a, m.groupValues[3].toIntOrNull() ?: 4)
    }

    fun transpose(n: Note, iv: String): Note {
        val (steps, st) = INTERVALS.getValue(iv)
        val total = n.l + steps
        val l = Math.floorMod(total, 7)
        val o = n.o + Math.floorDiv(total, 7)
        val target = n.midi + st
        return Note(l, target - (12 * (o + 1) + NATURAL[l]), o)
    }

    private val SHARP_NAMES = arrayOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B")
    fun pc(midi: Int) = Math.floorMod(midi, 12)
    fun pcName(midi: Int) = SHARP_NAMES[pc(midi)]
    fun hz(midi: Float) = 440.0 * Math.pow(2.0, (midi - 69.0) / 12.0)

    /** 1st, 2nd, 3rd, 4th … 11th, 12th. */
    fun ordinal(n: Int) = "$n" + if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }

    fun degreeLabel(iv: String) = iv.replace("b", "♭").replace("#", "♯")

    // ---------------------------------------------------------------- scales and chords

    class Scale(val id: String, val name: String, val steps: List<String>, val about: String)
    class Chord(val id: String, val name: String, val sym: String, val tones: List<String>, val about: String)

    val SCALES = listOf(
        Scale("major", "Major scale", listOf("1", "2", "3", "4", "5", "6", "7", "8"), "The ground everything else is measured from."),
        Scale("minPent", "Minor pentatonic", listOf("1", "b3", "4", "5", "b7", "8"), "Five notes that always sound right in rock and blues."),
        Scale("minor", "Natural minor", listOf("1", "2", "b3", "4", "5", "b6", "b7", "8"), "Major with a lowered 3, 6 and 7: darker."),
        Scale("majPent", "Major pentatonic", listOf("1", "2", "3", "5", "6", "8"), "Bright and open: country, soul and pop."),
        Scale("mixo", "Mixolydian", listOf("1", "2", "3", "4", "5", "6", "b7", "8"), "Major with a lowered 7: funk over 7 chords."),
        Scale("dorian", "Dorian", listOf("1", "2", "b3", "4", "5", "6", "b7", "8"), "Minor with a raised 6: softer, funk and jazz."),
        Scale("blues", "Blues scale", listOf("1", "b3", "4", "b5", "5", "b7", "8"), "Minor pentatonic plus the blue note, ♭5."),
    ).associateBy { it.id }

    val CHORDS = listOf(
        Chord("maj", "Major", "", listOf("1", "3", "5"), "Root, major third and fifth: bright."),
        Chord("min", "Minor", "m", listOf("1", "b3", "5"), "Root, minor third and fifth: the third one fret closer."),
        Chord("dim", "Diminished", "°", listOf("1", "b3", "b5"), ""),
        Chord("maj7", "Major 7", "maj7", listOf("1", "3", "5", "7"), "Major with a major seventh: soft and dreamy."),
        Chord("dom7", "Dominant 7", "7", listOf("1", "3", "5", "b7"), "Major with a minor seventh: tense, wants to move."),
        Chord("min7", "Minor 7", "m7", listOf("1", "b3", "5", "b7"), "Minor with a minor seventh: smooth, a little jazzy."),
    ).associateBy { it.id }

    /** The chords of a major key. */
    class Degree(val deg: String, val iv: String, val q: String)
    val DIATONIC = listOf(
        Degree("I", "1", "maj"), Degree("ii", "2", "min"), Degree("iii", "3", "min"), Degree("IV", "4", "maj"),
        Degree("V", "5", "maj"), Degree("vi", "6", "min"), Degree("vii°", "7", "dim"),
    ).associateBy { it.deg }

    // ---------------------------------------------------------------- the neck

    /** A four-string bass in standard tuning, the low E first. A five-string's low B is string -1 ([openOf], [stringOf]). */
    val STRING_NAMES = arrayOf("E", "A", "D", "G")
    val STRING_MIDI = intArrayOf(28, 33, 38, 43)
    const val FRETS = 12
    /**
     * The open string as the Dojo writes it. A bass tuned down a half or a whole step keeps its names
     * and its shapes, as its players do: what is written sounds that much lower ([sounding], [written]).
     * Drop D is another neck: its low string is a D.
     */
    fun openOf(s: Int) = if (s < 0) 23 else if (s == 0) STRING_MIDI[0] - drop else STRING_MIDI[s]
    /** A string's letter. */
    fun letterOf(s: Int) = if (s < 0) "B" else if (s == 0 && drop > 0) "D" else STRING_NAMES[s]
    /** A string as it is said: two are called D in Drop D. */
    fun stringOf(s: Int) = if (s == 0 && drop > 0) "low D" else letterOf(s)
    val drop: Int get() = com.lumera.app.jam.MyAxe.bass.tune.low
    private val down: Int get() = com.lumera.app.jam.MyAxe.bass.tune.down
    fun sounding(midi: Int) = midi - down
    fun written(midi: Int) = midi + down
    fun fretMidi(s: Int, f: Int) = openOf(s) + f

    data class Spot(val s: Int, val f: Int) {
        val midi get() = fretMidi(s, f)
        val name get() = pcName(midi)
    }

    fun spotsOf(pc: Int, frets: IntRange = 0..FRETS, strings: List<Int> = listOf(0, 1, 2, 3)): List<Spot> =
        strings.flatMap { s -> frets.filter { f -> pc(fretMidi(s, f)) == pc(pc) }.map { Spot(s, it) } }

    /**
     * The usual one-octave fingering from a root: within four frets of it (one below at most),
     * moving to the next string as soon as a note would fall outside that box.
     */
    fun patternSpots(root: Spot, targets: List<Int>): List<Spot?> = targets.map { m ->
        var found: Spot? = null
        for (st in root.s until 4) {
            val fr = m - openOf(st)
            if (fr >= maxOf(0, root.f - 1) && fr <= root.f + 3) { found = Spot(st, fr); break }
        }
        if (found == null) for (st in 3 downTo 0) {
            val fr = m - openOf(st)
            if (fr in 0..FRETS) { found = Spot(st, fr); break }
        }
        found
    }

    val KEYS = listOf("C", "G", "D", "A", "E", "F", "B♭", "E♭")

    /** A key's note in octave 3, lowered so chords stay between about C3 and C5. */
    fun keyRoot(name: String): Note {
        val n = parse(name + "3")
        return if (n.midi > 57) n.copy(o = n.o - 1) else n
    }

    private fun voiceIn(notes: List<Int>, lo: Int) = notes.map { lo + Math.floorMod(it - lo, 12) }.sorted()

    // ---------------------------------------------------------------- what is asked

    /** One note to play: [pc] to match (any octave), shown as [name]. */
    class Target(val pc: Int, val name: String, val midi: Int, val spot: Spot? = null, val label: String? = null)

    /** A sound to play: at [t] beats, [notes] for [dur] beats on [inst] ("keys" or "bass"). */
    class Play(val t: Float, val notes: List<Int>, val dur: Float, val inst: String, val vel: Float = 0.8f)

    /** One question: the notes to play in order, what to show, what to sound first. */
    class Question(
        val title: String,
        val prompt: String,
        val targets: List<Target>,
        val strings: List<Int> = listOf(0, 1, 2, 3),
        val frets: IntRange = 0..FRETS,
        /** Spots lit on the neck while learning (null: none shown). */
        val map: List<Spot?>? = null,
        val play: List<Play> = emptyList(),
        val gaps: List<String>? = null,
        val key: String? = null,
        val about: String? = null,
        val seconds: Float = 0f,
    )

    private val NATURAL_NAMES = listOf("C", "D", "E", "F", "G", "A", "B")
    private val ALL_NAMES = listOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B")

    /** Find a note on the neck: any spot with the right note counts. */
    fun fretQuestion(r: Random, strings: List<Int>, frets: IntRange, naturals: Boolean, last: Int?): Question {
        var name: String
        var spots: List<Spot>
        do {
            name = (if (naturals) NATURAL_NAMES else ALL_NAMES).random(r)
            spots = spotsOf(parse(name + "4").midi, frets, strings)
        } while (spots.isEmpty() || (last != null && pc(parse(name + "4").midi) == last))
        val where = if (strings.size == 1) " on the ${stringOf(strings[0])} string" else ""
        val pc = pc(parse(name + "4").midi)
        return Question("Find the note", "Play $name$where", listOf(Target(pc, name, spots.first().midi, spots.first())), strings, frets, answerMap(spots))
    }

    private fun answerMap(spots: List<Spot>): List<Spot?> = spots

    /**
     * The whole neck by playing: [learn] in order with the map, then [test] shuffled without it;
     * no two notes in a row share a name, so a ringing string never counts for the next one.
     */
    fun neckTargets(r: Random, strings: List<Int>, all: Boolean, across: Boolean, count: Int?, low: Int = 0): Pair<List<Spot>, List<Spot>> {
        if (across) {
            val picks = listOf("A", "C", "D", "E", "F", "G", "B").shuffled(r).take(count ?: 4).map { pc(parse(it + "4").midi) }
            val test = ArrayList<Spot>()
            for (s in low until 4) for (p in picks) test += Spot(s, Math.floorMod(p - openOf(s), 12))
            return emptyList<Spot>() to test
        }
        val naturals = setOf(0, 2, 4, 5, 7, 9, 11)
        val every = strings.flatMap { s -> (0..FRETS).map { Spot(s, it) } }.filter { all || pc(it.midi) in naturals }
        val learn = if (all) emptyList() else every
        val n = count ?: if (all) 16 else maxOf(10, every.size)
        val test = every.filter { all || it.f != 12 }.shuffled(r).toMutableList()
        while (test.size < n) test += every.random(r)
        val list = test.take(n).toMutableList()
        // swap a repeated note with one that fits in both places
        fun clash(i: Int, x: Spot) = (i > 0 && pc(list[i - 1].midi) == pc(x.midi)) || (i + 1 < list.size && pc(list[i + 1].midi) == pc(x.midi))
        for (i in 1 until list.size) {
            if (pc(list[i].midi) != pc(list[i - 1].midi)) continue
            val j = list.indices.firstOrNull { k -> kotlin.math.abs(k - i) > 1 && !clash(i, list[k]) && !clash(k, list[i]) }
            if (j != null) { val t = list[i]; list[i] = list[j]; list[j] = t }
        }
        return learn to list
    }

    private val STEP_NAMES = mapOf(1 to "half", 2 to "whole", 3 to "1½")

    /** A scale or an arpeggio from a root on the E or A string, played in order from the bottom. */
    // Keys a learner meets first: three sharps or flats at most (C♯ major's E♯ and B♯ never on
    // a first scale). The first level of a skill walks them in this order.
    private val EASY_MAJOR = listOf(0, 7, 5, 2, 10, 9, 3)   // C G F D B♭ A E♭
    private val EASY_MINOR = listOf(9, 4, 2, 7, 11, 0, 6)   // A E D G B C F♯
    private val EASY_MODAL = listOf(9, 2, 4, 7, 0)          // A D E G C

    /** [nth]: the n-th question of a skill's first level, in the easy keys' own order (else at random). */
    fun patternQuestion(r: Random, scales: List<String>?, chords: List<String>?, lastRoot: Int?, nth: Int? = null): Question {
        val id = if (scales != null) scales.random(r) else chords!!.random(r)
        val keys = when {
            id == "mixo" || id == "dorian" || id == "blues" -> EASY_MODAL
            id.startsWith("min") -> EASY_MINOR
            else -> EASY_MAJOR
        }
        var rootPc: Int
        if (nth != null) rootPc = keys[nth % keys.size]
        else do { rootPc = keys.random(r) } while (lastRoot != null && keys.size > 1 && rootPc == pc(lastRoot))
        // its lowest place on the E or A string between frets 1 and 7 (every note has one)
        val s = if (Math.floorMod(rootPc - pc(openOf(0)), 12) in 1..7) 0 else 1
        val f = Math.floorMod(rootPc - pc(openOf(s)), 12)
        val root = fretMidi(s, f)
        val scale = scales?.let { SCALES.getValue(id) }
        val ivs = scale?.steps ?: (CHORDS.getValue(id).tones + "8")
        val name = pcName(root)
        val rootNote = parse(name + "2")
        val targets = ivs.map { root + semis(it) }
        val names = ivs.map { transpose(rootNote, it).name }
        val gaps = if (scale != null) targets.zipWithNext { a, b -> STEP_NAMES[b - a] ?: "${b - a}" } else null
        val title = if (scale != null) "$name ${scale.name.lowercase()}" else "$name${CHORDS.getValue(id).sym} arpeggio"
        val map = patternSpots(Spot(s, f), targets)
        val lo = maxOf(0, f - 2)
        return Question(
            title, "Play it from the bottom up",
            targets.mapIndexed { i, m -> Target(pc(m), names[i], m, map[i], degreeLabel(ivs[i])) },
            frets = lo..minOf(FRETS, lo + 8), map = map, gaps = gaps,
            about = scale?.about ?: CHORDS.getValue(id).about
        )
    }

    private val PROG_DEGS = listOf("I", "ii", "iii", "IV", "V", "vi")

    /**
     * Play by ear: the piano plays four chords in a key (only the key is told), and the bass
     * answers with each chord's root. [bass] puts the root under the piano (easier).
     */
    fun earBassQuestion(r: Random, degs: List<String>, keys: List<String>, bass: Boolean, first: Boolean): Question {
        val key = keys.random(r)
        val root = keyRoot(key)
        val seq = ArrayList<String>()
        do {
            seq.clear()
            for (i in 0 until 4) {
                var d: String
                do {
                    d = if (i == 0 && first) "I" else degs.random(r)
                } while (i > 0 && d == seq[i - 1])
                seq += d
            }
        } while (seq.toSet().size < 3)
        val chords = seq.map { deg ->
            val d = DIATONIC.getValue(deg)
            val note = transpose(root, d.iv)
            val base = root.midi + semis(d.iv)
            Triple(deg, note.name + CHORDS.getValue(d.q).sym, base) to voiceIn(CHORDS.getValue(d.q).tones.map { base + semis(it) }, 55)
        }
        val play = chords.mapIndexed { i, (c, notes) ->
            Play(i * 2f, (if (bass) listOf(36 + Math.floorMod(c.third - 36, 12)) else emptyList()) + notes, 1.85f, "keys", 0.6f)
        }
        return Question(
            "Play by ear", "$key major · play each chord’s root",
            chords.map { (c, _) -> Target(pc(c.third), transpose(root, DIATONIC.getValue(c.first).iv).name, 28 + Math.floorMod(c.third - 28, 12), label = c.first) },
            play = play, key = key
        )
    }

    /**
     * Echo the bass: the key's chord, then a short phrase on the bass; play the same notes. The
     * phrase moves at most [step] places through [pool] and never repeats a note straight away.
     */
    fun echoQuestion(r: Random, pool: List<String>, len: Int, minor: Boolean, anyStart: Boolean, step: Int): Question {
        val key = listOf("C", "D", "E", "F", "G", "A").random(r)
        val rr = 28 + Math.floorMod(parse(key + "2").midi - 28, 12)
        val order = pool.sortedBy { semis(it) }
        fun pcAt(k: Int) = semis(order[k]) % 12
        var idx: MutableList<Int>
        do {
            idx = mutableListOf(if (!anyStart) order.indexOf("1") else r.nextInt(order.size))
            while (idx.size < len) {
                val at = idx.last()
                val next = (maxOf(0, at - step)..minOf(order.size - 1, at + step)).filter { pcAt(it) != pcAt(at) }
                idx += next.random(r)
            }
        } while (len > 3 && idx.map { pcAt(it) }.toSet().size < 3)
        val ivs = idx.map { order[it] }
        val targets = ivs.map { rr + semis(it) }
        val home = parse(key + "2")
        val chord = voiceIn(CHORDS.getValue(if (minor) "min" else "maj").tones.map { rr + semis(it) }, 55)
        val start = 2.5f
        val play = listOf(Play(0f, chord, 1.6f, "keys", 0.5f), Play(0f, listOf(rr), 1.6f, "bass", 0.9f)) +
            targets.mapIndexed { k, m -> Play(start + k, listOf(m), 0.9f, "bass", 1f) }
        val map = patternSpots(if (rr > openOf(1)) Spot(1, rr - openOf(1)) else Spot(0, rr - openOf(0)), targets)
        val used = map.filterNotNull().map { it.f }
        val lo = maxOf(0, (used.minOrNull() ?: 0) - 1)
        return Question(
            "Echo the bass", "Listen, then play it back",
            targets.mapIndexed { i, m -> Target(pc(m), transpose(home, ivs[i]).name, m, map[i], degreeLabel(ivs[i])) },
            frets = lo..minOf(FRETS, maxOf(lo + 5, (used.maxOrNull() ?: 0) + 1)), map = map, play = play,
            key = "$key ${if (minor) "minor" else "major"}"
        )
    }

    // ---------------------------------------------------------------- grooves

    /** Where the notes fall in a bar of four beats. */
    val RHYTHMS = mapOf(
        "quarters" to listOf(0f, 1f, 2f, 3f),
        "eighths" to listOf(0f, 0.5f, 1f, 1.5f, 2f, 2.5f, 3f, 3.5f),
        "rock" to listOf(0f, 1.5f, 2f, 3f),
        "push" to listOf(0f, 0.5f, 1.5f, 2.5f, 3f),
        "motown" to listOf(0f, 0.75f, 1.5f, 2f, 3.5f),
        "halves" to listOf(0f, 2f),
        "rootfive" to listOf(0f, 2f),
    )

    /** How a hit [beat] beats into its bar is counted: "1", "&", "e" and "a". */
    fun countOf(beat: Float): String {
        val b = beat - 4f * kotlin.math.floor(beat / 4f)
        val n = b.toInt()
        return when (((b - n) * 4f + 0.5f).toInt()) { 0 -> "${n + 1}"; 1 -> "e"; 2 -> "&"; else -> "a" }
    }

    /** A groove's chords (roots on the bass), per bar. */
    class GrooveBar(val name: String, val pcs: List<Int>, val labels: List<String>)

    fun chartOf(key: String, degs: List<String>, perBar: List<String>): List<GrooveBar> {
        val root = keyRoot(key)
        return degs.map { deg ->
            val d = DIATONIC.getValue(deg)
            val n = transpose(root, d.iv)
            val name = n.name + CHORDS.getValue(d.q).sym
            val pcs = perBar.map { iv -> pc(n.midi + semis(iv)) }
            GrooveBar(name, pcs, perBar.map { iv -> transpose(n, iv).name })
        }
    }
}
