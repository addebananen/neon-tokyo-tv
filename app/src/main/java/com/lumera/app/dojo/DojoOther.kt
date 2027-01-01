package com.lumera.app.dojo

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.lumera.app.jam.Jam
import com.lumera.app.jam.MyAxe
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** A note of a take: the beat it was played on (0 is the first bar's one) and its pitch. */
internal class TakeNote(val beat: Float, val midi: Int)

/**
 * Eight bars somebody played: what, how fast, on which day, and how many have been kept before it.
 * [axe] and [wear]: the bass they were played on as it was that day, so it can stand there again.
 */
internal class Take(val day: LocalDate, val bpm: Float, val notes: List<TakeNote>, val number: Int, val axe: String? = null, val wear: String? = null, val shine: Float = 0.5f) {
    /** Their silences of about a beat and more, where an answer fits: from beat to beat. */
    val gaps: List<ClosedFloatingPointRange<Float>> by lazy {
        val out = ArrayList<ClosedFloatingPointRange<Float>>()
        var free = 0f
        for (n in notes) { if (n.beat - free >= 0.7f) out += free..n.beat; free = n.beat + 0.8f }
        if (OtherPlayer.BEATS - free >= 0.7f) out += free..OtherPlayer.BEATS.toFloat()
        out
    }

    /** What fits in gap [g]: up to three of the notes played just before it, low to high, by name. */
    // (their sound stays where it was played: on a bass tuned since, its letters are as much higher or lower)
    fun fits(g: ClosedFloatingPointRange<Float>): List<String> =
        // (before the first note of all, what the last bar ends on)
        notes.filter { it.beat < g.start }.ifEmpty { notes }.asReversed().distinctBy { Theory.pc(it.midi) }.take(3).sortedBy { it.midi }.map { Theory.pcName(it.midi - then + MyAxe.down(false)) }
    private val then: Int get() = if (axe == null) 0 else MyAxe.bassOf(axe).tune.down
}

/**
 * The other player: the player themself, the day before. Eight bars are kept with their sound, and
 * the next time they play them back for the player to answer; the answer is kept in their place. One
 * take on the box's disk (the bass is the box's own, as its wear is), never anywhere else.
 */
internal object OtherPlayer {
    const val BARS = 8
    const val BEATS = BARS * 4
    private const val TAG = "BassDojo"

    /** Named as the box starts, so [take] is made on the main thread (see OsStates). */
    val ready = true

    /** Whoever waits to be answered, or null before the first eight bars. */
    var take by mutableStateOf<Take?>(null)
        private set
    private var read = false

    private fun dir(c: Context) = File(c.applicationContext.filesDir, "dojo").apply { mkdirs() }

    /** Reads what was kept, once (its sound only when it plays). Off the main thread. */
    fun load(c: Context) {
        if (read) return
        read = true
        val t = runCatching { parse(File(dir(c), "other.json").readText()) }.getOrNull() ?: return
        DojoActivity.main.post { if (take == null) take = t }
    }

    private fun parse(s: String): Take {
        val o = JSONObject(s)
        val n = o.getJSONArray("notes")
        return Take(LocalDate.parse(o.getString("day")), o.getDouble("bpm").toFloat(), (0 until n.length()).map { i -> n.getJSONArray(i).let { TakeNote(it.getDouble(0).toFloat(), it.getInt(1)) } }, o.optInt("number", 1), o.optString("axe").ifEmpty { null }, o.optString("wear").ifEmpty { null }, o.optDouble("shine", 0.5).toFloat())
    }

    /** Keeps [t] with its sound: written beside the old one first, so a pulled plug leaves one of them whole. Off the main thread. */
    fun keep(c: Context, t: Take, pcm: ShortArray?, sr: Int) {
        val d = dir(c)
        val snd = File(d, "other.pcm.new")
        if (pcm != null && pcm.isNotEmpty()) RandomAccessFile(snd, "rw").use { f ->
            val b = ByteBuffer.allocate(4 + pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            b.putInt(sr); for (v in pcm) b.putShort(v)
            f.setLength(0); f.write(b.array()); f.fd.sync()
        } else snd.delete()
        val words = File(d, "other.json.new")
        words.writeText(JSONObject().put("day", t.day.toString()).put("bpm", t.bpm.toDouble()).put("number", t.number).put("axe", t.axe ?: "").put("wear", t.wear ?: "").put("shine", t.shine.toDouble())
            .put("notes", JSONArray(t.notes.map { JSONArray(listOf(it.beat.toDouble(), it.midi)) })).toString())
        val to = File(d, "other.pcm")
        if (snd.exists()) snd.renameTo(to) else to.delete()
        words.renameTo(File(d, "other.json"))
        read = true
        DojoActivity.main.post { take = t }
    }

    /** The kept sound, at the engine's own rate; null when there is none. Off the main thread. */
    fun sound(c: Context, sr: Int): ShortArray? = runCatching {
        val f = File(dir(c), "other.pcm")
        if (!f.exists() || f.length() < 1_000 || f.length() > 24_000_000) return null
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val was = b.int
        val pcm = ShortArray(b.remaining() / 2) { b.short }
        if (was == sr || was <= 0 || sr <= 0) return pcm
        // (another card, another rate: read between its samples, so the pitch and the beat stay)
        val k = was / sr.toDouble()
        ShortArray((pcm.size / k).toInt()) { i -> val x = i * k; val a = x.toInt().coerceAtMost(pcm.size - 1); val z = (a + 1).coerceAtMost(pcm.size - 1); (pcm[a] + (pcm[z] - pcm[a]) * (x - a)).toInt().toShort() }
    }.onFailure { Log.w(TAG, "other player: ${it.message}") }.getOrNull()

    /** The two of them at once, never past full scale. */
    fun both(a: ShortArray?, b: ShortArray?): ShortArray? {
        if (a == null || b == null) return b ?: a
        return ShortArray(maxOf(a.size, b.size)) { i -> (((a.getOrElse(i) { 0 }) + (b.getOrElse(i) { 0 })) * 0.72f).toInt().coerceIn(-32_768, 32_767).toShort() }
    }

    /** "Yesterday’s you", "Thursday’s you", "You, earlier today": who [t] is, today. */
    fun who(t: Take): String {
        val days = java.time.temporal.ChronoUnit.DAYS.between(t.day, LocalDate.now())
        return when {
            days <= 0 -> "You, earlier today"
            days == 1L -> "Yesterday’s you"
            days < 7 -> "${t.day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}’s you"
            else -> "You, on ${t.day.dayOfMonth} ${t.day.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}"
        }
    }

    /** "You and Wednesday": the player and [t], as one name. */
    fun pair(t: Take): String {
        val days = java.time.temporal.ChronoUnit.DAYS.between(t.day, LocalDate.now())
        return if (days <= 0) "You, twice today" else "You and " + if (days < 7) t.day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH) else "${t.day.dayOfMonth} ${t.day.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}"
    }

    /** "Today", or the day it was: "Wednesday 30 December". */
    fun dayOf(t: Take): String = if (t.day == LocalDate.now()) "Today" else "${t.day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${t.day.dayOfMonth} ${t.day.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}"

    /** They have waited overnight. */
    fun waits(): Boolean = take?.day?.isBefore(LocalDate.now()) == true

    // ---------------------------------------------------------------- the demo's two players

    private fun riff(vararg n: Pair<Float, Int>) = n.map { TakeNote(it.first, it.second) }
    /** Four bars that leave the third and fourth beat of every other bar free, twice. */
    private val ONE = riff(0f to 33, 1f to 33, 1.5f to 36, 2f to 38, 4f to 33, 4.5f to 33, 5.5f to 31, 8f to 33, 9f to 33, 9.5f to 36, 10f to 38, 12f to 40, 12.5f to 38, 13.5f to 36)
    private val TWO = riff(3f to 45, 3.5f to 43, 6.5f to 40, 7f to 43, 7.5f to 45, 11f to 45, 11.5f to 48, 14.5f to 43, 15f to 40, 15.5f to 38)
    private fun twice(l: List<TakeNote>) = l + l.map { TakeNote(it.beat + 16f, it.midi) }
    fun demoTake() = Take(LocalDate.now().minusDays(1), 88f, twice(ONE), 1)
    fun demoAnswer() = twice(TWO)

    /** For the CI's pictures: somebody has waited [days] days ([days] below nought: nobody). */
    fun debug(c: Context, days: Int) {
        read = true
        if (days < 0) { take = null; dir(c).listFiles()?.filter { it.name.startsWith("other.") }?.forEach { it.delete() } }
        else take = Take(LocalDate.now().minusDays(days.toLong()), 88f, twice(ONE), 4, "sunburst,0,rosewood,4", MyAxe.wearLine())
    }
}

/** One sitting with the other player: who plays, the clock, what was heard, and what became of it. */
internal class Duet(val demo: Boolean) {
    enum class Phase { Ready, Play, Kept, Done }
    /** What runs: the player's own first eight bars, an answer to the other's, or both only listened to. */
    enum class Kind { First, Answer, Listen }

    var phase by mutableStateOf(Phase.Ready)
        private set
    var kind by mutableStateOf(Kind.First)
        private set
    /** Who is answered (the demo brings its own; null: nobody yet, or the player starts over). */
    var other by mutableStateOf(if (demo) OtherPlayer.take ?: OtherPlayer.demoTake() else OtherPlayer.take)
        private set
    /** A new start's tempo (an answer keeps the other's). */
    var bpm by mutableFloatStateOf(OtherPlayer.take?.bpm ?: 88f)
        private set
    /** The beat now, 0 the first bar's one, from -4 through the count-in; NaN before the click is heard. */
    var beat by mutableFloatStateOf(Float.NaN)
        private set
    val mine = SnapshotStateList<TakeNote>()
    var focus by mutableIntStateOf(0)
    /** Why it stopped, said once on the page it goes back to. */
    var broke by mutableStateOf<String?>(null)
        private set
    /** Keeping it to the disk. */
    var keeping by mutableStateOf(false)
        private set
    var stopped = false
        private set

    private var laid = false
    private var run = 0
    private var from = 0L
    private var leak = ClickLeak()
    private var clicks = HashSet<Long>()
    @Volatile private var theirs: ShortArray? = null
    @Volatile private var own: ShortArray? = null
    private var ownRate = 48_000
    /** Beats before the first bar: four clicks, or none when it is only listened to. */
    private val lead: Float get() = if (kind == Kind.Listen) 0f else 4f

    /** The choices the page offers now, the first one the likeliest. */
    fun choices(): List<Pair<String, () -> Unit>> = when (phase) {
        Phase.Ready -> if (other == null) listOf("Record eight bars" to { begin(Kind.First) })
        else listOf("Answer" to { begin(Kind.Answer) }, "Just listen" to { mine.clear(); own = null; begin(Kind.Listen) }, "Start over" to { other = null; focus = 0; mine.clear() })
        Phase.Play -> emptyList()
        Phase.Done -> if (mine.isEmpty()) listOf("Once more" to { begin(if (other == null) Kind.First else Kind.Answer) })
        else if (demo && !DojoProgress.demoSaves) listOf("Once more" to { begin(Kind.Answer) })
        else listOf("Keep it for tomorrow" to { keep() }, (if (other == null) "Hear it" else "Hear you both") to { begin(Kind.Listen) }, "Once more" to { begin(if (other == null) Kind.First else Kind.Answer) })
        Phase.Kept -> emptyList()
    }

    /** Left and right among the choices; up and down the tempo of a new start. False at the end of them. */
    fun move(dx: Int, dy: Int): Boolean {
        if (dy != 0) {
            if (phase != Phase.Ready || other != null) return false
            val to = (bpm + dy * 4f).coerceIn(60f, 140f)
            if (to == bpm) return false
            bpm = to
            return true
        }
        val to = focus + dx
        if (to !in choices().indices) return false
        focus = to
        return true
    }

    private fun begin(k: Kind) {
        // (what OK does while the sound of the last one is still being read: nothing is lost by a moment)
        kind = k
        broke = null
        laid = false
        beat = Float.NaN
        leak = ClickLeak()
        clicks.clear()
        if (k != Kind.Listen) { mine.clear(); own = null }
        other?.let { bpm = it.bpm }
        Jam.tapeStop()
        Jam.testClear()
        from = android.os.SystemClock.uptimeMillis()
        phase = Phase.Play
        DojoClick.stop()
        DojoClick.shiftFrames = if (demo) 0L else DojoSync.shiftFrames()
        val c = DojoActivity.current
        val sr = Jam.sampleRate().toInt()
        val who = other
        // (their sound is read and put in the engine first, then the click starts: a slow disk makes a
        // longer breath before the count, never a late first note)
        work.execute {
            if (k != Kind.First && theirs == null && who != null && c != null) theirs = OtherPlayer.sound(c, sr)
            val pcm = when { k == Kind.First -> null; k == Kind.Listen -> OtherPlayer.both(if (who != null) theirs else null, own); else -> theirs }
            if (pcm != null) Jam.tapeLoad(pcm, pcm.size)
            sounds = pcm != null
            DojoActivity.main.post { if (!stopped && phase == Phase.Play) { ready = true; DojoClick.start(bpm, if (k == Kind.Listen) -60f else -10f) } }
        }
        ready = false
        Log.i("BassDojo", "duet $k ${bpm.roundToInt()} bpm${if (demo) " (demo)" else ""}")
    }

    @Volatile private var sounds = false
    private var ready = false
    private var said = -9

    /** Every frame while it plays: what the ear heard, and whether it has named every pluck so far. */
    fun tick(onsets: List<Onset>, notes: List<Heard>, settled: Boolean = true) {
        if (phase != Phase.Play || !ready) return
        val now = android.os.SystemClock.uptimeMillis()
        val b = DojoClick.beatNow()
        if (!Jam.live || (laid && run != Jam.runs)) {
            if (laid || now - from > 3_500) back("The bass stopped · plug it in and start again")
            return
        }
        if (b == null) { if (now - from > 5_000) back("The click never came · try again"); return }
        val sr = Jam.sampleRate()
        val period = DojoClick.periodFrames() ?: return
        val pre = (PRE * sr).toLong()
        if (!laid) {
            laid = true
            run = Jam.runs
            // (heard on the beat, so it leaves as the click does; what comes back in is one trip later)
            val backIn = DojoClick.frameOf(lead) ?: return
            val out = backIn - Jam.roundTripFrames() - DojoClick.shiftFrames
            if (sounds) Jam.tapePlay(out - pre, if (kind == Kind.Listen) 1f else 0.85f)
            if (kind != Kind.Listen) Jam.tapeRecord(backIn - pre, (pre + OtherPlayer.BEATS * period + TAIL * sr).toInt())
            if (demo && kind != Kind.Listen) for (n in if (kind == Kind.First) OtherPlayer.demoTake().notes else OtherPlayer.demoAnswer())
                Jam.testNote(Theory.sounding(n.midi).toFloat(), (backIn + (n.beat + JITTER[(n.beat * 2).toInt() % JITTER.size]) * period).toLong())
        }
        beat = b - lead
        val bar = kotlin.math.floor(beat / 4f).toInt() + 1
        if (bar != said) { said = bar; Log.i("BassDojo", "duet bar $bar") }
        if (kind != Kind.Listen) {
            if (!demo) for (o in onsets) { if (if (beat < -0.3f) leak.countIn(o, sr) else leak.isClick(o, sr)) clicks += o.frame }
            val one = DojoClick.frameOf(lead) ?: return
            for (n in notes) {
                if (n.frame in clicks) continue
                val at = ((n.frame - one) / period).toFloat()
                if (at < -0.3f || at >= OtherPlayer.BEATS - 0.1f) continue
                mine += TakeNote(at.coerceAtLeast(0f), n.midi)
            }
        }
        // (the last notes named first: the picture had stood still over the end, and four were lost)
        if (beat > OtherPlayer.BEATS + 0.6f && (settled || beat > OtherPlayer.BEATS + 3f)) end()
    }

    private fun end() {
        DojoClick.stop()
        focus = 0
        phase = Phase.Done
        Log.i("BassDojo", "duet done ${mine.size} notes")
        if (kind == Kind.Listen) { if (mine.isEmpty() && other != null) phase = Phase.Ready; return }
        val sr = Jam.sampleRate()
        val period = DojoClick.periodFrames() ?: (60.0 / bpm * sr)
        val len = ((PRE + TAIL) * sr + OtherPlayer.BEATS * period).toInt()
        ownRate = sr.toInt()
        work.execute { val pcm = ShortArray(len.coerceIn(1, 48_000 * 60)); val n = Jam.tapeRead(pcm); if (n > sr / 2) own = if (n == pcm.size) pcm else pcm.copyOf(n) }
    }

    private fun back(why: String) {
        DojoClick.stop(); Jam.tapeStop(); Jam.testClear()
        broke = why; focus = 0; beat = Float.NaN
        phase = Phase.Ready
    }

    /** Back while it plays: to the page before it, nothing kept. */
    fun leave() { DojoClick.stop(); Jam.tapeStop(); Jam.testClear(); focus = 0; beat = Float.NaN; phase = if (mine.isNotEmpty() && kind == Kind.Listen) Phase.Done else { mine.clear(); Phase.Ready } }

    private fun keep() {
        val c = DojoActivity.current ?: return
        if (keeping) return
        keeping = true
        // (shown as kept at the press; the disk behind it)
        phase = Phase.Kept
        val t = Take(LocalDate.now(), bpm, mine.sortedBy { it.beat }, (other?.number ?: 0) + 1, MyAxe.line(MyAxe.bass), MyAxe.wearLine(), MyAxe.shine(false))
        DojoProgress.drilled(3, keep = true)
        work.execute {
            val ok = runCatching { OtherPlayer.keep(c, t, own, ownRate) }.onFailure { Log.w("BassDojo", "not kept: ${it.message}") }.isSuccess
            DojoActivity.main.post { keeping = false; if (!ok) { broke = "Could not be kept · is the box full?"; phase = Phase.Done } else Log.i("BassDojo", "duet kept") }
        }
    }

    /**
     * Whose turn it is at beat [b]: 0 the other's, 1 the player's, and on its way between them just
     * before each of their gaps opens and closes.
     */
    fun turn(b: Float): Float {
        val gaps = other?.gaps ?: return 1f
        var t = 0f
        for (g in gaps) {
            fun way(at: Float) = ((b - at + 0.42f) / 0.5f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
            t = maxOf(t, way(g.start) * (1f - way(g.endInclusive)))
        }
        return t
    }

    fun stop() { stopped = true; DojoClick.stop(); Jam.tapeStop(); if (demo) Jam.testClear() }

    /** What the answer did with the room it was given: "10 notes · 8 in the gaps · 2 together". */
    fun said(): String {
        val n = mine.size
        val t = other ?: return if (n == 0) "Nothing was heard" else "$n notes in eight bars"
        if (n == 0) return "Nothing was heard"
        val gaps = mine.count { m -> t.gaps.any { m.beat > it.start - 0.1f && m.beat < it.endInclusive - 0.1f } }
        val both = mine.count { m -> t.notes.any { abs(it.beat - m.beat) < 0.13f } }
        return listOfNotNull("$n ${if (n == 1) "note" else "notes"}", if (gaps > 0) "$gaps in the gaps" else null, if (both > 0) "$both together" else null).joinToString(" · ")
    }

    companion object {
        /** Kept from a breath before the first beat (a note played a little early is a whole note) to one after the last. */
        private const val PRE = 0.12f
        private const val TAIL = 0.5f
        private val JITTER = floatArrayOf(0f, 0.02f, -0.015f, 0.03f, 0.01f, -0.01f, 0.025f)
        private val work = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "NeonDuet") }

        /** Where on the neck a run of notes lies, each as near the last as it can be: string and fret. */
        fun hand(notes: List<TakeNote>): List<Pair<Int, Int>> {
            var h = 3f
            return notes.map { n ->
                val s = Neck.all.filter { n.midi - Theory.openOf(it) in 0..Theory.FRETS }.minByOrNull { val f = n.midi - Theory.openOf(it); if (f == 0) 1.5f else abs(f - h) }
                    ?: if (n.midi < Theory.openOf(Neck.low)) Neck.low else 3
                val f = (n.midi - Theory.openOf(s)).coerceIn(0, Theory.FRETS)
                if (f > 0) h += (f - h) * 0.4f
                s to f
            }
        }
    }
}
