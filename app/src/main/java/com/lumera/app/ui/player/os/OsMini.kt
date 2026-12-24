package com.lumera.app.ui.player.os

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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

    /** The corner's place and size on the 960 x 540 dp screen: a third of it, top right. */
    internal const val SCALE = 1f / 3f
    internal val RIGHT = 48.dp
    internal val TOP = 40.dp
    internal val WIDTH = 320.dp
    internal val HEIGHT = 180.dp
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
}

/** Under the corner film: its shadow on the page (drawn before the player). */
@Composable
internal fun BoxScope.OsMiniShadow(k: Float) {
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .padding(top = OsMini.TOP, end = OsMini.RIGHT)
            .size(OsMini.WIDTH, OsMini.HEIGHT)
            .graphicsLayer { alpha = k }
            .shadow(30.dp, RoundedCornerShape(4.dp), ambientColor = Color.Black, spotColor = Color.Black)
    )
}

/**
 * Over the corner film (drawn after the player): a hairline round it and a strip under it, the
 * film's name and its keys ("Play/Pause  Full screen", "Back  Hold to stop"), on the sheet's navy so
 * it reads over any page.
 */
@Composable
internal fun BoxScope.OsMiniStrip(k: Float, title: String) {
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .padding(top = OsMini.TOP, end = OsMini.RIGHT)
            .size(OsMini.WIDTH, OsMini.HEIGHT)
            .graphicsLayer { alpha = k }
            .border(1.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(2.dp))
    )
    Column(
        Modifier
            .align(Alignment.TopEnd)
            .padding(top = OsMini.TOP + OsMini.HEIGHT, end = OsMini.RIGHT)
            .width(OsMini.WIDTH)
            .graphicsLayer {
                alpha = k
                translationY = (1f - k) * -12.dp.toPx()
            }
            .background(STRIP, RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp))
            .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 12.dp)
    ) {
        Text(
            title,
            style = LocalTextStyle.current.merge(TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // (the live banner's Play/Pause keycap, drawn, one key everywhere)
            com.lumera.app.livetv.PlayPauseHint("Full screen")
            Spacer(Modifier.weight(1f))
            com.lumera.app.os.OsKeyHint("Back", "Hold to stop")
        }
    }
}

private val STRIP = Color(0xF00A1226)
