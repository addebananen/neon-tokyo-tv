package com.lumera.app.album

import java.util.Calendar

/** What some of the album's pictures have in common: a summer, the Saturdays, the blue ones. A view of the mix is made of one of these. */
internal class AlbumThread(
    val key: String,
    /** As it is told under the clock. */
    val title: String,
    /** The title says when already, so no date is written beside it. */
    val dated: Boolean,
    /** How gladly it is chosen: a week away before "the green ones". */
    val worth: Float,
    val photos: List<Photo>
) {
    private val ids = photos.mapTo(HashSet()) { it.id }
    operator fun contains(p: Photo) = p.id in ids
}

/** The threads that run through an album, found once for as long as it is the same. */
internal object AlbumThreads {
    /** One more each time the album has been looked through for who is in it: what runs through it may be more now. */
    @Volatile var looked = 0
    /** Fewer than this have nothing in common worth telling. */
    const val LEAST = 6
    /** So much of a picture is of one colour before it is one of the blue ones. */
    private const val MUCH = 0.3f
    private val MONTHS = arrayOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

    fun of(photos: List<Photo>): List<AlbumThread> {
        if (photos.size < LEAST) return emptyList()
        val found = ArrayList<AlbumThread>()
        // (a face in a film is nobody one knows: what is told of an evening or of people is of one's own pictures alone)
        val own = photos.filter { it.from == null }
        // (one that is nearly all of the album says nothing about it)
        val most = photos.size * 7 / 10
        fun add(key: String, title: String, dated: Boolean, worth: Float, of: List<Photo>) {
            if (of.size in LEAST..most && found.none { it.photos.size == of.size && of.all { p -> p in it } }) found.add(AlbumThread(key, title, dated, worth, of))
        }
        class Dated(val p: Photo, c: Calendar) {
            val year = c.get(Calendar.YEAR)
            val month = c.get(Calendar.MONTH)
            val date = c.get(Calendar.DAY_OF_MONTH)
            val hour = c.get(Calendar.HOUR_OF_DAY)
            val weekday = c.get(Calendar.DAY_OF_WEEK)
        }
        val cal = Calendar.getInstance()
        val dated = own.filter { it.taken > 0L }.sortedBy { it.taken }.map { cal.timeInMillis = it.taken; Dated(it, cal) }

        // When: one day, one month, one season
        dated.groupBy { Triple(it.year, it.month, it.date) }.forEach { (d, of) -> add("d$d", "${d.third} ${MONTHS[d.second]} ${d.first}", true, 1.3f, of.map { it.p }) }
        dated.groupBy { it.year to it.month }.forEach { (m, of) -> add("m$m", "${MONTHS[m.second]} ${m.first}", true, 1.2f, of.map { it.p }) }
        // (December belongs to the winter of the year after)
        dated.groupBy { (if (it.month == 11) it.year + 1 else it.year) to (it.month + 1) % 12 / 3 }.forEach { (q, of) ->
            val (year, season) = q
            val title = when (season) { 0 -> "Winter ${year - 1}\u2013${"%02d".format(year % 100)}"; 1 -> "Spring $year"; 2 -> "Summer $year"; else -> "Autumn $year" }
            add("s$q", title, true, 1.2f, of.map { it.p })
        }
        // The same days, whatever the year
        fun every(key: String, title: String, worth: Float, which: (Dated) -> Boolean) {
            val of = dated.filter(which)
            // (of one year alone it is that year's, and told so above)
            if (of.map { it.year }.distinct().size > 1) add(key, title, false, worth, of.map { it.p })
        }
        every("christmas", "Christmases", 1.5f) { it.month == 11 && it.date in 23..26 }
        every("newyear", "New Year\u2019s", 1.5f) { (it.month == 11 && it.date == 31) || (it.month == 0 && it.date == 1) }
        if (java.util.TimeZone.getDefault().id in listOf("Europe/Stockholm", "Europe/Helsinki")) every("midsummer", "Midsummers", 1.5f) { it.month == 5 && it.date in 19..26 }
        // (the hour only where it is the camera's own)
        every("late", "Late evenings", 1.1f) { it.p.shot && (it.hour >= 22 || it.hour < 3) }
        every("early", "Early mornings", 1.1f) { it.p.shot && it.hour in 4..7 }
        every("fri", "Fridays", 0.5f) { it.p.shot && it.weekday == Calendar.FRIDAY }
        every("sat", "Saturdays", 0.55f) { it.p.shot && it.weekday == Calendar.SATURDAY }
        every("sun", "Sundays", 0.55f) { it.p.shot && it.weekday == Calendar.SUNDAY }

        // What is in them
        // (somebody one can see the face of: a poster over a street and two far off on a hill were "Faces", critic 5)
        fun near(p: Photo, d: Float) = p.faces?.let { f -> (0 until f.size / 3).count { f[it * 3 + 2] >= d } } ?: 0
        add("together", "Together", false, 1.3f, own.filter { near(it, 0.022f) >= 2 })
        // (near enough to be somebody: a singer on a poster over a crossing was "People", critic 9)
        add("faces", "Familiar faces", false, 0.9f, own.filter { near(it, 0.045f) >= 1 })
        // (the cat of the house, and every other animal one stopped for)
        val beasts = own.filter { p -> p.others?.let { o -> (0 until o.size / 4).any { o[it * 4 + 3] > 0f } } == true }
        add("beasts", when { beasts.all { it.many(AlbumFolk.CAT) > 0 } -> "All the cats"; beasts.all { it.many(AlbumFolk.DOG) > 0 } -> "All the dogs"; else -> "The animals" }, false, 1.35f, beasts)
        add("screen", "Moments you stopped at", false, 1.1f, photos.filter { it.from != null })
        // Their own light: the colour most of what one sees in them is of, not the mean of it all
        listOf("red" to "The red ones", "golden" to "The golden ones", "green" to "The green ones", "blue" to "The blue ones", "pink" to "The pink ones").forEachIndexed { i, (key, title) ->
            add(key, title, false, 1f, photos.filter { p -> p.hues?.let { h -> h[i] >= MUCH && h[i] >= 1.6f * (h.indices.filter { it != i }.maxOf { h[it] }) } == true })
        }

        // The ends of it
        if (dated.size >= 40 && dated.last().year - dated.first().year >= 2) add("first", "The oldest ones", false, 1f, dated.take(24).map { it.p })
        if (dated.size >= 40) add("latest", "The latest", false, 1.1f, dated.takeLast(24).map { it.p })
        return found
    }

    /** How many a view needs of a thread for it to be told of more than its first moments. */
    fun need(view: AlbumView) = when (view) {
        AlbumView.Rivers -> 10
        AlbumView.Lanterns -> 10
        AlbumView.Sheet -> 12
        AlbumView.Prints, AlbumView.Mosaic -> 9
        else -> LEAST
    }

    /** One of [threads] for [view] with [through] in it (any, when null), none of those told [lately], the ones worth telling first. */
    fun next(threads: List<AlbumThread>, view: AlbumView, through: Photo?, lately: Collection<String>, rnd: java.util.Random): AlbumThread? =
        if (view == AlbumView.Day || view == AlbumView.Mix) null
        else threads.filter { it.key !in lately && it.photos.size >= need(view) && (through == null || through in it) }.maxByOrNull { it.worth * (0.55f + 0.45f * rnd.nextFloat()) }
}
