package com.lumera.app.album

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * How the album's pictures stand on its shelf: the newest first, the months (or the years, where a month
 * has only a picture or two) side by side with their names over them, in two rows once there are more than
 * a screen of them. Every picture has its own shape. All lengths are in dp from the shelf's own beginning;
 * place 0 is Add from phone, a picture's place is one more than in [order].
 */
internal class AlbumShelf(photos: List<Photo>) {
    /** One picture's place: how far along it begins, how wide it is, and which row it stands in. */
    class Spot(val photo: Photo, val row: Int, val x: Float, val wide: Float, /** Alone under its name it stands as high as both rows. */ val tall: Boolean = false) { val mid get() = x + wide / 2 }
    class Group(val title: String, val x: Float, val wide: Float)

    val rows = if (photos.size > ONE_ROW) 2 else 1
    val high = if (rows == 2) 60f else 100f
    /** All of it, from the first row's head to the last one's foot. */
    val whole = high * rows + GAP * (rows - 1)
    val spots: List<Spot>
    val groups: List<Group>
    /** The pictures as they stand, along the shelf. */
    val order: List<Photo>
    val long: Float

    init {
        val timed = photos.filter { it.taken > 0L }.sortedByDescending { it.taken }
        val c = Calendar.getInstance()
        fun key(p: Photo, months: Boolean): Int { c.timeInMillis = p.taken; return c.get(Calendar.YEAR) * 12 + (if (months) c.get(Calendar.MONTH) else 0) }
        val months = timed.isNotEmpty() && timed.size / timed.distinctBy { key(it, true) }.size.toFloat() >= 5f
        val name = SimpleDateFormat(if (months) "MMMM yyyy" else "yyyy", Locale.ENGLISH)
        // (those without a day of their own last, the ones that came last before the others)
        val undated = photos.filter { it.taken <= 0L }.sortedByDescending { it.added }
        val blocks = timed.groupBy { key(it, months) }.values.map { name.format(Date(it.first().taken)) to it } +
            (if (undated.isEmpty()) emptyList() else listOf((if (timed.isEmpty()) "" else "Without a date") to undated))
        val spots = ArrayList<Spot>()
        val groups = ArrayList<Group>()
        var x = ADD + GAP * 2
        blocks.forEach { (title, those) ->
            val end = FloatArray(rows) { x }
            val alone = rows == 2 && those.size == 1
            if (alone) those[0].let { p -> val wide = (whole * p.aspect).coerceIn(whole * 0.5f, whole * 1.6f); spots += Spot(p, 0, x, wide, tall = true); end[0] += wide + GAP }
            else those.forEach { p ->
                // (each next one where the row is shortest: time goes along both of them together)
                val row = end.indices.minByOrNull { end[it] }!!
                val wide = (high * p.aspect).coerceIn(high * 0.5f, high * 2.5f)
                spots += Spot(p, row, end[row], wide)
                end[row] += wide + GAP
            }
            val wide = max(end.max() - GAP - x, title.length * LETTER)
            groups += Group(title, x, wide)
            x += wide + GAP * 2.2f
        }
        this.spots = spots
        this.groups = groups
        order = spots.map { it.photo }
        long = x
    }

    fun placeOf(id: String?): Int = order.indexOfFirst { it.id == id } + 1

    /** The place beside [at] in the same row, [by] of them on; [at] itself at either end. [row]: where Add from phone leads. */
    fun side(at: Int, by: Int, row: Int): Int {
        if (spots.isEmpty()) return 0
        val mine = if (at == 0 || spots[at - 1].tall) row.coerceAtMost(rows - 1) else spots[at - 1].row
        val line = listOf(0) + spots.indices.filter { spots[it].row == mine || spots[it].tall }.map { it + 1 }
        return line[(line.indexOf(at).coerceAtLeast(0) + by).coerceIn(line.indices)]
    }

    /** The place over ([by] -1) or under (1) [at], or null where there is no row there. */
    fun other(at: Int, by: Int): Int? {
        val s = spots.getOrNull(at - 1) ?: return null
        if (s.tall) return null
        val to = s.row + by
        if (to !in 0 until rows) return null
        return spots.indices.filter { spots[it].row == to || spots[it].tall }.minByOrNull { abs(spots[it].mid - s.mid) }?.plus(1)
    }

    companion object {
        /** As many as one row shows with a glance along it. */
        const val ONE_ROW = 12
        const val GAP = 10f
        /** The width of Add from phone. */
        const val ADD = 104f
        private const val LETTER = 6.6f
    }
}
