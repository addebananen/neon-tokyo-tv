package com.lumera.app.launcher

import android.os.Build
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Neon Tokyo OS: the sheets that fill the screen over Home and aren't Home's own state (a game's
 * options); Home blurs under them as it does under Settings ([homeVeil]).
 */
internal object HomeSheets {
    var open by mutableIntStateOf(0)

    /** Bumped when Home changes under a sheet (a look tried in the welcome): its still is taken again at once. */
    var changed by mutableIntStateOf(0)
        private set

    fun touch() {
        changed++
    }

    /**
     * Sheets that want Home blurred live, not as a still, while they show (the welcome's looks:
     * Home behind changes with every card, and run 50475872597's stills all held the first look).
     */
    var live by mutableIntStateOf(0)
        internal set

    /**
     * True while a full sheet blurs Home: Home's own painting (and the hour's still) is drawn
     * under it then, even where the film shows on the glass, as only what Home draws itself is
     * blurred into the light (round 28/29: the film on its own surface left the light near black
     * under the profiles and the controller test).
     */
    var veiled by mutableStateOf(false)
        internal set

    /** How many frames Home has drawn on its way out of a sheet's light: a sheet waits for the first (written as it draws, read by [Leaving]). */
    @Volatile
    var drawn = 0
        internal set

    /**
     * An arrow came to Home since a sheet was told to leave ([Leaving]): the focus is where that took it, and
     * is not put back on what opened the sheet (Back and Left at once: the panel, gone a moment later, took the
     * focus back to its own card, and OK opened the same one again; run 1131).
     */
    var walked = false
        internal set

    /** A key on its way to Home. */
    fun key(event: android.view.KeyEvent) {
        if (event.action == android.view.KeyEvent.ACTION_DOWN && event.keyCode in android.view.KeyEvent.KEYCODE_DPAD_UP..android.view.KeyEvent.KEYCODE_DPAD_RIGHT) walked = true
    }

    /** Pages that are the film itself (the sky's): Home's rows, clock and glass step off it whole, and nothing is blurred. */
    var clear by mutableIntStateOf(0)
        internal set

    /** ...and have gone half of the way or more. */
    var cleared by mutableStateOf(false)
        internal set

    /** Home's own words have stepped half back or more: a sheet's can come without the two being read at once. */
    var hushed by mutableStateOf(false)
        internal set
}

/** How far Home's own tiles and words step back under a full sheet (what is left is blurred into light). */
internal const val UiUnderSheet = 0.86f

/** How far the light still covers Home in the very frame a sheet has gone from. */
internal const val HomeThere = 0.66f

/** Keeps Home blurred live under the sheet for as long as this is composed. */
@Composable
internal fun KeepsHomeLive() {
    DisposableEffect(Unit) {
        HomeSheets.live += 1
        android.util.Log.i("HomeVeil", "live while it changes")
        onDispose { HomeSheets.live -= 1 }
    }
}

/** Takes all of Home off its film for as long as it is composed. */
@Composable
internal fun ClearsHome() {
    DisposableEffect(Unit) {
        HomeSheets.clear += 1
        android.util.Log.i("HomeVeil", "the film alone")
        onDispose { HomeSheets.clear -= 1 }
    }
}

/** Marks a full-screen sheet as open over Home for as long as it is composed. */
@Composable
internal fun VeilsHome() {
    DisposableEffect(Unit) {
        HomeSheets.open += 1
        android.util.Log.i("HomeVeil", "sheets open: ${HomeSheets.open}")
        onDispose { HomeSheets.open -= 1 }
    }
}

/**
 * A sheet of Home's own on its way out. It is seen off over a Home that is there: the light is told
 * to go at once and the keys are Home's again, but the sheet's window stays, fading, until Home has
 * drawn itself (taken away first, the frame between held nothing but the blur, round 68 and h18).
 */
@androidx.compose.runtime.Stable
internal class Leaving {
    var on by mutableStateOf(false)
        private set
    internal val fade = androidx.compose.animation.core.Animatable(1f)
    /** How much of the sheet is still there. Read it where it is drawn. */
    val left: Float get() = fade.value
    internal var window: android.view.Window? = null

    fun go() {
        if (on) return
        on = true
        HomeSheets.walked = false
        runCatching { window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) }
    }
}

/** The way out of the panel one stands in, for its own buttons. */
internal val LocalLeave = androidx.compose.runtime.staticCompositionLocalOf<Leaving?> { null }

/** What "Done" does: the same way out as Back, where the panel has one. */
@Composable
internal fun leaveOr(close: () -> Unit): () -> Unit = LocalLeave.current?.let { l -> { l.go() } } ?: close

/** Veils Home while it is composed, and calls [gone] once a [Leaving] sheet has been seen off. */
@Composable
internal fun rememberLeaving(/** A page over the film alone: there is no light to lift first. */ clear: Boolean = false, gone: () -> Unit): Leaving {
    val l = remember { Leaving() }
    val done by androidx.compose.runtime.rememberUpdatedState(gone)
    if (!l.on) { if (clear) ClearsHome() else VeilsHome() }
    LaunchedEffect(l.on) {
        if (!l.on) return@LaunchedEffect
        val from = HomeSheets.drawn
        if (!clear) withTimeoutOrNull(700L) { while (HomeSheets.drawn == from) androidx.compose.runtime.withFrameNanos { } }
        l.fade.animateTo(0f, androidx.compose.animation.core.tween(130))
        done()
    }
    return l
}

/** Stills said in the log so far (the first few only). */
private var stillsTold = 0

/**
 * Neon Tokyo OS: takes Home's quarter as a still without the main thread waiting for it to be
 * drawn. The quarter is recorded into a surface of its own (an [android.media.ImageReader]'s) and
 * handed over as soon as the RenderThread has the frame; the picture itself is drawn after, on
 * the RenderThread, while main goes on, and comes back as a GPU picture ([Bitmap.wrapHardwareBuffer],
 * nothing read back). [GraphicsLayer.toImageBitmap] instead drew it whole while main waited
 * (HardwareRenderer.createHardwareBitmap): 955-1801 ms a still on the CI's 4K emulator, a hitch
 * with keys queued each time a full sheet settled (the speed critic, round 7). Kept while sheets
 * come and go, let go a while after the last one ([LetGoMs]): making and ending one each waits
 * for the RenderThread too.
 */
@androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
private class StillTaker(val width: Int, val height: Int) {
    private val reader = android.media.ImageReader.newInstance(
        width, height, android.graphics.PixelFormat.RGBA_8888, 2,
        android.hardware.HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or android.hardware.HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
    )
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    // The picture behind the still last taken: kept by the reader (so it is not drawn over) until
    // the next one is taken, when Home has been blurred live for a while and no still shows
    private var shown: android.media.Image? = null
    /** How long main was held by the last one: the sync of its frame, not its drawing. */
    var heldMs = 0L
        private set

    // The surface's own renderer is made by its first lock, and made and ended with a wait for the
    // RenderThread each time: done on a thread of its own, with one empty frame, so the main
    // thread never waits on it (the games thread's run 51354669153: main held 6.2 s in
    // nCreateProxy as a sheet settled, and the sheet's close was drawn that much late)
    private val warmed = kotlinx.coroutines.CompletableDeferred<Unit>()

    init {
        stillWork.execute {
            runCatching {
                val surface = reader.surface
                val canvas = surface.lockHardwareCanvas()
                try {
                    canvas.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR)
                } finally {
                    surface.unlockCanvasAndPost(canvas)
                }
                // (its empty picture taken out of the reader, so a still never comes out empty)
                val until = android.os.SystemClock.uptimeMillis() + 60_000L
                while (android.os.SystemClock.uptimeMillis() < until) {
                    val got = runCatching { reader.acquireLatestImage() }.getOrNull()
                    if (got != null) { got.close(); break }
                    Thread.sleep(16)
                }
            }
            warmed.complete(Unit)
        }
    }

    suspend fun take(layer: GraphicsLayer, density: Density, dir: LayoutDirection): ImageBitmap? {
        shown?.close()
        shown = null
        withTimeoutOrNull(10_000L) { warmed.await() } ?: return null
        val image = withTimeoutOrNull(5_000L) {
            suspendCancellableCoroutine<android.media.Image?> { cont ->
                reader.setOnImageAvailableListener({ r ->
                    val got = runCatching { r.acquireLatestImage() }.getOrNull()
                    if (cont.isActive) cont.resume(got) else got?.close()
                }, main)
                val t0 = android.os.SystemClock.uptimeMillis()
                val surface = reader.surface
                val canvas = surface.lockHardwareCanvas()
                try {
                    canvas.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR)
                    CanvasDrawScope().draw(density, dir, androidx.compose.ui.graphics.Canvas(canvas), Size(width.toFloat(), height.toFloat())) {
                        drawLayer(layer)
                    }
                } finally {
                    surface.unlockCanvasAndPost(canvas)
                }
                heldMs = android.os.SystemClock.uptimeMillis() - t0
            }
        } ?: return null
        val buffer = image.hardwareBuffer
        val bitmap = buffer?.let { android.graphics.Bitmap.wrapHardwareBuffer(it, android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB)) }
        buffer?.close()
        if (bitmap == null) {
            image.close()
            return null
        }
        shown = image
        return bitmap.asImageBitmap()
    }

    fun close() {
        reader.setOnImageAvailableListener(null, null)
        shown?.close()
        shown = null
        // (after its warm-up, on the same thread: ending the surface's renderer waits for the
        // RenderThread too)
        stillWork.execute { runCatching { reader.close() } }
    }
}

/** The still taker's own thread: its surface's renderer made and ended there, never on main. */
private val stillWork by lazy {
    java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "veil-still").apply { isDaemon = true } }
}

/** How long a still's surface is kept after the last sheet over Home has gone. */
private const val LetGoMs = 30_000L

/** How soon after a sheet has settled Home's light is kept as a still, and how often it is taken again. */
private const val StillAfterMs = 320L
// (Home under the blur changes little on its own: a still is not cheap to take (a 4K blur drawn
// live for two frames, then read back on the main thread), and a change told through
// [HomeSheets.touch] shows at once anyway. In the OS a still is taken again only then (the speed
// critic: every 4 s under an open Settings one took 5.9 s on the emulator, round 4, and once a
// minute one still took 8.7 s, round 5); elsewhere once a minute)
private const val StillEveryMs = 60_000L
// (long enough for a look's picture to be read and Home to cross into it)
private const val StillLiveMs = 1600L

/**
 * Neon Tokyo OS: Home under a sheet that fills the screen (Settings, the welcome, the Motion
 * panel, a game's options), drawn as soft light: blurred well past reading, its colours kept
 * deep, so it shines through the sheet and not a word of it competes with the sheet's own.
 * The blur is worked at a quarter of the screen's size and drawn back up. Once the sheet has
 * settled, Home is kept as a still at that size, taken again when Home says it changed (a look
 * picked in the welcome comes through; outside the OS also every [StillEveryMs]): the blur then has one unchanging picture to work, which
 * the box draws once and keeps, rather than all of Home blurred again each frame under a sheet
 * whose own focus has to move smoothly. [amount] 0..1 crosses from Home as it is to the blurred
 * light (live while it crosses); at 0 Home is drawn untouched. Before Android 12 (no blur) Home
 * steps back into the dark.
 */
@Composable
internal fun Modifier.homeVeil(amount: () -> Float, radius: Dp = 44.dp): Modifier {
    val sharp = rememberGraphicsLayer()
    // Home at a quarter of its size, sharp: what the blur works and what a still is taken of
    val quarter = rememberGraphicsLayer()
    val light = rememberGraphicsLayer()
    val fade = rememberGraphicsLayer()
    // Home at no strength, still in the window's own drawing while its still is shown: the box
    // brings a drawing up to date only for what is in the window, so without it the next still
    // would be of Home as it was when the still began
    val keep = rememberGraphicsLayer()
    val blurs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val still = remember { mutableStateOf<ImageBitmap?>(null) }
    // The still [light] holds now (it is recorded again only when a new one comes)
    val held = remember { arrayOfNulls<ImageBitmap>(1) }
    val now by rememberUpdatedState(amount)
    val density = LocalDensity.current
    val dir = LocalLayoutDirection.current
    // (the OS's still taker, Android 10 on: see [StillTaker])
    val taker = remember { arrayOfNulls<Any>(1) }
    if (blurs) {
        DisposableEffect(Unit) {
            onDispose {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) (taker[0] as? StillTaker)?.close()
                taker[0] = null
            }
        }
        LaunchedEffect(quarter) {
            snapshotFlow { now() >= 1f }.distinctUntilChanged().collectLatest { settled ->
                if (!settled) {
                    // (the still is the light all the way out: blurring Home anew for each frame of
                    // its way back is what made the sheet's blur stand there alone, round 68)
                    snapshotFlow { now() <= 0f }.first { it }
                    still.value = null
                    if (taker[0] != null) {
                        delay(LetGoMs)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) (taker[0] as? StillTaker)?.close()
                        taker[0] = null
                    }
                    return@collectLatest
                }
                delay(StillAfterMs)
                // (the OS's own still, never the old one drawn on main: Home stays live when the
                // taker can't, tried again a few times, the speed critic, round 8)
                val own = com.lumera.app.os.NeonOs.active && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                var misses = 0
                while (true) {
                    // Home blurred live for a frame or two first: only then is the quarter in the
                    // window's own drawing and brought up to date, so the still is of Home as it is
                    // (run 50468350707: a look tried in the welcome changed Home, and the stills
                    // taken after it every few seconds all held the look before)
                    if (still.value != null) {
                        still.value = null
                        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                    }
                    val t0 = android.os.SystemClock.uptimeMillis()
                    var mainMs = -1L
                    val q = quarter.size
                    val took = if (own && q.width > 0 && q.height > 0) {
                        val t = (taker[0] as? StillTaker)?.takeIf { it.width == q.width && it.height == q.height }
                            ?: runCatching { StillTaker(q.width, q.height) }.getOrNull()?.also {
                                (taker[0] as? StillTaker)?.close()
                                taker[0] = it
                            }
                        t?.let { taking -> runCatching { taking.take(quarter, density, dir) }.getOrNull()?.also { mainMs = taking.heldMs } }
                    } else null
                    if (own && took == null && misses < 3) {
                        misses++
                        android.util.Log.w("HomeVeil", "still not taken ($misses), Home stays live")
                        delay(2_000L)
                        continue
                    }
                    (if (own) took else runCatching { quarter.toImageBitmap() }.getOrNull())?.let {
                        still.value = it
                        // (the first few said, for the CI: are stills taken, how long they take,
                        // and how long the main thread waited for one)
                        if (stillsTold < 12) {
                            stillsTold++
                            val main = if (mainMs >= 0) "main held $mainMs ms" else "drawn on main"
                            android.util.Log.i("HomeVeil", "still ${it.width}x${it.height} in ${android.os.SystemClock.uptimeMillis() - t0} ms ($main)")
                        }
                    }
                    // Again after a while, or soon after Home is told it changed (a look tried in
                    // the welcome, round 27: Home behind seemed not to follow for a second or more)
                    val seen = HomeSheets.changed
                    val told = if (com.lumera.app.os.NeonOs.active) snapshotFlow { HomeSheets.changed }.first { it != seen }
                    else withTimeoutOrNull(StillEveryMs) { snapshotFlow { HomeSheets.changed }.first { it != seen } }
                    if (told != null) {
                        // Home blurred live again for a moment while it changes, so the change
                        // shows as it happens (round 28: a still taken again still held the look
                        // before), then kept as a still of the new Home
                        still.value = null
                        delay(StillLiveMs)
                    }
                }
            }
        }
    }
    return this.drawWithContent {
        val v = amount().coerceIn(0f, 1f)
        if (v <= 0f) {
            drawContent()
            return@drawWithContent
        }
        sharp.record { this@drawWithContent.drawContent() }
        if (!blurs) {
            fade.record { drawLayer(sharp) }
            fade.alpha = 1f - 0.86f * v
            drawLayer(fade)
            return@drawWithContent
        }
        val w = size.width
        val h = size.height
        val sw = (w / 4f).toInt().coerceAtLeast(1)
        val sh = (h / 4f).toInt().coerceAtLeast(1)
        if (light.renderEffect == null) {
            val r = radius.toPx() / 4f
            light.renderEffect = BlurEffect(r, r, TileMode.Clamp)
            // (a blur greys what it mixes: the light keeps its colour a little deeper and leans a
            // touch toward the sea's own blue, so its brightest part never reads as grey: round 34
            // measured the glow under Settings at saturation 0.08. Only a touch: at 1.8 and a
            // strong blue lean Home's navy (35,80,119) came through as cobalt (2,44,152), round 38)
            light.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply {
                setToSaturation(1.2f)
                timesAssign(ColorMatrix().apply { setToScale(0.95f, 0.98f, 1.03f, 1f) })
            })
        }
        quarter.record(IntSize(sw, sh)) {
            scale(sw / w, sh / h, pivot = Offset.Zero) { drawLayer(sharp) }
        }
        // (live, never a still, while a sheet asks for it: the welcome's looks)
        val img = if (HomeSheets.live == 0) still.value else null
        if (img != null && img.width == sw && img.height == sh) {
            if (held[0] !== img) {
                held[0] = img
                light.record(IntSize(sw, sh)) { drawImage(img) }
            }
            if (v >= 1f) {
                keep.record(IntSize(sw, sh)) { drawLayer(quarter) }
                keep.alpha = 0f
                // (and off the screen: on a slow frame its alpha came after it, a small sharp Home in the corner; visual critic 18)
                translate(-2f * sw, 0f) { drawLayer(keep) }
            }
        } else {
            held[0] = null
            light.record(IntSize(sw, sh)) { drawLayer(quarter) }
        }
        // Home whole, and its light over it: the cross never shows the film through a thinned Home,
        // and no layer as large as the screen has to be faded
        if (v < 1f) { HomeSheets.drawn += 1; drawLayer(sharp) }
        light.alpha = v
        scale(w / sw, h / sh, pivot = Offset.Zero) { drawLayer(light) }
    }
}

/**
 * A sheet's own window over Home. The system's blur behind it is NOT asked for: under a full sheet
 * Home draws its own picture over the film's surface ([HomeSheets.veiled]) and [homeVeil] blurs
 * all of it already, so the system's blur only blurred that light again, at a cost every frame,
 * over the whole 4K screen. On the CI's emulator (cross-window blur on) it also drew a checked
 * pattern over Home (round 33's "moiré") and stood with the sheet's own words missing for
 * seconds (run 50468350707: game options, Home in contrast, Accessibility). Said once, for the CI.
 */
private var blurTold = false

@Suppress("UNUSED_PARAMETER")
internal fun blurBehind(window: android.view.Window?, radius: Float) {
    if (window == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || blurTold) return
    runCatching {
        val wm = window.context.getSystemService(android.view.WindowManager::class.java) ?: return
        blurTold = true
        android.util.Log.i("HomeVeil", "cross-window blur ${if (wm.isCrossWindowBlurEnabled) "on" else "off"} (left to homeVeil)")
    }
}

