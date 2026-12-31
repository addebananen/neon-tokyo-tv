package com.lumera.app.album

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.roundToInt

/** The ways the album can be shown, as they are chosen. */
internal enum class AlbumView(val key: String, val title: String, val blurb: String, val tags: List<String>, /** Fewer pictures than this and it would only repeat itself. */ val least: Int) {
    Mix("mix", "A little of each", "Every view in turn, a couple of minutes of each, so the evening is never the same twice.", listOf("Changes by itself"), 1),
    Full("full", "Full picture", "One at a time over the whole screen, pixel for pixel. Upright ones stand side by side, and a small one hangs at its real size in its own light.", listOf("Calm", "Pixel for pixel"), 1),
    Mosaic("mosaic", "Mosaic", "The whole screen filled edge to edge with every picture uncropped. One changes at a time, and the others make room for its shape.", listOf("Collage", "Clock in the picture"), 5),
    Gallery("gallery", "Gallery wall", "Framed, with a mat and a lamp of their own, on a wall you walk slowly along.", listOf("Frames", "Drifts"), 3),
    Prints("prints", "Prints", "Photographs laid out on a dark table one after another, the date stamped in orange as cameras did in the eighties.", listOf("White edges", "Date stamp"), 4),
    Rivers("rivers", "Rivers", "Five columns drifting past each other, up and down, like looking up a street of signs.", listOf("Collage", "Always moving"), 12),
    Lanterns("lanterns", "Lanterns", "Pictures floating down a dark river at night, each mirrored in the water in its own light.", listOf("Night", "Reflections"), 5);

    /** What an album of [count] is shown in when this is asked for. */
    fun of(count: Int): AlbumView = if (count >= least) this else Full

    companion object {
        fun of(key: String?): AlbumView = entries.firstOrNull { it.key == key } ?: Mix
        /** The order the mix goes through them: a still one between two that move. */
        val round = listOf(Full, Lanterns, Mosaic, Gallery, Prints, Rivers)
    }
}

/**
 * The album's show: the view chosen, or each in turn, one giving way to the next through a moment of
 * dark. Holds nothing of Android's but the canvas it is given, so the tests draw it as the box does.
 */
internal class AlbumShow(private val stage: AlbumStage, view: AlbumView) {
    @Volatile var view: AlbumView = view
        private set
    private var scene: AlbumScene? = null
    private var sceneView = AlbumView.Full
    private var began = -1.0
    private var turnOf = 0
    private var wanted: AlbumView? = view
    private var fallen = false

    private var time = 0.0
    private var sceneTime = 0.0
    /** 1 = dark. */
    private var curtain = 1f
    private var pinned: Photo? = null
    private val round get() = AlbumView.round.filter { stage.deck.size >= it.least }
    private var closing = false
    private val black = Paint()

    val leading: Photo? get() = scene?.leading
    /** The view on the screen now (one of the mix's, while it is on). */
    val showing: AlbumView get() = sceneView
    val lit: Boolean get() = curtain < 0.02f

    /** Another view, now: what is there goes dark quickly. */
    fun choose(next: AlbumView) {
        if (next == view && wanted == null && pinned == null) return
        pinned = null
        view = next
        wanted = next
        closing = true
    }

    /** [photo] alone on the screen until another is, or null: back to the view chosen. */
    fun pin(photo: Photo?) {
        if (photo == null && pinned == null) return
        pinned = photo
        if (photo == null) { wanted = view; closing = true; return }
        val s = scene as? FullScene
        // (straight on from one to the next while browsing; into the first through a moment's dark)
        if (s != null && wanted == null) s.hold(photo) else { wanted = AlbumView.Full; closing = true }
    }

    /** The album has changed: the view opens again on what is in it now. */
    fun again() { wanted = if (pinned != null) AlbumView.Full else view; closing = true }

    fun turn(by: Int) { scene?.turn(by, sceneTime) }

    private fun open(asked: AlbumView) {
        val v = asked.of(stage.deck.size)
        scene?.leave()
        sceneView = v
        sceneTime = 0.0
        began = -1.0
        fallen = false
        scene = when (v) {
            AlbumView.Mosaic -> MosaicScene(stage)
            AlbumView.Gallery -> GalleryScene(stage)
            AlbumView.Prints -> PrintsScene(stage)
            AlbumView.Rivers -> RiversScene(stage)
            AlbumView.Lanterns -> LanternsScene(stage)
            else -> FullScene(stage).also { f -> pinned?.let { f.hold(it) } }
        }
    }

    /** The next frame worked out; false when it would be the same picture as the last. */
    fun step(dt: Float): Boolean {
        time += dt
        stage.frame++
        stage.loader.sweep(stage.frame)
        // (nothing in the album, or its last picture just taken out: a dark screen, drawn once)
        if (stage.deck.size == 0) {
            val first = scene != null || time == dt.toDouble()
            scene?.leave(); scene = null; pinned = null; wanted = null; closing = false; curtain = 1f
            return first
        }
        val before = curtain
        val told = stage.breathe(dt)
        if (closing) {
            curtain = (curtain + dt / (if (pinned != null) 0.16f else if (wanted != null) 0.35f else 0.9f)).coerceAtMost(1f)
            if (curtain >= 1f) {
                closing = false
                val w = wanted
                if (w != null) { turnOf = 0; open(if (w == AlbumView.Mix) round[0] else w) }
                else { turnOf = (turnOf + 1) % round.size; open(round[turnOf]) }
                wanted = null
            }
        } else if (scene == null) {
            open(if (pinned != null) AlbumView.Full else if (view == AlbumView.Mix) round[turnOf % round.size] else view)
            wanted = null
        }
        val s = scene ?: return true
        // (a collage can't be made of a handful of pictures: they are shown whole instead)
        if ((s as? MosaicScene)?.hopeless == true && !fallen) { val v = sceneView; open(AlbumView.Full); sceneView = v; fallen = true; return true }
        sceneTime += dt
        s.step(sceneTime, dt)
        if (!closing && s.ready) {
            if (began < 0) began = time
            curtain = (curtain - dt / (if (pinned != null) 0.3f else 1.4f)).coerceAtLeast(0f)
        }
        if (view == AlbumView.Mix && pinned == null && round.size > 1 && !closing && began >= 0 && time - began > stage.hold(MIX)) closing = true
        return s.moving || told || curtain != before || curtain > 0f
    }

    fun draw(c: Canvas) {
        val s = scene
        if (s == null || curtain >= 1f) { c.drawColor(Color.BLACK); return }
        s.draw(c, sceneTime)
        if (curtain > 0f) {
            black.color = Color.argb((AlbumStage.ease(curtain) * 255).roundToInt(), 0, 0, 0)
            c.drawRect(0f, 0f, stage.wf, stage.hf, black)
        }
    }

    fun leave() { scene?.leave(); scene = null; stage.loader.sweep(stage.frame + 100) }

    private companion object {
        /** Seconds of each view while they take turns. */
        const val MIX = 110f
    }
}
