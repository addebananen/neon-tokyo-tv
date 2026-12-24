package com.lumera.app.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged

/**
 * Neon Tokyo OS: asks a list to bring the poster's own place into view, top to bottom, not the
 * layer drawn over it. The poster in focus lifts and tips on that layer (NeonMotion), and the rect
 * a list scrolls by was the layer's: tipped towards the remote, its top stood above the poster's,
 * so a row walked down to landed 7.5 dp under where a row reached at once stood ("Coming soon"
 * under "Popular films", critic film rounds 30 to 32). Across, nothing changes. Goes before the
 * card's layer in its modifiers.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.osRestHeightInView(): Modifier = composed {
    val rest = remember { RestHeight() }
    this.onSizeChanged { rest.height = it.height.toFloat() }.bringIntoViewResponder(rest)
}

@OptIn(ExperimentalFoundationApi::class)
private class RestHeight : BringIntoViewResponder {
    var height = 0f

    override fun calculateRectForParent(localRect: Rect): Rect =
        if (height <= 0f) localRect else Rect(localRect.left, 0f, localRect.right, height)

    // (the card scrolls nothing of its own: the list above it does)
    override suspend fun bringChildIntoView(localRect: () -> Rect?) {}
}
