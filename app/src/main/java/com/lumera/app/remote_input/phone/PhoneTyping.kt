package com.lumera.app.remote_input.phone

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * Neon Tokyo OS: the phone's keyboard for the OS's own places to type, the ones with a grid of
 * keys drawn on the TV and no text field Android could fill (a profile's name, YouTube's search,
 * the film search has its own way in [RemoteSearch]). While one is on screen the phone's keyboard
 * comes up by itself, opens with what is there, and every letter typed on the phone lands in it,
 * as an iPhone types into any field of an Apple TV.
 *
 * A screen says it takes text with [PhoneTypes]; [RemoteActions.text] hands it the phone's text,
 * and [PhoneRemote.state] tells the phone it is there.
 */
object PhoneTyping {
    class Target internal constructor(
        val hint: String,
        val app: String?,
        internal val text: () -> String,
        internal val onText: (String) -> Unit,
        internal val onSubmit: (() -> Unit)?
    )

    /** The OS's own text entry on screen now, the latest one shown. */
    @Volatile
    var target: Target? = null
        private set

    internal fun shown(t: Target) {
        target = t
        PhoneRemote.fieldChanged()
    }

    internal fun gone(t: Target) {
        if (target !== t) return
        target = null
        PhoneRemote.fieldChanged()
    }

    /**
     * The phone's whole text (each change sends it all); [submit] is its Go key. Answers whether
     * anything took it.
     */
    fun type(text: String, submit: Boolean): Boolean {
        val t = target ?: return false
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (target !== t) return@post
            if (text != t.text()) t.onText(text)
            if (submit) t.onSubmit?.invoke()
        }
        return true
    }
}

/**
 * This screen takes text from the phone while it is shown: [text] is what it holds now, [onText]
 * gets the phone's whole text as it changes, [onSubmit] its Go key. [app] names it on the phone's
 * keyboard ("Type in YouTube").
 */
@Composable
fun PhoneTypes(text: String, hint: String, app: String? = null, onSubmit: (() -> Unit)? = null, onText: (String) -> Unit) {
    if (!com.lumera.app.os.NeonOs.active) return
    val now = rememberUpdatedState(text)
    val take = rememberUpdatedState(onText)
    val go = rememberUpdatedState(onSubmit)
    val target = remember(hint, app) {
        PhoneTyping.Target(hint, app, { now.value }, { take.value(it) }, if (onSubmit != null) ({ go.value?.invoke() }) else null)
    }
    WhileInFront(target, { PhoneTyping.shown(target) }, { PhoneTyping.gone(target) })
    // (what the screen holds goes to the phone as it changes, so its keyboard follows the TV's)
    LaunchedEffect(text) { if (PhoneTyping.target === target) PhoneRemote.fieldChanged() }
}

/**
 * [shown] while this screen's window is in front (resumed), [gone] when it pauses or leaves: a
 * screen left under Home or another app keeps its composition, and while it said it took text the
 * phone's keyboard came up on Home and the letters went into the hidden screen (function critic).
 */
@Composable
internal fun WhileInFront(key: Any?, shown: () -> Unit, gone: () -> Unit) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val onShown = rememberUpdatedState(shown)
    val onGone = rememberUpdatedState(gone)
    DisposableEffect(owner, key) {
        // (added to a resumed owner, the observer is brought up to it at once: ON_RESUME comes then)
        val watch = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> onShown.value()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> onGone.value()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(watch)
        onDispose {
            owner.lifecycle.removeObserver(watch)
            onGone.value()
        }
    }
}
