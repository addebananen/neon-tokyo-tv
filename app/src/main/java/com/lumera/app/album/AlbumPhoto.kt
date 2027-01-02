package com.lumera.app.album

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.min

/**
 * One picture of your own in the album, kept as the file the phone sent, untouched: [w] x [h] are its
 * real pixels, the right way up. No view ever draws it larger than that (see [AlbumStage]).
 */
internal class Photo(
    val id: String,
    val file: File,
    val w: Int,
    val h: Int,
    /** When it was taken by the camera's own clock (ms), or 0 where the file doesn't say. */
    val taken: Long = 0L,
    /** When it landed here. */
    val added: Long = 0L,
    /** What it is about, as fractions of it: the faces, or the busiest part of a picture without any. */
    @Volatile var fx: Float = 0.5f,
    @Volatile var fy: Float = 0.42f,
    /** Its own light, for what stands round it. */
    val tone: Int = 0xFF2A3550.toInt(),
    /** How sharp it is, to choose the best of a burst. */
    val sharp: Float = 0f,
    /** For each corner (top left, top right, bottom left, bottom right) how busy it is, then how bright: where a clock can stand. */
    val corners: FloatArray = FloatArray(8) { 0.5f },
    /** [taken] is the camera's own, not when some program last saved it: only then do two so close make a burst. */
    val shot: Boolean = true,
    /** Where in it there is something to see: an [EYES] x [EYES] grid that sums to 1, or null where that was never looked for. */
    @Volatile var busy: FloatArray? = null,
    /** The faces found in it, three figures each: where the eyes are, as parts of it, and how far apart, as a part of its width. */
    @Volatile var faces: FloatArray? = null,
    /** How much of it is of each colour, by its [LIGHTS]: red, golden, green, blue, pink; null where that was never looked for. */
    val hues: FloatArray? = null,
    /** Which [AlbumFaces.FINDER] looked for its faces: an older one is asked again. */
    @Volatile var finder: Int = 0,
    /** Those in it whose faces can't be seen, a cat or two with their backs to one, four figures each: as [faces], then the [AlbumFolk.Body.kind]. */
    @Volatile var others: FloatArray? = null,
    /** What it was kept out of, a film or a video or a game, as it is told; null for a picture of one's own. */
    @Volatile var from: String? = null,
    /** A few words of one's own about it ([AlbumStore.write]), as on the back of a photograph. */
    @Volatile var words: String? = null
) {
    val aspect: Float get() = w.toFloat() / h
    /** A strip of it: drawn so wide in all, and from where the strip begins ([slice]); null for the whole of it. */
    var strip: Pair<Int, Int>? = null
        private set
    val upright: Boolean get() = h > w

    /** Everybody in it, as [faces]: those with a face to be seen first, then the [others]. */
    val heads: FloatArray? get() {
        val o = others ?: return faces
        kept?.let { if (it.first === o && it.second === faces) return it.third }
        val f = faces ?: FloatArray(0)
        return FloatArray(f.size + o.size / 4 * 3) { i -> if (i < f.size) f[i] else (i - f.size).let { o[it / 3 * 4 + it % 3] } }.also { kept = Triple(o, faces, it) }
    }
    @Volatile private var kept: Triple<FloatArray, FloatArray?, FloatArray>? = null

    /** How many of [kind] there are among the [others]. */
    fun many(kind: Int) = others?.let { o -> (0 until o.size / 4).count { o[it * 4 + 3].toInt() == kind } } ?: 0

    /** [other] is the same picture looked through again: what it is about, as that found. */
    fun seen(other: Photo) { fx = other.fx; fy = other.fy; busy = other.busy; faces = other.faces; others = other.others; finder = other.finder }

    /** The same picture in the file it is kept in, or drawn smaller ([k]) from another file of it. */
    fun kept(file: File, k: Float = 1f) = Photo(id, file, (w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1), taken, added, fx, fy, tone, sharp, corners, shot, busy, faces, hues, finder, others, from, words)

    /** The strip of it that begins [at] pixels in where all of it is drawn [full] wide. */
    fun slice(full: Int, at: Int) = kept(file).also { it.strip = full to at }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("file", file.name); put("w", w); put("h", h)
        put("taken", taken); put("added", added)
        put("fx", fx.toDouble()); put("fy", fy.toDouble())
        if (!shot) put("shot", false)
        busy?.let { b -> put("busy", JSONArray().also { a -> b.forEach { a.put((it * 10_000).toInt()) } }) }
        faces?.let { b -> put("faces", JSONArray().also { a -> b.forEach { a.put((it * 10_000).toInt()) } }) }
        hues?.let { b -> put("hues", JSONArray().also { a -> b.forEach { a.put((it * 1000).toInt()) } }) }
        others?.let { b -> put("others", JSONArray().also { a -> b.forEachIndexed { i, v -> a.put((if (i % 4 == 3) v else v * 10_000).toInt()) } }) }
        put("finder", finder)
        from?.let { put("from", it) }
        words?.let { put("words", it) }
        put("tone", tone); put("sharp", sharp.toDouble())
        put("corners", JSONArray().also { a -> corners.forEach { a.put((it * 1000).toInt()) } })
    }

    override fun equals(other: Any?): Boolean = other is Photo && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        const val EYES = 10
        const val LIGHTS = 5

        /** Which of the [LIGHTS] [colour] is of, or -1: of none, too grey or too dark to be any. */
        fun lightOf(colour: Int): Int {
            val r = colour shr 16 and 255
            val g = colour shr 8 and 255
            val b = colour and 255
            val top = maxOf(r, g, b)
            val span = top - minOf(r, g, b)
            if (top < 36 || span * 100 < top * 30) return -1
            val h = (when (top) { r -> (g - b) / span.toFloat(); g -> 2f + (b - r) / span.toFloat(); else -> 4f + (r - g) / span.toFloat() } * 60f + 360f) % 360f
            return when { h < 16f || h >= 342f -> 0; h < 54f -> 1; h in 72f..165f -> 2; h in 188f..252f -> 3; h in 285f..342f -> 4; else -> -1 }
        }

        fun of(o: JSONObject, dir: File): Photo? {
            val w = o.optInt("w")
            val h = o.optInt("h")
            if (w <= 0 || h <= 0) return null
            val c = o.optJSONArray("corners")
            return Photo(
                o.getString("id"), File(dir, o.getString("file")), w, h, o.optLong("taken"), o.optLong("added"),
                o.optDouble("fx", 0.5).toFloat(), o.optDouble("fy", 0.42).toFloat(),
                o.optInt("tone", 0xFF2A3550.toInt()), o.optDouble("sharp", 0.0).toFloat(),
                FloatArray(8) { i -> (c?.optInt(i, 500) ?: 500) / 1000f },
                o.optBoolean("shot", true),
                o.optJSONArray("busy")?.takeIf { it.length() == EYES * EYES }?.let { b -> FloatArray(EYES * EYES) { b.optInt(it) / 10_000f } },
                o.optJSONArray("faces")?.takeIf { it.length() >= 3 }?.let { b -> FloatArray(b.length() / 3 * 3) { b.optInt(it) / 10_000f } },
                o.optJSONArray("hues")?.takeIf { it.length() == LIGHTS }?.let { b -> FloatArray(LIGHTS) { b.optInt(it) / 1000f } },
                o.optInt("finder"),
                o.optJSONArray("others")?.takeIf { it.length() >= 4 }?.let { b -> FloatArray(b.length() / 4 * 4) { i -> if (i % 4 == 3) b.optInt(i).toFloat() else b.optInt(i) / 10_000f } },
                o.optString("from").ifBlank { null },
                o.optString("words").ifBlank { null }
            )
        }
    }
}

/** The order the album is gone through. */
internal enum class AlbumOrder(val key: String) {
    /** By moment: pictures taken together stand together, the moments shuffled. */
    Moments("moments"),
    /** As they were taken, the oldest first. */
    Time("time");

    companion object {
        fun of(key: String?): AlbumOrder = entries.firstOrNull { it.key == key } ?: Moments
    }
}

/**
 * The album laid out in the order it is shown, as a pack of cards: [take] deals one and puts it last.
 * One that already stands on the screen is passed over while there are others.
 */
internal class AlbumDeck(photos: List<Photo>, order: AlbumOrder, now: Long, private val rnd: java.util.Random = java.util.Random()) {
    private val cards = ArrayDeque(arrange(photos, order, now, rnd))
    private val loose = order == AlbumOrder.Moments
    private val standing = HashMap<String, Int>()

    val size: Int get() = cards.size

    /** The next [n], nothing dealt; those already on the screen last. */
    fun ahead(n: Int): List<Photo> {
        val free = cards.filter { it.id !in standing }
        return if (free.size >= n) free.take(n) else free + cards.filter { it.id in standing }.take(n - free.size)
    }

    /** The next [n] for a view on [thread]: those of it that are free and not in [dealt], while at least [least] are left; then the others after them. */
    fun ahead(n: Int, thread: AlbumThread?, dealt: Set<String>, least: Int): List<Photo> {
        if (thread == null) return ahead(n)
        val on = cards.filter { it.id !in standing && it.id !in dealt && it in thread }
        return if (on.size >= min(n, least)) on.take(n) else (on + ahead(n + on.size).filter { it !in on }).take(n)
    }

    fun take(): Photo = take(ahead(1).first())

    /** What stands on the screen from the pack [other], before this one took its place. */
    fun standing(other: AlbumDeck) = apply { standing.putAll(other.standing) }

    fun take(photo: Photo): Photo {
        standing[photo.id] = (standing[photo.id] ?: 0) + 1
        // (one just taken out of the album, or a burst's other, is shown where it was asked for and never dealt)
        if (!cards.remove(photo)) return photo
        // (a little loose going back in, so an album gone through a second time isn't the same film)
        val back = if (loose) rnd.nextInt(cards.size / 5 + 1) else 0
        cards.add(cards.size - back, photo)
        return photo
    }

    /** All of them, as they lie now. */
    fun all(): List<Photo> = cards.toList()

    fun has(photo: Photo): Boolean = photo in cards

    /** [photo] has left the screen. */
    fun leave(photo: Photo) {
        val n = (standing[photo.id] ?: return) - 1
        if (n <= 0) standing.remove(photo.id) else standing[photo.id] = n
    }

    companion object {
        /** How many of [photos] the show has once each burst is one. */
        fun many(photos: List<Photo>): Int = arrange(photos, AlbumOrder.Time, 0L, java.util.Random(1)).size

        private const val HOUR = 3_600_000L
        /** Longer than this between two pictures and they are of different moments. */
        private const val APART = 3 * HOUR
        /** So close they are one press of the button: the sharpest of them stands for all. */
        private const val BURST = 2_500L
        private const val MOMENT_MOST = 6
        private val DAYS_TO = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)

        fun arrange(photos: List<Photo>, order: AlbumOrder, now: Long, rnd: java.util.Random): List<Photo> {
            val timed = photos.filter { it.taken > 0L }.sortedBy { it.taken }
            val untimed = photos.filter { it.taken <= 0L }
            val single = ArrayList<Photo>()
            for (p in timed) {
                val last = single.lastOrNull()
                val burst = last != null && p.shot && last.shot && p.taken - last.taken < BURST && p.upright == last.upright
                if (!burst) single.add(p) else if (p.sharp > last!!.sharp) single[single.size - 1] = p
            }
            if (order == AlbumOrder.Time) return single + untimed.sortedBy { it.added }
            val moments = ArrayList<MutableList<Photo>>()
            for (p in single) {
                val last = moments.lastOrNull()
                if (last == null || p.taken - last.last().taken > APART || last.size >= MOMENT_MOST) moments.add(mutableListOf(p)) else last.add(p)
            }
            untimed.forEach { moments.add(mutableListOf(it)) }
            moments.shuffle(rnd)
            // The same days in earlier years first: what one would like to be reminded of today
            // (the days worked out once, each moment looked at once: asked anew at every comparison, a large
            // album's opening waited a third of a second for it, critic round 27)
            val days = daysOf(now)
            val (these, rest) = moments.partition { it.first().from == null && yearsAgo(it.first().taken, days) != null }
            return (these + rest).flatten()
        }

        /** How many years ago to the day (three days either way) [taken] was, or null. */
        fun yearsAgo(taken: Long, now: Long): Int? = if (taken <= 0L) null else yearsAgo(taken, daysOf(now))

        /**
         * These very days in an earlier year, as one says it, or null. Over the turn of the year, where the years
         * between and the years on the calendar are not the same number, it is said by the calendar: one picture
         * was of "three years ago" and the next of the same 2024 of "two" (whole-OS critic, round 66).
         */
        fun memory(taken: Long, now: Long): String? {
            val ago = yearsAgo(taken, now) ?: return null
            val cal = java.util.Calendar.getInstance()
            cal.timeInMillis = now
            val year = cal.get(java.util.Calendar.YEAR)
            cal.timeInMillis = taken
            val then = cal.get(java.util.Calendar.YEAR)
            return if (then + ago == year) "${AlbumStage.spelt(ago)} $AGO" else "${if (cal.get(java.util.Calendar.MONTH) == 0) FIRST else LAST} $then"
        }

        private const val AGO = "ago this week"
        private const val FIRST = "The first days of"
        private const val LAST = "The last days of"
        /** Whether [words] are of these very days in another year. */
        fun isMemory(words: String?) = words != null && (words.endsWith(AGO) || words.startsWith(FIRST) || words.startsWith(LAST))

        /** The day of [now] and three either way, the nearest first: month, day of the month, year. */
        private fun daysOf(now: Long): List<IntArray> = intArrayOf(0, -1, 1, -2, 2, -3, 3).map { off ->
            java.util.Calendar.getInstance().run {
                timeInMillis = now
                add(java.util.Calendar.DAY_OF_YEAR, off)
                intArrayOf(get(java.util.Calendar.MONTH), get(java.util.Calendar.DAY_OF_MONTH), get(java.util.Calendar.YEAR))
            }
        }

        /** A year as it was about this day: [week] when that is these very days, else the nearest to them that it has. */
        class Then(val year: Int, val ago: Int, val week: Boolean, val photos: List<Photo>)

        /**
         * Every year [photos] has, the oldest first, each by what it has nearest this day of the year.
         * With two years or more that have these very days, only those.
         */
        fun thisDay(photos: List<Photo>, now: Long): List<Then> {
            val cal = java.util.Calendar.getInstance()
            // (the day by its date, as if no year had a 29 February: by its number this week was another one after a leap year)
            fun on(t: Long): Pair<Int, Int> { cal.timeInMillis = t; val m = cal.get(java.util.Calendar.MONTH); return cal.get(java.util.Calendar.YEAR) to DAYS_TO[m] + cal.get(java.util.Calendar.DAY_OF_MONTH).let { if (m == 1) min(it, 28) else it } }
            val (year, day) = on(now)
            class Dated(val p: Photo, val year: Int, val off: Int)
            val dated = photos.filter { it.taken in 1..now && it.from == null }.map { p ->
                val (y, d) = on(p.taken)
                // (the turn of the year in the middle of these days: 2 January belongs to the evening before it)
                val off = d - day
                if (off > 350) Dated(p, y + 1, off - 365) else if (off < -350) Dated(p, y - 1, off + 365) else Dated(p, y, off)
            }
            val all = dated.groupBy { it.year }.toSortedMap().map { (y, of) ->
                val near = of.minByOrNull { kotlin.math.abs(it.off) }!!
                val these = of.filter { kotlin.math.abs(it.off - near.off) <= 3 }.map { it.p }.sortedBy { it.taken }
                // (told by the year on the calendar: 2 January may be of "three years ago this week" and yet of the year after)
                Then(on(these.first().taken).first, year - y, kotlin.math.abs(near.off) <= 3, these)
            }
            val week = all.filter { it.week && it.ago > 0 }
            return if (week.size >= 2) week else all
        }

        /** This month in the years before, the oldest first. */
        fun thisMonth(photos: List<Photo>, now: Long): List<Then> {
            val cal = java.util.Calendar.getInstance()
            fun on(t: Long): Pair<Int, Int> { cal.timeInMillis = t; return cal.get(java.util.Calendar.YEAR) to cal.get(java.util.Calendar.MONTH) }
            val (year, month) = on(now)
            return photos.filter { it.taken in 1..now && it.from == null }.groupBy { on(it.taken) }.filterKeys { it.second == month && it.first < year }
                .map { (at, those) -> Then(at.first, year - at.first, false, those.sortedBy { it.taken }) }.sortedBy { it.year }
        }

        private fun yearsAgo(taken: Long, days: List<IntArray>): Int? {
            if (taken <= 0L) return null
            val then = java.util.Calendar.getInstance().apply { timeInMillis = taken }
            val month = then.get(java.util.Calendar.MONTH)
            val day = then.get(java.util.Calendar.DAY_OF_MONTH)
            val year = then.get(java.util.Calendar.YEAR)
            for (d in days) if (d[0] == month && d[1] == day && d[2] - year >= 1) return d[2] - year
            return null
        }
    }
}
