package com.lumera.app.launcher.glass

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** How often a frame that stays is drawn again in the hour's light (ms). */
private const val STILL_REDRAW_MS = 100L

/** How long a painted picture may take to reach the glass before it is painted again (ms). */
private const val PAINT_WAIT_MS = 1_500

/**
 * NeonGlass: the home screen's film and its glass drawn in one place, on the graphics chip.
 *
 * Android 12 (the Ugoos SK3) has no RuntimeShader, and a film on a SurfaceView can't be blurred by
 * anything drawn over it. So the film comes here instead: the player decodes into a
 * [SurfaceTexture], and every frame this thread draws the film sharp across the screen, makes a
 * soft copy of it (a quarter-size frame blurred by a dual Kawase filter, cheap even at 4K), and
 * then, for each pane of glass the home screen lays out, draws that soft copy inside the pane's
 * rounded shape: bent inward near the rim like a thick lens, with a hair of colour split at the
 * very edge, a little more saturated and lit than the film, darker for menus. The window above
 * draws the rims, gloss and text as before, so the panes become real glass with no other change.
 *
 * All GL work runs on its own thread; the main thread only hands over pane rectangles.
 */
internal class NeonGlassRenderer private constructor() {

    /** Where the player draws. Lives as long as the renderer, whether or not a screen is attached. */
    lateinit var input: Surface
        private set

    private val thread = com.lumera.app.os.OsLane("NeonGlass").apply { start() }
    private val handler = Handler(thread.looper)
    private val panes = AtomicReference(FloatArray(0))
    @Volatile private var videoAspect = 0f
    @Volatile private var released = false

    private lateinit var egl: EGLDisplay
    private lateinit var context: EGLContext
    private lateinit var config: EGLConfig
    private var pbuffer: EGLSurface = EGL14.EGL_NO_SURFACE
    private var window: EGLSurface = EGL14.EGL_NO_SURFACE
    private var outW = 0
    private var outH = 0
    private lateinit var texture: SurfaceTexture
    private var oesTex = 0
    private val texMatrix = FloatArray(16)
    private var newFrame = false
    private var dirty = true
    private var hasFrame = false
    private var drawnAt = 0L
    private var stillEvery = STILL_REDRAW_MS
    // A chip drawing in software redraws a still only when the hour's light on it has changed
    private var softChip = false
    private var checkedAt = 0L
    private val lastTide = FloatArray(DeepBlueTide.FLOATS)
    private val probeTide = FloatArray(DeepBlueTide.FLOATS)
    @Volatile private var drawnOnSurface = false

    /**
     * Whether a frame is on the present screen surface: a new glass (back from an app, the
     * screensaver) takes a few seconds on a slow chip to draw its first one, and what covers it
     * has to stay till then (round 29, m-zoom-once-b: Home over a black sea as the app zoomed away).
     */
    val onScreen: Boolean get() = drawnOnSurface
    private var lastPanes: FloatArray? = null

    private var progOes = 0
    /** The film into the quarter-size target as four taps (a 4x4 box of a 4K film), not one aliased tap. */
    private var progOes4 = 0
    private var progDown = 0
    private var progUp = 0
    private var progPane = 0
    private val fbo = IntArray(3)
    private val fboTex = IntArray(3)
    private val fboW = IntArray(3)
    private val fboH = IntArray(3)
    private val blurFbo = IntArray(2)
    private val blurTex = IntArray(2)
    // The light: the 1/16 film eased over time (two targets in turn), so the glass's light
    // drifts after the film rather than jumping on every cut
    private var progEase = 0
    private val easeFbo = IntArray(2)
    private val easeTex = IntArray(2)
    private var easeIdx = 0
    private var easeAt = 0L
    // Each pane's light, worked out once per frame (two texels a pane: side + brightness, colour)
    // rather than in every pixel of the pane
    private var progLight = 0
    private val lightFbo = IntArray(1)
    private val lightTex = IntArray(1)
    private lateinit var quad: FloatBuffer
    // Deep Blue through the day (OS): the film relit by FS_TIDE. It needs the raw film's own soft
    // light, so the raw film goes through its own small chain (1/4, 1/8, 1/16, 1/32) first
    private var progTide = 0
    // Plankton, snow, petals and the neon rim's glow, at half size every other frame (FS_MOTES)
    private var progMotes = 0
    private val motesFbo = IntArray(1)
    private val motesTex = IntArray(1)
    private var motesW = 1
    private var motesH = 1
    private var motesFrame = 0
    // This draw has a new film frame under it; else the motes are drawn again only when the
    // still is redrawn for its light ([motesDue]): a look changed on a still kept the motes of the
    // look before (the sakura petals stood white and huge over the holiday look as its "snow"),
    // and drawn on every glass move over a still they stalled the 4K emulator (62 ANRs)
    private var filmFresh = false
    private var motesDue = true
    private val rawFbo = IntArray(4)
    private val rawTex = IntArray(4)
    private val rawW = IntArray(4)
    private val rawH = IntArray(4)
    // Deep Blue in layers: its depth through the film, one texture (DeepBlueTide.streamDepth)
    private val depthTex = IntArray(1)
    private var depthAsked = false
    // (which asking the strips on their way belong to: a dropped depth or a glass let go makes
    // the ones still coming void; read by the reader's thread too)
    @Volatile private var depthGen = 0
    // (GL thread) when the last strip went to the GPU, so the strips keep apart
    private var lastStripAt = 0L
    // (GL thread) how many of the depth's rows have reached the GPU
    private var depthRows = 0
    // (GL thread) when this glass first drew, and when the depth came in (its layers fade in)
    private var firstDrawnAt = 0L
    private var depthInAt = 0L
    @Volatile private var tideWanted = false
    private val tideU = FloatArray(DeepBlueTide.FLOATS)
    private var tideOn = false
    private var tideAt = 0L
    private var expoBase = 0f
    private val tideStart = SystemClock.elapsedRealtime()
    // The relit film at less than the screen's size, when the chip can't keep 60 frames a second
    // with FS_TIDE on every 4K pixel ([tideLevel], learned from the frame times; see perf()):
    // drawn into its own target and stretched onto the screen, so the film stays smooth
    private var progCopy = 0
    private val sharpFbo = IntArray(1)
    private val sharpTex = IntArray(1)
    private var sharpW = 0
    private var sharpH = 0
    private var tideTestSeen = false

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (released) {
                ticking = false
                return
            }
            // While Home's own frames draw the glass ([drawNow], panes moving: once a vsync), this
            // callback's draw would be a second full relit pass in the same 16 ms; the film's new
            // frame goes in with Home's next one instead. Once the panes rest it draws again.
            if (SystemClock.elapsedRealtime() - askedDrawAt >= ASKED_SKIP_MS) {
                try {
                    tick()
                } catch (e: Throwable) {
                    // (the thread goes on after a fault on the box, see OsLane: so do its vsyncs)
                    ticking = false
                    handler.post(stillWake)
                    throw e
                }
            }
            // No screen to draw on (Home behind an app, the screen off) and no film frame waiting:
            // the vsync callbacks stop, rather than wake this thread 60 times a second for hours;
            // a new surface ([attach]) or a film frame starts them again ([wake])
            if (window == EGL14.EGL_NO_SURFACE && !newFrame) {
                ticking = false
                return
            }
            // Neon Tokyo OS: nothing new for half a second (no film frame, no change asked for):
            // the vsync callbacks rest too, rather than wake this thread 60 times a second for
            // nothing (the speed critic, round 5); a film frame or a change ([wake]) starts them
            // again, and a still's next redraw for its light comes by the clock, one wake each
            // (round 6: on a real chip that redraw, every 100 ms, kept the callbacks running)
            val now = SystemClock.elapsedRealtime()
            if (com.lumera.app.os.NeonOs.active && !newFrame && !dirty && now - activeAt > IDLE_MS) {
                ticking = false
                handler.removeCallbacks(stillWake)
                // (over a photo or a film nothing else draws the weather's last of it again: run 1088's
                // photo had none of its drops)
                val comes = if (GlassWeather.kind != 0 && hasFrame && !covered && rippleAt != 0L && drawnAt - rippleAt < GlassWeather.COMES_MS) rippleAt + GlassWeather.COMES_MS + 1L - now else -1L
                if (comes >= 0L && !(tideWanted && hasFrame && !covered)) handler.postDelayed(stillWake, comes + 1L)
                if (tideWanted && hasFrame && !covered) {
                    val since = now - maxOf(drawnAt, checkedAt)
                    handler.postDelayed(stillWake, (stillEvery - since + 1).coerceIn(1L, stillEvery + 1))
                }
                return
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    // (GL thread only) whether the vsync callbacks are running
    private var ticking = false

    /** On the GL thread: the vsync callbacks run again, if they had stopped. */
    private fun wake() {
        if (ticking || released) return
        ticking = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    // (GL thread) when something last asked for a draw (a film frame, a change, the panes): a
    // still's own redraw for its light doesn't count; and that redraw's wake, by the clock
    private var activeAt = 0L
    // (GL thread) when the film's last frame was taken
    private var filmAt = 0L
    private val stillWake = Runnable { wake() }

    /**
     * Neon Tokyo OS: Home's own picture stands over the glass whole (a full sheet: Settings, the
     * welcome, a game's options), so nothing drawn here shows: the film's frames are still taken
     * (the decoder never waits) but not drawn, until the sheet goes (the speed critic, round 6:
     * every 4K frame was relit under Settings for no one).
     */
    @Volatile private var covered = false

    fun setCovered(on: Boolean) {
        if (on == covered) return
        covered = on
        handler.post { dirty = true; wake() }
    }

    // Uniform and attribute places, asked of the driver once per program rather than ~60 times a
    // frame, and the program in use, so a quad needn't ask the driver which one that is
    private val uniforms = HashMap<Int, HashMap<String, Int>>()
    private val aPosOf = android.util.SparseIntArray()
    private var current = 0

    private fun loc(prog: Int, name: String): Int =
        uniforms.getOrPut(prog) { HashMap() }.getOrPut(name) { GLES20.glGetUniformLocation(prog, name) }

    private fun use(prog: Int) {
        GLES20.glUseProgram(prog)
        current = prog
    }

    private fun setup(): Boolean {
        egl = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (!EGL14.eglInitialize(egl, version, 0, version, 1)) return false
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        if (!EGL14.eglChooseConfig(egl, attribs, 0, configs, 0, 1, count, 0) || count[0] == 0) return false
        config = configs[0]!!
        context = EGL14.eglCreateContext(egl, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        if (context == EGL14.EGL_NO_CONTEXT) return false
        pbuffer = EGL14.eglCreatePbufferSurface(egl, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        if (!EGL14.eglMakeCurrent(egl, pbuffer, pbuffer, context)) return false
        // A chip drawn in software (the emulator's) redraws a still frame every two seconds, not ten
        // times a second: the CI stalled Home ("isn't responding") twice as often at ten, and the wake intro never ended
        val chip = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
        softChip = chip.contains("SwiftShader", true) || chip.contains("llvmpipe", true) || chip.contains("Emulator", true)
        stillEvery = if (softChip) 2_000L else STILL_REDRAW_MS
        Log.i(TAG, "drawn by $chip (a still redrawn ${if (softChip) "when its light changes" else "every $stillEvery ms"})")

        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        oesTex = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        texture = SurfaceTexture(oesTex)
        texture.setOnFrameAvailableListener({ framesIn++; newFrame = true; wake() }, handler)
        input = Surface(texture)

        progOes = program(VS_FILM, FS_OES) ?: return false
        // (the plain one stands in if this one won't build)
        progOes4 = program(VS_FILM, FS_OES4) ?: 0
        progDown = program(VS, FS_DOWN) ?: return false
        progUp = program(VS, FS_UP) ?: return false
        progPane = program(VS, FS_PANE) ?: return false
        progEase = program(VS, FS_EASE) ?: return false
        progLight = program(VS, FS_LIGHT) ?: return false
        quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        wake()
        return true
    }

    /** How many frames have reached the film's surface ([paint] waits for its own). */
    @Volatile private var framesIn = 0

    /** Which photo of one's own its surface holds ([HomePlane]); null as soon as a film has it. */
    @Volatile var painting: String? = null

    /**
     * Puts [bitmap] on the film's own surface as its one frame, relit and under the panes as the
     * film would be: a film the box's decoder can't play shows its painting this way. False while
     * the player still holds the surface (or it can't be drawn on).
     */
    fun paint(bitmap: android.graphics.Bitmap, /** Cut to this shape round its middle, as Home draws it; 0 leaves it whole. */ across: Float = 0f): Boolean = runCatching {
        var w = bitmap.width
        var h = bitmap.height
        if (across > 0f) { if (w > h * across) w = (h * across).toInt() else h = (w / across).toInt() }
        val from = android.graphics.Rect((bitmap.width - w) / 2, (bitmap.height - h) / 2, (bitmap.width + w) / 2, (bitmap.height + h) / 2)
        // (never more than the panel has)
        val k = if (across > 0f) minOf(1f, 3840f / w) else 1f
        val to = android.graphics.Rect(0, 0, (w * k).toInt(), (h * k).toInt())
        texture.setDefaultBufferSize(to.width(), to.height())
        // (a surface of its own on the same texture, let go of at once: painted through [input], the
        // canvas would stay its producer and the next film could not have it)
        val before = framesIn
        val mine = Surface(texture)
        try {
            val canvas = mine.lockHardwareCanvas()
            try {
                canvas.drawBitmap(bitmap, from, to, if (k < 1f) android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG) else null)
            } finally {
                mine.unlockCanvasAndPost(canvas)
            }
        } finally {
            mine.release()
        }
        // (a surface the player still holds takes the canvas and shows nothing, without a word)
        var waited = 0
        // (a chip drawn in software hears of it only when its frame is through, seconds later)
        val most = if (softChip) PAINT_WAIT_MS * 6 else PAINT_WAIT_MS
        while (framesIn == before && waited < most) { Thread.sleep(20); waited += 20 }
        (framesIn != before).also { if (!it) Log.i(TAG, "the picture painted did not come in $waited ms") }
    }.getOrElse {
        Log.w(TAG, "can't paint the film's surface yet: ${it.message}")
        false
    }

    /** The screen to draw on, from the SurfaceView under the window; null when it goes. */
    fun attach(surface: Surface?, width: Int, height: Int) {
        val done = CountDownLatch(1)
        handler.post {
            if (window != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(egl, pbuffer, pbuffer, context)
                EGL14.eglDestroySurface(egl, window)
                window = EGL14.EGL_NO_SURFACE
            }
            drawnOnSurface = false
            // Home behind an app: the screen-sized targets (some 15 to 35 MB at 4K on a Mali chip)
            // go only once Home has stayed away a while, or at once when the box runs low; a quick
            // trip to an app and back finds them still there (made again, Home's return took
            // 147 -> 264 ms on the CI)
            handler.removeCallbacks(dropLater)
            if (surface == null && !released) handler.postDelayed(dropLater, DROP_AFTER_MS)
            if (surface != null && surface.isValid && !released) {
                window = EGL14.eglCreateWindowSurface(egl, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
                if (window == EGL14.EGL_NO_SURFACE) Log.w(TAG, "can't draw on the screen surface")
                val kept = outW == width && outH == height && fbo[0] != 0
                outW = width
                outH = height
                perfN = 0
                perfAt = 0L
                if (!kept) makeTargets()
                dirty = true
                drawnOnSurface = false
                wake()
            }
            Log.i(TAG, if (surface != null) "surface ${width}x$height" else "surface gone")
            done.countDown()
        }
        // A surface going: the SurfaceView's callback must not return before the GL thread has
        // let go of it. A new one needs no wait (the GL thread takes it up in order), so Home's
        // first frame and its return don't wait for the targets to be made.
        if (surface == null) done.await(500, TimeUnit.MILLISECONDS)
    }

    /** Home stayed away [DROP_AFTER_MS] (or the box ran low): the screen-sized targets go. */
    private val dropLater = Runnable { if (window == EGL14.EGL_NO_SURFACE && !released) dropTargets() }

    // (registered while this renderer lives, so a renderer let go isn't kept by the list)
    private val onLow: () -> Unit = { handler.post(dropLow) }

    /**
     * The box ran low with Home away: the screen-sized targets go, and the sea's depth texture
     * too (29.5 MB; read again as Home comes back, the film shown without depth for that moment:
     * the speed critic, round 4, found it kept for good).
     */
    private val dropLow = Runnable {
        if (window != EGL14.EGL_NO_SURFACE || released) return@Runnable
        dropTargets()
        if (depthTex[0] != 0 || depthAsked) {
            depthGen++
            if (depthTex[0] != 0) GLES20.glDeleteTextures(1, depthTex, 0)
            depthTex[0] = 0
            depthRows = 0
            depthAsked = false
            Log.i(TAG, "tide depth freed while Home is away (memory low)")
        }
    }

    init {
        com.lumera.app.os.OsMemory.onLow(onLow)
    }

    @Volatile private var leanX = 0f
    @Volatile private var leanY = 0f
    @Volatile private var leanScale = 1f

    @Volatile private var paneFade = 1f

    /** All the panes at [f] of their strength (Home's quiet fades the glass away with the rows). */
    fun setFade(f: Float) {
        val v = f.coerceIn(0f, 1f)
        if (v == paneFade) return
        paneFade = v
        handler.post { dirty = true; wake() }
    }

    @Volatile private var rippleX = 0f
    @Volatile private var rippleY = 0f
    @Volatile private var rippleAt = 0L
    // The way the focus last went, and how much weather the pane it left had on it
    @Volatile private var wayX = 1f
    @Volatile private var wayY = 0f
    @Volatile private var wetLeft = 0f
    @Volatile private var rippleWide = 0f
    @Volatile private var leftWide = 0f
    @Volatile private var leftX = -1f
    @Volatile private var leftY = -1f

    /** Whether a pane [w] wide is the tile of [wide] that took the focus (it grows a little there). */
    private fun sameWide(w: Float, wide: Float) = wide > 0f && w / wide in 0.9f..1.25f

    /**
     * Deep Blue answers the focus: a ring spreads through the water from (x, y) px, where a tile
     * has just taken the focus, bending the film as it passes and catching the light on its crest.
     */
    fun ripple(x: Float, y: Float, wide: Float = 0f) {
        val now = SystemClock.elapsedRealtime()
        val dx = x - rippleX; val dy = y - rippleY
        val far = kotlin.math.hypot(dx, dy)
        // (what had come on the pane left behind goes off from where it had got to)
        if (far > 1f) { wayX = dx / far; wayY = dy / far; leftX = rippleX; leftY = rippleY; leftWide = rippleWide; wetLeft = if (rippleAt == 0L) 0f else GlassWeather.grown(now - rippleAt) }
        rippleX = x; rippleY = y; rippleWide = wide; rippleAt = now
        handler.post { dirty = true; wake() }
    }

    // New Year's Eve over Deep Blue: three fireworks at most in the air, a new one every few
    // seconds (a salvo at midnight); x, y, start (elapsed ms), colour + seed, and the uniform form
    private val bursts = DoubleArray(12)
    private val burstU = FloatArray(12)
    private var nextBurst = 0L
    private val burstRandom = java.util.Random()

    private fun fireworks() {
        val strength = tideU[DeepBlueTide.COLOURS * 3 + DeepBlueTide.BURSTS]
        // A still drawn in software (the emulator's) is redrawn only when its light changes, so a
        // burst in the air at that moment was luck: there the stills' own three bursts stand, caught
        // young as tide.py's STILL_BURSTS are (round 40: the New Year shot had no fireworks at all)
        if (softChip) {
            for (i in 0 until 3) {
                val b = STILL_BURSTS[i]
                burstU[i * 4] = b[0]; burstU[i * 4 + 1] = b[1]
                burstU[i * 4 + 2] = if (strength > 0.05f) b[2] else 0f
                burstU[i * 4 + 3] = b[3]
            }
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (strength > 0.05f && now >= nextBurst) {
            // the slot of the oldest
            var slot = 0
            for (i in 1 until 3) if (bursts[i * 4 + 2] < bursts[slot * 4 + 2]) slot = i
            val r = burstRandom
            // high in the middle of the sky, or a little to the right, so a full ring (0.15 of the
            // height) stays clear of Home's clock, its buttons and the tiles below (round 18: bursts
            // low on the right sat on the Neon Tokyo tile), and never runs off the top
            if (r.nextInt(10) < 6) {
                bursts[slot * 4] = 0.40 + 0.20 * r.nextDouble()
                bursts[slot * 4 + 1] = 0.22 + 0.08 * r.nextDouble()
            } else {
                bursts[slot * 4] = 0.62 + 0.10 * r.nextDouble()
                bursts[slot * 4 + 1] = 0.26 + 0.06 * r.nextDouble()
            }
            bursts[slot * 4 + 2] = now.toDouble()
            bursts[slot * 4 + 3] = r.nextInt(4) + r.nextDouble() * 0.99
            nextBurst = now + if (DeepBlueTide.midnight()) 380L + r.nextInt(420) else 1300L + r.nextInt(2600)
        }
        for (i in 0 until 3) {
            val start = bursts[i * 4 + 2]
            val age = if (start > 0.0 && strength > 0.05f) ((now - start) / 1000.0).toFloat() else 0f
            burstU[i * 4] = bursts[i * 4].toFloat()
            burstU[i * 4 + 1] = bursts[i * 4 + 1].toFloat()
            burstU[i * 4 + 2] = if (age < 3.2f) age else 0f
            burstU[i * 4 + 3] = bursts[i * 4 + 3].toFloat()
        }
    }

    /** The film shifted by (x, y) px and enlarged round the middle, as the home screen leans. */
    fun setLean(x: Float, y: Float, scale: Float) {
        if (x == leanX && y == leanY && scale == leanScale) return
        leanX = x; leanY = y; leanScale = scale
        handler.post { dirty = true; wake() }
    }

    /**
     * Deep Blue's light, built just after the glass is up (on this thread, so the home screen
     * never waits for its two big shaders). Not having it only means Deep Blue keeps its own light.
     */
    private fun prepareTide() {
        progMotes = program(VS_FILM, FS_MOTES) ?: 0
        progTide = if (progMotes != 0) program(VS_FILM, FS_TIDE) ?: 0 else 0
        if (progTide == 0) Log.w(TAG, "tide shaders failed, Deep Blue keeps its own light")
        else Log.i(TAG, "tide shaders ready")
        if (progTide != 0) progCopy = program(VS, FS_COPY) ?: 0
        dirty = true
        wake()
    }

    /** Deep Blue's light follows the clock and the year (only for its own film, in the OS). */
    fun setTide(on: Boolean) {
        if (on == tideWanted) return
        tideWanted = on
        handler.post { tideAt = 0L; dirty = true; wake() }
    }

    /** The light on a photo of one's own has moved ([NeonGlass.evening]): it is drawn again, once. */
    fun relit() { handler.post { dirty = true; wake() } }

    fun setVideoAspect(aspect: Float) {
        videoAspect = aspect
        handler.post { dirty = true; wake() }
    }

    /**
     * Panes as [x, y, w, h, radius, kind, clipL, clipT, clipR, clipB, lift, tl.x, tl.y, tr.x, tr.y,
     * bl.x, bl.y, br.x, br.y, width, height, trailFrom, trailTo] per pane: the box round it, its
     * corners on the screen (in surface pixels), its own unscaled size, and where its row's trailing
     * fade runs (trailTo <= trailFrom: none).
     */
    fun setPanes(data: FloatArray) {
        panes.set(data)
    }

    private val drawTick = Runnable {
        if (released) return@Runnable
        val before = drawnAt
        tick()
        if (drawnAt != before) askedDrawAt = drawnAt
    }

    // (GL thread) when [drawNow] last drew a frame (elapsedRealtime)
    private var askedDrawAt = 0L

    /** Draws the glass now if the panes moved, rather than at the GL thread's next vsync. */
    fun drawNow() {
        if (panes.get() === lastPanes) return
        handler.removeCallbacks(drawTick)
        handler.post(drawTick)
    }

    fun release() {
        released = true
        depthGen++
        com.lumera.app.os.OsMemory.forget(onLow)
        handler.post {
            handler.removeCallbacks(stillWake)
            handler.removeCallbacks(depthNudge)
            runCatching {
                EGL14.eglMakeCurrent(egl, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(egl, window)
                EGL14.eglDestroySurface(egl, pbuffer)
                EGL14.eglDestroyContext(egl, context)
                EGL14.eglTerminate(egl)
                input.release()
                texture.release()
            }
            thread.quitSafely()
        }
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        if (newFrame || dirty) activeAt = now
        if (newFrame) {
            newFrame = false
            // Always latch, screen or not, so the decoder never waits on us
            runCatching { texture.updateTexImage(); texture.getTransformMatrix(texMatrix) }
            filmAt = now
            hasFrame = true
            filmFresh = true
            dirty = true
        } else if (tideWanted && hasFrame && (DeepBlueTide.passing && !softChip && now - drawnAt > 30L || now - drawnAt > stillEvery && now - checkedAt > stillEvery)) {
            // A frame that stays (a film's painting standing in for it, a film held) is drawn again
            // now and then, so the hour's light, a look tried and the drifting motes still change
            // on it (round 29: the eleven looks of the tide shots came out as one); in software
            // only when the light has changed (redrawn on a timer, the CI's Home stalled and the
            // wake's sign drew 8 frames in 27 s)
            checkedAt = now
            if (!softChip || tideMoved()) { dirty = true; motesDue = true }
        }
        // The focus's ring in the water over a film that stands still (held, its painting): drawn
        // every vsync while it spreads, not only at the still's 10 redraws a second, which made
        // it step (the speed critic, round 7); over a playing film its frames carry it
        if (com.lumera.app.os.NeonOs.active && !softChip && tideOn && rippleAt != 0L && now - rippleAt < (RIPPLE_SECONDS * 1000f).toLong() && now - filmAt > 40L) {
            dirty = true
            activeAt = now
        }
        // ...and so is the weather while it comes on the pane in focus (ten times a second is enough
        // for drops that take seconds)
        if (com.lumera.app.os.NeonOs.active && !softChip && GlassWeather.kind != 0 && hasFrame && rippleAt != 0L && now - rippleAt < GlassWeather.COMES_MS && now - drawnAt > 90L) {
            dirty = true
            activeAt = now
        }
        // (and once when all of it has come, for a still nothing else draws again)
        if (com.lumera.app.os.NeonOs.active && GlassWeather.kind != 0 && hasFrame && rippleAt != 0L && now - rippleAt > GlassWeather.COMES_MS && drawnAt - rippleAt < GlassWeather.COMES_MS) dirty = true
        // ...and so is another city's light on its way over it (a city's widget pressed)
        if (com.lumera.app.os.NeonOs.active && !softChip && tideWanted && hasFrame && now - filmAt > 40L && DeepBlueTide.onItsWay()) {
            dirty = true
            activeAt = now
        }
        // ...and so are the depth's layers while they fade in
        if (com.lumera.app.os.NeonOs.active && !softChip && tideOn && depthInAt != 0L && now - depthInAt < DEPTH_FADE_MS + 40L && now - filmAt > 40L) {
            dirty = true
            activeAt = now
        }
        val p = panes.get()
        if (p !== lastPanes) {
            lastPanes = p
            dirty = true
            activeAt = now
        }
        // (under a full sheet nothing here shows: the frame was taken, it isn't drawn)
        if (covered) { dirty = false; return }
        if (!dirty || window == EGL14.EGL_NO_SURFACE || outW == 0) return
        dirty = false
        drawnAt = now
        EGL14.eglMakeCurrent(egl, window, window, context)
        draw(p)
        filmFresh = false
        EGL14.eglSwapBuffers(egl, window)
        perf(SystemClock.elapsedRealtime() - now)
        // (for the CI, on its software chip: how many panes the glass last drew and how long a
        // frame took, at most every 2 s; run 50471662946's Games tab showed panes from a frame
        // half way through the tab's change, long after it)
        if (softChip && now - drewToldAt > 2_000L) {
            drewToldAt = now
            Log.d("NeonGlassDraw", "drew ${p.size / PANE_FLOATS} panes in ${SystemClock.elapsedRealtime() - now} ms")
        }
    }
    private var drewToldAt = 0L

    // How long the glass takes a frame on the box (draw + swap, which waits when the GPU is behind),
    // told every 10 s while it draws, for the day-1 measurements (log NeonGlassPerf): above ~14 ms
    // the film behind Home can't keep 60 frames a second at 4K
    private val perfMs = IntArray(600)
    private var perfN = 0
    private var perfRelit = 0
    private var perfAt = 0L

    private fun perf(ms: Long) {
        if (softChip) return
        if (perfN < perfMs.size) {
            perfMs[perfN++] = ms.toInt()
            if (tideOn) perfRelit++
        }
        val now = SystemClock.elapsedRealtime()
        if (perfAt == 0L) perfAt = now
        if (now - perfAt < 10_000L || perfN == 0) return
        val sorted = perfMs.copyOf(perfN).also { it.sort() }
        val over = sorted.count { it > 16 }
        val p95 = sorted[perfN * 95 / 100]
        Log.i("NeonGlassPerf", "${perfN} frames in ${now - perfAt} ms at ${outW}x$outH: p50 ${sorted[perfN / 2]} p95 $p95 max ${sorted[perfN - 1]} ms, $over over 16 ms (relit $tideOn at ${TIDE_SCALES[tideLevel]})")
        // The film playing relit (10+ frames a second, nearly all of them relit) and a frame in 20
        // late: the relight is what the chip can't keep up with at this size; one step smaller.
        // Not in the first minutes after boot (the module compiles the app then, the box is warm
        // with start-up work), and a step back up after a long calm (a heat blip or a busy minute
        // locked the film small for days before), waiting twice as long each time that failed
        val relitPlaying = progCopy != 0 && perfN >= 100 && perfRelit * 10 >= perfN * 8
        if (relitPlaying && p95 >= TIDE_LATE_MS && tideLevel < TIDE_SCALES.lastIndex && now >= TIDE_SETTLE_MS) {
            // (a size that has held half an hour didn't fail: the next blip waits ten minutes again)
            tideUpWait = if (tideUpFrom == tideLevel + 1 && tideHeld < TIDE_HELD) (tideUpWait * 2).coerceAtMost(TIDE_UP_WAIT_MAX) else TIDE_UP_WAIT
            tideUpFrom = -1
            tideLevel++
            tideCalm = 0
            Log.i("NeonGlassPerf", "relit film now drawn at ${TIDE_SCALES[tideLevel]} of the screen to keep up")
        } else if (relitPlaying && tideLevel > 0 && p95 <= TIDE_CALM_MS) {
            if (++tideCalm >= tideUpWait) {
                tideCalm = 0
                tideHeld = 0
                tideUpFrom = tideLevel
                tideLevel--
                Log.i("NeonGlassPerf", "relit film back at ${TIDE_SCALES[tideLevel]} of the screen (frames have had room for ${tideUpWait * 10 / 60} min)")
            }
        } else if (relitPlaying) {
            tideCalm = 0
        }
        if (relitPlaying) tideHeld++
        perfN = 0
        perfRelit = 0
        perfAt = now
    }

    /** Frees every screen-sized target; [makeTargets] makes them again (ids zeroed: GL may reuse a freed name). */
    private fun dropTargets() {
        if (outW == 0) return
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        fun drop(fbs: IntArray, texs: IntArray) {
            GLES20.glDeleteFramebuffers(fbs.size, fbs, 0)
            GLES20.glDeleteTextures(texs.size, texs, 0)
            fbs.fill(0)
            texs.fill(0)
        }
        if (sharpW != 0) drop(sharpFbo, sharpTex)
        sharpW = 0
        sharpH = 0
        drop(fbo, fboTex)
        drop(blurFbo, blurTex)
        drop(easeFbo, easeTex)
        drop(lightFbo, lightTex)
        drop(rawFbo, rawTex)
        drop(motesFbo, motesTex)
        outW = 0
        outH = 0
        Log.i(TAG, "screen targets freed while Home is away")
    }

    private fun makeTargets() {
        if (sharpW != 0) {
            GLES20.glDeleteFramebuffers(1, sharpFbo, 0)
            GLES20.glDeleteTextures(1, sharpTex, 0)
            sharpW = 0
            sharpH = 0
        }
        GLES20.glDeleteFramebuffers(3, fbo, 0)
        GLES20.glDeleteTextures(3, fboTex, 0)
        GLES20.glDeleteFramebuffers(2, blurFbo, 0)
        GLES20.glDeleteTextures(2, blurTex, 0)
        for (i in 0..2) {
            fboW[i] = maxOf(1, outW shr (2 + i))
            fboH[i] = maxOf(1, outH shr (2 + i))
        }
        GLES20.glGenFramebuffers(3, fbo, 0)
        GLES20.glGenTextures(3, fboTex, 0)
        for (i in 0..2) target(fbo[i], fboTex[i], fboW[i], fboH[i])
        // Up-sample targets: 1/8 and 1/4 size
        GLES20.glGenFramebuffers(2, blurFbo, 0)
        GLES20.glGenTextures(2, blurTex, 0)
        target(blurFbo[0], blurTex[0], fboW[1], fboH[1])
        target(blurFbo[1], blurTex[1], fboW[0], fboH[0])
        GLES20.glDeleteFramebuffers(2, easeFbo, 0)
        GLES20.glDeleteTextures(2, easeTex, 0)
        GLES20.glGenFramebuffers(2, easeFbo, 0)
        GLES20.glGenTextures(2, easeTex, 0)
        for (i in 0..1) target(easeFbo[i], easeTex[i], fboW[2], fboH[2])
        easeAt = 0L
        GLES20.glDeleteFramebuffers(1, lightFbo, 0)
        GLES20.glDeleteTextures(1, lightTex, 0)
        GLES20.glGenFramebuffers(1, lightFbo, 0)
        GLES20.glGenTextures(1, lightTex, 0)
        target(lightFbo[0], lightTex[0], MAX_LIT * 2, 1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lightTex[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glDeleteFramebuffers(4, rawFbo, 0)
        GLES20.glDeleteTextures(4, rawTex, 0)
        GLES20.glGenFramebuffers(4, rawFbo, 0)
        GLES20.glGenTextures(4, rawTex, 0)
        for (i in 0..3) {
            rawW[i] = maxOf(1, outW shr (2 + i))
            rawH[i] = maxOf(1, outH shr (2 + i))
            target(rawFbo[i], rawTex[i], rawW[i], rawH[i])
        }
        GLES20.glDeleteFramebuffers(1, motesFbo, 0)
        GLES20.glDeleteTextures(1, motesTex, 0)
        GLES20.glGenFramebuffers(1, motesFbo, 0)
        GLES20.glGenTextures(1, motesTex, 0)
        motesW = maxOf(1, outW / 2)
        motesH = maxOf(1, outH / 2)
        target(motesFbo[0], motesTex[0], motesW, motesH)
        motesFrame = 0
        motesDue = true
    }

    private fun target(fb: Int, tex: Int, w: Int, h: Int) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fb)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
    }

    /** The film's rectangle on the screen, in 0..1, centred as the SurfaceView path places it. */
    private fun frameRect(): FloatArray {
        val a = videoAspect
        var l = 0f
        var t = 0f
        if (a > 0f) {
            val (fw, fh) = com.lumera.app.dream.videoFrame(outW, outH, a)
            l = (outW - fw) / 2f / outW
            t = (outH - fh) / 2f / outH
        }
        // The lean: enlarged round the middle, then shifted, as the window's backdrop layer does
        val s = leanScale
        val dx = leanX / outW
        val dy = leanY / outH
        fun x(v: Float) = 0.5f + (v - 0.5f) * s + dx
        fun y(v: Float) = 0.5f + (v - 0.5f) * s + dy
        return floatArrayOf(x(l), y(t), x(1f - l), y(1f - t))
    }

    private fun draw(p: FloatArray) {
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        if (!hasFrame) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, outW, outH)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            return
        }
        val r = frameRect()
        tideOn = tide()
        // (for the CI: the first frame on a new surface, and in whose light)
        if (!drawnOnSurface) {
            drawnOnSurface = true
            if (firstDrawnAt == 0L) firstDrawnAt = SystemClock.elapsedRealtime()
            Log.i(TAG, "first frame on the surface (relit $tideOn)")
            if (com.lumera.app.os.NeonOs.active && !depthAsked) {
                handler.removeCallbacks(depthNudge)
                handler.postDelayed(depthNudge, if (bootDepthAsked) DEPTH_NUDGE_MS else DEPTH_AFTER_MS)
            }
        }
        if (tideOn) {
            // 0. The raw film's own light: 1/4 -> 1/8 -> 1/16 -> 1/32, what FS_TIDE reads
            film(rawFbo[0], rawW[0], rawH[0], r, progOes)
            for (i in 0..2) pass(progDown, rawTex[i], rawW[i], rawH[i], rawFbo[i + 1], rawW[i + 1], rawH[i + 1])
            // The motes move slowly: half size, every other frame, is plenty
            if (motesDue || (filmFresh && motesFrame++ % 2 == 0)) {
                motesDue = false
                film(motesFbo[0], motesW, motesH, r, progMotes)
            }
        }
        // 1. The film into the quarter-size target, then the blur chain: 1/4 -> 1/8 -> 1/16 -> 1/8 -> 1/4
        // (only for glass that shows: with no panes, or all faded away in the quiet Home, the
        // film alone is drawn; the light eases on from where it was when the glass comes back)
        val glassShows = p.isNotEmpty() && paneFade > 0.001f
        if (glassShows) {
            // (the quarter-size film is what liquid glass's face and rim show: taken as a box of
            // the film, so a sharp film's detail doesn't alias into streaks, 2026-12-25)
            film(fbo[0], fboW[0], fboH[0], r, when { tideOn -> progTide; progOes4 != 0 -> progOes4; else -> progOes })
            pass(progDown, fboTex[0], fboW[0], fboH[0], fbo[1], fboW[1], fboH[1])
            pass(progDown, fboTex[1], fboW[1], fboH[1], fbo[2], fboW[2], fboH[2])
            pass(progUp, fboTex[2], fboW[2], fboH[2], blurFbo[0], fboW[1], fboH[1])
            pass(progUp, blurTex[0], fboW[1], fboH[1], blurFbo[1], fboW[0], fboH[0])
            ease()
            lights(p)
        } else {
            easeAt = 0L
        }
        // 2. The film sharp on the screen (relit at a smaller size and stretched, if the chip
        // couldn't keep up with it at the screen's own)
        if (tideOn && !tideTestSeen) {
            // (the CI's health pass draws it smaller on purpose, to see the stretched film is whole)
            com.lumera.app.os.OsHealth.tideScaleTest?.let { want ->
                tideTestSeen = true
                tideLevel = TIDE_SCALES.indexOfFirst { it <= want }.takeIf { it >= 0 } ?: TIDE_SCALES.lastIndex
                Log.i("NeonGlassPerf", "relit film at ${TIDE_SCALES[tideLevel]} of the screen (asked by the test)")
            }
        }
        val scale = TIDE_SCALES[tideLevel]
        if (tideOn && scale < 1f && progCopy != 0) {
            val w = maxOf(1, (outW * scale).toInt())
            val h = maxOf(1, (outH * scale).toInt())
            if (w != sharpW || h != sharpH) {
                if (sharpW != 0) {
                    GLES20.glDeleteFramebuffers(1, sharpFbo, 0)
                    GLES20.glDeleteTextures(1, sharpTex, 0)
                }
                GLES20.glGenFramebuffers(1, sharpFbo, 0)
                GLES20.glGenTextures(1, sharpTex, 0)
                target(sharpFbo[0], sharpTex[0], w, h)
                sharpW = w
                sharpH = h
            }
            film(sharpFbo[0], sharpW, sharpH, r)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, outW, outH)
            // (cleared first: a tiled chip then needn't read the last frame back in)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glDisable(GLES20.GL_BLEND)
            use(progCopy)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sharpTex[0])
            GLES20.glUniform1i(loc(progCopy, "uTex"), 0)
            ndc(0f, 0f, 1f, 1f)
        } else {
            film(0, outW, outH, r)
        }
        // 3. Each pane of glass
        if (!glassShows) return
        use(progPane)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, blurTex[1])
        GLES20.glUniform1i(loc(progPane, "uBlur"), 0)
        // The quarter-size film before the blur: liquid glass's face (softened a little in the
        // shader) and the real detail its rim bends
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTex[0])
        GLES20.glUniform1i(loc(progPane, "uSharp"), 1)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform2f(loc(progPane, "uOut"), outW.toFloat(), outH.toFloat())
        // The very soft 1/16 film: where the light around each pane comes from
        GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, easeTex[easeIdx])
        GLES20.glUniform1i(loc(progPane, "uWide"), 3)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE4)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lightTex[0])
        GLES20.glUniform1i(loc(progPane, "uLight"), 4)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        val uRect = loc(progPane, "uRect")
        val uShape = loc(progPane, "uShape")
        val uPass = loc(progPane, "uPass")
        val uLift = loc(progPane, "uLift")
        val uTrail = loc(progPane, "uTrail")
        val uSlot = loc(progPane, "uSlot")
        val uInv = loc(progPane, "uInv")
        val uLocal = loc(progPane, "uLocal")
        val uFade = loc(progPane, "uFade")
        val uWet = loc(progPane, "uWet")
        val wetKind = if (com.lumera.app.os.NeonOs.active) GlassWeather.kind else 0
        val wetNow = SystemClock.elapsedRealtime() - rippleAt
        GLES20.glUniform2f(loc(progPane, "uWay"), wayX, wayY)
        // Neon Tokyo OS: glass that runs on past Home's margins (a row's next card, a theme card
        // scrolled past) melts into the screen's edge, as the card's own words do, never a crisp
        // rim cut by the frame (round 26); all that stands inside the margins is untouched
        GLES20.glUniform1f(loc(progPane, "uEdge"), if (com.lumera.app.os.NeonOs.active) outW * 0.05f else 0f)
        // Every shadow first, then every pane, so no shadow falls across a neighbour's glass
        for (pass in 0..1) {
            GLES20.glUniform1f(uPass, pass.toFloat())
            var i = 0
            var slot = 0
            while (i + PANE_FLOATS <= p.size) {
                val x = p[i]; val y = p[i + 1]; val w = p[i + 2]; val h = p[i + 3]
                var cl = p[i + 6].coerceAtLeast(0f); var ct = p[i + 7].coerceAtLeast(0f)
                var cr = p[i + 8].coerceAtMost(outW.toFloat()); var cb = p[i + 9].coerceAtMost(outH.toFloat())
                // The shadow reaches past the pane, on each side the pane itself is not cut off
                val lift = p[i + 10]
                val m = if (pass == 0) (minOf(w, h) * 0.16f).coerceIn(6f, 46f) * (if (p[i + 5] > 1.5f) 1.5f else 1f) * 3.2f * (1f + lift) else 2f
                // (a focused pane grows past its row's clip, and its shadow must not end in a hard line)
                if (pass == 0) {
                    cl = maxOf(0f, minOf(cl, x) - m)
                    ct = maxOf(0f, minOf(ct, y) - m)
                    cr = minOf(outW.toFloat(), maxOf(cr, x + w) + m)
                    cb = minOf(outH.toFloat(), maxOf(cb, y + h) + m)
                }
                if (w > 1f && h > 1f && cr > cl && cb > ct && p[i + 23] > 0.004f) {
                    // Scissor in GL's bottom-up pixels
                    GLES20.glScissor(cl.toInt(), (outH - cb).toInt(), (cr - cl).toInt() + 1, (cb - ct).toInt() + 1)
                    GLES20.glUniform4f(uRect, x, y, w, h)
                    GLES20.glUniform2f(uShape, p[i + 4], p[i + 5])
                    GLES20.glUniform1f(uLift, lift)
                    // (the weather lies on liquid glass in focus alone: it comes while the focus
                    // rests there, and the next press wipes it off the way it went)
                    if (wetKind == 0 || lift < 0.02f || p[i + 5] > 0.5f) GLES20.glUniform4f(uWet, 0f, 0f, 0f, 0f)
                    // (rain only on the very tile that took the focus, never on a card that came to stand there)
                    else if (wetKind == 1 && !(if (rippleX in x..(x + w) && rippleY in y..(y + h)) sameWide(w, rippleWide) else sameWide(w, leftWide))) GLES20.glUniform4f(uWet, 0f, 0f, 0f, 0f)
                    else if (rippleX in x..(x + w) && rippleY in y..(y + h)) GLES20.glUniform4f(uWet, wetKind.toFloat(), GlassWeather.grown(wetNow), if (lift < 0.5f) 1f - lift * 2f else 0f, ((rippleX + rippleY * 3f) % 89f).toInt().toFloat())
                    else if (leftX in x..(x + w) && leftY in y..(y + h)) GLES20.glUniform4f(uWet, wetKind.toFloat(), wetLeft, (1f - lift).coerceIn(0.001f, 1f), ((leftX + leftY * 3f) % 89f).toInt().toFloat())
                    else GLES20.glUniform4f(uWet, 0f, 0f, 0f, 0f)
                    // (a pane fading by itself, as its words do: a widget out of sight, a tile stepped back)
                    GLES20.glUniform1f(uFade, paneFade * p[i + 23])
                    // (a row's cards still to come melt with their words: round 40 saw a card's
                    // glass still at 40 % by the screen's edge where its words had gone)
                    GLES20.glUniform2f(uTrail, p[i + 21], p[i + 22])
                    GLES20.glUniform1f(uSlot, if (slot < MAX_LIT) slot.toFloat() else -1f)
                    val cw = p[i + 19]; val ch = p[i + 20]
                    val s = (kotlin.math.hypot(p[i + 13] - p[i + 11], p[i + 14] - p[i + 12]) / cw).coerceAtLeast(0.01f)
                    GLES20.glUniformMatrix3fv(uInv, 1, false, screenToPane(p, i, cw, ch), 0)
                    GLES20.glUniform3f(uLocal, cw, ch, s)
                    rect(x - m, y - m, x + w + m, y + h + m)
                }
                i += PANE_FLOATS
                slot++
            }
        }
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    /** The light target follows the 1/16 film with a time constant of about half a second. */
    private fun ease() {
        val now = System.nanoTime()
        val rate = if (easeAt == 0L) 1f else {
            val dt = ((now - easeAt) / 1e9f).coerceIn(0f, 0.25f)
            1f - kotlin.math.exp(-dt / EASE_SECONDS)
        }
        easeAt = now
        val next = 1 - easeIdx
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, easeFbo[next])
        GLES20.glViewport(0, 0, fboW[2], fboH[2])
        use(progEase)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, easeTex[easeIdx])
        GLES20.glUniform1i(loc(progEase, "uPrev"), 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTex[2])
        GLES20.glUniform1i(loc(progEase, "uNow"), 1)
        GLES20.glUniform1f(loc(progEase, "uRate"), rate)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        ndc(0f, 0f, 1f, 1f)
        easeIdx = next
    }

    /** The light round each of the first [MAX_LIT] panes, from the eased film, into [lightTex]. */
    private fun lights(p: FloatArray) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, lightFbo[0])
        use(progLight)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, easeTex[easeIdx])
        GLES20.glUniform1i(loc(progLight, "uWide"), 0)
        GLES20.glUniform2f(loc(progLight, "uOut"), outW.toFloat(), outH.toFloat())
        val uRect = loc(progLight, "uRect")
        val uWhich = loc(progLight, "uWhich")
        var i = 0
        var slot = 0
        while (i + PANE_FLOATS <= p.size && slot < MAX_LIT) {
            GLES20.glUniform4f(uRect, p[i], p[i + 1], p[i + 2], p[i + 3])
            for (which in 0..1) {
                GLES20.glViewport(slot * 2 + which, 0, 1, 1)
                GLES20.glUniform1f(uWhich, which.toFloat())
                quadDraw(-1f, 1f, 1f, -1f)
            }
            i += PANE_FLOATS
            slot++
        }
    }

    private val inv = FloatArray(9)

    /**
     * The map from a screen pixel to the pane's own (unscaled, unleaned) pixel: the inverse of the
     * projective map of its rectangle onto its four corners on the screen (Heckbert's
     * square-to-quad), column-major for GL.
     */
    private fun screenToPane(p: FloatArray, i: Int, cw: Float, ch: Float): FloatArray {
        // Unit square (0,0) (1,0) (1,1) (0,1) -> top-left, top-right, bottom-right, bottom-left
        val x0 = p[i + 11].toDouble(); val y0 = p[i + 12].toDouble()
        val x1 = p[i + 13].toDouble(); val y1 = p[i + 14].toDouble()
        val x2 = p[i + 17].toDouble(); val y2 = p[i + 18].toDouble()
        val x3 = p[i + 15].toDouble(); val y3 = p[i + 16].toDouble()
        val dx1 = x1 - x2; val dx2 = x3 - x2; val dx3 = x0 - x1 + x2 - x3
        val dy1 = y1 - y2; val dy2 = y3 - y2; val dy3 = y0 - y1 + y2 - y3
        val a: Double; val b: Double; val d: Double; val e: Double; val g: Double; val h: Double
        val den = dx1 * dy2 - dx2 * dy1
        if ((kotlin.math.abs(dx3) < 1e-6 && kotlin.math.abs(dy3) < 1e-6) || kotlin.math.abs(den) < 1e-9) {
            a = x1 - x0; b = x2 - x1; d = y1 - y0; e = y2 - y1; g = 0.0; h = 0.0
        } else {
            g = (dx3 * dy2 - dx2 * dy3) / den
            h = (dx1 * dy3 - dx3 * dy1) / den
            a = x1 - x0 + g * x1; b = x3 - x0 + h * x3
            d = y1 - y0 + g * y1; e = y3 - y0 + h * y3
        }
        // Pane pixels in: u = lx / cw, v = ly / ch
        val m00 = a / cw; val m01 = b / ch; val m02 = x0
        val m10 = d / cw; val m11 = e / ch; val m12 = y0
        val m20 = g / cw; val m21 = h / ch; val m22 = 1.0
        // Inverse by the adjugate (the scale of a projective map doesn't matter)
        val c00 = m11 * m22 - m12 * m21; val c01 = m02 * m21 - m01 * m22; val c02 = m01 * m12 - m02 * m11
        val c10 = m12 * m20 - m10 * m22; val c11 = m00 * m22 - m02 * m20; val c12 = m02 * m10 - m00 * m12
        val c20 = m10 * m21 - m11 * m20; val c21 = m01 * m20 - m00 * m21; val c22 = m00 * m11 - m01 * m10
        // Row-major (r, c) -> column-major index c * 3 + r
        inv[0] = c00.toFloat(); inv[3] = c01.toFloat(); inv[6] = c02.toFloat()
        inv[1] = c10.toFloat(); inv[4] = c11.toFloat(); inv[7] = c12.toFloat()
        inv[2] = c20.toFloat(); inv[5] = c21.toFloat(); inv[8] = c22.toFloat()
        return inv
    }

    private var softUntil = 0L

    /** The look for now, once a second; false when the film shows in its own light. */
    private fun tide(): Boolean {
        if (!tideWanted || progTide == 0) return false
        val now = SystemClock.elapsedRealtime()
        if (tideAt == 0L || now - tideAt > (if (DeepBlueTide.passing || now < softUntil) 30L else 1000L) || DeepBlueTide.onItsWay()) {
            val since = now - tideAt
            tideAt = now
            if (!DeepBlueTide.now(tideU)) tideU[DeepBlueTide.MIX] = 0f
            // (a day walked through goes from light to light, a month ahead too, and home to now: never a cut)
            if (DeepBlueTide.passing) softUntil = now + 900L
            if (now < softUntil && since < 400L) DeepBlueTide.ease(lastTide, tideU, 1f - kotlin.math.exp(-since / 110f))
            // (a new look's motes are drawn with it, whichever draw first brings the look)
            for (i in tideU.indices) if (kotlin.math.abs(tideU[i] - lastTide[i]) > 0.002f) { motesDue = true; break }
            System.arraycopy(tideU, 0, lastTide, 0, lastTide.size)
            expoBase = tideU[DeepBlueTide.COLOURS * 3 + 4]
        }
        // Lightning in a storm outside: the whole sea lit from above for a moment (exposure)
        tideU[DeepBlueTide.COLOURS * 3 + 4] = expoBase * (1f + DeepBlueTide.lightning(System.currentTimeMillis()))
        // Full day is the film exactly as it was made
        return tideU[DeepBlueTide.MIX] > 0.001f
    }

    /** Whether the hour's light differs from the one last drawn (a look set, the sun moved on). */
    private fun tideMoved(): Boolean {
        if (!DeepBlueTide.now(probeTide)) probeTide[DeepBlueTide.MIX] = 0f
        for (i in probeTide.indices) if (kotlin.math.abs(probeTide[i] - lastTide[i]) > 0.002f) return true
        return false
    }

    /**
     * The depth texture, made once its bytes have been read (on their own thread, asked for once)
     * and sent to the GPU, a strip at a time between frames ([askDepth]).
     */
    private fun depthReady(): Boolean {
        if (depthTex[0] != 0 && depthRows >= DeepBlueTide.DEPTH_H) return true
        if (!depthAsked) {
            // (Neon Tokyo OS, the box's first glass: not in Home's first seconds, nor just after a
            // key: the 6 MB read into 29.5 MB and its upload sat inside every cold start's 5-7 s
            // freeze in the health pass, the speed critic, round 8. The film is relit without its
            // layers until then, and they fade in)
            if (com.lumera.app.os.NeonOs.active && !bootDepthAsked && !depthCalm()) return false
            askDepth()
        }
        return false
    }

    /**
     * Neon Tokyo OS, the box's first glass: 6 s after its first frame, 1.5 s after the last key,
     * and with Home's main thread answering quickly for 3 s (round 12: the clock alone asked 6.8 s
     * into a main still frozen by Home's first draws, and the 16 uploads landed inside it); or,
     * keys or not, 20 s after it (run 454's health pass: with a key every second and sheets over
     * Home the whole soak, the third process never asked at all).
     */
    private fun depthCalm(): Boolean {
        if (firstDrawnAt == 0L) return false
        val now = SystemClock.elapsedRealtime()
        if (now - firstDrawnAt >= DEPTH_LATEST_MS) return true
        return now - firstDrawnAt >= DEPTH_AFTER_MS && (rippleAt == 0L || now - rippleAt >= DEPTH_CALM_MS) &&
            com.lumera.app.os.OsHealth.mainCalmMs() >= DEPTH_MAIN_CALM_MS
    }

    private fun askDepth() {
        if (depthAsked) return
        // (for the CI: when, against the glass's first frame, and whether it was the process's first)
        Log.i(TAG, "tide depth asked (${if (firstDrawnAt == 0L) "before the first frame" else "${SystemClock.elapsedRealtime() - firstDrawnAt} ms after the first frame"}${if (bootDepthAsked) "" else ", the process's first"})")
        bootDepthAsked = true
        depthAsked = true
        val gen = depthGen
        val step = (DeepBlueTide.DEPTH_H + DEPTH_STRIPS - 1) / DEPTH_STRIPS
        DeepBlueTide.streamDepth(
            step,
            // (a glass let go, or one that dropped its depth, while the strips came: the speed
            // critic, round 5)
            stop = { released || depthGen != gen },
            strip = { buf, row0, n, back ->
                val send = object : Runnable {
                    override fun run() {
                        val live = !released && depthGen == gen
                        val wait = lastStripAt + DEPTH_STRIP_GAP_MS - SystemClock.uptimeMillis()
                        // (strictly in order: a strip whose turn hasn't come waits for the one
                        // before it. Two strips put off to the same moment could swap by a
                        // millisecond of the handler's clock, and depthStrip dropped the early
                        // one and every strip after it, so the depth stopped short for good and
                        // nothing said so: run 544's health pass, no depth in two of its three
                        // processes, the soak's one included)
                        if (live && (wait > 0 || row0 > depthRows)) { handler.postDelayed(this, maxOf(wait, 1L)); return }
                        try {
                            if (live) {
                                val had = depthRows
                                depthStrip(buf, row0, n)
                                // (ready as the last strip lands, not as the reader ends: its end
                                // was posted ahead of a strip still waiting out its gap, and the
                                // layers then popped in unfaded and unlogged, run 507's
                                // "3375 of 3600", the speed critic, round 10)
                                if (had < DeepBlueTide.DEPTH_H && depthRows >= DeepBlueTide.DEPTH_H) depthArrived()
                            }
                        } finally {
                            back()
                        }
                        lastStripAt = SystemClock.uptimeMillis()
                    }
                }
                if (!handler.post(send)) back()
            },
            end = { ok ->
                // (a reader that stopped short: told once the strips it did send have landed)
                if (!ok) handler.postDelayed({
                    if (released || depthGen != gen || depthRows >= DeepBlueTide.DEPTH_H) return@postDelayed
                    // (not asked again: the film stays relit without its layers, as before)
                    Log.w(TAG, "tide depth not all in ($depthRows of ${DeepBlueTide.DEPTH_H} rows)")
                }, 4 * DEPTH_STRIP_GAP_MS)
            },
        )
    }

    private fun depthArrived() {
        depthInAt = SystemClock.elapsedRealtime()
        Log.i(TAG, "tide depth ready ($DEPTH_STRIPS strips)")
        dirty = true
        wake()
    }

    /**
     * Neon Tokyo OS: the depth asked for by the clock too, not only by a relit frame, as the glass
     * rests and a sheet over Home latches its frames (run 454: never asked in 7 minutes). Only
     * while this glass has a surface: behind an app it waits for Home's next frame.
     */
    private val depthNudge: Runnable = object : Runnable {
        override fun run() {
            if (released || depthAsked || window == EGL14.EGL_NO_SURFACE) return
            if (depthTex[0] != 0 && depthRows >= DeepBlueTide.DEPTH_H) return
            if (bootDepthAsked || depthCalm()) askDepth() else handler.postDelayed(this, DEPTH_NUDGE_MS)
        }
    }

    /**
     * One strip of the depth's rows to the GPU, then the next a few ms later, on the GL thread
     * whatever the screen and the film do (the speed critic, round 6: one 29.5 MB upload inside
     * a draw held the GL thread, and on the emulator Home's first frame behind it, for seconds;
     * and the bytes, a Java array under a direct buffer on Android, are let go the moment the
     * last strip is in, not kept while no frame comes to send them on).
     */
    private fun depthStrip(bytes: java.nio.ByteBuffer, row0: Int, rows: Int) {
        if (row0 != depthRows) return
        // (the context is current on this thread from setup on: the screen's or the small one)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE6)
        if (depthTex[0] == 0) {
            GLES20.glGenTextures(1, depthTex, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTex[0])
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE_ALPHA, DeepBlueTide.DEPTH_W, DeepBlueTide.DEPTH_H, 0,
                GLES20.GL_LUMINANCE_ALPHA, GLES20.GL_UNSIGNED_BYTE, null
            )
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            depthRows = 0
        } else {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTex[0])
        }
        bytes.position(0)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        GLES20.glTexSubImage2D(
            GLES20.GL_TEXTURE_2D, 0, 0, row0, DeepBlueTide.DEPTH_W, rows,
            GLES20.GL_LUMINANCE_ALPHA, GLES20.GL_UNSIGNED_BYTE, bytes
        )
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 4)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        depthRows += rows
    }

    private fun film(target: Int, w: Int, h: Int, r: FloatArray, prog: Int = if (tideOn) progTide else progOes) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        use(prog)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        GLES20.glUniform1i(loc(prog, "uTex"), 0)
        GLES20.glUniformMatrix4fv(loc(prog, "uTexMatrix"), 1, false, texMatrix, 0)
        // r is in 0..1 of the target, top-down; in clip space the bottom-left corner comes first
        GLES20.glUniform4f(loc(prog, "uQuad"), r[0] * 2 - 1, 1 - r[3] * 2, r[2] * 2 - 1, 1 - r[1] * 2)
        if (prog == progTide || prog == progMotes) tideUniforms(prog, w, h, r)
        // (a photo of one's own in the evening's light; the film's raw light, read for the tide, as it is)
        if (prog == progOes || prog == progOes4) GLES20.glUniform2f(loc(prog, "uEve"), if (tideOn) 0f else NeonGlass.eveGold, if (tideOn) 0f else NeonGlass.eveNight)
        // a quarter of one target pixel, in the film's own 0..1: the four taps' offsets
        if (prog == progOes4) GLES20.glUniform2f(loc(prog, "uStep"), 0.25f / maxOf(1e-4f, (r[2] - r[0]) * w), 0.25f / maxOf(1e-4f, (r[3] - r[1]) * h))
        ndc(r[0], r[1], r[2], r[3])
    }

    private fun tideUniforms(p: Int, w: Int, h: Int, r: FloatArray) {
        // The raw film's light, read at the same place on the screen as the pixel being drawn
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, rawTex[0])
        GLES20.glUniform1i(loc(p, "uQ"), 1)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, rawTex[2])
        GLES20.glUniform1i(loc(p, "uL16"), 2)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, rawTex[3])
        GLES20.glUniform1i(loc(p, "uL32"), 3)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE5)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, rawTex[1])
        GLES20.glUniform1i(loc(p, "uL8"), 5)
        // The motes, never while they are being drawn into
        if (p == progTide) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE4)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, motesTex[0])
            GLES20.glUniform1i(loc(p, "uMotes"), 4)
        }
        if (p == progTide) {
            // The film's depth at this moment (this 1/8 s and the next, blended); none yet, and
            // the sampler still points at a 2D unit of its own, never at the film's
            val t = DeepBlueTide.filmSeconds()
            val ready = t >= 0f && depthReady()
            GLES20.glActiveTexture(GLES20.GL_TEXTURE6)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (ready) depthTex[0] else 0)
            GLES20.glUniform1i(loc(p, "uDepth"), 6)
            val at = loc(p, "uDepthAt")
            if (ready) {
                val f = t * DeepBlueTide.DEPTH_FPS
                val a = kotlin.math.floor(f).toInt() % DeepBlueTide.DEPTH_FRAMES
                // (w: how strongly the layers show, rising over [DEPTH_FADE_MS] as they come in)
                val k = if (depthInAt == 0L) 1f else ((SystemClock.elapsedRealtime() - depthInAt) / DEPTH_FADE_MS.toFloat()).coerceIn(0.01f, 1f)
                GLES20.glUniform4f(at, a.toFloat(), ((a + 1) % DeepBlueTide.DEPTH_FRAMES).toFloat(), f - kotlin.math.floor(f), k)
            } else GLES20.glUniform4f(at, 0f, 0f, 0f, 0f)
            // The focus's ring in the water: where (0..1 of the screen, from the top), how old, how strong
            val age = (SystemClock.elapsedRealtime() - rippleAt) / 1000f
            val live = rippleAt != 0L && age < RIPPLE_SECONDS && outW > 0 && outH > 0
            GLES20.glUniform4f(
                loc(p, "uRipple"),
                if (live) rippleX / outW else 0f, if (live) rippleY / outH else 0f, age, if (live) 1f else 0f
            )
            fireworks()
            GLES20.glUniform4fv(loc(p, "uBurst[0]"), 3, burstU, 0)
            // Where the quiet clock's words stand (0..1 of the screen, from the top), and how much
            // they show: the look's motes are kept off them
            // (and off Home's own clock, until Home has gone quiet)
            val quietK = if (NeonGlass.calm != null) (runCatching { NeonGlass.calmBy?.invoke() }.getOrNull() ?: 0f) else 0f
            val calm = if (quietK > 0f) NeonGlass.calm else NeonGlass.calmHome
            val calmK = if (calm == null || outW <= 0 || outH <= 0) 0f else if (quietK > 0f) quietK else 1f
            GLES20.glUniform4f(
                loc(p, "uCalm"),
                if (calmK > 0f) calm!!.left / outW else 0f, if (calmK > 0f) calm!!.top / outH else 0f,
                if (calmK > 0f) calm!!.right / outW else 0f, if (calmK > 0f) calm!!.bottom / outH else 0f
            )
            GLES20.glUniform1f(loc(p, "uCalmK"), calmK.coerceIn(0f, 1f))
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform2f(loc(p, "uView"), w.toFloat(), h.toFloat())
        // One texel of the quarter-size film: the neon rim reaches one and two of them
        GLES20.glUniform2f(loc(p, "uStep"), 1f / rawW[0], 1f / rawH[0])
        val fw = (r[2] - r[0]) * outW
        val fh = (r[3] - r[1]) * outH
        GLES20.glUniform1f(loc(p, "uAspect"), if (fh > 0f) fw / fh else 16f / 9f)
        // Wrapped hourly so the particles' maths keeps its precision
        GLES20.glUniform1f(loc(p, "uTime"), ((SystemClock.elapsedRealtime() - tideStart) % 3_600_000L) / 1000f)
        GLES20.glUniform3fv(loc(p, "uC[0]"), DeepBlueTide.COLOURS, tideU, 0)
        GLES20.glUniform1fv(loc(p, "uN[0]"), DeepBlueTide.NUMBERS, tideU, DeepBlueTide.COLOURS * 3)
    }

    private fun pass(prog: Int, src: Int, sw: Int, sh: Int, dst: Int, dw: Int, dh: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, dst)
        GLES20.glViewport(0, 0, dw, dh)
        use(prog)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, src)
        GLES20.glUniform1i(loc(prog, "uTex"), 0)
        GLES20.glUniform2f(loc(prog, "uHalf"), 0.5f / sw, 0.5f / sh)
        ndc(0f, 0f, 1f, 1f)
    }

    /** A quad over [l, t, r, b] given in 0..1 of the viewport, top-down. */
    private fun ndc(l: Float, t: Float, r: Float, b: Float) {
        quadDraw(l * 2 - 1, 1 - t * 2, r * 2 - 1, 1 - b * 2)
    }

    /** A quad over a rectangle in screen pixels, top-down. */
    private fun rect(l: Float, t: Float, r: Float, b: Float) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, outW, outH)
        ndc(l / outW, t / outH, r / outW, b / outH)
    }

    private fun quadDraw(x0: Float, y0: Float, x1: Float, y1: Float) {
        // Triangle strip: top-left, bottom-left, top-right, bottom-right
        // (no new arrays: this runs for every pass and pane of every frame)
        quad.put(0, x0).put(1, y0).put(2, x0).put(3, y1).put(4, x1).put(5, y0).put(6, x1).put(7, y1)
        quad.position(0)
        val prog = current
        var aPos = aPosOf.get(prog, -2)
        if (aPos == -2) {
            aPos = GLES20.glGetAttribLocation(prog, "aPos")
            aPosOf.put(prog, aPos)
        }
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPos)
    }

    private fun program(vs: String, fs: String): Int? {
        fun shader(type: Int, src: String): Int? {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) {
                Log.w(TAG, "shader: " + GLES20.glGetShaderInfoLog(s))
                return null
            }
            return s
        }
        val v = shader(GLES20.GL_VERTEX_SHADER, vs) ?: return null
        val f = shader(GLES20.GL_FRAGMENT_SHADER, fs) ?: return null
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            Log.w(TAG, "link: " + GLES20.glGetProgramInfoLog(p))
            return null
        }
        return p
    }

    companion object {
        private const val TAG = "NeonGlass"
        const val PANE_FLOATS = 24

        /** tide.py's STILL_BURSTS: x, y (top-down), age in s, colour + seed. */
        private val STILL_BURSTS = arrayOf(
            floatArrayOf(0.5f, 0.24f, 0.32f, 0.31f),
            floatArrayOf(0.68f, 0.29f, 0.5f, 1.62f),
            floatArrayOf(0.43f, 0.27f, 0.85f, 2.47f)
        )
        /** Panes whose light comes from the film; any further ones keep the light from the top left. */
        private const val MAX_LIT = 32

        /** The sizes the relit film can be drawn at, of the screen's; [tideLevel] picks one. */
        private val TIDE_SCALES = floatArrayOf(1f, 0.75f, 0.5f)

        /** A vsync this soon after a frame drawn for Home's own frame draws nothing (ms: a vsync and a half). */
        private const val ASKED_SKIP_MS = 25L
        /** How long Home may stay behind an app before the glass lets go of its screen targets. */
        private const val DROP_AFTER_MS = 3 * 60_000L
        // (nothing new for this long and the vsync callbacks rest, OS)
        private const val IDLE_MS = 500L
        // (the depth texture goes to the GPU in this many strips, this far apart)
        private const val DEPTH_STRIPS = 16
        private const val DEPTH_STRIP_GAP_MS = 8L
        // (the box's first glass asks for the depth this long after its first frame, and this
        // long after the last key; the layers then fade in over DEPTH_FADE_MS)
        private const val DEPTH_AFTER_MS = 6_000L
        private const val DEPTH_CALM_MS = 1_500L
        // (...and keys or not, this long after it; looked at this often until then)
        private const val DEPTH_LATEST_MS = 20_000L
        /** How long Home's main must have answered the watchdog quickly before the depth is asked. */
        private const val DEPTH_MAIN_CALM_MS = 3_000L
        private const val DEPTH_NUDGE_MS = 500L
        private const val DEPTH_FADE_MS = 1_200L
        /** Whether a glass of this process has asked for the depth yet (only the first waits). */
        @Volatile private var bootDepthAsked = false
        /** How long a renderer [warm] started waits for a Home to take it. */
        private const val EARLY_KEPT_MS = 20_000L
        /** How long [create] waits before the plain surface shows the film meanwhile, and in all. */
        private const val SLOW_MS = 3_500L
        private const val LATE_MS = 30_000L

        /** A frame this late at the 95th percentile means the film behind Home stutters. */
        private const val TIDE_LATE_MS = 18

        /** ...and this quick means a step bigger would likely fit. */
        private const val TIDE_CALM_MS = 12

        /** No step down this soon after boot (elapsedRealtime): the box is busy starting then. */
        private const val TIDE_SETTLE_MS = 5 * 60_000L

        /** Calm 10 s windows in a row before a step back up (10 min), doubled at each failed try, up to a day. */
        private const val TIDE_UP_WAIT = 60
        private const val TIDE_UP_WAIT_MAX = 8_640
        private const val TIDE_HELD = 180

        /** Learned per process and kept by every glass after it (Home, the screensaver). */
        @Volatile private var tideLevel = 0
        private var tideCalm = 0
        private var tideUpWait = TIDE_UP_WAIT
        // (10 s windows the film has played since the last step up)
        private var tideHeld = 0
        private var tideUpFrom = -1

        /** A renderer whose GL setup has been asked for: [done] once [setup] has answered ([ok], in [setupMs]). */
        private class Started(val r: NeonGlassRenderer) {
            val ok = BooleanArray(1)
            val done = CountDownLatch(1)
            @Volatile var setupMs = 0L
            init {
                r.handler.post {
                    val t = SystemClock.elapsedRealtime()
                    com.lumera.app.os.OsHealth.slowGlassMs().let { if (it > 0) SystemClock.sleep(it) }
                    ok[0] = runCatching { r.setup() }.onFailure { Log.w(TAG, "setup failed", it) }.getOrDefault(false)
                    setupMs = SystemClock.elapsedRealtime() - t
                    done.countDown()
                }
            }
        }

        // (the one [warm] started and no Home has taken yet)
        private var early: Started? = null
        private val earlyLock = Any()

        /**
         * Starts a renderer's GL setup now, on its own thread, for the Home about to be built: its
         * shaders compile while Home's first composition runs, rather than after it, with Home's
         * main thread waiting. Let go by itself if no Home takes it within [EARLY_KEPT_MS].
         */
        fun warm() {
            // (on the glass's lane: making the renderer waits for its GL thread to have started,
            // which held Home's main thread in onCreate, and inside earlyLock, on a loaded chip:
            // the speed critic, round 11)
            lane.execute { warmNow() }
        }

        /**
         * The one lane the glass is made on, off the main thread: [warm] first, then [create] for
         * the Home it was warmed for, in that order (each waits on the GL thread: its start, its
         * setup). Its thread goes after 30 s idle.
         */
        internal val lane: java.util.concurrent.Executor = java.util.concurrent.ThreadPoolExecutor(
            0, 1, 30L, TimeUnit.SECONDS, java.util.concurrent.LinkedBlockingQueue()
        ) { r -> Thread(r, "glass-made").apply { isDaemon = true } }

        private fun warmNow() {
            val s = synchronized(earlyLock) {
                if (early != null) return
                Started(NeonGlassRenderer()).also { early = it }
            }
            s.r.handler.postDelayed({
                val unclaimed = synchronized(earlyLock) { (early === s).also { if (it) early = null } }
                if (unclaimed) s.r.release()
            }, EARLY_KEPT_MS)
        }

        /**
         * A renderer with its GL thread running, or null where the chip can't do it (the old path
         * stays). Waits for its setup, up to [LATE_MS]: never call it on the main thread. [slow] is
         * told once it has taken [SLOW_MS], so a film needn't wait for it on the plain surface.
         */
        fun create(slow: () -> Unit = {}): NeonGlassRenderer? {
            val startedAt = SystemClock.elapsedRealtime()
            val s = synchronized(earlyLock) { early.also { early = null } } ?: Started(NeonGlassRenderer())
            val r = s.r
            // (a box has it up in a few milliseconds; a slow chip, the CI's software one under load,
            // can take seconds to build the shaders, and runs 161-162 lost the glass at 1.5 s, run
            // 764 at 3.5 s, for the rest of Home's life)
            var up = s.done.await(SLOW_MS, TimeUnit.MILLISECONDS)
            if (!up) {
                Log.w(TAG, "NeonGlass is slow to come up: the plain video surface until it is")
                slow()
                up = s.done.await(LATE_MS - SLOW_MS, TimeUnit.MILLISECONDS)
            }
            if (!up || !s.ok[0]) {
                Log.w(TAG, "NeonGlass unavailable, using the plain video surface")
                r.release()
                return null
            }
            // (the setup's own time, which the box-day script holds to its budget, and how long the
            // film waited for it, less when [warm] started it early: Home itself no longer does,
            // PlaneSurface asks for it off the main thread)
            Log.i(TAG, "NeonGlass running (set up in ${s.setupMs} ms, the film waited ${SystemClock.elapsedRealtime() - startedAt} ms, off the main thread)")
            if (com.lumera.app.os.NeonOs.active) r.handler.post { runCatching { r.prepareTide() }.onFailure { Log.w(TAG, "tide shaders failed", it) } }
            return r
        }

        // The film's quad: vUv runs 0..1 over the film's own rectangle, given in clip space
        private const val VS_FILM = """
attribute vec2 aPos;
uniform vec4 uQuad;
varying vec2 vUv;
void main() {
    vUv = (aPos - uQuad.xy) / (uQuad.zw - uQuad.xy);
    gl_Position = vec4(aPos, 0.0, 1.0);
}"""

        private const val VS = """
attribute vec2 aPos;
varying vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}"""

        // The film: vUv runs 0..1 over the film's own rectangle (in full precision: mediump tells
        // some 1000 places apart across it, a film pixel in four at 4K; the speed critic, round 22)
        // A photo of one's own at the hour it is (uEve: a low sun's gold, the night). The gold warms
        // what is lit and turns the shadows blue; the night lets it all down, its cold in the shadows
        // alone: what is lit keeps its own hue (over all of it, blue made a low sun lavender and its
        // sky olive, round 66), and a warm light goes redder as it sinks, as a real one does
        private const val EVE = """
uniform vec2 uEve;
vec3 evening(vec3 c) {
    if (uEve.x + uEve.y < 0.004) return c;
    float l = dot(c, vec3(0.30, 0.59, 0.11));
    // (a sun burnt out to white: let down with the rest it went grey, and it is warm light to the last, critic t17)
    float sun = smoothstep(0.955, 0.995, l);
    vec3 gold = c * vec3(1.05, 0.92, 0.74) + (1.0 - l) * (1.0 - l) * vec3(0.012, 0.008, 0.045);
    c = mix(c, gold, uEve.x);
    l = dot(c, vec3(0.30, 0.59, 0.11));
    // (grass is greener than it is red: it only darkens, or a hillside goes to mud, round 67)
    // (a sun is nearly white: with the sky round it gone amber it was left a grey hole, critic t15)
    float hot = smoothstep(0.80, 0.96, l);
    float warm = smoothstep(0.03 - 0.03 * hot, 0.22 - 0.16 * hot, c.r - c.b) * smoothstep(-0.06, 0.04, c.r - c.g);
    float lit = smoothstep(0.30, 0.70, max(c.r, max(c.g, c.b)));
    vec3 tone = mix(mix(vec3(0.92, 1.0, 1.18), vec3(1.0), lit), mix(vec3(1.0, 0.97, 0.95), vec3(1.10, 0.90, 0.78), lit), warm);
    vec3 dark = mix(vec3(l), c, 0.94) * tone * (0.53 + 0.17 * smoothstep(0.80, 1.0, l));
    c = mix(c, dark, uEve.y);
    // (a yellow let down turns khaki: in the half-light it goes to amber and umber instead, whole-OS round 70)
    vec3 part = c / max(c.r, 0.004);
    float khaki = smoothstep(0.56, 0.80, part.g) * (1.0 - smoothstep(0.97, 1.05, part.g)) * smoothstep(0.05, 0.30, part.g - part.b) * (1.0 - smoothstep(0.45, 0.85, c.r));
    c *= mix(vec3(1.0), vec3(1.06, 0.78, 0.90), khaki * min(1.0, 1.6 * max(uEve.x, uEve.y)));
    c = mix(c, vec3(0.80, 0.74, 0.65), sun * uEve.y);
    return clamp(c, 0.0, 1.0);
}"""

        private const val FS_OES = """
#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform samplerExternalOES uTex;
uniform mat4 uTexMatrix;
varying vec2 vUv;
$EVE
void main() {
    vec2 uv = (uTexMatrix * vec4(vUv, 0.0, 1.0)).xy;
    gl_FragColor = vec4(evening(texture2D(uTex, uv).rgb), 1.0);
}"""

        // The film made four times smaller as a box of it: four bilinear taps a quarter of a target
        // pixel out on the diagonals, each the mean of 2x2 of the film's own pixels
        private const val FS_OES4 = """
#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform samplerExternalOES uTex;
uniform mat4 uTexMatrix;
uniform vec2 uStep;
varying vec2 vUv;
$EVE
vec3 at(vec2 o) {
    return texture2D(uTex, (uTexMatrix * vec4(vUv + o, 0.0, 1.0)).xy).rgb;
}
void main() {
    vec3 c = at(vec2(-uStep.x, -uStep.y)) + at(vec2(uStep.x, -uStep.y)) + at(vec2(-uStep.x, uStep.y)) + at(vec2(uStep.x, uStep.y));
    gl_FragColor = vec4(evening(c * 0.25), 1.0);
}"""

        private const val EASE_SECONDS = 0.45f

        /** How long the focus's ring travels through Deep Blue's water before it has faded away. */
        private const val RIPPLE_SECONDS = 2.2f

        // Deep Blue relit, in two passes (tools/video/tide.py is the same maths in numpy, where the
        // looks are tuned). uC = shadow, middle, bridge, highlight, sun, rim, far; uN = burn, sun amount,
        // rim amount, deep, exposure, gamma, keep, saturation, plankton, snow, petals, mix, rays, side,
        // silhouettes, neon wash, fairy lights, New Year's fireworks, northern lights, the moon's shaft
        private const val TIDE_COMMON = """
uniform vec2 uView;
uniform float uAspect;
uniform float uTime;
uniform vec3 uC[7];
uniform float uN[20];
varying vec2 vUv;
float lum(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }
"""

        // The motes and the rim's glow, at half size: r plankton, g snow (or, with petals, how much
        // of each petal is its pink tip), b petals, all halved as they may pass 1; a the rim, on the
        // water's side of a dark shape
        private const val FS_MOTES = """
precision highp float;
uniform sampler2D uQ;
uniform vec2 uStep;
""" + TIDE_COMMON + """
float hash(vec2 i, float k) { return fract(sin(i.x * 127.1 + i.y * 311.7 + k * 74.7) * 43758.5453); }
float sm(float a, float b, float x) { float t = clamp((x - a) / (b - a), 0.0, 1.0); return t * t * (3.0 - 2.0 * t); }
// Soft motes on a grid n cells high, at most one a cell; each pixel looks at its 2x2 nearest cells
// so a mote may reach half a cell past its own. r in cells, speed in cells a second (+ sinks),
// drift sideways; jit how far from its cell's middle a mote may sit; pulse a slow glow (seconds)
float motes(vec2 uv, float t, float n, float r, float speed, float amp, float dens, float sway, float hz,
            float sv, float blur, float pulse, float style, float spin, float jit, float drift, float tail, float flash,
            float vary, float clus, inout float tip) {
    float x = uv.x * n * uAspect - t * drift;
    float y = uv.y * n - t * speed;
    float total = 0.0;
    for (int ox = 0; ox < 2; ox++) {
        for (int oy = 0; oy < 2; oy++) {
            vec2 i = vec2(floor(x - 0.5) + float(ox), floor(y - 0.5) + float(oy));
            vec2 hi = vec2(i.x, mod(i.y, 256.0));
            float h3 = hash(hi, 3.0);
            float there = 1.0;
            if (clus > 0.0) {
                // clusters: the density swells and thins in slow drifting patches. Asked for the
                // cell, never the pixel: a mote on a patch's border stood cut in half (round t12).
                // It comes and goes softly as the patch passes
                if (h3 >= dens * (1.0 + clus * 1.4)) continue;
                vec2 at = vec2((i.x + 0.5 + t * drift) / (n * uAspect), (i.y + 0.5 + t * speed) / n);
                there = sm(0.0, 0.05, dens * (1.0 + clus * sin(at.x * 5.0 + t * 0.11) * sin(at.y * 4.0 - t * 0.07) * 1.4) - h3);
                if (there <= 0.0) continue;
            } else if (h3 >= dens) continue;
            float h1 = hash(hi, 1.0); float h2 = hash(hi, 2.0); float h4 = hash(hi, 4.0); float h5 = hash(hi, 5.0); float h6 = hash(hi, 6.0);
            float dx = x - (i.x + 0.5 - jit * 0.5 + jit * h1 + sway * sin(t * 6.28 * hz * (0.7 + 0.6 * h4) + 6.28 * h5));
            float dy = y - (i.y + 0.5 - jit * 0.5 + jit * h2);
            float rr = r * (1.0 + sv * (h5 * 2.0 - 1.0));
            // vary: a few big bright ones among many small dim ones
            rr *= 1.0 - vary + vary * (0.35 + 1.9 * h5 * h5 * h5);
            float m;
            if (style > 1.5) {
                // an out-of-focus flake: a flat disc with a brighter ring at its edge
                float d = sqrt(dx * dx + dy * dy) / rr;
                float q = (d - 0.9) / 0.07;
                m = sm(1.0, 0.88, d) * 0.7 + exp(-q * q) * 0.35;
            } else if (style > 0.5) {
                float a = 6.28 * h4 + t * spin * (0.5 + h1);
                float ca = cos(a); float sa = sin(a);
                // tumbling: the petal turns edge-on and back as it falls
                vec2 p = vec2((dx * ca - dy * sa) / rr, (dx * sa + dy * ca) / (rr * 0.6 * (0.25 + 0.75 * abs(cos(1.3 * t + 6.28 * h2)))));
                // a teardrop: narrow at the stem, wide at the notched tip
                p.y /= max(0.55 + 0.45 * p.x, 0.12);
                float d = length(p);
                float body = sm(1.0 + 0.3 * blur, 0.6 - 0.3 * blur, d);
                float notch = sm(0.2, 0.45, length(vec2(p.x - 0.9, p.y * 1.4)));
                m = body * notch + 0.25 * exp(-d * d * 1.2) * (1.0 - body);
                tip += m * amp * sm(-0.8, 0.9, p.x);
            } else {
                float d2 = (dx * dx + dy * dy) / (rr * rr);
                float k = 2.0 / (1.0 + blur);
                m = exp(-d2 * k) + tail * exp(-d2 * k / 9.0);
            }
            float g = there * amp * (1.0 - vary + vary * (0.3 + 1.7 * h6 * h6));
            if (pulse > 0.0) {
                float w = sin(3.14159 * t / (pulse * (1.0 + 0.75 * h4)) + 6.28 * h1);
                g *= 0.35 + 0.65 * w * w;
            }
            if (flash > 0.0 && h6 > 0.94) {
                // now and then a mote flares, as plankton do when touched: quick rise, slow fade
                float fp = 9.0 + 5.0 * h4;
                float ph = fract(t / fp + h1) * fp;
                g *= 1.0 + flash * (ph < 0.6 ? ph / 0.6 : exp(-(ph - 0.6) / 0.9));
            }
            total += m * g;
        }
    }
    return total;
}
void main() {
    vec2 s = gl_FragCoord.xy / uView;
    vec2 uv = vec2(vUv.x, 1.0 - vUv.y);
    float t = uTime;
    // The neon rim: in the water just above or beside the top of a dark shape (lit from above),
    // at two reaches so it starts right at the edge and fades out
    float l = lum(texture2D(uQ, s).rgb);
    float edge = 0.0;
    for (int k = 1; k <= 2; k++) {
        float rad = float(k);
        float wt = k == 1 ? 1.0 : 0.6;
        for (int i = -1; i <= 1; i++) {
            float nb = lum(texture2D(uQ, s + uStep * vec2(float(i), -1.0) * rad).rgb);
            edge = max(edge, wt * clamp((l - nb) / 0.1, 0.0, 1.0) * (1.0 - sm(0.25, 0.45, nb)));
        }
    }
    float tip = 0.0;
    float pl = 0.0;
    //                n     r      speed  amp   dens  sway  hz    sv   blur pulse style spin jit  drift tail flash vary clus
    if (uN[8] > 0.0) {
        pl = motes(uv, t, 14.0, 0.04, -0.1, 1.1, 0.3, 0.05, 0.3, 0.0, 0.0, 4.0, 0.0, 0.0, 0.4, 0.0, 0.25, 3.0, 1.0, 1.0, tip)
           + motes(uv, t, 14.0, 0.16, -0.1, 0.4, 0.3, 0.05, 0.3, 0.0, 0.0, 4.0, 0.0, 0.0, 0.4, 0.0, 0.0, 3.0, 1.0, 1.0, tip)
           + motes(uv, t, 26.0, 0.035, -0.06, 0.45, 0.12, 0.1, 0.2, 0.0, 0.0, 5.0, 0.0, 0.0, 0.4, 0.0, 0.25, 0.0, 1.0, 1.0, tip);
        // Christmas: out at the sides, a few larger fairy lights as soft bokeh discs (round 37: the
        // pinpoints alone read as a camera's noise)
        float xs = sm(0.8, 1.0, uN[16]);
        if (xs > 0.0) {
            pl += sm(0.30, 0.40, abs(uv.x - 0.5)) * xs
                * motes(uv, t, 6.0, 0.05, -0.04, 0.55, 0.5, 0.05, 0.2, 0.3, 0.0, 6.0, 2.0, 0.0, 0.4, 0.0, 0.0, 0.0, 0.6, 0.0, tip);
        }
    }
    float sn = 0.0;
    if (uN[9] > 0.0 && uN[10] <= 0.0) {
        sn = motes(uv, t, 34.0, 0.035, 0.12, 0.5, 0.22, 0.1, 0.1, 0.3, 0.0, 0.0, 0.0, 0.0, 0.4, 0.0, 0.0, 0.0, 0.0, 0.0, tip)
           + motes(uv, t, 16.0, 0.04, 0.4, 0.7, 0.16, 0.08, 0.15, 0.4, 0.0, 0.0, 0.0, 0.0, 0.4, 0.0, 0.1, 0.0, 0.0, 0.0, tip)
           // (the near flakes soft and out of focus, with no bright ring at the edge: ringed, they read as bubbles, round 17)
           + motes(uv, t, 5.0, 0.07, 0.25, 0.2, 0.3, 0.03, 0.1, 0.4, 1.2, 0.0, 0.0, 0.0, 0.4, 0.0, 0.0, 0.0, 0.0, 0.0, tip);
    }
    float pt = 0.0;
    if (uN[10] > 0.0) {
        pt = motes(uv, t, 7.0, 0.07, 0.18, 1.0, 0.7, 0.1, 0.25, 0.6, 0.0, 0.0, 1.0, 1.0, 0.4, 0.08, 0.25, 0.0, 0.0, 0.0, tip)
           + motes(uv, t, 3.0, 0.06, 0.1, 0.9, 0.3, 0.05, 0.2, 0.2, 0.0, 0.0, 1.0, 0.8, 0.4, 0.04, 0.25, 0.0, 0.0, 0.0, tip)
           + motes(uv, t, 1.5, 0.11, 0.08, 0.35, 0.5, 0.02, 0.15, 0.2, 1.5, 0.0, 1.0, 0.5, 0.4, 0.02, 0.25, 0.0, 0.0, 0.0, tip);
        sn = clamp(tip / max(pt, 0.0001), 0.0, 1.0) * 2.0;
    }
    gl_FragColor = vec4(clamp(vec3(pl, sn, pt) * 0.5, 0.0, 1.0), edge);
}"""

        // The film: its own brightness pixel by pixel, the colour from the look, the motes on top
        private const val FS_TIDE = """
#extension GL_OES_EGL_image_external : require
precision highp float;
uniform samplerExternalOES uTex;
uniform mat4 uTexMatrix;
uniform sampler2D uL8;
uniform sampler2D uL16;
uniform sampler2D uL32;
uniform sampler2D uMotes;
uniform sampler2D uDepth;
uniform vec4 uDepthAt;
uniform vec4 uRipple;
uniform vec4 uBurst[3];
uniform vec4 uCalm;
uniform float uCalmK;
""" + TIDE_COMMON + """
// A full moon over the sea, seen up through the surface: its face with its seas on it, the edge
// breaking a little where the water moves, a halo round it, and its light spreading wide and soft
// down to the girl. (Rounds 17-51 tuned a shaft with a bright flat window at its top; round 63
// still read it as a ceiling lamp. A moon is known by its face.) moon_beam() in tide.py is the same.
float moonSea(vec2 q, vec2 at, vec2 wide) {
    vec2 d = (q - at) / wide;
    return smoothstep(0.25, 0.85, exp(-dot(d, d)));
}

vec3 moonBeam(vec2 uv) {
    // (nothing of the moon reaches the deep, a sixth of one step of grey: a third of the screen's work)
    if (uv.y > 0.7) return vec3(0.0);
    float dx = (uv.x - (0.515 + 0.02 * uv.y)) * uAspect;
    float w = 0.09 + 0.2 * uv.y;
    float fall = smoothstep(0.02, 0.2, uv.y) * (1.0 - smoothstep(0.34, 0.62, uv.y));
    float rays = 0.86 + 0.14 * sin(dx / w * 9.0 + sin(uv.y * 5.0 - uTime * 0.2) * 1.2);
    float light = exp(-dx * dx / (w * w)) * fall * rays * 0.12;
    vec2 q = vec2((uv.x - 0.515) * uAspect + 0.0005 * sin(uv.y * 118.0 - uTime * 1.1) + 0.0003 * sin(uv.y * 263.0 + uTime * 1.7),
                  uv.y - 0.158 + 0.0003 * sin(uv.x * 120.0 + uTime * 0.9)) / 0.072;
    float r = length(q);
    float disc = 1.0 - smoothstep(0.955, 1.02, r);
    light += (exp(-max(r - 1.0, 0.0) * 2.3) * 0.2 + exp(-max(r - 1.0, 0.0) * 0.75) * 0.09) * (1.0 - disc);
    if (disc > 0.0) {
        // (their shores are ragged: round and soft, two of them read as eyes)
        vec2 s = q + vec2(0.055 * sin(q.y * 9.0 + 1.0) + 0.03 * sin(q.y * 23.0 + q.x * 7.0), 0.05 * sin(q.x * 11.0 + 2.0) + 0.03 * sin(q.x * 27.0 - q.y * 5.0));
        float seas = 0.36 * moonSea(s, vec2(-0.3, -0.4), vec2(0.42, 0.36));
        seas = max(seas, 0.3 * moonSea(s, vec2(0.24, -0.34), vec2(0.27, 0.24)));
        seas = max(seas, 0.36 * moonSea(s, vec2(0.42, -0.02), vec2(0.32, 0.28)));
        seas = max(seas, 0.33 * moonSea(s, vec2(-0.62, 0.06), vec2(0.34, 0.52)));
        seas = max(seas, 0.26 * moonSea(s, vec2(-0.22, 0.42), vec2(0.36, 0.22)));
        seas = max(seas, 0.3 * moonSea(s, vec2(0.74, -0.3), vec2(0.15, 0.17)));
        seas = max(seas, 0.2 * moonSea(s, vec2(-0.05, -0.05), vec2(0.3, 0.16)));
        light += disc * (0.86 - 0.16 * r * r - seas * 0.8);
    }
    return uC[4] * light;
}

// New Year's Eve: a firework over the surface seen through the water. Each burst (x, y top-down,
// age in s, colour + seed in w) is a ring of 22 sparks that spread fast and slow, a short streak
// behind each head, sinking and twinkling out as they fade; a soft flash in the water round it,
// and the whole picture of it wavering as the surface moves. Off when every age is 0.
vec3 fireworks(vec2 uv) {
    vec3 acc = vec3(0.0);
    vec2 wave = 0.0035 * vec2(sin(uv.y * 64.0 + uTime * 2.3), sin(uv.x * 52.0 + uTime * 1.9));
    for (int i = 0; i < 3; i++) {
        vec4 b = uBurst[i];
        if (b.z <= 0.0 || b.z >= 3.2) continue;
        float age = b.z;
        vec2 d = (uv - b.xy) * vec2(uAspect, 1.0) + wave;
        // (the sparks fall as they burn out, and the ring stays clear of the top of the screen)
        d.y -= 0.018 * age * age;
        float r = length(d);
        float ring = 0.15 * (1.0 - exp(-age * 2.8));
        float w = 0.0036 + 0.0025 * age;
        float ci = floor(b.w);
        vec3 col = ci < 0.5 ? vec3(1.0, 0.78, 0.36) : ci < 1.5 ? vec3(1.0, 0.3, 0.72) : ci < 2.5 ? vec3(0.32, 0.88, 1.0) : vec3(0.86, 0.9, 1.0);
        // the flash in the water round it, gone from sight in under two seconds
        if (age < 1.9) acc += col * (exp(-r * r * 22.0) * 0.5 + exp(-r * r * 2.5) * 0.08) * exp(-age * 3.2);
        // No spark flies further than this: the nine tenths of the screen outside a burst skip the
        // work (every pixel of a 4K screen paid for three whole bursts from dusk on New Year's Eve)
        if (r > max(ring * 1.15 + 5.0 * w, 0.17)) continue;
        float seed = fract(b.w) * 61.0;
        // (more sparks with shorter trails, gold at the heart turning to the colour at the tips:
        // a few long-tailed sparks read as tadpoles among the fish, round 18; round 19 found
        // them even beads in two loops, so each spark now flies its own distance, burns at its
        // own brightness and draws a thin streak back toward the heart)
        float k = 30.0;
        float a = atan(d.y, d.x) / 6.2831853 * k;
        float ai = floor(a + 0.5);
        float h = fract(sin(mod(ai, k) * 12.9898 + seed) * 43758.5453);
        float h2 = fract(h * 7.31 + 0.17);
        float h3 = fract(h * 3.97 + 0.61);
        float rk = ring * (0.3 + 0.85 * h);
        float da = (a - ai + (h2 - 0.5) * 0.5) / k * 6.2831853 * max(r, 0.001);
        float dr = r - rk;
        float head = exp(-(dr * dr / (w * w * 3.2) + da * da / (w * w)));
        float len = rk * (0.35 + 0.35 * h3) * (0.6 + 0.4 * min(age * 1.6, 1.0));
        float tail = exp(-da * da / (w * w * 0.22)) * smoothstep(rk - len, rk, r) * step(r, rk) * 0.75;
        float bright = 0.55 + 0.75 * h2;
        float fade = exp(-age * 1.35) * smoothstep(0.0, 0.05, age);
        // late on the sparks crackle: each blinks on its own beat
        float blink = 1.0 - smoothstep(1.0, 1.6, age) * step(0.55, fract(sin(ai * 7.13 + seed + floor(uTime * 15.0)) * 43758.5453));
        vec3 hot = mix(vec3(1.0, 0.84, 0.5), col, smoothstep(0.2, 0.9, r / max(ring, 0.001)));
        acc += mix(hot, vec3(1.0), head * 0.35) * (head * 1.5 + tail) * bright * fade * blink;
        // the gold heart: a short hot flash where it bursts
        // (round 20: the 80 ms flash fell between frames; a warm heart lingers a little longer)
        acc += vec3(1.0, 0.86, 0.55) * (exp(-r * r * 1400.0) * exp(-age * 5.0) * 1.5 + exp(-r * r * 260.0) * exp(-age * 2.4) * 0.3);
    }
    return acc;
}
// Northern lights on a clear winter night, seen up through the surface: two curtains of green light
// with violet tops folding slowly along the top of the water, fine rays drifting along inside them,
// the whole picture of them broken by the waves; their light reaches a little way down into the water
vec3 aurora(vec2 uv) {
    // Nothing of it reaches below the upper half: those pixels skip the work (the SK3's GPU at 4K)
    if (uv.y > 0.58) return vec3(0.0);
    float t = uTime;
    vec2 p = uv + 0.005 * vec2(sin(uv.y * 47.0 + t * 1.6), sin(uv.x * 36.0 + t * 1.2));
    float x = p.x * uAspect;
    vec3 acc = vec3(0.0);
    for (int i = 0; i < 2; i++) {
        float fi = float(i);
        // the curtain's lower hem, folding and drifting; above it (toward the surface) its light,
        // a ribbon only so tall, the rays inside it of many heights
        float hem = 0.11 + 0.08 * fi + 0.06 * sin(x * (2.0 + 0.7 * fi) + t * (0.06 + 0.03 * fi) + fi * 2.3)
            + 0.035 * sin(x * (4.7 + 1.3 * fi) - t * 0.11 + fi * 1.7) + 0.02 * sin(x * 8.9 + t * 0.2 + fi * 4.1);
        float up = hem - p.y;
        float rays = 0.5 + 0.5 * sin(x * (31.0 + 11.0 * fi) + 2.4 * sin(x * 2.7 + t * 0.17 + fi) - t * (0.35 + 0.1 * fi));
        rays = 0.4 + 0.6 * rays * rays;
        // in lengths, not one band across the sky: some stretches bright, some gone
        float along = smoothstep(-0.35, 0.75, sin(x * (1.7 + 0.6 * fi) + t * (0.04 + 0.02 * fi) + fi * 3.0 + 0.8 * sin(x * 0.7 - t * 0.03)));
        // (its lower hem feathered over more of the water: round 32 saw a hard line along it)
        float on = smoothstep(-0.12, 0.012, up);
        float tall = 12.0 * (1.0 + 0.6 * sin(x * 7.3 + t * 0.13 + fi * 5.0));
        float green = on * exp(-max(up, 0.0) * tall);
        float violet = on * smoothstep(0.02, 0.07, up) * exp(-max(up - 0.06, 0.0) * 9.0);
        float w = (1.0 - 0.35 * fi) * along;
        acc += (vec3(0.22, 1.0, 0.6) * green * 0.9 + vec3(0.58, 0.32, 1.0) * violet * 0.5) * rays * w;
        // its light a little way into the water under it
        acc += vec3(0.1, 0.6, 0.42) * exp(-max(-up, 0.0) * 6.0) * 0.03 * w;
    }
    // up near the surface only
    return acc * (1.0 - smoothstep(0.3, 0.58, uv.y));
}
// Where [uv] (top down) lies in tile [i] of the depth atlas (16 x 25 tiles of 256 x 144), kept half
// a texel inside the tile so the next tile never bleeds in
vec2 depthUv(float i, vec2 uv) {
    vec2 cell = vec2(mod(i, 16.0), floor(i / 16.0));
    vec2 inTile = clamp(uv, vec2(0.5 / 256.0, 0.5 / 144.0), vec2(1.0 - 0.5 / 256.0, 1.0 - 0.5 / 144.0));
    return (cell + inTile) / vec2(16.0, 25.0);
}
void main() {
    vec2 s = gl_FragCoord.xy / uView;
    // The focus's ring: a few ripples spreading from the tile that took the focus, bending the film
    // as they pass (a shift of the film under them) and lit on their crests, fading as they go
    vec2 bend = vec2(0.0);
    float crest = 0.0;
    if (uRipple.w > 0.0) {
        vec2 d = (vec2(s.x, 1.0 - s.y) - uRipple.xy) * vec2(uView.x / uView.y, 1.0);
        float dist = length(d);
        float x = (dist - uRipple.z * 0.42) * 30.0;
        float wave = sin(x * 2.4) * exp(-x * x * 0.08) * exp(-uRipple.z * 1.7) * smoothstep(0.0, 0.08, uRipple.z) * uRipple.w;
        bend = d / max(dist, 0.0001) * wave * 0.006;
        crest = max(wave, 0.0);
    }
    vec3 c = texture2D(uTex, (uTexMatrix * vec4(vUv + vec2(bend.x, -bend.y), 0.0, 1.0)).xy).rgb;
    vec4 mo = texture2D(uMotes, s);
    // The look's motes (petals, fairy lights, plankton, snow) kept off the quiet clock's words,
    // feathered round them: round 33 saw a petal on the date and a light on the weather line
    if (uCalmK > 0.0) {
        vec2 q = vec2(s.x, 1.0 - s.y);
        vec2 past = max(max(uCalm.xy - q, q - uCalm.zw), 0.0);
        float away = smoothstep(0.0, 0.04, length(past * vec2(uView.x / uView.y, 1.0)));
        mo *= 1.0 - 0.88 * uCalmK * (1.0 - away);
    }
    float l = lum(c);
    float ll = lum(texture2D(uL16, s).rgb);
    float l32 = lum(texture2D(uL32, s).rgb);
    float halo = smoothstep(0.35, 0.9, l32);
    float wide = max(ll, l32);
    float sunMask = smoothstep(0.55, 0.9, l) * smoothstep(0.35, 0.8, ll);
    vec2 uv = vec2(vUv.x, 1.0 - vUv.y);
    // The deep water's centre leans with the sun, as the light does
    float deep = smoothstep(0.15, 0.95, length(vec2((uv.x - 0.53 - uN[13] * 0.06) * uAspect * 0.7, max(0.0, uv.y - 0.33) * 1.4)));
    // The colour travels down the light's shafts rather than sitting in rings round the core:
    // the ramp reads a brightness nudged along the angle from the sun
    float ang = atan(uv.x - 0.53 - uN[13] * 0.06, max(uv.y - 0.08, 0.02)) * 9.0 + uTime * 0.03;
    float l8 = lum(texture2D(uL8, s).rgb);
    float gr = clamp(mix(l, l8, 0.5) + (sin(ang) * 0.6 + sin(ang * 2.3 + 1.7) * 0.4) * 0.06 * smoothstep(0.3, 0.7, ll) * smoothstep(0.1, 0.3, uv.y), 0.0, 1.0);
    vec3 tint = mix(uC[0], uC[1], smoothstep(0.0, 0.45, gr));
    // (the bridge colour thins in the low water under the girl, where it read as a stain)
    tint = mix(tint, uC[2], smoothstep(0.4, 0.72, gr) * (1.0 - 0.5 * smoothstep(0.55, 0.8, uv.y)));
    tint = mix(tint, uC[3], smoothstep(0.68, 1.0, gr));
    tint = mix(tint, uC[4], sunMask * uN[1]);
    float T = pow(clamp(l, 0.0, 1.0), uN[5]) * uN[4];
    // The light itself: narrower, dimmer rays (rays > 1) or broader ones, leaning to the sun's side
    T = mix(T, pow(clamp(T, 0.0, 1.0), uN[12]), smoothstep(0.2, 0.75, ll));
    T *= clamp(1.0 + uN[13] * (uv.x - 0.5) * 2.2 * smoothstep(0.1, 0.6, ll), 0.4, 1.35);
    vec3 o = tint / max(lum(tint), 0.001) * T;
    // A soft shoulder per channel, so a saturated core keeps its rays instead of clipping flat
    o = mix(o, 0.7 + 0.3 * (1.0 - exp(-(o - 0.7) / 0.3)), step(0.7, o));
    o = mix(o, vec3(T), smoothstep(0.88, 1.0, T) * uN[0]);
    o += (c - l) * uN[6];
    o *= 1.0 + 0.6 * (l - ll);
    // Silhouettes inked against the lit water
    // (a shape darker than the water round it, the girl and the fish, in lit water)
    // (by difference against the wide water; by ratio at 1/8, for the fish inside the bright core)
    float ink = max(smoothstep(0.05, 0.18, wide - l) * smoothstep(0.3, 0.55, wide),
                    (1.0 - smoothstep(0.65, 0.85, l / max(l8, 0.05))) * smoothstep(0.55, 0.85, l8));
    o = mix(o, uC[0] * 0.6, clamp(uN[14] * ink * 1.2, 0.0, 1.0));
    // The neon rim: a glow in the water along the lit top of a dark shape
    float edge = mo.a * smoothstep(0.4, 0.65, l) * (1.0 - sunMask);
    vec3 rimGlow = uC[5] * edge * max(halo, 0.35) * uN[2] * 1.4;
    // Deeper water, toward the look's own shadow colour
    // (but never into a dark ring round the halo)
    o = mix(o, uC[0] * T, (1.0 - uN[3]) * deep * (1.0 - 0.6 * smoothstep(0.3, 0.6, l32)));
    // Neon in the deep: a faint wash in the far dark water, one colour from each side
    vec3 wash = mix(uC[5], uC[6], uv.x) * deep * (1.0 - smoothstep(0.3, 0.6, l)) * uN[15];
    o = 1.0 - (1.0 - clamp(o, 0.0, 1.0)) * (1.0 - clamp(wash, 0.0, 1.0));
    float gy = lum(o);
    o = clamp(gy + (o - gy) * uN[7], 0.0, 1.0);
    // Until its depth has come in (the first seconds of a glass): she who hangs in the light is inked
    // by the light round her, looked for a little way off on every side. Her dress stood a flat
    // bright blue in it otherwise, as the box woke and on a quiet Home (critic t11)
    if (uDepthAt.w < 1.0) {
        float around = max(max(lum(texture2D(uL32, s + vec2(0.04, 0.02)).rgb), lum(texture2D(uL32, s + vec2(-0.04, 0.02)).rgb)),
                           max(lum(texture2D(uL32, s + vec2(0.0, 0.09)).rgb), lum(texture2D(uL32, s + vec2(0.0, -0.05)).rgb)));
        float own = (1.0 - smoothstep(0.36, 0.5, l)) * smoothstep(0.2, 0.4, around - l) * (1.0 - uDepthAt.w);
        o = mix(o, vec3(lum(o)), own * 0.85);
        o = mix(o, uC[0] * 0.55, own * 0.95);
    }
    // The film in layers by its depth (tide.py layers): the near shapes (the whale, the girl, the
    // fish) inked and rimmed in the look's neon, the far water hazed into the look's deep colour
    float nearAll = 0.0;
    if (uDepthAt.w > 0.0) {
        vec4 dA = texture2D(uDepth, depthUv(uDepthAt.x, uv));
        vec2 dd = mix(dA.ra, texture2D(uDepth, depthUv(uDepthAt.y, uv)).ra, uDepthAt.z);
        // (w: the layers' strength, 1 once they have faded in)
        float near = smoothstep(0.45, 0.8, dd.x) * uDepthAt.w;
        nearAll = near;
        float farw = (1.0 - smoothstep(0.15, 0.55, dd.x)) * uDepthAt.w;
        // (the painting's own blue taken out of them first, and inked further in: round 20 saw a
        // bright blue core in the girl's dress, the edges inked but not the middle)
        // (round 21: a faint blue core still lit Golden's torso: greyer and inked deeper)
        o = mix(o, vec3(lum(o)), near * 0.85);
        o = mix(o, uC[0] * 0.55, clamp(near * smoothstep(0.25, 0.5, wide) * (0.6 + 0.4 * uN[14]) * 0.95, 0.0, 1.0));
        o = mix(o, uC[0] * min(T, 0.6) + uC[6] * uN[15], farw * (1.0 - uN[3]) * 0.5 * (1.0 - smoothstep(0.1, 0.32, wide)));
        // The rim only on the edges that face the light, as a lit edge would be: all the way round
        // it read as a white sticker outline on the whale (round 17), and its far side crossed
        // the tiles below like a scratch. Outward is down the depth's slope (from this frame alone)
        // (the slope is read only where there is a rim to light: most of the screen has none)
        // (fainter since round 18: a full-strength rim read as a cut-out stroke round the fish)
        // (round 19 still saw a crisp even stroke: fainter again, and lit by the square of how
        // squarely it faces the light, so it thins out along the contour instead of running round)
        // The water's edge glow never inside a near shape (tide.py layers; round 20)
        rimGlow *= 1.0 - 0.9 * near;
        float rimAmt = dd.y * uN[2] * 0.45 * uDepthAt.w;
        if (rimAmt > 0.004) {
            float d0 = dA.r;
            float dX = texture2D(uDepth, depthUv(uDepthAt.x, uv + vec2(2.0 / 256.0, 0.0))).r;
            float dY = texture2D(uDepth, depthUv(uDepthAt.x, uv + vec2(0.0, 2.0 / 144.0))).r;
            vec2 slope = vec2(dX - d0, dY - d0);
            vec2 toLight = vec2(0.53 - uv.x, (0.33 - uv.y) * 0.5625);
            float facing = dot(-slope, toLight) / max(length(slope) * length(toLight), 0.0001);
            float lf = smoothstep(0.15, 0.9, facing);
            float lit = length(slope) > 0.0001 ? 0.02 + 0.98 * lf * lf : 0.25;
            rimGlow += uC[5] * rimAmt * lit;
        }
    }
    // The rim after the deep water and the grade, so it stays neon
    o = 1.0 - (1.0 - o) * (1.0 - clamp(rimGlow, 0.0, 1.0));
    if (uN[8] > 0.0) {
        float where = max(smoothstep(0.45, 0.8, uv.y), smoothstep(0.22, 0.42, abs(uv.x - 0.53)));
        float pl = mo.r * 2.0 * where * (1.0 - 0.85 * sunMask) * uN[8];
        // Cyan cores, a blue bloom round them; or at Christmas warm fairy lights, amber round a gold-white core
        float core = smoothstep(0.12, 0.5, pl);
        vec3 pc = mix(vec3(0.102, 0.549, 1.0), vec3(0.235, 1.0, 0.847), core);
        vec3 fairy = mix(vec3(1.0, 0.478, 0.102), vec3(1.0, 0.902, 0.659), core);
        // Christmas only (lights at full, New Year's at .55): out at the sides the blooms turn red
        // or green, cell by cell, round the same gold-white cores (tide.py's twin)
        float xmas = smoothstep(0.8, 1.0, uN[16]);
        if (xmas > 0.0) {
            float xcell = floor(uv.x * 9.0) * 12.9898 + floor(uv.y * 5.0) * 78.233;
            vec3 xtint = fract(sin(xcell) * 43758.5453) > 0.5 ? vec3(1.0, 0.231, 0.231) : vec3(0.231, 0.878, 0.478);
            float xside = smoothstep(0.24, 0.44, abs(uv.x - 0.53)) * xmas;
            fairy = mix(fairy, mix(xtint, vec3(1.0, 0.902, 0.659), smoothstep(0.25, 0.6, pl)), xside);
        }
        pc = mix(pc, fairy, uN[16]);
        o = 1.0 - (1.0 - o) * (1.0 - clamp(pc * pl, 0.0, 1.0));
    }
    if (uN[9] > 0.0 && uN[10] <= 0.0) {
        float sn = clamp(mo.g * 2.0, 0.0, 1.0) * (1.0 - 0.7 * smoothstep(0.4, 0.8, ll)) * uN[9];
        o = mix(o, vec3(0.863, 0.910, 0.941), clamp(sn, 0.0, 1.0) * 0.85);
    }
    if (uN[10] > 0.0) {
        float pt = clamp(mo.b * 2.0 * uN[10], 0.0, 1.0);
        // Pale at the base, pink at the tip; against the sun lit through, with a deeper edge
        vec3 petal = mix(vec3(1.0, 0.769, 0.855), vec3(1.0, 0.435, 0.659), clamp(mo.g * 2.0, 0.0, 1.0));
        // against the sun: backlit, a dark plum shape in the light
        petal = mix(petal, vec3(0.416, 0.184, 0.306), sunMask * 0.7);
        o = mix(o, petal, pt * 0.8);
    }
    vec3 outC = mix(c, clamp(o, 0.0, 1.0), uN[11]);
    // The ring's crests catch the look's light, a little more where the water is dark
    outC += crest * 0.065 * mix(vec3(1.0), uC[5], 0.4) * (1.0 - 0.6 * smoothstep(0.3, 0.7, l));
    if (uN[18] > 0.0) {
        vec3 au = aurora(uv) * uN[18] * (1.0 - 0.6 * smoothstep(0.45, 0.85, l));
        outC = 1.0 - (1.0 - clamp(outC, 0.0, 1.0)) * (1.0 - clamp(au, 0.0, 1.0));
    }
    if (uN[19] > 0.0) {
        // behind the girl and the fish: kept off what is dark in the film itself (she stands
        // black in it), and only a little less where the film is brightest
        // (and behind the near shapes: round 21 saw it wash the girl's head into a grey smear)
        vec3 mb = moonBeam(uv) * uN[19] * (1.0 - 0.94 * nearAll);
        outC = 1.0 - (1.0 - clamp(outC, 0.0, 1.0)) * (1.0 - clamp(mb, 0.0, 1.0));
    }
    if (uN[17] > 0.0) {
        vec3 fw = fireworks(uv) * uN[17] * (1.0 - 0.5 * smoothstep(0.5, 0.9, l));
        outC = 1.0 - (1.0 - clamp(outC, 0.0, 1.0)) * (1.0 - clamp(fw, 0.0, 1.0));
    }
    // Under a strong look (the holiday's red and gold, golden hour) the film's soft gradients came
    // out in steps of colour at 8 bits a channel (round 32): a pixel's worth of noise, fixed to the
    // screen, breaks the steps up without being seen
    float dz = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    outC += (dz - 0.5) * (1.5 / 255.0);
    gl_FragColor = vec4(clamp(outC, 0.0, 1.0), 1.0);
}"""

        // One texel of a pane's light: uWhich 0 = side (xy, 0.5 + 0.5 * dir) and brightness, 1 = colour
        private const val FS_LIGHT = """
precision highp float;
uniform sampler2D uWide;
uniform vec2 uOut;
uniform vec4 uRect;
uniform float uWhich;
vec3 wide(vec2 px) {
    return texture2D(uWide, vec2(px.x / uOut.x, 1.0 - px.y / uOut.y)).rgb;
}
// Where the light comes from: the film around the pane, very soft, looked at in eight
// directions. xy = towards the light (screen pixels, y down), z = how bright, rgb out = its colour
vec3 lightCol;
vec3 light(vec2 c, vec2 hs) {
    float reach = max(hs.x, hs.y) * 0.9 + 60.0;
    vec2 sum = vec2(0.0);
    vec3 tint = vec3(0.0);
    float total = 0.0;
    float top = 0.0;
    for (int i = 0; i < 8; i++) {
        float a = float(i) * 0.7853982;
        vec2 dir = vec2(cos(a), sin(a));
        vec2 at = clamp(c + dir * (hs + reach), vec2(1.0), uOut - 1.0);
        vec3 f = wide(at);
        float l = dot(f, vec3(0.299, 0.587, 0.114));
        float w = l * l;
        sum += dir * w;
        tint += f * w;
        total += w;
        top = max(top, l);
    }
    lightCol = total > 1e-4 ? tint / total : vec3(1.0);
    // Toward white, so the light tints the glass rather than paints it
    lightCol = mix(vec3(1.0), lightCol / max(max(lightCol.r, max(lightCol.g, lightCol.b)), 1e-3), 0.32);
    // How sure the film is about a side: an even film keeps the light from the top left
    float sure = clamp(length(sum) / max(total, 1e-4) * 2.2, 0.0, 1.0);
    vec2 dflt = normalize(vec2(-0.6, -0.8));
    vec2 L = sure > 0.0 ? normalize(mix(dflt, normalize(sum + 1e-5), 0.75 * sure)) : dflt;
    return vec3(L, top);
}
void main() {
    vec2 hs = uRect.zw * 0.5;
    vec3 lt = light(uRect.xy + hs, hs);
    gl_FragColor = uWhich < 0.5 ? vec4(lt.xy * 0.5 + 0.5, lt.z, 1.0) : vec4(lightCol, 1.0);
}"""

        private const val FS_EASE = """
precision mediump float;
uniform sampler2D uPrev;
uniform sampler2D uNow;
uniform float uRate;
varying vec2 vUv;
void main() {
    gl_FragColor = mix(texture2D(uPrev, vUv), texture2D(uNow, vUv), uRate);
}"""

        // A target stretched onto the screen as it is (the relit film drawn smaller)
        private const val FS_COPY = """
precision mediump float;
uniform sampler2D uTex;
varying vec2 vUv;
void main() {
    gl_FragColor = texture2D(uTex, vUv);
}"""

        // Dual Kawase down-sample: the centre and four diagonal neighbours
        private const val FS_DOWN = """
precision mediump float;
uniform sampler2D uTex;
uniform vec2 uHalf;
varying vec2 vUv;
void main() {
    vec4 s = texture2D(uTex, vUv) * 4.0;
    s += texture2D(uTex, vUv - uHalf);
    s += texture2D(uTex, vUv + uHalf);
    s += texture2D(uTex, vUv + vec2(uHalf.x, -uHalf.y));
    s += texture2D(uTex, vUv - vec2(uHalf.x, -uHalf.y));
    gl_FragColor = s / 8.0;
}"""

        // Dual Kawase up-sample: a ring of eight taps
        private const val FS_UP = """
precision mediump float;
uniform sampler2D uTex;
uniform vec2 uHalf;
varying vec2 vUv;
void main() {
    vec4 s = texture2D(uTex, vUv + vec2(-uHalf.x * 2.0, 0.0));
    s += texture2D(uTex, vUv + vec2(-uHalf.x, uHalf.y)) * 2.0;
    s += texture2D(uTex, vUv + vec2(0.0, uHalf.y * 2.0));
    s += texture2D(uTex, vUv + vec2(uHalf.x, uHalf.y)) * 2.0;
    s += texture2D(uTex, vUv + vec2(uHalf.x * 2.0, 0.0));
    s += texture2D(uTex, vUv + vec2(uHalf.x, -uHalf.y)) * 2.0;
    s += texture2D(uTex, vUv + vec2(0.0, -uHalf.y * 2.0));
    s += texture2D(uTex, vUv + vec2(-uHalf.x, -uHalf.y)) * 2.0;
    gl_FragColor = s / 12.0;
}"""

        // One pane: rounded-box distance, a lens near the rim, colour split at the very edge.
        // uShape.x = corner radius in px, uShape.y = kind (0 liquid, 1 frost, 2 menu panel)
        private const val FS_PANE = """
precision highp float;
uniform sampler2D uBlur;
uniform sampler2D uSharp;
uniform vec2 uOut;
uniform vec4 uRect;
uniform vec2 uShape;
uniform sampler2D uWide;
uniform float uPass;
uniform float uLift;
uniform sampler2D uLight;
uniform float uSlot;
uniform float uFade;
// How far in from either edge of the screen the glass melts away (0: it doesn't)
uniform float uEdge;
// A row's trailing fade, in screen pixels: gone from x to y as the row's words are (y <= x: none)
uniform vec2 uTrail;
float trail(float x) {
    if (uTrail.y <= uTrail.x) return 1.0;
    return 1.0 - smoothstep(uTrail.x, uTrail.x + (uTrail.y - uTrail.x) * 0.82, x);
}
// Screen pixel -> the pane's own pixel, and the pane's own size + its scale on the screen
uniform mat3 uInv;
uniform vec3 uLocal;
// The weather outside on the pane in focus: 1 rain, 2 frost (0 none), how far it has come,
// how far it is wiped off again, and the way the focus went ([GlassWeather])
uniform vec4 uWet;
uniform vec2 uWay;
float box(vec2 p, vec2 hs, float r) {
    vec2 q = abs(p) - hs + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}
vec3 soft(vec2 px) {
    return texture2D(uBlur, vec2(px.x / uOut.x, 1.0 - px.y / uOut.y)).rgb;
}
vec3 sharp(vec2 px) {
    return texture2D(uSharp, vec2(px.x / uOut.x, 1.0 - px.y / uOut.y)).rgb;
}
// Liquid glass's face: the quarter-size film gently softened, four bilinear taps 1.25 of its
// texels out on the diagonals (a smooth tent). The 1/8 step it showed before, stretched eight
// times, drew its blocks as streaks over a sharp film (Adrian, 2026-12-25: "inte så bra ut").
vec3 calm(vec2 px) {
    vec2 uv = vec2(px.x / uOut.x, 1.0 - px.y / uOut.y);
    vec2 t = 5.0 / uOut;
    return 0.25 * (texture2D(uSharp, uv + vec2(-t.x, -t.y)).rgb + texture2D(uSharp, uv + vec2(t.x, -t.y)).rgb
        + texture2D(uSharp, uv + vec2(-t.x, t.y)).rgb + texture2D(uSharp, uv + vec2(t.x, t.y)).rgb);
}
vec3 wide(vec2 px) {
    return texture2D(uWide, vec2(px.x / uOut.x, 1.0 - px.y / uOut.y)).rgb;
}
// The light round this pane, worked out once per frame by FS_LIGHT
vec3 lightCol;
vec3 light() {
    if (uSlot < 0.0) {
        lightCol = vec3(1.0);
        return vec3(normalize(vec2(-0.6, -0.8)), 0.4);
    }
    vec4 a = texture2D(uLight, vec2((uSlot * 2.0 + 0.5) / 64.0, 0.5));
    vec4 b = texture2D(uLight, vec2((uSlot * 2.0 + 1.5) / 64.0, 0.5));
    lightCol = b.rgb;
    return vec3(normalize(a.xy * 2.0 - 1.0 + 1e-5), a.z);
}
vec4 hash4(vec2 p) {
    vec4 q = fract(vec4(p.xyx, p.y) * vec4(0.1031, 0.1030, 0.0973, 0.1099));
    q += dot(q, q.wzxy + 33.33);
    return fract((q.xxyz + q.yzzw) * q.zywx);
}
float noise(vec2 p) {
    vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash4(i).x, hash4(i + vec2(1.0, 0.0)).x, f.x), mix(hash4(i + vec2(0.0, 1.0)).x, hash4(i + vec2(1.0, 1.0)).x, f.x), f.y);
}
// Rain: a dozen drops to a tile, each large enough to be seen as one (round 67 read two layers of
// small ones as brown dust): a lens that gathers the light above it into its foot
vec3 drops(vec3 col, vec2 at, vec2 px, vec2 hp, float c, float grown) {
    vec2 q = at + 900.0;
    vec2 id = floor(q / c);
    // (no two tiles wet alike)
    vec4 h = hash4(id + 17.0 + uWet.w);
    if (h.w < 0.08) return col;
    float g = smoothstep(h.z * 0.8, h.z * 0.8 + 0.3, grown * 1.12);
    // (from across a room: round 70 could hardly find them)
    float rad = (0.085 + 0.115 * h.y * h.y) * (0.35 + 0.65 * g);
    if (g < 0.02) return col;
    vec2 v = fract(q / c) - 0.5 - (h.xy - 0.5) * 0.44;
    // (none cut by the rim: a drop there would have run into it)
    vec2 mid = abs(at - v * c);
    if (mid.x > hp.x - rad * c * 1.7 || mid.y > hp.y - rad * c * 1.7) return col;
    // a drop hangs: its foot rounder than its head, no two quite alike
    v.x *= 1.0 + 0.42 * clamp(-v.y / rad, -0.25, 1.0) * (0.35 + 0.65 * h.x);
    v.y *= 0.88;
    vec2 n = v / rad;
    float l = length(n);
    float aa = 1.5 / (rad * c);
    // its shade on the glass under it, soft and the picture's own colour
    col *= 1.0 - 0.20 * g * (1.0 - smoothstep(0.75, 1.5, length(n - vec2(0.0, 0.24))));
    float in1 = (1.0 - smoothstep(1.0 - aa, 1.0 + aa, l)) * smoothstep(0.0, 0.25, g);
    if (in1 <= 0.0) return col;
    // what is behind, upside down and from wider about than the drop itself
    vec3 lens = mix(sharp(px - n * rad * c * 5.0), col, 0.35);
    float bulk = l * l;
    // the light gathered at the foot, a crescent just inside its edge; the head a little darker
    float foot = smoothstep(0.15, 0.95, n.y) * smoothstep(0.35, 0.86, l) * (1.0 - smoothstep(0.9, 1.02, l));
    float head = smoothstep(0.1, 1.0, -n.y) * bulk;
    vec3 sky = mix(vec3(0.78, 0.90, 1.0), normalize(lens + 0.02) * 1.4, 0.35);
    lens = lens * (1.04 - 0.34 * head) + sky * (0.05 + 0.10 * (0.5 + 0.5 * n.y));
    lens += sky * 0.62 * foot;
    lens += 0.85 * (1.0 - smoothstep(0.06, 0.20, length((n - vec2(-0.34, -0.46)) * vec2(1.0, 1.35))));
    return mix(col, lens, in1);
}
// One that grew too heavy and ran: down the pane as the rain goes on, its way left clear behind it
// and broken into beads, and it comes to hang near the foot
vec3 runs(vec3 col, vec2 at, vec2 px, vec2 hp, float o, float side, float grown) {
    vec4 h = hash4(vec2(side * 3.0 + 31.0, uWet.w + 5.0));
    // (one on some tiles, two on others)
    if (side > 0.0 && h.w < 0.4) return col;
    float go = smoothstep(0.22 + 0.25 * h.x, 0.72 + 0.28 * h.y, grown);
    if (go <= 0.0) return col;
    float top = -hp.y * (0.80 - 0.25 * h.z);
    float head = mix(top, hp.y * (0.42 + 0.34 * h.w), go);
    float bendy = sin(at.y / (17.0 * o) + h.x * 6.0) * 2.2 * o;
    vec2 v = vec2(at.x - side * hp.x * (0.70 + 0.14 * h.y) - bendy, at.y - head);
    float r = (6.0 + 2.6 * h.z) * o;
    // the way it came: narrow above, as wide as the drop where it meets it
    float up = clamp((at.y - top) / max(head - top, 1.0), 0.0, 1.0);
    float wide = r * (0.22 + 0.58 * up * up);
    float in0 = (1.0 - smoothstep(wide - 1.2, wide + 1.2, abs(v.x))) * step(top, at.y) * step(v.y, 0.0) * smoothstep(0.0, 0.25, up);
    if (in0 > 0.0) {
        float x = v.x / max(wide, 1.0);
        vec3 way = sharp(px + vec2(-x * 9.0 * o, 0.0)) * 1.06 + 0.05;
        way += vec3(0.78, 0.90, 1.0) * (0.34 * smoothstep(0.35, 0.95, -x) + 0.10 * smoothstep(0.4, 1.0, x));
        col = mix(col, way, in0 * 0.85);
    }
    vec2 n = vec2(v.x, v.y * 0.84 + (v.y < 0.0 ? -v.y * 0.16 : 0.0)) / r;
    float l = length(n);
    col *= 1.0 - 0.22 * (1.0 - smoothstep(0.75, 1.5, length(n - vec2(0.0, 0.24))));
    float in1 = 1.0 - smoothstep(1.0 - 1.5 / r, 1.0 + 1.5 / r, l);
    if (in1 > 0.0) {
        vec3 lens = mix(sharp(px - n * r * 5.0), col, 0.3) * (1.05 - 0.3 * smoothstep(0.1, 1.0, -n.y) * l * l);
        lens += vec3(0.78, 0.90, 1.0) * (0.10 + 0.62 * smoothstep(0.15, 0.95, n.y) * smoothstep(0.35, 0.86, l) * (1.0 - smoothstep(0.9, 1.02, l)));
        lens += 0.9 * (1.0 - smoothstep(0.06, 0.22, length((n - vec2(-0.34, -0.46)) * vec2(1.0, 1.35))));
        col = mix(col, lens, in1);
    }
    return col;
}
vec3 weather(vec3 col, vec2 at, vec2 px, vec2 hp, float d) {
    float o = uOut.y / 1080.0;
    if (uWet.x < 1.5) {
        // Wiped off the way the focus went: a line over the pane, the drops behind it gone
        float u = dot(at / hp, uWay);
        if (uWet.z > 0.0 && u < mix(-1.45, 1.45, uWet.z) + 0.1 * (noise(at / (14.0 * o)) - 0.5)) return col;
        col = drops(col, at, px, hp, 70.0 * o, uWet.y);
        return at.x < 0.0 ? runs(col, at, px, hp, o, -1.0, uWet.y) : runs(col, at, px, hp, o, 1.0, uWet.y);
    }
    // Frost: ice in from the rim, furthest in at the corners, grown in feathers along their way in
    float e = -d / min(hp.x, hp.y);
    vec2 c = abs(at) / hp;
    float corner = smoothstep(0.5, 1.0, c.x) * smoothstep(0.2, 1.0, c.y);
    vec2 in1 = at - sign(at) * hp;
    float a = atan(abs(in1.y), abs(in1.x) + 0.01);
    float big = noise(at / (30.0 * o) + 40.0);
    float mid = noise(at / (11.0 * o) + 80.0 + big * 2.0);
    float feather = 1.0 - abs(2.0 * noise(vec2(a * 11.0 + big * 1.5, length(in1) / (70.0 * o))) - 1.0);
    float vein = 1.0 - abs(2.0 * noise(at / (6.5 * o) + mid * 3.0) - 1.0);
    float reach = uWet.y * (0.05 + 0.20 * big * mid + 1.05 * corner * (0.25 + 0.75 * feather * feather) * (0.5 + 0.5 * big));
    float m = 1.0 - smoothstep(0.0, reach + 0.015, e);
    float ice = m * (0.45 + 0.40 * vein * vein + 0.5 * corner * feather * feather * feather + 0.25 * m);
    vec3 white = mix(soft(px), vec3(0.80, 0.91, 1.0), 0.86);
    return mix(col, white, clamp(ice, 0.0, 1.0) * 0.92 * smoothstep(0.0, 0.25, uWet.y) * (1.0 - uWet.z));
}
void main() {
    vec2 px = vec2(gl_FragCoord.x, uOut.y - gl_FragCoord.y);
    // The shape is worked out in the pane's own plane, so a scaled, leaned pane is exact
    vec3 hq = uInv * vec3(px, 1.0);
    vec2 lp = hq.xy / hq.z;
    float s = uLocal.z;
    vec2 hs = uLocal.xy * 0.5;
    vec2 p = lp - hs;
    float r = min(uShape.x / s, min(hs.x, hs.y));
    // Distances in screen pixels
    float d = box(p, hs, r) * s;
    float kind = uShape.y;
    if (uPass < 0.5) {
        // The shadow: soft, a little away from the light, darker the brighter that light is
        if (d < -1.0) discard;
        vec3 lt = light();
        // A pane in focus stands higher: its shadow falls further, wider and softer
        float m = clamp(min(hs.x, hs.y) * s * 0.32, 6.0, 46.0) * (kind > 1.5 ? 1.5 : 1.0) * (1.0 + 0.6 * uLift);
        float sd = box(p + lt.xy * m * (0.35 + 0.5 * uLift) / s, hs, r) * s;
        float k = (kind > 1.5 ? 0.26 : 0.16) * (0.55 + 0.6 * lt.z) * (1.0 + 0.4 * uLift);
        float a = k * exp(-max(sd, 0.0) / (m * 0.42)) * clamp(d + 1.0, 0.0, 1.0);
        if (uEdge > 0.0) a *= smoothstep(uEdge * 0.2, uEdge, px.x) * (1.0 - smoothstep(uOut.x - uEdge, uOut.x - uEdge * 0.2, px.x));
        a *= trail(px.x);
        if (a < 0.003) discard;
        gl_FragColor = vec4(0.0, 0.0, 0.0, a * uFade);
        return;
    }
    float alpha = clamp(0.5 - d, 0.0, 1.0);
    if (alpha <= 0.0) discard;
    vec2 eps = vec2(1.0, 0.0);
    vec2 n = normalize(vec2(box(p + eps.xy, hs, r) - box(p - eps.xy, hs, r),
                            box(p + eps.yx, hs, r) - box(p - eps.yx, hs, r)) + 1e-5);
    float thick = clamp(min(hs.x, hs.y) * s * 0.45, 6.0, 64.0);
    // 1 at the rim, 0 a lens-thickness inside
    float rim = clamp(1.0 + d / thick, 0.0, 1.0);
    float bend = kind < 0.5 ? rim * rim * thick * 0.55 : rim * rim * thick * 0.15;
    vec2 q = px - n * bend;
    vec3 col;
    if (kind < 0.5) {
        col = mix(calm(q), soft(q), 0.65);
        // Near the rim the lens bends what is really behind, sharp and split a little into its
        // colours, as thick glass does
        float split = rim * rim * rim * 2.5;
        vec3 edge = vec3(sharp(q - n * split).r, sharp(q).g, sharp(q + n * split).b);
        col = mix(col, edge, rim * rim * rim * 0.5);
    } else {
        col = soft(q);
    }
    // A touch more colour and light than the film, as glass gathers it
    float luma = dot(col, vec3(0.299, 0.587, 0.114));
    col = mix(vec3(luma), col, kind < 0.5 ? 1.5 : 1.18);
    if (kind > 1.5) {
        col = col * 0.62;
    } else if (kind > 0.5) {
        col = col * 0.92 + 0.035;
    } else {
        // Liquid glass tones itself to what is behind: what is bright is brought down toward
        // 0.6 keeping its colour (a bright film dimmed by a plain factor went grey), so white
        // writing on it stays clear, and a dark film lifted a touch so the pane still reads
        float l2 = max(dot(col, vec3(0.299, 0.587, 0.114)), 1e-3);
        float tone = mix(l2 + 0.02, 0.4 + (l2 - 0.4) * 0.45, step(0.4, l2));
        col *= tone / l2;
        // and over a bright one it leans to a deep shade of the film's own colour round it (the
        // night sea's blue on Deep Blue, a dark amber on a sunset, slate under a grey sky), so the
        // white writing keeps its contrast without a blue-grey wash that belongs to no other film
        vec3 w = wide(q);
        vec3 deep = 0.3 * w / max(max(w.r, max(w.g, w.b)), 0.02);
        col = mix(col, deep, 0.24 * smoothstep(0.45, 0.85, luma));
        // and the body of the glass: its top catching the room's light, its foot a shade deeper
        float yy = clamp(p.y / hs.y, -1.0, 1.0);
        col += vec3(0.05 * (0.5 - 0.5 * yy) - 0.03 * (0.5 + 0.5 * yy));
    }
    // The glass's own thickness catching light just inside the rim, and the light from the top
    // left caught along that edge (strongest at the corner), with a fainter bounce opposite
    col += vec3(0.05) * pow(rim, 3.0);
    // The light comes from where the film is bright, in its colour, and moves with it
    vec3 lt = light();
    vec2 L = lt.xy;
    float bright = smoothstep(0.08, 0.85, lt.z);
    float facing = dot(p / max(hs.x, hs.y), L);
    if (kind < 1.5) {
        float edge = pow(rim, 4.0);
        float spec = (0.32 + 0.38 * bright) * pow(max(dot(n, L), 0.0), 6.0) * edge
            + (0.06 + 0.06 * bright) * pow(max(dot(n, -L), 0.0), 6.0) * edge;
        col += lightCol * spec * (1.0 + 0.5 * uLift);
        // The face a shade lighter on the side toward the light
        col += lightCol * (0.028 * bright * (0.5 + 0.5 * facing));
    } else {
        // Dark panels: no gloss, a low glow along the rim that faces the light, as smoked glass
        float glow = pow(rim, 2.0) * pow(max(dot(n, L), 0.0), 2.0);
        col += lightCol * (0.05 + 0.10 * bright) * glow;
        col += lightCol * (0.018 * bright * (0.5 + 0.5 * facing));
    }
    if (uWet.x > 0.5) col = weather(col, p * s, px, hs * s, d);
    if (uEdge > 0.0) alpha *= smoothstep(uEdge * 0.2, uEdge, px.x) * (1.0 - smoothstep(uOut.x - uEdge, uOut.x - uEdge * 0.2, px.x));
    alpha *= trail(px.x);
    gl_FragColor = vec4(clamp(col, 0.0, 1.0), alpha * uFade);
}"""
    }
}
