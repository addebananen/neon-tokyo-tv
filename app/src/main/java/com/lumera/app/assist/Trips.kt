package com.lumera.app.assist

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.lumera.app.launcher.AnyGame
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsAccess
import com.lumera.app.overlay.GameHold
import com.lumera.app.overlay.NeonOverlayService
import com.lumera.app.overlay.OverlayWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the next screen is brought in as: its own picture over all of the glass, or a [mark] (a box, an icon) on its colour. */
internal class Cloth(val picture: ImageBitmap?, val mark: ImageBitmap?, val tint: Color)

/**
 * The whole-screen journeys of the one who answers ([BuddyTrip]): it leaves the island, brings the
 * next screen's picture in over the old one, and what was asked for opens under it meanwhile. When
 * that has drawn, the picture melts into it; nobody sees anything load. It takes no key and no
 * focus, and a film or a game never waits for it longer than the picture needs to cover the glass.
 * With Reduce motion there are none. Main thread only.
 */
internal object Trips {
    private const val TAG = "NeonAssist"
    private const val LONGEST_MS = 4_000L
    /** A film's page says itself when it stands ([arrived]); this long is waited for it. */
    private const val PAGE_MS = 8_000L
    /** It stands there, pleased, for this long once it is all there. */
    private const val STAYS = 0.34f
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var window: OverlayWindow? = null
    private var trip: BuddyTrip? = null
    private var openedAt = 0L
    private var held = false
    @Volatile private var ready = false
    // (by the clock, not by frames: whatever the screen is busy with, no picture is left standing)
    private val atAll = Runnable { if (window != null) { Log.i(TAG, "taken away"); end() } }
    private val tooLong = Runnable { Log.i(TAG, "nothing came under the picture"); ready = true; main.postDelayed(atAll, 1_500L) }

    val up get() = window != null

    /**
     * Sets off with [cloth] and comes back once what was asked for may open: false where there is
     * no journey (it opens as usual then). [game]: its picture is kept over the glass until it has drawn.
     */
    suspend fun go(c: Context, kind: TripKind, tint: Color, game: AnyGame? = null, cloth: suspend () -> Cloth?): Boolean {
        val service = NeonOverlayService.current ?: return false
        if (!NeonOs.active || OsAccess.still || up) return false
        val buddy = Island.leaves() ?: Buddy(Island.voice.kin()).also { b -> repeat(40) { b.step(1 / 60f) } }
        val t = BuddyTrip(kind, buddy, tint)
        val m = c.resources.displayMetrics
        val from = Island.at ?: Offset(m.widthPixels / 2f, 47f * m.density)
        held = false; ready = false; openedAt = 0L
        var w: OverlayWindow? = null
        w = OverlayWindow(service, OverlayWindow.FULL, exitMs = 60L, fullScreen = true, align = Alignment.TopStart) { TripUi(t, from) { if (window === w) end() } }
        // (no window to travel in: it is home again at once, not away for good)
        if (!w.show()) { Island.back(); return false }
        window = w; trip = t
        BuddySounds.play(c, Island.voice, kind)
        Assist.sets()
        Log.i(TAG, "brings it in: ${kind.name}")
        scope.launch {
            val x = runCatching { withContext(Dispatchers.IO) { cloth() } }.getOrNull() ?: return@launch
            if (trip !== t) return@launch
            t.wears(x)
            // (what opens slowly is a game: its picture, just where the journey leaves it, stands until it has drawn)
            val p = x.picture
            if (game != null && p != null && (game.pc != null || game.classic != null)) {
                val k = maxOf(m.widthPixels.toFloat() / p.width, m.heightPixels.toFloat() / p.height) * BuddyTrip.LARGER
                val at = Rect(Offset((m.widthPixels - p.width * k) / 2, (m.heightPixels - p.height * k) / 2), androidx.compose.ui.geometry.Size(p.width * k, p.height * k))
                val wait = ((kind.covers - t.s) * 1000).toLong().coerceAtLeast(0L)
                main.postDelayed({ if (window === w) { held = GameHold.over(GameHold.Look(p, at, sharp = false, late = false) { Canvas(Modifier.fillMaxSize()) { t.frame.intValue; t.rider(this, RADIUS.toPx()) } }, game.classic); if (held) ready = true } }, wait)
            }
        }
        main.removeCallbacks(tooLong)
        main.postDelayed(tooLong, (if (kind == TripKind.Film) PAGE_MS else LONGEST_MS) + (kind.opens * 1000).toLong())
        delay((kind.opens * 1000).toLong())
        openedAt = SystemClock.uptimeMillis()
        return true
    }

    /** A window came forward: the picture goes as soon as it has had time to draw. */
    fun front(pkg: String, className: String?) {
        if (window == null || openedAt == 0L || ready || className?.endsWith("Activity") != true && pkg == NeonOverlayService.current?.packageName) return
        Log.i(TAG, "it stands under the picture: ${SystemClock.uptimeMillis() - openedAt} ms")
        // (a film's page is a window long before it is a page: it tells of itself, and is only waited out should it not)
        if (trip?.kind == TripKind.Film) return
        main.postDelayed({ ready = true }, 260L)
    }

    /** What was asked for is a page of the app that is in front already: no window comes forward to tell of it. */
    fun same() { if (window != null && !ready && trip?.kind != TripKind.Film) main.postDelayed({ ready = true }, 700L) }

    /** The film's page has its picture and its words up. */
    fun arrived() { if (window != null && openedAt != 0L && !ready && trip?.kind == TripKind.Film) { Log.i(TAG, "the page is up: ${SystemClock.uptimeMillis() - openedAt} ms"); main.postDelayed({ ready = true }, 380L) } }

    /** It could not be opened after all. */
    fun drop() { ready = true; trip?.let { if (it.left < 0f) it.left = 0f } }

    private fun end() {
        main.removeCallbacks(tooLong); main.removeCallbacks(atAll)
        val w = window ?: return
        window = null; trip = null
        w.hide()
        Assist.landed()
    }

    @Composable
    private fun TripUi(t: BuddyTrip, from: Offset, over: () -> Unit) {
        LaunchedEffect(t) {
            var last = withFrameNanos { it }
            while (t.left < BuddyTrip.GONE) {
                withFrameNanos { now ->
                    // (a slow frame is caught up with, but never leaps over the whole of it)
                    val dt = ((now - last) / 1e9f).coerceIn(0f, 0.1f); last = now
                    if (stands == null || t.s < stands!!) t.step(dt)
                    if (t.left < 0f && ready && t.s > t.kind.covers + STAYS) t.left = 0f
                    t.frame.intValue++
                }
            }
            over()
        }
        Canvas(Modifier.fillMaxSize()) { t.frame.intValue; t.draw(this, from, RADIUS.toPx()) }
    }

    /** For the pictures: it stops [stands] seconds in. */
    private var stands: Float? = null
    internal fun pretend(c: Context, kind: TripKind, at: Float, cloth: suspend () -> Cloth?) { stands = at; main.postDelayed({ main.removeCallbacks(tooLong) }, 3_000L); scope.launch { go(c, kind, Color(0xFF3A5BA0), cloth = cloth) } }
    internal fun pretendOver() { stands = null; drop(); trip?.left = BuddyTrip.GONE }

    val RADIUS = 27.dp

    // ── what it brings ──

    suspend fun picture(c: Context, url: String): ImageBitmap? = ((c.imageLoader.execute(ImageRequest.Builder(c).data(url).size(1920, 1080).precision(coil.size.Precision.INEXACT).crossfade(false).build()) as? SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.asImageBitmap()

    /** [b] as what it is: wide enough to fill the glass, or a thing of its own on its own colour. */
    fun of(b: ImageBitmap): Cloth = Cloth(b.takeIf { it.width >= 600 && it.width > it.height * 1.3f }, b.takeIf { it.width < 600 || it.width <= it.height * 1.3f }, mean(b))

    /** The colour most of it has. */
    private fun mean(b: ImageBitmap): Color = runCatching {
        val s = b.asAndroidBitmap().let { if (it.config == android.graphics.Bitmap.Config.HARDWARE) it.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else it }.let { android.graphics.Bitmap.createScaledBitmap(it, 12, 12, true) }
        var r = 0f; var g = 0f; var l = 0f; var n = 0.001f
        for (x in 0 until 12) for (y in 0 until 12) { val p = s.getPixel(x, y); val a = (p ushr 24) / 255f; val cr = (p shr 16 and 255) / 255f; val cg = (p shr 8 and 255) / 255f; val cb = (p and 255) / 255f; val w = a * (0.05f + maxOf(cr, cg, cb) - minOf(cr, cg, cb)); r += cr * w; g += cg * w; l += cb * w; n += w }
        Color((r / n).coerceIn(0f, 1f), (g / n).coerceIn(0f, 1f), (l / n).coerceIn(0f, 1f))
    }.getOrDefault(Color(0xFF2A4480))
}
