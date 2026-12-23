package com.lumera.app.os

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit

/**
 * Neon Tokyo OS: a few lines of a story that, when they run out, end on a whole word before "…"
 * ([osWordCut]), never "finds hi…" (critic film round 19: the film end, the search top result
 * and the episode cards each cut their own way).
 */
@Composable
fun OsWholeWordText(
    text: String,
    maxLines: Int,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    style: TextStyle = LocalTextStyle.current,
) {
    var shown by remember(text, maxLines) { mutableStateOf(text) }
    Text(
        text = shown,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        lineHeight = lineHeight,
        style = style,
        maxLines = maxLines,
        overflow = if (shown != text) TextOverflow.Ellipsis else TextOverflow.Clip,
        onTextLayout = { r ->
            if (shown == text && r.hasVisualOverflow) shown = osWordCut(text, r.getLineEnd(r.lineCount - 1))
        }
    )
}
