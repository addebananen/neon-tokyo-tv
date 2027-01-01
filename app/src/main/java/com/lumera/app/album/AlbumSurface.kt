package com.lumera.app.album

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Choreographer
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.content.res.ResourcesCompat
import com.lumera.app.R
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsAccess
import com.lumera.app.os.osClock
import com.lumera.app.os.osDate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * The album playing: a surface at the panel's own pixels, drawn from a thread of its own that keeps
 * time with the panel, so neither the page over it nor the pictures being read can hold up a frame.
 * Where nothing moves nothing is drawn. The screensaver, the album's page and Watch are all this.
 */
internal class AlbumSurface(context: Context, private val given: AlbumView? = null) : FrameLayout(context), SurfaceHolder.Callback {
    private val surface = SurfaceView(context)
    private val main = Handler(Looper.getMainLooper())

    // ---- Of the drawing thread ----
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var lane: ExecutorService? = null
    /** The threads reading, and until when they read as for someone waiting. */
    private val readers = java.util.concurrent.CopyOnWriteArrayList<Int>()
    private var hurried = 0L
    private var stage: AlbumStage? = null
    private var show: AlbumShow? = null
    private var beat: Choreographer? = null
    private var last = 0L
    private var slow = 0f
    private var tripped = false
    private var minute = -1L
    private var sign: Pair<String, Long>? = null
    /** One picture is looked at by itself: there is no other view to go to from it. */
    @Volatile private var single = false
    private var signs = false
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG)

    @Volatile private var running = false
    private var there = false
    private var awake = false
    private var view = given ?: AlbumStore.setup.value.view
    private var chosen = false
    /** The view the remote's arrows went to while it was watched, if they did. */
    var wentTo: AlbumView? = null
    /** Opened by hand: up at once, where the screensaver comes up slowly. */
    var quick = false
    /** Where OK leads from it, for the sign at its foot. */
    @Volatile var home = "Home"
    /** The view the arrows go to is the one it is to be from now on. */
    var keeps = true
    private var pin: Photo? = null
    private var likely: Photo? = null
    private var placed: Pair<Photo, AlbumWallpaper.Place>? = null
    @Volatile private var paged = false
    private var paused = false

    /** Told on the main thread as the view on the screen, or the picture leading it, becomes another. */
    var onNow: ((AlbumView, Photo?) -> Unit)? = null
    private var told: Pair<AlbumView, Photo?>? = null

    init {
        setBackgroundColor(Color.TRANSPARENT)
        surface.holder.setFormat(PixelFormat.OPAQUE)
        surface.holder.addCallback(this)
        addView(surface, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // The interface may be laid out smaller than the panel: the album is drawn at the panel's own
        val mode = display?.mode
        if (mode != null && mode.physicalWidth > resources.displayMetrics.widthPixels) surface.holder.setFixedSize(mode.physicalWidth, mode.physicalHeight)
        awake = true
        settle()
    }

    override fun onDetachedFromWindow() {
        awake = false
        settle()
        super.onDetachedFromWindow()
    }

    fun onPause() { paused = true; settle() }
    fun onResume() { paused = false; settle() }

    override fun surfaceCreated(holder: SurfaceHolder) {}
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (there) { there = false; settle() }
        there = true
        settle()
    }
    override fun surfaceDestroyed(holder: SurfaceHolder) { there = false; settle() }

    /** Starts or stops the drawing as the surface and the page come and go. */
    private fun settle() {
        val go = there && awake && !paused
        if (go == (thread != null)) return
        if (go) {
            val holder = surface.holder
            val w = holder.surfaceFrame.width()
            val h = holder.surfaceFrame.height()
            if (w <= 0 || h <= 0) return
            running = true
            val t = HandlerThread("album", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
            thread = t
            handler = Handler(t.looper).apply { post { begin(holder, w, h) } }
        } else {
            running = false
            val t = thread
            handler?.post { end() }
            t?.quitSafely()
            // (the surface must not be drawn on once this returns)
            runCatching { t?.join(1_500) }
            thread = null
            handler = null
        }
    }

    private fun begin(holder: SurfaceHolder, w: Int, h: Int) {
        val app = context.applicationContext
        val photos = AlbumStore.load(app)
        val setup = AlbumStore.setup.value
        if (given == null && !chosen) view = AlbumStore.setup.value.view
        // (three at a time: a street of twenty pictures read one after another was 2 to 5 s, critic round 27)
        readers.clear()
        hurried = 0L
        val reader = Executors.newFixedThreadPool(3) { r ->
            Thread({ readers += android.os.Process.myTid(); pace(android.os.Process.myTid(), hurried != 0L); r.run() }, "album-read")
        }
        lane = reader
        hurry()
        val month = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH)
        val st = AlbumStage(
            w, h, AlbumDeck(photos, setup.order, System.currentTimeMillis()),
            AlbumLoader({ work -> runCatching { reader.execute(work) } }) { p, pw, ph -> AlbumRead.picture(p, pw, ph) },
            setup.look(OsAccess.still), face(app, R.font.outfit_medium), face(app, R.font.outfit_regular),
            clockWords = { osClock(app) to osDate(System.currentTimeMillis()) },
            dateWords = { month.format(Date(it)) }
        )
        st.paged = paged
        stage = st
        show = AlbumShow(st, view).also { s -> s.quick = quick; pin?.let { s.pin(it, likely) }; placed?.let { (p, at) -> s.place(p, at) } }
        beat = Choreographer.getInstance()
        last = 0L
        android.util.Log.i(TAG, "playing ${view.key} at ${w}x$h, ${photos.size} pictures")
        beat?.postFrameCallback(frame)
        this.holder = holder
    }

    private var holder: SurfaceHolder? = null

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(time: Long) {
            val s = show ?: return
            val h = holder ?: return
            if (!running) return
            // (one frame held up is not jumped over, the show goes on from where it was; a machine slow
            // at every frame keeps the clock's pace all the same)
            val real = if (last == 0L) 0f else (time - last) / 1e9f
            val dt = real.coerceIn(0f, maxOf(0.1f, minOf(slow, 0.5f)))
            slow = real
            last = time
            // (whatever a view trips on, the box stays up: that beat is skipped)
            var draw = runCatching { s.step(dt) }.getOrElse { e -> if (!tripped) android.util.Log.e(TAG, "${s.showing.key} tripped", e); tripped = true; false }
            val now = System.currentTimeMillis()
            if (now / 60_000L != minute) { minute = now / 60_000L; draw = true }
            if (sign != null || signs) draw = true
            if (hurried != 0L && now - hurried > HURRY_MS && !s.coming) { hurried = 0L; readers.forEach { pace(it, false) } }
            if (draw) {
                val c = runCatching { h.lockHardwareCanvas() }.getOrNull()
                if (c != null) {
                    try { s.draw(c); sign(c, now) } catch (e: Exception) { android.util.Log.w(TAG, "a frame of ${s.showing.key} failed", e) }
                    runCatching { h.unlockCanvasAndPost(c) }
                }
            }
            val n = s.showing to s.leading
            if (n != told) { told = n; android.util.Log.i(TAG, "now ${n.first.key} ${n.second?.id?.take(6)}${s.of?.let { ", $it" } ?: ""}"); main.post { onNow?.invoke(n.first, n.second) } }
            // (a still picture is looked at again ten times a second, not at every beat of the panel)
            if (draw) beat?.postFrameCallback(this) else beat?.postFrameCallbackDelayed(this, 90L)
        }
    }

    private fun end() {
        beat?.removeFrameCallback(frame)
        runCatching { show?.leave() }
        show = null
        stage = null
        holder = null
        told = null
        lane?.shutdown()
        lane = null
    }

    /** Someone waits for a picture: they are read as fast as the box can, until a while after the last press. */
    private fun hurry() {
        val was = hurried
        hurried = System.currentTimeMillis()
        if (was == 0L) readers.forEach { pace(it, true) }
    }

    /** At rest on the small cores behind everything else; with someone waiting on any that is free. */
    private fun pace(tid: Int, fast: Boolean) {
        runCatching { android.os.Process.setThreadPriority(tid, if (fast) android.os.Process.THREAD_PRIORITY_DEFAULT else android.os.Process.THREAD_PRIORITY_BACKGROUND + 4) }
    }

    /** Asked of the show, and drawn in the next frame: at rest it looks ten times a second alone. */
    private fun on(work: (AlbumShow) -> Unit) { handler?.post { show?.let { hurry(); work(it); wake() } } }

    private fun wake() { beat?.removeFrameCallback(frame); if (running && show != null) beat?.postFrameCallback(frame) }

    // ---- What it is asked ----

    /** Another view, now. */
    fun choose(next: AlbumView) { view = next; chosen = true; pin = null; placed = null; on { it.choose(next) } }

    /** [photo] by itself, or null: back to the view. [then]: the one the next press would ask for, read ahead. */
    fun pin(photo: Photo?, then: Photo? = null) { if (photo == pin && placed == null && then == likely) return; pin = photo; likely = then; placed = null; on { it.pin(photo, then) } }

    /** [photo] as Home would wear it, at [place]; null: the picture alone again. */
    fun place(photo: Photo?, place: AlbumWallpaper.Place?) { placed = if (photo != null && place != null) photo to place else null; on { it.place(photo, place) } }

    /** It plays on the screen in the album's page, or has the panel to itself. */
    fun page(on: Boolean) { if (on == paged) return; paged = on; handler?.post { stage?.paged = on; wake() } }

    fun turn(by: Int) = on { it.turn(by) }

    /** How it is shown, taken up as it plays. */
    fun look(setup: AlbumSetup) {
        handler?.post { stage?.let { st -> st.look = setup.look(OsAccess.still); minute = -1L; wake() } }
    }

    /** Another choice of what A Little of Each goes through. */
    fun mixed() = on { it.mixed() }

    /** More pictures have come: they are dealt from now on, and what is on the screen stays. */
    fun more() { handler?.post { stage?.let { st -> if (st.deck.size == 0 || AlbumStore.photos.value.isEmpty()) again() else st.deck = AlbumDeck(AlbumStore.photos.value, AlbumStore.setup.value.order, System.currentTimeMillis()).standing(st.deck) } } }

    /** The album or its order changed: what is shown is dealt again. */
    fun again() {
        handler?.post {
            val st = stage ?: return@post
            st.deck = AlbumDeck(AlbumStore.photos.value, AlbumStore.setup.value.order, System.currentTimeMillis()).standing(st.deck)
            hurry()
            show?.again()
            wake()
        }
    }

    /**
     * The remote over the album alone: Left and Right to the picture before and after, Up and Down to
     * another view, which is kept. False for every other key: whoever holds the album goes home on it.
     */
    fun key(e: KeyEvent): Boolean {
        if (!NeonOs.box) return false
        val by = when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP -> -1
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN -> 1
            else -> return false
        }
        if (e.action != KeyEvent.ACTION_DOWN) return true
        if (e.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || e.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (e.repeatCount % 4 == 0) turn(by)
            say(view.title)
        } else if (e.repeatCount == 0) {
            // (as many as the show has of them, each burst being one)
            val have = stage?.deck?.size ?: AlbumStore.photos.value.size
            val round = AlbumView.entries.filter { it.least <= have.coerceAtLeast(1) }
            val next = round[(round.indexOf(view).coerceAtLeast(0) + by + round.size) % round.size]
            choose(next)
            wentTo = next
            // (looked through from the album's page nothing is chosen by it: that is what OK is for)
            if (keeps) AlbumStore.set(context) { it.copy(view = next) }
            say(next.title)
        }
        return true
    }

    /** [photo]'s day in the capsule at the foot, and that the arrows go to the ones beside it. */
    fun tell(words: String) { single = true; handler?.post { sign = words to System.currentTimeMillis(); wake() } }

    private fun say(words: String) { single = false; handler?.post { sign = words to System.currentTimeMillis(); wake() } }

    // The view's name in a capsule at the foot, with what the arrows do; gone two seconds after the last press
    private val box = RectF()
    private var glow = 0f
    private fun sign(c: Canvas, now: Long) {
        val (words, asked) = sign ?: run { signs = false; return }
        val st = stage ?: return
        // (it says the view's name until the view is there, then a moment more)
        val at = if (show?.coming == true) maxOf(asked, now - 1_000L).also { sign = words to it } else asked
        val age = now - at
        if (age > SIGN_MS) { sign = null; signs = true; glow = 0f; return }
        glow = if (age > SIGN_MS - 350) ((SIGN_MS - age) / 350f).coerceIn(0f, 1f) else (glow + 0.12f).coerceAtMost(1f)
        val s = st.s
        val y = st.hf - 150f * s + (1f - AlbumStage.land(glow)) * 30f * s
        st.ink.textSize = 54f * s
        st.small.textSize = 36f * s
        st.ink.textAlign = Paint.Align.LEFT
        st.small.textAlign = Paint.Align.LEFT
        val a = st.ink.measureText(words)
        val arrows = 92f * s
        // (what a press does there: the ones that drift are walked along, a collage is laid anew)
        val first = when (show?.heading) { AlbumView.Gallery, AlbumView.Rivers, AlbumView.Lanterns -> "Move along"; AlbumView.Mosaic -> "Collage"; AlbumView.Day -> "Year"; else -> "Picture" }.let { if (single) "Picture" else it }
        val picture = st.small.measureText(first)
        val views = if (single) 0f else st.small.measureText("View")
        val key = st.small.measureText("OK") + 36f * s
        val home = key + 20f * s + st.small.measureText(this.home)
        val b = arrows * (if (single) 1 else 2) + picture + views + home + (if (single) 1 else 2) * 58f * s
        val wide = a + b + 230f * s
        box.set(st.wf / 2 - wide / 2, y - 62f * s, st.wf / 2 + wide / 2, y + 62f * s)
        pill.color = Color.argb((205 * glow).roundToInt(), 6, 12, 28)
        c.drawRoundRect(box, 62f * s, 62f * s, pill)
        pill.color = Color.argb((46 * glow).roundToInt(), 255, 255, 255)
        pill.style = Paint.Style.STROKE
        pill.strokeWidth = 2f * s
        c.drawRoundRect(box, 62f * s, 62f * s, pill)
        c.drawLine(box.left + 90f * s + a + 25f * s, y - 26f * s, box.left + 90f * s + a + 25f * s, y + 26f * s, pill)
        pill.style = Paint.Style.FILL
        st.ink.color = Color.WHITE
        st.ink.alpha = (255 * glow).roundToInt()
        st.small.color = Color.WHITE
        st.small.alpha = (165 * glow).roundToInt()
        c.drawText(words, box.left + 78f * s, y + 19f * s, st.ink)
        var x = box.left + 78f * s + a + 76f * s
        cap(c, x - 2f * s, y, 72f * s, s)
        chevrons(c, x + 34f * s, y, s, upright = false)
        x += arrows
        c.drawText(first, x, y + 13f * s, st.small)
        x += picture + 58f * s
        if (!single) {
            cap(c, x - 2f * s, y, 72f * s, s)
            chevrons(c, x + 34f * s, y, s, upright = true)
            x += arrows
            c.drawText("View", x, y + 13f * s, st.small)
            x += views + 58f * s
        }
        cap(c, x, y, key, s)
        c.drawText("OK", x + 18f * s, y + 13f * s, st.small)
        c.drawText(this.home, x + key + 20f * s, y + 13f * s, st.small)
    }

    /** A key as the hints on every page draw it. */
    private fun cap(c: Canvas, x: Float, y: Float, wide: Float, s: Float) {
        pill.color = Color.argb((36 * glow).roundToInt(), 255, 255, 255)
        c.drawRoundRect(x, y - 30f * s, x + wide, y + 30f * s, 18f * s, 18f * s, pill)
    }

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Color.WHITE }

    /** The two arrows that do what stands after them: sideways, or up and down. */
    private fun chevrons(c: Canvas, x: Float, y: Float, s: Float, upright: Boolean) {
        line.strokeWidth = 4f * s
        line.alpha = (200 * glow).roundToInt()
        val p = android.graphics.Path()
        for (k in intArrayOf(-1, 1)) {
            if (upright) { p.moveTo(x - 9f * s, y + k * 7f * s); p.lineTo(x, y + k * 16f * s); p.lineTo(x + 9f * s, y + k * 7f * s) }
            else { p.moveTo(x + k * 7f * s, y - 9f * s); p.lineTo(x + k * 16f * s, y); p.lineTo(x + k * 7f * s, y + 9f * s) }
        }
        c.drawPath(p, line)
    }

    private fun face(context: Context, font: Int): Typeface = runCatching { ResourcesCompat.getFont(context, font) }.getOrNull() ?: Typeface.DEFAULT

    private companion object {
        const val TAG = "Album"
        const val SIGN_MS = 2_600L
        const val HURRY_MS = 4_000L
    }
}
