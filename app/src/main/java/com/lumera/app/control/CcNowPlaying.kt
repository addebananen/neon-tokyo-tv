package com.lumera.app.control

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.R
import com.lumera.app.launcher.GlassInk
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.NeonGlyph
import com.lumera.app.launcher.Track
import kotlinx.coroutines.delay
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale

/**
 * Neon Tokyo OS: Now Playing in the Control Center, as tvOS 26 has it. Whatever plays on the box
 * (YouTube, YouTube Music, Spotify, a film once its player has a media session) heads the panel
 * as a wide tile: the cover, the title, who and where, and the time. OK on it opens a page of its
 * own with the cover large, the time line and the buttons, so a song can be paused, skipped or
 * found again without leaving the film or game in front.
 */
object NowRules {
    /** What the page's controls are, left to right and then top to bottom. */
    enum class Key { Previous, Back, Play, Ahead, Next, Open, Sound, ExtraA, ExtraB, UpNext }

    /** How far Back and Ahead step. */
    const val STEP_MS = 10_000L

    /** From this long a track is a film or a long video: its side buttons step 10 s rather than skip. */
    const val LONG_MS = 10L * 60_000L

    private const val SKIPS = PLAYBACK_SKIP_PREVIOUS or PLAYBACK_SKIP_NEXT
    private const val SEEKS = PLAYBACK_SEEK_TO or PLAYBACK_REWIND or PLAYBACK_FAST_FORWARD

    /**
     * The transport row for a track the app lets do [actions], [duration] long: a song skips
     * between songs; a film or a long video steps 10 s back and ahead; an app that says nothing
     * gets the buttons its length suggests; one that only plays and pauses gets just that.
     */
    fun transport(actions: Long, duration: Long): List<Key> {
        val long = duration >= LONG_MS
        val skips = actions and SKIPS != 0L
        val seeks = actions and SEEKS != 0L
        return when {
            actions == 0L -> if (long) listOf(Key.Back, Key.Play, Key.Ahead) else listOf(Key.Previous, Key.Play, Key.Next)
            long && seeks -> listOf(Key.Back, Key.Play, Key.Ahead)
            skips -> listOf(Key.Previous, Key.Play, Key.Next)
            seeks -> listOf(Key.Back, Key.Play, Key.Ahead)
            else -> listOf(Key.Play)
        }
    }

    /**
     * Every control on the page, in the order the focus takes them. Neon Tokyo OS: the app's own
     * buttons ([extras] of them, two at most: like, shuffle) flank the transport, as Apple Music's
     * shuffle and repeat do; one alone stands at its right.
     */
    fun keys(actions: Long, duration: Long, extras: Int = 0, upNext: Boolean = false): List<Key> {
        val row = transport(actions, duration)
        val withExtras = when {
            extras >= 2 -> listOf(Key.ExtraA) + row + Key.ExtraB
            extras == 1 -> row + Key.ExtraB
            else -> row
        }
        // (Neon Tokyo OS: a song's "Up next" line under the buttons opens the app's queue)
        return withExtras + (if (upNext) listOf(Key.UpNext) else emptyList()) + Key.Open + Key.Sound
    }

    /** Where the row of buttons ends: the first of the lines under it. */
    fun rowEnd(keys: List<Key>): Int = keys.indexOfFirst { it == Key.UpNext || it == Key.Open }.let { if (it < 0) keys.size else it }

    /** One of the app's buttons that likes what plays, by its name. */
    fun liking(name: String): Boolean = name.lowercase().let { n -> "dislike" !in n && "down" !in n && ("like" in n || "thumb" in n || "favo" in n || "love" in n || "heart" in n || "library" in n) }

    /** Which of the app's [count] buttons [key] is (ExtraB is the only one when there is one). */
    fun extraAt(key: Key, count: Int): Int? = when (key) {
        Key.ExtraA -> 0.takeIf { count >= 2 }
        Key.ExtraB -> (if (count >= 2) 1 else 0).takeIf { count >= 1 }
        else -> null
    }

    /**
     * Neon Tokyo OS: whether the time line takes the focus (Up from the buttons), where Left and
     * Right step 10 s back and ahead, as tvOS's scrubber does: a track of known length whose app
     * lets it be moved (or says nothing of what it lets).
     */
    fun scrubs(actions: Long, duration: Long): Boolean =
        duration > 0 && (actions == 0L || actions and SEEKS != 0L)

    /** The app can be asked for a place in it (or says nothing of what it lets), not only for a step. */
    fun seeks(actions: Long): Boolean = actions == 0L || actions and PLAYBACK_SEEK_TO != 0L

    /** Where the focus lands as the page opens: on play/pause. */
    fun first(keys: List<Key>): Int = keys.indexOf(Key.Play).coerceAtLeast(0)

    /** "3:07", "1:02:03"; nothing for an unknown time. */
    fun clock(ms: Long): String {
        if (ms < 0) return "--:--"
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** The way the focus moves on the page: along the buttons, then down the two rows under them. */
    fun move(keys: List<Key>, at: Int, dir: Direction): Int? {
        val transport = rowEnd(keys)
        val inRow = at < transport
        return when (dir) {
            Direction.Left -> if (inRow && at > 0) at - 1 else null
            Direction.Right -> if (inRow && at < transport - 1) at + 1 else null
            Direction.Down -> when {
                inRow -> transport.takeIf { it < keys.size }
                at + 1 < keys.size -> at + 1
                else -> null
            }
            Direction.Up -> when {
                inRow -> null
                at == transport -> first(keys)
                else -> at - 1
            }
        }
    }
}

// (PlaybackState's flags, as constants the rules can be tested with off a TV)
private const val PLAYBACK_SKIP_PREVIOUS = 16L
private const val PLAYBACK_SKIP_NEXT = 32L
private const val PLAYBACK_SEEK_TO = 256L
private const val PLAYBACK_REWIND = 8L
private const val PLAYBACK_FAST_FORWARD = 64L

/** The name of the app that plays [track], as the box calls it. */
internal fun nowAppName(context: Context, track: Track): String {
    if (track.packageName == context.packageName) {
        val tag = track.tag.orEmpty()
        return when {
            tag.contains("youtube", ignoreCase = true) ->
                if (runCatching { com.lumera.app.youtube.YtPlayback.state.value.songMode }.getOrDefault(false)) "YouTube Music" else "YouTube"
            else -> "Neon Tokyo"
        }
    }
    // (Home's own name for it, so a button and a tile never call one app two things: h12)
    if (com.lumera.app.os.NeonOs.active && track.packageName in com.lumera.app.launcher.HomeCatalog.YtMusic.packages) return com.lumera.app.launcher.HomeCatalog.YtMusic.name
    return runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(track.packageName, 0)).toString()
    }.getOrNull() ?: when {
        // (the TV's YouTube Music is com.google.android.youtube.tvmusic: never "Tvmusic")
        track.packageName.contains("youtube.music") || track.packageName.contains("ytmusic") || track.packageName.contains("tvmusic") -> "YouTube Music"
        track.packageName.startsWith("com.google.android.youtube") -> "YouTube"
        track.packageName.contains("spotify") -> "Spotify"
        else -> track.packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }
}

/** A video's picture is wide; a song's cover is square. */
/** Neon Tokyo OS: a song whose app shares what comes after it: its "Up next" line opens the queue. */
internal fun Track.hasQueue(): Boolean = queue.isNotEmpty() && !wideArt()

internal fun Track.wideArt(): Boolean {
    val a = art
    if (a != null) return a.width > a.height * 1.25f
    return duration >= NowRules.LONG_MS || tag?.contains("film", ignoreCase = true) == true
}

private val Body = FontFamily(Font(R.font.outfit_medium, FontWeight.Medium))
private val Ink = GlassInk
private val Line = Color.White.copy(alpha = 0.24f)

/** Where the track is now, ticking on twice a second while it plays (drawn from a state, never recomposing the page). */
@Composable
internal fun rememberPosition(track: Track): androidx.compose.runtime.LongState {
    // (the same song told of again a moment off where it was counted to: the count stands until the song is there,
    // it never ticks back a second and on two; a real step back is further than that)
    val last = remember(track.packageName, track.title) { longArrayOf(Long.MIN_VALUE) }
    fun now(): Long = track.positionNow().let { at -> if (com.lumera.app.os.NeonOs.active && track.playing && last[0] - at in 1..1_500) last[0] else at }.also { last[0] = it }
    val pos = remember(track) { mutableLongStateOf(now()) }
    LaunchedEffect(track) {
        while (true) {
            pos.longValue = now()
            if (!track.playing) break
            // (on the second itself, so each stands as long as the next)
            delay(if (com.lumera.app.os.NeonOs.active) (1_000L - Math.floorMod(track.positionNow(), 1_000L) + 12L).coerceIn(200L, 1_012L) else 500L)
        }
    }
    return pos
}

@Composable
private fun Cover(track: Track, modifier: Modifier) {
    val art = track.art
    when {
        art != null -> Image(art.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
        !track.artUri.isNullOrBlank() -> AsyncImage(track.artUri, null, modifier, contentScale = ContentScale.Crop)
        else -> Box(
            modifier.drawBehind { drawRect(Brush.linearGradient(listOf(Color(0xFF2A1450), Color(0xFF0B2A4A)))) },
            contentAlignment = Alignment.Center
        ) { NeonGlyph(Glyph.Note, Color.White.copy(alpha = 0.7f), Modifier.size(22.dp), plain = true) }
    }
}

/**
 * Text that runs through its box fades out at its sides instead of being cut (while [on]): at the
 * right while it waits, at both once it [runs] (critic h4: the waiting title's first letter faded).
 */
private fun Modifier.fadedEdges(runs: () -> Boolean = { true }, on: () -> Boolean): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        if (!on()) return@drawWithContent
        // (24 dp: at 14 the running title's first letter was cut more than faded, h5)
        val f = (24.dp.toPx() / size.width).coerceIn(0f, 0.3f)
        val left = if (runs()) f else 0.0001f
        drawRect(
            Brush.horizontalGradient(0f to (if (runs()) Color.Transparent else Color.Black), left to Color.Black, 1f - f to Color.Black, 1f to Color.Transparent),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
        )
    }

/** The thin line of how far it has come: white on a faint track, dark on the white plate in focus. */
private fun Modifier.timeLine(done: () -> Float, lit: () -> Float, fill: Color = Color.White): Modifier = drawBehind {
    val r = CornerRadius(size.height / 2f)
    val l = lit()
    drawRoundRect(lerp(Line, Ink.copy(alpha = 0.18f), l), cornerRadius = r)
    drawRoundRect(if (fill == Color.White) lerp(Color.White, Ink, l) else fill, size = Size(size.width * done().coerceIn(0f, 1f), size.height), cornerRadius = r)
}

/**
 * Neon Tokyo OS: a YouTube video's place in YouTube's red, as the YouTube shelf, the switcher and
 * the player show it; every other app's in white (h10: red on the shelf, white here).
 */
internal fun Track.lineColour(): Color {
    if (!com.lumera.app.os.NeonOs.active) return Color.White
    val tagged = tag.orEmpty().contains("youtube", ignoreCase = true) && !runCatching { com.lumera.app.youtube.YtPlayback.state.value.songMode }.getOrDefault(false)
    val app = packageName.startsWith("com.google.android.youtube") && !packageName.contains("music") && !packageName.contains("tvmusic")
    return if (tagged || app) com.lumera.app.launcher.YtShelf.RED else Color.White
}

/**
 * The Now Playing tile at the head of the front page: cover, title, the artist (or channel) and
 * the app, the time line, and whether it plays. Clear glass at rest, the white plate in focus.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NowTile(model: CcModel, focused: Boolean, pane: Modifier.(lit: () -> Float) -> Modifier) {
    val track = model.track ?: return
    val context = LocalContext.current
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(120), label = "NowLit")
    val scale by animateFloatAsState(if (focused) 1.035f else 1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "NowScale")
    val pos = rememberPosition(track)
    val app = remember(track.packageName, track.tag, track.title) { nowAppName(context, track) }
    val wide = remember(track.art, track.duration, track.tag) { track.wideArt() }
    val ink = lerp(Color.White, Ink, lit)
    val small = lerp(Color.White.copy(alpha = 0.74f), Ink.copy(alpha = 0.62f), lit)
    Row(
        Modifier
            .fillMaxSize()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .pane { lit }
            .padding(start = 8.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The cover with the app's own mark on its corner (critic h1: "· YouTube" cost the line its
        // words; the mark says whose it is in less room)
        Box(Modifier.height(54.dp).width(if (wide) 96.dp else 54.dp)) {
            Cover(track, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)))
            AppMark(track, Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp).size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            // In focus a title too long for the tile runs through it, after a beat, as tvOS's do
            RunningTitle(track.title, focused, TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = ink, shadow = shadeOf(lit)))
            // (whether it plays stands at the end of this line: beside both it took a fifth of the
            // title's width, "Tokyo after…", h12)
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    track.artist?.takeIf { it.isNotBlank() } ?: app, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = small, shadow = shadeOf(lit))
                )
                Spacer(Modifier.width(10.dp))
                // Playing: the bars of a meter; paused: the pause mark, so the state reads at a glance
                if (track.playing) Bars(ink, Modifier.size(12.dp)) else NeonGlyph(Glyph.Pause, { ink }, Modifier.size(12.dp), plain = true)
            }
            if (track.duration > 0 && track.position >= 0) {
                Spacer(Modifier.height(7.dp))
                Box(Modifier.fillMaxWidth().height(3.dp).timeLine({ pos.longValue.toFloat() / track.duration }, { lit }, track.lineColour()))
            }
        }
    }
}

/** How fast a long title runs through the Now Playing tile, and the gap before it comes round. */
private val MarqueeSpeed = 34.dp
private val MarqueeGap = 48.dp

/**
 * A title too long for its room, running through it while [run], as tvOS's do: it waits a second
 * cut at a word with its "…", as it stands out of focus, runs through once at an even pace until its
 * start comes round again, and rests there 2.5 s. Both edges fade while it moves and neither at rest
 * (h4: its first letter; h11: a resting title faded away in the middle of a letter). Its own clock
 * moves both the words and the fade: h6 caught basicMarquee's run and the fade's guess at it drifting
 * apart on a slow frame, the title resting mid-word between hard edges. One that fits stays whole.
 */
@Composable
private fun RunningTitle(text: String, run: Boolean, style: TextStyle) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    var boxW by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val textW = remember(text, style.fontSize, density) { measurer.measure(text, style = style, softWrap = false, maxLines = 1).size.width }
    val offset = remember(text) { Animatable(0f) }
    // (on its way through: only then is it laid out whole, with its edges fading)
    var going by remember(text) { mutableStateOf(false) }
    val long = run && boxW in 1 until textW
    val gap = with(density) { MarqueeGap.toPx() }
    LaunchedEffect(text, long) {
        going = false
        offset.snapTo(0f)
        if (!long) return@LaunchedEffect
        val speed = with(density) { MarqueeSpeed.toPx() } / 1000f
        val dist = textW + gap
        val ms = (dist / speed).toInt().coerceAtLeast(1)
        delay(1000)
        while (true) {
            going = true
            offset.animateTo(dist, tween(ms, easing = androidx.compose.animation.core.LinearEasing))
            going = false
            offset.snapTo(0f)
            delay(2500)
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { boxW = it.width }
            .fadedEdges({ offset.value > 0f }) { going }
            .clipToBounds()
    ) {
        if (!going) {
            WordCutLine(text, style)
            return@Box
        }
        val whole = Modifier.wrapContentWidth(Alignment.Start, unbounded = true)
        BasicText(
            text, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
            modifier = whole.graphicsLayer { translationX = -offset.value },
            style = style
        )
        // (the start coming round behind it, so the run ends where it began, with no jump)
        BasicText(
            text, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
            modifier = whole.graphicsLayer { translationX = textW + gap - offset.value },
            style = style
        )
    }
}

/** The box's "playing" mark where a list says what plays (the queue's head): the bars, or the pause mark. */
@Composable
internal fun PlayingMark(playing: Boolean, color: Color, modifier: Modifier) {
    if (playing) Bars(color, modifier) else NeonGlyph(Glyph.Pause, { color }, modifier, plain = true)
}

/** Three bars that rise and fall while something plays: the box's "playing" mark. */
@Composable
private fun Bars(color: Color, modifier: Modifier) {
    val t = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = SystemClock.uptimeMillis()
        while (true) {
            t.floatValue = (SystemClock.uptimeMillis() - start) / 1000f
            delay(66)
        }
    }
    Canvas(modifier) {
        val w = size.width / 5f
        // (the middle bar always the tallest, so the three never stand level and read as a pause
        // mark: critic h4, h8)
        val levels = com.lumera.app.launcher.MeterBars.levels(t.floatValue)
        for (i in 0 until 3) {
            val h = size.height * levels[i]
            drawRoundRect(color, topLeft = Offset(i * 2f * w, size.height - h), size = Size(w, h), cornerRadius = CornerRadius(w / 2f))
        }
    }
}

private fun shadeOf(lit: Float) = Shadow(Color.Black.copy(alpha = 0.5f * (1f - lit)), Offset(0f, 1f), 6f)

/**
 * The Now Playing page: the cover large (a song's square with its glow, a video's wide frame),
 * the title and who, the time line with the time gone and left, the buttons, and under them the
 * way into the app and the sound output.
 */
@Composable
internal fun NowPage(model: CcModel, width: Int, pane: Modifier.(lit: () -> Float) -> Modifier) {
    val track = model.track ?: return
    val context = LocalContext.current
    val keys = remember(track.actions, track.duration, track.extras.size, track.queue.isEmpty(), track.art) { NowRules.keys(track.actions, track.duration, track.extras.size, track.hasQueue()) }
    val focus = keys.getOrNull(model.row)
    val pos = rememberPosition(track)
    val app = remember(track.packageName, track.tag, track.title) { nowAppName(context, track) }
    val wide = remember(track.art, track.duration, track.tag) { track.wideArt() }
    Column(Modifier.width(width.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PageHead("Now playing")
        Spacer(Modifier.height(4.dp))
        val coverShape = RoundedCornerShape(if (wide) 16.dp else 18.dp)
        // (critic h1: the page ran to 25 px off the screen's foot; the cover gives the room, so the
        // page ends where every other page of the panel does)
        // (h4: a video's page still ended 15 px under a song's: its frame 220 wide, so both end alike)
        val coverW = (width - 8).coerceAtMost(220)
        // (critic h2: a song's page still ran 46 px longer than the front page: a smaller square)
        // (h5: "Up next" cramped between the buttons and Open: the square gives it 6 dp)
        val coverMod = if (wide) Modifier.width(coverW.dp).height((coverW * 9f / 16f).dp) else Modifier.size(112.dp)
        // The cover's own colour as a soft light round it, as the music shelf's widget glows: a
        // round pool that fades out before the page's title and the panel's sides (no edge to it)
        val glow = remember(track.art) { track.art?.let { vividOf(it) } ?: Color(0xFF39C4FF) }
        Box(
            coverMod.drawBehind {
                val c = Offset(size.width / 2f, size.height * 0.6f)
                // (one strength for both shapes: the wide frame's light was barely there; critic h3
                // still measured it at +4..13 on the panel: brighter)
                val r = size.width * (if (wide) 0.66f else 0.8f)
                // squashed so it is gone a little above the cover's top
                val ky = ((c.y + 12.dp.toPx()) / r).coerceAtMost(1f)
                scale(1f, ky, pivot = c) {
                    drawCircle(
                        Brush.radialGradient(
                            0f to glow.copy(alpha = if (wide) 0.62f else 0.52f), 0.5f to glow.copy(alpha = if (wide) 0.27f else 0.23f), 1f to Color.Transparent,
                            center = c, radius = r
                        ),
                        radius = r, center = c
                    )
                }
            }
        ) {
            Cover(track, Modifier.fillMaxSize().clip(coverShape))
        }
        Spacer(Modifier.height(10.dp))
        BasicText(
            track.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            style = TextStyle(fontFamily = Body, fontSize = 15.sp, lineHeight = 18.sp, color = Color.White, textAlign = TextAlign.Center, shadow = shadeOf(0f))
        )
        Spacer(Modifier.height(2.dp))
        TimeText(
            // (a film or a long video says when it ends, by the box's clock, as tvOS's player does, and
            // while paused that it is: the end time then stood still and wrong as the clock went on
            // (h10). It stood between the two times under the line, where "18:53  Ends at 18:39" read
            // as two clock times (round 60): with the channel now)
            {
                (listOfNotNull(track.artist, track.album?.takeIf { !wide }).distinct().ifEmpty { listOf(app) } +
                    (if (track.duration < NowRules.LONG_MS || track.position < 0) emptyList()
                    else listOf(if (!track.playing) "Paused" else "ends " + com.lumera.app.os.osClock(context, System.currentTimeMillis() + (track.duration - pos.longValue).coerceAtLeast(0L)))))
                    .joinToString(" \u00b7 ")
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.72f), textAlign = TextAlign.Center, shadow = shadeOf(0f))
        )
        if (track.duration > 0 && track.position >= 0) {
            Spacer(Modifier.height(8.dp))
            // (Neon Tokyo OS: Up from the buttons gives the line the focus: it grows, its place
            // gets a knob, and Left and Right step 10 s through the track)
            val scrub by animateFloatAsState(if (model.nowScrub) 1f else 0f, tween(160), label = "NowScrub")
            val chipText = androidx.compose.ui.text.rememberTextMeasurer()
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(12.dp),
                contentAlignment = Alignment.Center
            ) {
                // (h8: in focus only a 12 px knob said so: the line doubles in height and the
                // knob carries a soft ring of light, as a focused key does)
                Box(
                    Modifier.fillMaxWidth().height(4.dp + 4.dp * scrub)
                        .timeLine({ pos.longValue.toFloat() / track.duration }, { 0f }, track.lineColour())
                        .drawWithContent {
                            drawContent()
                            if (scrub > 0.01f) {
                                val x = size.width * (pos.longValue.toFloat() / track.duration).coerceIn(0f, 1f)
                                val r = 6.dp.toPx() * scrub
                                val c = Offset(x, size.height / 2f)
                                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.3f * scrub), Color.Transparent), center = c, radius = r * 2.4f), r * 2.4f, c)
                                // (its shadow soft and right under it, never set off to one side: h9)
                                val sr = r + 5.dp.toPx()
                                drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.34f * scrub), 0.55f to Color.Black.copy(alpha = 0.16f * scrub), 1f to Color.Transparent, center = c, radius = sr), sr, c)
                                drawCircle(Color.White.copy(alpha = scrub), r, c)
                                // and where it stands, on a small chip, as tvOS's scrubber says (h9);
                                // under the line, where the times are: over it the chip stood on the
                                // channel's name and against the title (h13)
                                val label = chipText.measure(
                                    NowRules.clock(pos.longValue),
                                    TextStyle(fontFamily = Body, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Ink, fontFeatureSettings = "tnum")
                                )
                                val padX = 7.dp.toPx()
                                val padY = 2.5.dp.toPx()
                                val cw = label.size.width + padX * 2f
                                val ch = label.size.height + padY * 2f
                                val left = (x - cw / 2f).coerceIn(0f, (size.width - cw).coerceAtLeast(0f))
                                val top = size.height / 2f + r + 4.dp.toPx()
                                drawRoundRect(Color.White.copy(alpha = 0.95f * scrub), Offset(left, top), androidx.compose.ui.geometry.Size(cw, ch), androidx.compose.ui.geometry.CornerRadius(ch / 2f))
                                drawText(label, topLeft = Offset(left + padX, top + padY), alpha = scrub)
                            }
                        }
                )
            }
            Spacer(Modifier.height(1.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                // (digits of one width, so the time never jitters as it counts)
                // (the times light up while the line has the focus, as they are what moves then)
                val time = TextStyle(fontFamily = Body, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.75f + 0.25f * scrub), fontFeatureSettings = "tnum", shadow = shadeOf(0f))
                // (while the line has the focus the chip over the knob says it: once is enough, h11)
                TimeText({ NowRules.clock(pos.longValue) }, time, Modifier.graphicsLayer { alpha = 1f - scrub })
                Spacer(Modifier.weight(1f))
                // (and the time left gives way as the chip comes up to it)
                TimeText({ "\u2212" + NowRules.clock((track.duration - pos.longValue).coerceAtLeast(0L)) }, time, Modifier.graphicsLayer {
                    alpha = 1f - scrub * ((pos.longValue.toFloat() / track.duration - 0.72f) / 0.06f).coerceIn(0f, 1f)
                })
            }
        } else Spacer(Modifier.height(10.dp))
        // (a video's line takes the focus: the time under its knob is clear of the play button, h18)
        Spacer(Modifier.height(if (wide) 20.dp else 12.dp))
        // The transport: the middle button larger, as Apple's play button is
        // (the app's own buttons at the ends, smaller: the row stays inside the page)
        Row(horizontalArrangement = Arrangement.spacedBy(if (track.extras.size >= 2) 14.dp else if (track.extras.isNotEmpty()) 18.dp else 22.dp), verticalAlignment = Alignment.CenterVertically) {
            // (Up next is the line under them, not a key: it stood here as a blank round one)
            keys.filter { it != NowRules.Key.Open && it != NowRules.Key.Sound && it != NowRules.Key.UpNext }.forEach { key ->
                val extra = NowRules.extraAt(key, track.extras.size)?.let { track.extras.getOrNull(it) }
                RoundKey(key, track.playing, focus == key && !model.nowScrub, model.pressedKey(key), pane, extra)
            }
        }
        // A song's playlist: what comes after it, under the buttons (Next goes there)
        val upNext = track.upNext ?: track.queue.firstOrNull()?.title
        if (!wide && upNext != null) {
            // (Neon Tokyo OS: where the app shares its queue it is a row as the two under it are, the
            // next song's cover and name on it, and opens the whole queue, as tvOS's Up Next does;
            // h11: a line of small grey words between two kinds of buttons never read as one)
            if (NowRules.Key.UpNext in keys) {
                val cover = track.queue.firstOrNull { it.title == upNext }?.art
                val song: (@Composable (Float) -> Unit)? = if (cover == null) null else @Composable { _: Float ->
                    val image = remember(cover) { cover.asImageBitmap() }
                    Image(image, null, Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)), contentScale = ContentScale.Crop)
                }
                Spacer(Modifier.height(12.dp))
                NowRow(Glyph.Note, upNext, null, focus == NowRules.Key.UpNext, pane, chevron = true, over = "Up next", mark = song)
                Spacer(Modifier.height(6.dp))
            } else {
                Spacer(Modifier.height(10.dp))
                BasicText(
                    "Up next \u00b7 $upNext", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 30.dp),
                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center, shadow = shadeOf(0f))
                )
                Spacer(Modifier.height(9.dp))
            }
        } else Spacer(Modifier.height(14.dp))
        // The app's own icon on its row, and the sound's own device (AirPods, a soundbar) on its,
        // as the front page's tile draws it
        // (no arrow: it leaves the Control Center for the app, and the arrow says a page of the
        // Control Center's own comes, as Sound output's does: h9)
        NowRow(Glyph.Play, "Open $app", null, focus == NowRules.Key.Open, pane, chevron = false, mark = { l ->
            // (in the same glass well the Sound output row's mark has, lit or not: critic h4 saw
            // one row lose its well in focus and the other keep it)
            Box(
                Modifier.size(30.dp).drawBehind { drawCircle(lerp(Color.White.copy(alpha = 0.14f), Ink.copy(alpha = 0.08f), l)) },
                contentAlignment = Alignment.Center
            ) { AppMark(track, Modifier.size(22.dp), plate = false) }
        })
        Spacer(Modifier.height(6.dp))
        val out = model.soundAsked ?: model.connected?.name ?: model.wired?.let { if (it.inUse == com.lumera.app.launcher.WiredOutput.Hdmi) "Soundbar" else null } ?: "TV speakers"
        NowRow(soundGlyph(model), "Sound output", out, focus == NowRules.Key.Sound, pane, chevron = true)
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun TimeText(text: () -> String, style: TextStyle, modifier: Modifier = Modifier) {
    // (re-read each time the position ticks; a tiny text, cheap to set)
    BasicText(text(), modifier = modifier, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** A page's title, with the back chevron the other pages have. */
@Composable
private fun PageHead(title: String) {
    Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(13.dp)) {
            val k = size.minDimension / 100f
            val p = Path().apply { moveTo(64f * k, 14f * k); lineTo(28f * k, 50f * k); lineTo(64f * k, 86f * k) }
            drawPath(p, Color.White, style = Stroke(width = 13f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Spacer(Modifier.width(9.dp))
        BasicText(title, style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Color.White, shadow = shadeOf(0f)))
    }
}

/** One of the round transport buttons, glass at rest and white in focus; play/pause the larger. */
@Composable
private fun RoundKey(key: NowRules.Key, playing: Boolean, focused: Boolean, pressedAt: Long?, pane: Modifier.(lit: () -> Float) -> Modifier, extra: com.lumera.app.launcher.TrackExtra? = null) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(120), label = "NowKeyLit")
    // (8 %: the round keys grew more than every other control: critic h2)
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "NowKeyScale")
    val dip = remember { Animatable(1f) }
    LaunchedEffect(pressedAt) {
        if (pressedAt == null) return@LaunchedEffect
        dip.snapTo(0.9f)
        dip.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium))
    }
    val big = key == NowRules.Key.Play
    val side = if (big) 56.dp else if (extra != null) 36.dp else 44.dp
    Box(
        Modifier.size(side).graphicsLayer { val s = scale * dip.value; scaleX = s; scaleY = s }.clip(CircleShape).pane { lit },
        contentAlignment = Alignment.Center
    ) {
        val ink = { lerp(Color.White, Ink, lit) }
        when (key) {
            // (filled, as tvOS draws its transport: critic h3 found the outlined play a hairline
            // beside the heavier skip keys)
            NowRules.Key.Play -> SolidMark(if (playing) Mark.Pause else Mark.Play, ink, Modifier.size(21.dp).padding(start = if (playing) 0.dp else 2.dp))
            // (critic h4: the skip marks were 22 % of their key, tvOS draws them near half)
            NowRules.Key.Previous -> SolidMark(Mark.Previous, ink, Modifier.size(20.dp))
            NowRules.Key.Next -> SolidMark(Mark.Next, ink, Modifier.size(20.dp))
            NowRules.Key.Back -> Skip(back = true, ink, Modifier.size(26.dp))
            NowRules.Key.Ahead -> Skip(back = false, ink, Modifier.size(26.dp))
            // (one that is on wears its colour, at rest and on the white plate alike: a liked song's
            // filled heart in the same white as every key said nothing from the sofa: h11)
            NowRules.Key.ExtraA, NowRules.Key.ExtraB -> extra?.let { e ->
                ExtraMark(e, if (e.on) ({ if (NowRules.liking(e.name)) lerp(Color(0xFFFF6B8E), Color(0xFFE0174E), lit) else lerp(Color(0xFF6FD6FF), Color(0xFF0A78B8), lit) }) else ink, Modifier.size(18.dp))
            }
            else -> Unit
        }
    }
}

/**
 * One of the app's own buttons: its own icon in the key's ink where the app gave one, else a mark
 * of the box's own for what its name says (a heart for a like, crossed arrows for shuffle, a loop
 * for repeat, three dots for anything else); [TrackExtra.on] fills the heart.
 */
@Composable
private fun ExtraMark(extra: com.lumera.app.launcher.TrackExtra, ink: () -> Color, modifier: Modifier) {
    val icon = extra.icon
    if (icon != null) {
        val bitmap = remember(icon) { icon.asImageBitmap() }
        Image(bitmap, extra.name, modifier, colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(ink()))
        return
    }
    val name = extra.name.lowercase()
    Canvas(modifier) {
        val c = ink()
        val s = size.minDimension
        val w = s * 0.12f
        when {
            NowRules.liking(name) -> {
                val heart = Path().apply {
                    moveTo(s * 0.5f, s * 0.86f)
                    cubicTo(s * 0.08f, s * 0.58f, s * 0.02f, s * 0.3f, s * 0.2f, s * 0.18f)
                    cubicTo(s * 0.34f, s * 0.08f, s * 0.46f, s * 0.16f, s * 0.5f, s * 0.28f)
                    cubicTo(s * 0.54f, s * 0.16f, s * 0.66f, s * 0.08f, s * 0.8f, s * 0.18f)
                    cubicTo(s * 0.98f, s * 0.3f, s * 0.92f, s * 0.58f, s * 0.5f, s * 0.86f)
                    close()
                }
                if (extra.on) drawPath(heart, c) else drawPath(heart, c, style = Stroke(width = w * 0.85f, join = StrokeJoin.Round))
            }
            "shuffle" in name -> {
                val st = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round)
                // (two ways that cross and go on level, each with an open head: crossed straight into its
                // head it closed into a loop, h16)
                drawPath(Path().apply { moveTo(s * 0.05f, s * 0.27f); lineTo(s * 0.22f, s * 0.27f); lineTo(s * 0.62f, s * 0.73f); lineTo(s * 0.92f, s * 0.73f) }, c, style = st)
                drawPath(Path().apply { moveTo(s * 0.05f, s * 0.73f); lineTo(s * 0.22f, s * 0.73f); lineTo(s * 0.36f, s * 0.57f) }, c, style = st)
                drawPath(Path().apply { moveTo(s * 0.49f, s * 0.42f); lineTo(s * 0.62f, s * 0.27f); lineTo(s * 0.92f, s * 0.27f) }, c, style = st)
                for (y in listOf(0.27f, 0.73f)) drawPath(Path().apply { moveTo(s * 0.79f, s * (y - 0.15f)); lineTo(s * 0.94f, s * y); lineTo(s * 0.79f, s * (y + 0.15f)) }, c, style = st)
            }
            "repeat" in name || "loop" in name -> {
                val st = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawRoundRect(c, Offset(s * 0.12f, s * 0.26f), Size(s * 0.76f, s * 0.48f), CornerRadius(s * 0.18f), style = st)
                drawPath(Path().apply { moveTo(s * 0.5f, s * 0.12f); lineTo(s * 0.64f, s * 0.26f); lineTo(s * 0.5f, s * 0.4f) }, c, style = st)
            }
            else -> repeat(3) { i -> drawCircle(c, s * 0.08f, Offset(s * (0.22f + 0.28f * i), s * 0.5f)) }
        }
    }
}

/** 10 s back or ahead: a round arrow with the seconds in it, as every TV player draws it. */
@Composable
private fun Skip(back: Boolean, ink: () -> Color, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = ink()
            // (as heavy as the filled play beside it: critic h4 read the 10 s arcs as hairlines)
            val w = size.minDimension * 0.11f
            val r = size.minDimension * 0.41f
            val centre = Offset(size.width / 2f, size.height / 2f)
            // a circle open over a quarter, from the top round to the side, the head at the top
            // pointing the way it turns (Material's replay mark; mirrored for ahead)
            drawArc(c, -90f, if (back) 270f else -270f, false,
                topLeft = Offset(centre.x - r, centre.y - r), size = Size(2 * r, 2 * r), style = Stroke(width = w, cap = StrokeCap.Round))
            val d = if (back) -1f else 1f
            val top = Offset(centre.x, centre.y - r)
            val head = Path().apply {
                moveTo(top.x + d * r * 0.44f, top.y)
                lineTo(top.x, top.y - r * 0.32f)
                lineTo(top.x, top.y + r * 0.32f)
                close()
            }
            drawPath(head, c)
        }
        BasicText(
            "10",
            style = TextStyle(fontFamily = Body, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = ink(), textAlign = TextAlign.Center),
            modifier = Modifier.padding(top = 1.dp)
        )
    }
}

/** A row under the buttons, as the Control Center's lists draw theirs. */
@Composable
private fun NowRow(
    glyph: Glyph, title: String, value: String?, focused: Boolean, pane: Modifier.(lit: () -> Float) -> Modifier,
    chevron: Boolean = false, over: String? = null, mark: (@Composable (lit: Float) -> Unit)? = null
) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(120), label = "NowRowLit")
    val scale by animateFloatAsState(if (focused) 1.03f else 1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "NowRowScale")
    val ink = lerp(Color.White, Ink, lit)
    Row(
        // (Neon Tokyo OS: as wide as the front page's tiles at rest, as the list pages' rows are)
        Modifier.fillMaxWidth().padding(horizontal = if (com.lumera.app.os.NeonOs.active) 0.dp else 4.dp).height(42.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(50))
            .pane { lit }
            // (only the plate grows, the words keep their place: round 61)
            .graphicsLayer { scaleX = 1f / scale; scaleY = 1f / scale }
            .padding(start = 8.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (mark != null) mark(lit) else Box(
            Modifier.size(30.dp).drawBehind { drawCircle(lerp(Color.White.copy(alpha = 0.14f), Ink.copy(alpha = 0.08f), lit)) },
            contentAlignment = Alignment.Center
        ) { NeonGlyph(glyph, { ink }, Modifier.size(15.dp), plain = true) }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            // (what the row is, small over what is in it: "Up next" over the song)
            if (over != null) BasicText(over, maxLines = 1, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, lineHeight = 12.sp, color = lerp(Color.White.copy(alpha = 0.7f), Ink.copy(alpha = 0.65f), lit), shadow = shadeOf(lit)))
            BasicText(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Body, fontSize = 13.sp, lineHeight = if (over != null) 15.sp else androidx.compose.ui.unit.TextUnit.Unspecified, color = ink, shadow = shadeOf(lit)))
        }
        value?.let {
            BasicText(it, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp),
                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = lerp(Color.White.copy(alpha = 0.6f), Ink.copy(alpha = 0.6f), lit)))
        }
        if (chevron) {
            Spacer(Modifier.width(8.dp))
            Canvas(Modifier.size(10.dp)) {
                val k = size.minDimension / 100f
                val p = Path().apply { moveTo(36f * k, 14f * k); lineTo(72f * k, 50f * k); lineTo(36f * k, 86f * k) }
                drawPath(p, ink.copy(alpha = 0.7f), style = Stroke(width = 12f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/**
 * Whose it is, as a mark: the app's own icon in a circle (as banners and notices draw apps), or
 * for the OS's own players their own mark (YouTube's red, the film app's icon). [plate] puts it
 * on a dark ring, for sitting on a cover's corner.
 */
@Composable
private fun AppMark(track: Track, modifier: Modifier, plate: Boolean = true) {
    val context = LocalContext.current
    val own = track.packageName == context.packageName
    val youtube = own && track.tag.orEmpty().contains("youtube", ignoreCase = true)
    val icon by produceState<ImageBitmap?>(null, track.packageName, youtube) {
        if (youtube) return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.lumera.app.overlay.OsBanners.appIcon(context, track.packageName) }
    }
    Box(
        modifier
            .then(if (plate) Modifier.drawBehind { drawCircle(Color(0xFF0B1226).copy(alpha = 0.85f), radius = size.minDimension / 2f + 1.5.dp.toPx()) } else Modifier)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        val shown = icon
        when {
            shown != null -> Image(shown, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            // The OS's own YouTube: YouTube's own mark, the red play button filled, as its tile and
            // its app show it (critic h5 read the outlined mark on a grey drop in a well as a double ring)
            youtube -> Box(
                Modifier.fillMaxSize().then(if (plate) Modifier.drawBehind { drawCircle(Color(0xFF151B33)) } else Modifier),
                contentAlignment = Alignment.Center
            ) { YouTubeButton(Modifier.fillMaxSize(if (plate) 0.66f else 0.86f)) }
            else -> {
                // (no icon to read: the app's mark from the box's own set, in its colour)
                val (glyph, tint) = when {
                    youtube -> Glyph.YouTube to Color(0xFFFF1F3D)
                    track.packageName.contains("music") -> Glyph.YtMusic to Color(0xFFFF6FB5)
                    track.packageName.contains("spotify") -> Glyph.Spotify to Color(0xFF1ED760)
                    else -> Glyph.Note to Color.White
                }
                // (on its row the well round it is the drop of glass the Sound output row's mark
                // has: no second drop inside it, h5's double ring)
                Box(Modifier.fillMaxSize().then(if (plate) Modifier.drawBehind { drawCircle(Color(0xFF151B33)) } else Modifier), contentAlignment = Alignment.Center) {
                    // (in a row's well as large as the Sound row's mark: h6 measured YT Music's 12 px)
                    NeonGlyph(glyph, { tint }, Modifier.fillMaxSize(if (plate) 0.62f else 0.84f), plain = true)
                }
            }
        }
    }
}

/** YouTube's play button: the red rounded plate, the white play mark in it. */
@Composable
private fun YouTubeButton(modifier: Modifier) {
    Spacer(
        modifier.drawBehind {
            val w = size.width
            val h = w * 0.7f
            val top = (size.height - h) / 2f
            drawRoundRect(Color(0xFFFF0033), Offset(0f, top), Size(w, h), CornerRadius(h * 0.3f))
            val cx = w * 0.52f
            val cy = top + h / 2f
            val t = h * 0.42f
            val play = androidx.compose.ui.graphics.Path().apply {
                moveTo(cx - t * 0.42f, cy - t / 2f)
                lineTo(cx + t * 0.5f, cy)
                lineTo(cx - t * 0.42f, cy + t / 2f)
                close()
            }
            drawPath(play, Color.White)
        }
    )
}

private enum class Mark { Play, Pause, Previous, Next }

/** A transport mark drawn filled, its corners softly rounded. */
@Composable
private fun SolidMark(mark: Mark, ink: () -> Color, modifier: Modifier) {
    Spacer(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            fun tri(x0: Float, x1: Float, top: Float, foot: Float) = Path().apply {
                moveTo(x0 * w, top * h); lineTo(x1 * w, 0.5f * h); lineTo(x0 * w, foot * h); close()
            }
            val shapes = when (mark) {
                Mark.Play -> listOf(tri(0.2f, 0.88f, 0.1f, 0.9f))
                Mark.Pause -> listOf(
                    Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0.18f * w, 0.1f * h, 0.4f * w, 0.9f * h, CornerRadius(0.07f * w))) },
                    Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0.6f * w, 0.1f * h, 0.82f * w, 0.9f * h, CornerRadius(0.07f * w))) }
                )
                Mark.Previous -> listOf(
                    tri(0.86f, 0.3f, 0.14f, 0.86f),
                    Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0.12f * w, 0.14f * h, 0.26f * w, 0.86f * h, CornerRadius(0.05f * w))) }
                )
                Mark.Next -> listOf(
                    tri(0.14f, 0.7f, 0.14f, 0.86f),
                    Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0.74f * w, 0.14f * h, 0.88f * w, 0.86f * h, CornerRadius(0.05f * w))) }
                )
            }
            val soften = Stroke(width = 0.08f * w, join = StrokeJoin.Round)
            onDrawBehind {
                val c = ink()
                shapes.forEach { drawPath(it, c); drawPath(it, c, style = soften) }
            }
        }
    )
}

/** The cover's strongest colour, lifted to glow; null for a grey cover. */
internal fun vividOf(art: Bitmap): Color? {
    // The colour the cover is mostly, not its single brightest dot (critic h2: a sunset's thin cyan
    // grid lines won over its sky): the middle of the cover, each colour by how much of it there is
    val small = runCatching { Bitmap.createScaledBitmap(art, 20, 20, true) }.getOrNull() ?: return null
    val hsv = FloatArray(3)
    val bins = FloatArray(12)
    val sums = FloatArray(12)
    for (y in 4 until 16) for (x in 4 until 16) {
        android.graphics.Color.colorToHSV(small.getPixel(x, y), hsv)
        if (hsv[1] < 0.25f || hsv[2] < 0.25f) continue
        val w = hsv[1] * hsv[2]
        val b = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
        bins[b] += w
        sums[b] += w * hsv[0]
    }
    val top = bins.indices.maxByOrNull { bins[it] } ?: return null
    if (bins[top] < 1.2f) return null
    val hue = sums[top] / bins[top]
    // (the one colour floor: no olive or brown glow over the night)
    return com.lumera.app.os.glowOf(Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.75f, 1f))), Color(0xFF39C4FF))
}

/** The CI's stand-ins, since the emulator plays nothing: a song (the music shelf's) or a video. */
internal object NowDemo {
    fun track(kind: String?): Track? = when (kind) {
        "music", "song" -> com.lumera.app.launcher.MusicShelfDemo.track.copy(
            positionAt = SystemClock.elapsedRealtime(), actions = 16L or 32L or 512L or 256L, upNext = "Neon Rain on Shibuya",
            // (YouTube Music's own buttons, as its session offers them: shuffle and a like)
            extras = listOf(com.lumera.app.launcher.TrackExtra("demo.shuffle", "Shuffle"), com.lumera.app.launcher.TrackExtra("demo.like", "Like")),
            // (each with a cover, as YouTube Music's queue hands them over)
            queue = listOf(
                com.lumera.app.launcher.QueueEntry(1, "Neon Rain on Shibuya", "Neon Tokyo FM", cover(0xFF1B2C6B.toInt(), 0xFFD9467A.toInt())),
                com.lumera.app.launcher.QueueEntry(2, "Last Train to Odaiba", "Night Drive Club", cover(0xFF0D3B4F.toInt(), 0xFF39C4FF.toInt())),
                com.lumera.app.launcher.QueueEntry(3, "Glass City Lights", "Neon Tokyo FM", cover(0xFF2A1450.toInt(), 0xFF8E6BFF.toInt())),
                com.lumera.app.launcher.QueueEntry(4, "Ginza After Hours", "Night Drive Club", cover(0xFF3B1630.toInt(), 0xFFFF9A5A.toInt())),
                com.lumera.app.launcher.QueueEntry(5, "Midnight Expressway (Reprise)", "Neon Tokyo FM", cover(0xFF0B2A4A.toInt(), 0xFF5AE0C8.toInt()))
            )
        )
        "video", "youtube" -> Track(
            title = "Tokyo after midnight: a walk through Shinjuku in the rain",
            artist = "Night Walks Japan",
            packageName = "com.neontokyo.os",
            playing = true,
            art = paintVideo(),
            duration = 47L * 60_000L + 12_000L,
            position = 18L * 60_000L + 40_000L,
            positionAt = SystemClock.elapsedRealtime(),
            actions = 256L or 512L or 8L or 64L,
            tag = "neon-youtube"
        )
        else -> null
    }

    /** A small square cover for a song in the stand-in's queue: a night sky from [from] to [to] and a moon. */
    private fun cover(from: Int, to: Int): Bitmap {
        val s = 96f
        val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, s, s, from, to, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, s, s, p)
        p.shader = null
        p.color = 0x66FFFFFF
        c.drawCircle(s * 0.68f, s * 0.32f, s * 0.14f, p)
        return bmp
    }

    /** A rainy neon street at night, 16:9. */
    private fun paintVideo(): Bitmap {
        val w = 640; val h = 360
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0xFF0A0F2E.toInt(), 0xFF2A1048.toInt(), 0xFF0B0B18.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        // buildings with lit windows
        p.shader = null
        val rnd = java.util.Random(7)
        var x = 0f
        while (x < w) {
            val bw = 40f + rnd.nextInt(60)
            val top = 60f + rnd.nextInt(120)
            p.color = 0xFF0D0A1E.toInt()
            c.drawRect(x, top, x + bw, h * 0.78f, p)
            var y = top + 10f
            while (y < h * 0.74f) {
                var wx = x + 6f
                while (wx < x + bw - 8f) {
                    if (rnd.nextInt(3) == 0) { p.color = if (rnd.nextBoolean()) 0xFFFFC46B.toInt() else 0xFF5FD3FF.toInt(); c.drawRect(wx, y, wx + 5f, y + 7f, p) }
                    wx += 11f
                }
                y += 14f
            }
            x += bw + 4f
        }
        // neon signs
        p.shader = RadialGradient(w * 0.3f, h * 0.45f, 90f, intArrayOf(0x88FF3FA4.toInt(), 0x00FF3FA4), null, Shader.TileMode.CLAMP)
        c.drawCircle(w * 0.3f, h * 0.45f, 90f, p)
        p.shader = RadialGradient(w * 0.72f, h * 0.38f, 80f, intArrayOf(0x8800E5FF.toInt(), 0x0000E5FF), null, Shader.TileMode.CLAMP)
        c.drawCircle(w * 0.72f, h * 0.38f, 80f, p)
        p.shader = null
        p.color = 0xFFFF4FA3.toInt(); c.drawRect(w * 0.27f, h * 0.36f, w * 0.33f, h * 0.55f, p)
        p.color = 0xFF39E1FF.toInt(); c.drawRect(w * 0.69f, h * 0.3f, w * 0.75f, h * 0.34f, p)
        // wet street with reflections
        p.shader = LinearGradient(0f, h * 0.78f, 0f, h.toFloat(), intArrayOf(0xFF1A0E2C.toInt(), 0xFF07060F.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, h * 0.78f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        p.color = 0x55FF4FA3; c.drawRect(w * 0.27f, h * 0.8f, w * 0.33f, h * 0.98f, p)
        p.color = 0x5539E1FF; c.drawRect(w * 0.69f, h * 0.8f, w * 0.75f, h * 0.9f, p)
        return bmp
    }
}
