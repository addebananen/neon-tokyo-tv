package com.lumera.app.os

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * round, the key in 14 sp.
 */
@Composable
internal fun OsKeycap(
    key: String,
    modifier: Modifier = Modifier,
    minWidth: Dp = 28.dp,
    shadow: Boolean = false
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier
            .height(28.dp)
            .widthIn(min = minWidth)
            .background(Color.White.copy(alpha = 0.16f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.1f), shape)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            key,
            style = LocalTextStyle.current.merge(
                TextStyle(
                    fontSize = 14.sp,
                    lineHeight = 16.sp,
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

/** A keycap and what it does, "[OK] Play now", the words in 14 sp beside it. */
@Composable
internal fun OsKeyHint(
    key: String,
    word: String,
    modifier: Modifier = Modifier,
    keyWidth: Dp = 28.dp,
    wordColor: Color = Color.White.copy(alpha = 0.72f),
    shadow: Boolean = false
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        OsKeycap(key, minWidth = keyWidth, shadow = shadow)
        Spacer(Modifier.width(8.dp))
        Text(
            word,
            style = LocalTextStyle.current.merge(
                TextStyle(fontSize = 14.sp, color = wordColor, shadow = if (shadow) KEY_SHADOW else null)
            ),
            maxLines = 1
        )
    }
}

private val KEY_SHADOW = Shadow(Color.Black.copy(alpha = 0.55f), blurRadius = 8f)
