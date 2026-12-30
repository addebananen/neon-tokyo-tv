package com.lumera.app.ui.motion

import android.os.SystemClock
import android.view.KeyEvent

/**
 * The pace of a held arrow key, as an Apple TV keeps it.
 *
 * A held key on Android TV repeats every 50 ms. Each repeat moves focus one card, composes the
 * next card and starts a new scroll, so on the TCL's slow CPU the row stutters and runs ahead of
 * the eye. Here a held arrow moves at a steady, readable pace instead (about 12 cards a second
 * sideways, 8 rows a second up and down); single presses are never touched, and the film
 * player's scrubbing (which speeds up with the repeat count) is left alone.
 *
 * [held] tells the scroll springs (see [Glide]) that a key is held, so they follow tighter.
 */
object KeyPace {
    private const val SIDEWAYS_MS = 80L
    private const val UPDOWN_MS = 120L
    private const val HELD_GRACE_MS = 220L

    /**
     * How many screens want every repeat (a player's scrubbing). Counted: the film app and YouTube
     * are one process, and one player going took it from the other, which then scrubbed in jerks.
     */
    @Volatile
    internal var freeFor = 0
    private val free get() = freeFor > 0

    private var lastAt = 0L
    @Volatile
    private var heldUntil = 0L

    /** True when this key press should be dropped to keep the pace. Call from dispatchKeyEvent. */
    fun drop(event: KeyEvent, on: android.view.View? = null): Boolean {
        com.lumera.app.os.OsAnswer.key(event, on)
        if (event.action != KeyEvent.ACTION_DOWN) return false
        NeonMotion.noteKey(event)
        val code = event.keyCode
        val upDown = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
        val sideways = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
        if (!upDown && !sideways) return false
        val now = event.eventTime
        if (event.repeatCount == 0) {
            lastAt = now
            return false
        }
        heldUntil = SystemClock.uptimeMillis() + HELD_GRACE_MS
        if (free) return false
        if (now - lastAt < if (upDown) UPDOWN_MS else SIDEWAYS_MS) return true
        lastAt = now
        return false
    }

    /** An arrow key is being held down right now. */
    fun held(): Boolean = SystemClock.uptimeMillis() < heldUntil
}

/**
 * One scroll feel for every row and list: a quick, calm glide that settles in about 0.4 s with
 * no bounce for a single press (the old StiffnessLow took twice that and felt floaty), and a
 * tighter follow while a key is held so the focused card never leaves the screen.
 */
object Glide {
    const val PRESS = 420f
    const val HELD = 900f

    fun stiffness(): Float = if (KeyPace.held()) HELD else PRESS
}

/**
 * Lets every key repeat through while this is on screen (the players' scrubbing counts on them).
 * Neon Tokyo OS: only while it is the screen in front. A film or a video left with Home stays
 * composed behind it for as long as the app lives, and Home, one process with it, lost its pace
 * for held keys until then (the speed critic, round 24).
 */
@androidx.compose.runtime.Composable
fun FreeKeys() {
    if (com.lumera.app.os.NeonOs.active) androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        KeyPace.freeFor++
        android.util.Log.i("NeonKeys", "held arrows: every repeat (${KeyPace.freeFor})")
        onPauseOrDispose {
            KeyPace.freeFor--
            android.util.Log.i("NeonKeys", if (KeyPace.freeFor > 0) "held arrows: every repeat (${KeyPace.freeFor})" else "held arrows: paced")
        }
    } else androidx.compose.runtime.DisposableEffect(Unit) {
        KeyPace.freeFor++
        onDispose { KeyPace.freeFor-- }
    }
}

/**
 * The TV's own focus scrolling (the focused item rests 30 % into the list), but moved with the
 * [Glide] spring instead of the platform's quick snap, so every list without a pivot of its
 * own (Neon Home, Live TV, settings, YouTube lists) glides the same calm way.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
object GlidePivot : androidx.compose.foundation.gestures.BringIntoViewSpec {
    @Deprecated("", level = DeprecationLevel.HIDDEN)
    override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float>
        get() = androidx.compose.animation.core.spring(
            stiffness = Glide.stiffness(),
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            visibilityThreshold = 0.5f
        )

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val target = 0.3f * containerSize
        val lead = if (size <= containerSize && containerSize - target < size) containerSize - size else target
        val delta = offset - lead
        return if (kotlin.math.abs(delta) < 1f) 0f else delta
    }
}

/** Gives everything inside the [GlidePivot] scrolling; lists with a pivot of their own keep it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@androidx.compose.runtime.Composable
fun GlideScroll(content: @androidx.compose.runtime.Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides GlidePivot,
        content = content
    )
}
