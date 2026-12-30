package com.lumera.app.ui.details

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import com.lumera.app.ui.motion.NeonMotion

/** Which card of a row holds the focus, for [osMakeRoom]; -1 while none does. */
@Stable
internal class OsRowFocus {
    var at by mutableIntStateOf(-1)
}

@Composable
internal fun rememberOsRowFocus(): OsRowFocus = remember { OsRowFocus() }

/**
 * Neon Tokyo OS: the cards after the one in focus step right by [room] while it grows to the right
 * from its left edge, so the gutter between it and the next stays as it was (critic film round 8:
 * the grown card's ring touched its neighbour, 43 px of gutter down to 1). [room] is how far the
 * card in focus grows: its width times what the lift adds. They part on the lift's own spring and
 * close on its settle, so the row moves as one.
 */
internal fun Modifier.osMakeRoom(row: OsRowFocus, index: Int, room: Dp): Modifier = composed {
    val shift = remember { Animatable(0f) }
    val parted = row.at in 0 until index
    LaunchedEffect(parted) { shift.animateTo(if (parted) 1f else 0f, if (parted) NeonMotion.Lift else NeonMotion.Settle) }
    this
        .onFocusChanged {
            if (it.hasFocus) row.at = index else if (row.at == index) row.at = -1
        }
        // (drawn aside, not moved: a layer's shift counted as the card's own place, so the row
        // scrolled to where a card stood parted and left it [room] short of the page's line, its
        // first letters cut)
        .drawWithContent {
            val by = shift.value * room.toPx()
            if (by == 0f) drawContent() else translate(left = by) { this@drawWithContent.drawContent() }
        }
}
