package com.lumera.app.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lumera.app.ui.motion.riseIn
import kotlinx.coroutines.delay
import kotlin.math.sin

/**
 * Neon Tokyo OS: the music Top Shelf. With YT Music or Spotify in focus and that app playing,
 * the song shows over the home screen's own picture: the sharp cover on the right in a neon
 * light, with the title and artist, a level meter that moves with
 * the beat while it plays and lies flat while paused, and how far the song has come. Like the
 * film shelf it sits under the glass and never takes the focus.
 *
 * [apps] are the packages of the music tile in focus, or null when no music tile is.
 */
@Composable
internal fun MusicShelf(apps: List<String>?, home: Boolean, tabsTop: Dp, accent: Color, ignite: () -> Float) {
    val context = LocalContext.current
    val now = remember { NowPlaying(context.applicationContext) }
    // Listens only while a music tile has the focus; the hub is shared with the Today row
    val listening = home && apps != null && !MusicShelfDemo.on
    DisposableEffect(listening) {
        if (listening) now.start()
        onDispose { now.stop() }
    }
    val live by now.track.collectAsState()
    val track = if (MusicShelfDemo.on) MusicShelfDemo.track else live
    val wanted = home && apps != null && track != null && track.packageName in apps
    val on by animateFloatAsState(if (wanted) 1f else 0f, tween(if (wanted) 700 else 420), label = "musicShelf")
    if (on == 0f && !wanted) return
    val song = track ?: return
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = on * ignite() }) {
        val side = remember(song.art, accent) { nightPool(song.art?.let { vivid(it, accent) } ?: accent) }
        // The home screen's own picture stays (Adrian, 2026-12-09); only a soft shade on the right,
        // under the words, so they read over any picture
        Box(
            Modifier.fillMaxSize().drawBehind {
                // (Neon Tokyo OS: the film shelf's one dark side, in a night of the cover's own hue:
                // h12 read the pool behind the words as a grey slab in the sky)
                if (com.lumera.app.os.NeonOs.active) { nightRight(0.8f, 0.62f, side); return@drawBehind }
                val c = Offset(size.width * 0.74f, size.height * 0.30f)
                drawCircle(
                    Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent), center = c, radius = size.width * 0.46f),
                    radius = size.width * 0.46f,
                    center = c
                )
            }
        )
        // The cover's own most vivid colour lights it (the theme's accent when there is no picture)
        val coverArt = song.art
        val glow = remember(coverArt, accent) { coverArt?.let { vivid(it, accent) } ?: accent }
        // Sharp cover, title, artist, meter and progress, on the right above the tabs
        Crossfade(song.title, animationSpec = tween(500), label = "musicText", modifier = Modifier.fillMaxSize()) { key ->
            Box(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        // Lower than the system buttons by a clear gap, its foot just over the row of tiles
                        // (Neon Tokyo OS: 21 dp higher, its words and line clear above the tabs' line
                        // as the Top Shelf's are; round 39 found the artist line on the tabs' baseline, round 40
                        // the art's foot still in the tabs' band: 18 dp more)
                        // (critic h1: one art box with the Top Shelf's standing poster, the same top
                        // and the same height, so the cover and a poster never stand at two heights)
                        // (h11: 20 px under the buttons still: the cover a size smaller, clear of
                        // them and of the tabs' line, its foot on the line the song's time stands on)
                        .then(
                            // (standing on that line, so a title of two lines grows upwards)
                            if (com.lumera.app.os.NeonOs.active) Modifier.padding(end = Side).height(tabsTop - ShelfFoot.RISE - 9.dp)
                            else Modifier.padding(end = Side, top = (tabsTop - 106.dp).coerceAtLeast(104.dp))
                        ),
                    verticalAlignment = Alignment.Bottom
                ) {
                    // A narrow column (a long title takes two lines) so the words stay right of the
                    // wallpaper's subject in the middle of the picture
                    Column(
                        Modifier
                            // (wide enough that a usual song name stands on one line, so the
                            // block stays clear of the tile row: round 22 saw it crowd the tiles)
                            .widthIn(max = if (com.lumera.app.os.NeonOs.active) 330.dp else 220.dp)
                            // (on the shelf's dark side in Neon Tokyo OS; elsewhere a soft pool of night)
                            .then(if (com.lumera.app.os.NeonOs.active) Modifier else Modifier.drawBehind {
                                val c = Offset(size.width * 0.62f, size.height * 0.55f)
                                val r = maxOf(size.width, size.height) * 0.95f
                                drawCircle(Brush.radialGradient(listOf(Color(0x5C020814), Color(0x24020814), Color.Transparent), center = c, radius = r), r, c)
                            }),
                        horizontalAlignment = Alignment.End
                    ) {
                        // (Neon Tokyo OS: the meter stands in the bar's row, not alone over the title)
                        val os = com.lumera.app.os.NeonOs.active
                        if (!os) {
                            Meter(song.playing, glow, Modifier.riseIn(40, key).size(34.dp, 18.dp))
                            Spacer(Modifier.height(10.dp))
                        }
                        BasicText(
                            song.title,
                            modifier = Modifier.riseIn(110, key),
                            style = TextStyle(fontFamily = LocalHomeLook.current.font, fontSize = 28.sp, lineHeight = 32.sp, textAlign = androidx.compose.ui.text.style.TextAlign.End, fontWeight = if (os) FontWeight.Medium else FontWeight.Bold, color = Color.White, shadow = Shadow(Color.Black.copy(alpha = 0.45f), blurRadius = 18f)),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            // (Neon Tokyo OS: the tight dot the Control Center writes the same song with: critic h4)
                            listOfNotNull(song.artist, song.album).joinToString(if (com.lumera.app.os.NeonOs.active) " · " else "  ·  "),
                            modifier = Modifier.riseIn(190, key),
                            style = TextStyle(fontFamily = LocalHomeLook.current.font, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.82f), shadow = Shadow(Color.Black.copy(alpha = 0.45f), blurRadius = 18f)),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (os) {
                            // Neon Tokyo OS: the film shelf's row (round 43: a 168 dp purple bar here
                            // beside the films' 120 dp cyan one): the meter, one bar length in the
                            // shelf's accent, and how long is left in a slot of one width
                            // (round 44: no meter in it: a violet meter beside the cyan bar was two
                            // accents in one row, and it stood on the picture's subject)
                            Spacer(Modifier.height(14.dp))
                            // (the time first and the bar last, so the bar ends on the title's
                            // right edge, as the film and YouTube shelves have it: h8 found it
                            // 93 px short of the title, ending on nothing)
                            // (and what the remote's play key does here first of all on the same
                            // line, the cover's foot: h11 found it alone under the cover)
                            Row(Modifier.height(20.dp).riseIn(260, key), verticalAlignment = Alignment.CenterVertically) {
                                // (no key here: alone it read as the label of the time beside it, and with
                                // its word the line lay over the picture's middle; h14, h15)
                                if (song.duration > 0 && song.position >= 0) {
                                    Left(song, Modifier)
                                    Spacer(Modifier.width(14.dp))
                                    // (white, as the shelf's words are: h9 read the theme's steel
                                    // blue here as a colour of its own that belonged to nothing)
                                    Progress(song, Color.White, Modifier.size(120.dp, 4.dp))
                                }
                            }
                        } else if (song.duration > 0 && song.position >= 0) {
                            Spacer(Modifier.height(14.dp))
                            // shorter than the column, from its right edge: clear of the picture's subject
                            Progress(song, glow, Modifier.riseIn(260, key).size(168.dp, 4.dp))
                        }
                    }
                    Spacer(Modifier.width(26.dp))
                    Cover(
                        song,
                        Modifier
                            .riseIn(0, key)
                            // (Neon Tokyo OS: a little smaller and lower, its foot where it was, so
                            // the top buttons keep air above it: round 46 found it 22 px under them)
                            .size(if (com.lumera.app.os.NeonOs.active) OsCover else 138.dp)
                            .drawBehind {
                                // Neon light under the cover, in the theme's colour: close round it, not a wash over the tiles
                                drawRoundRect(
                                    Brush.radialGradient(
                                        listOf(glow.copy(alpha = 0.42f), Color.Transparent),
                                        center = Offset(size.width / 2, size.height * 0.6f),
                                        radius = size.width * 0.85f
                                    ),
                                    topLeft = Offset(-size.width * 0.4f, -size.height * 0.3f),
                                    size = Size(size.width * 1.8f, size.height * 1.8f)
                                )
                            }
                            .clip(RoundedCornerShape(14.dp))
                    )
                }
                // (what the remote's play key does here, on the line and at the edge it is said on under
                // the film and YouTube shelves: round 65 found this the only shelf that kept quiet; under the song's words, not out under the cover, h19)
                if (com.lumera.app.os.NeonOs.active) PlayKeyHint(
                    Modifier.align(Alignment.TopEnd).padding(end = Side + OsCover + 26.dp, top = tabsTop - ShelfFoot.RISE), label = if (song.playing) "Pause" else "Play"
                )
            }
        }
    }
}

/** Neon Tokyo OS: the cover's side on the shelf. */
private val OsCover = ShelfFoot.POSTER

@Composable
private fun Cover(song: Track, modifier: Modifier) {
    val art = song.art
    when {
        art != null -> Image(art.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
        !song.artUri.isNullOrBlank() -> AsyncImage(song.artUri, null, modifier, contentScale = ContentScale.Crop)
        else -> Box(modifier.drawBehind { drawRect(Brush.linearGradient(listOf(Color(0xFF2A1450), Color(0xFF0B2A4A)))) })
    }
}

/**
 * The cover's most vivid colour family, lifted so it glows: colours sorted into twelve hues, each
 * scored by how much strong colour it has, skipping hues close to [avoid] (the theme's accent,
 * which the picture behind is often in already, so a glow in it would not show). Null when grey.
 */
private fun vivid(art: Bitmap, avoid: Color): Color? {
    val small = runCatching { Bitmap.createScaledBitmap(art, 16, 16, true) }.getOrNull() ?: return null
    val hsv = FloatArray(3)
    val score = FloatArray(12)
    val hue = FloatArray(12)
    for (y in 0 until small.height) for (x in 0 until small.width) {
        android.graphics.Color.colorToHSV(small.getPixel(x, y), hsv)
        val strength = hsv[1] * hsv[2]
        if (strength < 0.15f) continue
        val g = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
        score[g] += strength
        hue[g] += hsv[0] * strength
    }
    android.graphics.Color.colorToHSV(avoid.toArgb(), hsv)
    val avoidHue = hsv[0]
    var best = -1
    for (g in 0 until 12) {
        if (score[g] <= 0f) continue
        val h = hue[g] / score[g]
        val off = kotlin.math.abs(((h - avoidHue + 540f) % 360f) - 180f)
        if (off < 25f) continue
        if (best < 0 || score[g] > score[best]) best = g
    }
    if (best < 0 || score[best] < 1.5f) return null
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(hue[best] / score[best], 0.75f, 1f)))
}

/** Five bars that dance while the song plays and settle low when it pauses; drawn, never recomposed. */
@Composable
private fun Meter(playing: Boolean, accent: Color, modifier: Modifier) {
    // On the home screen's slow beat, and only while the song plays: paused, it settles and stops
    val t = remember { mutableFloatStateOf(0f) }
    val live by animateFloatAsState(if (playing) 1f else 0f, tween(500), label = "meterLive")
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var at = t.floatValue.toDouble()
        var last = withFrameNanos { it }
        while (true) {
            val now = awaitBeat()
            at = (at + (now - last) / 1e9) % SCENE_TURN_S
            t.floatValue = at.toFloat()
            last = now
        }
    }
    Box(
        modifier.drawBehind {
            val bars = 5
            val gap = size.width * 0.12f
            val w = (size.width - gap * (bars - 1)) / bars
            for (i in 0 until bars) {
                val phase = t.floatValue / 2.4f * 6.283f * (1.6f + i * 0.37f) + i * 1.3f
                val lift = 0.5f + 0.5f * sin(phase) * sin(phase * 0.53f + i)
                val h = size.height * (0.18f + 0.82f * lift.coerceIn(0f, 1f) * live)
                drawRoundRect(
                    accent,
                    topLeft = Offset(i * (w + gap), size.height - h),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(w / 2)
                )
            }
        }
    )
}

/** How far the song has come; the bar runs on by itself between the app's updates. */
@Composable
private fun Progress(song: Track, accent: Color, modifier: Modifier) {
    val done = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(song) {
        while (true) {
            done.floatValue = (song.positionNow().toFloat() / song.duration).coerceIn(0f, 1f)
            if (!song.playing) break
            delay(1_000)
        }
    }
    Box(
        modifier.drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Color.White.copy(alpha = 0.22f), cornerRadius = r)
            drawRoundRect(accent, size = Size(size.width * done.floatValue, size.height), cornerRadius = r)
        }
    )
}

/**
 * How long is left of the song, in the words the film and YouTube shelves say it with ("2 min
 * left"); runs on by itself. (h11: "1:52 left" ticked beside shelves that said "6 min left")
 */
@Composable
private fun Left(song: Track, modifier: Modifier) {
    var left by remember(song) { androidx.compose.runtime.mutableLongStateOf(song.duration - song.positionNow()) }
    LaunchedEffect(song) {
        while (true) {
            left = (song.duration - song.positionNow()).coerceAtLeast(0L)
            if (!song.playing) break
            delay(1_000)
        }
    }
    BasicText(
        MusicShelfRules.left(left),
        modifier = modifier,
        style = TextStyle(
            fontFamily = LocalHomeLook.current.font, fontSize = 16.sp, fontWeight = FontWeight.Normal, color = Color.White.copy(alpha = 0.92f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End, shadow = Shadow(Color.Black.copy(alpha = 0.75f), Offset(0f, 1f), 12f)
        ),
        maxLines = 1
    )
}

/** Neon Tokyo OS: the music shelf's words. */
internal object MusicShelfRules {
    /** "2 min left", to the nearest minute; the last one says so (h14: "1 min left" with 15 seconds to go). */
    fun left(ms: Long): String = if (ms < 60_000L) "Last minute" else "${(ms + 30_000L) / 60_000L} min left"
}

/** The CI's preview: a painted cover and a made-up song, since the emulator plays no music. */
internal object MusicShelfDemo {
    @Volatile var on = false
    val track: Track by lazy {
        Track(
            title = "Midnight Expressway",
            artist = "Neon Tokyo FM",
            packageName = HomeCatalog.YtMusic.packages.first(),
            playing = true,
            album = "Night Drive",
            art = paintCover(),
            duration = 214_000L,
            position = 82_000L,
            positionAt = SystemClock.elapsedRealtime()
        )
    }

    /** A city-pop sunset: violet sky, a striped sun, a magenta horizon. */
    private fun paintCover(): Bitmap {
        val s = 512
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, s.toFloat(), intArrayOf(0xFF1A0B3D.toInt(), 0xFF5B1A7A.toInt(), 0xFFFF4FA3.toInt()), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, s.toFloat(), s.toFloat(), p)
        p.shader = RadialGradient(s / 2f, s * 0.58f, s * 0.26f, intArrayOf(0xFFFFE07A.toInt(), 0xFFFF6A5C.toInt()), null, Shader.TileMode.CLAMP)
        c.drawCircle(s / 2f, s * 0.58f, s * 0.24f, p)
        p.shader = null
        p.color = 0xFF5B1A7A.toInt()
        var y = s * 0.6f
        var h = 6f
        while (y < s * 0.82f) {
            c.drawRect(0f, y, s.toFloat(), y + h, p)
            y += h + 14f
            h += 3f
        }
        p.color = 0xFF0A0620.toInt()
        c.drawRect(0f, s * 0.8f, s.toFloat(), s.toFloat(), p)
        p.color = 0xFF00E5FF.toInt()
        p.strokeWidth = 3f
        for (i in -8..8) c.drawLine(s / 2f, s * 0.8f, s / 2f + i * s * 0.18f, s.toFloat(), p)
        return bmp
    }
}

/**
 * Neon Tokyo OS: the pool under the music shelf's words: the night's blue, the cover's hue only a
 * touch in it (round 52: the cover's own shade came out a mauve grey over warm light).
 */
private fun nightPool(glow: Color): Color = androidx.compose.ui.graphics.lerp(Color(0xFF0B1630), com.lumera.app.os.poolShade(glow), 0.6f)
