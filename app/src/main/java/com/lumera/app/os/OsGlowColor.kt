package com.lumera.app.os

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** [c] as it may light the night ([OsGlow.of]), or [fallback] (the look's own glow) where it has no colour to lend. */
fun glowOf(c: Color, fallback: Color): Color =
    OsGlow.of(c.toArgb() and 0xFFFFFF)?.let { Color(it or 0xFF000000.toInt()).copy(alpha = c.alpha) } ?: fallback
