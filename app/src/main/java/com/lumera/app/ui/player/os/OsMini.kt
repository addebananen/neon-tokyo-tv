package com.lumera.app.ui.player.os

import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Neon Tokyo OS: a film plays on in the top right corner while the viewer looks round the film
 * app (picture in picture, as YouTube TV and Google TV keep a playing video; critic film rounds
 * 29-35 listed it first among the gaps). The player's "In the corner" button puts it there and the
 * page it came from comes back; Play/Pause, or Back twice on the app's top level, brings it back
 * full screen where it was; Back held stops it, its place kept as leaving the film keeps it. The
 * same player plays on all the while: nothing reloads, the sound never drops.
 */
object OsMini {
    /** The film plays in the corner. */
    var on by mutableStateOf(false)

    /** The film's name, for the strip under the corner. */
    var title by mutableStateOf("")

    /** Ends the film as Back in the player does (its place and progress kept); the player sets it. */
    internal var stop: (() -> Unit)? = null

    /** Brings the corner film back full screen; the film app sets it. */
    internal var full: (() -> Unit)? = null

    /** When a key last came while the film was in the corner: its keys show again for a moment. */
    var poke by mutableStateOf(0L)
        private set

    private var heldStop = false
    private var swallowBackUp = false

    /** Full screen again; false when no film is in the corner. */
    fun toFull(): Boolean {
        if (!on) return false
        val f = full ?: return false
        android.util.Log.i("NeonMoments", "corner film: full screen")
        f()
        return true
    }

    /** Stops the corner film (before anything else plays); false when there was none. */
    fun close(why: String): Boolean {
        if (!on) return false
        android.util.Log.i("NeonMoments", "corner film: stopped ($why)")
        val s = stop
        if (s == null) {
            on = false
            return false
        }
        s()
        on = false
        return true
    }

    /**
     * The box's keys while a film is in the corner: Play/Pause brings it back, Back held stops it
     * (its repeats never run through the pages under it). Everything else goes to the page.
     */
    fun key(e: KeyEvent): Boolean {
        if (!on) {
            // (the rest of the Back held that stopped it, its repeats and its release: the repeats
            // let through went on as a Back held on the page, which leaves the app for the box's
            // Home, CI run 660's player-corner-stopped)
            if (swallowBackUp && e.keyCode == KeyEvent.KEYCODE_BACK) {
                if (e.action == KeyEvent.ACTION_UP) {
                    swallowBackUp = false
                    heldStop = false
                }
                return true
            }
            return false
        }
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) poke = e.eventTime
        when (e.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY -> {
                if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) toFull()
                return true
            }
            KeyEvent.KEYCODE_BACK -> {
                if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount > 0) {
                    if (!heldStop && (e.isLongPress || e.eventTime - e.downTime >= HOLD_MS)) {
                        heldStop = true
                        swallowBackUp = true
                        close("Back held")
                    }
                    return true
                }
                if (e.action == KeyEvent.ACTION_UP && heldStop) {
                    heldStop = false
                    swallowBackUp = false
                    return true
                }
            }
        }
        return false
    }

    /**
     * Where the film stood when Back held stopped it in the corner ("0:58"), for the notice that
     * says its place is kept; null when there is none to show. [stoppedAt] starts its 4 s.
     */
    var stopped by mutableStateOf<String?>(null)
        private set
    var stoppedAt by mutableStateOf(0L)
        private set

    /** The corner film ended: say where, and that Continue watching keeps it (not for a film seen to its end). */
    fun saidStopped(positionMs: Long, completed: Boolean) {
        if (completed || positionMs <= 0L) return
        stopped = com.lumera.app.livetv.clockOf(positionMs)
        stoppedAt = System.currentTimeMillis()
        android.util.Log.i("NeonMoments", "corner film: notice stopped at $stopped")
    }

    internal fun clearStopped() { stopped = null }

    /** The corner's place and size on the 960 x 540 dp screen: a third of it, top right. */
    internal const val SCALE = 1f / 3f
    internal val RIGHT = 48.dp
    internal val TOP = 40.dp
    internal val WIDTH = 320.dp
    internal val HEIGHT = 180.dp
    internal val CORNER = 16.dp
    /** Where the box's top-right notices stand (the corner's "Stopped at", the Watchlist's Undo). */
    internal val NOTICE_TOP = 28.dp
    private const val HOLD_MS = 600L
}

/** The player's whole screen drawn small in the corner as [k] goes from 0 (full) to 1 (corner). */
internal fun Modifier.osMiniLayer(k: () -> Float): Modifier = graphicsLayer {
    val t = k()
    if (t <= 0.0005f) return@graphicsLayer
    transformOrigin = TransformOrigin(1f, 0f)
    val s = 1f - (1f - OsMini.SCALE) * t
    scaleX = s
    scaleY = s
    translationX = -OsMini.RIGHT.toPx() * t
    translationY = OsMini.TOP.toPx() * t
    // (rounded as it goes, 16 dp on the screen once in the corner: in the layer's own size, before
    // its scale)
    shape = androidx.compose.foundation.shape.RoundedCornerShape(OsMini.CORNER.toPx() * t / s)
    clip = true
}

/** Under the corner film: its shadow on the page (drawn before the player). */
@Composable
internal fun BoxScope.OsMiniShadow(k: Float) {
    // (and the page's own picture goes down to a third behind it and round it, on a slope with no
    // edge: on a hero at full strength its faces stuck out round the film, critic film round 65)
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = k }.drawBehind {
            val mid = androidx.compose.ui.geometry.Offset(
                size.width - (OsMini.RIGHT + OsMini.WIDTH / 2).toPx(), (OsMini.TOP + OsMini.HEIGHT / 2).toPx()
            )
            val night = Color(0xFF050B1E)
            // (a flat ellipse, off the hero's words on the left and the row's posters below: round,
            // it greyed "Frölunda" and two posters, critic film round 68)
            // (and it begins just outside the film: "6.3" and "Joy" stood grey 80 px off it, round 70)
            val r = OsMini.WIDTH.toPx() * 0.62f
            scale(1f, 0.88f, pivot = mid) {
                drawRect(
                    Brush.radialGradient(
                        0f to night.copy(alpha = 0.76f), 0.55f to night.copy(alpha = 0.6f), 0.72f to night.copy(alpha = 0.36f), 0.87f to night.copy(alpha = 0.12f), 1f to Color.Transparent,
                        center = mid, radius = r
                    ),
                    topLeft = androidx.compose.ui.geometry.Offset(mid.x - r, mid.y - r), size = androidx.compose.ui.geometry.Size(2 * r, 2 * r)
                )
            }
        }
    )
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .padding(top = OsMini.TOP, end = OsMini.RIGHT)
            .size(OsMini.WIDTH, OsMini.HEIGHT)
            .graphicsLayer { alpha = k }
            .shadow(30.dp, RoundedCornerShape(OsMini.CORNER), ambientColor = Color.Black, spotColor = Color.Black)
    )
}

/**
 * Over the corner film (drawn after the player): a hairline round it, its name on a scrim at the
 * picture's foot and a thin line of how far in it is, all inside the picture, so nothing hangs
 * under it over the page's rows (a 105 px plate under it covered the tops of the posters, critic
 * film round 37). Its keys ("Play/Pause  Full screen", "Back  Hold to stop") show for 4 s when it
 * comes to the corner and after any key, then leave the picture alone.
 */
@Composable
internal fun BoxScope.OsMiniStrip(k: Float, title: String, progress: () -> Float = { 0f }, left: () -> String? = { null }, paused: () -> Boolean = { false }) {
    // (the keys: on arrival, and again for 4 s after any key the box gets)
    val poke = OsMini.poke
    var keysOn by remember { mutableStateOf(true) }
    LaunchedEffect(poke, k >= 0.99f) {
        keysOn = true
        delay(4_000)
        keysOn = false
    }
    val keysK by animateFloatAsState(if (keysOn) 1f else 0f, tween(260), label = "miniKeys")
    // (how far in, read once a second, in the line's own draw)
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); tick++ } }
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .padding(top = OsMini.TOP, end = OsMini.RIGHT)
            .size(OsMini.WIDTH, OsMini.HEIGHT)
            .graphicsLayer { alpha = k }
            // (16 dp, the cards' corners: the corner film was the one square surface, critic film
            // round 40)
            .clip(RoundedCornerShape(OsMini.CORNER))
            .border(1.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(OsMini.CORNER))
    ) {
        // (the scrim: the picture's foot dark enough for its name and keys)
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(86.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f + 0.2f * keysK))))
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = 11.dp)
        ) {
            if (keysK > 0.01f) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = keysK; translationY = (1f - keysK) * 6.dp.toPx() },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // (the live banner's Play/Pause keycap, drawn, one key everywhere)
                    com.lumera.app.livetv.PlayPauseHint("Full screen")
                    Spacer(Modifier.weight(1f))
                    // (Back in the one Back keycap the OS draws everywhere, its words saying the
                    // hold: a capsule of its own here was a second Back key, critic film round 49)
                    com.lumera.app.os.OsKeyHint("Back", "Hold to stop", wordColor = Color.White.copy(alpha = 0.85f))
                }
                Spacer(Modifier.height((8f * keysK).dp))
            }
            // (its name, then how long is left, and a pause mark while it waits: at rest the corner
            // said only "Tokyo Nights" over a hairline, critic film round 46)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (tick >= 0 && paused()) {
                    androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Pause, contentDescription = "Paused", tint = Color.White, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    title,
                    style = LocalTextStyle.current.merge(TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                val rest = if (tick >= 0) left() else null
                if (rest != null) {
                    Text(
                        "  \u00B7  $rest",
                        style = LocalTextStyle.current.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.75f), fontFeatureSettings = "tnum")),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        // (how far in: a 3 px line at the picture's very foot, as the player's own bar)
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(3.dp)
                .drawBehind {
                    if (tick < 0) return@drawBehind
                    drawRect(Color.White.copy(alpha = 0.22f))
                    val f = progress().coerceIn(0f, 1f)
                    if (f > 0f) drawRect(Color.White, size = Size(size.width * f, size.height))
                }
        )
    }
}


/**
 * Where the corner film stood when Back held stopped it, for 6 s where the corner was: "Stopped at
 * 0:58 · In Continue watching" (the corner went with no word of whether the film kept its place,
 * critic film round 46).
 */
@Composable
fun OsMiniStopped() {
    val at = OsMini.stopped ?: return
    LaunchedEffect(OsMini.stoppedAt) {
        delay(6_000)
        OsMini.clearStopped()
    }
    // (one line in the pill the Watchlist's Undo notice has, on its top line: a two-line card
    // lower down made the two notices two kinds, critic film round 48)
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = OsMini.NOTICE_TOP, end = OsMini.RIGHT)
                .background(Color(0xF00A1426), RoundedCornerShape(50))
                .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Stopped at $at",
                style = LocalTextStyle.current.merge(TextStyle(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.94f), fontFeatureSettings = "tnum")),
                maxLines = 1
            )
            Text(
                "  \u00B7  kept in Continue watching",
                style = LocalTextStyle.current.merge(TextStyle(fontSize = 13.sp, lineHeight = 17.sp, color = Color.White.copy(alpha = 0.62f))),
                maxLines = 1
            )
        }
    }
}
