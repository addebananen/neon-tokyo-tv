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
internal fun OsHoldHint(word: String, modifier: Modifier = Modifier, wordColor: Color = Color.White.copy(alpha = 0.72f), key: String = "OK") {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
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
            Text(key, color = Color.White.copy(alpha = 0.92f), fontSize = if (long) 11.sp else 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp, maxLines = 1, softWrap = false)
        }
        Spacer(Modifier.width(8.dp))
        Text(word, style = LocalTextStyle.current.merge(TextStyle(fontSize = 14.sp, color = wordColor)), maxLines = 1)
    }
}
