package com.lumera.app.dojo

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.jam.Jam
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * One lesson being played: the questions, what was heard, the combo and the score. The screen
 * draws its state; [tick] runs every frame with what the ear heard.
 */
internal abstract class Lesson(val skill: Skill, val index: Int, val demo: Boolean, val drill: Drill? = null) {
    /**
     * What a run showed needs work, as something to play: the notes missed (or the scale, the phrase)
     * a few times over, or the groove slower. It has no stars and no best run: those are the level's.
     */
    class Drill(val name: String, val subject: String? = null, val questions: List<Theory.Question> = emptyList(), val shown: Int = 0, val bpm: Float = 0f)

    val level: Level get() = skill.levels[index]
    val name: String get() = drill?.name ?: level.name
    /** What this run says to practise next, once it is over; null when nothing does. */
    val nextDrill: Drill? by lazy(LazyThreadSafetyMode.NONE) { toPractise() }
    protected open fun toPractise(): Drill? = null
    protected val r = Random(SystemClock.uptimeMillis())

    var combo by mutableIntStateOf(0)
        protected set
    var bestCombo by mutableIntStateOf(0)
        protected set
    var points by mutableIntStateOf(0)
        protected set
    /** The last judgement, and when (for its pop). */
    var judge by mutableStateOf<Judge?>(null)
        protected set
    var judgeAt by mutableLongStateOf(0L)
        protected set
    var done by mutableStateOf(false)
        protected set
    var result by mutableStateOf<DojoProgress.Result?>(null)
        protected set

    abstract val accuracy: Float
    /** One note of the run, in order, for the result's strip: how it went, where it lay in time, its name. */
    class Mark(val judge: Judge, val errMs: Float?, val name: String?)
    /** The run note by note, oldest first. */
    open val marks: List<Mark> get() = emptyList()
    /** What the run says to practise (the notes missed most, the bar furthest off the beat), or null. */
    open val practise: String? get() = null
    abstract fun start()
    abstract fun tick(onsets: List<Onset>, notes: List<Heard>)
    open fun key(code: Int): Boolean = false
    /**
     * Left for good. Its page is still on the screen while it fades out, and its loop with it:
     * a tick more there started the click again, and it ticked on through the speakers in every
     * app until the bass was stopped.
     */
    @Volatile var stopped = false
        private set
    open fun stop() { stopped = true }

    /** The player's best run of this level before this one, or null. */
    val best: DojoProgress.Best? = if (drill != null) null else DojoProgress.best(skill.id, index)
    /** This run, step by step, as [DojoProgress.Best] keeps it. */
    protected val steps = ArrayList<Int>()
    /** Ahead of the best run or not, and by how much in words; null before the first note or with no run to beat. */
    var lead by mutableStateOf<Pair<Boolean, String>?>(null)
        protected set
    protected open val errs: List<Int> get() = emptyList()
    /** What the run says against the best one before it: whether it beat it, in words. */
    protected abstract fun against(b: DojoProgress.Best): Pair<Boolean, String>

    /** A wrong note right on the beat is half a groove's note; where the note itself is asked it is nothing. */
    protected open val wrongPays: Boolean get() = true

    protected fun judged(j: Judge) {
        judge = j
        judgeAt = SystemClock.uptimeMillis()
        if (j == Judge.Miss || j == Judge.Wrong) {
            combo = 0
            DojoSound.play(DojoSound.Fx.Miss)
        } else {
            combo++
            bestCombo = maxOf(bestCombo, combo)
            DojoSound.hit(combo, j == Judge.Perfect)
        }
        points += if (j == Judge.Wrong && !wrongPays) 0 else j.points + (if (j.points > 0) minOf(combo, 20) * 5 else 0)
    }

    open fun starsFor(a: Float): Int = when {
        a >= 0.95f -> 3
        a >= 0.8f -> 2
        a >= 0.6f -> 1
        else -> 0
    }

    protected fun finish() {
        if (done) return
        stop()
        val a = accuracy
        val s = starsFor(a)
        val run = best?.let { against(it) }
        // (a demo, the Dojo playing itself with no sound card, earns nothing: it shows what it would)
        result = if (drill != null) DojoProgress.drilled(s, keep = !demo || DojoProgress.demoSaves)
        else if (demo && !DojoProgress.demoSaves) DojoProgress.preview(skill.id, index, s, bestCombo)
        else {
            if (steps.isNotEmpty() && (best == null || run?.first == true)) DojoProgress.keepRun(skill.id, index, DojoProgress.Best(a, steps.toIntArray(), errs.toIntArray()))
            DojoProgress.finish(skill.id, index, s, a, bestCombo)
        }
        result?.run = run
        android.util.Log.i("BassDojo", "result ${skill.id} ${index + 1}: $s stars, ${(a * 100).toInt()} %, combo $bestCombo, +${result?.xp} XP${if (result?.beltUp == true) ", new belt" else ""}")
        done = true
    }

    /** Engine frames in [ms] from now. */
    protected fun framesIn(ms: Float): Long = Jam.frame() + (ms * Jam.sampleRate() / 1000f).toLong()
}

/**
 * The note lessons: find a note, the whole neck, scales and arpeggios, play by ear, echo. Each
 * question is a few notes to play in order; a wrong note is shown and the same note asked again.
 */
internal class NoteLesson(skill: Skill, index: Int, demo: Boolean, drill: Drill? = null) : Lesson(skill, index, demo, drill) {
    enum class Phase { Ready, Listen, Play, Between }

    val questions = ArrayList<Theory.Question>()
    /** Questions that show the map (learning) before those from memory. */
    private val learnCount: Int
    var q by mutableIntStateOf(0)
        private set
    var t by mutableIntStateOf(0)
        private set
    var phase by mutableStateOf(Phase.Ready)
        private set
    /** The last note played that wasn't the one asked (shown on the neck and in words). */
    var wrong by mutableStateOf<Heard?>(null)
        private set
    var wrongAt by mutableLongStateOf(0L)
        private set
    /** Notes played right in this question, in order (lit on the neck). */
    val played = mutableStateListOf<Int>()
    var hits by mutableIntStateOf(0)
        private set
    var misses by mutableIntStateOf(0)
        private set
    /** For the timed level: how much of this note's time is left, 1..0. */
    var clock by mutableFloatStateOf(1f)
        private set
    private var askedAt = 0L
    var phaseAt = 0L
        private set
    private var missedThis = false
    /** This very note was missed once already (its mark on the result's strip). */
    private var slipped = false
    private val log = ArrayList<Mark>()

    /** The string just plucked, as the neck swings it: which, from which fret, how loud (dB), right or not. */
    class Swing(val string: Int, val fret: Int, val at: Long, val db: Float, val right: Boolean)
    var swing by mutableStateOf<Swing?>(null)
        private set

    /** Where on the neck that note was: the place asked for if it is that note, else the lowest one in play. */
    private fun swung(n: Heard, right: Boolean) {
        val qq = question ?: return
        val asked = target?.spot?.takeIf { it.midi == n.midi }
        val at = asked?.let { it.s to it.f } ?: Neck.all
            .filter { qq.strings.size != 1 || it == qq.strings[0] }
            .map { it to n.midi - Theory.openOf(it) }.filter { it.second in 0..Theory.FRETS }
            .minByOrNull { it.second } ?: return
        swing = Swing(at.first, at.second, SystemClock.uptimeMillis(), n.db, right)
        // (the neck learnt: what the player finds, and how fast, place by place)
        if (asked != null || qq.strings.size == 1) if (!demo || DojoProgress.demoSaves) {
            if (right) DojoProgress.foundOnNeck(at.first, at.second, SystemClock.uptimeMillis() - askedAt < 2_000)
        }
    }
    override val marks: List<Mark> get() = log
    override val wrongPays: Boolean get() = false

    // ---- against the player's own best run
    /** Time spent playing (the phrases heard and the pauses between left out), ms. */
    private var playMs = 0f
    private var lastTick = 0L
    private val total: Int by lazy { questions.sumOf { it.targets.size }.coerceAtLeast(1) }
    /**
     * Where the best run's light stands on the way, 0..1 (-1 with none): from the player's own place by
     * just as much as the words say. Moved from note to note of its own, it stood on the end of the
     * player's bar beside "0.4 s ahead", critic round 20.
     */
    var ghost by mutableFloatStateOf(-1f)
        private set
    /** How far the best run had come after as long, note by note. */
    private var bestAt = -1f
    private var leadMs = 0f
    /** Which note of this question the best run had come to by now (-1: not in it). */
    val ghostNote: Int get() {
        if (bestAt < 0f) return -1
        val before = questions.take(q).sumOf { it.targets.size }
        val at = (bestAt * total).toInt() - before
        return if (at in 0 until (question?.targets?.size ?: 0)) at else -1
    }

    private fun stepDone() {
        steps += playMs.roundToInt()
        val b = best ?: return
        leadMs = b.at(steps.size / total.toFloat()) - playMs
        say(leadMs)
    }
    private var said = Int.MIN_VALUE
    /** [ms] ahead of the best run (below nought: behind it), in words that change a tenth of a second at a time. */
    private fun say(ms: Float) {
        val tenth = (ms / 100f).toInt()
        if (tenth == said) return
        said = tenth
        lead = (tenth >= 0) to if (tenth == 0) "Level with your best" else "%.1f s %s your best".format(java.util.Locale.US, abs(tenth) / 10f, if (tenth > 0) "ahead of" else "behind")
    }

    override fun against(b: DojoProgress.Best): Pair<Boolean, String> {
        // (by the race itself, a slip and its second in it: judged by accuracy, the card said "your
        // best run yet" over a race just lost)
        val quicker = b.steps.last() - (steps.lastOrNull() ?: 0)
        fun sec(ms: Int) = "%.1f s".format(java.util.Locale.US, abs(ms) / 1000f)
        return if (quicker > 0) true to "Your best run yet · ${sec(quicker)} faster" else false to "Your best still stands · ${sec(quicker)} ahead of this one"
    }
    private var demoQueued = -1
    val game = level.game
    val bpm = 92f

    init {
        val g = game
        var last: Int? = null
        if (drill != null) questions += drill.questions
        else when (g) {
            is Game.Fret -> repeat(8) {
                val qq = Theory.fretQuestion(r, Neck.of(g.strings), g.frets, g.naturals, last)
                last = qq.targets.first().pc
                questions += qq
            }
            is Game.Neck -> {
                val (learn, test) = Theory.neckTargets(r, Neck.of(g.strings), g.all, g.across, null, Neck.low)
                // (the learning pass is a short walk up the string with the map; then from memory)
                val walk = learn.filter { it.f <= 12 }.take(8)
                for (s in walk) questions += neckQuestion(s, true, g.seconds)
                for (s in test.take(if (g.across) 4 * Neck.count else 10)) questions += neckQuestion(s, false, g.seconds)
            }
            is Game.Pattern -> {
                var lastRoot: Int? = null
                repeat(4) {
                    val qq = Theory.patternQuestion(r, g.scales, g.chords, lastRoot, nth = if (index == 0) it else null)
                    lastRoot = qq.targets.first().midi
                    questions += qq
                }
            }
            is Game.EarBass -> repeat(4) { questions += Theory.earBassQuestion(r, g.degs, g.keys, g.bass, g.first) }
            is Game.Echo -> repeat(4) { questions += Theory.echoQuestion(r, g.pool, g.len, g.minor, g.anyStart, g.step) }
            else -> {}
        }
        learnCount = if (drill != null) drill.shown else when (g) {
            is Game.Neck -> questions.count { it.map != null }
            is Game.Pattern -> 1
            else -> 0
        }
    }

    private fun neckQuestion(s: Theory.Spot, learn: Boolean, seconds: Float) = Theory.Question(
        "Whole neck", "Play ${s.name} on the ${Theory.stringOf(s.s)} string",
        listOf(Theory.Target(Theory.pc(s.midi), s.name, s.midi, s)), listOf(s.s), 0..Theory.FRETS,
        map = if (learn) listOf(s) else null, seconds = seconds
    )

    /** How long a wrong note is shown (longer only for the CI's pictures, the jam debug's bannerhold). */
    val wrongMs: Long get() = maxOf(2_400L, com.lumera.app.jam.JamWidgets.ciHoldMs)

    val question: Theory.Question? get() = questions.getOrNull(q)
    val target: Theory.Target? get() = question?.targets?.getOrNull(t)
    /** Whether the neck shows where the notes are (learning) or not (from memory). */
    val showMap: Boolean get() = q < learnCount || (game is Game.Fret && phase == Phase.Between)
    val listens: Boolean get() = phase == Phase.Play

    /** The notes right the first time, of all asked: "7 of 8 right" is 88 %, one figure and one sum. */
    override val accuracy: Float get() = if (log.isEmpty()) 0f else log.count { it.judge != Judge.Miss && it.judge != Judge.Wrong } / log.size.toFloat()

    /** The questions with a slip in them. */
    private val slips = LinkedHashSet<Int>()

    override fun toPractise(): Drill? {
        val at = slips.map { questions[it] }
        if (at.isEmpty()) return null
        fun Theory.Question.with(map: List<Theory.Spot?>?) = Theory.Question(title, prompt, targets, strings, frets, map, play, gaps, key, about, 0f)
        if (at.first().targets.size > 1) {
            // a scale or an arpeggio: once with its map, twice from memory; a phrase or a row of
            // chords: the same one again
            val q = at.first()
            return if (game is Game.Pattern) Drill("Practise ${q.title}", q.title, listOf(q, q, q), shown = 1) else Drill("Practise that one", null, listOf(q, q))
        }
        // one note, or two: each shown once, then found again between others, never the same twice in
        // a row (a string still ringing would answer for it)
        fun pc(q: Theory.Question) = q.targets[0].pc
        val miss = at.sortedByDescending { q -> missed.entries.firstOrNull { it.key.startsWith(q.targets[0].name) }?.value ?: 0 }.distinctBy { pc(it) }.take(2)
        val others = questions.filter { q -> miss.none { pc(it) == pc(q) } }.distinctBy { pc(it) }
        if (others.isEmpty()) return null
        val out = ArrayList<Theory.Question>()
        for (q in miss) out += q.with(q.map ?: q.targets[0].spot?.let { listOf(it) })
        repeat(3) { i -> out += others[i % others.size].with(null); for (q in miss) if (miss.size == 1 || i < 2) out += q.with(null) }
        if (miss.size == 2) out.removeAt(out.lastIndex)
        return Drill("Practise " + miss.joinToString(" and ") { it.targets[0].name }, miss.joinToString(" and ") { it.targets[0].name }, out, shown = miss.size)
    }

    /** Each note missed, said with its place where the lesson knows it, and how often. */
    private val missed = LinkedHashMap<String, Int>()

    private fun missedNow() {
        val tg = target ?: return
        slips += q
        val sp = tg.spot
        // (the place only where the level asks for one string, and then with its fret: "A on the E
        // string, fret 5"; where any string counts, the note alone, or the tip named a string the
        // lesson never asked for, round 14)
        val one = question?.strings?.size == 1
        val k = if (sp != null && one && (game is Game.Fret || game is Game.Neck)) "${tg.name} on the ${Theory.stringOf(sp.s)} string, ${if (sp.f == 0) "open" else "fret ${sp.f}"}" else tg.name
        missed[k] = (missed[k] ?: 0) + 1
    }

    override val practise: String?
        get() = missed.entries.sortedByDescending { it.value }.take(2).takeIf { it.isNotEmpty() }
            // (with how often: "Practise: B" alone said nothing of why, round 15)
            ?.joinToString(" · ", prefix = "Practise: ") { (k, n) -> "$k, missed ${if (n == 1) "once" else if (n == 2) "twice" else "$n times"}" }

    override fun start() {
        phase = Phase.Ready
        phaseAt = SystemClock.uptimeMillis()
        early = false
    }

    /** OK or a pluck on the opening page: it starts at once, not when its own moment is over. */
    private var early = false
    /** Where in the engine's time the first question was asked: the pluck that started it is no answer. */
    private var from = 0L
    /** How far the opening page's moment has come, 0..1. */
    fun readyAt(): Float = ((SystemClock.uptimeMillis() - phaseAt) / READY_MS.toFloat()).coerceIn(0f, 1f)

    private fun ask() {
        val qq = question ?: return finish()
        t = 0
        played.clear()
        wrong = null
        missedThis = false
        slipped = false
        if (qq.play.isNotEmpty()) {
            phase = Phase.Listen
            phaseAt = SystemClock.uptimeMillis()
            DojoSound.perform(qq.play, bpm) {
                if (phase == Phase.Listen) toPlay()
            }
        } else toPlay()
    }

    private fun toPlay() {
        phase = Phase.Play
        phaseAt = SystemClock.uptimeMillis()
        askedAt = phaseAt
        clock = 1f
    }

    override fun tick(onsets: List<Onset>, notes: List<Heard>) {
        val now = SystemClock.uptimeMillis()
        if (phase == Phase.Play && lastTick > 0L) {
            playMs += (now - lastTick).coerceAtMost(500L)
            best?.let {
                bestAt = it.where(playMs)
                // (the best run is past the note still asked: the words turn as its light goes by.
                // They stood at "0.5 s ahead" under a light far in front, critic round 19)
                if (steps.isNotEmpty() && steps.size < total) { val left = it.at((steps.size + 1f) / total) - playMs; if (left < 0f) { leadMs = left; say(left) } }
                val want = (steps.size / total.toFloat() - leadMs / it.steps.last().coerceAtLeast(1)).coerceIn(0f, 1f)
                ghost = if (ghost < 0f) want else ghost + (want - ghost) * (1f - kotlin.math.exp(-(now - lastTick).coerceAtMost(100L) / 90f))
            }
        }
        lastTick = now
        when (phase) {
            // (a question that is played waits for its sounds, decoded anew once the Dojo has
            // been left a while: the first of them was silence, the speed critic, round 24)
            Phase.Ready -> {
                val waited = now - phaseAt
                if (!demo && waited > 250 && onsets.isNotEmpty()) early = true
                if ((waited > READY_MS || early) && (DojoSound.loaded || waited > 5_000)) { from = Jam.frame(); ask() }
            }
            Phase.Between -> if (now - phaseAt > 750) { q++; if (q >= questions.size) finish() else ask() }
            Phase.Listen -> {}
            Phase.Play -> {
                if (demo) autoplay()
                for (n in notes) if (n.frame >= from) heard(n)
                val qq = question
                if (phase == Phase.Play && qq != null && qq.seconds > 0f) {
                    clock = 1f - (now - askedAt) / (qq.seconds * 1000f)
                    if (clock <= 0f) {
                        // out of time: a miss, and on to the next
                        misses++
                        missedNow()
                        log += Mark(Judge.Miss, null, target?.name)
                        judged(Judge.Miss)
                        stepDone()
                        phase = Phase.Between
                        phaseAt = now
                    }
                }
            }
        }
    }

    private fun heard(n: Heard) {
        val tg = target ?: return
        if (Theory.pc(n.midi) == tg.pc) {
            swung(n, true)
            played += n.midi
            hits++
            val fast = SystemClock.uptimeMillis() - askedAt < 3_000
            val how = if (!missedThis && fast) Judge.Perfect else Judge.Nice
            log += Mark(if (slipped) Judge.Wrong else how, null, tg.name)
            slipped = false
            judged(how)
            stepDone()
            wrong = null
            askedAt = SystemClock.uptimeMillis()
            if (t + 1 >= (question?.targets?.size ?: 0)) {
                phase = Phase.Between
                phaseAt = SystemClock.uptimeMillis()
            } else t++
        } else {
            // (the note just asked for before this one, still ringing or played again: not wrong)
            if (t > 0 && Theory.pc(n.midi) == question?.targets?.getOrNull(t - 1)?.pc) return
            swung(n, false)
            tg.spot?.takeIf { question?.strings?.size == 1 && (!demo || DojoProgress.demoSaves) }?.let { DojoProgress.missedOnNeck(it.s, it.f) }
            misses++
            // (in the race a slip costs a second: guessing is never the quick way)
            playMs += SLIP_MS
            missedNow()
            missedThis = true
            slipped = true
            wrong = n
            wrongAt = SystemClock.uptimeMillis()
            judged(Judge.Wrong)
            android.util.Log.i("BassDojo", "wrong ${Theory.pcName(n.midi)}, asked ${target?.name}")
        }
    }

    /** The demo plays the answers itself (with one slip, so the picture shows what a miss does). */
    private fun autoplay() {
        if (demoQueued == q * 100 + t) return
        demoQueued = q * 100 + t
        val tg = target ?: return
        val slip = q == 2 && t == 0 && drill == null
        val gap = if ((question?.targets?.size ?: 1) > 1) 520f else 1_100f
        if (slip) Jam.testNote(Theory.sounding(tg.midi + 2).toFloat(), framesIn(gap))
        // (after the slip, a moment to see what a wrong note does before the right one comes)
        Jam.testNote(Theory.sounding(tg.midi).toFloat(), framesIn(if (slip) gap + (wrongMs - 200L).toFloat() else gap))
    }

    override fun key(code: Int): Boolean {
        if (phase == Phase.Ready && (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            early = true
            return true
        }
        // Up (or play/pause) plays the question again
        if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY) {
            val qq = question ?: return false
            if (qq.play.isNotEmpty() && phase == Phase.Play) {
                DojoSound.perform(qq.play, bpm * 0.85f)
                return true
            }
        }
        return false
    }

    override fun stop() { super.stop(); DojoSound.stop(); if (demo) Jam.testClear() }

    private companion object {
        const val READY_MS = 1_600L
        const val SLIP_MS = 1_000f
    }
}

/**
 * The groove lessons: the engine's click, one bar to count in, then hits judged against the
 * click to the millisecond (the sound card's round trip taken out). In Root grooves each hit
 * must also be the chord's root (or fifth).
 */
internal class GrooveLesson(skill: Skill, index: Int, demo: Boolean, drill: Drill? = null) : Lesson(skill, index, demo, drill) {
    class Hit(val beat: Float, val pc: Int?, val label: String?, val chord: String?) {
        var judge by mutableStateOf<Judge?>(null)
        var errMs by mutableFloatStateOf(0f)
        var onset = -1L
    }

    val bpm: Float
    val bars: Int
    val hits = ArrayList<Hit>()
    /** The bars' chords (Root grooves) or null. */
    val chart: List<Theory.GrooveBar>?
    var beatNow by mutableFloatStateOf(-1f)
        private set
    var started by mutableStateOf(false)
        private set
    /** Average timing of the hits, ms (positive: late). */
    var meanMs by mutableFloatStateOf(0f)
    /** How far the notes' timing spread round that mean (ms, one standard deviation). */
    var spreadMs by mutableFloatStateOf(0f)
        private set
    private var startAt = 0L
    private var lastKick = 0L

    /** The lesson can't start: the engine isn't playing (the screen says why). */
    var waiting by mutableStateOf(false)
        private set
    /** The sound card went part way through (a cable pulled): the groove is played anew once it is back. */
    var lost by mutableStateOf(false)
        private set
    private val leak = ClickLeak()
    /** The sound card's adapter leaks the click into its input (left out; the screen says so). */
    var leaking by mutableStateOf(false)
        private set
    /** Which opening of the engine the groove runs on ([Jam.runs]). */
    private var run = 0
    private var queued = false
    private var counted = -1
    private var barSaid = 0

    init {
        when (val g = level.game) {
            is Game.Groove -> {
                // (slow for the CI's picture of the count-in: at 90 it was over before the emulator showed it)
                bpm = if (com.lumera.app.jam.JamWidgets.ciHoldMs > 0L) 40f else drill?.bpm ?: g.bpm; bars = g.bars; chart = null
                val pat = Theory.RHYTHMS.getValue(g.pattern)
                for (b in 0 until bars) for (h in pat) hits += Hit(4f + b * 4 + h, null, null, null)
            }
            is Game.Roots -> {
                val ch = Theory.chartOf(g.key, g.degs + g.degs, g.perBar)
                bpm = drill?.bpm ?: g.bpm; bars = g.degs.size * 2; chart = ch
                for (b in 0 until bars) {
                    val bar = ch[b]
                    g.hits.forEachIndexed { i, h ->
                        // (the bar's notes over its hits: root first, then the fifth from the middle)
                        val k = if (g.perBar.size > 1) (i * g.perBar.size / g.hits.size) else 0
                        hits += Hit(4f + b * 4 + h, bar.pcs[k], bar.labels[k], bar.name)
                    }
                }
            }
            else -> { bpm = 90f; bars = 4; chart = null }
        }
    }

    val lastBeat: Float get() = 4f + bars * 4

    // ---- against the player's own best run: the points so far, and where each of its notes landed
    private fun stepDone() {
        steps += points
        val b = best?.takeIf { it.steps.size == hits.size } ?: return
        val was = b.steps[(steps.size - 1).coerceIn(0, b.steps.lastIndex)]
        lead = (points >= was) to if (points == was) "Level with your best" else "${abs(points - was)} points ${if (points > was) "ahead of" else "behind"} your best"
    }
    /** What bar [i] (from nought) won on the best run's same bar, in points; null until it is over, or with no run to beat. */
    fun barWon(i: Int): Int? {
        val b = best?.takeIf { it.steps.size == hits.size } ?: return null
        val per = hits.size / bars
        val end = per * (i + 1) - 1
        if (steps.size <= end) return null
        fun got(at: (Int) -> Int) = at(end) - if (i == 0) 0 else at(per * i - 1)
        return got { steps[it] } - got { b.steps[it] }
    }
    /** Slower, until it sits: a groove is learnt under its tempo, then brought back up to it. */
    override fun toPractise(): Drill? {
        if (starsFor(accuracy) >= 3) return null
        val to = ((bpm * 0.85f) / 2f).roundToInt() * 2f
        return if (to < 50f) null else Drill("Slower · ${to.roundToInt()} BPM", bpm = to)
    }

    /** How far off the beat the best run's note [i] was, ms; null where it missed it or there is none. */
    fun bestErr(i: Int): Float? = best?.errs?.takeIf { it.size == hits.size }?.getOrNull(i)?.takeIf { it != DojoProgress.Best.MISSED }?.toFloat()
    override val errs: List<Int> get() = hits.map { if (it.onset >= 0 && it.judge != Judge.Miss && it.judge != Judge.Wrong) it.errMs.roundToInt() else DojoProgress.Best.MISSED }
    override fun against(b: DojoProgress.Best): Pair<Boolean, String> {
        // (by the points, as each bar is)
        val more = points - (b.steps.lastOrNull() ?: 0)
        return if (more > 0) true to "Your best run yet · $more points more" else if (more == 0) false to "As good as your best, to the point" else false to "Your best still stands · ${-more} points more"
    }

    override val marks: List<Mark> get() = hits.map { h -> Mark(h.judge ?: Judge.Miss, if (h.onset >= 0) h.errMs else null, null) }

    override val practise: String?
        get() {
            // by bar: its notes missed, and how far its notes were off the beat on average
            val byBar = hits.groupBy { ((it.beat - 4f) / 4f).toInt() + 1 }
            val missedBar = byBar.maxByOrNull { (_, hs) -> hs.count { it.judge == Judge.Miss } }
            val nMissed = missedBar?.value?.count { it.judge == Judge.Miss } ?: 0
            if (nMissed > 0) return "Tip · bar ${missedBar!!.key} needs another go: ${if (nMissed == 1) "a note" else "$nMissed notes"} missed"
            val off = byBar.mapValues { (_, hs) -> hs.filter { it.judge != null && it.judge != Judge.Miss }.map { it.errMs }.takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: 0f }
            val worst = off.maxByOrNull { abs(it.value) } ?: return null
            return if (abs(worst.value) >= 15f) "Tip · bar ${worst.key} ran ${abs(worst.value).roundToInt()} ms ${if (worst.value > 0) "late" else "early"}" else null
        }
    /** Notes played where the groove has none (muted strums between the beats count too). */
    var extras by mutableIntStateOf(0)
        private set
    override val accuracy: Float get() = if (hits.isEmpty()) 0f else hits.sumOf { it.judge?.points ?: 0 } / (100f * (hits.size + extras))

    override fun starsFor(a: Float): Int = when {
        a >= 0.9f -> 3
        a >= 0.75f -> 2
        a >= 0.55f -> 1
        else -> 0
    }

    override fun start() {
        startAt = SystemClock.uptimeMillis()
        // (the output's measured delay: the demo bass plays on the engine's own clock, none)
        DojoClick.shiftFrames = if (demo) 0L else DojoSync.shiftFrames()
        DojoClick.start(bpm)
    }

    private val windowMs: Float get() = minOf(140f, 60_000f / bpm * 0.3f)

    /** How loud the notes played on the groove were (dB). */
    private val hitDb = ArrayList<Float>()

    /**
     * A sound far quieter than the notes played (18 dB under their median): a string ringing on
     * by itself, a hand brushing it, not a note played between the beats.
     */
    private fun ghost(db: Float): Boolean {
        if (hitDb.size < 2) return false
        val s = hitDb.sorted()
        return db < s[s.size / 2] - 18f
    }

    override fun tick(onsets: List<Onset>, notes: List<Heard>) {
        if (stopped) return
        // (the engine stopped under it: the click's clock stands still, and so did the lane, with
        // no word of why)
        if (started && !Jam.live) { lost = true; waiting = true; return }
        // (or opened anew under it, faster than this could see it gone: the click's clock starts
        // from nothing then, and the notes still to come were judged against it)
        if (started && run != Jam.runs) { lost = true; waiting = true; return }
        if (lost) return
        val b = DojoClick.beatNow()
        if (b == null) {
            // no click yet: the engine isn't playing (no card, a card still starting, a failure).
            // Said after a moment; once it plays, the click starts from beat one.
            val now = SystemClock.uptimeMillis()
            if (now - startAt > 2_500) waiting = true
            if (Jam.live && now - startAt > 1_500 && now - lastKick > 2_000) { lastKick = now; DojoClick.start(bpm) }
            return
        }
        waiting = false
        if (!started) { started = true; run = Jam.runs }
        beatNow = b
        val sr = Jam.sampleRate()
        if (demo && !queued) queueDemo()
        // the count-in's numbers tick with the click
        val c = b.toInt()
        if (c != counted && c in 0..3) { counted = c; android.util.Log.i("BassDojo", "groove count ${c + 1}") }
        // (each bar as it starts, for the pictures)
        if (b >= 4f) {
            val bar = ((b - 4f) / 4f).toInt() + 1
            if (bar != barSaid && bar <= bars) { barSaid = bar; android.util.Log.i("BassDojo", "groove bar $bar") }
        }
        for (o in onsets) {
            // the click leaking back through a headset adapter is not a pluck
            val period0 = (DojoClick.periodFrames() ?: 0.0).toFloat().coerceAtLeast(1f)
            val oBeat = b - (Jam.frame() - o.frame) / period0
            if (!demo && oBeat < 3.7f) { if (leak.countIn(o, sr.toFloat())) { leaking = leak.leaking; continue } }
            else if (!demo && leak.isClick(o, sr.toFloat())) continue
            var best: Hit? = null
            var bestMs = Float.MAX_VALUE
            for (h in hits) {
                if (h.judge != null) continue
                val f = DojoClick.frameOf(h.beat) ?: continue
                val ms = (o.frame - f) * 1000f / sr
                if (abs(ms) < abs(bestMs)) { bestMs = ms; best = h }
            }
            val h = best
            if (h == null || abs(bestMs) > windowMs) {
                // nothing to hit here: an extra note, unless it is near a hit already played (a
                // pluck's own buzz) or outside the groove (the count-in, after the end)
                val period = (DojoClick.periodFrames() ?: 0.0).toFloat().coerceAtLeast(1f)
                val atBeat = b - (Jam.frame() - o.frame) / period
                val nearPlayed = hits.any { it.onset >= 0 && abs(it.onset - o.frame) < windowMs * sr / 1000f }
                if (!nearPlayed && atBeat > 3.7f && atBeat < lastBeat + 0.3f && !ghost(o.db)) extras++
                continue
            }
            h.errMs = bestMs
            h.onset = o.frame
            hitDb.add(o.db)
            val j = when {
                abs(bestMs) <= 25f -> Judge.Perfect
                abs(bestMs) <= 50f -> Judge.Great
                else -> Judge.Good
            }
            h.judge = j
            judged(j)
            stepDone()
            val got = hits.filter { it.judge != null && it.judge != Judge.Miss }
            meanMs = if (got.isEmpty()) 0f else got.map { it.errMs }.average().toFloat()
            spreadMs = if (got.size < 2) 0f else kotlin.math.sqrt(got.map { (it.errMs - meanMs) * (it.errMs - meanMs) }.average()).toFloat()
        }
        // the root's pitch, once the tuner has it
        if (chart != null) for (n in notes) {
            val h = hits.firstOrNull { it.onset >= 0 && abs(it.onset - n.frame) < sr * 0.03f } ?: continue
            if (h.pc != null && Theory.pc(n.midi) != h.pc && h.judge != Judge.Wrong) {
                h.judge = Judge.Wrong
                judged(Judge.Wrong)
            }
        }
        // what went by unplayed
        for (h in hits) {
            if (h.judge != null) continue
            val f = DojoClick.frameOf(h.beat) ?: continue
            if (Jam.frame() - f > windowMs * sr / 1000f) { h.judge = Judge.Miss; judged(Judge.Miss); stepDone() }
        }
        if (b > lastBeat + 1f) finish()
    }

    /** The demo plays the groove itself, a little human: mostly within a few ms, a few late. */
    private fun queueDemo() {
        queued = true
        hits.forEachIndexed { i, h ->
            val f = DojoClick.frameOf(h.beat) ?: return@forEachIndexed
            val jitter = when (i % 7) { 3 -> 34f; 5 -> -18f; else -> (r.nextFloat() - 0.5f) * 16f }
            val midi = h.pc?.let { 28 + Math.floorMod(it - 28, 12) } ?: 33
            Jam.testNote(Theory.sounding(midi).toFloat(), f + (jitter * Jam.sampleRate() / 1000f).toLong())
        }
    }

    override fun stop() { super.stop(); DojoClick.stop(); if (demo) Jam.testClear() }
}

/**
 * Tune up: the bass's own strings (four or five), each one done when it has been in tune for 0.6 s. The pitch read
 * wavers a few cents on a real string (and more as it fades), so the needle follows a smoothed
 * reading, "in tune" holds from 4 cents in to 6 cents out, and a moment's slip (under 0.25 s)
 * neither stops nor restarts the count.
 */
internal class Tuner(val demo: Boolean) {
    /** The first string's number on the neck: -1 with a low B. */
    val low = Neck.low
    val strings: IntArray = com.lumera.app.jam.MyAxe.open(false)
    val tuned = mutableStateListOf(*Array(strings.size) { false })
    /** (the tuner says what sounds: E♭ on a bass half a step down) */
    private val names = com.lumera.app.jam.MyAxe.names(false)
    fun name(i: Int) = names[i]
    var string by mutableIntStateOf(-1)
        private set
    var cents by mutableFloatStateOf(0f)
        private set
    /** The string in tune right now (with its hysteresis). */
    var inTune by mutableStateOf(false)
        private set
    /** How far the string in tune is through its 0.6 s, 0 to 1. */
    var hold by mutableFloatStateOf(0f)
        private set
    /** The string is ringing now (false a moment after it fades: the needle has nothing to say). */
    var heard by mutableStateOf(false)
        private set
    var allAt by mutableLongStateOf(0L)
        private set
    /** A string was heard within the last 1.5 s: a stray note now is its fading partial, not a new one. */
    var recent by mutableStateOf(false)
        private set
    private var heardAt = 0L
    private var held = 0L
    private var lastAt = 0L
    private var slipSince = 0L
    private var queued = false
    private var pluck = -1L

    /** A string as it is said: in Drop D two of them are a D. */
    fun said(i: Int) = if (i == -low && Theory.drop > 0) "low ${name(i)}" else name(i)

    fun tick() {
        if (demo && !queued) {
            queued = true
            val sr = Jam.sampleRate()
            // (the demo plucks each open string, a little sharp first, then in tune)
            var at = Jam.frame() + (sr * 0.8f).toLong()
            for (m in strings) {
                Jam.testNote(m + 0.22f, at); at += (sr * 1.4f).toLong()
                Jam.testNote(m.toFloat(), at); at += (sr * 4.0f).toLong()
            }
        }
        val now = SystemClock.uptimeMillis()
        // (the time since the last reading, a long stall not counted whole; the smoothing goes by
        // time too, so a slow frame reads as it should and not as a fraction of a step)
        val dt = if (lastAt == 0L) 0L else (now - lastAt).coerceAtMost(400L)
        lastAt = now
        recent = heardAt > 0L && now - heardAt < 1_500L
        val n = Jam.note
        if (n == null) { slip(now); return }
        // the open string nearest; or one an octave or two away, close (the 12th fret's
        // harmonic, or a low string heard an octave up as it fades)
        var m = n.midi
        var i = strings.indices.minByOrNull { abs(strings[it] - m) } ?: return
        if (abs(strings[i] - m) > 2.5f) {
            // (and three octaves: a low E fading can read as its 8th harmonic)
            val folded = floatArrayOf(m - 12f, m - 24f, m - 36f, m + 12f).firstOrNull { f -> strings.any { abs(it - f) <= 1f } }
            if (folded == null) { string = -1; slip(now); return }
            m = folded
            i = strings.indices.minByOrNull { abs(strings[it] - m) } ?: return
        }
        // (a low D dying away is read an octave up at times, and in Drop D that is another open string:
        // without a new pluck it is still the one that was plucked)
        if (i != string && string >= 0 && recent && Jam.lastPluck == pluck && Math.floorMod(strings[i] - strings[string], 12) == 0) { m -= strings[i] - strings[string]; i = string }
        pluck = Jam.lastPluck
        val raw = (m - strings[i]) * 100f
        heard = true
        heardAt = now
        // another string: the reading starts afresh
        if (i != string) { string = i; cents = raw; held = 0L; hold = 0f; inTune = false }
        else cents += (raw - cents) * (1f - kotlin.math.exp(-dt / 40f))
        inTune = if (inTune) abs(cents) <= 6f else abs(cents) <= 4f
        if (!inTune) { slip(now, ringing = true); return }
        slipSince = 0L
        held += dt
        hold = (held / 600f).coerceIn(0f, 1f)
        if (held >= 600L && !tuned[i]) {
            tuned[i] = true
            DojoSound.play(DojoSound.Fx.Tuned)
            android.util.Log.i("BassDojo", "tuned ${name(i)}")
            if (tuned.all { it }) { allAt = now; DojoSound.play(DojoSound.Fx.Complete); android.util.Log.i("BassDojo", "all in tune") }
        }
    }

    /** Out of tune or no note: the count waits a quarter second before it starts again. */
    // (a string ringing out of tune is still heard: it went silent on the screen after that quarter
    // second, just when the needle was needed; seen in the local pictures, round 18)
    private fun slip(now: Long, ringing: Boolean = false) {
        if (slipSince == 0L) slipSince = now
        if (now - slipSince > 250L) { held = 0L; hold = 0f; inTune = false; if (!ringing) heard = false }
    }
}
