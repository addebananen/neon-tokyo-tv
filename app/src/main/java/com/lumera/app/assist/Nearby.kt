package com.lumera.app.assist

import java.time.ZonedDateTime
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * For what no rule knows: the sentence among the thousand ways one may say things
 * (assets/assist/phrases.txt) that it is most like, by its words and pieces of words. "vem får
 * bestämma ikväll" is most like "vem bestämmer ikväll" and means the same. Only for what can be
 * done without a name in it, and only when it is near enough; the day, the room and the minutes
 * are always the ones that were said.
 */
class Nearby(lines: List<String>) {
    private class One(val ask: Ask, val parts: FloatArray, val keys: IntArray, val size: Float)

    private val rare = HashMap<Int, Float>()
    private val all: List<One>
    private val holds = HashMap<Int, MutableList<Int>>()

    init {
        val now = ZonedDateTime.now()
        val known = lines.distinct().mapNotNull { l -> Sentence.read(l, now).ask.takeIf(::plain)?.let { it to pieces(l) } }
        known.forEach { (_, p) -> p.keys.forEach { rare.merge(it, 1f, Float::plus) } }
        rare.entries.forEach { it.setValue(ln(1f + known.size / it.value)) }
        all = known.mapIndexed { i, (a, p) ->
            val k = p.keys.toIntArray(); val v = FloatArray(k.size) { p[k[it]]!! * rare[k[it]]!! }
            k.forEach { holds.getOrPut(it) { ArrayList() } += i }
            One(a, v, k, sqrt(v.sumOf { (it * it).toDouble() }).toFloat())
        }
    }

    private fun plain(a: Ask) = when (a) {
        is Ask.Play, is Ask.Open, is Ask.Find, is Ask.Remind, is Ask.Alarm, is Ask.Profile, is Ask.Unknown, is Ask.AgendaWhen, is Ask.Never, is Ask.Undo -> false
        // (nothing is stopped, closed or turned off because it sounded rather like it)
        is Ask.TimerStop, is Ask.Standby, is Ask.SleepAtEnd, is Ask.Snooze, is Ask.Close, is Ask.Save, is Ask.SeekTo, is Ask.Later, is Ask.Unsave, is Ask.Alike, is Ask.TimerAgain, is Ask.Yes, is Ask.RestartBox, is Ask.Back, is Ask.Waiting, is Ask.Chat, is Ask.LampsNow, is Ask.WhatsOn, is Ask.Help, is Ask.ShowList, is Ask.ClockIn, is Ask.DayOf -> false
        is Ask.Computer -> a.on
        is Ask.Scene -> a.kind != Ask.SceneKind.GoodNight
        is Ask.Opinion -> a.title == null
        else -> true
    }

    private fun pieces(s: String): Map<Int, Float> {
        val out = HashMap<Int, Float>()
        for (w in SpokenTime.words(s)) {
            // (numbers are not what makes two sentences alike)
            if (w.all { it.isDigit() }) continue
            out.merge(w.hashCode() * 31 + 7, 1f, Float::plus)
            val t = " $w "
            for (i in 0..t.length - 3) out.merge(t.substring(i, i + 3).hashCode(), 0.5f, Float::plus)
        }
        return out
    }

    /** What [text] most likely asks for, and how near it is (0..1); null when it is like nothing. */
    fun of(text: String, now: ZonedDateTime): Pair<Ask, Float>? {
        val p = pieces(text)
        if (p.isEmpty()) return null
        // (a piece nobody says to the box counts as a strange one: it makes the sentence less alike)
        val strange = ln(1f + all.size)
        val size = sqrt(p.entries.sumOf { (k, v) -> val x = v * (rare[k] ?: strange); (x * x).toDouble() }).toFloat()
        val sums = HashMap<Int, Float>()
        for ((k, v) in p) { val r = rare[k] ?: continue; for (i in holds[k]!!) { val o = all[i]; sums.merge(i, v * r * o.parts[o.keys.indexOf(k)], Float::plus) } }
        // (the nearest few vote: one odd sentence does not decide)
        val near = sums.entries.map { (i, s) -> all[i] to s / (size * all[i].size) }.sortedByDescending { it.second }.take(5)
        val top = near.firstOrNull() ?: return null
        val kind = near.groupBy { it.first.ask::class }.maxByOrNull { g -> g.value.sumOf { (it.second * it.second).toDouble() } }!!.value.first()
        return said(kind.first.ask, text, now)?.let { it to (if (kind === top) kind.second else kind.second * 0.95f) }
    }

    /** The same ask with the day, the minutes and the room of what was said. */
    private fun said(a: Ask, text: String, now: ZonedDateTime): Ask? {
        val w = SpokenTime.words(text)
        val length = SpokenTime.length(w)?.value
        val day = SpokenTime.day(w, now.toLocalDate())?.value
        return when (a) {
            is Ask.Timer -> length?.let { Ask.Timer(it, null) }
            is Ask.TimerMore -> length?.let { Ask.TimerMore(it) }
            is Ask.Sleep -> length?.let { Ask.Sleep((it / 60_000).toInt()) }
            is Ask.Seek -> length?.let { Ask.Seek(if (a.ms < 0) -it else it) } ?: a
            is Ask.Agenda -> SpokenTime.span(w, now.toLocalDate()).let { Ask.Agenda(it?.first, it?.second ?: 1) }
            is Ask.Weather -> SpokenTime.span(w, now.toLocalDate()).let { Ask.Weather(it?.first, (it?.second ?: 1).coerceAtMost(7)) }
            is Ask.Volume -> if (a.to != null) null else a
            is Ask.Lights -> if (a.level != null || a.colour != null) null else Sentence.room(text).let { r -> if (r != null && !r.contains('|')) null else a.copy(where = r, but = null) }
            is Ask.Opinion -> Verdicts.of(text)?.let { Ask.Opinion(null, it, text) }
            // (only of something to see: not "vad ska vi äta")
            is Ask.Suggest -> Sentence.wished(text).let { x -> if (x.isBlank() && w.none { SEEN.matches(it) }) null else Ask.Suggest(x) }
            else -> a
        }
    }

    companion object {
        const val ENOUGH = 0.58f
        /** Of a word or two. */
        const val SHORT = 0.8f
        private val SEEN = re("^(?:se|ses|sett|titta|tittar|kolla|kika|glo|film\\S*|serie\\S*|rulle|watch|see|movies?|films?|shows?|series|tips\\S*|förslag|rekommend\\S*|recommend\\S*|föreslå|suggest\\S*)$")
    }
}
