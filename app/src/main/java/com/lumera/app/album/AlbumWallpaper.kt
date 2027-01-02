package com.lumera.app.album

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import com.lumera.app.launcher.HomeProfiles
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A picture of your own behind Home. One with the pixels for it fills the screen, cut round what it
 * is of; one without is never drawn larger than it is: it stands at its real size in the upper right corner, its
 * edges melting into a night of its own light, where Home's clock and rows have the calm side.
 */
internal object AlbumWallpaper {
    private const val PREFS = "neon_album"
    const val W = 3840
    const val H = 2160
    private const val MOST = 24_000_000f

    /** How [photo] would be placed: true when it fills the whole screen with its own pixels. */
    fun fills(photo: Photo, w: Int = W, h: Int = H): Boolean = photo.w >= w * 0.996f && photo.h >= h * 0.996f && photo.aspect > 1.15f

    /** The picture of Home's whole screen, [w] x [h]; [read] reads the photo to a size, [place]: where it was moved to. */
    fun compose(photo: Photo, w: Int = W, h: Int = H, place: Place? = null, read: (Photo, Int, Int) -> Bitmap?): Bitmap? {
        val at = place ?: placed(photo, w, h)
        val b = read(photo, (photo.w * at.k).roundToInt().coerceIn(1, photo.w), (photo.h * at.k).roundToInt().coerceIn(1, photo.h)) ?: return null
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val r = rect(photo, at, w, h)
        val wall = AlbumWall(photo, w, h, read)
        val mate = at.beside
        if (mate == null) wall.field = wall.carried(r)
        wall.draw(Canvas(out), b, r, if (mate != null) 1f else 0f)
        if (mate != null) {
            // (one that can't be read leaves no half in the dark: the other stands alone)
            val m = beside(mate, w, h)
            val mb = read(mate, (mate.w * m.k).roundToInt().coerceIn(1, mate.w), (mate.h * m.k).roundToInt().coerceIn(1, mate.h)) ?: run { b.recycle(); out.recycle(); return compose(photo, w, h, placed(photo, w, h), read) }
            wall.mate(Canvas(out), mb, rect(mate, m, w, h), 1f)
            mb.recycle()
        }
        wall.calm(Canvas(out))
        b.recycle()
        return out
    }

    /**
     * Where a picture stands behind Home: [x] and [y] 0..1 from one end to the other of the room it has
     * to move in, along each side; [k] of its own pixels for one, never more than 1. [beside]: an
     * upright one that shares the screen with it, itself in the right half and the other in the left.
     */
    internal data class Place(val x: Float, val y: Float, val k: Float, val beside: Photo? = null)

    // ---- Two upright ones side by side ----

    /** Whether [photo] fills half of the screen with its own pixels. */
    fun halves(photo: Photo, w: Int = W, h: Int = H) = photo.aspect in 0.4f..(w * 0.5f / h) && photo.w >= w * (0.5f + SEAM / 2) && photo.h >= h * 0.996f

    /** How wide the two go over into each other, of the screen: a dark line between them split the wall (whole-OS critic, round 66). */
    const val SEAM = 0.02f

    private fun half(photo: Photo, w: Int, h: Int) = max(w * (0.5f + SEAM / 2) / photo.w, h.toFloat() / photo.h).coerceAtMost(1f)

    /** [photo] in the right half, where most of it is seen, with [mate] in the left. */
    fun paired(photo: Photo, mate: Photo, w: Int = W, h: Int = H): Place = high(photo, true, w, h).copy(beside = mate)

    /** Where the one in the left half stands. */
    fun beside(mate: Photo, w: Int = W, h: Int = H): Place = high(mate, false, w, h)

    /** Where [photo] stands best in its own half: as far to the sides and up and down as it has more than that half takes. */
    private fun high(photo: Photo, right: Boolean, w: Int, h: Int): Place {
        val k = half(photo, w, h)
        val pw = photo.w * k / w
        val inner = 0.5f + SEAM / 2
        val ends = if (right) 1f - pw to 1f - inner else inner - pw to 0f
        val steps = if (pw > inner + 0.01f) 6 else 0
        var best = Place(if (right) 1f else 0f, 0f, k)
        var most = -99f
        for (i in 0..steps) for (j in 0..16) {
            // (a place is told by what is left over beside it: one that reaches past the middle is beyond its own ends)
            val x = (ends.first + (ends.second - ends.first) * (if (steps == 0) 0f else i / steps.toFloat())) / (1f - pw)
            val at = Place(x, j / 16f, k)
            val v = worth(photo, at, w, h, side(right)) + (if (clear(photo, at, w, h, side(right))) 1f else 0f)
            if (v > most + 0.0005f) { most = v; best = at }
        }
        return best
    }

    /** What is seen of the one in the [right] half, or the left, from where the two begin to go over into each other. */
    private fun side(right: Boolean) = if (right) 0.5f + SEAM / 4..1f else 0f..0.5f - SEAM / 4

    /** Those of [all] that can stand beside [photo], the ones taken nearest it first; none when it isn't one for that itself. */
    fun mates(photo: Photo, all: List<Photo>, w: Int = W, h: Int = H): List<Photo> {
        if (!halves(photo, w, h) || !clear(photo, high(photo, true, w, h), w, h, side(true))) return emptyList()
        // (the other of a burst is no company)
        fun apart(p: Photo) = kotlin.math.abs(p.taken - photo.taken)
        return all.filter { it.id != photo.id && halves(it, w, h) && !(it.taken > 0 && photo.taken > 0 && apart(it) < 4_000L) && leftOf(it, w, h) }
            // (of the same day first, then the same week; among those the one as bright as this where they meet)
            .sortedWith(compareBy<Photo> { if (it.taken <= 0 || photo.taken <= 0) 9L else when (apart(it) / 3_600_000L) { in 0L..19L -> 0L; in 20L..191L -> 1L; else -> 9L } }
                .thenBy { kotlin.math.abs(it.corners[5] - photo.corners[4]) + kotlin.math.abs(it.corners[7] - photo.corners[6]) }.thenBy { apart(it) }).take(12)
    }

    /** Whether everybody in [p] is seen with it in the left half; kept, an album has hundreds to ask of. */
    private val lefts = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private fun leftOf(p: Photo, w: Int, h: Int) = p.heads == null || lefts.getOrPut("${p.id}|${p.finder}|$w|$homeTabs") { clear(p, beside(p, w, h), w, h, side(false)) }

    /** What two that stand side by side have in common, in words. */
    fun together(a: Photo, b: Photo): String {
        val d = if (a.taken > 0 && b.taken > 0) kotlin.math.abs(a.taken - b.taken) / 3_600_000L else Long.MAX_VALUE
        return if (d < 20) "Two of the same day" else if (d < 24 * 8) "Two of the same week" else "Two side by side"
    }

    /** [photo] at [at] on a screen of [w] x [h], on whole pixels. */
    fun rect(photo: Photo, at: Place, w: Int = W, h: Int = H): RectF {
        val (left, top) = corner(photo, at, w, h)
        return RectF(left, top, left + (photo.w * at.k).roundToInt(), top + (photo.h * at.k).roundToInt())
    }

    /** Its upper left corner there. */
    fun corner(photo: Photo, at: Place, w: Int = W, h: Int = H): Pair<Float, Float> =
        ((w - (photo.w * at.k).roundToInt()) * at.x).roundToInt().toFloat() to ((h - (photo.h * at.k).roundToInt()) * at.y).roundToInt().toFloat()

    /**
     * Where it stands before anyone has moved it: over the whole screen, or at the right edge when it
     * hasn't the pixels for that; and there where most of what is to be seen in it is seen, in the part
     * Home leaves free (a face had the profile's letter over its eye, and a cat sat behind the tiles).
     */
    fun placed(photo: Photo, w: Int = W, h: Int = H): Place {
        if (fills(photo, w, h)) {
            val cover = max(w.toFloat() / photo.w, h.toFloat() / photo.h).coerceAtMost(1f)
            // (a little nearer when that brings it out from behind Home, never past its own pixels)
            var best = best(photo, cover, w, h)
            var most = worth(photo, best, w, h)
            for (i in 1..4) {
                val k = min(1f, cover * (1f + 0.07f * i))
                if (k <= best.k * 1.01f) break
                val at = best(photo, k, w, h)
                val v = worth(photo, at, w, h) - 0.5f * (k / cover - 1f)
                if (v > most + 0.02f) { most = v; best = at }
            }
            // Somebody is hidden wherever it stands: a little smaller, let go at the left and the foot as one that
            // hasn't the pixels is (a boy's mouth was behind a tile, and a guest's whole face under the clock, critic 5)
            // (for somebody the picture is of: not for a poster over a street)
            // (and so for one whose hair the top of the screen cut, critic 8)
            most -= 0.5f * cut(photo, best, w, h)
            if ((photo.heads?.let { f -> (0 until f.size / 3).maxOf { f[it * 3 + 2] } } ?: 0f) >= 0.03f && (!clear(photo, best, w, h) || cut(photo, best, w, h) > 0f)) for (i in 1..5) {
                val k = cover * (1f - 0.05f * i)
                val at = best(photo, k, w, h)
                val cut = cut(photo, at, w, h)
                val free = clear(photo, at, w, h) && cut <= 0f
                val v = worth(photo, at, w, h) - 0.9f * (1f - k / cover) - 0.5f * cut
                if (free || v > most + 0.04f) { most = v; best = at }
                if (free) break
            }
            return best
        }
        // As large as it is and the screen allows, at the right edge: one let go on all four sides floats
        // like a cut-out. And smaller, down to the whole of it, where that keeps somebody's head on the screen
        val most = widest(photo, w, h)
        val least = min(most, h.toFloat() / photo.h)
        var best = best(photo, most, w, h)
        var top = worth(photo, best, w, h)
        if (least < most * 0.97f) for (i in 1..5) {
            val k = most + (least - most) * i / 5f
            val at = best(photo, k, w, h)
            val v = worth(photo, at, w, h) - 0.3f * (1f - k / most)
            if (v > top + 0.02f) { top = v; best = at }
        }
        // Nobody in it is seen even so: smaller still, up over the tiles (a cat's face sat behind a widget)
        if (photo.heads != null && !anybody(photo, best, w, h)) for (i in 1..6) {
            val at = best(photo, min(most, h.toFloat() / photo.h) * (1f - 0.07f * i), w, h)
            if (anybody(photo, at, w, h)) return at
        }
        return best
    }

    /** The largest one that doesn't fill the screen stands by itself. */
    private fun widest(photo: Photo, w: Int, h: Int) = min(1f, max(h.toFloat() / photo.h, min(w * 0.66f / photo.w, 1f)))

    /** How far down Home its tabs begin, of the screen: Home says so itself as it lies ([NeonHomeScreen]); its tiles begin [TILES] under them. */
    @Volatile var homeTabs = 0.409f
    const val TILES = 0.122f

    /**
     * How far to the right one narrower than the screen stands: at its edge; but one narrower than half of it a
     * little in from there, and it melts away on both sides (at the edge four fifths of Home were dark, critic 6).
     */
    private fun aside(photo: Photo, k: Float, w: Int): Float {
        val wide = photo.w * k / w
        // (not a pale one: that was a beam of light with nothing round it)
        return if (wide >= 0.5f || photo.w * k < w * 0.2f || max(photo.corners[4], photo.corners[5]) > 0.62f) 1f else ((0.66f - wide / 2) / (1f - wide)).coerceIn(0f, 1f)
    }

    /** The best place there is for it at the size [k]. */
    private fun best(photo: Photo, k: Float, w: Int, h: Int): Place {
        val wide = photo.w * k > w + 1f
        val low = photo.h * k < h - 1f
        var best = Place(1f, 0f, k)
        var most = -9f
        for (i in 0..(if (wide) 12 else 0)) for (j in 0..12) {
            val at = Place(if (wide) i / 12f else aside(photo, k, w), j / 12f, k)
            // (at the top edge it has one side less to melt away)
            val v = worth(photo, at, w, h) + (if (low && j == 0) 0.1f else 0f) - (if (low) j * 0.012f else 0f)
            if (v > most + 0.0005f) { most = v; best = at }
        }
        return best
    }

    /** How much of what there is to see in [photo] is seen on Home with it at [at]: up to 1. */
    fun worth(photo: Photo, at: Place, w: Int = W, h: Int = H, /** From where to where across the screen it is seen. */ part: ClosedFloatingPointRange<Float> = 0f..1f): Float {
        val n = Photo.EYES
        val left = (w - photo.w * at.k) * at.x / w
        val top = (h - photo.h * at.k) * at.y / h
        val pw = photo.w * at.k / w
        val ph = photo.h * at.k / h
        var sum = 0f
        var all = 0f
        for (y in 0 until n) for (x in 0 until n) {
            val u = (x + 0.5f) / n
            val v = (y + 0.5f) / n
            val seen = photo.busy?.get(y * n + x) ?: kotlin.math.exp(-((u - photo.fx) / 0.16f).let { it * it } - ((v - photo.fy) / 0.2f).let { it * it })
            // (nobody misses the ground they stand on as much as the heads they lost: the lower in it, the less)
            val of = seen * (1.25f - 0.75f * v)
            all += of
            sum += of * (if (left + u * pw in part) free(left + u * pw, top + v * ph) else -0.35f)
        }
        var worth = if (all > 0f) sum / all else 0f
        // A head off the screen, or behind something of Home's, is worse than any amount of nothing
        photo.heads?.let { f ->
            val each = max(3f / f.size, 0.34f)
            for (i in 0 until f.size / 3) {
                val d = f[i * 3 + 2] * photo.w
                val x0 = left + (f[i * 3] - 1.1f * d / photo.w) * pw; val x1 = left + (f[i * 3] + 1.1f * d / photo.w) * pw
                val y0 = top + (f[i * 3 + 1] - 1.7f * d / photo.h) * ph; val y1 = top + (f[i * 3 + 1] + 1.7f * d / photo.h) * ph
                val seen = max(0f, min(part.endInclusive, x1) - max(part.start, x0)) * max(0f, min(1f, y1) - max(0f, y0)) / max(1e-6f, (x1 - x0) * (y1 - y0))
                val behind = max(0f, y1 - max(y0, homeTabs + TILES)) / max(1e-6f, y1 - y0)
                // (a passer-by far off less than somebody the picture is of)
                worth -= each * (f[i * 3 + 2] / 0.03f).coerceIn(0.35f, 1f) * (1.3f * (1f - seen) + 0.8f * behind.coerceIn(0f, 1f) + (if (worded(x0, y0, x1, y1)) 0.35f else 0f))
            }
        }
        return worth
    }

    /** Whether something there lies under Home's round buttons, its clock or its tabs, or what is said at the far end of those. */
    private fun worded(x0: Float, y0: Float, x1: Float, y1: Float): Boolean {
        fun over(a: Float, b: Float, c: Float, d: Float) = x1 > a && x0 < c && y1 > b && y0 < d
        return over(0.77f, 0.06f, 0.945f, 0.13f) || over(0.058f, 0.07f, 0.235f, 0.185f) || over(0.058f, homeTabs, 0.34f, homeTabs + 0.05f) || over(0.775f, homeTabs, 0.945f, homeTabs + 0.05f)
    }

    /** Everybody in [photo] at [at] is seen: no head off the screen, behind Home's tiles or under its words. */
    fun clear(photo: Photo, at: Place, w: Int = W, h: Int = H, part: ClosedFloatingPointRange<Float> = 0f..1f): Boolean {
        return seen(photo, at, w, h, part).all { it }
    }

    /** How much of the hair of one of those [photo] is of the top of the screen cuts off, in heads, where the picture itself has more of it. */
    private fun cut(photo: Photo, at: Place, w: Int, h: Int): Float {
        val f = photo.heads ?: return 0f
        val most = (0 until f.size / 3).maxOf { f[it * 3 + 2] }
        val top = (h - photo.h * at.k) * at.y
        return (0 until f.size / 3).maxOf { i ->
            val d = f[i * 3 + 2] * photo.w
            val hair = (f[i * 3 + 1] * photo.h - 2.2f * d).coerceAtLeast(0f)
            if (f[i * 3 + 2] >= 0.45f * most) (-(top + hair * at.k) / (d * at.k)).coerceIn(0f, 2f) else 0f
        }
    }

    /** Whether anybody at all in it is seen whole there. */
    private fun anybody(photo: Photo, at: Place, w: Int, h: Int) = seen(photo, at, w, h, 0f..1f).any { it }

    /** For each face in [photo] whether it is seen there. */
    private fun seen(photo: Photo, at: Place, w: Int, h: Int, part: ClosedFloatingPointRange<Float>): List<Boolean> {
        val f = photo.heads ?: return emptyList()
        val left = (w - photo.w * at.k) * at.x / w
        val top = (h - photo.h * at.k) * at.y / h
        val pw = photo.w * at.k / w
        val ph = photo.h * at.k / h
        return (0 until f.size / 3).map { i ->
            val d = f[i * 3 + 2] * photo.w
            val x = left + f[i * 3] * pw
            val y = top + f[i * 3 + 1] * ph
            val rx = 0.8f * d / photo.w * pw
            val ry = 1.1f * d / photo.h * ph
            !(x - rx < part.start || x + rx > part.endInclusive || y - ry < 0f || y + ry > homeTabs + TILES + 0.01f || worded(x - rx, y - ry, x + rx, y + ry))
        }
    }

    /** Where the heads of those [photo] is of are on Home with it at [at], each as its middle and its half width and height, of the screen; nobody far off. */
    fun heads(photo: Photo, at: Place, w: Int = W, h: Int = H): List<FloatArray> {
        val f = photo.heads ?: return emptyList()
        val (left, top) = corner(photo, at, w, h)
        val most = (0 until f.size / 3).maxOfOrNull { f[it * 3 + 2] } ?: return emptyList()
        return (0 until f.size / 3).filter { f[it * 3 + 2] >= 0.45f * most }.map { i ->
            val d = f[i * 3 + 2] * photo.w * at.k
            floatArrayOf((left + f[i * 3] * photo.w * at.k) / w, (top + f[i * 3 + 1] * photo.h * at.k) / h, 0.6f * d / w, 0.8f * d / h)
        } + (at.beside?.let { heads(it, beside(it, w, h), w, h) } ?: emptyList())
    }

    /** What a place on Home is worth to a picture behind it: 1 where nothing of Home's lies over it. */
    private fun free(x: Float, y: Float): Float = when {
        x < 0f || x > 1f || y < 0f || y > 1f -> -0.35f
        // its tiles, and what is under them
        y > homeTabs + TILES + 0.03f -> -0.2f - 0.2f * y
        y > homeTabs && x < 0.36f -> 0f
        y > homeTabs + 0.06f -> 0.2f
        // its round buttons, its clock, its tabs
        y < 0.14f && x > 0.75f -> -0.4f
        y < 0.2f && x < 0.3f -> -0.4f
        x < 0.3f -> 0.3f
        y < 0.05f -> 0.4f
        else -> 1f
    }

    /** The sizes it can stand in, the smallest first: all of it, over the whole screen, and nearer, up to its own pixels. */
    fun sizes(photo: Photo, w: Int = W, h: Int = H): List<Float> {
        val whole = min(1f, min(w.toFloat() / photo.w, h.toFloat() / photo.h))
        val own = placed(photo, w, h).k
        // (no larger than a canvas takes in one piece)
        val most = min(1f, kotlin.math.sqrt(MOST / (photo.w.toFloat() * photo.h)))
        return listOf(whole, own, if (fills(photo, w, h)) max(own, max(w.toFloat() / photo.w, h.toFloat() / photo.h).coerceAtMost(1f)) else widest(photo, w, h), min(most, own * 1.45f)).sorted().fold(ArrayList()) { all, k -> if (all.isEmpty() || k > all.last() * 1.03f) all.add(k); all }
    }

    /** [at] in the next size, and past the largest the smallest again; one of two side by side alone. */
    fun sized(photo: Photo, at: Place, w: Int = W, h: Int = H): Place {
        val all = sizes(photo, w, h)
        if (at.beside != null) return own(photo, all.first(), w, h)
        val k = all.firstOrNull { it > at.k * 1.03f } ?: all.first()
        if (same(at, own(photo, at.k, w, h))) return own(photo, k, w, h)
        // (moved by hand: what is in the middle of the free part stays there)
        val (left, top) = corner(photo, at, w, h)
        val sx = w * 0.6f
        val sy = h * 0.4f
        val by = k / at.k
        fun along(from: Float, s: Float, room: Float) = if (kotlin.math.abs(room) < 2f) 0f else ((s - (s - from) * by) / room).coerceIn(0f, 1f)
        return Place(along(left, sx, w - photo.w * k), along(top, sy, h - photo.h * k), k)
    }

    /** Where it stands by itself at the size [k]. */
    private fun own(photo: Photo, k: Float, w: Int, h: Int) = placed(photo, w, h).let { if (k == it.k) it else best(photo, k, w, h) }

    private fun same(a: Place, b: Place) = kotlin.math.abs(a.x - b.x) < 0.001f && kotlin.math.abs(a.y - b.y) < 0.001f

    /** [at] moved by [dx], [dy] pixels of the screen, as far as there is room; the same one where there is none. */
    fun moved(photo: Photo, at: Place, dx: Float, dy: Float, w: Int = W, h: Int = H): Place {
        fun along(v: Float, room: Float, by: Float) = if (by == 0f || kotlin.math.abs(room) < 2f) v else (v + by / room).coerceIn(0f, 1f)
        return at.copy(x = along(at.x, w - photo.w * at.k, dx), y = along(at.y, h - photo.h * at.k, dy))
    }

    /** Whether [photo] at [at] can be moved at all, in any size it has. */
    fun moves(photo: Photo, w: Int = W, h: Int = H): Boolean = sizes(photo, w, h).any { k -> kotlin.math.abs(photo.w * k - w) >= 2f || kotlin.math.abs(photo.h * k - h) >= 2f }

    // ---- On Home ----

    /** The album's picture on Home for the profile there now, or null (none, or a picture of another kind). */
    fun worn(context: Context): String? {
        val profile = HomeProfiles.get(context).active()
        val path = profile.background ?: return null
        val said = prefs(context).getString("wall:${profile.id}", null) ?: return null
        return said.substringBefore('|').takeIf { said.substringAfter('|') == path }
    }

    /** Home's profile [profile] wears [path] again, a picture kept in a look: the album's [photo] when it is one of its own. */
    fun wornAgain(context: Context, profile: String, photo: String?, path: String) {
        prefs(context).edit().apply { if (photo == null) remove("wall:$profile") else putString("wall:$profile", "$photo|$path").putLong("wall_day:$profile", today()); remove("wall_at:$profile") }.apply()
    }

    /** The one just put on, before Home has taken it up. */
    fun lastWorn(context: Context): String? = prefs(context).getString("wall:${HomeProfiles.get(context).active().id}", null)?.substringBefore('|')

    /** [file], a picture put back on Home by who took it down, is the album's [id] again (null: not one of its). */
    fun noted(context: Context, profile: String, id: String?, file: String) {
        prefs(context).edit().apply { if (id == null) remove("wall:$profile") else putString("wall:$profile", "$id|$file"); remove("wall_at:$profile") }.apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // (a worker of its own: a picture made for Home takes a second or so, and one put back in the album
    // stood in line behind it with nothing said, critic round 27)
    private val maker = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "album-home").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }
    fun making(work: () -> Unit) { maker.execute { runCatching(work).onFailure { android.util.Log.w("Album", "Home's picture failed", it) } } }

    /** [photo] made into Home's picture and put on for the profile there now. Not for the main thread. */
    fun wear(context: Context, photo: Photo, place: Place? = null, /** Where it was put is remembered as its own place. */ keep: Boolean = true): Boolean {
        val app = context.applicationContext
        val at = android.os.SystemClock.uptimeMillis()
        if (place == null) AlbumStore.know(photo)
        val stood = place ?: placeOf(app, photo)
        val whole = runCatching { compose(photo, place = stood) { p, w, h -> AlbumRead.picture(p, w, h, shown = false) } }.getOrNull() ?: return false
        val profiles = HomeProfiles.get(app)
        val file = profiles.newFile("background")
        val ok = runCatching { file.outputStream().use { whole.compress(Bitmap.CompressFormat.JPEG, 96, it) } }.getOrDefault(false)
        whole.recycle()
        if (!ok) { file.delete(); return false }
        val id = profiles.active().id
        // (where it stands by itself is no choice: kept as one, it stood there still when the box knew better)
        if (place != null && keep) prefs(app).edit().apply { if (place == placed(photo)) remove("place:${photo.id}") else putString("place:${photo.id}", "${place.x}|${place.y}|${place.k}" + (place.beside?.let { "|${it.id}" } ?: "")) }.apply()
        prefs(app).edit().putString("wall:$id", "${photo.id}|${file.absolutePath}").putLong("wall_day:$id", today()).putString("wall_at:$id", stood.told()).apply { stood.beside.let { if (it == null) remove("wall_mate:$id") else putString("wall_mate:$id", "${it.id}|${file.absolutePath}") } }.apply()
        android.os.Handler(android.os.Looper.getMainLooper()).post { profiles.edit(id) { it.copy(background = file.absolutePath) } }
        android.util.Log.i("Album", "on Home: ${photo.w}x${photo.h}, ${if (fills(photo)) "the whole screen" else "at its real size"}, ${android.os.SystemClock.uptimeMillis() - at} ms")
        return true
    }

    /** Where [photo] was last put behind Home by hand, or its own place. */
    fun placeOf(context: Context, photo: Photo): Place {
        val told = prefs(context).getString("place:${photo.id}", null)?.split('|')
        val said = told?.take(3)?.mapNotNull { it.toFloatOrNull() }
        if (said?.size != 3 || said[2] !in 0.01f..1f) return placed(photo)
        val mate = told.getOrNull(3)?.let { id -> AlbumStore.photos.value.firstOrNull { it.id == id } ?: return placed(photo) }
        // (two side by side: only how far down it stands is anybody's to say)
        if (mate != null) return if (halves(photo) && halves(mate)) paired(photo, mate).copy(y = said[1].coerceIn(0f, 1f)) else placed(photo)
        return Place(said[0].coerceIn(0f, 1f), said[1].coerceIn(0f, 1f), said[2])
    }

    /** The picture on Home put where it ought to stand, now that the album has been looked through anew; not where that isn't for the box to say. */
    fun standAgain(context: Context) = making {
        val id = worn(context) ?: return@making
        val photo = AlbumStore.photos.value.firstOrNull { it.id == id } ?: return@making
        val profile = HomeProfiles.get(context).active()
        val p = prefs(context)
        if (p.contains("place:$id") || p.getString("wall_mate:${profile.id}", null)?.substringAfter('|') == profile.background) return@making
        val at = placed(photo)
        val said = p.getString("wall_at:${profile.id}", null)
        if (if (said == null) photo.heads != null else said != at.told()) wear(context, photo)
    }

    private fun Place.told() = "%.3f|%.3f|%.3f".format(java.util.Locale.ROOT, x, y, k)

    /** Home's own wallpaper again. */
    fun takeDown(context: Context) {
        val profiles = HomeProfiles.get(context)
        val id = profiles.active().id
        prefs(context).edit().remove("wall:$id").apply()
        profiles.edit(id) { it.copy(background = null) }
        AlbumStore.set(context) { it.copy(daily = false) }
        android.util.Log.i("Album", "taken down from Home")
    }

    private fun today() = java.util.Calendar.getInstance().let { it.get(java.util.Calendar.YEAR) * 1000L + it.get(java.util.Calendar.DAY_OF_YEAR) }

    /** A new picture for a new day, where that was asked for: one that fills the screen if the album has any. */
    fun daily(context: Context) {
        val p = prefs(context)
        if (!changesDaily(context) || p.getLong("wall_day:${HomeProfiles.get(context).active().id}", 0L) == today()) return
        making {
            if (worn(context) != null) another(context)
        }
    }

    // (each profile's own: one took their picture down, and nobody's Home changed any more)
    fun changesDaily(context: Context): Boolean = prefs(context).let { p -> p.getBoolean("daily:${HomeProfiles.get(context).active().id}", p.getBoolean("daily", false)) }

    /** [AlbumStore.set] asks for this. */
    fun changeDaily(context: Context, on: Boolean) = prefs(context).edit().putBoolean("daily:${HomeProfiles.get(context).active().id}", on).apply()

    /** Another picture of the album on Home; false when there is none to take. */
    fun another(context: Context): Boolean {
        val photos = AlbumStore.load(context)
        val now = worn(context)
        // (a morning's picture is one's own, not one out of a film, unless there is nothing else)
        val others = photos.filter { it.id != now }.let { l -> l.filter { it.from == null }.ifEmpty { l } }
        // (those that fill the screen, alone or two upright ones of the same days together)
        fun mate(p: Photo) = mates(p, photos).firstOrNull()?.takeIf { together(p, it) != "Two side by side" }
        val best = others.filter { fills(it) || mate(it) != null }.ifEmpty { others }
        // (this week in other years first, whatever its shape: that is the one to wake up to)
        val day = others.filter { AlbumDeck.yearsAgo(it.taken, System.currentTimeMillis()) != null }.let { l -> l.filter { it in best }.ifEmpty { l } }.ifEmpty { best }
        // (one where nobody in it is hidden by what Home has over it, if there is any)
        val mixed = day.shuffled()
        val p = mixed.take(60).firstOrNull { clear(it, placed(it)) } ?: mixed.firstOrNull() ?: return false
        val own = prefs(context).contains("place:${p.id}")
        return wear(context, p, if (own || fills(p)) null else mate(p)?.let { paired(p, it) }, keep = false)
    }

    /** How long ago the picture on Home was taken, when it was these very days: said beside Home's tabs. Not for the main thread. */
    fun memory(context: Context): String? {
        val id = worn(context) ?: return null
        val photo = AlbumStore.load(context).firstOrNull { it.id == id } ?: return null
        val profile = HomeProfiles.get(context).active()
        val mate = prefs(context).getString("wall_mate:${profile.id}", null)?.takeIf { it.substringAfter('|') == profile.background }?.substringBefore('|')?.let { m -> AlbumStore.photos.value.firstOrNull { it.id == m } }
        // (what somebody has written on it says more than when it was)
        if (mate == null) photo.words?.let { return it }
        if (!AlbumStore.setup.value.dates || photo.from != null) return null
        val said = AlbumDeck.memory(photo.taken, System.currentTimeMillis())
        // (two side by side: only what is true of both)
        return said?.takeIf { mate == null || AlbumDeck.memory(mate.taken, System.currentTimeMillis()) == it }
    }
}
