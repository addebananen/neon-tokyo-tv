package com.lumera.app.os

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Neon Tokyo OS: a hold's hint, the remote's round OK in its thin ring then the words, as the
 * title page's "Hold for all 12 sources" has it: round means hold, so every hold hint uses it (a
 * square OK cap read as a press there, critic film round 31).
 */
@Composable
// [key]: the key held, OK unless said ("Back" for the corner film's stop, critic film round 40:
// a square Back cap read as a press)
// [slot]: in a column of keycaps (the live banner's), the key set at the slot's right end, as
// OsKeyHint sets its keycaps, so its words start on the column's line (critic film round 50: the
// round OK stood 66 px left of the keycaps above it); [shadow] as the column's words have it
internal fun OsHoldHint(
    word: String,
    modifier: Modifier = Modifier,
    wordColor: Color = Color.White.copy(alpha = 0.72f),
    key: String = "OK",
    slot: androidx.compose.ui.unit.Dp = 0.dp,
    shadow: Boolean = false
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        // (in a key column, centred in the one-glyph keys' 36 dp, on OK's axis: right-aligned it
        // stood 7 px off it, critic film round 57)
        if (slot > 0.dp) Box(Modifier.width(slot), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.widthIn(min = 36.dp), contentAlignment = Alignment.Center) { OsHoldKey(key) }
        }
        else OsHoldKey(key)
        Spacer(Modifier.width(8.dp))
        Text(
            word,
            style = LocalTextStyle.current.merge(
                TextStyle(
                    fontSize = 14.sp, color = wordColor,
                    shadow = if (shadow) androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.55f), blurRadius = 8f) else null
                )
            ),
            maxLines = 1
        )
    }
}

/** The held key itself: the round OK in its thin ring, or a longer key in a round-ended capsule. */
@Composable
private fun OsHoldKey(key: String) {
    // (a longer key, "Back", in a round-ended capsule at the keycaps' size: squeezed into the
    // 26 dp circle its letters stood 7 px tall, critic film round 41)
    val long = key.length > 2
    Box(
        contentAlignment = Alignment.Center,
        modifier = (if (long) Modifier.height(26.dp).widthIn(min = 26.dp) else Modifier.size(26.dp))
            .drawBehind {
                val ring = 1.5.dp.toPx()
                if (long) {
                    val w = size.width
                    val h = size.height
                    drawRoundRect(
                        Color(0xFF2B3446),
                        topLeft = androidx.compose.ui.geometry.Offset(ring * 1.6f, ring * 1.6f),
                        size = androidx.compose.ui.geometry.Size(w - ring * 3.2f, h - ring * 3.2f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius((h - ring * 3.2f) / 2f)
                    )
                    drawRoundRect(
                        Color.White.copy(alpha = 0.3f),
                        topLeft = androidx.compose.ui.geometry.Offset(ring / 2f, ring / 2f),
                        size = androidx.compose.ui.geometry.Size(w - ring, h - ring),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius((h - ring) / 2f),
                        style = Stroke(ring)
                    )
                } else {
                    drawCircle(Color(0xFF2B3446), radius = size.minDimension / 2f - ring * 1.6f)
                    drawCircle(Color.White.copy(alpha = 0.3f), radius = (size.minDimension - ring) / 2f, style = Stroke(ring))
                }
            }
            .then(if (long) Modifier.padding(horizontal = 10.dp) else Modifier)
    ) {
        // (OK at 12 sp, near the square cap's 14: at 9 sp the round mark's OK read smaller than the
        // cap's above it, critic film rounds 51 and 52)
        Text(key, color = Color.White.copy(alpha = 0.92f), fontSize = if (long) 11.sp else 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp, maxLines = 1, softWrap = false)
    }
}
