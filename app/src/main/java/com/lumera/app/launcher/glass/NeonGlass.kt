package com.lumera.app.launcher.glass

import android.content.Context
import android.view.Choreographer
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.traverseAncestors
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import com.lumera.app.os.prefsOf

/**
 * Whether the home screen's glass is real (NeonGlass) and where its panes are.
 *
 * On by default on Neon Tokyo OS (the Ugoos SK3), whose graphics chip draws the film and
 * the blur at 4K with room to spare. Off on TVs like the TCL, where the film stays on the video
 * chip and the glass stays smoked. `neon_glass` in the `ui_look` prefs overrides either way
 * ("on"/"off"), for testing on the emulator.
 */
object NeonGlass {
    /** True while a NeonGlass renderer draws the home film; the panes then draw no smoke of their own. */
    var active by mutableStateOf(false)
        internal set

    /** True while the film is actually on the screen under the panes (not a painting standing in). */
    var showing by mutableStateOf(false)
        internal set

    /** Real glass right now: the panes may drop their smoke. */
    val real: Boolean get() = active && showing

    /** Set by a test preview to force NeonGlass on or off; null leaves the choice to the device. */
    var previewOverride: Boolean? = null

    fun wanted(context: Context): Boolean {
        previewOverride?.let { return it }
        when (context.prefsOf("ui_look").getString("neon_glass", null)) {
            "on" -> return true
            "off" -> return false
        }
        // Only on the SK3 box: on Google TV (the OS look on the TCL too) the film stays on the
        // video chip, as it always has
        return com.lumera.app.os.NeonOs.box
    }

    // ---- panes ----

    internal const val KIND_LIQUID = 0f
    internal const val KIND_FROST = 1f
    internal const val KIND_PANEL = 2f

    private val nodes = LinkedHashSet<PaneNode>()
    private var renderer: NeonGlassRenderer? = null
    private var surfaceView: View? = null
    private val at = IntArray(2)
    private val viewAt = IntArray(2)
    private val inWindow = IntArray(2)
    private var polling = false

    internal fun add(node: PaneNode) { nodes += node }
    internal fun remove(node: PaneNode) { nodes -= node }

    /** The renderer and the view it draws on: from then on the pane rectangles go to it every frame. */
    internal fun bind(r: NeonGlassRenderer?, view: View?) {
        surfaceView?.viewTreeObserver?.let { if (it.isAlive) it.removeOnPreDrawListener(preDraw) }
        renderer = r
        surfaceView = view
        active = r != null
        r?.setCovered(covered)
        if (!rests[0].isNaN()) r?.ripple(rests[0], rests[1], rests[2])
        // Where the panes are is read just before the window draws them (after this frame's
        // layout and animation), and the glass is drawn for the same frame at once, so the blur
        // and the rims Compose draws over it move together rather than a frame apart
        view?.viewTreeObserver?.addOnPreDrawListener(preDraw)
        if (r != null && !polling) {
            polling = true
            Choreographer.getInstance().postFrameCallback(poll)
        }
    }

    /** Lets go of [r] if it is the one bound (a newer home screen may have taken over). */
    internal fun unbind(r: NeonGlassRenderer) {
        if (renderer === r) bind(null, null)
    }

    /** Only the panes whose top lies above this (px on the screen) are drawn; NaN draws all (the theme picker's rows step away). */
    @Volatile
    var keepAbove = Float.NaN

    /** How much of the glass shows (1 all, 0 none): Home's quiet fades it with the rows. */
    fun fade(f: Float) {
        renderer?.setFade(f)
    }

    // (whether Home's own picture covers the glass whole: a full sheet over Home, OS)
    private var covered = false

    /** Home's own picture stands over the glass whole, or no longer: the glass rests meanwhile. */
    fun cover(on: Boolean) {
        covered = on
        renderer?.setCovered(on)
    }

    /**
     * Where the quiet clock's words stand (px in the window), and how much they show now (0..1):
     * Deep Blue's motes are kept off them. Null when Home has no quiet clock.
     */
    @Volatile
    var calm: android.graphics.RectF? = null
    /** Where Home's own clock and date stand, kept clear of the motes while Home isn't quiet. */
    @Volatile
    var calmHome: android.graphics.RectF? = null
    @Volatile
    var calmBy: (() -> Float)? = null

    private val rests = floatArrayOf(Float.NaN, Float.NaN, 0f)

    /**
     * A tile took the focus at (x, y) px on the screen: Deep Blue's water rings out from there.
     * [wide]: how wide an app's tile is, which rain may fall on; 0 for a card with words on it, which
     * it never does (round 67 read drops over a widget's words as dust on the panel).
     */
    fun ripple(x: Float, y: Float, wide: Float = 0f) {
        // (the first tile in focus has it before the glass is there: told again then)
        rests[0] = x; rests[1] = y; rests[2] = wide
        renderer?.ripple(x, y, wide)
    }

    /** The hour's light on a photo of one's own ([PhotoEvening]): a low sun's gold and the night, 0 to 1. */
    @Volatile internal var eveGold = 0f
    @Volatile internal var eveNight = 0f
    fun evening(gold: Float, night: Float) {
        if (gold == eveGold && night == eveNight) return
        eveGold = gold
        eveNight = night
        renderer?.relit()
    }

    /** Something the glass shows has changed ([GlassWeather]): it is drawn again. */
    fun changed() { renderer?.relit() }

    /** The home screen's lean (in px) and enlargement, which NeonGlass gives the film itself. */
    var lean: (() -> Pair<Offset, Float>)? = null

    private val preDraw = android.view.ViewTreeObserver.OnPreDrawListener {
        val r = renderer
        val v = surfaceView
        if (r != null && v != null) {
            r.setPanes(collect(v))
            lean?.invoke()?.let { (o, sc) -> r.setLean(o.x, o.y, sc) } ?: r.setLean(0f, 0f, 1f)
            r.drawNow()
            // Home is drawing again (back from behind an app): the per-frame watch resumes
            if (!polling) {
                polling = true
                Choreographer.getInstance().postFrameCallback(poll)
            }
        }
        true
    }

    private val poll = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val r = renderer
            val v = surfaceView
            if (r == null || v == null) {
                polling = false
                return
            }
            // Neon Tokyo OS: Home behind an app (its window hidden) has no glass to place: the
            // watch stops rather than run every vsync for hours under a film or a game, and the
            // window's next draw ([preDraw]) starts it again
            if (!v.isAttachedToWindow || v.windowVisibility != View.VISIBLE) {
                polling = false
                return
            }
            val p = collect(v)
            r.setPanes(p)
            lean?.invoke()?.let { (o, sc) -> r.setLean(o.x, o.y, sc) } ?: r.setLean(0f, 0f, 1f)
            r.drawNow()
            // Neon Tokyo OS: panes that have stood still for half a second stop the watch too: a
            // pane only moves when Home's window draws, and its next draw ([preDraw]) starts the
            // watch again (the speed critic, round 4: a settled Home ran this every vsync, 24
            // getLocation and 48 localToWindow a frame on the main thread)
            if (p === polledLast) stillFrames++ else stillFrames = 0
            polledLast = p
            if (com.lumera.app.os.NeonOs.active && stillFrames >= STILL_FRAMES) {
                polling = false
                stillFrames = 0
                return
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }
    // (main thread) how many polls in a row found the panes where they were
    private var stillFrames = 0
    private var polledLast: FloatArray? = null
    private const val STILL_FRAMES = 30

    private var last = FloatArray(0)
    // (the CI's panes log, written on a thread of its own; made only where that log is asked for)
    private val panesLog by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "neon-panes-log").apply { isDaemon = true } } }
    private var loggedAt = 0L
    private var dirty = false
    // Filled every frame and copied only when the panes moved: an idle Home made a new array
    // every vsync before
    private var scratch = FloatArray(0)

    private fun collect(surface: View): FloatArray {
        surface.getLocationOnScreen(at)
        val need = nodes.size * NeonGlassRenderer.PANE_FLOATS
        if (scratch.size < need) scratch = FloatArray(need)
        val out = scratch
        var n = 0
        // (the host's own offset into the screen once per host a frame: every pane of a window
        // shares one, and each asked for it again, two location calls a pane a vsync: round 7)
        var lastHost: View? = null
        var dx = 0f
        var dy = 0f
        for (node in nodes) {
            val c = node.coords ?: continue
            if (!c.isAttached || !node.live()) continue
            val host = node.hostView ?: continue
            // Only this window's panes: an overlay's glass (the Control Center over Home) would be
            // drawn under Home's own buttons and stay behind after its window went
            if (host.rootView !== surface.rootView) continue
            // localToWindow is in window coordinates: the window's own place on screen is the host's
            // place on screen minus its place in the window (not zero when the window runs under
            // a status bar and the content sits below it)
            if (host !== lastHost || !com.lumera.app.os.NeonOs.active) {
                host.getLocationOnScreen(viewAt)
                host.getLocationInWindow(inWindow)
                dx = (viewAt[0] - inWindow[0] - at[0]).toFloat()
                dy = (viewAt[1] - inWindow[1] - at[1]).toFloat()
                lastHost = host
            }
            // Unclipped corners (with any scale a parent layer gives the pane), and the clipped box
            // A pane that the focus scales and leans in 3D is a trapezoid on the screen: its four
            // corners go to the renderer, which draws the glass in the pane's own (leaned) plane,
            // so the plate matches the painted rim exactly; the box round them bounds the draw
            val cw = c.size.width.toFloat()
            val ch = c.size.height.toFloat()
            // (clipped first: a pane scrolled out of sight (19 on the Games tab) is passed over
            // before its four corners are worked out, the speed critic, round 8)
            val whole = c.boundsInWindow()
            if (whole.width <= 0f || whole.height <= 0f) continue
            val trail = node.trail()
            val cutAt = trail?.let { t -> if (t.left.isNaN()) null else t.startCut()?.let { t.left + node.px(it) } }
            val clip = if (cutAt == null) whole else whole.copy(left = maxOf(whole.left, cutAt))
            if (clip.width <= 0f) continue
            val p0 = c.localToWindow(Offset.Zero)
            val p1 = c.localToWindow(Offset(cw, 0f))
            val p2 = c.localToWindow(Offset(0f, ch))
            val p3 = c.localToWindow(Offset(cw, ch))
            val tl = Offset(minOf(p0.x, p1.x, p2.x, p3.x), minOf(p0.y, p1.y, p2.y, p3.y))
            val br = Offset(maxOf(p0.x, p1.x, p2.x, p3.x), maxOf(p0.y, p1.y, p2.y, p3.y))
            val w = br.x - tl.x
            val h = br.y - tl.y
            if (w <= 1f || h <= 1f) continue
            if (!keepAbove.isNaN() && tl.y + dy > keepAbove) continue
            val scale = if (cw > 0f) (p1 - p0).getDistance() / cw else 1f
            out[n++] = tl.x + dx; out[n++] = tl.y + dy; out[n++] = w; out[n++] = h
            out[n++] = node.radiusPx * scale; out[n++] = node.kind
            out[n++] = clip.left + dx; out[n++] = clip.top + dy; out[n++] = clip.right + dx; out[n++] = clip.bottom + dy
            // How far the pane is lifted toward the viewer (a focused tile grows): 0..1
            out[n++] = ((scale - 1f) * 12f).coerceIn(0f, 1f)
            out[n++] = p0.x + dx; out[n++] = p0.y + dy; out[n++] = p1.x + dx; out[n++] = p1.y + dy
            out[n++] = p2.x + dx; out[n++] = p2.y + dy; out[n++] = p3.x + dx; out[n++] = p3.y + dy
            out[n++] = cw; out[n++] = ch
            val right = trail?.right ?: Float.NaN
            if (trail != null && !right.isNaN() && trail.on() && !com.lumera.app.os.OsAccess.contrast) {
                out[n++] = right - node.px(trail.width) + dx
                out[n++] = right - node.px(trail.clear) + dx
            } else {
                out[n++] = 0f; out[n++] = 0f
            }
            out[n++] = node.strength()
        }
        var same = n == last.size
        var k = 0
        while (same && k < n) {
            if (out[k] != last[k]) same = false
            k++
        }
        if (!same) {
            last = out.copyOf(n)
            dirty = true
        }
        // For the 4K pass: where the panes are, once they have moved, at most once a second (only
        // where the log asks for them, log.tag.NeonGlassPanes D, as the CI sets it: on the box no
        // string is built: round 7)
        val now = android.os.SystemClock.uptimeMillis()
        if (dirty && now - loggedAt > 1000 && (!com.lumera.app.os.NeonOs.active || android.util.Log.isLoggable("NeonGlassPanes", android.util.Log.DEBUG))) {
            loggedAt = now
            dirty = false
            // (built and written off the main thread: run 454's 4K pass caught main 7.3 s here,
            // in the log's write, the speed critic, round 9; [last] is never written again)
            val shown = last
            val write = Runnable {
                val sb = StringBuilder("panes ${shown.size / NeonGlassRenderer.PANE_FLOATS}:")
                var i = 0
                while (i + NeonGlassRenderer.PANE_FLOATS <= shown.size) {
                    sb.append(" [${shown[i].toInt()},${shown[i + 1].toInt()} ${shown[i + 2].toInt()}x${shown[i + 3].toInt()} k${shown[i + 5].toInt()}]")
                    i += NeonGlassRenderer.PANE_FLOATS
                }
                android.util.Log.d("NeonGlassPanes", sb.toString())
            }
            if (com.lumera.app.os.NeonOs.active) panesLog.execute(write) else write.run()
        }
        // Same panes in the same places: the old array, so the renderer sees nothing new
        return last
    }
}

/**
 * A row's trailing fade ([com.lumera.app.ui.motion.osTrailingFade]) told to the glass of its cards,
 * so a card still to come melts into the margin glass and all, not its words alone. [right] is the
 * row's right edge in its window, kept by [paneTrail].
 */
internal class PaneTrail(
    val width: androidx.compose.ui.unit.Dp,
    val clear: androidx.compose.ui.unit.Dp,
    val on: () -> Boolean,
    // Where the row's words are cut at its start once it has moved (the gap before the keyline),
    // or null: the glass of a card scrolled past is cut there too, not left standing in the margin
    // with no words on it (games visual critic 8: a pane at x 20-55 beside the Games tab's rows)
    val startCut: () -> androidx.compose.ui.unit.Dp? = { null },
) {
    @Volatile var right: Float = Float.NaN
    @Volatile var left: Float = Float.NaN
}

internal val LocalPaneTrail = androidx.compose.runtime.compositionLocalOf<PaneTrail?> { null }

/** Keeps [trail]'s right edge where this row ends. */
internal fun Modifier.paneTrail(trail: PaneTrail): Modifier =
    this.onGloballyPositioned { val b = it.boundsInWindow(); trail.right = b.right; trail.left = b.left }

/** False over content on its way out (a Home tab being left): its panes are not drawn. */
internal val LocalPanesLive = androidx.compose.runtime.compositionLocalOf { true }

/**
 * What fades by a layer's alpha says it to its glass too: NeonGlass draws the panes under Home, where
 * no layer reaches them (run 962: the widgets out of sight stood as three empty panes at Home's foot,
 * and the round buttons as blank discs once Home had risen).
 */
internal fun Modifier.panesAt(strength: () -> Float): Modifier = this then PanesAtElement(strength)

private data class PanesAtElement(val strength: () -> Float) : ModifierNodeElement<PanesAtNode>() {
    override fun create() = PanesAtNode(strength)
    override fun update(node: PanesAtNode) { node.strength = strength }
    override fun InspectorInfo.inspectableProperties() { name = "panesAt" }
}

internal class PanesAtNode(var strength: () -> Float) : Modifier.Node(), androidx.compose.ui.node.TraversableNode {
    override val traverseKey: Any get() = PanesAtNode
    companion object
}

/** Marks a pane of glass for NeonGlass to fill with the blurred film behind it. */
internal fun Modifier.neonGlassPane(shape: Shape, kind: Float): Modifier = this then PaneElement(shape, kind)

private data class PaneElement(val shape: Shape, val kind: Float) : ModifierNodeElement<PaneNode>() {
    override fun create() = PaneNode(shape, kind)
    override fun update(node: PaneNode) {
        node.shape = shape
        node.kind = kind
        node.coords?.let { node.measure(it) }
    }
    override fun InspectorInfo.inspectableProperties() { name = "neonGlassPane" }
}

internal class PaneNode(var shape: Shape, var kind: Float) :
    Modifier.Node(), GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {
    var coords: LayoutCoordinates? = null
    var hostView: View? = null
    var radiusPx = 0f

    // (found once: what a pane stands in does not change while it is there)
    private val fades = ArrayList<PanesAtNode>(2)

    /** How much of the pane shows by the layers it stands in ([panesAt]). */
    fun strength(): Float {
        var k = 1f
        for (f in fades) k *= f.strength()
        return k.coerceIn(0f, 1f)
    }

    override fun onAttach() {
        fades.clear()
        traverseAncestors(PanesAtNode) { (it as? PanesAtNode)?.let(fades::add); true }
        hostView = currentValueOf(LocalView)
        NeonGlass.add(this)
    }

    override fun onDetach() {
        NeonGlass.remove(this)
        coords = null
        hostView = null
    }

    /** Whether the content the pane is in is still the one shown ([LocalPanesLive]). */
    fun live(): Boolean = isAttached && runCatching { currentValueOf(LocalPanesLive) }.getOrDefault(true)

    /** The trailing fade of the row the pane is in, if it has one. */
    fun trail(): PaneTrail? = if (!isAttached) null else runCatching { currentValueOf(LocalPaneTrail) }.getOrNull()

    fun px(dp: androidx.compose.ui.unit.Dp): Float = runCatching { with(currentValueOf(LocalDensity)) { dp.toPx() } }.getOrDefault(0f)

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        coords = coordinates
        measure(coordinates)
    }

    fun measure(c: LayoutCoordinates) {
        if (!isAttached) return
        val size = Size(c.size.width.toFloat(), c.size.height.toFloat())
        radiusPx = when (val o = shape.createOutline(size, LayoutDirection.Ltr, currentValueOf(LocalDensity))) {
            is Outline.Rounded -> o.roundRect.topLeftCornerRadius.x
            is Outline.Rectangle -> 0f
            // A generic outline (a squircle): a rounded box close to it
            is Outline.Generic -> minOf(size.width, size.height) * 0.25f
        }
    }
}
