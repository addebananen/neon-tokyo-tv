package com.lumera.app.ui.player.os

import android.graphics.Color
import android.util.TypedValue
import androidx.annotation.OptIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.lumera.app.R
import com.lumera.app.os.OsAccess
import java.lang.ref.WeakReference

/**
 * Neon Tokyo OS: what is said in the film, in the box's own letters and always in front. The player
 * draws subtitles on the film itself, so the controls came up over them: grey, and squeezed between
 * the title and the line (whole-OS critic, round 68). Here they stand over everything, and rise
 * clear of the title while the controls are up. Main thread only.
 */
@OptIn(UnstableApi::class)
internal object OsFilmWords {
    var cues by mutableStateOf<List<Cue>>(emptyList())
        private set

    /** How much of the screen's width and height the film itself takes: the words keep to its foot. */
    var wide by mutableFloatStateOf(1f)
        private set
    var high by mutableFloatStateOf(1f)
        private set

    /** Where the controls' words begin, in pixels from the top; 0 before they ever came up. */
    var controlsTop by mutableFloatStateOf(0f)

    private var under = WeakReference<SubtitleView>(null)
    private var ahead = false
    private var by = WeakReference<Any>(null)

    /** The player's own view of the words, out of sight while [Layer] shows them. */
    fun under(view: SubtitleView?) {
        under = WeakReference(view)
        view?.alpha = if (ahead) 0f else 1f
    }

    fun put(from: Any, view: SubtitleView?, now: List<Cue>) {
        by = WeakReference(from)
        view?.rootView?.let { all ->
            if (view.width > 0 && view.height > 0 && all.width > 0 && all.height > 0) {
                wide = (view.width.toFloat() / all.width).coerceIn(0.2f, 1f)
                high = (view.height.toFloat() / all.height).coerceIn(0.2f, 1f)
            }
        }
        // (another way of drawing has them, a styled ASS track: that view is put away then)
        cues = if (view?.visibility == android.view.View.VISIBLE) now else emptyList()
    }

    /** [from]'s film is over, or its source another: nobody is saying anything. */
    fun clear(from: Any) { if (by.get() === from) cues = emptyList() }

    /** [take]: [Layer] has the words from here on; false gives them back to the player's view. */
    fun front(take: Boolean) {
        ahead = take
        under.get()?.alpha = if (take) 0f else 1f
    }

    /**
     * How far up the words go, in pixels, to stand [air] over [top], on a screen [tall] high where
     * the film takes [high] of it and the words keep [foot] of the film's height from its foot.
     */
    internal fun lift(tall: Float, high: Float, foot: Float, top: Float, air: Float): Float {
        if (tall <= 0f || top <= 0f) return 0f
        val film = tall * high
        val stand = (tall + film) / 2f - film * foot
        return (stand - (top - air)).coerceAtLeast(0f)
    }

    /** The share of the film's height kept free under the words, as the player's own view keeps it. */
    internal fun foot(offset: Int): Float = (0.08f + offset / 100f).coerceIn(0f, 0.5f) + (offset / 400f).coerceAtLeast(0f)

    /** Words with a place of their own in the upper half (a sign, a name) are never pushed off the top. */
    internal fun low(cues: List<Cue>): Boolean = cues.none { it.line != Cue.DIMEN_UNSET && it.lineType == Cue.LINE_TYPE_FRACTION && it.line < 0.5f }

    /**
     * @param over the top of what stands at the screen's foot now, in pixels; null with nothing there.
     * @param hidden something else has the whole screen: the pause's page, the film's end.
     */
    @Composable
    fun Layer(over: () -> Float?, hidden: Boolean, size: Int, offset: Int, colour: Int, behind: Int) {
        val context = LocalContext.current
        val density = LocalDensity.current
        val face = remember { runCatching { ResourcesCompat.getFont(context, R.font.outfit_medium) }.getOrNull() ?: android.graphics.Typeface.DEFAULT }
        var tall by remember { mutableIntStateOf(0) }
        DisposableEffect(Unit) { front(true); onDispose { front(false) } }
        val now = cues
        val up by animateFloatAsState(
            over()?.takeIf { low(now) }?.let { lift(tall.toFloat(), high, foot(offset), it, with(density) { 16.dp.toPx() }) } ?: 0f,
            if (OsAccess.still) tween(0) else spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow), label = "filmWords"
        )
        val seen by animateFloatAsState(if (hidden) 0f else 1f, tween(160), label = "filmWordsSeen")
        Box(Modifier.fillMaxSize().onSizeChanged { tall = it.height }, contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { SubtitleView(it).apply { isFocusable = false } },
                update = { v ->
                    v.setStyle(CaptionStyleCompat(colour, behind, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, 0xE6050A16.toInt(), face))
                    v.setApplyEmbeddedFontSizes(false)
                    v.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, 24f * size / 100f)
                    v.setBottomPaddingFraction(foot(offset))
                    v.setCues(now)
                },
                modifier = Modifier.fillMaxWidth(wide).fillMaxHeight(high).graphicsLayer { translationY = -up; alpha = seen }
            )
        }
    }
}
