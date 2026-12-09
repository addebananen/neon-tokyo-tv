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
import androidx.compose.ui.graphics.FilterQuality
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
 * the picture behind Home becomes the song: its cover spread across the screen and melted into
 * colour, the sharp cover on the right with the title and artist, a level meter that moves with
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
        // The cover, spread over the screen and melted into colour, slowly breathing
        Crossfade(song.title to song.artist, animationSpec = tween(900), label = "musicArt") { _ ->
            Wash(song, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.2f; scaleY = 1.2f })
        }
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.30f),
                        0.38f to Color.Black.copy(alpha = 0.22f),
                        0.6f to Color.Black.copy(alpha = 0.70f),
                        1f to Color.Black.copy(alpha = 0.88f)
                    )
                )
                drawCircle(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.82f, size.height * 0.22f),
                        radius = size.width * 0.35f
                    ),
                    radius = size.width * 0.35f,
                    center = Offset(size.width * 0.82f, size.height * 0.22f)
                )
            }
        )
        // Sharp cover, title, artist, meter and progress, on the right above the tabs
        Crossfade(song.title, animationSpec = tween(500), label = "musicText", modifier = Modifier.fillMaxSize()) { key ->
            Box(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = Side, top = (tabsTop - 176.dp).coerceAtLeast(84.dp)),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(Modifier.widthIn(max = 460.dp), horizontalAlignment = Alignment.End) {
                        Meter(song.playing, accent, Modifier.riseIn(40, key).size(34.dp, 18.dp))
                        Spacer(Modifier.height(10.dp))
                        BasicText(
                            song.title,
                            modifier = Modifier.riseIn(110, key),
                            style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            listOfNotNull(song.artist, song.album).joinToString("  ·  "),
                            modifier = Modifier.riseIn(190, key),
                            style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.78f)),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (song.duration > 0 && song.position >= 0) {
                            Spacer(Modifier.height(14.dp))
                            Progress(song, accent, Modifier.riseIn(260, key).size(220.dp, 4.dp))
                        }
                    }
                    Spacer(Modifier.width(26.dp))
                    Cover(
                        song,
                        Modifier
                            .riseIn(0, key)
                            .size(150.dp)
                            .drawBehind {
                                // Neon light under the cover, in the theme's colour
                                drawRoundRect(
                                    Brush.radialGradient(
                                        listOf(accent.copy(alpha = 0.55f), Color.Transparent),
                                        center = Offset(size.width / 2, size.height * 0.62f),
                                        radius = size.width * 0.85f
                                    ),
                                    topLeft = Offset(-size.width * 0.3f, -size.height * 0.2f),
                                    size = Size(size.width * 1.6f, size.height * 1.6f)
                                )
                            }
                            .clip(RoundedCornerShape(14.dp))
                    )
                }
            }
        }
    }
}

/**
 * The cover as a wash of its colours: shrunk to a few pixels once and stretched back up, which
 * blurs it for free (no blur pass per frame, which a 4K screen would feel).
 */
@Composable
private fun Wash(song: Track, modifier: Modifier) {
    val art = song.art
    if (art != null) {
        val tiny = remember(art) { Bitmap.createScaledBitmap(art, 20, 20, true).asImageBitmap() }
        Image(tiny, null, modifier, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
    } else if (!song.artUri.isNullOrBlank()) {
        val context = LocalContext.current
        AsyncImage(
            ImageRequest.Builder(context).data(song.artUri).size(20).build(),
            null, modifier, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High
        )
    } else {
        Box(modifier.drawBehind { drawRect(Brush.linearGradient(listOf(Color(0xFF2A1450), Color(0xFF0B2A4A)))) })
    }
}

@Composable
private fun Cover(song: Track, modifier: Modifier) {
    val art = song.art
    when {
        art != null -> Image(art.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
        !song.artUri.isNullOrBlank() -> AsyncImage(song.artUri, null, modifier, contentScale = ContentScale.Crop)
        else -> Box(modifier.drawBehind { drawRect(Brush.linearGradient(listOf(Color(0xFF2A1450), Color(0xFF0B2A4A)))) })
    }
}

/** Five bars that dance while the song plays and settle low when it pauses; drawn, never recomposed. */
@Composable
private fun Meter(playing: Boolean, accent: Color, modifier: Modifier) {
    // On the home screen's slow beat, and only while the song plays: paused, it settles and stops
    val t = remember { mutableFloatStateOf(0f) }
    val live by animateFloatAsState(if (playing) 1f else 0f, tween(500), label = "meterLive")
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = awaitBeat()
            t.floatValue += (now - last) / 1e9f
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
