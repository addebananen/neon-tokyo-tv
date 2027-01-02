package com.lumera.app.ui.player.os

import android.content.Context
import android.graphics.Bitmap
import android.media.ExifInterface
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.album.AlbumStore
import com.lumera.app.os.OsOn
import com.lumera.app.ui.theme.GlassFamily
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Neon Tokyo OS: a film left paused becomes a photograph. As the pause screen comes up the picture
 * it stopped on shrinks to a print with a white edge, the film's name, the day and where in the
 * film it was; Up keeps it in the album on the box, where it hangs among the household's own
 * pictures with the day stamped in its corner (whole-OS critic, round 64). A protected picture
 * can't be copied: then the pause screen is as it was.
 */
@Stable
internal class OsPausePrint {
    enum class Kept { NO, YES, ALREADY, FULL }

    var picture by mutableStateOf<ImageBitmap?>(null)
        private set
    private var taken: Bitmap? = null
    /** Where in the window the film's picture stands, as parts of its width and height. */
    var from: Rect = Rect(0f, 0f, 1f, 1f)
        private set
    var kept by mutableStateOf(Kept.NO)
        private set

    /** The print lies there and Up would keep it. */
    val offers: Boolean get() = picture != null && kept == Kept.NO

    /** Copies the picture the film stands on. Its bars above and below are cut off: a print has none. */
    suspend fun take(root: View) {
        val sv = findSurface(root.rootView) ?: return
        if (sv.width < 2 || sv.height < 2) return
        val k = (1920f / sv.width).coerceAtMost(1f)
        val w = (sv.width * k).roundToInt(); val h = (sv.height * k).roundToInt()
        val rw = root.rootView.width.coerceAtLeast(1).toFloat(); val rh = root.rootView.height.coerceAtLeast(1).toFloat()
        // (the picture stands in the middle of the screen. Asked of the view, its place was where the paused
        // frame has shrunk to, and the print began that much to the right and down, critic film round 73)
        val loc = intArrayOf(((rw - sv.width) / 2f).roundToInt(), ((rh - sv.height) / 2f).roundToInt())
        val whole = withContext(Dispatchers.Default) { runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() } ?: return
        val ok = runCatching {
            suspendCancellableCoroutine { cont ->
                PixelCopy.request(sv, whole, { r -> if (cont.isActive) cont.resume(r == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper()))
            }
        }.getOrDefault(false)
        if (!ok) return
        val bars = withContext(Dispatchers.Default) { barsOf(whole) } ?: return
        val made = withContext(Dispatchers.Default) {
            (if (bars.first == 0 && bars.second == 0) whole else Bitmap.createBitmap(whole, bars.first, bars.second, w - 2 * bars.first, h - 2 * bars.second))
                .also { it.setHasMipMap(true) }
        }
        val cw = sv.width.toFloat() / w; val ch = sv.height.toFloat() / h
        from = Rect(
            (loc[0] + bars.first * cw) / rw, (loc[1] + bars.second * ch) / rh,
            (loc[0] + sv.width - bars.first * cw) / rw, (loc[1] + sv.height - bars.second * ch) / rh
        )
        taken = made
        kept = Kept.NO
        picture = made.asImageBitmap()
        android.util.Log.i("NeonFilm", "pause print: ${made.width}x${made.height}")
    }

    /** How far it has come: the inset film's own outline goes as its print leaves it. */
    val way = androidx.compose.runtime.mutableFloatStateOf(0f)

    fun letGo() { way.floatValue = 0f; picture = null; taken = null; kept = Kept.NO }

    /** Into the album: said at the press, written behind it, and taken back if it could not be. */
    fun keep(context: Context, title: String, then: (photo: String) -> Unit = {}) {
        val shot = taken ?: return
        if (kept != Kept.NO) return
        kept = Kept.YES
        val app = context.applicationContext
        writer.launch {
            val r = runCatching {
                if (!AlbumStore.roomFor(app, 8L * 1024 * 1024)) return@runCatching Kept.FULL
                val file = AlbumStore.partial(app)
                file.outputStream().use { shot.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                // (its day, as a camera writes it: the album stamps and sorts by it)
                val at = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.ROOT).format(Date())
                ExifInterface(file.path).apply {
                    setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, at)
                    setAttribute(ExifInterface.TAG_DATETIME, at)
                    setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, title)
                    saveAttributes()
                }
                when (val added = AlbumStore.add(app, file, "still.jpg", from = title)) {
                    is AlbumStore.Added.In -> { then(added.photo.id); Kept.YES }
                    is AlbumStore.Added.Twice -> { then(added.photo.id); Kept.ALREADY }
                    else -> Kept.FULL
                }
            }.onFailure { android.util.Log.w("NeonFilm", "pause print: not kept", it) }.getOrDefault(Kept.FULL)
            android.util.Log.i("NeonFilm", "pause print: kept in the album, $r")
            if (r != Kept.YES) withContext(Dispatchers.Main) { if (taken === shot) kept = r }
        }
    }

    companion object {
        // (its own: the film may be left the moment after the press, and the print is kept all the same)
        private val writer by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO + com.lumera.app.os.OsHealth.guard("the pause print")) }

        /** How wide the black bars at the sides and above and below are, or null for a picture all black: no print of that. */
        fun barsOf(b: Bitmap): Pair<Int, Int>? {
            val w = b.width; val h = b.height
            val row = IntArray(w); val col = IntArray(h)
            fun dark(p: IntArray): Boolean {
                var i = 0
                while (i < p.size) {
                    val c = p[i]
                    if (((c shr 16) and 255) > 20 || ((c shr 8) and 255) > 20 || (c and 255) > 20) return false
                    i += 5
                }
                return true
            }
            fun rowDark(y: Int): Boolean { b.getPixels(row, 0, w, 0, y, w, 1); return dark(row) }
            fun colDark(x: Int): Boolean { b.getPixels(col, 0, 1, x, 0, 1, h); return dark(col) }
            var t = 0; while (t < h / 2 && rowDark(t)) t++
            if (t >= h / 2 - 1) { var y = h / 2; while (y < h && rowDark(y)) y += 3; if (y >= h) return null }
            var d = 0; while (d < h / 2 && rowDark(h - 1 - d)) d++
            var l = 0; while (l < w / 2 && colDark(l)) l++
            var r = 0; while (r < w / 2 && colDark(w - 1 - r)) r++
            // (bars are as deep on both sides: a night sky at the top alone is the picture)
            // (a hair more, as a bar's edge is soft)
            val v = minOf(t, d).let { if (it < h / 50 || it > h / 4) 0 else it + 2 }
            val s = minOf(l, r).let { if (it < w / 50 || it > w / 3) 0 else it + 2 }
            return s to v
        }
    }
}

private val PAPER = Color(0xFFF4F1EA)
/** The picture's top on the print, under the clock. */
private val PRINT_TOP = 76.dp
private val PAPER_INK = Color(0xFF1B2333)

/**
 * The print over the pause screen: from the film's own frame ([shrunk] of its size) to its place at
 * the upper right, 600 ms, and the word under it.
 */
@Composable
internal fun OsPausePrintLayer(print: OsPausePrint, /** The faces are asked about: its key steps back. */ quiet: Boolean = false, onWay: (Float) -> Unit = {}, title: String, at: String, shrunk: Float, edge: Dp, tint: () -> Color?) {
    val root = LocalView.current
    LaunchedEffect(Unit) { print.take(root) }
    val picture = print.picture ?: return
    val still = !com.lumera.app.ui.motion.NeonMotion.enabled
    val fly = remember(picture) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(picture) { fly.animateTo(1f, tween(600, easing = CubicBezierEasing(0.3f, 0f, 0.12f, 1f))) { onWay(value); print.way.floatValue = value }; onWay(1f); print.way.floatValue = 1f }
    // (kept: the print is pressed flat, its corner gets the OS's mark)
    val press = remember(picture) { Animatable(0f) }
    val held = print.kept == OsPausePrint.Kept.YES || print.kept == OsPausePrint.Kept.ALREADY
    LaunchedEffect(held) { if (held) { if (still) press.snapTo(1f) else press.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 420f)) } else press.snapTo(0f) }
    val hush = androidx.compose.animation.core.animateFloatAsState(if (quiet && !held) 1f else 0f, tween(180), label = "printHush")
    val measurer = rememberTextMeasurer(8)
    val shape = remember { androidx.compose.ui.graphics.Path() }
    val day = remember { SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(Date()) }
    Canvas(Modifier.fillMaxSize()) {
        val t = fly.value.coerceIn(0f, 1f)
        val p = press.value
        // The film itself goes out behind its print, its light left in the room
        // (only a touch, over the pause screen's own: whoever paused to look lost the picture, critic
        // film round 69)
        drawRect(Color(0xFF04070F), alpha = 0.3f * t)
        val light = tint() ?: Color(0xFF3A62B8)
        val aspect = picture.width.toFloat() / picture.height
        val high = highOf(aspect).toPx()
        val wide = high * aspect
        val margin = 10.dp.toPx()
        val foot = 40.dp.toPx()
        val end = Rect(Offset(size.width - edge.toPx() - margin - wide - 4.dp.toPx(), PRINT_TOP.toPx()), Size(wide, high))
        drawRect(
            Brush.radialGradient(listOf(light.copy(alpha = 0.30f * t), Color.Transparent), center = end.center, radius = 460.dp.toPx())
        )
        // (the frame itself turns to paper where it stands, its white growing in from the edges, and only
        // then lifts off: it began as a second sheet of glass past the frame, critic film round 72)
        val turn = (t / 0.22f).coerceIn(0f, 1f)
        val go = ((t - 0.1f) / 0.9f).coerceIn(0f, 1f)
        fun mix(a: Float, b: Float) = a + (b - a) * go
        val f = print.from
        fun x(v: Float) = size.width * (0.5f + (v - 0.5f) * shrunk)
        fun y(v: Float) = size.height * (0.5f + (v - 0.5f) * shrunk)
        val paper = Rect(mix(x(f.left), end.left - margin), mix(y(f.top), end.top - margin), mix(x(f.right), end.right + margin), mix(y(f.bottom), end.bottom + foot))
        // (the white as wide for the sheet's size all the way)
        val grown = paper.width / (end.width + 2 * margin)
        val m = margin * turn * (1f + (grown - 1f) * 0.5f)
        val r = Rect(paper.left + m, paper.top + m, paper.right - m, paper.bottom - foot * turn * (1f + (grown - 1f) * 0.5f))
        val lean = 2.4f * go * (1f - 0.75f * p.coerceIn(0f, 1f))
        rotate(lean, paper.center) {
            scale(1f - 0.02f * kotlin.math.sin(p.coerceIn(0f, 1f) * Math.PI.toFloat()), paper.center) {
                shadow(paper, go)
                // (round as the inset film it leaves, then the paper's own corners: the picture's square
                // ones poked out of the frame on the way, critic film round 69)
                val round = 3.dp.toPx() + 25.dp.toPx() * (1f - go)
                drawRoundRect(PAPER, topLeft = paper.topLeft, size = paper.size, cornerRadius = CornerRadius(round), alpha = if (t > 0f) 1f else 0f)
                shape.rewind()
                shape.addRoundRect(androidx.compose.ui.geometry.RoundRect(r, CornerRadius(28.dp.toPx() * (1f - turn) + 1f)))
                clipPath(shape) {
                    drawImage(
                        picture,
                        dstOffset = IntOffset(r.left.roundToInt(), r.top.roundToInt()),
                        // (never squeezed: what the white takes at the foot is cut, not pressed together)
                        dstSize = IntSize(r.width.roundToInt(), maxOf(r.height, r.width / aspect).roundToInt()),
                        filterQuality = FilterQuality.Medium
                    )
                }
                // (the paper over the picture's own edge: a tilted picture ends in a stair)
                if (t > 0.6f) drawRect(PAPER, r.topLeft, r.size, style = Stroke(2.dp.toPx()), alpha = ((t - 0.6f) / 0.2f).coerceAtMost(1f))
                // (a photograph's own gloss: a faint light from the upper left)
                drawRect(
                    Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f * t), Color.Transparent), start = r.topLeft, end = Offset(r.left + r.width * 0.6f, r.bottom)),
                    topLeft = r.topLeft, size = r.size
                )
                val words = ((t - 0.7f) / 0.3f).coerceIn(0f, 1f)
                if (words > 0f) {
                    val right = measurer.measure("$day  \u00B7  $at", TextStyle(fontFamily = GlassFamily, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = PAPER_INK.copy(alpha = 0.62f)), maxLines = 1, softWrap = false)
                    val left = measurer.measure(
                        title, TextStyle(fontFamily = GlassFamily, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = PAPER_INK),
                        overflow = TextOverflow.Ellipsis, maxLines = 1,
                        constraints = Constraints(maxWidth = (r.width - right.size.width - 14.dp.toPx()).toInt().coerceAtLeast(40))
                    )
                    val mid = r.bottom + foot / 2f
                    drawText(left, topLeft = Offset(r.left + 2.dp.toPx(), mid - left.size.height / 2f), alpha = words)
                    drawText(right, topLeft = Offset(r.right - 2.dp.toPx() - right.size.width, mid - right.size.height / 2f), alpha = words)
                }
                if (p > 0f) {
                    val c = Offset(paper.right - 6.dp.toPx(), paper.top + 6.dp.toPx())
                    val s = 13.dp.toPx() * p
                    drawCircle(Brush.linearGradient(listOf(OsOn.from, OsOn.to), start = Offset(c.x - s, c.y + s), end = Offset(c.x + s, c.y - s)), radius = s, center = c)
                    val line = 2.2.dp.toPx() * p.coerceAtMost(1f)
                    drawLine(Color.White, Offset(c.x - s * 0.42f, c.y + s * 0.02f), Offset(c.x - s * 0.1f, c.y + s * 0.34f), line, StrokeCap.Round)
                    drawLine(Color.White, Offset(c.x - s * 0.1f, c.y + s * 0.34f), Offset(c.x + s * 0.44f, c.y - s * 0.3f), line, StrokeCap.Round)
                }
            }
        }
    }
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        // (under the print, its end on the player's own keyline)
        androidx.compose.foundation.layout.Row(
            Modifier
                .align(androidx.compose.ui.Alignment.TopEnd)
                .padding(top = PRINT_TOP + highOf(picture.width.toFloat() / picture.height) + 40.dp + 9.dp, end = edge + 6.dp)
                .graphicsLayer { alpha = ((fly.value - 0.8f) / 0.2f).coerceIn(0f, 1f) * (1f - hush.value) },
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            when (print.kept) {
                OsPausePrint.Kept.NO -> com.lumera.app.os.OsKeyHint("\u25B2", "Keep in your album", small = true)
                OsPausePrint.Kept.YES -> Said("In your album")
                OsPausePrint.Kept.ALREADY -> Said("Already in your album")
                OsPausePrint.Kept.FULL -> Said("No room in the album")
            }
        }
    }
}

@Composable
private fun Said(words: String) = androidx.compose.material3.Text(
    words, fontFamily = GlassFamily, fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.8f), maxLines = 1
)

/** How tall the picture on the print is: clear of the faces that stand at the foot of the screen. */
private fun highOf(aspect: Float): Dp = minOf(170f, 322f / aspect).dp

/** A soft shadow under the print as it lifts off the screen. */
private fun DrawScope.shadow(paper: Rect, t: Float) {
    if (t <= 0f) return
    for (i in 1..6) {
        val g = i * 3.5f.dp.toPx() * t
        drawRoundRect(
            Color.Black, alpha = 0.075f * t,
            topLeft = Offset(paper.left - g, paper.top - g * 0.5f + 5.dp.toPx() * t),
            size = Size(paper.width + 2 * g, paper.height + 1.5f * g),
            cornerRadius = CornerRadius(3.dp.toPx() + g)
        )
    }
}
