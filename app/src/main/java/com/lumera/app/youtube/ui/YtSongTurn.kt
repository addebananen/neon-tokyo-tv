package com.lumera.app.youtube.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lumera.app.youtube.YtPlayback

/**
 * Neon Tokyo OS: how one song gives way to the next, the same on Now Playing and at rest: the old
 * sleeve goes off to the left and back a little, the new one comes in from the right, its name just
 * behind it; the other way round for a step back (gap critic, 25 Dec: at rest, where an evening's
 * music spends its hours, every change was a cut).
 */
internal const val SONG_TURN_MS = 620

/** Sets off fast and settles slowly, as a sleeve pushed along a shelf. */
private val Settle = CubicBezierEasing(0.22f, 0.8f, 0.24f, 1f)

/** The song shown and what is drawn of it: the one going out keeps its own while the new one comes. */
internal data class SongFace(
    val id: String?, val cover: String? = null, val title: String = "", val by: String = "", val small: Boolean = false,
    /** The song itself and the guest who picked it. */
    val of: com.lumera.app.youtube.YtVideo? = null, val guest: String? = null
)

@Composable
internal fun songStep(by: Dp = 48.dp): Int = with(LocalDensity.current) { by.roundToPx() }

/** The turn itself, [step] px along; [behind] ms after the sleeve for its words, [deep] for the sleeve's own step back. */
internal fun AnimatedContentTransitionScope<*>.songTurn(step: Int, behind: Int = 0, deep: Boolean = true): ContentTransform {
    // (with Reduce motion one fades into the other)
    if (com.lumera.app.os.OsAccess.still) return fadeIn(tween(320)) togetherWith fadeOut(tween(240)) using SizeTransform(clip = false)
    val way = if (YtPlayback.steppedBackNow) -1 else 1
    // (the new sleeve whole at once and on top, the old one gone behind it: both stood half clear, a double
    // exposure; looks critic round 73)
    if (deep && com.lumera.app.os.NeonOs.active) return ContentTransform(
        fadeIn(tween(90, behind)) + slideInHorizontally(tween(420, behind, Settle)) { way * step } + scaleIn(tween(420, behind, Settle), initialScale = 0.96f),
        fadeOut(tween(160, behind + 120)) + slideOutHorizontally(tween(420, behind, Settle)) { -way * step / 2 },
        targetContentZIndex = 1f, sizeTransform = SizeTransform(clip = false) { _, _ -> tween(420, 0, Settle) }
    )
    // (the name is read, not watched: in from 90 ms, a short way; motion critic round 74)
    if (com.lumera.app.os.NeonOs.active) return (fadeIn(tween(160, behind + 10)) + slideInHorizontally(tween(360, behind, Settle)) { way * step / 2 }) togetherWith
        fadeOut(tween(80)) using SizeTransform(clip = false) { _, _ -> tween(360, 0, Settle) }
    // (words never over words: the old name is gone before the new one shows; the sleeves may cross;
    // looks critic round 46, m-178)
    val come = fadeIn(if (deep || !com.lumera.app.os.NeonOs.active) tween(SONG_TURN_MS * 2 / 3, behind + 90) else tween(SONG_TURN_MS / 2, behind + 150)) + slideInHorizontally(tween(SONG_TURN_MS, behind, Settle)) { way * step }
    val go = fadeOut(if (deep || !com.lumera.app.os.NeonOs.active) tween(SONG_TURN_MS / 2, behind) else tween(150, behind)) + slideOutHorizontally(tween(SONG_TURN_MS, behind, Settle)) { -way * step }
    return (if (deep) come + scaleIn(tween(SONG_TURN_MS, behind, Settle), initialScale = 0.94f) else come) togetherWith
        (if (deep) go + scaleOut(tween(SONG_TURN_MS, behind, Settle), targetScale = 0.94f) else go) using SizeTransform(clip = false) { _, _ -> tween(SONG_TURN_MS, 0, Settle) }
}

/** Neon Tokyo OS: the turn of a song foretold at rest: its sleeve grows out of the small one at [from] to its place at [to], over the one that leaves. */
internal fun AnimatedContentTransitionScope<*>.songGrows(from: androidx.compose.ui.geometry.Rect, to: androidx.compose.ui.geometry.Rect): ContentTransform? {
    val s = from.height / to.height.coerceAtLeast(1f)
    // (a wide picture leaving a square sleeve's place, or the other way round, has another middle: the ordinary turn)
    if (kotlin.math.abs(from.width / from.height.coerceAtLeast(1f) - to.width / to.height.coerceAtLeast(1f)) > 0.05f) return null
    if (com.lumera.app.os.OsAccess.still || YtPlayback.steppedBackNow || from.height < 1f || s >= 0.9f) return null
    // (the point that stands still as it grows: where the lines through the two sleeves' corners meet)
    val still = androidx.compose.ui.graphics.TransformOrigin((from.left - to.left) / (to.width * (1f - s)), (from.top - to.top) / (to.height * (1f - s)))
    val come = fadeIn(tween(90)) + scaleIn(tween(760, 0, Settle), initialScale = s, transformOrigin = still)
    val go = fadeOut(tween(420, 120)) + scaleOut(tween(760, 0, Settle), targetScale = 0.94f)
    return ContentTransform(come, go, targetContentZIndex = 1f, sizeTransform = SizeTransform(clip = false) { _, _ -> tween(SONG_TURN_MS, 0, Settle) })
}

/**
 * Neon Tokyo OS: the sleeve on its way between Now Playing and the resting screen: it travels from
 * one place to the other instead of fading out here and in there.
 */
internal object RestSleeve {
    /** Where Now Playing's own sleeve stands on the screen. */
    var home by mutableStateOf<Rect?>(null)
    /** The resting screen has the sleeve: Now Playing's own is not drawn meanwhile. */
    var away by mutableStateOf(false)
}
