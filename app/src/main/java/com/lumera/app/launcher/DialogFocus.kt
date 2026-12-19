package com.lumera.app.launcher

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
        // (a few tries more: the node may be placed a frame after the window has the focus)
        repeat(25) {
            if (has()) return@LaunchedEffect
            runCatching { requester.requestFocus() }
            delay(80)
        }
    }
}
