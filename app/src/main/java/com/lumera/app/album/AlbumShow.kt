package com.lumera.app.album

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The ways the album can be shown, as they are chosen. */
internal enum class AlbumView(val key: String, val title: String, val blurb: String, val tags: List<String>, /** Fewer pictures than this and it would only repeat itself. */ val least: Int) {
    Mix("mix", "A Little of Each", "Every view in turn, each on a thread of its own: one summer, all the Saturdays, the blue ones. One picture leads on into the next.", listOf("Changes by itself"), 1),
    Full("full", "Full Picture", "One at a time over the whole screen, pixel for pixel. Upright ones stand side by side, and a panorama goes by from end to end.", listOf("Calm", "Pixel for pixel"), 1),
    Day("day", "On This Day", "This very week as it was, year after year. A year with nothing from these days shows the nearest it has.", listOf("Years ago", "Your own calendar"), 2),
    Mosaic("mosaic", "Mosaic", "The screen filled edge to edge, every picture whole. One changes at a time, and the others make room.", listOf("Collage", "Clock in the picture"), 5),
    Gallery("gallery", "Gallery Wall", "Framed, with a mat and a lamp of their own, on a wall you walk slowly along.", listOf("Frames", "Drifts"), 3),
    Prints("prints", "Prints", "Laid out on a dark table one after another, the date stamped in orange as in the eighties.", listOf("White edges", "Date stamp"), 8),
    Sheet("sheet", "Contact Sheet", "A whole roll of film on one sheet, in the order it was taken. A red pencil goes round one, and it comes up large.", listOf("Collage", "A roll at a time"), 14),
    Rivers("rivers", "Rivers", "One at a time comes to rest before you, and the others stream past it, like looking up a street of signs.", listOf("Collage", "Comes to rest"), 24),
    Lanterns("lanterns", "Lanterns", "Each picture a paper lantern set on a dark river at night, lit from within and mirrored in the water.", listOf("Night", "Reflections"), 6);

    /** What an album of [count] is shown in when this is asked for. */
    fun of(count: Int): AlbumView = if (count >= least) this else Full

    companion object {
        fun of(key: String?): AlbumView = entries.firstOrNull { it.key == key } ?: Mix
        /** Those the mix goes through. */
        val round = listOf(Full, Day, Lanterns, Mosaic, Gallery, Prints, Sheet, Rivers)
    }
}

/** What A Little of Each is a little of. */
internal enum class AlbumMix(val key: String, val title: String, private val views: Set<AlbumView>?) {
    All("all", "All eight", null),
    /** Many at once, each time laid out anew. */
    Collages("collages", "Collages", setOf(AlbumView.Mosaic, AlbumView.Prints, AlbumView.Sheet, AlbumView.Gallery, AlbumView.Rivers)),
    /** For a room somebody sits in: nothing streams past. */
    Quiet("quiet", "The quiet ones", setOf(AlbumView.Full, AlbumView.Day, AlbumView.Gallery, AlbumView.Lanterns));

    operator fun contains(v: AlbumView) = views == null || v in views
}

/**
 * The album's show: the view chosen, or each in turn. The next one is made ready beside the one on the
 * screen, its pictures read, and only then do the two melt into each other: nothing goes dark on the
 * way. Holds nothing of Android's but the canvas it is given, so the tests draw it as the box does.
 */
internal class AlbumShow(private val stage: AlbumStage, view: AlbumView) {
    @Volatile var view: AlbumView = view
        private set
    private var scene: AlbumScene? = null
    private var sceneView = AlbumView.Full
    private var sceneTime = 0.0
    /** When the scene on the screen had it to itself, or -1 until it has. */
    private var began = -1.0

    // ---- What comes after it ----
    private var next: AlbumScene? = null
    private var nextView = AlbumView.Full
    private var nextTime = 0.0
    private var nextAsked = 0.0
    /** The mix's own turn, made ready ahead of its time; anything asked for comes as soon as it can. */
    private var inTurn = false
    /** 0..1 as the next melts in, or -1. */
    private var melt = -1f
    private var meltFor = 1f
    /** How fast time goes in the view on the screen: it runs out softly before the next melts in, and what goes stands still. */
    private var pace = 1f
    private var waited = 0f
    /** What goes, kept as one picture of itself while the next plays under it: one view is drawn a frame, never two. */
    private val still: AlbumStill? = if (android.os.Build.VERSION.SDK_INT >= 29) AlbumStill() else null

    // ---- The picture that goes with it ----
    /** The one that leads as the next view is asked for: it goes from its place in the one to its place in the other. */
    private var hero: Photo? = null
    private val here = AlbumStage.Stand()
    private val there = AlbumStage.Stand()
    private var flies = false

    private var time = 0.0
    /** 1 = dark: only as the show begins. */
    private var curtain = 1f
    private var pinned: Photo? = null
    private var likely: Photo? = null
    /** The picture being put behind Home, and where. */
    private var placing: Pair<Photo, AlbumWallpaper.Place>? = null
    /** Opened by hand: it comes up at the pace of a page, not of a screensaver. */
    var quick = false
    private val bag = ArrayDeque<AlbumView>()
    private var rounds = 0
    private val black = Paint()

    val leading: Photo? get() = (if (melt >= 0f) next else scene)?.leading
    /** The view on the screen now (one of the mix's, while it is on). */
    val showing: AlbumView get() = if (melt >= 0f) nextView else sceneView
    /** What the view on the screen is of, for the log. */
    val of: String? get() = (if (melt >= 0f) next else scene)?.thread?.title
    /** Nothing on the screen is half way to anywhere. */
    val calm: Boolean get() = melt < 0f && scene?.calm != false
    val lit: Boolean get() = curtain < 0.02f
    /** A view asked for by hand is still on its way. */
    /** The view on its way in if there is one, or the one on the screen. */
    val heading: AlbumView get() = waits?.first?.of(stage.deck.size) ?: if (next != null) nextView else sceneView
    val coming: Boolean get() = (next != null || melt >= 0f || waits != null) && (!inTurn || waits != null)

    /** The mix's next view: every one of them once before any comes again, in an order of the night's own. */
    private fun deal(): AlbumView {
        val round = AlbumView.round.filter { fits(it) }
        bag.removeAll { it !in round }
        if (bag.isEmpty()) {
            // (an evening opens on what it was these very days, if there is anything of them)
            // (and only every other time round: the same few years twice in an evening were a loop)
            rounds++
            bag.addAll(round.filter { it != AlbumView.Day || rounds % 2 == 1 || round.size < 4 }.shuffled(stage.rnd).let { l -> if (scene == null && stage.opensOnDay && AlbumView.Day in l) listOf(AlbumView.Day) + (l - AlbumView.Day) else l })
            if (bag.size > 1 && bag.first() == sceneView && scene != null) bag.addLast(bag.removeFirst())
        }
        return bag.removeFirstOrNull() ?: AlbumView.Full
    }

    /** Whether the mix has [v] in it: enough pictures, and for these days in other years some of those. */
    private fun fits(v: AlbumView) = v in stage.look.mix && stage.deck.size >= v.least && (v != AlbumView.Day || stage.deck.size > 0 && days)
    private var daysOf: AlbumDeck? = null
    private var days = false
        get() { if (daysOf !== stage.deck) { daysOf = stage.deck; field = AlbumDeck.thisDay(stage.deck.all(), stage.today()).any { it.week && it.ago > 0 } }; return field }

    // ---- What the mix's views are made of ----
    private var threadsOf: AlbumDeck? = null
    private var lookedAt = 0
    private var threads: List<AlbumThread> = emptyList()
        get() { if (threadsOf !== stage.deck || lookedAt != AlbumThreads.looked) { threadsOf = stage.deck; lookedAt = AlbumThreads.looked; field = AlbumThreads.of(stage.deck.all()) }; return field }
    /** Those told already this evening, the latest last. */
    private val lately = ArrayDeque<String>()
    private fun thread(v: AlbumView, through: Photo?): AlbumThread? =
        AlbumThreads.next(threads, v, through, lately, stage.rnd)?.also { lately.add(it.key); while (lately.size > max(2, threads.size * 2 / 3)) lately.removeFirst() }

    private fun made(asked: AlbumView): AlbumScene = placing?.let { (p, at) -> PlacingScene(stage, p, at) } ?: when (asked.of(stage.deck.size)) {
        AlbumView.Mosaic -> MosaicScene(stage)
        AlbumView.Day -> DayScene(stage).takeIf { it.any } ?: FullScene(stage)
        AlbumView.Gallery -> GalleryScene(stage)
        AlbumView.Prints -> PrintsScene(stage)
        AlbumView.Sheet -> SheetScene(stage)
        AlbumView.Rivers -> RiversScene(stage)
        AlbumView.Lanterns -> LanternsScene(stage)
        else -> FullScene(stage).also { f -> pinned?.let { f.hold(it, likely) } }
    }

    private fun ask(asked: AlbumView, turn: Boolean = false) {
        // (one already melting in gets there first, quickly: half of it left and the whole of it there was a jump)
        if (melt >= 0f) { waits = asked to turn; meltFor = min(meltFor, 0.16f / (1f - melt).coerceAtLeast(0.1f)); return }
        next?.leave()
        next = null
        pace = 1f
        waited = 0f
        scene?.closing = false
        if (scene == null || stage.deck.size == 0) return
        nextView = asked.of(stage.deck.size)
        next = made(asked)
        val old = scene
        // (the picture that goes along: the one in front, or one they both have where the next has its own few)
        hero = if (pinned != null || placing != null || old is PlacingScene) null
        else next?.holds().let { own -> if (own == null) old?.leading?.takeIf { stage.deck.has(it) } else own.firstOrNull { p -> stage.deck.has(p) && old?.stands(p, sceneTime, here) == true } }
        // (and what it has in common with others is what the next view is of: one it shares with some, in front or beside it)
        if (view == AlbumView.Mix && pinned == null && placing == null && next?.holds() == null) {
            val through = listOfNotNull(hero) + ArrayList<Photo>().also { l -> old?.shown { p -> if (p != hero && stage.deck.has(p) && old.stands(p, sceneTime, here)) l.add(p) } }
            val led = through.firstNotNullOfOrNull { p -> thread(nextView, p)?.let { p to it } }
            if (led != null) { hero = led.first; next?.thread = led.second } else next?.thread = thread(nextView, null).also { if (it != null) hero = null }
        }
        next?.lead = hero
        old?.keep = hero
        nextTime = 0.0
        nextAsked = time
        inTurn = turn
    }

    private fun land() {
        scene?.leave()
        scene = next
        sceneView = nextView
        sceneTime = nextTime
        began = time
        next = null
        melt = -1f
        pace = 1f
        still?.drop()
        flies = false
        hero = null
        scene?.lead = null
        waits?.let { (v, turn) -> waits = null; ask(v, turn) }
    }

    /** Asked for while another was on its way in. */
    private var waits: Pair<AlbumView, Boolean>? = null

    /** Another view: it comes as soon as it is ready, over the one there is. */
    fun choose(next: AlbumView) {
        val alone = pinned != null || placing != null
        if (next == view && !alone) return
        pinned = null
        placing = null
        view = next
        // (back to the one still on the screen before the other had come)
        if (!alone && next != AlbumView.Mix && next.of(stage.deck.size) == sceneView && melt < 0f) { this.next?.leave(); this.next = null; return }
        ask(if (next == AlbumView.Mix) deal() else next)
    }

    /** [photo] as Home would wear it at [place], moved about there until it is null: back to the picture alone. */
    fun place(photo: Photo?, place: AlbumWallpaper.Place?) {
        if (photo == null || place == null) {
            if (placing == null) return
            placing = null
            ask(if (pinned != null) AlbumView.Full else if (view == AlbumView.Mix) deal() else view)
            return
        }
        placing = photo to place
        val there = listOf(next, scene).firstNotNullOfOrNull { (it as? PlacingScene)?.takeIf { s -> s.photo == photo } }
        if (there != null) there.move(place) else ask(AlbumView.Full)
    }

    /** [photo] alone on the screen until another is, or null: back to the view chosen. [then]: the one likely to be next. */
    fun pin(photo: Photo?, then: Photo? = null) {
        placing = null
        likely = then
        if (photo == null) {
            if (pinned == null) return
            pinned = null
            ask(if (view == AlbumView.Mix) deal() else view)
            return
        }
        pinned = photo
        val coming = next as? FullScene
        if (coming != null) { coming.hold(photo, then); inTurn = false; return }
        // (straight on from one to the next while browsing)
        val s = scene as? FullScene
        if (s != null && melt < 0f) { next?.leave(); next = null; s.hold(photo, then) } else ask(AlbumView.Full)
    }

    /** Another choice of what the mix goes through: one that is not of it gives way. */
    fun mixed() {
        if (view != AlbumView.Mix || pinned != null || placing != null) return
        if (sceneView !in stage.look.mix) ask(deal())
        // (the one waiting for its turn is not of it any more: another is asked for in its stead)
        else if (next != null && melt < 0f && nextView !in stage.look.mix) { next?.leave(); next = null; hero = null; scene?.keep = null; scene?.closing = false; pace = 1f; waited = 0f }
    }

    /** The album has changed: the view opens again on what is in it now. */
    fun again() = ask(if (pinned != null || placing != null) AlbumView.Full else if (view == AlbumView.Mix) (if (sceneView.least <= stage.deck.size && sceneView in stage.look.mix) sceneView else deal()) else view)

    fun turn(by: Int) { if (melt >= 0f) next?.turn(by, nextTime) else scene?.turn(by, sceneTime) }

    /** The next frame worked out; false when it would be the same picture as the last. */
    fun step(dt: Float): Boolean {
        time += dt
        stage.frame++
        stage.loader.sweep(stage.frame)
        // (nothing in the album, or its last picture just taken out: a dark screen, drawn once)
        if (stage.deck.size == 0) {
            val first = scene != null || time == dt.toDouble()
            scene?.leave(); scene = null
            next?.leave(); next = null
            still?.drop(); pace = 1f
            melt = -1f; waits = null; pinned = null; placing = null; curtain = 1f
            return first
        }
        val before = curtain
        val told = stage.breathe(dt, leading?.tone)
        if (scene == null) {
            val v = if (pinned != null || placing != null) AlbumView.Full else if (view == AlbumView.Mix) deal() else view
            sceneView = v.of(stage.deck.size)
            scene = made(v)
            if (view == AlbumView.Mix && pinned == null && placing == null) scene?.thread = thread(sceneView, null)
            sceneTime = 0.0
            began = -1.0
        }
        // (a collage can't be made of a handful of pictures: they are shown whole instead)
        fun instead(m: AlbumScene) = FullScene(stage).also { it.thread = m.thread; it.lead = m.lead; m.leave() }
        (scene as? MosaicScene)?.takeIf { it.hopeless }?.let { scene = instead(it); sceneTime = 0.0; sceneView = AlbumView.Full }
        (next as? MosaicScene)?.takeIf { it.hopeless }?.let { next = instead(it); nextTime = 0.0; nextView = AlbumView.Full }
        val s = scene ?: return true
        if (melt < 0f) { sceneTime += dt * pace; s.step(sceneTime, dt * pace) }
        val words = s.tell(dt)
        // (a view that drifts on faster than its pictures are read was never ready, and the screen stayed dark)
        if (s.ready || sceneTime > SLOW) {
            if (began < 0) began = time
            curtain = (curtain - dt / (if (pinned != null || quick) 0.24f else 1.4f)).coerceAtLeast(0f)
        }
        // (midnight: these days are other days now)
        if ((s as? DayScene)?.stale == true && next == null && melt < 0f && pinned == null) ask(AlbumView.Day, turn = true)
        val on = began >= 0 && view == AlbumView.Mix && pinned == null && placing == null
        if (on && next == null && time - began > stage.hold(MIX) - AHEAD && AlbumView.round.count { fits(it) } > 1) ask(deal(), turn = true)
        val n = next
        if (n != null) {
            // (once it is there it waits as it is for its turn)
            if (melt >= 0f || !n.ready) { nextTime += dt; n.step(nextTime, dt); n.tell(dt) }
            val due = melt < 0f && (!inTurn || time - began > stage.hold(MIX)) && (n.ready || time - nextAsked > PATIENCE)
            // (what is half way somewhere gets there first: two pictures seen through each other stood still, critic 4)
            if (melt < 0f && inTurn && time - began > stage.hold(MIX) - LAST) s.closing = true
            if (due && inTurn) { waited += dt; if (s.calm || waited > 4f) pace = (pace - dt / BRAKE).coerceAtLeast(0f) }
            if (due && (!inTurn || pace <= 0f)) {
                melt = 0f
                flies = hero?.let { p -> s.stands(p, sceneTime, here) && n.stands(p, nextTime, there) } == true
                meltFor = if (pinned != null || placing != null) 0.3f else if (inTurn) (if (flies) 2.4f else 1.8f) else if (flies) 0.75f else 0.45f
            } else if (melt >= 0f) {
                melt += dt / meltFor
                if (melt >= 1f) { land(); return true }
            }
        }
        return s.moving || told || words || pace < 1f || melt >= 0f || curtain != before || curtain > 0f
    }

    fun draw(c: Canvas) = stage.inRoom(c) { play(it) }

    private fun play(c: Canvas) {
        val s = scene
        if (s == null || curtain >= 1f) { c.drawColor(Color.BLACK); return }
        val n = next
        val p = hero.takeIf { flies && n != null && melt > 0f }
        stage.flying = p
        // (what it says goes first, as it comes to rest)
        if (n == null || melt <= 0f) { stage.saidBy = if (inTurn && !quick && n != null) AlbumStage.ease(pace) else 1f; stage.clockBy = if (hero != null) stage.saidBy else 1f; s.show(c, sceneTime); stage.saidBy = 1f; stage.clockBy = 1f }
        else {
            // (the next beneath, whole; what goes fades from over it)
            val turn = inTurn && !quick
            // (quickly through the middle: faces of the one over faces of the other for a second were ghosts, critic 7)
            val left = 1f - AlbumStage.ease(if (flies) (melt - 0.10f) / 0.50f else (melt - 0.12f) / 0.64f)
            // (two clocks half seen in two places are none: the new one comes once the old is all but gone)
            // (and none at all while a picture flies between them: it cut the time in two, critic 9)
            val bare = turn && hero != null
            stage.clockBy = if (bare) AlbumStage.ease((melt - 0.74f) / 0.26f) else if (n.clockAt == null || n.clockAt == s.clockAt) 1f else AlbumStage.ease((melt - 0.46f) / 0.42f)
            stage.saidBy = if (turn) AlbumStage.ease((melt - 0.55f) / 0.45f) else 1f
            n.show(c, nextTime)
            stage.clockBy = if (bare) 0f else 1f
            stage.saidBy = if (turn) 0f else 1f
            if (left > 0.003f) {
                if (still != null && c.isHardwareAccelerated) still.over(c, stage.w, stage.h, left) { s.show(it, sceneTime) }
                else {
                    val at = c.saveLayerAlpha(null, (left * 255).roundToInt())
                    s.show(c, sceneTime)
                    c.restoreToCount(at)
                }
            }
        }
        stage.saidBy = 1f
        stage.clockBy = 1f
        stage.flying = null
        // (the next goes on moving meanwhile: it lands where it is there)
        if (p != null && n != null) { s.stands(p, sceneTime, here); n.stands(p, nextTime, there); stage.fly(c, here, there, AlbumStage.ease(melt)) }
        if (curtain > 0f) {
            black.color = Color.argb((AlbumStage.ease(curtain) * 255).roundToInt(), 0, 0, 0)
            c.drawRect(0f, 0f, stage.wf, stage.hf, black)
        }
    }

    fun leave() { still?.drop(); scene?.leave(); scene = null; next?.leave(); next = null; melt = -1f; waits = null; stage.loader.sweep(stage.frame + 100) }

    private companion object {
        /** Seconds of each view while they take turns. */
        const val MIX = 110f
        /** How long before its turn the next one starts reading its pictures. */
        const val AHEAD = 12f
        /** One that never gets ready comes on all the same after this. */
        const val PATIENCE = 14.0
        /** And the first one of all comes up after this, with what it has. */
        const val SLOW = 5.0
        /** And how long the view on the screen takes to come to rest before it goes. */
        const val BRAKE = 1.1f
        /** And for so long before that it begins nothing new. */
        const val LAST = 3f
    }
}

/** A view that stands still, drawn once and kept in the graphics memory, and laid over another again and again. */
@android.annotation.TargetApi(29)
private class AlbumStill {
    private val node = android.graphics.RenderNode("album-still").apply { setUseCompositingLayer(true, null) }
    private var kept = false

    fun over(c: Canvas, w: Int, h: Int, alpha: Float, draw: (Canvas) -> Unit) {
        if (!kept || !node.hasDisplayList()) {
            node.setPosition(0, 0, w, h)
            draw(node.beginRecording(w, h))
            node.endRecording()
            kept = true
        }
        node.alpha = alpha
        c.drawRenderNode(node)
    }

    fun drop() { if (kept) { kept = false; node.discardDisplayList() } }
}
