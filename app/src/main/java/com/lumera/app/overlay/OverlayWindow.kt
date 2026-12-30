package com.lumera.app.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * A window drawn over whatever the TV shows, the film, an app or a console, from the overlay
 * service. It never takes the focus or a press: the remote keeps working the app beneath it.
 *
 * [content] gets whether it is showing, so it can animate in and out; [hide] waits for the way
 * out before the window goes. One window lives for one showing.
 */
internal class OverlayWindow(
    private val context: Context,
    private val gravity: Int,
    private val exitMs: Long,
    /** The whole screen, for a panel that dims what is behind it. */
    private val fullScreen: Boolean = false,
    /**
     * A window worked with a controller (the game menu): it takes the focus, and every key that
     * reaches it goes here first (true: taken). A controller's D-pad and stick that come as
     * motion, not keys, reach it too: Android turns them into D-pad keys for a focused window.
     */
    private val onKey: ((android.view.KeyEvent) -> Boolean)? = null,
    /** With [onKey]: the window has the focus, so keys no longer go to the app under it. */
    private val onFocused: () -> Unit = {},
    /** Where the content sits in its window (the top right by default, as the banners). */
    private val align: Alignment = Alignment.TopEnd,
    private val content: @Composable (shown: Boolean) -> Unit
) : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    private val windows = context.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val shown: MutableState<Boolean> = mutableStateOf(false)
    private var view: android.view.View? = null
    private var leaving = false

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    /** What it draws in, while it is up. */
    val root: android.view.View? get() = view

    /** On screen and not on its way out. */
    val isShowing: Boolean get() = view != null && !leaving

    fun show(): Boolean {
        if (view != null) return true
        saved.performAttach()
        saved.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        val compose = ComposeView(context).apply {
            setViewTreeLifecycleOwner(this@OverlayWindow)
            setViewTreeSavedStateRegistryOwner(this@OverlayWindow)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            // Right-aligned in a window as wide as the screen: a window that wraps its content is
            // measured at the narrow dialog width first, which squeezed the HUD's chips
            setContent {
                Box(if (fullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth(), contentAlignment = align) { content(shown.value) }
            }
        }
        // (a window worked with a controller: its keys to [onKey] before anything else sees them)
        // (the window's root carries the owners too: Compose finds them from the window's root
        // view up, and with a key root around it the ComposeView isn't that root; CI run
        // 51010528894 crashed on "ViewTreeLifecycleOwner not found from KeyRoot")
        val root: android.view.View = onKey?.let { take ->
            KeyRoot(context, take, onFocused).apply {
                setViewTreeLifecycleOwner(this@OverlayWindow)
                setViewTreeSavedStateRegistryOwner(this@OverlayWindow)
                addView(compose)
            }
        } ?: compose
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            if (fullScreen) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            (if (onKey != null) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = this@OverlayWindow.gravity
            title = "NeonOverlay"
        }
        return runCatching { windows.addView(root, params) }
            .onSuccess {
                view = root
                registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
                registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
                // A frame first at rest, so the way in animates
                handler.post { shown.value = true }
            }
            .onFailure {
                Log.w("OverlayWindow", "Could not show the overlay", it)
                registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
            .isSuccess
    }

    /** Hides the window: after its leaving animation, or at once with [now] (the focus straight back to the app under it). */
    fun hide(now: Boolean = false, then: () -> Unit = {}) {
        val compose = view ?: return then()
        if (now) {
            handler.removeCallbacksAndMessages(null)
            shown.value = false
            leaving = false
            remove(compose)
            return then()
        }
        if (leaving) return
        if (!shown.value) {
            // Never got as far as showing
            handler.removeCallbacksAndMessages(null)
            remove(compose)
            return then()
        }
        shown.value = false
        leaving = true
        handler.postDelayed({ remove(compose); then() }, exitMs)
    }

    /** Gone at once, as when the service stops. */
    fun close() {
        handler.removeCallbacksAndMessages(null)
        view?.let { remove(it) }
    }

    private fun remove(compose: android.view.View) {
        if (view !== compose) return
        view = null
        leaving = false
        runCatching { windows.removeViewImmediate(compose) }
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }

    companion object {
        const val RIGHT = Gravity.END or Gravity.CENTER_VERTICAL
        const val TOP_RIGHT = Gravity.END or Gravity.TOP
        const val TOP_LEFT = Gravity.START or Gravity.TOP
        const val FULL = Gravity.FILL
    }
}

/**
 * The root of a window worked with a controller: every key goes to [take] first; a controller's
 * D-pad hat and sticks are left to Android, which sends them on as D-pad keys (through [take]).
 * Triggers that are only axes (an Xbox pad, an 8BitDo in X-input mode: no L2/R2 key at all) are
 * read here and given to [take] as the L2/R2 keys a DualSense sends (function critic 9: the menu's
 * quick save and load never came from those pads).
 */
private class KeyRoot(context: Context, private val take: (android.view.KeyEvent) -> Boolean, private val onFocused: () -> Unit) : android.widget.FrameLayout(context) {
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) onFocused()
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean = take(event) || super.dispatchKeyEvent(event)

    private var leftDown = false
    private var rightDown = false
    // A trigger counts only once it has been seen let go since the window came up: one already
    // held as the menu opened (an N64's Z on L2, held through play) never fires a quick load the
    // moment a stick moves (function critic 10)
    private var leftArmed = false
    private var rightArmed = false

    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean {
        if (!event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)) return super.dispatchGenericMotionEvent(event)
        if (event.action == android.view.MotionEvent.ACTION_MOVE) {
            // (a pad that sends L2/R2 as keys too, a DualSense, has them from its keys: the axes
            // as well would say each press twice)
            val keys = event.device?.hasKeys(android.view.KeyEvent.KEYCODE_BUTTON_L2, android.view.KeyEvent.KEYCODE_BUTTON_R2)
            if (keys != null && keys.size == 2 && keys[0] && keys[1]) return false
            val left = maxOf(event.getAxisValue(android.view.MotionEvent.AXIS_LTRIGGER), event.getAxisValue(android.view.MotionEvent.AXIS_BRAKE))
            val right = maxOf(event.getAxisValue(android.view.MotionEvent.AXIS_RTRIGGER), event.getAxisValue(android.view.MotionEvent.AXIS_GAS))
            if (left < TRIGGER_OFF) leftArmed = true
            if (right < TRIGGER_OFF) rightArmed = true
            // (pressed past half way, let go under a third: a trigger resting at 0.4 never flickers)
            if (leftArmed) leftDown = trigger(event, leftDown, left, android.view.KeyEvent.KEYCODE_BUTTON_L2)
            if (rightArmed) rightDown = trigger(event, rightDown, right, android.view.KeyEvent.KEYCODE_BUTTON_R2)
        }
        // (the hat and the sticks still Android's, sent on as D-pad keys)
        return false
    }

    private fun trigger(event: android.view.MotionEvent, down: Boolean, value: Float, code: Int): Boolean {
        val now = if (down) value > TRIGGER_OFF else value >= TRIGGER_ON
        if (now != down) {
            val at = event.eventTime
            take(android.view.KeyEvent(at, at, if (now) android.view.KeyEvent.ACTION_DOWN else android.view.KeyEvent.ACTION_UP, code, 0, 0, event.deviceId, 0, 0, android.view.InputDevice.SOURCE_GAMEPAD))
        }
        return now
    }

    private companion object {
        const val TRIGGER_ON = 0.5f
        const val TRIGGER_OFF = 0.3f
    }
}
