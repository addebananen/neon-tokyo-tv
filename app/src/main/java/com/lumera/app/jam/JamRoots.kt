package com.lumera.app.jam

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsAccess
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Where the song is in its own round of chords, on the song's clock. The ear says a chord about a
 * second after it began, too late to play on; but a song goes round, and once it has gone round the
 * same two to four chords twice, each change is known before it comes. A round once known is kept
 * through a chord or three misheard, and can be taken up again the next time the song is played
 * ([remember]). Only numbers, no Android.
 */
internal class SongRound {
    class Step(val root: Int, val q: Int, val at: Double)
    /**
     * The chord now, the one to come (null: not known) and when it comes; [began]: when this one did;
     * [of]: how many the round has; [turn]: which change this is, counted from the first.
     */
    class Here(val now: Step, val next: Step?, val nextAt: Double?, val began: Double, val of: Int = 0, val turn: Int = 0)
    /** A round to keep: each chord and how long it stands. */
    class Kept(val chords: List<Pair<Int, Int>>, val secs: List<Double>)

    private val steps = ArrayDeque<Step>()
    private var ring: List<Step>? = null
    private var secs = DoubleArray(0)
    /** The last change that was heard where it should be: its place in the round, its time, its number. */
    private var pos = 0
    private var anchor = 0.0
    private var turn = 0
    /** Changes since that did not follow the round, and when the last such one was heard. */
    private var astray = 0
    private var strayAt = -1.0
    private var known: Kept? = null

    /** How many chords the song goes round in, 0 while it is not known. */
    val of: Int get() = ring?.size ?: 0

    fun clear() { steps.clear(); ring = null; known = null; astray = 0; strayAt = -1.0 }

    /** The round as it is known now, to be kept with the song. */
    fun kept(): Kept? = ring?.takeIf { astray == 0 }?.let { r -> Kept(r.map { it.root to it.q }, secs.toList()) }

    /** This song's round from another time: taken up as soon as two of its chords have followed each other. */
    fun remember(k: Kept?) { if (ring == null) known = k?.takeIf { it.chords.size in 2..4 && it.secs.size == it.chords.size } }

    private fun same(a: Step, b: Step) = a.root == b.root && a.q == b.q

    fun heard(root: Int, q: Int, began: Double) {
        val c = Step(root, q, began)
        val l = steps.lastOrNull()
        if (l != null && same(l, c)) return
        steps.addLast(c)
        while (steps.size > 20) steps.removeFirst()
        val end = steps.size - 1
        val had = ring
        // which of the round's next chords this is, where its time fits: the ear's jitter is halved
        var k = 0
        if (had != null) k = (1..2).firstOrNull { same(had[(pos + it) % had.size], c) && abs(start(it) - began) < FITS } ?: 0
        val n = (2..4).firstOrNull { n ->
            // (two chords over and over: three rounds of them, a passing pair is no round yet)
            val need = if (n == 2) 6 else 2 * n
            steps.size >= need && (0 until need - n).all { same(steps[end - it], steps[end - it - n]) }
        } ?: 0
        when {
            n > 0 -> {
                anchor = if (k > 0) (start(k) + began) / 2 else began
                turn += if (k > 0) k else 1
                ring = steps.toList().subList(end - n + 1, end + 1)
                pos = n - 1
                secs = lengths(n)
                astray = 0; strayAt = -1.0; known = null
            }
            had != null -> follow(had, c, k)
            else -> {
                turn++; anchor = began
                val kn = known
                // (two of its chords after each other: this is where in it the song is)
                val at = if (kn == null || l == null) -1 else kn.chords.indices.singleOrNull { kn.chords[it] == root to q && kn.chords[(it + kn.chords.size - 1) % kn.chords.size] == l.root to l.q } ?: -1
                if (kn != null && at >= 0) { ring = kn.chords.map { Step(it.first, it.second, 0.0) }; secs = kn.secs.toDoubleArray(); pos = at }
            }
        }
    }

    /** One more chord in a round that is known but did not go round twice just now. */
    private fun follow(had: List<Step>, c: Step, k: Int) {
        if (k > 0) {
            anchor = (start(k) + c.at) / 2; pos = (pos + k) % had.size; turn += k
            astray = (astray - 1).coerceAtLeast(0); strayAt = -1.0
            return
        }
        astray++
        val at = had.indices.filter { same(had[it], c) }
        if (astray > 3) { ring = null; turn++; anchor = c.at; strayAt = -1.0 }
        // (one of its own chords at another time: the song is there now)
        else if (at.size == 1) { pos = at[0]; anchor = c.at; turn++; strayAt = -1.0 }
        // (a chord that is not in it: misheard, or a passing one; the round goes on under it)
        else strayAt = c.at
    }

    /** When the [k]-th chord after the last sure one begins. */
    private fun start(k: Int): Double { var t = anchor; for (i in 0 until k) t += secs[(pos + i) % secs.size]; return t }

    /**
     * How long each of the round's [n] chords stands (the last one's length from the round before): the
     * mean over as many rounds back as really were the same, in their chords and in their time.
     */
    private fun lengths(n: Int): DoubleArray {
        val end = steps.size - 1
        fun round(r: Int) = steps[end - r * n].at - steps[end - (r + 1) * n].at
        var deep = 1
        while (end - (deep + 1) * n >= 0 && (0 until n).all { same(steps[end - deep * n - it], steps[end - it]) } && abs(round(deep) / round(0) - 1) < 0.1) deep++
        val out = DoubleArray(n)
        for (i in 0 until n) {
            var sum = 0.0; var m = 0
            for (r in 0..deep) {
                val at = end - n + 1 + i - r * n
                if (at >= 0 && at + 1 <= end) { sum += steps[at + 1].at - steps[at].at; m++ }
            }
            out[i] = sum / m
        }
        // (a verse's slow chords into a chorus's quick ones, the same four: the last two lengths say so
        // against those a round before, and what has not been heard since goes as much quicker)
        fun long(at: Int): Double? = if (at >= 0 && at + 1 <= end) steps[at + 1].at - steps[at].at else null
        fun ratio(at: Int): Double? = long(at - n)?.let { (long(at) ?: return null) / it }
        val a = ratio(end - 1); val b = ratio(end - 2)
        if (a != null && b != null && abs(a / b - 1) < 0.25 && abs(sqrt(a * b) - 1) > 0.2) {
            val quick = sqrt(a * b)
            for (i in 0 until n) {
                val at = if (i < n - 1) end - n + 1 + i else end - n
                val now = long(at) ?: continue
                out[i] = if (ratio(at)?.let { abs(it / quick - 1) < 0.25 } == true) now else now * quick
            }
        }
        return out
    }

    /** A chord of the round and when it began or begins; [turn] counts as [Here.turn] does. */
    class Ahead(val step: Step, val at: Double, val turn: Int)

    /** The chord at [t] and those to come until [until], each at its time; only the one now while no round is known. */
    fun ahead(t: Double, until: Double): List<Ahead> {
        val h = at(t) ?: return emptyList()
        val out = arrayListOf(Ahead(h.now, h.began, h.turn))
        if (h.nextAt == null) return out
        val r = ring ?: return out
        var k = h.turn - turn + 1
        while (out.size < 24) { val w = start(k); if (w > until) break; out.add(Ahead(r[(pos + k) % r.size], w, turn + k)); k++ }
        return out
    }

    fun at(t: Double): Here? {
        val last = steps.lastOrNull() ?: return null
        val r = ring ?: return Here(last, null, null, last.at, 0, turn)
        fun chord(k: Int) = r[(pos + k) % r.size]
        // (it should have come and been heard by now: the song stays where it is, or has gone another
        // way. With another chord heard since, the round is trusted a little longer)
        val most = if (strayAt > anchor) 3 else 1
        if (t > start(most) + LOST) return Here(chord(0), chord(1), null, anchor, r.size, turn)
        var k = 0
        while (k < most + 1 && t >= start(k + 1)) k++
        return Here(chord(k), chord(k + 1), start(k + 1), start(k), r.size, turn + k)
    }

    companion object {
        const val LOST = 1.5
        /** How far from its time a change may be heard and still be that change. */
        const val FITS = 0.6

        /** The root's nearest place on the two low strings: string 0 (the E) or 1 (the A), and its fret. */
        fun place(root: Int, open: IntArray): Pair<Int, Int> {
            val e = Math.floorMod(root - open[0], 12)
            val a = Math.floorMod(root - open[1], 12)
            return if (e <= a) 0 to e else 1 to a
        }
    }
}

/** The song's clock on the box's own: how far the music has come, now, between the ear's looks. */
internal class SongClock {
    private val offs = ArrayDeque<Double>()
    private var fed = -1.0
    private var still = 0
    fun clear() { offs.clear(); fed = -1.0; still = 0 }
    /** At [up] (seconds of the box) the ear had heard [heard] seconds of music. */
    fun read(up: Double, heard: Double) {
        // (nothing more came since the last look, twice: the music stands still, and so does the clock)
        if (heard - fed < 0.005) { if (++still >= 2) offs.clear(); return }
        if (still >= 2 || heard < fed) offs.clear()
        still = 0
        fed = heard
        offs.addLast(up - heard)
        // (the samples come in bursts, so the least late reading of the last three seconds is the true one)
        while (offs.size > 14) offs.removeFirst()
    }
    fun now(up: Double): Double = if (fed < 0) 0.0 else if (offs.isEmpty()) fed else (up - offs.min()).coerceAtMost(fed + 0.6)
}

/**
 * Roots under the record: while the music rests (Now Playing's own night) and the bass is in, a
 * piece of its neck lies along the foot of the screen, its two low strings. Where the song's root is
 * stands a broken ring; the next one waits as a faint ring and a light slides over to it on the last
 * beat. Play it and the string rings from there to the edge of the screen. Nothing is wrong here.
 */
internal object JamRoots {
    /** It lies there now: the corner's chord card steps aside for it ([JamSongHud]). */
    var shown by mutableStateOf(false)
        internal set
    /** A line of them stands under the music page's progress line ([RootsScore]): the chord card steps aside for it too. */
    var scored by mutableIntStateOf(0)
        internal set
    /** Roots played in a row, the best of this sitting. */
    var row by mutableIntStateOf(0)
        internal set

    /** Whether there is something to lie there for: the instrument live, the chords on, one heard. */
    val wanted: Boolean get() = com.lumera.app.os.NeonOs.box && (Jam.live || JamSong.demo) && JamSong.enabled && JamSong.held != null

    /** The CI's pictures: the demo bass plays every root as it comes. */
    @Volatile var selfPlay = false

    /** How much of the help has gone for the song that plays, 0..3 ([LetGo]); -1 as it is (the CI's pictures hold it). */
    var posed by mutableIntStateOf(-1)

    /** For pictures: whose the bass is, [Lead.You] or [Lead.Record]. */
    var posedLead: Lead? = null

    /** When a note was last played to a song seen here (the music page stays awake for it). */
    @Volatile var playedAt = 0L
        internal set

    private var playing: RootsPlay? = null
    private var playsFor: Any? = null
    /** What is played against the song: one for both places it is seen in, so a row goes on from the one into the other. */
    internal fun playFor(low: IntArray, song: String?, guitar: Boolean): RootsPlay {
        val k = Triple(low.toList(), song, guitar)
        playing?.takeIf { playsFor == k }?.let { return it }
        row = 0
        return RootsPlay(low, LetGo(JamSongs.cleanOf(song, guitar)), guitar).also { playing = it; playsFor = k }
    }

    /** One look at the song for [play]: whose the bass is, the chord, and what is said of it in a word ([Whose]). */
    internal fun look(play: RootsPlay, h: SongRound.Here?, up: Long): Whose {
        val t = JamSong.songAt(up)
        val turns = TheirBass.can && TheirBass.lead == Lead.Turns && h != null && h.of > 0
        val yours = posedLead?.let { it == Lead.You } ?: TheirBass.yours(t)
        val next = if (turns) TheirBass.turns.next(t) else null
        play.hand(turns, yours, next, t, up)
        play.step(h, up)
        if (selfPlay && Jam.simulated && h != null && h.turn != sung) { sung = h.turn; val (s, f) = SongRound.place(h.now.root, play.low); Jam.testNote((play.low[s] + f).toFloat(), Jam.frame() + 2_400L) }
        return when {
            posedLead == null && TheirBass.looks(h) -> Whose.Looks
            // (before the beat it goes over on: with both hands on a bass, after it is too late)
            next != null && play.handed < 4 -> if (next.yours) Whose.YouNext else Whose.RecordNext
            play.handed in 1..4 && up - play.handedAt < 2_200L -> if (play.theirs) Whose.Record else Whose.You
            else -> Whose.Unsaid
        }
    }
    private var sung = Int.MIN_VALUE
    internal enum class Whose(val said: String) { Unsaid(""), Record("Listen"), You("Your round"), YouNext("You next"), RecordNext("Record next"), Looks("Finding the round") }

    /** Its height at the foot of the screen. */
    val TALL = 92.dp
}

/** How many frets of it are seen. */
private const val FRETS = 7
private val Night0 = Color(0xFF0B1220)

@Composable
internal fun RootsUnder(show: Boolean, modifier: Modifier = Modifier) {
    val on = show && JamRoots.wanted
    val there by animateFloatAsState(if (on) 1f else 0f, tween(if (on) 900 else 260), label = "roots")
    DisposableEffect(on) {
        if (on) { Jam.watching++; JamRoots.shown = true }
        onDispose { if (on) { Jam.watching = (Jam.watching - 1).coerceAtLeast(0); JamRoots.shown = false } }
    }
    if (!on && there <= 0f) return
    val guitar = Jam.guitar
    val accent = accentOf(guitar)
    val still = OsAccess.still
    // the two low strings of the instrument as it is strung and tuned (a five-string's low B is under them)
    val at0 = if (MyAxe.open(guitar).size == 5) 1 else 0
    val open = MyAxe.open(guitar)
    val low = remember(guitar, open.contentHashCode()) { intArrayOf(open[at0], open[at0 + 1]) }
    val names = MyAxe.names(guitar).let { listOf(it[at0], it[at0 + 1]) }
    val song = JamSong.song
    // (the song's own: what it has let go of, and what sits)
    val play = remember(low, song) { JamRoots.playFor(low, song, guitar) }
    var gone by remember { mutableIntStateOf(0) }
    val frets = helps(gone < 1); val coming = helps(gone < 2); val all = helps(gone < 3)
    /** "8 in a row": said as it is reached, and gone again. */
    var told by remember { mutableIntStateOf(0) }
    LaunchedEffect(JamRoots.row / 4) { if (JamRoots.row < 4) told = 0 else { told = JamRoots.row / 4 * 4; kotlinx.coroutines.delay(3_000); told = 0 } }
    var frame by remember { mutableLongStateOf(0L) }
    var whose by remember { mutableStateOf(JamRoots.Whose.Unsaid) }
    var here by remember { mutableStateOf<SongRound.Here?>(null) }
    LaunchedEffect(play, on) {
        if (!on) return@LaunchedEffect
        while (true) {
            // (a frame is asked for only while a string swings or the light is on its way)
            if (play.moves) withFrameMillis { } else kotlinx.coroutines.delay(50)
            val up = SystemClock.uptimeMillis()
            val h = JamSong.here(up)
            val w = JamRoots.look(play, h, up)
            if (w != whose) whose = w
            val g = if (JamRoots.posed >= 0) JamRoots.posed else play.help.stage
            if (g != gone) { gone = g; android.util.Log.i("JamRoots", "help let go: $g of 3") }
            if (h?.turn != here?.turn || h?.now?.root != here?.now?.root || h?.now?.q != here?.now?.q || h?.next?.root != here?.next?.root) here = h
            if (play.moves || play.changed) { play.changed = false; frame = up }
        }
    }
    val words = rememberTextMeasurer()
    val laid = remember { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() }
    val body = remember { Path() }
    val core = remember { Path() }
    Box(modifier.fillMaxWidth().height(JamRoots.TALL).graphicsLayer { alpha = there; translationY = (1f - there) * 14.dp.toPx() }) {
        val key = JamSong.key
        val now = here?.now
        // (in the place of what comes, for as long as it is said: under it, it was the one thing at the very
        // edge of the screen, critic 24)
        val seen by animateFloatAsState(if (told > 0) 1f else 0f, tween(if (told > 0) 260 else 500), label = "rootsRow")
        // whose round it is, in words the first times; after that the strings say it themselves
        val saying = remember { arrayOf(JamRoots.Whose.Record) }.also { if (whose != JamRoots.Whose.Unsaid) it[0] = whose }[0]
        val say by animateFloatAsState(if (whose != JamRoots.Whose.Unsaid) 1f else 0f, tween(if (whose != JamRoots.Whose.Unsaid) 240 else 500), label = "rootsWhose")
        Column(Modifier.offset(x = 96.dp, y = 12.dp).graphicsLayer { alpha = all.value }) {
            ChordName(now?.let { SongChord(it.root, it.q, JamSong.nameOf(it.root, it.q, key)) } ?: JamSong.held, (now?.let { JamSong.nameOf(it.root, it.q, key).length } ?: 1).let { if (it > 4) 23.sp else if (it > 2) 29.sp else 36.sp }, accent, tight = true)
            val next = here?.next
            BasicText(
                if (next != null) "then ${JamSong.nameOf(next.root, next.q, key)}" else " ", maxLines = 1,
                modifier = Modifier.graphicsLayer { alpha = coming.value * goes(seen) * goes(say) },
                style = TextStyle(color = Color.White.copy(alpha = 0.78f), fontSize = 15.sp, fontFamily = Body)
            )
        }
        Spacer(Modifier.fillMaxSize().drawBehind {
            frame
            neck(play, low, names, here, accent, still, body, core, frets.value, coming.value, all.value) { text, sp, color, at, a ->
                val l = laid.getOrPut("$text|$sp|${color.value}") { words.measure(text, TextStyle(color = color, fontSize = sp.sp, fontFamily = Body)) }
                drawText(l, topLeft = Offset(at.x - l.size.width / 2f, at.y - l.size.height / 2f), alpha = a)
            }
        })
        if (say > 0f) BasicText(
            saying.said, maxLines = 1,
            modifier = Modifier.offset(x = 96.dp, y = ROW_Y).graphicsLayer { alpha = comes(say) },
            style = TextStyle(color = if (saying == JamRoots.Whose.You || saying == JamRoots.Whose.YouNext) accent else Color.White, fontSize = 15.sp, fontFamily = Body)
        )
        val row = remember { intArrayOf(0) }.also { if (told > 0) it[0] = told }[0]
        if (seen > 0f) BasicText(
            "$row in a row", maxLines = 1,
            modifier = Modifier.offset(x = 96.dp, y = ROW_Y).graphicsLayer { alpha = comes(seen) * goes(say) },
            style = TextStyle(color = accent, fontSize = 15.sp, fontFamily = Body)
        )
    }
}

/** How long the light takes that carries the bass over, just before it goes. */
private const val OVER_S = 0.9

/** Where "then F" stands, and "8 in a row" in its place. */
private val ROW_Y = 56.dp

/** Words that share one place: the one there is gone by halfway, and only then the other comes (never both). */
private fun goes(x: Float) = (1f - 2f * x).coerceIn(0f, 1f)
private fun comes(x: Float) = (2f * x - 1f).coerceIn(0f, 1f)

/** A part of the help, 1 there and 0 gone: it leaves slowly and is soon back. */
@Composable
private fun helps(on: Boolean) = animateFloatAsState(if (on) 1f else 0f, tween(if (on) 500 else 2_400), label = "rootsHelp")

/** What is played against it: the string that swings and from where, the roots met, the light's way. */
internal class RootsPlay(val low: IntArray, val help: LetGo = LetGo(), private val guitar: Boolean = false) {
    var swing = 0f; var phase = 0f
    var string = 0; var fret = 0; var root = false
    /** The note sounding now, as a place on the piece of neck seen (-1: none, or higher up). */
    var soundS = -1; var soundF = 0
    /** How far the light has come from the chord now to the next, 0..1. */
    var way = 0f
    /** This chord's root was played (its ring is filled), and how long ago it was met. */
    var met = false; var metAt = 0L
    /** When a whole round closed with every root played. */
    var roundAt = 0L
    var moves = false
    var changed = true
    /** The song's bass is the player's now: 1, the record's 0, and on its way between. */
    var lead = 0f
    /** Rounds go over from one to the other ([Lead.Turns]), and this one is the record's: nothing is asked for. */
    var theirs = false
    /** The light that carries it over, 0..1 on the last beat before, and to whom. */
    var over = 0f; var overToYou = false
    /** How many times it has gone over in this song, and when it last did. */
    var handed = 0; var handedAt = 0L
    private var wasYours: Boolean? = null
    private var chordTheirs = false
    private var wasTheirs = false

    fun hand(turns: Boolean, yours: Boolean, next: Turns.Turn?, t: Double, up: Long) {
        if (wasYours != yours) { if (wasYours != null && turns) { handed++; handedAt = up }; wasYours = yours; changed = true }
        theirs = turns && !yours
        val to = if (yours) 1f else 0f
        val was = lead
        lead += (to - lead) * (1f - exp(-(if (last == 0L) 0f else ((up - last) / 1000f).coerceIn(0f, 0.1f)) * 7f))
        if (abs(to - lead) < 0.01f) lead = to
        val w = over
        over = if (next == null) 0f else (1.0 - (next.at - t) / OVER_S).coerceIn(0.0, 1.0).toFloat()
        if (next != null) overToYou = next.yours
        if (lead != was || over != w) changed = true
        handing = lead != to || over > 0f
    }
    private var handing = false
    private var turn = Int.MIN_VALUE
    private var midi = -1
    private var heardAt = 0L
    private var pluck = -1L
    private var waits = false
    private var slid = 0L
    private var slidTo = -1
    private var last = 0L
    private var inRound = 0
    private var of = 0
    /** The turn before this one as it was left: the song may turn out never to have moved on. */
    private var before = intArrayOf(Int.MIN_VALUE, 0, 0, 0)
    private var wasMet = false
    /** Something was played under this chord (the song is not only listened to). */
    private var hands = false
    private var root0 = -1
    private var wasHands = false
    private var wasRoot = -1
    private var begun = false

    fun step(h: SongRound.Here?, up: Long) {
        val dt = if (last == 0L) 0f else ((up - last) / 1000f).coerceIn(0f, 0.1f)
        // (not seen for a while: what went by then was neither played nor missed)
        if (last != 0L && up - last > 1_500L) { turn = Int.MIN_VALUE; wasRoot = -1; begun = false; met = false; hands = false; before = intArrayOf(Int.MIN_VALUE, 0, 0, 0); if (up - last > 10_000L) { JamRoots.row = 0; inRound = 0 } }
        last = up
        of = h?.of ?: 0
        val m = Jam.note?.midi?.roundToInt() ?: -1
        if (h != null && h.turn != turn) {
            if (h.turn == before[0]) {
                // (the change never came, the song stands on its chord: as it was, nothing lost)
                met = wasMet; hands = wasHands; chordTheirs = wasTheirs; root0 = h.now.root; JamRoots.row = before[1]; inRound = before[2]; wasRoot = -1
            } else {
                // how the chord before the one that goes by was met: the song's own, and what help it
                // still needs. One behind, when no change can be taken back any more (one miss counted
                // as two); and nothing is missed before they have played at all (the intro of a song
                // known by heart gave all the help back)
                // (the record's own round is for listening: what isn't played in it is not missed)
                if (wasRoot >= 0 && begun && (wasMet || !wasTheirs)) {
                    if (wasMet) help.met() else help.missed(wasHands)
                    if (wasHands) { if (!guitar) JamSongs.root(wasRoot, wasMet); JamSongs.clean(help.clean, guitar) }
                }
                if (hands) begun = true
                wasTheirs = chordTheirs; chordTheirs = theirs
                wasHands = hands; wasRoot = if (turn == Int.MIN_VALUE) -1 else root0
                hands = false; root0 = h.now.root
                // the next chord: its root not played yet, unless the hand was there a moment early
                before = intArrayOf(turn, JamRoots.row, inRound, 0); wasMet = met
                if (!met && !wasTheirs && turn != Int.MIN_VALUE) { JamRoots.row = 0; inRound = 0 }
                met = false
                if (met0 == h.now.root && up - met0At < 450L) { root = true; meet(up) }
            }
            turn = h.turn; changed = true
        }
        // a note is a pluck, named as soon as the tuner has it; the same letter heard an octave off as
        // a low string fades is no note, and a hammer-on or a slide is a new pitch that stays
        if (pluck < 0) pluck = Jam.lastPluck
        else if (Jam.lastPluck != pluck) { pluck = Jam.lastPluck; waits = true }
        if (m >= 0) heardAt = up
        val moved = m >= 0 && (midi < 0 || Math.floorMod(m - midi, 12) != 0)
        if (waits && m >= 0 && (moved || up - pluck > 110L)) { waits = false; slidTo = -1; note(m, h, up); swing = maxOf(swing, 0.9f) }
        else if (!waits && moved) {
            if (m != slidTo) { slidTo = m; slid = up } else if (up - slid > 90L) { slidTo = -1; note(m, h, up); swing = maxOf(swing, 0.6f) }
        } else slidTo = -1
        if (midi >= 0 && up - heardAt > 260L) { midi = -1; soundS = -1; changed = true }
        // (it swings as loud as the bass is, and dies with it)
        val loud = if (Jam.live) ((Jam.meters.outRmsDb + 44f) / 34f).coerceIn(0f, 1f) else 0f
        val want = if (midi >= 0) maxOf(loud, 0.15f) else 0f
        swing += (want - swing) * (1f - exp(-dt * if (want > swing) 40f else 2.4f))
        if (swing < 0.012f && want == 0f) swing = 0f
        phase = (phase + dt * 6.2832f * (6.5f + string * 1.5f)) % 6.2832f
        val was = way
        val ends = h?.nextAt
        way = if (h == null || ends == null) 0f else {
            val beat = ((ends - h.began) / 4).coerceIn(0.35, 1.0)
            (1.0 - (ends - JamSong.songAt(up)) / beat).coerceIn(0.0, 1.0).toFloat()
        }
        if (way != was) changed = true
        moves = swing > 0f || (way > 0f && way < 1f) || up - metAt < 700L || up - roundAt < 1_400L || handing
    }

    /** [m] is played: where it lies on this piece of the neck, and whether it is the root. */
    private fun note(m: Int, h: SongRound.Here?, up: Long) {
        midi = m; hands = true; JamRoots.playedAt = up
        val e = m - low[0]; val a = m - low[1]
        string = if (a < 0) 0 else 1
        val at = if (string == 0) e else a
        fret = at.coerceIn(0, FRETS)
        soundS = if (at in 0..FRETS) string else -1; soundF = fret
        val pc = Math.floorMod(m, 12)
        met0 = pc; met0At = up
        root = h != null && pc == h.now.root
        // (the root asked for swings on the string it is asked for on, in whatever octave it is played)
        if (root && h != null) { val (s, f) = SongRound.place(pc, low); string = s; fret = f; soundS = s; soundF = f }
        if (root && !met) meet(up)
        changed = true
    }

    private var met0 = -1
    private var met0At = 0L

    private fun meet(up: Long) {
        met = true; metAt = up
        JamRoots.row++
        if (JamRoots.row % 4 == 0) android.util.Log.i("JamRoots", "${JamRoots.row} in a row")
        inRound++
        if (!guitar) JamSongs.row(JamRoots.row)
        if (of > 0 && inRound % of == 0) { roundAt = up; help.round(); JamSongs.clean(help.clean, guitar); if (lead > 0.5f && !guitar) JamSongs.led() }
    }
}

private fun DrawScope.neck(
    p: RootsPlay, low: IntArray, names: List<String>, here: SongRound.Here?, accent: Color, still: Boolean, body: Path, core: Path,
    /** What of the help is left, 1 to 0: the fret numbers, the root to come, all but the strings. */
    frets: Float, coming: Float, all: Float,
    word: DrawScope.(String, Float, Color, Offset, Float) -> Unit,
) {
    val nut = 236.dp.toPx()
    val long = 1_690.dp.toPx() // (the whole string; what is past the twelfth is off the screen)
    fun wire(f: Int) = nut + long * (1f - 2f.pow(-f / 12f))
    fun x(f: Int) = if (f == 0) nut - 17.dp.toPx() else (wire(f - 1) + wire(f)) / 2f
    val yA = 22.dp.toPx(); val yE = 54.dp.toPx()
    fun y(s: Int) = if (s == 0) yE else yA
    val up = SystemClock.uptimeMillis()
    // the frets, hardly there, and the dots that say where one is
    for (f in 0..FRETS) {
        val a = (if (f == 0) 0.6f else 0.2f) * (0.25f + 0.75f * all)
        drawLine(Color.White.copy(alpha = a), Offset(wire(f), yA - 7.dp.toPx()), Offset(wire(f), yE + 7.dp.toPx()), (if (f == 0) 2.5f else 1.2f).dp.toPx(), StrokeCap.Round)
    }
    // (under a root there is none; but one missing where nothing else is shown gives that root away)
    fun under(f: Int): Float = if (here?.now?.let { SongRound.place(it.root, low).second == f } == true) 1f - all else if (here?.next?.let { SongRound.place(it.root, low).second == f } == true) 1f - coming else 1f
    for (f in intArrayOf(3, 5, 7)) if (under(f) > 0f) drawCircle(Color.White.copy(alpha = 0.28f * maxOf(all, 0.25f) * under(f)), 2.6.dp.toPx(), Offset(x(f), (yA + yE) / 2f))
    for (s in 0..1) word(names[s], 13f, Color.White, Offset(nut - 54.dp.toPx(), y(s)), 0.7f * all)
    // the strings, on out of the screen (past its edge: the whole of it drifts a little at rest)
    val edge = size.width + 30.dp.toPx()
    val round = (1f - (up - p.roundAt) / 1_400f).coerceIn(0f, 1f).let { if (p.roundAt == 0L) 0f else it }
    for (s in 0..1) {
        val thick = (if (s == 0) 2.6f else 1.8f).dp.toPx()
        val swings = p.swing > 0.02f && p.string == s
        val from = if (swings) (if (p.fret == 0) nut else x(p.fret)) else nut - 42.dp.toPx()
        // (the strings in the bass's own colour: the song's bass is the player's. Thin and pale: it is the record's)
        val rest = lerp(lerp(accent, Color.White, 0.72f).copy(alpha = if (p.theirs) 0.3f else 0.5f), accent.copy(alpha = 0.95f), p.lead)
        if (p.lead > 0f && !still) drawLine(accent.copy(alpha = 0.16f * p.lead), Offset(nut - 42.dp.toPx(), y(s)), Offset(if (swings) from else edge, y(s)), thick * 4.5f, StrokeCap.Round)
        drawLine(rest, Offset(nut - 42.dp.toPx(), y(s)), Offset(if (swings) from else edge, y(s)), thick, StrokeCap.Round)
        if (swings) {
            val c = if (p.root) accent else lerp(accent, Color.White, 0.35f)
            val a = p.swing * if (p.root) 1f else 0.6f
            if (still) {
                drawLine(c.copy(alpha = 0.4f * a), Offset(from, y(s)), Offset(edge, y(s)), thick * 4f, StrokeCap.Round)
                drawLine(lerp(c, Color.White, 0.5f), Offset(from, y(s)), Offset(edge, y(s)), thick, StrokeCap.Round)
            }
            else swing(Offset(from, y(s)), Offset(edge, y(s)), 13.dp.toPx() * a, p.phase, c, thick, 1f, body, core)
        }
        // (a whole round of roots: one light runs the strings from the nut and out of the screen)
        // (a string that swings is light enough: a straight one over it made two of it)
        if (round > 0f && !still && !swings) {
            val head = nut + (size.width - nut) * (1f - round) * 1.3f
            drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.9f)), startX = head - 150.dp.toPx(), endX = head), Offset((head - 150.dp.toPx()).coerceAtLeast(nut), y(s)), Offset(head.coerceIn(nut, size.width), y(s)), thick * 1.4f, StrokeCap.Round)
        }
    }
    // the bass goes over: a light comes in along the strings to the hand, or leaves with the record
    if (p.over > 0f && !still) {
        val e = p.over * p.over * (3f - 2f * p.over)
        val head = if (p.overToYou) edge + (nut - edge) * e else nut + (edge - nut) * e
        val tail = (if (p.overToYou) 1f else -1f) * 190.dp.toPx()
        for (s in 0..1) drawLine(Brush.horizontalGradient(if (p.overToYou) listOf(lerp(accent, Color.White, 0.5f), Color.Transparent) else listOf(Color.Transparent, Color.White), startX = minOf(head, head + tail), endX = maxOf(head, head + tail)), Offset((head).coerceIn(nut, edge), y(s)), Offset((head + tail).coerceIn(nut, edge), y(s)), 4.dp.toPx(), StrokeCap.Round)
    }
    val r = 13.dp.toPx()
    val dash = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.5.dp.toPx(), 3.5.dp.toPx())))
    val key = JamSong.key
    fun place(root: Int) = SongRound.place(root, low)
    fun centre(pl: Pair<Int, Int>) = Offset(x(pl.second), y(pl.first))
    val now = here?.now ?: return
    val next = here.next
    val a = centre(place(now.root))
    // what comes: a faint ring with its name, brighter as its beat comes in
    if (next != null && next.root != now.root && coming > 0f) {
        val pl = place(next.root)
        val b = centre(pl)
        drawCircle(Night0.copy(alpha = coming), r, b)
        drawCircle(accent.copy(alpha = (0.4f + 0.5f * p.way) * coming), r, b, style = Stroke(1.6.dp.toPx()))
        word(JamSong.noteName(next.root, key), 12f, Color.White, b, (0.66f + 0.34f * p.way) * coming)
        word(fretWord(pl.second), 13f, Color.White, Offset(b.x, size.height - 12.dp.toPx()), (0.7f + 0.25f * p.way) * frets)
        // the light on its way there
        if (p.way > 0f) {
            val e = p.way * p.way * (3f - 2f * p.way)
            val tail = ((e - 0.22f).coerceAtLeast(0f))
            val d = b - a
            drawLine(Brush.linearGradient(listOf(accent.copy(alpha = 0f), accent.copy(alpha = coming)), start = a + d * tail, end = a + d * e), a + d * tail, a + d * e, 3.dp.toPx(), StrokeCap.Round)
            drawCircle(accent.copy(alpha = 0.35f * coming), 9.dp.toPx(), a + d * e)
            drawCircle(Color.White.copy(alpha = coming), 4.dp.toPx(), a + d * e)
        }
    }
    // the root now: asked for by a broken ring, filled once it is played
    val pl = place(now.root)
    val fill = if (!p.met) 0f else 1f
    // (by heart: nothing is asked for any more, but what is played right still lights up)
    val k = if (fill > 0f) 1f else all
    drawCircle(Night0.copy(alpha = k), r + 1.dp.toPx(), a)
    val since = (up - p.metAt) / 600f
    if (p.met && since in 0f..1f && !still) drawCircle(accent.copy(alpha = 0.5f * (1f - since)), r + 26.dp.toPx() * since, a, style = Stroke(2.dp.toPx()))
    if (fill > 0f) { drawCircle(accent.copy(alpha = 0.22f), r * 1.5f, a); drawCircle(accent, r, a) }
    // (in the record's own round it only says where the record is: nothing is asked for)
    else if (p.theirs) { drawCircle(Color.White.copy(alpha = 0.10f * k), r, a); drawCircle(Color.White.copy(alpha = 0.55f * k), r, a, style = Stroke(1.4.dp.toPx())) }
    else { drawCircle(accent.copy(alpha = 0.18f * k), r, a); drawCircle(accent.copy(alpha = k), r, a, style = dash) }
    word(JamSong.noteName(now.root, key), 14f, if (fill > 0f) Ink1 else Color.White, a, k)
    word(fretWord(pl.second), 13f, Color.White, Offset(a.x, size.height - 12.dp.toPx()), 0.95f * frets)
    // what sounds, when it is another note: a small filled dot where the finger is
    if (p.soundS >= 0 && (p.soundS to p.soundF) != pl) {
        val c = Offset(x(p.soundF), y(p.soundS))
        drawCircle(accent.copy(alpha = 0.3f), 10.dp.toPx(), c)
        drawCircle(accent, 6.dp.toPx(), c)
    }
}

private val Ink1 = Color(0xFF0B0D12)
private fun fretWord(f: Int) = if (f == 0) "open" else "$f"
