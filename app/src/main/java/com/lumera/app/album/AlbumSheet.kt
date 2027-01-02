package com.lumera.app.album

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Contact sheet: a whole roll of film on one sheet, in the order it was taken. A red pencil goes round one of
 * them, and it comes up large, never larger than it is; then back into its place on the film, and the next. The
 * marks stay, and when a few have been looked at the next roll is drawn in.
 */
internal class SheetScene(stage: AlbumStage) : AlbumScene(stage) {
    /** One on the film: [at] is where its picture is on the sheet. */
    private class Frame(val pic: Pic, val at: RectF, val strip: Int, val number: Int, /** When it was taken; and the same in fewer letters, for a narrow one. */ val words: List<String>) {
        /** How much of the pencil's mark is round it. */
        var marked = 0f
        var loop: Path? = null
        var length = 0f
    }
    private class Strip(val top: Float, val from: Float)
    private class Roll(val frames: List<Frame>, val order: IntArray, /** From when to when it goes, where it is a stretch of the album. */ val name: String?)

    private enum class Phase { Rest, Mark, Up, Stand, Down, Slide }

    private val rows = if (stage.look.many < 0) 3 else if (stage.look.many > 0) 5 else 4
    private val pitch = h / rows
    private val film = pitch - 34f * s
    /** The band along each edge of the film, its holes in it. */
    private val band = (if (rows == 5) 50f else 62f) * s
    private val high = Math.round(film - 2 * band).toFloat()
    private val between = 30f * s
    // (the lowest strip is cut short where the clock stands)
    private val strips = List(rows) { Strip(Math.round(pitch * it + 17f * s).toFloat(), if (it == rows - 1 && stage.look.clock) 1010f * s else 0f) }

    private var roll: Roll? = null
    private var coming: Roll? = null
    private var phase = Phase.Rest
    /** Seconds into [phase]. */
    private var t = 0f
    private var at = 0
    /** How far it is through that: 0..1, in Mark, Up and Down. */
    private var way = 0f
    /** The one on its way up now is the answer to a press. */
    private var asked = false
    /** Frames still to draw though nothing moves: how it stands after something changed. */
    private var fresh = 0
    /** How many of this roll have been up. */
    private var seen = 0
    private var owed = 0
    private var large: Pic? = null
    private var ahead: Pair<Frame, Pic>? = null
    private val big = RectF()
    private var slid = 1f

    private val on get() = roll?.let { it.frames[it.order[at]] }
    private fun after(by: Int) = roll?.let { r -> r.frames[r.order[Math.floorMod(at + by, r.order.size)]] }

    override val ready get() = roll?.frames?.all { it.pic.settled } == true
    override val calm get() = phase == Phase.Rest || phase == Phase.Stand
    override val leading get() = on?.pic?.photo
    override val moving get() = phase == Phase.Mark || phase == Phase.Up || phase == Phase.Down || phase == Phase.Slide || fresh > 0
    override fun shown(each: (Photo) -> Unit) { roll?.frames?.forEach { each(it.pic.photo) } }

    /** The next of the album on a roll of their own; null when it has none. */
    private fun load(): Roll? {
        if (stage.deck.size == 0) return null
        val room = strips.map { w - it.from - 2 * EDGE * s }
        fun wide(p: Photo) = Math.round(min(min(high, p.h.toFloat()) * p.aspect, 1180f * s)).toFloat()
        // As many as there is film for, then in the order they were taken
        val run = if (thread == null) stretch(room.sum()) { wide(it) + between } else null
        val most = run ?: nextUp(min(rows * 12, stage.deck.size), rows * 3)
        val few = ArrayList<Photo>()
        var used = 0f
        for (p in most) { used += wide(p) + between; if (used > room.sum() * 1.02f) break; few.add(p) }
        few.sortBy { if (it.taken > 0L) it.taken else it.added }
        val lines = ArrayList<List<Photo>>()
        // (too few for all of it: shared out, or the last strip was empty film)
        val share = min(1f, used / room.sum())
        var i = 0
        for (r in room) {
            val line = ArrayList<Photo>()
            var x = 0f
            while (i < few.size && x + wide(few[i]) <= r && (x + wide(few[i]) / 2 <= r * share || lines.size == rows - 1)) { x += wide(few[i]) + between; line.add(few[i++]) }
            lines.add(line)
        }
        var number = stage.rnd.nextInt(6) + 1
        val frames = ArrayList<Frame>()
        lines.forEachIndexed { k, line ->
            val strip = strips[k]
            // (what is left of the film is at its ends, never the same at two of them)
            val left = room[k] - line.sumOf { wide(it).toDouble() }.toFloat() - between * (line.size - 1)
            var x = Math.round(strip.from + EDGE * s + left * (if (strip.from > 0f) 0.2f else if (k % 2 == 0) 0.35f else 0.65f)).toFloat()
            for (p in line) {
                val pw = wide(p)
                val ph = Math.round(pw / p.aspect).toFloat()
                val y = strip.top + Math.round((film - ph) / 2)
                take(p)
                frames.add(Frame(want(p, pw, ph), RectF(x, y, x + pw, y + ph), k, number++, words(p)))
                x += pw + between
            }
        }
        if (frames.isEmpty()) return null
        // (those that come up large: with the pixels for it, and not the one that just came here from the view before)
        val order = frames.indices.shuffled(stage.rnd).sortedByDescending { val p = frames[it].pic.photo; min(1f, fit(p) * p.h / (h * 0.7f)) * 2 + (if (p.heads != null) 0.3f else 0f) - (if (p == led) 5f else 0f) + stage.rnd.nextFloat() }
        frames.firstOrNull { it.pic.photo == led }?.marked = 1f
        led = null
        return Roll(frames, order.toIntArray(), if (run == null || !stage.look.dates) null else name(frames.first().pic.photo.taken, frames.last().pic.photo.taken))
    }

    /**
     * A roll as it came out of a camera: the next one of the album and those taken nearest before and after it, as many as
     * there is [room] for. Null where that one has no date, or there are too few with one.
     */
    private fun stretch(room: Float, wide: (Photo) -> Float): List<Photo>? {
        val all = stage.deck.all().filter { it.taken > 0L && it.from == null }.sortedBy { it.taken }
        val p = nextUp(1).firstOrNull() ?: return null
        var a = all.indexOfFirst { it == p }
        if (a < 0 || all.size < rows * 4) return null
        var b = a
        var used = wide(p)
        while (used < room && (a > 0 || b < all.size - 1)) {
            val back = if (a > 0) p.taken - all[a - 1].taken else Long.MAX_VALUE
            val on = if (b < all.size - 1) all[b + 1].taken - p.taken else Long.MAX_VALUE
            used += wide(if (back < on) all[--a] else all[++b])
        }
        // (a small album would only draw in the roll that lies there once more: then those not seen for longest)
        val now = roll?.frames?.mapTo(HashSet()) { it.pic.photo.id }
        return all.subList(a, b + 1).takeIf { l -> now == null || l.count { it.id in now } < l.size * 0.6f }
    }

    private fun name(from: Long, to: Long): String {
        val a = java.util.Calendar.getInstance().apply { timeInMillis = from }
        val b = java.util.Calendar.getInstance().apply { timeInMillis = to }
        fun month(c: java.util.Calendar) = MONTH.format(c.time)
        val one = a.get(java.util.Calendar.YEAR); val two = b.get(java.util.Calendar.YEAR)
        return if (one != two) "$one to $two" else if (a.get(java.util.Calendar.MONTH) == b.get(java.util.Calendar.MONTH)) "${month(a)} $one" else "${month(a)} to ${month(b)} $one"
    }
    private val MONTH = java.text.SimpleDateFormat("MMMM", java.util.Locale.ENGLISH)
    private var led: Photo? = null
    private val DAY = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.ENGLISH)

    private val SHORT = java.text.SimpleDateFormat("d MMM yy", java.util.Locale.ENGLISH)

    private fun words(p: Photo): List<String> = if (!stage.look.dates) emptyList() else p.from?.let { listOf(it.uppercase()) } ?: if (p.taken <= 0L) emptyList() else listOf(DAY, SHORT).map { it.format(java.util.Date(p.taken)).uppercase(java.util.Locale.ENGLISH) }

    private fun fit(p: Photo) = min(1f, min(w * 0.72f / p.w, h * (if (p.upright) 0.82f else 0.76f) / p.h))
    private fun stand(p: Photo): RectF {
        val pw = Math.round(p.w * fit(p)).toFloat()
        val ph = Math.round(p.h * fit(p)).toFloat()
        // (beside the clock in the corner, and a little over the middle)
        val x = Math.round(if (stage.look.clock) max((w - pw) / 2, min(820f * s, w - pw - 120f * s)) else (w - pw) / 2).toFloat()
        val y = Math.round(h * 0.455f - ph / 2).toFloat().coerceAtLeast(70f * s)
        return RectF(x, y, x + pw, y + ph)
    }
    private fun read(f: Frame): Pic { val p = f.pic.photo; stage.deck.take(p); return want(p, p.w * fit(p), p.h * fit(p)) }

    private fun go(p: Phase) { phase = p; t = 0f; way = 0f; fresh = 3 }

    override fun step(now: Double, dt: Float) {
        if (roll == null) { led = lead; roll = load() ?: return }
        if (!ready) return
        // (asked for by hand it all goes quicker)
        val quick = owed != 0
        t += dt
        if (fresh > 0) fresh--
        // The next one is read while this one is looked at
        if (ahead == null) after(if (large == null) 0 else 1)?.let { ahead = it to read(it) }
        if (coming == null && phase == Phase.Stand && seen >= LOOKS - 1 && stage.deck.size >= (roll?.frames?.size ?: 0) + 3) coming = load()
        val f = on ?: return
        when (phase) {
            Phase.Rest -> if (quick || (goes && t > stage.hold(REST))) {
                val a = ahead
                // (another than the one that was thought to come)
                if (a == null || a.first !== f) { a?.let { drop(it.second) }; ahead = f to read(f); return }
                if (a.second.settled) { if (a.second.failed) { drop(a.second); ahead = null; at = Math.floorMod(at + 1, roll!!.order.size); return }; asked = quick; go(Phase.Mark) }
            }
            Phase.Mark -> {
                way += dt / (if (quick) 0.24f else MARK)
                f.marked = max(f.marked, AlbumStage.ease(way))
                if (f.marked >= 1f) { large = ahead?.second; ahead = null; big.set(stand(f.pic.photo)); go(Phase.Up) }
            }
            Phase.Up -> { way += dt / (if (quick) QUICK else UP); if (way >= 1f) { if (asked) owed -= Integer.signum(owed); asked = false; seen++; go(Phase.Stand) } }
            Phase.Stand -> if (owed != 0 || (goes && t > stage.hold(LOOK))) go(Phase.Down)
            Phase.Down -> { way += dt / (if (quick) QUICK else DOWN); if (way >= 1f) {
                drop(large); large = null
                val next = coming
                if (!quick && next != null && next.frames.all { it.pic.settled }) { go(Phase.Slide) }
                else { at = Math.floorMod(at + (if (owed < 0) -1 else 1), roll!!.order.size); go(Phase.Rest); if (!quick) t = stage.hold(REST) * 0.55f }
            } }
            Phase.Slide -> if (t >= SLIDE + 0.12f * rows) {
                roll?.frames?.forEach { drop(it.pic) }
                ahead?.let { drop(it.second) }; ahead = null
                roll = coming; coming = null; at = 0; seen = 0
                go(Phase.Rest)
            }
        }
        // (all of them have been round: the pencil begins anew)
        roll?.let { r -> if (phase == Phase.Rest && seen >= r.frames.size) { r.frames.forEach { it.marked = 0f }; seen = 0; fresh = 3 } }
    }

    /** How far up the large one is. */
    private val up: Float get() = when (phase) {
        Phase.Up -> AlbumStage.ease(way)
        Phase.Stand -> 1f
        Phase.Down -> 1f - AlbumStage.ease(way)
        else -> 0f
    }

    override fun draw(c: Canvas, now: Double) {
        c.drawColor(0xFF1C1E24.toInt())
        stage.glow(c, w * 0.52f, h * 0.40f, w * 0.72f, h * 0.95f, 0xFFFFE9CC.toInt(), 0.17f)
        stage.grain(c)
        val k = up
        val r = roll
        if (r != null) {
            for (i in strips.indices) {
                // (each strip is drawn out the way the one under it isn't)
                val u = if (phase == Phase.Slide) AlbumStage.ease((t - 0.12f * i) / SLIDE) else 0f
                val way = if (i % 2 == 0) -1f else 1f
                if (u < 1f) strip(c, r, i, if (stage.look.still) 0f else way * u * w * 1.04f, if (stage.look.still) 1f - u else 1f)
                coming?.takeIf { u > 0f }?.let { strip(c, it, i, if (stage.look.still) 0f else -way * (1f - u) * w * 1.04f, if (stage.look.still) u else 1f) }
            }
        }
        if (k > 0f) { dusk.color = Color.argb((172 * k).roundToInt(), 6, 7, 11); c.drawRect(0f, 0f, w, h, dusk) }
        // (the clock and what this roll is, on the table with the film: the one held up passes over them)
        val u = if (phase == Phase.Slide) (t / (SLIDE + 0.12f * rows)).coerceIn(0f, 1f) else 0f
        val said = stage.saidBy
        stage.saidBy = said * AlbumStage.ease(kotlin.math.abs(1f - 2f * u))
        stage.clock(c, AlbumStage.Corner.BottomLeft, 1f, shade = 0.5f, caption = (if (u > 0.5f) coming else r)?.name)
        stage.saidBy = said
        val f = on
        val l = large
        if (k > 0f && f != null && l != null) lifted(c, f, l, k)
    }

    private val dusk = Paint()
    private val place = RectF()
    private val paper = Paint(Paint.ANTI_ALIAS_FLAG)
    private val laid = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    private fun lifted(c: Canvas, f: Frame, l: Pic, k: Float) {
        if (stage.look.still) place.set(big) else AlbumStage.lerp(f.at, big, k, place)
        val there = if (stage.look.still) k else 1f
        val edge = 30f * s * k
        val small = f.pic.bitmap
        place.inset(-edge, -edge)
        stage.shadow(c, place, 150f * s * k, 0f, 46f * s * k, 0.7f * k)
        paper.color = Color.argb((255 * there).roundToInt(), 244, 241, 234)
        if (edge > 0.5f) c.drawRect(place, paper)
        place.inset(edge, edge)
        // (from the small one on the film into the large one: so much smaller than it is, a large one glitters)
        val sharp = if (small == null) 1f else ((k - 0.06f) / 0.2f).coerceIn(0f, 1f)
        laid.alpha = (255 * there).roundToInt()
        if (sharp < 1f && small != null && !small.isRecycled) c.drawBitmap(small, null, place, laid)
        val b = l.bitmap
        if (sharp > 0f && b != null && !b.isRecycled) {
            laid.alpha = (255 * sharp * there).roundToInt()
            if (k >= 1f && b.width == big.width().roundToInt()) c.drawBitmap(b, big.left, big.top, laid) else c.drawBitmap(b, null, place, laid)
        }
        // When, under it, as it stands there
        val own = f.pic.photo.words
        val a = ((k - 0.7f) / 0.3f).coerceIn(0f, 1f) * stage.fine * stage.saidBy
        if (own != null) stage.hand(c, own, big.centerX(), big.bottom + 30f * s + 96f * s, big.width(), 92f * s, Color.WHITE, 0.96f * a, middle = true)
        stage.whenFor(f.pic.photo)?.let {
            val ink = if (AlbumDeck.isMemory(it)) stage.ink else stage.small
            ink.textAlign = Paint.Align.CENTER
            ink.textSize = 50f * s
            ink.color = Color.WHITE
            ink.alpha = (225 * a).roundToInt()
            c.drawText(it, big.centerX(), big.bottom + 30f * s + (if (own != null) 168f else 92f) * s, ink)
        }
    }

    // ---- The film ----
    private val base = Paint(Paint.ANTI_ALIAS_FLAG)
    private val holes: BitmapShader = run {
        val p = HOLE * s
        val n = p.roundToInt().coerceAtLeast(4)
        val b = Bitmap.createBitmap(n, band.roundToInt().coerceAtLeast(4), Bitmap.Config.ARGB_8888)
        val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF34363D.toInt() }
        val hw = n * 0.46f
        val hh = b.height * 0.34f
        Canvas(b).drawRoundRect((n - hw) / 2, b.height * 0.11f, (n + hw) / 2, b.height * 0.11f + hh, hh * 0.24f, hh * 0.24f, hole)
        BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP)
    }
    private val punched = Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = holes }
    private val lay = android.graphics.Matrix()
    private val print = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = stage.ink.typeface; letterSpacing = 0.06f }
    private val arrow = Path()
    private val pencil = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = 0xFFE5382C.toInt() }
    private val drawn = Path()
    private val along = android.graphics.PathMeasure()

    private fun strip(c: Canvas, r: Roll, i: Int, dx: Float, alpha: Float) {
        val st = strips[i]
        c.save()
        // (the clock's corner is left to the clock while one roll gives way to the next)
        if (st.from > 0f) c.clipRect(st.from - 30f * s, 0f, w, h)
        c.translate(Math.round(dx).toFloat(), 0f)
        val from = if (st.from > 0f) st.from else -w * 0.06f
        val to = w * 1.06f
        place.set(from, st.top, to, st.top + film)
        stage.shadow(c, place, 40f * s, 0f, 12f * s, 0.6f * alpha)
        base.color = Color.argb((alpha * 255).roundToInt(), 15, 15, 18)
        c.drawRect(place, base)
        // (its holes, above and below; a light along the cut edge)
        punched.alpha = (alpha * 255).roundToInt()
        for (edge in 0..1) {
            c.save()
            c.translate(from, if (edge == 0) st.top else st.top + film)
            if (edge == 1) c.scale(1f, -1f)
            c.drawRect(0f, 0f, to - from, band, punched)
            c.restore()
        }
        base.color = Color.argb((alpha * 26).roundToInt(), 255, 255, 255)
        c.drawRect(from, st.top, to, st.top + 2f * s, base)
        if (st.from > 0f) c.drawRect(from, st.top, from + 2f * s, st.top + film, base)
        print.textSize = min(28f * s, band * 0.5f)
        val amber = Color.argb((alpha * 190 * stage.fine).roundToInt(), 236, 168, 82)
        for (f in r.frames) {
            if (f.strip != i) continue
            stage.picture(c, f.pic, f.at, alpha)
            // What the film says along its edges: the number, and the day it was taken
            print.color = amber
            print.textAlign = Paint.Align.LEFT
            val y = st.top + film - band * 0.55f
            arrow.rewind()
            arrow.moveTo(f.at.left + 2f * s, y - 18f * s); arrow.lineTo(f.at.left + 16f * s, y - 9.5f * s); arrow.lineTo(f.at.left + 2f * s, y - 1f * s); arrow.close()
            c.drawPath(arrow, print)
            c.drawText("${f.number}", f.at.left + 26f * s, y, print)
            f.words.firstOrNull { f.at.width() > print.measureText(it) + 90f * s }?.let { print.textAlign = Paint.Align.RIGHT; c.drawText(it, f.at.right, y, print) }
        }
        for (f in r.frames) if (f.strip == i && f.marked > 0f) mark(c, f, alpha)
        c.restore()
    }

    /** The pencil round [f]: one stroke, as a hand draws it, ending a little past where it began. */
    private fun mark(c: Canvas, f: Frame, alpha: Float) {
        val loop = f.loop ?: Path().also { p ->
            val rnd = java.util.Random(f.pic.photo.id.hashCode().toLong())
            fun off(n: Float) = (rnd.nextFloat() - 0.5f) * n * s
            // (its lower stroke along the picture's own edge: what the film says stands right under it)
            val a = RectF(f.at).apply { inset(-9f * s, -9f * s); bottom = f.at.bottom - 6f * s }
            val b = min(a.width(), a.height()) * 0.13f
            val lx = a.width()
            p.moveTo(a.left + lx * 0.16f, a.top - 12f * s + off(8f))
            p.cubicTo(a.left + lx * 0.45f, a.top + off(20f), a.left + lx * 0.75f, a.top + off(20f), a.right - b, a.top + off(12f))
            p.quadTo(a.right + 6f * s, a.top, a.right + off(8f), a.top + b)
            p.cubicTo(a.right + off(22f), a.top + a.height() * 0.4f, a.right + off(22f), a.top + a.height() * 0.7f, a.right + off(8f), a.bottom - b)
            p.quadTo(a.right, a.bottom, a.right - b, a.bottom + off(6f))
            p.cubicTo(a.left + lx * 0.7f, a.bottom + off(12f), a.left + lx * 0.35f, a.bottom + off(12f), a.left + b, a.bottom + off(6f))
            p.quadTo(a.left - 5f * s, a.bottom, a.left + off(8f), a.bottom - b)
            p.cubicTo(a.left + off(22f), a.top + a.height() * 0.65f, a.left + off(22f), a.top + a.height() * 0.35f, a.left + off(6f), a.top + b)
            p.quadTo(a.left + 3f * s, a.top + 4f * s, a.left + lx * 0.24f, a.top + 7f * s)
            along.setPath(p, false)
            f.length = along.length
            f.loop = p
        }
        pencil.strokeWidth = 11f * s
        pencil.alpha = (alpha * 232).roundToInt()
        if (f.marked >= 1f) { c.drawPath(loop, pencil); return }
        along.setPath(loop, false)
        drawn.rewind()
        along.getSegment(0f, f.length * f.marked, drawn, true)
        c.drawPath(drawn, pencil)
    }

    override fun stands(p: Photo, now: Double, out: AlbumStage.Stand): Boolean {
        val f = roll?.frames?.firstOrNull { it.pic.photo == p } ?: return false
        val l = large
        return if (phase == Phase.Stand && f === on && l != null) out.set(l, big) else out.set(f.pic, f.at, dim = 0.8f * up)
    }

    /** Right takes up the next, Left the one before. */
    override fun turn(by: Int, now: Double) {
        if (phase == Phase.Slide) return
        val n = roll?.order?.size ?: return
        val turned = by * owed < 0
        // At rest the next one is the one that would have come by itself; the one before is a step back from there, once however often it is asked for
        if (phase == Phase.Rest) { if (by < 0 && owed >= 0) at = Math.floorMod(at - 1, n) else if (by > 0 && owed < 0) at = Math.floorMod(at + 1, n) }
        // (one on its way up by itself is what Right asks for; Left lets it come, and goes back from there)
        else if (phase == Phase.Mark || phase == Phase.Up) { if (!asked && owed == 0 && by > 0) asked = true else if (turned) asked = false }
        owed = if (turned) by else (owed + by).coerceIn(-2, 2)
    }

    override fun leave() {
        roll?.frames?.forEach { drop(it.pic) }
        coming?.frames?.forEach { drop(it.pic) }
        drop(large); drop(ahead?.second)
        roll = null; coming = null; large = null; ahead = null
    }

    private companion object {
        /** The unexposed end of a strip. */
        const val EDGE = 120f
        /** From one hole in the film to the next. */
        const val HOLE = 62f
        const val REST = 3.2f
        const val MARK = 0.75f
        const val UP = 1.15f
        const val DOWN = 0.9f
        const val QUICK = 0.3f
        const val LOOK = 9f
        const val SLIDE = 1.5f
        /** So many of a roll are looked at before the next one is drawn in. */
        const val LOOKS = 5
    }
}
