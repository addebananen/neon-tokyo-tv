package com.lumera.app.os

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Neon Tokyo OS: a key of the remote as the film app's hints draw it, one keycap everywhere
 * (critic film round 7: six styles of key, from inline chips to 82 px tiles): 28 dp tall, 8 dp
 * round, the key in 14 sp. Opaque, with a darker lip under it as a key of the remote has (critic
 * film round 9: see-through keys took the picture's colour and read as the 4K / HDR chips beside
 * them).
 */
@Composable
internal fun OsKeycap(
    key: String,
    modifier: Modifier = Modifier,
    minWidth: Dp = 28.dp,
    shadow: Boolean = false,
    /** A size down, 20 dp tall: on a line of its own small type (the guide's time line). */
    small: Boolean = false
) {
    // (the remote's media keys, Rewind and Fast-forward, as their own glyphs: as text their
    // triangles read as Right's "▶" just below, critic film rounds 49 and 50)
    val media = key.isNotBlank() && key.replace(" ", "").chunked(2).all { it == "\u25C0\u25C0" || it == "\u25B6\u25B6" }
    // (in the one cap shape every remote key has: a pill for them alone was a second shape beside
    // ▶II's rounded square, critic film round 52)
    val shape = RoundedCornerShape(8.dp)
    if (media) {
        Row(
            modifier
                .height(28.dp)
                .widthIn(min = minWidth)
                .drawBehind {
                    val r = 8.dp.toPx()
                    drawRoundRect(KEY_LIP, topLeft = Offset(0f, 2.dp.toPx()), size = size, cornerRadius = CornerRadius(r, r))
                }
                .background(KEY_FILL, shape)
                .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            key.replace(" ", "").chunked(2).forEachIndexed { i, k ->
                if (i > 0) Spacer(Modifier.width(2.dp))
                androidx.compose.material3.Icon(
                    if (k == "\u25C0\u25C0") androidx.compose.material.icons.Icons.Rounded.FastRewind else androidx.compose.material.icons.Icons.Rounded.FastForward,
                    contentDescription = null,
                    // (at the D-pad triangle's height and weight: at 16 dp they read as dots beside
                    // the ▶ one line below, critic film round 51)
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        return
    }
    val capShape = if (small) RoundedCornerShape(6.dp) else shape
    Box(
        modifier
            .height(if (small) 20.dp else 28.dp)
            .widthIn(min = minWidth)
            .drawBehind {
                val r = (if (small) 6 else 8).dp.toPx()
                drawRoundRect(KEY_LIP, topLeft = Offset(0f, 2.dp.toPx()), size = size, cornerRadius = CornerRadius(r, r))
            }
            .background(KEY_FILL, capShape)
            .border(1.dp, Color.White.copy(alpha = 0.12f), capShape)
            .padding(horizontal = if (small) 5.dp else 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            key,
            style = LocalTextStyle.current.merge(
                TextStyle(
                    fontSize = if (small) 10.sp else 14.sp,
                    lineHeight = if (small) 12.sp else 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.92f),
                    shadow = if (shadow) KEY_SHADOW else null
                )
            ),
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * A keycap and what it does, "[OK] Play now", the words in 14 sp beside it. In a column of hints
 * [slot] gives every key the same room, the key hugging its own label at the room's end, so the
 * words start on one line (critic film round 9: keys stretched to one width read as buttons).
 */
@Composable
internal fun OsKeyHint(
    key: String,
    word: String,
    modifier: Modifier = Modifier,
    keyWidth: Dp = 28.dp,
    wordColor: Color = Color.White.copy(alpha = 0.72f),
    shadow: Boolean = false,
    slot: Dp = 0.dp,
    small: Boolean = false
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        // (in a column, every one-glyph key one width, OK's: right-aligned at 48, 44 and 39 px the
        // column's left edge stepped in, critic film round 56; two-glyph keys grow to the left)
        if (slot > 0.dp) Box(Modifier.width(slot), contentAlignment = Alignment.CenterEnd) {
            OsKeycap(key, minWidth = 36.dp, shadow = shadow)
        } else OsKeycap(key, minWidth = if (small) 24.dp else keyWidth, shadow = shadow, small = small)
        Spacer(Modifier.width(8.dp))
        Text(
            word,
            style = LocalTextStyle.current.merge(
                TextStyle(fontSize = if (small) 13.sp else 14.sp, lineHeight = if (small) 16.sp else androidx.compose.ui.unit.TextUnit.Unspecified, color = wordColor, shadow = if (shadow) KEY_SHADOW else null)
            ),
            maxLines = 1
        )
    }
}

private val KEY_FILL = Color(0xFF2B3446)
private val KEY_LIP = Color(0xE6050912)
private val KEY_SHADOW = Shadow(Color.Black.copy(alpha = 0.55f), blurRadius = 8f)
