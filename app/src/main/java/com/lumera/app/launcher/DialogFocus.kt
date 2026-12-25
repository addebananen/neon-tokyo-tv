package com.lumera.app.launcher

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Inside a Dialog: [requester] takes the focus once the dialog's own window has it. Asked for
 * before that, the request goes nowhere, and on a slow box (the 4K test emulator took over 6 s,
 * run 50379615568) the sheet opened with nothing in focus, so the first press of a direction only
 * gave the focus to something instead of moving it. [has] says when it has arrived.
 */
@Composable
internal fun FocusOnceShown(requester: FocusRequester, has: () -> Boolean) {
    val window = LocalWindowInfo.current
    LaunchedEffect(requester) {
        snapshotFlow { window.isWindowFocused }.first { it }
        // (the node may be placed a frame after the window has the focus. A request made before it is
        // there does not count as a try: on a long list the slow test emulator took over the two
        // seconds of tries, and Settings › Look & feel stood open with no row in focus, run 738)
        var asked = 0
        val from = SystemClock.uptimeMillis()
        while (asked < 25 && SystemClock.uptimeMillis() - from < 15_000L) {
            // (asked for once whatever has it: Android gives a window's first focus to the first thing
            // in it, and Settings then opened on Find a setting, the row over its first page)
            if (asked > 0 && has()) return@LaunchedEffect
            if (runCatching { requester.requestFocus() }.isSuccess) asked++
            delay(80)
        }
    }
}
