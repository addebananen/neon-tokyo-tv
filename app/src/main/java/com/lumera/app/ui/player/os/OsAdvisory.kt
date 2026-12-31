package com.lumera.app.ui.player.os

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.ui.components.NeonPalette

/**
 * Neon Tokyo OS: the film's age rating as it opens, top left over the picture for a few seconds,
 * a cyan rule beside "RATED" and the rating, in the shadow the player's other words over the
 * picture wear (critic film round 24: the Apple TV app and Netflix say it at the start).
 */
@Composable
internal fun OsAdvisory(rating: String, modifier: Modifier = Modifier) {
    val shade = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 10f)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Spacer(
            Modifier
                .width(3.dp)
                .height(46.dp)
                .background(com.lumera.app.os.OsOn.lit.copy(alpha = 0.95f), RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                "RATED",
                style = LocalTextStyle.current.merge(TextStyle(
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.72f),
                    shadow = shade
                ))
            )
            Spacer(Modifier.height(2.dp))
            Text(
                rating,
                style = LocalTextStyle.current.merge(TextStyle(
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    shadow = shade
                )),
                maxLines = 1
            )
        }
    }
}
