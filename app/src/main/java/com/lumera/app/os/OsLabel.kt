package com.lumera.app.os

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

/**
 * A page's cyan capitals spaced as the OS's other cyan labels are ("TOP RESULT" 3 sp at 12 sp):
 * through the glass style the eyebrow came out at 1.5 sp, so "WELCOME TO" and "WATCHLIST" read
 * tight beside them (critic film rounds 28 and 29). Only in the OS; elsewhere the style as it is.
 */
internal fun TextStyle.osLabelSpaced(spacing: Float): TextStyle = if (NeonOs.active) copy(letterSpacing = spacing.sp) else this
