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
 * Neon Tokyo OS: asks a list to bring the poster's own place into view, not the layer drawn over
 * it as it is that moment. The poster in focus lifts and tips on that layer (NeonMotion), and the
 * rect a list scrolls by was the layer's: tipped towards the remote, its top stood above the
 * poster's, so a row walked down to landed 7.5 dp under where a row reached at once stood
 * ("Coming soon" under "Popular films", critic film rounds 30 to 32). Top to bottom it is the
 * poster at rest; across, the poster at its whole [lift] and untipped (grown from its middle, or
 * to the right alone when [pinLeft]), where a row's first poster always came to rest on the
 * page's keyline: read while it lifted and tipped, a row walked down to stood 5 dp left of one
 * reached at once (critic film round 33). Goes before the card's layer in its modifiers.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.osRestHeightInView(lift: Float = 1f, pinLeft: Boolean = false): Modifier = composed {
    val rest = remember { RestPlace() }
    rest.grow = (lift - 1f).coerceAtLeast(0f)
    rest.pinLeft = pinLeft
    this.onSizeChanged { rest.width = it.width.toFloat(); rest.height = it.height.toFloat() }.bringIntoViewResponder(rest)
}

@OptIn(ExperimentalFoundationApi::class)
private class RestPlace : BringIntoViewResponder {
    var width = 0f
    var height = 0f
    var grow = 0f
    var pinLeft = false

    override fun calculateRectForParent(localRect: Rect): Rect {
        if (width <= 0f || height <= 0f) return localRect
        val extra = width * grow
        return if (pinLeft) Rect(0f, 0f, width + extra, height)
        else Rect(-extra / 2f, 0f, width + extra / 2f, height)
    }

    // (the card scrolls nothing of its own: the list above it does)
    override suspend fun bringChildIntoView(localRect: () -> Rect?) {}
}
