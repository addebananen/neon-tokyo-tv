package com.lumera.app.ui.player.os

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.album.AlbumRead
import com.lumera.app.album.AlbumStore
import com.lumera.app.album.Photo
import com.lumera.app.livetv.okPress
import com.lumera.app.os.NeonOs
import com.lumera.app.ui.motion.osNeonRim
import com.lumera.app.ui.theme.GlassFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Neon Tokyo OS: a print kept from a film ([OsPausePrint]) finds its way back. It lies on that film's
 * page beside Resume, and OK plays the film from the very picture on it (critic film round 69). Kept
 * for the profile that took it, and gone from the page when it is taken out of the album.
 */
internal object OsFilmPrints {
    private const val PREFS = "os_film_prints"
    private const val MOST = 120

    /** A picture in the album and the place in the film it stands for. */
    data class Print(val photo: Photo, val atMs: Long)

    private fun key(profile: Int?, id: String) = "${profile ?: 0}|$id"

    /** Not for the main thread. */
    fun note(context: Context, profile: Int?, id: String, photo: String, atMs: Long) {
        if (id.isBlank() || atMs <= 0L) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val k = key(profile, id)
        val order = prefs.getString("order", null).orEmpty().split('\n').filter { it.isNotBlank() && it != k } + k
        val edit = prefs.edit().putString(k, with(photo, atMs, prefs.getString(k, null))).putString("order", order.takeLast(MOST).joinToString("\n"))
        order.dropLast(MOST).forEach { edit.remove(it) }
        edit.apply()
        Log.i("NeonFilm", "film print: $id at ${atMs / 1000} s")
    }

    /** The latest first, at most eight of one film: "photo@ms,photo@ms". */
    fun with(photo: String, atMs: Long, was: String?): String =
        (listOf("$photo@$atMs") + was.orEmpty().split(',').filter { it.isNotBlank() && it.substringBefore('@') != photo }).take(8).joinToString(",")

    fun read(words: String?): List<Pair<String, Long>> = words.orEmpty().split(',').mapNotNull { w ->
        val at = w.substringAfter('@', "").toLongOrNull() ?: return@mapNotNull null
        (w.substringBefore('@') to at).takeIf { it.first.isNotBlank() && at > 0L }
    }

    /** The last print of [id] that still hangs in the album. Not for the main thread. */
    fun of(context: Context, profile: Int?, id: String): Print? {
        if (words(context, profile, id).isEmpty()) return null
        AlbumStore.load(context)
        return there(context, profile, id)
    }

    /**
     * The same from memory alone, for the page's very first frame: its button has its place from
     * then on. It came in once its picture was read and pushed the others aside (speed critic, 29).
     */
    fun there(context: Context, profile: Int?, id: String): Print? {
        if (!AlbumStore.ready) return null
        val all = words(context, profile, id)
        if (all.isEmpty()) return null
        val album = AlbumStore.photos.value
        return all.firstNotNullOfOrNull { (photo, at) -> album.firstOrNull { it.id == photo }?.let { Print(it, at) } }
    }

    private fun words(context: Context, profile: Int?, id: String): List<Pair<String, Long>> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // (its own, else one from when nobody had been picked yet)
        return read(prefs.getString(key(profile, id), null)) + if (profile == null) emptyList() else read(prefs.getString(key(null, id), null))
    }

    // One start from a print: asked at the press, taken once by the player that comes for it
    @Volatile private var ask: Triple<String, Long, Long>? = null

    fun playFrom(id: String, atMs: Long) {
        ask = Triple(id, atMs, SystemClock.elapsedRealtime())
        Log.i("NeonFilm", "film print: play $id from ${atMs / 1000} s")
    }

    /** Play or Resume itself was pressed: no print asks for anything any more. */
    fun forget() { ask = null }

    /** The minute a print has asked [id] to start at, still to be [take]n. */
    fun asked(id: String): Long? = ask?.takeIf { it.first == id && SystemClock.elapsedRealtime() - it.third < 120_000L }?.second

    fun take(id: String): Long? {
        val a = ask ?: return null
        ask = null
        // (a source can be looked for first; one asked for long ago is no longer meant)
        return a.second.takeIf { a.first == id && SystemClock.elapsedRealtime() - a.third < 120_000L }
    }
}

/** The film's last print, small and a little askew among the page's round buttons; in focus it lies straight and says where it plays from. */
@Composable
internal fun OsFilmPrintButton(profile: Int?, id: String, words: (Long) -> String, onPlay: (Long) -> Unit) {
    if (!NeonOs.box) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val album by AlbumStore.photos.collectAsState()
    // (which one is known as the page is first drawn; the album not read yet, right after a start, it
    // comes when it has been. The same print in a list that has changed is the same button)
    val known = remember(profile, id, album) { OsFilmPrints.there(context, profile, id) }
    val late by produceState<OsFilmPrints.Print?>(null, profile, id, album) {
        value = if (AlbumStore.ready) null else withContext(Dispatchers.IO) { runCatching { OsFilmPrints.of(context, profile, id) }.getOrNull() }
    }
    val print = known ?: late ?: return
    val picture by produceState<ImageBitmap?>(null, print.photo.id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val wide = 320
                val small: Bitmap? = AlbumRead.picture(print.photo, wide, (wide.toFloat() * print.photo.h / print.photo.w).roundToInt().coerceAtLeast(1), shown = true)
                small?.asImageBitmap()
            }.getOrNull()
        }
    }
    val developed = animateFloatAsState(if (picture != null) 1f else 0f, tween(180), label = "printPicture")
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val lift = animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 0.72f, stiffness = 420f), label = "printLift")
    val said = animateFloatAsState(if (focused) 1f else 0f, tween(180), label = "printSaid")
    val aspect = (print.photo.w.toFloat() / print.photo.h.coerceAtLeast(1)).coerceIn(1.2f, 2.5f)
    val at = remember(print) { words(print.atMs) }
    Row(
        Modifier
            .height(40.dp)
            .okPress({ onPlay(print.atMs) }, null)
            .focusable(interactionSource = source)
            .semantics { contentDescription = "Your print, plays from $at" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .padding(horizontal = 4.dp)
                .size(width = 32.dp * aspect + 6.dp, height = 40.dp)
                .graphicsLayer {
                    val t = lift.value
                    rotationZ = -4f * (1f - t)
                    val s = 1f + 0.16f * t
                    scaleX = s; scaleY = s
                }
                .osNeonRim(4.dp, thick = 2.dp) { said.value }
                .drawBehind {
                    val edge = 3.dp.toPx()
                    val foot = 5.dp.toPx()
                    drawRoundRect(Color.Black, topLeft = Offset(-1.dp.toPx(), 2.dp.toPx()), size = Size(size.width + 2.dp.toPx(), size.height), cornerRadius = CornerRadius(4.dp.toPx()), alpha = 0.3f)
                    drawRoundRect(Color(0xFFF4F1EA), cornerRadius = CornerRadius(4.dp.toPx()))
                    val box = Size(size.width - 2 * edge, size.height - edge - foot)
                    // (undeveloped for the moment its picture is read)
                    if (developed.value < 1f) drawRect(Color(0xFF39404F), Offset(edge, edge), box)
                    picture?.let {
                        drawImage(
                            it, dstOffset = IntOffset(edge.roundToInt(), edge.roundToInt()),
                            dstSize = IntSize(box.width.roundToInt(), box.height.roundToInt()), alpha = developed.value, filterQuality = FilterQuality.Medium
                        )
                    }
                    // (its edge covered by the paper's: a tilted picture's own is a stair)
                    drawRect(Color(0xFFF4F1EA), Offset(edge, edge), box, style = Stroke(1.5.dp.toPx()))
                }
        )
        // (its words beside it, as the round buttons' come out of them)
        Text(
            "From $at",
            fontFamily = GlassFamily, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
            color = Color.White, maxLines = 1, softWrap = false,
            modifier = Modifier
                .layout { m, c ->
                    val p = m.measure(c.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity))
                    val gap = 14.dp.roundToPx()
                    val w = ((p.width + gap + 6.dp.roundToPx()) * said.value).roundToInt()
                    layout(w, p.height) { p.place(gap, 0) }
                }
                .graphicsLayer { alpha = ((said.value - 0.4f) / 0.6f).coerceIn(0f, 1f) }
        )
    }
}
