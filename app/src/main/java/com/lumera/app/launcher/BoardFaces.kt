package com.lumera.app.launcher

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsAccess
import kotlin.math.roundToInt

/*
 * How Home's widgets look, each in its three sizes. One rule for them all: one thing said large
 * enough to be read from the sofa, one line under it, nothing smaller than 13 sp; the larger size
 * says more rather than the same thing bigger. They only draw what they are given (BoardFacts.kt).
 */

/** The light the evening's things are drawn in, and the colour of what goes on past midnight. */
internal val BoardWarm = Color(0xFFFFC98A)
internal val BoardLate = Color(0xFFFF8E73)

private val Pad = 14.dp

@Composable
internal fun BoardWords(
    text: String,
    size: Float,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
    bold: Boolean = false,
    color: Color? = null,
    lines: Int = 1,
    end: Boolean = false,
    /** A soft dark behind it, for words that stand on a picture. */
    shade: Boolean = false,
    /** A label in capitals, set as the system's others are: "ADMIT NEON", "HOCKEY LIVE". */
    spaced: Boolean = false
) {
    val look = LocalHomeLook.current
    val seen = if (OsAccess.contrast && alpha < 1f) alpha + (1f - alpha) * 0.7f else alpha
    BasicText(
        text, modifier, maxLines = lines, overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            fontFamily = look.font, fontWeight = if (bold) FontWeight.SemiBold else look.weight, fontSize = size.sp,
            letterSpacing = if (spaced) 1.2.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
            lineHeight = if (lines > 1) (size * 1.24f).sp else androidx.compose.ui.unit.TextUnit.Unspecified,
            // (lines of like length: never one word alone on the last)
            lineBreak = if (lines > 1) androidx.compose.ui.text.style.LineBreak.Heading else androidx.compose.ui.text.style.LineBreak.Unspecified,
            textAlign = if (end) TextAlign.End else TextAlign.Unspecified,
            color = (color ?: look.text).copy(alpha = seen),
            // (dark words on a white plate carry no dark behind them: it made them look smudged, h14)
            shadow = if (color != null && color.luminance() < 0.4f) null else if (shade) Shadow(Color(0xB3040818), blurRadius = 10f) else look.shade?.let { Shadow(it, blurRadius = 8f) }
        )
    )
}

/** What a widget says while it has nothing to say: a sign and two lines, never a blank pane. */
@Composable
internal fun BoxScope.BoardHush(glyph: Glyph, title: String, line: String?, size: BoardSize) {
    Row(Modifier.fillMaxSize().padding(horizontal = Pad), verticalAlignment = Alignment.CenterVertically) {
        NeonGlyph(glyph, LocalHomeLook.current.text.copy(alpha = 0.62f), Modifier.size(if (size == BoardSize.Large) 44.dp else 30.dp), plain = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BoardWords(title, if (size == BoardSize.Large) 19f else 15.5f, bold = true)
            if (line != null) BoardWords(line, if (size == BoardSize.Large) 15f else 13f, alpha = 0.74f, lines = 2)
        }
    }
}

/** Words set along a line, each with its middle at its share of the width, never outside it; one that would touch the word before it, or the last, is left out ("Now" and "08" stood on each other, round 64). */
@Composable
internal fun Along(at: List<Float>, modifier: Modifier = Modifier, keepLast: Boolean = false, content: @Composable () -> Unit) = Along({ i -> at.getOrElse(i) { 0f } }, modifier, keepLast, content)

/** One word at a place that moves ([at] is read as it is placed, so nothing else is made again). */
@Composable
internal fun Along(at: () -> Float, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Along({ _ -> at() }, modifier, false, content)

@Composable
private fun Along(at: (Int) -> Float, modifier: Modifier, keepLast: Boolean, content: @Composable () -> Unit) {
    Layout(content, modifier) { children, c ->
        val placed = children.map { it.measure(Constraints()) }
        val h = placed.maxOfOrNull { it.height } ?: 0
        layout(c.maxWidth, h) {
            fun x(i: Int) = (c.maxWidth * at(i) - placed[i].width / 2f).roundToInt().coerceIn(0, (c.maxWidth - placed[i].width).coerceAtLeast(0))
            val air = 10.dp.roundToPx()
            val end = placed.lastIndex
            var free = 0
            placed.forEachIndexed { i, p ->
                val at0 = x(i)
                if (i > 0 && at0 < free) return@forEachIndexed
                if (i in 1 until end && keepLast && at0 + p.width + air > x(end)) return@forEachIndexed
                p.place(at0, 0)
                free = at0 + p.width + air
            }
        }
    }
}

/** A light that runs once along something as the focus lands on it: its place, or below 0 while there is none. */
@Composable
private fun runsAlong(focused: Boolean): () -> Float {
    val run = remember { Animatable(-1f) }
    LaunchedEffect(focused) {
        if (!focused || OsAccess.still) { run.snapTo(-1f); return@LaunchedEffect }
        run.snapTo(0f)
        run.animateTo(1f, tween(900, delayMillis = 120, easing = LinearEasing))
        run.snapTo(-1f)
    }
    return { run.value }
}

// ---- Tonight: how late it gets ----

/** A stretch of the evening from now to [to], what lies past midnight in its own colour. */
private fun DrawScope.stretch(to: Float, midnight: Float?, y: Float, thick: Float, glint: Float) {
    val end = (size.width * to).coerceAtLeast(thick)
    val warm = Brush.horizontalGradient(listOf(Color.White, BoardWarm), startX = 0f, endX = end)
    val mid = midnight?.let { size.width * it }?.takeIf { it < end }
    drawRoundRect(warm, Offset(0f, y - thick / 2), Size(mid ?: end, thick), CornerRadius(thick / 2))
    if (mid != null) {
        drawRect(BoardWarm, Offset(mid - thick, y - thick / 2), Size(thick, thick))
        drawRoundRect(BoardLate, Offset(mid, y - thick / 2), Size(end - mid, thick), CornerRadius(thick / 2))
        drawRect(BoardLate, Offset(mid, y - thick / 2), Size(minOf(thick, end - mid), thick))
    }
    val c = Offset(end, y)
    val tip = if (mid != null) BoardLate else BoardWarm
    drawCircle(Brush.radialGradient(listOf(tip.copy(alpha = 0.5f), Color.Transparent), c, thick * 3.4f), thick * 3.4f, c)
    drawCircle(Color.White, thick * 0.95f, c)
    if (glint in 0f..1f) {
        val g = Offset(end * glint, y)
        val a = (if (glint < 0.15f) glint / 0.15f else if (glint > 0.85f) (1f - glint) / 0.15f else 1f).coerceIn(0f, 1f)
        // (kept to its own line: it washed over the title above, h14)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.75f * a), Color.Transparent), g, thick * 2.2f), thick * 2.2f, g)
    }
}

@Composable
private fun EveningLine(e: Evening, to: Float, modifier: Modifier, thick: Float = 5f, glint: () -> Float = { -1f }) {
    val hours = remember(e) { e.hours }
    // (what lies past one's own bedtime, or past midnight while there is none, in the late colour)
    val mid = remember(e) { (e.bed ?: e.midnight)?.takeIf { it - e.now < e.span }?.let { e.share(it) } }
    Canvas(modifier) {
        val y = size.height / 2
        val d = density
        drawLine(Color.White.copy(alpha = 0.2f), Offset(0f, y), Offset(size.width, y), 1.6f * d, StrokeCap.Round)
        hours.forEach { (_, x) -> drawLine(Color.White.copy(alpha = 0.34f), Offset(size.width * x, y - 4.5f * d), Offset(size.width * x, y + 4.5f * d), 1.4f * d, StrokeCap.Round) }
        // (midnight is the one hour worth a mark of its own)
        mid?.takeIf { e.bed == null && it in 0.02f..0.98f }?.let { drawLine(BoardLate, Offset(size.width * it, y - 5.5f * d), Offset(size.width * it, y + 5.5f * d), 1.8f * d, StrokeCap.Round) }
        stretch(to, mid, y, thick * d, glint())
        if (e.bed != null) mid?.takeIf { it in 0.05f..0.97f && it > to + 0.03f }?.let { moonAt(Offset(size.width * it, y), 5f * d) }
    }
}

/** A thin moon, where the night begins. */
private fun DrawScope.moonAt(c: Offset, r: Float) {
    fun round(o: Offset, r: Float) = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(o.x - r, o.y - r, o.x + r, o.y + r)) }
    val thin = androidx.compose.ui.graphics.Path().apply { op(round(c, r), round(c + Offset(r * 0.52f, -r * 0.34f), r * 0.88f), androidx.compose.ui.graphics.PathOperation.Difference) }
    drawCircle(Color(0xFF14244E), r * 1.5f, c)
    drawPath(thin, Color(0xFFDCE8FF))
}

@Composable
private fun EveningHours(e: Evening, modifier: Modifier = Modifier) {
    val hours = remember(e) { e.hours }
    Along(listOf(0f) + hours.map { it.second }, modifier.fillMaxWidth()) {
        BoardWords("Now", 13f, alpha = 0.74f)
        hours.forEach { BoardWords(it.first, 13f, alpha = 0.74f) }
    }
}

@Composable
internal fun BoxScope.TonightFace(e: Evening, size: BoardSize, focused: Boolean) {
    val pick = e.picks.firstOrNull()
    val glint = runsAlong(focused)
    val match = e.match
    if (pick == null && match == null) {
        BoardHush(Glyph.Moon, "Nothing begun", if (size == BoardSize.Small) "OK for films" else "What you start watching shows here, and how late it gets", size)
        return
    }
    // (nothing begun or saved: what there is room for, said as that and not as a film called "A film", h16)
    val any = pick != null && pick.entry == null && pick.title in Evening.ANY
    val title = if (any) "Time for ${pick!!.title.replaceFirstChar { it.lowercase() }}" else pick?.title ?: match!!.second
    val at = pick?.let { e.end(it) } ?: match!!.first
    val said = if (pick != null) "ends" else "starts"
    // (without the network it can't begin, so there is no hour it ends: the tile goes dark with the apps that need it, h19)
    val dark by remember { androidx.compose.runtime.derivedStateOf { OffGrid.out > 0.5f } }
    val away = pick != null && !any && dark
    val time = if (away) "When online" else pick?.let { e.endWords(it) } ?: boardClock(match!!.first)
    val lamp = Modifier.graphicsLayer { alpha = if (pick != null && !any) 0.32f + 0.68f * OffGrid.lit(5) else 1f }
    when (size) {
        BoardSize.Small -> Column(Modifier.fillMaxSize().padding(start = Pad, end = Pad, top = 11.dp, bottom = 9.dp)) {
            BoardWords(title, 16f, bold = true)
            BoardWords(if (away) time else if (pick != null) "Start now, $said $time" else "$said $time", 13.5f, Modifier.padding(top = 1.dp), alpha = 0.8f)
            Spacer(Modifier.weight(1f))
            EveningLine(e, e.share(at), lamp.fillMaxWidth().height(12.dp), 4f, glint)
        }
        BoardSize.Wide -> Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 11.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                    BoardWords(title, 18f, Modifier.weight(1f, fill = false), bold = true)
                    pick?.part?.let { BoardWords(it, 13.5f, Modifier.padding(start = 9.dp, bottom = 1.5.dp), alpha = 0.72f) }
                }
                BoardWords(if (away) "" else said, 13.5f, Modifier.padding(start = 12.dp, end = 6.dp, bottom = 1.5.dp), alpha = 0.74f)
                BoardWords(time, 18f, bold = true)
            }
            Spacer(Modifier.weight(1f))
            EveningLine(e, e.share(at), lamp.fillMaxWidth().height(14.dp), 5f, glint)
            Spacer(Modifier.height(2.dp))
            EveningHours(e)
        }
        BoardSize.Large -> Box(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 9.dp)) {
            Column(Modifier.fillMaxSize()) {
                BoardWords(if (away) "When you are online again" else "If you start now", 14f, Modifier.height(20.dp), alpha = 0.78f)
                Column(Modifier.weight(1f).padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val rows = e.picks.take(if (match != null) 2 else 3).sortedBy { it.minutes }
                    rows.forEachIndexed { i, p -> EveningRow(p.title, p.part, "", if (away) "" else e.endWords(p)) { EveningLine(e, e.share(e.end(p)), it.then(lamp), 5f, if (i == 0) glint else ({ -1f })) } }
                    if (match != null) EveningRow(match.second, null, "starts", boardClock(match.first)) { m ->
                        Canvas(m) {
                            val a = this.size.width * e.share(match.first)
                            val b = this.size.width * e.share(match.first + 140 * 60_000L)
                            val y = this.size.height / 2
                            drawLine(Color.White.copy(alpha = 0.2f), Offset(0f, y), Offset(this.size.width, y), 1.6f * density, StrokeCap.Round)
                            e.hours.forEach { (_, x) -> drawLine(Color.White.copy(alpha = 0.34f), Offset(this.size.width * x, y - 4.5f * density), Offset(this.size.width * x, y + 4.5f * density), 1.4f * density, StrokeCap.Round) }
                            drawLine(Color(0xFF8FD0FF), Offset(a, y), Offset(b, y), 5f * density, StrokeCap.Round)
                        }
                    }
                    if (rows.size + (if (match != null) 1 else 0) < 2) BoardWords("What you start next joins the list", 13.5f, Modifier.padding(top = 8.dp), alpha = 0.66f)
                }
                EveningHours(e)
            }
        }
    }
}

@Composable
private fun EveningRow(title: String, part: String?, said: String, time: String, line: @Composable (Modifier) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                BoardWords(title, 15.5f, Modifier.weight(1f, fill = false), bold = true)
                part?.let { BoardWords(it, 13f, Modifier.padding(start = 8.dp, bottom = 1.dp), alpha = 0.72f) }
            }
            if (said.isNotEmpty()) BoardWords(said, 13f, Modifier.padding(start = 12.dp, end = 6.dp, bottom = 1.dp), alpha = 0.72f)
            BoardWords(time, 15.5f, Modifier.padding(start = if (said.isEmpty()) 12.dp else 0.dp), bold = true)
        }
        line(Modifier.fillMaxWidth().height(12.dp))
    }
}

// ---- Countdown: a line on the map, and the train on its way ----

/**
 * The day itself: the train is in, and the platform is hung with lanterns (a full bar said nothing
 * on New Year's Day, round 70). They hang on a cord that dips between its posts; a light runs
 * along them while the tile has the focus.
 */
private fun DrawScope.lanterns(y: Float, glint: Float) {
    val d = density
    val x0 = 6f * d
    val x1 = size.width - 6f * d
    val n = ((x1 - x0) / (19f * d)).toInt().coerceIn(5, 24)
    val bays = (n / 6).coerceAtLeast(1)
    fun cord(f: Float): Float { val u = f * bays % 1f; return y - 4.2f * d + 4f * 2.4f * d * u * (1f - u) }
    val path = Path().apply { moveTo(x0, cord(0f)); for (i in 1..48) { val f = i / 48f; lineTo(x0 + (x1 - x0) * f, if (i == 48) cord(0f) else cord(f)) } }
    drawPath(path, Color.White.copy(alpha = 0.34f), style = Stroke(1f * d))
    for (i in 0 until n) {
        val f = (i + 0.5f) / n
        val at = Offset(x0 + (x1 - x0) * f, cord(f) + 4f * d)
        val tone = LANTERNS[i % LANTERNS.size]
        val near = if (glint in 0f..1f) (1f - kotlin.math.abs(glint - f) * 7f).coerceIn(0f, 1f) else 0f
        drawCircle(Brush.radialGradient(listOf(tone.copy(alpha = 0.42f + 0.4f * near), Color.Transparent), at, (7f + 3f * near) * d), (7f + 3f * near) * d, at)
        drawOval(lerp(tone, Color.White, 0.25f + 0.6f * near), Offset(at.x - 2.5f * d, at.y - 3f * d), Size(5f * d, 6f * d))
    }
}

private val LANTERNS = listOf(BoardWarm, Color(0xFFFF8FA8), Color(0xFFFFE2A8))

/** The way to the day as a line with its stops; the train stands where today is, the last stop is lit. */
private fun DrawScope.wayTo(share: Float, stops: List<Float>, y: Float, glint: Float) {
    val d = density
    val x0 = 5f * d
    val x1 = size.width - 7f * d
    fun x(f: Float) = x0 + (x1 - x0) * f
    val at = x(share.coerceIn(0f, 1f))
    drawLine(Color.White.copy(alpha = 0.24f), Offset(at, y), Offset(x1, y), 2.4f * d, StrokeCap.Round)
    drawLine(Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White), startX = x0, endX = at.coerceAtLeast(x0 + 1f)), Offset(x0, y), Offset(at, y), 2.4f * d, StrokeCap.Round)
    stops.forEach { s ->
        val c = Offset(x(s), y)
        val past = x(s) <= at
        drawCircle(if (past) Color.White else Color(0xFF9FB2D6), 3.1f * d, c)
        drawCircle(Color(0xFF14244E), 1.5f * d, c)
    }
    val last = Offset(x1, y)
    drawCircle(Brush.radialGradient(listOf(BoardWarm.copy(alpha = 0.6f), Color.Transparent), last, 15f * d), 15f * d, last)
    drawCircle(BoardWarm, 5.2f * d, last)
    drawCircle(Color.White, 2.5f * d, last)
    if (share < 1f) {
        val w = 17f * d
        val h = 8.4f * d
        val left = (at - w / 2).coerceIn(0f, x1 - 8f * d - w)
        val beam = left + w
        // (its lamp shines the way it is going)
        drawRect(Brush.horizontalGradient(listOf(BoardWarm.copy(alpha = 0.42f), Color.Transparent), startX = beam, endX = beam + 26f * d), Offset(beam - 2f * d, y - 3.4f * d), Size(28f * d, 6.8f * d))
        drawRoundRect(Color.White, Offset(left, y - h / 2), Size(w, h), CornerRadius(h / 2))
        for (i in 0..2) drawRoundRect(Color(0xFF1B2D5C), Offset(left + (3.4f + i * 3.7f) * d, y - 2.1f * d), Size(2.6f * d, 3f * d), CornerRadius(0.8f * d))
    }
    if (glint in 0f..1f) {
        val g = Offset(at + (x1 - at) * glint, y)
        val a = (if (glint < 0.15f) glint / 0.15f else if (glint > 0.9f) (1f - glint) / 0.1f else 1f).coerceIn(0f, 1f)
        drawCircle(Brush.radialGradient(listOf(BoardWarm.copy(alpha = 0.8f * a), Color.Transparent), g, 9f * d), 9f * d, g)
    }
}

@Composable
internal fun BoxScope.CountdownFace(c: Countdown, from: Long, turn: Int, size: BoardSize, focused: Boolean, picture: Boolean) {
    val (number, unit) = c.count(turn)
    val glint = runsAlong(focused)
    val stops = remember(c.day, from) { c.stops(from) }
    val today = c.days == 0
    when (size) {
        BoardSize.Small -> if (picture) Column(Modifier.align(Alignment.BottomStart).padding(start = Pad, end = Pad, bottom = 7.dp)) {
            BoardWords(number, if (today) 24f else 31f, bold = true, shade = true)
            BoardWords(if (today) c.name else "$unit ${c.name}", 13.5f, alpha = 0.92f, shade = true)
        } else Column(Modifier.fillMaxSize().padding(start = Pad, end = Pad, top = 5.dp, bottom = 8.dp)) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (!today) {
                    BoardWords(number, if (number.length > 3) 28f else 36f, bold = true)
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    // (the day itself is the name, large, and no longer how far away it is)
                    if (today) BoardWords(c.hails, if (c.hails.length > 11) 17f else 22f, bold = true)
                    BoardWords(if (today) c.says else unit, 13f, alpha = 0.76f)
                    if (!today) BoardWords(c.name, 15.5f, bold = true)
                }
            }
            Canvas(Modifier.fillMaxWidth().height(12.dp)) { if (today) lanterns(this.size.height / 2, glint()) else wayTo(c.share, if (stops.size > 7) emptyList() else stops.map { it.second }, this.size.height / 2, glint()) }
        }
        BoardSize.Wide -> if (picture) Column(Modifier.align(Alignment.CenterStart).fillMaxWidth(0.52f).padding(start = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!today) BoardWords(number, if (number.length > 3) 32f else 44f, Modifier.padding(end = 11.dp), bold = true)
                Column {
                    BoardWords(if (today) c.says else unit, 13f, alpha = 0.8f)
                    BoardWords(c.name, 17f, bold = true)
                    BoardWords(c.date, 13f, alpha = 0.76f)
                }
            }
        } else Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 9.dp)) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (!today) {
                    BoardWords(number, if (number.length > 3) 34f else 40f, bold = true)
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    if (today) BoardWords(c.hails, 25f, bold = true)
                    BoardWords(if (today) c.says else unit, 13f, alpha = 0.76f)
                    if (!today) BoardWords(c.name, 18f, bold = true)
                }
                BoardWords(c.date, 13.5f, Modifier.padding(start = 10.dp), alpha = 0.76f)
            }
            Canvas(Modifier.fillMaxWidth().height(13.dp)) { if (today) lanterns(this.size.height / 2, glint()) else wayTo(c.share, stops.map { it.second }, this.size.height / 2, glint()) }
        }
        BoardSize.Large -> if (picture) Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
            if (!today) BoardWords(number, if (number.length > 3) 50f else 72f, Modifier.padding(end = 13.dp), bold = true, shade = true)
            Column(Modifier.weight(1f).padding(bottom = 10.dp)) {
                BoardWords(if (today) c.says else unit, 15f, alpha = 0.9f, shade = true)
                BoardWords(c.name, 23f, bold = true, shade = true)
            }
            BoardWords(c.date, 14.5f, Modifier.padding(start = 10.dp, bottom = 12.dp), alpha = 0.9f, shade = true)
        } else Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 13.dp, bottom = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BoardWords(c.name, 21f, Modifier.weight(1f), bold = true)
                BoardWords(c.date, 14.5f, Modifier.padding(start = 10.dp), alpha = 0.78f)
            }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                BoardWords(number, if (number.length > 3) 56f else 74f, bold = true)
                if (!today) BoardWords(unit.removeSuffix(" to"), 19f, Modifier.padding(start = 12.dp, top = 24.dp), alpha = 0.8f)
            }
            Canvas(Modifier.fillMaxWidth().height(15.dp)) { if (today) lanterns(this.size.height / 2, glint()) else wayTo(c.share, stops.map { it.second }, this.size.height / 2, glint()) }
            // (a name to every stop while they have room, every other one when they are many)
            val named = stops.filter { it.first.isNotEmpty() }.let { all -> if (all.size > 7) all.filterIndexed { i, _ -> i % 2 == 0 } else all }.filter { it.second < 0.86f }
            Along(named.map { 0.012f + it.second * 0.97f } + 1f, Modifier.fillMaxWidth().padding(top = 3.dp), keepLast = true) {
                named.forEach { BoardWords(it.first, 13f, alpha = 0.72f) }
                BoardWords(if (named.isEmpty()) c.date else shortDay(c), 13f, alpha = 0.9f)
            }
        }
    }
}

private fun shortDay(c: Countdown): String = c.date.substringAfter(' ')

// ---- Everyone: what each person here watched last ----

@Composable
internal fun BoxScope.HouseholdFace(seen: List<Seen>, now: Long, size: BoardSize, face: @Composable (HomeProfile, Dp) -> Unit) {
    if (seen.isEmpty()) {
        BoardHush(Glyph.Person, "Nobody has watched yet", if (size == BoardSize.Small) null else "What each of you watches last shows here", size)
        return
    }
    @Composable
    fun one(s: Seen, faceDp: Int, title: Float, line: Float, modifier: Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        face(s.who, faceDp.dp)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            BoardWords(s.title, title, bold = true)
            BoardWords("${s.who.name} \u00B7 ${boardAgo(s.at, now)}", line, alpha = 0.76f)
        }
    }
    when (size) {
        BoardSize.Small -> one(seen.first(), 40, 15.5f, 13f, Modifier.fillMaxSize().padding(horizontal = Pad))
        BoardSize.Wide -> Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            seen.take(2).forEach { one(it, 42, 15.5f, 13f, Modifier.weight(1f)) }
        }
        BoardSize.Large -> Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.SpaceEvenly) {
            seen.take(4).forEach { s ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    face(s.who, if (seen.size > 3) 30.dp else 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            BoardWords(s.title, 16f, Modifier.weight(1f, fill = false), bold = true)
                            s.part?.let { BoardWords(it, 13f, Modifier.padding(start = 8.dp, bottom = 1.dp), alpha = 0.72f) }
                        }
                        if (seen.size <= 3) BoardWords(s.who.name, 13.5f, alpha = 0.74f)
                    }
                    BoardWords(boardAgo(s.at, now), 13.5f, Modifier.padding(start = 12.dp), alpha = 0.74f)
                }
            }
        }
    }
}

// ---- Note: a few words for whoever sits down next ----

@Composable
internal fun BoxScope.NoteFace(note: BoardNote?, ink: Color, now: Long, size: BoardSize, mail: Boolean = false, mine: Boolean = mail, hidden: Boolean = false, focused: Boolean = false, face: @Composable (HomeProfile, Dp) -> Unit) {
    if (note == null) {
        BoardHush(Glyph.Pencil, "Write a note", if (size == BoardSize.Small) "OK, here or on the phone" else "A few words for whoever sits down next, or for one of you", size)
        return
    }
    // (somebody else's: that there is one, never what it says)
    if (hidden) {
        BoardHush(Glyph.Pencil, "A note for ${note.to?.name}", if (note.read > 0L) "Read ${boardAgo(note.read, now)}" else "It waits on ${note.to?.name}\u2019s Home", size)
        return
    }
    Row(Modifier.fillMaxSize().padding(start = Pad, end = 16.dp, top = if (size == BoardSize.Wide) 8.dp else 12.dp, bottom = if (size == BoardSize.Wide) 8.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
        // The writer's own colour down the side, as the edge of a page; a note for you has their face
        if (mail && note.who != null) face(note.who, 46.dp)
        else Box(Modifier.width(3.5.dp).fillMaxHeight().background(Brush.verticalGradient(listOf(ink, ink.copy(alpha = 0.45f))), RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(if (size == BoardSize.Large || mail) 16.dp else 12.dp))
        if (size == BoardSize.Small) Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) { BoardWords(note.words, noteSize(note.words, size), lines = 3) }
        else Column(Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.weight(1f), contentAlignment = if (size == BoardSize.Large) Alignment.TopStart else Alignment.CenterStart) { BoardWords(note.words, noteSize(note.words, size), lines = if (size == BoardSize.Large) 4 else 2) }
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (size == BoardSize.Large) note.who?.let { face(it, 24.dp); Spacer(Modifier.width(9.dp)) }
                BoardWords(note.under(now, mine), if (size == BoardSize.Large) 14f else 13f, Modifier.weight(1f), alpha = 0.74f)
                // (what OK does is said where the hand is; at rest a small light says that it is not read, h19)
                if (mail && focused) BoardWords("OK to answer", 13f, Modifier.padding(start = 10.dp), alpha = 0.86f)
                else if (mail && note.read <= 0L) Box(Modifier.padding(start = 10.dp).size(7.dp).background(BoardWarm, RoundedCornerShape(50)))
            }
        }
    }
}

// ---- City: another city's hour ----

/** An answer on its way: whom to, what it says, and a tick drawn as it goes. */
@Composable
internal fun BoxScope.SaidFace(said: BoardSaid, face: @Composable (HomeProfile, Dp) -> Unit) {
    val tick = remember { Animatable(if (com.lumera.app.os.OsAccess.still) 1f else 0f) }
    LaunchedEffect(Unit) { tick.animateTo(1f, tween(320, delayMillis = 120)) }
    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        face(said.to, 42.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            BoardWords("Sent to ${said.to.name}", 19f, bold = true)
            BoardWords(said.words, 14f, Modifier.padding(top = 2.dp), alpha = 0.78f)
        }
        Canvas(Modifier.size(26.dp)) {
            val a = Offset(size.width * 0.16f, size.height * 0.54f)
            val b = Offset(size.width * 0.42f, size.height * 0.78f)
            val c = Offset(size.width * 0.86f, size.height * 0.26f)
            val k = tick.value
            val one = (k / 0.35f).coerceIn(0f, 1f)
            val two = ((k - 0.35f) / 0.65f).coerceIn(0f, 1f)
            if (one > 0f) drawLine(Color.White, a, a + (b - a) * one, 2.6.dp.toPx(), StrokeCap.Round)
            if (two > 0f) drawLine(Color.White, b, b + (c - b) * two, 2.6.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
internal fun BoxScope.CityFace(c: CityNow, size: BoardSize, who: String? = null, call: String? = null) {
    val gap = listOfNotNull(c.gapWords, c.dayWords).joinToString(", ")
    val under = if (call != null) (if (call.startsWith("every")) "Reminds you $call, your time" else "Reminds you at $call, your time") else if (who != null && size == BoardSize.Wide) c.callWords else gap
    @Composable
    fun said(text: String, size: Float, alpha: Float, bold: Boolean = false) = AnimatedContent(
        text, transitionSpec = { fadeIn(tween(160, delayMillis = 40)) togetherWith fadeOut(tween(90)) using null }, label = "CitySaid"
    ) { BoardWords(it, size, alpha = alpha, bold = bold, shade = true) }
    when (size) {
        BoardSize.Small -> Column(Modifier.align(Alignment.TopStart).padding(start = Pad, top = if (call != null) 6.dp else 8.dp)) {
            said(if (who == null) c.city.title else "$who \u00B7 ${c.city.title}", if (call != null) 13.5f else 14.5f, 0.95f, bold = true)
            BoardWords(c.clock, if (call != null) 24f else 30f, bold = true, shade = true)
            // (when the box will say that it is time to call: a line of its own, clear of the tower, h18)
            if (call != null) Row(verticalAlignment = Alignment.CenterVertically) {
                NeonGlyph(Glyph.Bell, BoardWarm, Modifier.size(12.dp), plain = true)
                BoardWords("$call here", 13f, Modifier.padding(start = 5.dp), bold = true, color = BoardWarm, shade = true)
            }
        }
        BoardSize.Wide -> Column(Modifier.align(Alignment.CenterStart).padding(start = 16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                BoardWords(c.clock, 36f, bold = true, shade = true)
                BoardWords(who ?: c.city.title, 18f, Modifier.padding(start = 11.dp, bottom = 5.dp), bold = true, shade = true)
                if (who != null) BoardWords(c.city.title, 14f, Modifier.padding(start = 8.dp, bottom = 6.5.dp), alpha = 0.86f, shade = true)
            }
            said(under, 13.5f, 0.92f)
        }
        BoardSize.Large -> Column(Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 12.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                BoardWords(who ?: c.city.title, 20f, bold = true, shade = true)
                if (who != null) BoardWords(c.city.title, 15f, Modifier.padding(start = 9.dp, bottom = 1.5.dp), alpha = 0.86f, shade = true)
            }
            BoardWords(c.clock, 58f, bold = true, shade = true)
            said(under, 14.5f, 0.94f)
            BoardWords(if (who != null) c.callWords else c.light, 14.5f, alpha = 0.86f, shade = true)
        }
    }
}

// ---- Sky ----

@Composable
internal fun BoxScope.BoardSkyFace(sky: SkyDay, size: BoardSize) {
    val next = sky.next
    val toRise = !sky.up && (next.look == "dawn" || next.look == "predawn")
    val nextLine = if (toRise) "Sunrise ${OsSky.clock(sky.rise)}" else "${OsSky.name(next.look)} ${OsSky.clock(next.at)}"
    val light = "${sky.daylightMinutes / 60} h ${sky.daylightMinutes % 60} min"
    when (size) {
        BoardSize.Small -> Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            SkyArc(sky, Modifier.width(52.dp).fillMaxHeight())
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                BoardWords(OsSky.name(sky.look), 15.5f, bold = true)
                // (the sun itself: "Night / Before dawn 07:03" read as two names for one thing, h14)
                BoardWords(if (sky.up) "Sunset ${OsSky.clock(sky.set)}" else "Sunrise ${OsSky.clock(sky.rise)}", 13f, alpha = 0.78f)
            }
        }
        BoardSize.Wide -> Row(Modifier.fillMaxSize().padding(start = 16.dp, end = 14.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(178.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                BoardWords(OsSky.name(sky.look), 18f, bold = true)
                BoardWords(nextLine, 13.5f, alpha = 0.8f)
                BoardWords(if (sky.up) "$light of daylight" else "Moon ${(sky.moon * 100).roundToInt()}% lit", 13.5f, alpha = 0.8f)
            }
            SkyArc(sky, Modifier.weight(1f).fillMaxHeight(), marks = true)
        }
        BoardSize.Large -> Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                BoardWords(OsSky.name(sky.look), 20f, Modifier.weight(1f), bold = true)
                BoardWords(nextLine, 14f, Modifier.padding(bottom = 1.dp), alpha = 0.8f)
            }
            SkyArc(sky, Modifier.fillMaxWidth().weight(1f).padding(vertical = 4.dp), marks = true)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BoardFigure("Sunrise", OsSky.clock(sky.rise))
                BoardFigure("Sunset", OsSky.clock(sky.set))
                BoardFigure("Daylight", light)
                BoardFigure("Moon", "${(sky.moon * 100).roundToInt()} %")
            }
        }
    }
}

@Composable
private fun BoardFigure(name: String, value: String) = Column {
    BoardWords(name, 13f, alpha = 0.74f)
    BoardWords(value, 16.5f, bold = true)
}

// ---- Weather ----

@Composable
internal fun BoxScope.BoardWeatherFace(f: Forecast, now: Long, size: BoardSize, since: String? = null) {
    val w = f.now
    val words = HomeWeather.words(w.kind, w.day).let { if (since != null && size != BoardSize.Small) "$it, $since" else since ?: it }
    val hours = remember(f, now) { f.hours.filter { it.at > now } }
    val clock = remember { SimpleHour }
    @Composable
    fun hour(h: WeatherHour, icon: Int) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BoardWords(clock(h.at), 13f, alpha = 0.74f)
        OsWeatherIcon(h.kind, h.day, Modifier.size(icon.dp))
        BoardWords(degrees(h.celsius), 14f, bold = true)
    }
    when (size) {
        BoardSize.Small -> Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OsWeatherIcon(w.kind, w.day, Modifier.size(54.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                BoardWords(degrees(w.celsius), 29f, bold = true)
                BoardWords(words, 13.5f, alpha = 0.8f)
            }
        }
        BoardSize.Wide -> Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            OsWeatherIcon(w.kind, w.day, Modifier.size(56.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.width(96.dp)) {
                BoardWords(degrees(w.celsius), 30f, bold = true)
                BoardWords(words, 13.5f, alpha = 0.8f)
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) { hours.take(5).forEach { hour(it, 27) } }
        }
        BoardSize.Large -> Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 18.dp, top = 9.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OsWeatherIcon(w.kind, w.day, Modifier.size(50.dp))
                Spacer(Modifier.width(10.dp))
                BoardWords(degrees(w.celsius), 32f, bold = true)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    BoardWords(words, 15.5f, bold = true)
                    BoardWords("${w.place} \u00B7 feels like ${degrees(f.feels)} \u00B7 ${f.wind} m/s", 13f, alpha = 0.76f)
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { hours.take(8).forEach { hour(it, 24) } }
            Spacer(Modifier.weight(1f))
            Box(Modifier.padding(bottom = 7.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.16f)))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                f.days.drop(1).take(4).forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BoardWords(DayName(d.at + 12 * 3_600_000L), 13.5f, alpha = 0.78f)
                        OsWeatherIcon(if (d.wet < 20 && (d.kind == WeatherKind.Drizzle || d.kind == WeatherKind.Rain)) WeatherKind.Clouds else d.kind, true, Modifier.padding(horizontal = 3.dp).size(22.dp))
                        BoardWords(degrees(d.high), 14f, bold = true)
                    }
                }
            }
        }
    }
}

private fun degrees(c: Int) = (if (c < 0) "\u2212${-c}" else "$c") + "\u00B0"
private val SimpleHour: (Long) -> String = { java.text.SimpleDateFormat("HH", java.util.Locale.ROOT).format(it) }
private val DayName: (Long) -> String = { java.text.SimpleDateFormat("EEE", java.util.Locale.ENGLISH).format(it) }

// ---- Lights: the rooms' lamps, hanging from the widget's top ----

/** One lamp on its cord, [lit] 0 to 1 in its own [color], its light falling as far as the room goes. */
private fun DrawScope.pendant(x: Float, cord: Float, k: Float, color: Color, lit: Float, floor: Float) {
    val d = density * k
    drawLine(Color.White.copy(alpha = 0.34f), Offset(x, 0f), Offset(x, cord), 1.2f * density)
    val w = 13f * d
    val h = 9f * d
    val foot = cord + h
    if (lit > 0f) {
        val a = 0.18f + 0.5f * lit
        val spread = w + (floor - foot) * 0.62f
        val beam = androidx.compose.ui.graphics.Path().apply { moveTo(x - w * 0.8f, foot); lineTo(x + w * 0.8f, foot); lineTo(x + spread, floor); lineTo(x - spread, floor); close() }
        drawPath(beam, Brush.verticalGradient(listOf(color.copy(alpha = a), Color.Transparent), startY = foot, endY = floor))
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.75f * a), Color.Transparent), Offset(x, foot), 25f * d), 25f * d, Offset(x, foot))
    }
    val shade = androidx.compose.ui.graphics.Path().apply {
        moveTo(x - 2.6f * d, cord)
        lineTo(x + 2.6f * d, cord)
        cubicTo(x + w * 0.75f, cord + h * 0.12f, x + w, cord + h * 0.62f, x + w, foot)
        lineTo(x - w, foot)
        cubicTo(x - w, cord + h * 0.62f, x - w * 0.75f, cord + h * 0.12f, x - 2.6f * d, cord)
        close()
    }
    drawPath(shade, Brush.verticalGradient(listOf(Color(0xFFF2F5FF), Color(0xFF9FB0D2)), startY = cord, endY = foot), alpha = if (lit > 0f) 1f else 0.55f)
    if (lit > 0f) drawOval(androidx.compose.ui.graphics.lerp(color, Color.White, 0.55f), Offset(x - w * 0.86f, foot - 1.5f * d), Size(w * 1.72f, 3f * d))
}

internal fun lampColour(light: HomeLight): Color = light.color?.let { Color(it) } ?: Color(0xFFFFC98A)

@Composable
internal fun BoxScope.LightsFace(lights: List<HomeLight>, size: BoardSize, only: String?) {
    val shown = when (size) {
        BoardSize.Small -> listOf(lights.firstOrNull { it.key == only } ?: lights.firstOrNull { it.on } ?: lights.first())
        else -> lights.take(4)
    }
    @Composable
    fun lamp(l: HomeLight, cord: Float, k: Float, floor: Float, modifier: Modifier) {
        val lit by animateFloatAsState(if (l.on && l.reachable) 0.35f + 0.65f * l.brightness.coerceIn(0f, 1f) else 0f, tween(260), label = "Lamp")
        val color = lampColour(l)
        Canvas(modifier) { pendant(this.size.width / 2, this.size.height * cord, k, color, lit, this.size.height * floor) }
    }
    if (size == BoardSize.Small) {
        val l = shown.first()
        lamp(l, 0.2f, 1.5f, 1f, Modifier.align(Alignment.CenterEnd).width(92.dp).fillMaxHeight())
        Column(Modifier.align(Alignment.CenterStart).padding(start = Pad, end = 74.dp)) {
            BoardWords(l.name, 15.5f, bold = true)
            BoardWords(lampWords(l), 13.5f, alpha = 0.78f)
        }
        return
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
        shown.forEachIndexed { i, l ->
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val cords = if (size == BoardSize.Wide) floatArrayOf(0.10f, 0.2f, 0.06f, 0.16f) else floatArrayOf(0.16f, 0.3f, 0.1f, 0.24f)
                lamp(l, cords[i % 4], if (size == BoardSize.Wide) 1.1f else 1.7f, if (size == BoardSize.Wide) 0.98f else 0.9f, Modifier.fillMaxSize())
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = if (size == BoardSize.Wide) 8.dp else 13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BoardWords(l.name, if (size == BoardSize.Wide) 13.5f else 15f, bold = size == BoardSize.Large, alpha = if (l.on) 1f else 0.72f)
                    if (size == BoardSize.Large) BoardWords(lampWords(l), 13.5f, alpha = 0.76f)
                }
            }
        }
    }
}

// ---- Now playing ----

@Composable
internal fun BoxScope.BoardMusicFace(track: Track, share: Float?, size: BoardSize, playing: Boolean, art: (@Composable (Modifier) -> Unit)?) {
    @Composable
    fun line(modifier: Modifier) {
        val s = share ?: return
        Canvas(modifier.height(4.dp)) {
            drawRoundRect(Color.White.copy(alpha = 0.22f), cornerRadius = CornerRadius(this.size.height / 2))
            drawRoundRect(Color.White.copy(alpha = if (playing) 0.95f else 0.6f), size = Size(this.size.width * s.coerceIn(0f, 1f), this.size.height), cornerRadius = CornerRadius(this.size.height / 2))
        }
    }
    val by = track.artist ?: ""
    when (size) {
        BoardSize.Small -> Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(58.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                if (art != null) art(Modifier.fillMaxSize()) else NeonGlyph(Glyph.Note, Color.White.copy(alpha = 0.8f), Modifier.size(28.dp), plain = true)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                BoardWords(track.title, 15f, bold = true, lines = 2)
                BoardWords(if (playing) by else "Paused", 13f, alpha = 0.76f)
            }
        }
        else -> {
            val large = size == BoardSize.Large
            // (the cover itself fills the widget's left end, on the glass: [BoardMusicArt])
            Column(Modifier.fillMaxSize().padding(start = (if (large) 183 else 84).dp + 18.dp, end = 18.dp, top = if (large) 18.dp else 9.dp, bottom = if (large) 20.dp else 13.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    BoardWords(track.title, if (large) 21f else 17f, bold = true, lines = if (large) 3 else 1)
                    BoardWords(by, if (large) 15f else 13.5f, Modifier.padding(top = if (large) 4.dp else 0.dp), alpha = 0.78f)
                    if (large) track.album?.takeIf { it != track.title }?.let { BoardWords(it, 13.5f, alpha = 0.66f) }
                }
                if (large && !playing) BoardWords("Paused", 13.5f, Modifier.padding(bottom = 6.dp), alpha = 0.78f)
                line(Modifier.fillMaxWidth())
            }
        }
    }
}

// ---- Hockey ----

@Composable
internal fun BoxScope.BoardHockeyFace(n: HockeyNow, coming: List<HockeyGame>, now: Long, size: BoardSize, crest: @Composable (HockeyTeam, Modifier) -> Unit) {
    val g = n.game
    val scored = g.homeScore != null && g.awayScore != null
    val main = if (scored) "${g.homeScore}\u2013${g.awayScore}" else boardClock(g.start)
    val under = when (n.mode) {
        HockeyNow.Mode.Live -> "Live"
        HockeyNow.Mode.Result -> if (g.won(n.team) == true) "${g.side(n.team).short} won" else HomeHockey.dayText(g.start, now)
        HockeyNow.Mode.Next -> HomeHockey.dayText(g.start, now)
    }
    val red = Color(0xFFFF6B78)
    when (size) {
        BoardSize.Small -> Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            crest(g.home, Modifier.size(42.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                BoardWords(main, 21f, bold = true)
                BoardWords(under, 13f, alpha = if (n.mode == HockeyNow.Mode.Live) 1f else 0.78f, color = if (n.mode == HockeyNow.Mode.Live) red else null)
            }
            crest(g.away, Modifier.size(42.dp))
        }
        BoardSize.Wide -> HockeyRow(g, n.team, main, under, n.mode == HockeyNow.Mode.Live, crest, Modifier.fillMaxSize().padding(horizontal = 18.dp))
        BoardSize.Large -> Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 12.dp)) {
            HockeyRow(g, n.team, main, under, n.mode == HockeyNow.Mode.Live, crest, Modifier.fillMaxWidth().height(72.dp))
            BoardWords(listOfNotNull(g.venue, g.round?.let { "Round $it" }).joinToString(" \u00B7 "), 13f, Modifier.align(Alignment.CenterHorizontally), alpha = 0.72f)
            Box(Modifier.padding(vertical = 7.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.16f)))
            coming.filter { it.id != g.id }.take(2).forEach { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    crest(c.other(n.team), Modifier.size(20.dp))
                    BoardWords((if (c.home.code.equals(n.team, true)) "vs " else "at ") + c.other(n.team).short, 14.5f, Modifier.weight(1f).padding(start = 9.dp), bold = true)
                    BoardWords(HomeHockey.whenText(c.start, now), 13.5f, alpha = 0.78f)
                }
            }
        }
    }
}

@Composable
private fun HockeyRow(g: HockeyGame, team: String, main: String, under: String, live: Boolean, crest: @Composable (HockeyTeam, Modifier) -> Unit, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        crest(g.home, Modifier.size(44.dp))
        BoardWords(g.home.short, 16f, Modifier.weight(1f).padding(start = 12.dp), bold = g.home.code == team)
        Column(Modifier.padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BoardWords(main, 26f, bold = true)
            BoardWords(under, 13f, alpha = if (live) 1f else 0.78f, color = if (live) Color(0xFFFF6B78) else null)
        }
        BoardWords(g.away.short, 16f, Modifier.weight(1f).padding(end = 12.dp), bold = g.away.code == team, end = true)
        crest(g.away, Modifier.size(44.dp))
    }
}

// ---- What lies on the glass under the words ----

/** A picture of one's own under words: whole where there are none, dark only where they stand. */
@Composable
internal fun BoxScope.BoardPicture(size: BoardSize, words: Boolean, picture: @Composable (Modifier) -> Unit) {
    if (size == BoardSize.Wide && words) {
        // (the wide one: the picture in its right half, gone into the glass before the words)
        Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.62f)) {
            picture(Modifier.fillMaxSize().fadeLeft())
        }
        return
    }
    picture(Modifier.fillMaxSize())
    if (words) Box(Modifier.fillMaxSize().drawBehind {
        drawRect(Brush.verticalGradient(0.25f to Color.Transparent, 1f to Color(0xD9050A1E)))
        if (size == BoardSize.Small) drawRect(Brush.horizontalGradient(0f to Color(0x80050A1E), 0.7f to Color.Transparent))
    })
}

/** How many prints of [shapes] (width by height), from the first, best fill a frame [frame] wide for its height with the least cut off them. */
internal fun printsIn(shapes: List<Float>, frame: Float): Int =
    (1..minOf(MOST_PRINTS, shapes.size.coerceAtLeast(1))).minByOrNull { n -> kotlin.math.abs(kotlin.math.ln(shapes.take(n).sum().coerceAtLeast(0.1f) / frame)) } ?: 1

internal const val MOST_PRINTS = 6

/**
 * [prints] (what each goes by, and its width by its height) in a row as tall as the widget, each as
 * near its own shape as the row's two ends let it be: a wide widget cut one picture to a strip five
 * times as wide as tall, and the mountains' tops went (round 64). Opened out to the large one the
 * first takes the whole of it and the others leave past its edge: it is all worked out from the
 * size the tile has just now, so it moves as one. [print] draws one, told how large it gets.
 */
@Composable
internal fun PrintRow(prints: List<Pair<String, Float>>, size: BoardSize, full: BoardSize, print: @Composable (Int, Pair<Dp, Dp>) -> Unit) {
    val row = if (size == BoardSize.Small) BoardSize.Small else BoardSize.Wide
    val (rowWide, rowTall) = boardDims(row)
    val n = remember(prints, row) { printsIn(prints.map { it.second }, rowWide / rowTall) }
    val shown = prints.take(n)
    val sum = shown.sumOf { it.second.toDouble() }.toFloat()
    val gap = 3.dp
    val room = rowWide - gap * (n - 1)
    Layout(
        content = {
            shown.forEachIndexed { i, (key, shape) ->
                // (the first is read at the size it opens out to, so it is sharp all the way)
                androidx.compose.runtime.key(key) { Box { print(i, if (i == 0 && full == BoardSize.Large) boardDims(full) else (room * (shape / sum)) to rowTall) } }
            }
        },
        modifier = Modifier.fillMaxSize()
    ) { children, c ->
        val h = c.maxHeight
        val w = c.maxWidth
        val low = rowTall.toPx()
        val high = boardDims(BoardSize.Large).second.toPx()
        val open = if (size == BoardSize.Small) 0f else ((h - low) / (high - low)).coerceIn(0f, 1f)
        val g = gap.roundToPx()
        val between = g * (children.size - 1)
        var x = 0
        val placed = children.mapIndexed { i, m ->
            val own = (w - between) * (shown[i].second / sum)
            // (the last one takes what the rounding left)
            val wide = if (i == 0) (own + (w - own) * open).roundToInt() else if (i == children.lastIndex && open == 0f) w - x else own.roundToInt()
            val at = x
            x += wide + g
            at to m.measure(Constraints.fixed(wide.coerceAtLeast(1), h))
        }
        layout(w, h) { placed.forEach { (at, p) -> if (at < w) p.place(at, 0) } }
    }
}

/** Fades what it is on away to nothing at its left. */
private fun Modifier.fadeLeft(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.55f to Color.Black, startX = 0f, endX = size.width), blendMode = BlendMode.DstIn)
    }
