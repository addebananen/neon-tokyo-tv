package com.lumera.app.os

import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Neon Tokyo OS: where the app's `Dialog { }` calls go in the OS build (see FocusGuard in
 * app/build.gradle.kts, which hands them over by this exact list of parameters). A sheet has a
 * window of its own, so its keys never pass the activity's dispatchKeyEvent, where OsFocus.key
 * takes an arrow that leads to something not on the screen: here they pass it too. And a held
 * arrow keeps the same calm pace in a sheet as on the screen under it (KeyPace): the guide's
 * player, every sheet of Home and the theme picker ran at 20 steps a second.
 */
@Composable
fun OsDialog(onDismissRequest: () -> Unit, properties: DialogProperties = DialogProperties(), content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            val was = window?.callback
            if (was != null && was !is GuardedKeys) {
                window.callback = GuardedKeys(was, view)
                android.util.Log.i("NeonFocus", "a sheet's keys are guarded")
            }
            onDispose { }
        }
        content()
    }
}

private class GuardedKeys(private val to: Window.Callback, private val view: android.view.View) : Window.Callback by to {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        com.lumera.app.ui.motion.KeyPace.drop(event, view.rootView) || OsFocus.key { to.dispatchKeyEvent(event) }

    // (Java's default methods are not handed on by Kotlin's `by`)
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) =
        to.onProvideKeyboardShortcuts(data, menu, deviceId)

    override fun onPointerCaptureChanged(hasCapture: Boolean) = to.onPointerCaptureChanged(hasCapture)
}
