package com.lumera.app.os

import android.os.SystemClock
import android.view.KeyEvent as AndroidKey
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Indication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: every button answers as OK goes down. A click counts when OK comes up again, a
 * tenth of a second later, and most of the app's own buttons (`clickable` with no indication, some
 * hundred and thirty of them: YouTube, the film app, the search, the players) showed nothing until
 * then, so each press felt that much late. Here the button gives way under the thumb in the very
 * next frame, and springs back as it is let go, while what it started comes.
 *
 * Nothing to call: the build sends every `clickable` of the app through here by itself (see
 * FocusGuard in app/build.gradle.kts). A button that draws its own press (tv-material's Surface with
 * a pressedScale, Home's tiles, the Control Center) is not a `clickable` and keeps its own.
 */
@JvmName("clickable")
fun osClickable(
    to: Modifier, source: MutableInteractionSource?, indication: Indication?, enabled: Boolean, label: String?, role: Role?, onClick: () -> Unit
): Modifier = given(enabled, to).clickable(source, indication, enabled, label, role, onClick)

/** As above, with what the caller left out ([left], a bit for each) as Compose fills it in. */
@Suppress("UNUSED_PARAMETER")
@JvmName("clickableDefault")
fun osClickableDefault(
    to: Modifier, source: MutableInteractionSource?, indication: Indication?, enabled: Boolean, label: String?, role: Role?, onClick: () -> Unit, left: Int, marker: Any?
): Modifier = osClickable(
    to, source, indication, if (left and 4 != 0) true else enabled, if (left and 8 != 0) null else label, if (left and 16 != 0) null else role, onClick
)

@JvmName("clickablePlain")
fun osClickablePlain(to: Modifier, enabled: Boolean, label: String?, role: Role?, source: MutableInteractionSource?, onClick: () -> Unit): Modifier =
    given(enabled, to).clickable(enabled, label, role, source, onClick)

@Suppress("UNUSED_PARAMETER")
@JvmName("clickablePlainDefault")
fun osClickablePlainDefault(to: Modifier, enabled: Boolean, label: String?, role: Role?, source: MutableInteractionSource?, onClick: () -> Unit, left: Int, marker: Any?): Modifier =
    osClickablePlain(to, if (left and 1 != 0) true else enabled, if (left and 2 != 0) null else label, if (left and 4 != 0) null else role, if (left and 8 != 0) null else source, onClick)

/** For a control that takes OK in its own onKeyEvent: the same give under the thumb. Put it first. */
fun Modifier.osPress(on: Boolean = true): Modifier = if (NeonOs.active) this.then(PressElement(on)) else this

/** The Google TV app is built with this too; its classic look keeps its buttons as they were. */
private fun given(enabled: Boolean, to: Modifier): Modifier = if (NeonOs.active) PressElement(enabled).then(to) else to

private data class PressElement(val on: Boolean) : ModifierNodeElement<PressNode>() {
    override fun create() = PressNode(on)
    override fun update(node: PressNode) {
        node.on = on
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "osPress"
    }
}

/** Outside everything else of the button, so all of it gives: its own light, border and focus growth. */
private class PressNode(var on: Boolean) : Modifier.Node(), KeyInputModifierNode, FocusEventModifierNode, DrawModifierNode {
    /** 0 at rest, 1 pressed all the way. */
    private var give = Animatable(0f)
    private var at = 0L
    private var down = false
    private var focused = false
    private var run: Job? = null

    override fun onFocusEvent(focusState: FocusState) {
        focused = focusState.hasFocus
        // (what the press opened has the focus now, and will hear OK come up)
        if (!focused) letGo()
    }

    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        val e = event.nativeKeyEvent
        if (on && focused) when (e.keyCode) {
            AndroidKey.KEYCODE_DPAD_CENTER, AndroidKey.KEYCODE_ENTER, AndroidKey.KEYCODE_NUMPAD_ENTER ->
                if (e.action == AndroidKey.ACTION_DOWN && e.repeatCount == 0) press() else if (e.action == AndroidKey.ACTION_UP) letGo()
        }
        return false
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = false

    private fun press() {
        down = true
        at = SystemClock.uptimeMillis()
        OsAnswer.gives()
        run?.cancel()
        run = coroutineScope.launch {
            // (some way in the first frame already: a press is seen, not faded in)
            give.snapTo(FIRST)
            give.animateTo(1f, spring(dampingRatio = 1f, stiffness = 1_600f)) { invalidateDraw() }
        }
        invalidateDraw()
    }

    private fun letGo() {
        if (!down) return
        down = false
        val seen = SystemClock.uptimeMillis() - at
        run?.cancel()
        run = coroutineScope.launch {
            // (a quick tap still shows as one)
            if (seen < LEAST_MS) delay(LEAST_MS - seen)
            give.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 520f)) { invalidateDraw() }
            invalidateDraw()
        }
    }

    override fun onReset() {
        down = false
        focused = false
        // (a list's button taken for another line mid-press stood a little small for good)
        give = Animatable(0f)
    }

    override fun ContentDrawScope.draw() {
        val g = give.value
        // (a whole page or a dimmed screen that takes OK is no button)
        if (g == 0f || size.minDimension <= 0f || (size.width > PAGE_W.toPx() && size.height > PAGE_H.toPx())) {
            drawContent()
            return
        }
        // A chip gives by a sixteenth, a wide row by a few points each side
        val by = minOf(MOST, SIDE.toPx() * 2f / size.width)
        val whole = this
        scale(1f - by * g) { whole.drawContent() }
    }

    private companion object {
        const val FIRST = 0.5f
        const val LEAST_MS = 80L
        const val MOST = 0.06f
        val SIDE = 6.dp
        val PAGE_W = 620.dp
        val PAGE_H = 320.dp
    }
}
