package com.lumera.app.youtube.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.os.OsAccess
import com.lumera.app.youtube.CoverArt
import com.lumera.app.youtube.HomeRows
import com.lumera.app.youtube.MusicDiary
import com.lumera.app.youtube.MusicListens
import com.lumera.app.youtube.YtSettings
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext

/**
 * Neon Tokyo OS: what the screen looks like while the music has it ([MusicAmbient]), one's own choice
 * as a wallpaper is (Adrian, 30 Dec: more that is one's own). Chosen on the screen itself, the song
 * playing in it: Left and Right turn it over, OK keeps it.
 */
internal enum class RestLook(val key: String, val title: String, /** the sleeve is a square one, also a video's still */ val square: Boolean = false) {
    /** The cover beside the words. */
    Sleeve("sleeve", "Sleeve"),
    /** The record out of its sleeve, turning. */
    Record("record", "Record", square = true),
    /** The cover hung on a wall of the ones listened to here. */
    Wall("wall", "Your wall", square = true),
    /** The artist's picture over the whole screen. */
    Artist("artist", "Artist", square = true);

    companion object {
        fun of(key: String?): RestLook = entries.firstOrNull { it.key == key } ?: Sleeve
        /** The next one to the right (or left, [by] -1), round and round. */
        fun RestLook.step(by: Int): RestLook = entries[(ordinal + by).mod(entries.size)]
    }
}

/** The look at rest, and whether it is being chosen now. */
internal object YtRestLook {
    private var read by mutableStateOf<RestLook?>(null)
    /** Turned over and not kept yet. */
    var trying by mutableStateOf<RestLook?>(null)
        private set
    val now: RestLook get() = trying ?: read ?: RestLook.Sleeve
    val choosing: Boolean get() = trying != null

    fun init(context: android.content.Context) { if (read == null) read = RestLook.of(YtSettings.get(context).restLook) }
    fun choose() { trying = now }
    fun turn(by: Int) { with(RestLook) { trying = now.step(by) }; android.util.Log.i("NeonYouTube", "rest look: ${now.key}") }
    fun keep(context: android.content.Context) { trying?.let { set(context, it) }; trying = null }
    fun leave() { trying = null }
    fun set(context: android.content.Context, look: RestLook) {
        read = look
        YtSettings.get(context).restLook = look.key
        android.util.Log.i("NeonYouTube", "rest look: ${look.key}, kept")
    }
}

/** Now Playing's More asks for the look to be chosen (and the CI's shots of each). */
internal val restLookAsked = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

/** The four by name at the screen's foot while one is chosen, the one shown on the white plate. */
@Composable
internal fun RestLookBar(modifier: Modifier) {
    AnimatedVisibility(YtRestLook.choosing, modifier, enter = fadeIn(tween(200)) + slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 3 }, exit = fadeOut(tween(140))) {
        Column(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f), Color.Black.copy(alpha = 0.9f)))).padding(top = 44.dp, bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RestLook.entries.forEach { look ->
                    val f by animateFloatAsState(if (YtRestLook.now == look) 1f else 0f, tween(140), label = "restLookName")
                    Text(
                        look.title, maxLines = 1, softWrap = false,
                        style = Yt.body(15.sp, lerp(Color.White.copy(alpha = 0.82f), Color.Black, f), FontWeight.SemiBold),
                        modifier = Modifier.drawBehind {
                            drawRoundRect(lerp(Color.White.copy(alpha = 0.08f), Yt.GlowCore, f), cornerRadius = CornerRadius(size.height / 2f))
                        }.padding(horizontal = 18.dp, vertical = 9.dp)
                    )
                }
            }
            Text("While your music plays. OK keeps it", style = Yt.body(13.sp, Color.White.copy(alpha = 0.72f), FontWeight.Medium), maxLines = 1, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

/**
 * The record itself, [size] across, out of its sleeve by [out] (0 to 1): its grooves and the light on
 * them stand still, as they do in a room; only the label turns.
 */
@Composable
internal fun RestRecord(cover: String?, size: Dp, turns: Boolean, modifier: Modifier) {
    val angle = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(turns) {
        if (!turns || OsAccess.still) return@LaunchedEffect
        var last = android.os.SystemClock.uptimeMillis()
        while (true) {
            com.lumera.app.youtube.delayInFront(33)
            val t = android.os.SystemClock.uptimeMillis()
            // (a wait behind another app is not caught up with)
            angle.floatValue = (angle.floatValue + (t - last).coerceAtMost(100L) * 360f / TURN_MS) % 360f
            last = t
        }
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { shadowElevation = 24.dp.toPx(); shape = CircleShape; clip = true }.drawWithCache {
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val r = this.size.minDimension / 2f
            val body = Brush.radialGradient(0f to Color(0xFF1B1C20), 0.5f to Color(0xFF101114), 1f to Color(0xFF08090B), center = c, radius = r)
            // two broad lights across the grooves, opposite each other
            val dim = Color.White.copy(alpha = 0f)
            val lit = Color.White.copy(alpha = 0.17f)
            val sheen = Brush.sweepGradient(0f to dim, 0.09f to dim, 0.15f to lit, 0.21f to dim, 0.59f to dim, 0.65f to lit, 0.71f to dim, 1f to dim, center = c)
            val line = 0.7.dp.toPx()
            onDrawBehind {
                drawCircle(body, r, c)
                for (i in 0 until GROOVES) {
                    val at = 0.41f + 0.55f * i / (GROOVES - 1)
                    // (between two songs the groove runs wider, and shows)
                    val gap = i % 9 == 4
                    drawCircle(if (gap) Color.Black.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.045f), r * at, c, style = Stroke(if (gap) line * 2.2f else line))
                }
                drawCircle(sheen, r * 0.97f, c)
                drawCircle(Color.White.copy(alpha = 0.16f), r - line, c, style = Stroke(line))
            }
        })
        Box(Modifier.size(size * 0.36f).graphicsLayer { rotationZ = angle.floatValue; shape = CircleShape; clip = true }.background(Yt.Raised)) {
            AsyncImage(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(Modifier.size(size * 0.36f).drawBehind {
            drawCircle(Color.Black.copy(alpha = 0.5f), style = Stroke(1.5.dp.toPx()))
            drawCircle(Color(0xFF08090B), 4.5.dp.toPx())
        })
    }
}

/** Once round; a real one takes 1.8 s, which in a dark room is all one sees. */
private const val TURN_MS = 14_000f
private const val GROOVES = 40

/** The covers for the wall: what is liked and what has been heard here, the ones with a true square cover first. */
internal suspend fun wallCovers(upNext: List<YtVideo>): List<String> = withContext(Dispatchers.IO) {
    val key = HomeRows.accountKey()
    val liked = runCatching { MusicListens.liked() + (if (key != null) HomeRows.likedSongsFor(key).ifEmpty { MusicListens.accountSeeds(key) } else emptyList()) }.getOrDefault(emptyList())
    val heard = runCatching { MusicDiary.plays().takeLast(600).filter { it.weight > 0 }.map { it.song }.asReversed() }.getOrDefault(emptyList())
    wallOf(liked, heard, upNext) { CoverArt.known(it) }
}

/** The wall's pictures, each once: the liked and the heard in turns, the queue's after them; a video's still only where there are few. */
internal fun wallOf(liked: List<YtVideo>, heard: List<YtVideo>, upNext: List<YtVideo>, known: (YtVideo) -> String?): List<String> {
    val turns = (0 until maxOf(liked.size, heard.size)).flatMap { listOfNotNull(liked.getOrNull(it), heard.getOrNull(it)) } + upNext
    // (one picture asked for at two sizes is one cover)
    val all = turns.mapNotNull { v -> (known(v) ?: v.thumb)?.takeIf { it.isNotBlank() } }.distinctBy(::coverOf)
    val (stills, covers) = all.partition { it.contains("ytimg") }
    return (if (covers.size >= WALL_FEW) covers else covers + stills).take(WALL_MOST)
}

/** Which picture [url] is, whatever size it is asked for at. */
internal fun coverOf(url: String): String = if ("googleusercontent" in url || "ggpht" in url) url.substringBefore('=') else url

private const val WALL_FEW = 24
private const val WALL_MOST = 90

/**
 * The wall: a grid over the whole screen with the song's own sleeve three by three in it ([side]
 * wide at [left], [top]), the others dimmed round it and more so under the words. One of them is
 * changed for another now and then.
 */
@Composable
internal fun RestWall(covers: List<String>, left: Dp, top: Dp, side: Dp, shown: () -> Float, place: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit) {
    if (covers.isEmpty()) return
    val gap = 8.dp
    val tile = (side - gap * 2) / 3
    val spots = remember { (-1..3).flatMap { row -> (-1..7).map { col -> col to row } }.filterNot { (c, r) -> c in 0..2 && r in 0..2 } }
    // (which cover hangs where: each once while there are enough of them, never the same beside itself)
    val hung = remember(covers) { androidx.compose.runtime.mutableStateListOf<Int>().apply { spots.indices.forEach { add((it * (if (covers.size % 7 == 0) 5 else 7)) % covers.size) } } }
    LaunchedEffect(covers) {
        if (OsAccess.still || covers.size < 3) return@LaunchedEffect
        var next = spots.size
        val r = kotlin.random.Random(covers.size)
        while (true) {
            com.lumera.app.youtube.delayInFront(6_000)
            // (seen ones only: not those under the words)
            val at = spots.indices.filter { spots[it].first <= 3 }.random(r)
            var pick = next++ % covers.size
            if (pick in hung) pick = covers.indices.firstOrNull { it !in hung } ?: pick
            hung[at] = pick
        }
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown(); place() }) {
        spots.forEachIndexed { i, (col, row) ->
            val near = if (col <= 2) 0.62f else 0.17f
            Box(Modifier.offset(left + (tile + gap) * col, top + (tile + gap) * row).size(tile).graphicsLayer { alpha = near; shape = RoundedCornerShape(8.dp); clip = true }.background(Yt.Raised)) {
                Crossfade(covers[hung[i].coerceIn(covers.indices)], animationSpec = tween(1_400), label = "wallCover") { u ->
                    AsyncImage(u, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}
