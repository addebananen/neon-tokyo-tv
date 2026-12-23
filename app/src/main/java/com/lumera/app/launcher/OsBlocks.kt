package com.lumera.app.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Neon Tokyo OS's shared building blocks for its sheets (the themes & settings thread keeps them;
 * round 52 found four colours of step number and three weights of sheet title across the OS):
 *
 * - A sheet's title: [OsSheetTitle], Outfit at 30 sp in the OS's one weight, white.
 * - A numbered step: [OsStep] ([StepBadge] and its words), the same on every sheet that lists steps.
 * - Keys at the foot: [SheetHint] with a key's name ("OK", "Back") in a small cap, or a [HintMark]
 *   for a drawn arrow; OK is always the word, never a dot.
 * - Leaving a sheet: a sheet with things to choose says "Back  Close" at its foot; a sheet with
 *   nothing to focus but its exit (a QR code and an address) has one Done button instead, at the
 *   foot of its left column (GlassButton's sheetDone size).
 */
internal object OsType {
    /** A sheet's title. */
    val sheetTitle: TextStyle
        get() = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 30.sp, color = Color.White)

    /** A step's words, and other running words in a sheet's column. */
    val stepText: TextStyle
        get() = TextStyle(
            fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp,
            color = Color.White.copy(alpha = 0.9f), lineBreak = LineBreak.Paragraph
        )
}

@Composable
internal fun OsSheetTitle(text: String, modifier: Modifier = Modifier) {
    BasicText(text, style = OsType.sheetTitle, modifier = modifier)
}

/** A step's number: one quiet glass disc on every sheet, whatever the sheet's own colour. */
@Composable
internal fun StepBadge(n: Int, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(24.dp)
            .background(Color.White.copy(alpha = 0.12f), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        BasicText("$n", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Color.White))
    }
}

/** A numbered step: its badge, then what to do, the words hung beside the badge. */
@Composable
internal fun OsStep(n: Int, text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.Start) {
        StepBadge(n, Modifier.padding(top = 0.dp))
        Spacer(Modifier.width(12.dp))
        BasicText(text, style = OsType.stepText, modifier = Modifier.padding(top = 2.dp))
    }
}
