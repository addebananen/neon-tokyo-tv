package com.lumera.app.launcher

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lumera.app.album.AlbumActivity
import com.lumera.app.album.AlbumCollage
import com.lumera.app.album.AlbumRead
import com.lumera.app.album.Photo
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OneBack
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSounds
import com.lumera.app.remote_input.phone.PhoneRemote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Neon Tokyo OS: the pictures of everyone in the room on one table. Each phone has a side of the TV
 * and a colour of its own; what it sends slides in from there as paper prints, on top of the others'.
 * Once nobody has sent anything for a while they find their places by themselves, a collage over the
 * whole screen with every picture whole. One more sent and they are prints again, with it among them.
 */
internal object PhotoTable {
    /** A picture on the table and the phone it came from. */
    @Stable
    class Laid(val photo: Photo, val seat: Int, /** Its place on the table, its own as long as it lies there. */ val slot: Int, /** Who sent it, as they call themselves on their phone; empty when they don't. */ val name: String = "") {
        var small by mutableStateOf<ImageBitmap?>(null)
        var large by mutableStateOf<ImageBitmap?>(null)
        /** 0 beyond its phone's side of the screen, 1 on the table. */
        val come = Animatable(0f)
        /** 0 held up in the middle for everyone to see, 1 in its own place on the table. */
        val down = Animatable(0f)
        val pic get() = large ?: small
    }

    /** What lies there, the last on top (main thread). */
    val laid = mutableStateListOf<Laid>()
    /** One more for each that comes, so the table knows it isn't quiet. */
    var beat by mutableIntStateOf(0)
        private set
    /** The table is what the TV shows, or is just coming up. */
    @Volatile var open = false
        internal set
    @Volatile private var asked = 0L
    @Volatile internal var stands = false

    /** The most that lie there at once: a collage of more has stamps in it. */
    const val MOST = 9

    private val main by lazy { Handler(Looper.getMainLooper()) }

    /**
     * [photo] from the phone at [seat] on the table. False when the TV shows something else than Home:
     * nobody's film is laid over, the picture is in the album all the same.
     */
    fun lay(context: Context, photo: Photo, seat: Int, name: String = ""): Boolean {
        synchronized(this) {
            if (open && !stands && SystemClock.uptimeMillis() - asked > 20_000) open = false
            if (!open) {
                if (!PhotoArrival.home) { Log.i(TAG, "not laid: Home is not in front"); return false }
                open = true
                asked = SystemClock.uptimeMillis()
                main.post {
                    runCatching { context.startActivity(Intent(context, PhotoTableActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { Log.w(TAG, "the table didn't open: ${it.message}"); left() }
                }
            }
        }
        main.post {
            // (the same one sent again is laid on top again)
            laid.removeAll { it.photo.id == photo.id }
            while (laid.size >= MOST) laid.removeAt(0)
            laid.add(Laid(photo, seat, (0 until MOST).first { k -> laid.none { it.slot == k } }, name))
            beat++
            Log.i(TAG, "laid ${photo.w}x${photo.h} from seat $seat, ${laid.size} there")
        }
        return true
    }

    internal fun left() { open = false; stands = false; laid.clear(); PhoneRemote.fieldChanged() }

    // ---- Where things lie (pure) ----

    /** The side a seat sits at, as a direction from the table's middle: below, left, right, above, then the corners. */
    fun side(seat: Int): Offset = when (seat % 6) {
        0 -> Offset(0f, 1f)
        1 -> Offset(-1f, 0.15f)
        2 -> Offset(1f, 0.15f)
        3 -> Offset(0f, -1f)
        4 -> Offset(-0.9f, 0.9f)
        else -> Offset(0.9f, 0.9f)
    }

    class Spot(val middle: Offset, val lean: Float)

    /** Where print [i] of a [w] x [h] table lies: round the middle outwards, a little towards who sent it. */
    fun spot(i: Int, seat: Int, w: Float, h: Float): Spot {
        val turn = i * 2.39996f + 0.6f
        // (none quite in the middle: five prints there lay on each other's faces, run 1017)
        val out = 0.42f + 0.58f * sqrt(i / MOST.toFloat())
        val s = side(seat)
        val x = w * (0.5f + cos(turn) * out * 0.33f + s.x * 0.035f)
        val y = h * (0.475f + sin(turn) * out * 0.27f + s.y * 0.03f)
        val lean = ((i * 47 + seat * 29) % 13 - 6) * 1.15f
        return Spot(Offset(x, y), if (kotlin.math.abs(lean) < 1.2f) 2.2f else lean)
    }

    /** A print's picture on a [w] x [h] table, in the picture's own shape. */
    fun size(photo: Photo, w: Float, h: Float): Size {
        val k = min(1f, min(w * 0.29f / photo.w, h * 0.42f / photo.h))
        return Size(photo.w * k, photo.h * k)
    }

    /**
     * Every one of [photos] with a place of its own: a collage over the whole screen where there is one,
     * else rows with air round them. None is drawn larger than it is. Of the collages found the one
     * where the last sent stands largest is taken: it is the one everybody waits to see.
     */
    fun places(photos: List<Photo>, w: Float, h: Float, gap: Float, rnd: java.util.Random = java.util.Random(7)): List<Rect> {
        val n = photos.size
        if (n == 0) return emptyList()
        if (n > 1) (0 until 5).mapNotNull {
            AlbumCollage.find(photos, n, n, w, h, gap, false, rnd, 800)?.let { (l, chosen) ->
                val at = chosen.withIndex().associate { (i, p) -> p.id to l.rects[i] }
                photos.map { p -> at.getValue(p.id).let { Rect(it[0], it[1], it[2], it[3]) } }
            }
        }.maxByOrNull { it.last().width * it.last().height }?.let { return it }
        if (n == 1 && photos[0].let { it.w >= w && it.h >= h && kotlin.math.abs(it.aspect / (w / h) - 1f) < 0.08f }) return listOf(Rect(0f, 0f, w, h))
        return rows(photos, w, h, gap * 3f)
    }

    /** In rows of one height each, as large as the screen and their own pixels allow, in the middle. */
    private fun rows(photos: List<Photo>, w: Float, h: Float, gap: Float): List<Rect> {
        val n = photos.size
        val roomW = w * 0.88f
        val roomH = h * 0.86f
        var best: List<Rect> = emptyList()
        var most = -1f
        for (count in 1..min(3, n)) {
            val per = (n + count - 1) / count
            val lines = photos.chunked(per)
            // (each row as high as its pictures let it, all of them brought down together to fit)
            val tall = lines.map { l -> min(l.minOf { it.h }.toFloat(), (roomW - gap * (l.size - 1)) / l.sumOf { it.aspect.toDouble() }.toFloat()) }
            val k = min(1f, (roomH - gap * (lines.size - 1)) / tall.sum())
            val out = ArrayList<Rect>()
            var y = (h - tall.sum() * k - gap * (lines.size - 1)) / 2
            lines.forEachIndexed { r, l ->
                val rh = tall[r] * k
                var x = (w - l.sumOf { (it.aspect * rh).toDouble() }.toFloat() - gap * (l.size - 1)) / 2
                l.forEach { p -> out += Rect(x, y, x + p.aspect * rh, y + rh); x += p.aspect * rh + gap }
                y += rh + gap
            }
            val area = out.minOf { it.width * it.height } + out.sumOf { (it.width * it.height).toDouble() }.toFloat() * 0.2f
            if (area > most) { most = area; best = out }
        }
        return best
    }

    internal const val TAG = "PhotoTable"
}

class PhotoTableActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!NeonOs.active || !PhotoTable.open) { finish(); return }
        PhotoTable.open = true
        PhotoTable.stands = true
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, 0)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { Table(onQuiet = { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }) }
        PhoneRemote.fieldChanged()
        Log.i(PhotoTable.TAG, "the table is up")
    }

    // (left for another app or for Home, it is cleared: what lay there is in the album)
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) { if (!isFinishing) finish(); if (PhotoTable.stands) PhotoTable.left() } }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    private var mine = 0

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        OneBack.begins(this, event)
        val ok = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
        val back = event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE
        if (!ok && !back) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) { mine = event.keyCode; OsSounds.play(if (ok) OsSounds.Kind.Select else OsSounds.Kind.Back, claim = true) }
        // (as it is let go of: a release left over would press what stands behind)
        if (event.action == KeyEvent.ACTION_UP && mine == event.keyCode) { mine = 0; if (ok) AlbumActivity.open(this, "photos"); finish() }
        return true
    }
}

private val Night = Color(0xFF070B16)
private val NightEdge = Color(0xFF03050A)
private val Paper = Color(0xFFF4F1EA)

/** How long nobody has sent anything before the prints find their places. */
private const val QUIET_MS = 3_000L

@Composable
private fun Table(onQuiet: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(NightEdge)) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val laid = PhotoTable.laid
        val still = OsAccess.still
        // 0 prints on the table, 1 the collage; and their owners' colours on it, which go once it has been seen
        val order = remember { Animatable(0f) }
        val marks = remember { Animatable(0f) }
        var places by remember { mutableStateOf<Map<String, Rect>>(emptyMap()) }
        var told by remember { mutableStateOf(true) }

        // Each phone's light at its own side, there as long as something of its lies on the table
        val seats = laid.map { it.seat % SeatColours.size }.distinct()
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.radialGradient(listOf(Night, NightEdge), center, size.width * 0.62f)) })
        for (seat in SeatColours.indices) key(seat) {
            val on = animateFloatAsState(if (seat in seats) 1f else 0f, tween(900), label = "seat")
            // (its strength in the light itself: each as a layer of its own was up to six screens of
            // 4K laid on one another in every frame of a move; speed critic, round 29)
            Box(
                Modifier.fillMaxSize().drawWithCache {
                    val s = PhotoTable.side(seat)
                    val middle = Offset(size.width * (0.5f + s.x * 0.52f), size.height * (0.5f + s.y * 0.56f))
                    val c = SeatColours[seat]
                    val light = Brush.radialGradient(0f to c.copy(alpha = 0.34f), 0.35f to c.copy(alpha = 0.13f), 1f to Color.Transparent, center = middle, radius = size.width * 0.36f)
                    onDrawBehind {
                        val lit = on.value * (1f - order.value * 0.85f)
                        if (lit > 0f) drawRect(light, alpha = lit)
                    }
                }
            )
        }

        for (one in laid) key(one) {
            LaunchedEffect(Unit) {
                val s = PhotoTable.size(one.photo, w, h)
                one.small = read(one.photo, s.width * SHOWN, s.height * SHOWN)
                if (still) one.come.snapTo(1f) else one.come.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 90f))
                // (held up a moment, or until the next one comes; then laid down among the others)
                withTimeoutOrNull(1_500) { snapshotFlow { laid.lastOrNull() }.first { it !== one } }
                if (still) one.down.snapTo(1f) else one.down.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
            }
        }

        LaunchedEffect(PhotoTable.beat) {
            told = true
            coroutineScope {
                launch { marks.animateTo(0f, tween(250)) }
                if (order.value > 0f) launch { if (still) order.snapTo(0f) else order.animateTo(0f, tween(720, easing = FastOutSlowInEasing)) }
            }
            delay(QUIET_MS)
            val now = laid.toList()
            if (now.isEmpty()) return@LaunchedEffect
            val gap = w * 0.0036f
            val found = withContext(Dispatchers.Default) { PhotoTable.places(now.map { it.photo }, w, h, gap) }
            // (each read for the place it is to stand in before any of them moves)
            coroutineScope {
                now.mapIndexed { i, one ->
                    async {
                        val r = found[i]
                        val rw = max(r.width, r.height * one.photo.aspect)
                        read(one.photo, rw, rw / one.photo.aspect)?.let { one.large = it }
                    }
                }.awaitAll()
            }
            places = now.withIndex().associate { (i, one) -> one.photo.id to found[i] }
            Log.i(PhotoTable.TAG, "in place: ${now.size} pictures${if (found.sumOf { (it.width * it.height).toDouble() } > w * h * 0.9) ", over the whole screen" else ", in rows"}")
            launch { marks.animateTo(1f, tween(1_300, easing = LinearEasing)) }
            if (still) order.snapTo(1f) else order.animateTo(1f, tween(1_500, easing = LinearEasing))
            delay(5_000)
            launch { marks.animateTo(0f, tween(1_600)) }
            told = false
            // (a TV nobody looks at any more may rest)
            delay(20 * 60_000L)
            onQuiet()
        }

        // The names, once for each: on the paper's foot, and white in the picture's corner
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val names = remember(laid.map { it.name }.distinct(), w) {
            laid.map { it.name }.distinct().filter { it.isNotEmpty() }.associateWith { n ->
                measurer.measure(n, TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = with(density) { (w * 0.0125f).toSp() }), maxLines = 1)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val n = laid.size
            laid.forEachIndexed { i, one -> print(one, i, n, w, h, places[one.photo.id], order.value, marks.value, names[one.name]) }
        }

        val hint by animateFloatAsState(if (told) 1f else 0f, tween(500), label = "hint")
        Row(
            // (at the top: the names stand at the pictures' feet, and it lay on one, run 1029)
            Modifier.align(Alignment.TopCenter).padding(top = 26.dp).graphicsLayer { alpha = hint }
                .background(Color(0xCC060C1C), RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            SheetHint("OK", "All in the album")
            SheetHint("Back", "Home")
        }
    }
}

private suspend fun read(photo: Photo, w: Float, h: Float): ImageBitmap? = withContext(Dispatchers.IO) {
    val k = min(1f, max(w / photo.w, h / photo.h))
    val b: Bitmap? = AlbumRead.picture(photo, (photo.w * k).roundToInt().coerceAtLeast(1), (photo.h * k).roundToInt().coerceAtLeast(1))
    b?.asImageBitmap()
}

/** One picture where it is now: on its way in, a print on the table, or in its place in the collage. */
private fun DrawScope.print(one: PhotoTable.Laid, i: Int, n: Int, w: Float, h: Float, place: Rect?, order: Float, marks: Float, name: TextLayoutResult?) {
    val pic = one.pic ?: return
    val come = one.come.value
    val spot = PhotoTable.spot(one.slot, one.seat, w, h)
    val down = one.down.value
    val small = PhotoTable.size(one.photo, w, h).let { it * lerp(min(SHOWN, one.photo.w / it.width).coerceAtLeast(1f), 1f, down) }
    val side = PhotoTable.side(one.seat)
    // (one after another into place, the undermost first: they are never all on the move at once)
    val from = if (n <= 1) 0f else 0.34f * i / (n - 1)
    val m = if (place == null) 0f else FastOutSlowInEasing.transform(((order - from) / 0.66f).coerceIn(0f, 1f))
    val far = 1f - come
    val x = lerp(lerp(w * 0.5f + side.x * w * 0.02f, spot.middle.x, down) + side.x * w * 0.75f * far, place?.center?.x ?: 0f, m)
    val y = lerp(lerp(h * 0.46f, spot.middle.y, down) + side.y * h * 0.95f * far, place?.center?.y ?: 0f, m)
    val pw = lerp(small.width, place?.width ?: 0f, m)
    val ph = lerp(small.height, place?.height ?: 0f, m)
    val lean = (spot.lean * lerp(0.4f, 1f, down) + far * (if (side.x < 0f || side.x == 0f && i % 2 == 0) -24f else 24f)) * (1f - m)
    val paper = (1f - m * 2.6f).coerceIn(0f, 1f)
    val edge = w * 0.0047f
    val foot = edge * 4.7f
    val colour = SeatColours[one.seat % SeatColours.size]
    withTransform({ translate(x, y); rotate(lean, Offset.Zero) }) {
        val l = -pw / 2
        val t = -ph / 2
        // Lifted while it moves: its shadow is a few soft sheets, no blur
        val lift = 1f + 1.6f * (4f * m * (1f - m)) + 1.4f * far.coerceIn(0f, 1f)
        val dark = max(paper, 4f * m * (1f - m))
        if (dark > 0.02f) for (k in 5 downTo 1) {
            val o = edge * 0.5f * k * lift
            drawRoundRect(Color.Black, Offset(l - edge - o, t - edge - o + edge * lift), Size(pw + (edge + o) * 2, ph + edge + foot * paper + o * 2), CornerRadius(o), alpha = 0.085f * dark)
        }
        if (paper > 0f) {
            drawRoundRect(Paper, Offset(l - edge, t - edge), Size(pw + edge * 2, ph + edge + foot), CornerRadius(edge * 0.3f), alpha = paper)
            // Whose it is: a stroke of their colour on the paper's foot, as the phone draws it
            val ink = lerpInk(colour)
            val line = if (name != null) min(name.size.width + edge * 1.2f, pw) else pw * 0.22f
            drawRoundRect(ink, Offset(-line / 2, t + ph + foot * (if (name != null) 0.8f else 0.44f)), Size(line, edge * 0.55f), CornerRadius(edge), alpha = paper)
            if (name != null && name.size.width < pw) drawText(name, lerp(ink, Color(0xFF14182E), 0.55f), Offset(-name.size.width / 2f, t + ph + foot * 0.42f - name.size.height / 2f), alpha = paper)
        }
        clipRect(l, t, l + pw, t + ph) {
            var s = max(pw / pic.width, ph / pic.height)
            // (in its place it is drawn pixel for pixel, on whole ones; moving, wherever it is)
            if (m == 1f && kotlin.math.abs(s - 1f) < 0.004f) s = 1f
            val dw = pic.width * s
            val dh = pic.height * s
            val ox = if (m == 1f) (x - dw / 2).roundToInt() - x else -dw / 2
            val oy = if (m == 1f) (y - dh / 2).roundToInt() - y else -dh / 2
            withTransform({ translate(ox, oy); scale(s, s, Offset.Zero) }) {
                drawImage(pic, IntOffset.Zero, IntSize(pic.width, pic.height), IntOffset.Zero, IntSize(pic.width, pic.height), filterQuality = FilterQuality.Medium)
            }
            if (marks > 0f && m > 0.5f) {
                val a = marks * ((m - 0.5f) * 2f)
                val high = min(edge * 9f, ph)
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD0040812)), startY = t + ph - high, endY = t + ph), Offset(l, t + ph - high), Size(pw, high), alpha = a)
                drawRect(colour, Offset(l, t + ph - edge * 0.7f), Size(pw, edge * 0.7f), alpha = a)
                if (name != null && name.size.width + edge * 3f < pw) drawText(name, Color.White, Offset(l + edge * 1.5f, t + ph - edge * 1.6f - name.size.height), alpha = a)
            }
        }
    }
}

/** A seat's colour as ink: it is a light on the night, too pale on paper. */
private fun lerpInk(c: Color): Color = lerp(c, Color(0xFF20264A), 0.22f)

/** How much larger a print is held up than it lies on the table. */
private const val SHOWN = 1.4f

private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k
