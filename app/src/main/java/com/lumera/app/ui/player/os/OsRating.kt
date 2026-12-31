package com.lumera.app.ui.player.os

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.ui.components.NeonPalette

/** The three answers to "How was it?": their keys as the ratings keep them, words and marks. */
private class RateChoice(val key: Int, val word: String, val on: ImageVector, val off: ImageVector)

private val choices = listOf(
    RateChoice(-1, "Not for me", Icons.Rounded.ThumbDown, OsThumbs.DownOpen),
    RateChoice(1, "Like it", Icons.Rounded.ThumbUp, OsThumbs.UpOpen),
    RateChoice(2, "Love it", Icons.Rounded.Favorite, Icons.Outlined.FavoriteBorder)
)

/**
 * Neon Tokyo OS: "Not for me", "Like it", "Love it" side by side, the one chosen in cyan.
 * OK on the chosen one takes it back. [wide] gives each its word (a film's end); without, round
 * marks only, the word of the one in focus under them (the title menu).
 * [modifierOf] lets the caller hang a focus requester on one of them, by its key.
 */
@Composable
internal fun OsRateButtons(
    rating: Int,
    onRate: (Int) -> Unit,
    wide: Boolean,
    modifier: Modifier = Modifier,
    modifierOf: (Int) -> Modifier = { Modifier }
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        choices.forEach { c ->
            RateButton(c, chosen = rating == c.key, wide = wide, modifier = modifierOf(c.key)) {
                onRate(if (rating == c.key) 0 else c.key)
            }
        }
    }
}

@Composable
private fun RateButton(choice: RateChoice, chosen: Boolean, wide: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(150), label = "rate")
    val shape = RoundedCornerShape(999.dp)
    val rest = if (chosen) Color.White else Color.White.copy(alpha = 0.86f)
    // (chosen and in focus: the white plate with its mark and word in the deep cyan, so the
    // choice still shows under the focus, critic film round 6)
    // (then dark as any focused word: the deep cyan read at about 3:1 on the white, critic film
    // round 10; the cyan rim alone says it is the one chosen)
    val ink = lerp(rest, Color(0xFF0A1726), lit)
    Row(
        modifier
            .height(if (wide) 44.dp else 42.dp)
            .clip(shape)
            // (chosen: filled with the one blue whatever is on in the OS has, Settings' switches and
            // Control Center's tiles; it was a cyan of the film app's own)
            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(if (chosen) listOf(com.lumera.app.os.OsOn.from, com.lumera.app.os.OsOn.to) else listOf(Color.White.copy(alpha = 0.1f), Color.White.copy(alpha = 0.1f))))
            .background(Color(0xF2F4F9FF).copy(alpha = 0.95f * lit))
            // (chosen keeps its cyan rim in focus too, round 8: the white plate alone read as only focused)
            .border(if (chosen && focused) 2.dp else 1.dp, if (chosen) (if (focused) com.lumera.app.os.OsOn.ink else com.lumera.app.os.OsOn.lit.copy(alpha = 0.7f)) else Color.White.copy(alpha = 0.16f * (1f - lit)), shape)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .focusable(interactionSource = source)
            .padding(horizontal = if (wide) 14.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(if (chosen) choice.on else choice.off, contentDescription = choice.word, tint = ink, modifier = Modifier.size(if (wide) 18.dp else 20.dp))
        if (wide) {
            Spacer(Modifier.width(8.dp))
            Text(choice.word, color = ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
        }
    }
}
