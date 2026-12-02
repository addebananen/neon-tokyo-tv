package com.lumera.app.ui.motion

import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp

/**
 * A width that animates, read while measuring rather than while composing: the frames of the
 * animation lay the box out again without recomposing it and everything in it, as
 * `Modifier.width(animated)` does on every frame. [times] scales the width (a glow wider than its bar).
 */
fun Modifier.animatedWidth(width: State<Dp>, times: Float = 1f): Modifier =
    layout { measurable, constraints ->
        val w = (width.value * times).roundToPx().coerceIn(constraints.minWidth, constraints.maxWidth)
        val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
