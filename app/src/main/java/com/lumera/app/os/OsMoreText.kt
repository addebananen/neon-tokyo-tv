package com.lumera.app.os

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import com.lumera.app.ui.motion.osNeonRimAt
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

/** Where to cut a story so "…  More" fits on its last line: back to a space before [end]. */
internal fun osMoreCut(text: String, end: Int, room: Int = 9): Int {
    val stop = (end - room).coerceIn(0, text.length)
    val space = text.lastIndexOf(' ', (stop - 1).coerceAtLeast(0))
    return if (space > 0) space else stop
}

/**
 * Neon Tokyo OS: a story in a few lines that, when it runs longer, ends in a cyan "More" and takes
 * focus (a soft plate behind it, as Apple TV's synopsis); OK opens the whole of it on a glass sheet,
 * Up and Down move through it, Back closes it. Short stories are plain text and take no focus.
 */
@Composable
fun OsMoreText(
    text: String,
    heading: String,
    style: TextStyle,
    color: Color,
    maxLines: Int,
    modifier: Modifier = Modifier,
    subheading: String? = null
) {
    // -1: the whole text fits; otherwise where it is cut for "…  More"
    var cut by remember(text, maxLines) { mutableStateOf(-2) }
    var focused by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    // where "More" sits in the text, for its white pill in focus
    var moreBox by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val more = cut >= 0
    val shown = if (!more) buildAnnotatedString { append(text) } else buildAnnotatedString {
        append(text.substring(0, cut).trimEnd().trimEnd(',', ';', ':', '.'))
        append("…   ")
        // (in focus, dark on a white pill, as every key in focus: a cyan word on a faint plate
        // didn't read as focused from the sofa, critic film round 13)
        // (then one mark only: the plate is the focus and "More" stays the cyan word, bold, underlined
        // in focus; a white pill inside the plate was a second focus mark, critic film round 21)
        withStyle(SpanStyle(
            color = com.lumera.app.ui.components.NeonPalette.Cyan,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
            textDecoration = if (focused) androidx.compose.ui.text.style.TextDecoration.Underline else null
        )) { append("More") }
    }
    Text(
        shown,
        style = style,
        color = if (focused) Color.White else color,
        maxLines = maxLines,
        overflow = if (more) TextOverflow.Clip else TextOverflow.Ellipsis,
        onTextLayout = { r ->
            // first pass: the text as it is; then, if "More" itself ran over, a word sooner
            if (cut == -2) {
                cut = if (r.hasVisualOverflow) osMoreCut(text, r.getLineEnd(maxLines - 1, visibleEnd = true)) else -1
            } else if (cut > 0 && r.hasVisualOverflow) {
                cut = osMoreCut(text, cut, room = 1)
            } else if (cut >= 0 && !r.hasVisualOverflow) {
                val end = r.layoutInput.text.length
                if (end >= 4) {
                    val a = r.getBoundingBox(end - 4)
                    val b = r.getBoundingBox(end - 1)
                    moreBox = androidx.compose.ui.geometry.Rect(a.left, minOf(a.top, b.top), b.right, maxOf(a.bottom, b.bottom))
                }
            }
        },
        modifier = modifier
            .drawBehind {
                if (focused) {
                    // (12 dp of plate under the last line, and the pill no taller than the words
                    // with a space more before it: it touched the "…" and all but reached the
                    // plate's foot, critic film round 15)
                    // (10 dp on the left, the ring's outside still clear of the 48 dp safe line:
                    // at 12 the ring stood at x 46, critic film round 30)
                    val px = 12.dp.toPx(); val pxStart = 10.dp.toPx(); val py = 8.dp.toPx(); val pyEnd = 12.dp.toPx()
                    // (a firmer plate with the focus rim, so it reads as focused from the sofa alone)
                    // (the posters' own focus mark, a 3 dp white ring, round the plate: a thin
                    // glass rim was the app's only focus mark that was neither the plate nor the
                    // ring, and beside Play it read as unfocused, critic film round 26)
                    drawRoundRect(
                        Color.White.copy(alpha = 0.14f),
                        topLeft = Offset(-pxStart, -py),
                        size = Size(size.width + pxStart + px, size.height + py + pyEnd),
                        cornerRadius = CornerRadius(12.dp.toPx())
                    )
                    // (and in their light, its glow with it: a hard white box read as another
                    // system's, whole-OS critic round 62)
                    val ring = 3.dp.toPx()
                    osNeonRimAt(
                        Offset(-pxStart - ring, -py - ring),
                        Size(size.width + pxStart + px + 2 * ring, size.height + py + pyEnd + 2 * ring),
                        12.dp.toPx() + ring, ring, 1f, reach = 8.dp.toPx()
                    )
                }
            }
            .then(
                if (more) Modifier
                    .onFocusChanged {
                        if (it.isFocused && !focused) android.util.Log.i("NeonMore", "focus $heading")
                        focused = it.isFocused
                    }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        android.util.Log.i("NeonMore", "open $heading")
                        open = true
                    }
                else Modifier
            )
    )
    if (open) OsMoreSheet(heading, subheading, text) { open = false }
}

/** An age rating among a title's facts: "PG-13", "R", "TV-MA", "15", "7+". */
internal val OS_AGE_MARK = Regex("^(G|PG|PG-13|R|NC-17|NR|U|12A|TV-Y7?|TV-G|TV-PG|TV-14|TV-MA|Btl|\\d{1,2}\\+?)$")

/** The whole story on the OS's navy glass, over a dimmed page. */
@Composable
private fun OsMoreSheet(heading: String, subheading: String?, text: String, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        // (85 %: at 70 the page's logo and buttons competed with the sheet, critic film round 27)
        Box(Modifier.fillMaxSize().background(Color(0xD9040812)), contentAlignment = Alignment.Center) {
            val shape = RoundedCornerShape(24.dp)
            Column(
                Modifier
                    // (about seventy letters a line: at 720 dp it ran 88, critic film round 13)
                    .width(600.dp)
                    .heightIn(max = 440.dp)
                    .background(Brush.verticalGradient(listOf(Color(0xFF142640), Color(0xFF0A1426))), shape)
                    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.06f))), shape)
                    .padding(horizontal = 40.dp, vertical = 32.dp)
            ) {
                Text(heading, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                subheading?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(4.dp))
                    // (the rating with the yellow IMDb mark the hero and Home draw, not "IMDb 8.1"
                    // in words, critic film round 21)
                    val imdb = remember(it) { Regex("IMDb (\\S+)$").find(it) }
                    // (the age rating in its box, as on the page under the sheet: plain "PG-13"
                    // here was a second way of writing it, critic film round 26)
                    val facts = remember(it) {
                        (if (imdb != null) it.substring(0, imdb.range.first) else it)
                            .split('\u00B7').map { f -> f.trim() }.filter { f -> f.isNotEmpty() }
                    }
                    val ageAt = facts.indexOfFirst { f -> OS_AGE_MARK.matches(f) }
                    if (imdb != null || ageAt >= 0) Row(verticalAlignment = Alignment.CenterVertically) {
                        facts.forEachIndexed { i, f ->
                            if (i > 0) Text("  \u00B7  ", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, lineHeight = 20.sp, maxLines = 1)
                            // (in the line's own grey at medium weight, the line 20 sp as Home's:
                            // bold, brighter and taller than its line it was the loudest fact,
                            // critic film round 27)
                            if (i == ageAt) Text(
                                f, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                                modifier = Modifier
                                    .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) else Text(f, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, lineHeight = 20.sp, maxLines = 1)
                        }
                        if (imdb != null) {
                            if (facts.isNotEmpty()) Text("  \u00B7  ", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, maxLines = 1)
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(id = com.lumera.app.R.drawable.imdb_logo),
                                contentDescription = "IMDb",
                                modifier = Modifier.height(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(imdb.groupValues[1], color = Color.White.copy(alpha = 0.86f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    } else Text(it, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text,
                    color = Color.White.copy(alpha = 0.86f), fontSize = 17.sp, lineHeight = 26.sp,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .focusRequester(focus)
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionDown -> { scope.launch { scroll.animateScrollBy(180f) }; true }
                                Key.DirectionUp -> { scope.launch { scroll.animateScrollBy(-180f) }; true }
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onClose(); true }
                                Key.DirectionLeft, Key.DirectionRight -> true
                                else -> false
                            }
                        }
                        .focusable()
                        .verticalScroll(scroll)
                )
                Spacer(Modifier.height(18.dp))
                // (at the sheet's foot right and quieter, where a hint sits, not where a button
                // would: at the left "Back" read as a key in focus, critic film round 14)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End,
                    // (the keys whole, raised as the guide's and the banner's are; dimmed as one layer
                    // their lip went and "Back" read as a filled button, critic film round 17; the
                    // words alone are quiet)
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val quiet = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.6f)
                    if (scroll.maxValue > 0) {
                        OsKeyHint("▲ ▼", "Read on", wordColor = quiet)
                        Spacer(Modifier.width(24.dp))
                    }
                    OsKeyHint("Back", "Close", wordColor = quiet)
                }
            }
        }
    }
}
