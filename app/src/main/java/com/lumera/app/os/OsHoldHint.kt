package com.lumera.app.os

import androidx.compose.foundation.layout.Box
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
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(26.dp)
                .drawBehind {
                    val ring = 1.5.dp.toPx()
                    drawCircle(Color(0xFF2B3446), radius = size.minDimension / 2f - ring * 1.6f)
                    drawCircle(Color.White.copy(alpha = 0.3f), radius = (size.minDimension - ring) / 2f, style = Stroke(ring))
                }
        ) {
            Text(key, color = Color.White.copy(alpha = 0.92f), fontSize = if (key.length > 2) 7.5.sp else 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp, maxLines = 1, softWrap = false)
        }
        Spacer(Modifier.width(8.dp))
        Text(word, style = LocalTextStyle.current.merge(TextStyle(fontSize = 14.sp, color = wordColor)), maxLines = 1)
    }
}
