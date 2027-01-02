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

/** How one's own wall hangs. */
internal enum class WallHang(val key: String, val title: String) {
    /** All of a size, in lines. */
    Even("even", "Even"),
    /** Large ones among small. */
    Mixed("mixed", "Large and small"),
    /** The whole of it a little aslant. */
    Tilted("tilted", "Tilted");

    companion object { fun of(key: String?): WallHang = entries.firstOrNull { it.key == key } ?: Even }
}

/** A place on the wall: its left and its top in sleeves from the one that plays (three by three, at 0, 0), and how many wide it is. */
internal class WallSpot(val c: Float, val r: Float, val s: Float = 1f)

/** The places of a wall hung [how], none of them over the sleeve that plays. */
internal fun wallSpots(how: WallHang): List<WallSpot> {
    val (cols, rows) = if (how == WallHang.Tilted) (-2..8) to (-2..4) else (-1..7) to (-1..3)
    // (bare wall behind what the song and its singer are called, and behind the clock: a pale cover ended
    // through the name; looks critic round 80)
    val cells = rows.flatMap { r -> cols.map { c -> c to r } }.filterNot { (c, r) -> (c in 0..2 && r in 0..2) || (how != WallHang.Tilted && ((c in 3..6 && r == 0) || (c >= 6 && r == -1))) }
    if (how != WallHang.Mixed) return cells.map { (c, r) -> WallSpot(c.toFloat(), r.toFloat()) }
    // (four in one where there is room for it, one in four round the sleeve; the same wall every time)
    val large = listOf(3 to 1, 5 to 1)
    val under = large.flatMapTo(HashSet()) { (c, r) -> listOf(c to r, c + 1 to r, c to r + 1, c + 1 to r + 1) }
    val small = setOf(0 to -1, 2 to -1, -1 to 1, 1 to 3, -1 to 3, 4 to -1, 7 to 2)
    return large.map { (c, r) -> WallSpot(c.toFloat(), r.toFloat(), 2f) } + cells.filterNot { it in under }.flatMap { (c, r) ->
        if (c to r !in small) listOf(WallSpot(c.toFloat(), r.toFloat()))
        else listOf(0f to 0f, 0.5f to 0f, 0f to 0.5f, 0.5f to 0.5f).map { (x, y) -> WallSpot(c + x, r + y, 0.5f) }
    }
}

/** The look at rest, and whether it is being chosen now. */
internal object YtRestLook {
    private var read by mutableStateOf<RestLook?>(null)
    /** Nothing chosen by hand: the sleeve, and the wall by itself once there are records enough to hang ([WALL_OWN]). */
    var unchosen by mutableStateOf(false)
        private set
    /** Turned over and not kept yet. */
    var trying by mutableStateOf<RestLook?>(null)
        private set
    val now: RestLook get() = trying ?: read ?: RestLook.Sleeve
    val choosing: Boolean get() = trying != null
    /** How the wall hangs, and how it is being tried. */
    private var hangRead by mutableStateOf(WallHang.Even)
    private var hangTrying by mutableStateOf<WallHang?>(null)
    val hang: WallHang get() = hangTrying ?: hangRead
    fun hangAnew(by: Int) {
        if (!choosing || now != RestLook.Wall) return
        hangTrying = WallHang.entries[(hang.ordinal + by).mod(WallHang.entries.size)]
        android.util.Log.i("NeonYouTube", "rest look: the wall hung ${hang.key}")
    }

    fun init(context: android.content.Context) {
        if (read != null) return
        val s = YtSettings.get(context)
        unchosen = !s.restLookChosen
        read = RestLook.of(s.restLook)
        hangRead = WallHang.of(s.wallHang)
    }
    /** So many covers of one's own are known now. */
    fun filled(covers: Int) {
        // (or a few hung there by hand: someone who does that wants to see them)
        if (!unchosen || (covers < WALL_OWN && com.lumera.app.youtube.YtMine.wall().size < WALL_HUNG) || read == RestLook.Wall) return
        read = RestLook.Wall
        android.util.Log.i("NeonYouTube", "rest look: the wall by itself, $covers covers of one's own")
    }
    fun choose() { trying = now }
    fun turn(by: Int) { with(RestLook) { trying = now.step(by) }; android.util.Log.i("NeonYouTube", "rest look: ${now.key}") }
    fun keep(context: android.content.Context) {
        trying?.let { set(context, it) }; trying = null
        hangTrying?.let { hangRead = it; YtSettings.get(context).wallHang = it.key }; hangTrying = null
    }
    fun leave() { trying = null; hangTrying = null }
    fun set(context: android.content.Context, look: RestLook) {
        read = look
        unchosen = false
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
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f), Color.Black.copy(alpha = 0.9f)))).padding(top = 16.dp, bottom = 26.dp),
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
            Text(if (YtRestLook.now == RestLook.Wall) "${YtRestLook.hang.title}. Up and Down hang it another way, OK keeps it" else "While your music plays. OK keeps it", style = Yt.body(13.sp, Color.White.copy(alpha = 0.72f), FontWeight.Medium), maxLines = 1, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

/** Which side of a record of [songs] (their lengths in ms, 0: not known) its song [at] (from 1) is on, and how far into that side it begins and ends (0 to 1). */
internal class DiscSide(val b: Boolean, val from: Float, val to: Float) {
    companion object {
        fun of(songs: List<Long>, at: Int): DiscSide? {
            if (at !in 1..songs.size) return null
            // (a single has one side worth hearing)
            if (songs.size < 4) return DiscSide(false, (at - 1f) / songs.size, at.toFloat() / songs.size)
            val known = songs.filter { it > 0 }
            val mean = if (known.isEmpty()) 1L else known.average().toLong().coerceAtLeast(1L)
            val long = songs.map { if (it > 0) it else mean }
            val all = long.sum()
            // (turned over between two songs, the one nearest the middle)
            var turn = 1
            var best = Long.MAX_VALUE
            var sum = 0L
            for (i in 1 until long.size) { sum += long[i - 1]; val off = kotlin.math.abs(sum * 2 - all); if (off < best) { best = off; turn = i } }
            val b = at > turn
            val side = if (b) long.drop(turn) else long.take(turn)
            val i = if (b) at - turn else at
            val whole = side.sum().toFloat()
            return DiscSide(b, side.take(i - 1).sum() / whole, side.take(i).sum() / whole)
        }
    }
}

/**
 * The record itself, [size] across, out of its sleeve by [out] (0 to 1): its grooves and the light on
 * them stand still, as they do in a room; only the label turns. Its arm stands as far in as the side
 * is played ([into]). Halfway through an album the arm lifts, the disc is turned over, and the arm
 * comes down on side B; the sound knows nothing of it.
 */
@Composable
internal fun RestRecord(cover: String?, size: Dp, turns: Boolean, modifier: Modifier, /** null: no album, no sides */ sideB: Boolean? = null, into: () -> Float = { 0f }, light: androidx.compose.ui.graphics.ColorFilter? = null) {
    // (0: down in the groove, 1: lifted and out of the way; it comes down as the record comes out)
    val lifted = remember { androidx.compose.animation.core.Animatable(1f) }
    val over = remember { androidx.compose.animation.core.Animatable(0f) }
    var onB by remember { mutableStateOf(sideB) }
    LaunchedEffect(sideB) {
        val turned = onB == false && sideB == true
        if (turned && !OsAccess.still) {
            android.util.Log.i("NeonYouTube", "rest: the record is turned over to side B")
            lifted.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            over.animateTo(0.5f, tween(600, easing = androidx.compose.animation.core.CubicBezierEasing(0.5f, 0f, 0.8f, 0.6f)))
            onB = sideB
            over.animateTo(1f, tween(600, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0.4f, 0.3f, 1f)))
            over.snapTo(0f)
        } else { onB = sideB; over.snapTo(0f) }
        if (OsAccess.still) lifted.snapTo(0f) else { kotlinx.coroutines.delay(if (turned) 120 else 700); lifted.animateTo(0f, tween(760, easing = FastOutSlowInEasing)) }
    }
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
    Box(modifier.size(size)) {
    Box(Modifier.fillMaxSize().graphicsLayer {
        // (edge on halfway: the side that shows after it is never drawn from behind)
        val a = over.value
        if (a > 0f) { rotationX = if (a < 0.5f) a * 180f else (a - 1f) * 180f; cameraDistance = 14f * density }
    }, contentAlignment = Alignment.Center) {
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
            AsyncImage(cover, null, contentScale = ContentScale.Crop, colorFilter = light, modifier = Modifier.fillMaxSize())
            // (the side's letter, printed on the label where a pressing has it)
            // (at both ends of it, as it turns half behind the sleeve: one of them always shows; whole-OS critic round 64, m-216)
            onB?.let { b ->
                for (end in listOf(true, false)) Box(Modifier.align(if (end) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 6.dp).size(20.dp).graphicsLayer { rotationZ = if (end) 0f else 180f }.background(Color.Black.copy(alpha = 0.62f), CircleShape), contentAlignment = Alignment.Center) {
                    Text(if (b) "B" else "A", style = Yt.body(12.sp, Color.White.copy(alpha = 0.92f), FontWeight.Bold).copy(lineHeight = 14.sp), maxLines = 1)
                }
            }
        }
        Box(Modifier.size(size * 0.36f).drawBehind {
            drawCircle(Color.Black.copy(alpha = 0.5f), style = Stroke(1.5.dp.toPx()))
            drawCircle(Color(0xFF08090B), 4.5.dp.toPx())
        })
    }
    Box(Modifier.fillMaxSize().drawBehind { arm(into().coerceIn(0f, 1f), lifted.value) })
    }
}

/** The arm over a disc that fills the drawing, its needle [into] the side (0 to 1), [lifted] (0 to 1) off it and out to its rest. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.arm(into: Float, lifted: Float) {
    val s = size.minDimension
    val foot = Offset(s * ARM_X, s * ARM_Y)
    val way = Math.toRadians(androidx.compose.ui.util.lerp(armAngle(into), ARM_REST, lifted).toDouble())
    val dir = Offset(kotlin.math.cos(way).toFloat(), kotlin.math.sin(way).toFloat())
    val needle = foot + dir * (s * ARM_LONG)
    val metal = Color(0xFFB4B8C0)
    val thick = 2.6.dp.toPx()
    // (its shadow falls further off as it is lifted)
    val fall = androidx.compose.ui.util.lerp(2.dp.toPx(), 9.dp.toPx(), lifted)
    val under = Offset(-fall * 0.6f, fall)
    drawLine(Color.Black.copy(alpha = androidx.compose.ui.util.lerp(0.42f, 0.2f, lifted)), foot + under * 0.3f, needle + under, thick * 1.5f, androidx.compose.ui.graphics.StrokeCap.Round)
    drawLine(metal, foot, needle, thick, androidx.compose.ui.graphics.StrokeCap.Round)
    drawLine(Color.White.copy(alpha = 0.35f), foot + Offset(-0.7f, 0f), needle + Offset(-0.7f, 0f), thick * 0.3f)
    // the head it carries the needle in, and the weight behind its foot
    drawLine(Color(0xFF2A2C31), needle - dir * 13.dp.toPx(), needle + dir * 2.dp.toPx(), 7.dp.toPx())
    drawLine(metal.copy(alpha = 0.7f), needle - dir * 13.dp.toPx(), needle - dir * 11.dp.toPx(), 7.dp.toPx())
    drawLine(Color(0xFF34373D), foot - dir * 4.dp.toPx(), foot - dir * 13.dp.toPx(), 9.dp.toPx())
    drawCircle(Color(0xFF1C1E22), 8.dp.toPx(), foot)
    drawCircle(metal.copy(alpha = 0.55f), 8.dp.toPx(), foot, style = Stroke(1.dp.toPx()))
    drawCircle(metal, 2.4.dp.toPx(), foot)
}

private const val ARM_X = 1.0f
private const val ARM_Y = 0.04f
private const val ARM_LONG = 0.62f
/** Degrees, out beside the disc. */
private const val ARM_REST = 82f

/** The way the arm points (degrees, 90: straight down) with its needle [into] the side: from the outermost groove to the label. */
internal fun armAngle(into: Float): Float {
    val dx = 0.5 - ARM_X; val dy = 0.5 - ARM_Y
    val d = kotlin.math.hypot(dx, dy)
    val r = 0.47 - (0.47 - 0.21) * into.coerceIn(0f, 1f)
    val off = kotlin.math.acos(((ARM_LONG * ARM_LONG + d * d - r * r) / (2 * ARM_LONG * d)).coerceIn(-1.0, 1.0))
    return Math.toDegrees(kotlin.math.atan2(dy, dx) - off).toFloat()
}

/** Neon Tokyo OS: after ten in the evening the pictures at rest warm and sink a little, as a lamp does; null by day. */
@Composable
internal fun lateLight(): androidx.compose.ui.graphics.ColorFilter? {
    val late by androidx.compose.runtime.produceState(com.lumera.app.youtube.YtNight.bedtime()) {
        while (true) { com.lumera.app.youtube.delayInFront(30_000); value = com.lumera.app.youtube.YtNight.bedtime() }
    }
    val f by animateFloatAsState(if (late) 1f else 0f, tween(2_000), label = "lateLight")
    return if (f == 0f) null else remember(f) { androidx.compose.ui.graphics.ColorFilter.tint(lerp(Color.White, Color(0xFFD8CBB8), f), androidx.compose.ui.graphics.BlendMode.Modulate) }
}

/** So many covers of one's own and the wall hangs by itself: as many as stand clear of the words, each once. */
// (thirty before: few have heard that many records here, and what is the page's own never came; whole-OS critic round 64)
internal const val WALL_OWN = 18
/** ... or so many hung by hand ([com.lumera.app.youtube.YtMine]). */
internal const val WALL_HUNG = 3

/** Once round; a real one takes 1.8 s, which in a dark room is all one sees. */
private const val TURN_MS = 14_000f
private const val GROOVES = 40

/** The covers for the wall: what is liked and what has been heard here, the ones with a true square cover first. */
internal suspend fun wallCovers(upNext: List<YtVideo>): List<String> = withContext(Dispatchers.IO) {
    val key = HomeRows.accountKey()
    val liked = runCatching { MusicListens.liked() + (if (key != null) HomeRows.likedSongsFor(key).ifEmpty { MusicListens.accountSeeds(key) } else emptyList()) }.getOrDefault(emptyList())
    val heard = runCatching { MusicDiary.plays().takeLast(600).filter { it.weight > 0 }.map { it.song }.asReversed() }.getOrDefault(emptyList())
    wallOf(liked, heard, upNext, com.lumera.app.youtube.YtMine.wall().map { it.cover }) { CoverArt.known(it) }
}

/** The wall's pictures, each once: those hung there by hand first ([hung]), the liked and the heard in turns, the queue's after them; a video's still only where there are few. */
internal fun wallOf(liked: List<YtVideo>, heard: List<YtVideo>, upNext: List<YtVideo>, hung: List<String> = emptyList(), known: (YtVideo) -> String?): List<String> {
    val turns = (0 until maxOf(liked.size, heard.size)).flatMap { listOfNotNull(liked.getOrNull(it), heard.getOrNull(it)) } + upNext
    // (one picture asked for at two sizes is one cover)
    val all = (hung + turns.mapNotNull { v -> (known(v) ?: v.thumb)?.takeIf { it.isNotBlank() } }).distinctBy(::coverOf)
    val (stills, covers) = all.partition { it.contains("ytimg") }
    return (if (covers.size >= WALL_FEW) covers else covers + stills).take(WALL_MOST)
}

/** Which of [covers] hangs in each of [spots] places: the first ones in the places of those that [stays], the others spread over the rest. */
internal fun wallHung(spots: Int, covers: Int, stays: List<Int>): List<Int> {
    val rest = (covers - stays.size).coerceAtLeast(1)
    val by = if (rest % 7 == 0) 5 else 7
    var n = 0
    return (0 until spots).map { i -> stays.indexOf(i).takeIf { it >= 0 } ?: (if (covers > stays.size) stays.size + (n++ * by) % rest else n++ % covers) }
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
internal fun RestWall(covers: List<String>, /** the one playing: large in the middle, so nowhere else */ playing: String?, light: androidx.compose.ui.graphics.ColorFilter?, left: Dp, top: Dp, side: Dp, shown: () -> Float, /** how clear its lowest row is */ foot: () -> Float = { 1f }, place: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit) {
    if (covers.isEmpty()) return
    // (hung another way while it is chosen: the one goes as the other comes)
    // (turned quickly through, only the one it ends on is hung: each press laid one more wall over the last; critic round 80)
    var how0 by remember { mutableStateOf(YtRestLook.hang) }
    val turnedAt = remember { longArrayOf(0L) }
    LaunchedEffect(YtRestLook.hang) {
        val now = android.os.SystemClock.uptimeMillis()
        val quick = now - turnedAt[0] < 420L
        turnedAt[0] = now
        if (quick) kotlinx.coroutines.delay(200)
        how0 = YtRestLook.hang
    }
    Crossfade(how0, animationSpec = tween(360), label = "wallHang") { how -> Hung(how, covers, playing, light, left, top, side, shown, foot, place) }
}

@Composable
private fun Hung(how: WallHang, covers: List<String>, playing: String?, light: androidx.compose.ui.graphics.ColorFilter?, left: Dp, top: Dp, side: Dp, shown: () -> Float, foot: () -> Float, place: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit) {
    val gap = 8.dp
    val tile = (side - gap * 2) / 3
    val spots = remember(how) { wallSpots(how) }
    // (which cover hangs where: each once while there are enough of them, never the same beside itself)
    // (those hung by hand, the first of them, in the places nearest the sleeve, and there they stay)
    val mine = remember(covers) { com.lumera.app.youtube.YtMine.wall().count { h -> covers.any { coverOf(it) == coverOf(h.cover) } }.coerceAtMost(spots.count { it.c < 3f }) }
    val stays = remember(mine) { spots.indices.sortedBy { i -> spots[i].let { kotlin.math.hypot(it.c + (it.s - 1f) / 2 - 1.0, it.r + (it.s - 1f) / 2 - 1.0) + (if (it.c >= 3f) 10 else 0) } }.take(mine) }
    val hung = remember(covers) { androidx.compose.runtime.mutableStateListOf<Int>().apply { addAll(wallHung(spots.size, covers.size, stays)) } }
    LaunchedEffect(covers) {
        if (OsAccess.still || covers.size < 3) return@LaunchedEffect
        var next = spots.size
        val r = kotlin.random.Random(covers.size)
        while (true) {
            com.lumera.app.youtube.delayInFront(6_000)
            // (seen ones only: not those under the words)
            val at = spots.indices.filter { spots[it].c < 4f && it !in stays }.randomOrNull(r) ?: return@LaunchedEffect
            var pick = next++ % covers.size
            if (pick in hung) pick = covers.indices.firstOrNull { it !in hung } ?: (stays.size until covers.size).randomOrNull(r) ?: pick
            hung[at] = pick
        }
    }
    Box(Modifier.fillMaxSize().graphicsLayer {
        alpha = shown(); place()
        // (about the middle of the sleeve that plays, which hangs straight)
        if (how == WallHang.Tilted) { rotationZ = -6f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin((left + side / 2).toPx() / size.width, (top + side / 2).toPx() / size.height) }
    }) {
        spots.forEachIndexed { i, at ->
            val near = if (at.c < 3f) 0.62f else 0.12f
            Box(Modifier.offset(left + (tile + gap) * at.c, top + (tile + gap) * at.r).size((tile + gap) * at.s - gap).graphicsLayer { alpha = if (at.r >= 3f) near * foot() else near; shape = RoundedCornerShape(8.dp); clip = true }.background(Yt.Raised)) {
                // (its place taken by one that hangs nowhere, so no song's turn moves the whole wall)
                val here = covers[hung[i].coerceIn(covers.indices)]
                val shows = if (playing == null || coverOf(here) != playing) here else covers.indices.firstOrNull { it !in hung && coverOf(covers[it]) != playing }?.let { covers[it] }
                Crossfade(shows, animationSpec = tween(1_400), label = "wallCover") { u ->
                    if (u != null) AsyncImage(u, null, colorFilter = light, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}
