package com.lumera.app.jam

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Whose it is: the name of the one at the TV, or "Your" where there is none to say. */
@Composable
internal fun ownerOf(guitar: Boolean): String {
    val c = LocalContext.current
    val name = remember { runCatching { com.lumera.app.launcher.HomeProfiles.get(c).active().name.trim() }.getOrDefault("") }
    val what = if (guitar) "guitar" else "bass"
    return if (name.isEmpty() || name.length > 14) "Your $what" else "$name’s $what"
}

/**
 * On the panel's front page, in the line under the modes, while the instrument is in focus: it, small,
 * what it is, and that OK opens it. (Grey words alone said so before.) As high as the line it stands
 * in, the drawing a little past it.
 */
@Composable
internal fun AxeLine(guitar: Boolean) {
    val a = MyAxe.of(guitar)
    val lead = accentOf(guitar)
    Row(Modifier.fillMaxWidth().height(17.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        LiveAxe(guitar, Modifier.wrapContentHeight(unbounded = true).width(98.dp).aspectRatio(AxePlan.WIDE / AxePlan.HIGH), glow = 0.7f)
        Spacer(Modifier.width(9.dp))
        PanelWords(a.finish.label, 12.5.sp, Color.White)
        PanelWords(" · ${a.strings} strings", 12.5.sp, Color.White.copy(alpha = 0.72f))
        Spacer(Modifier.weight(1f))
        PanelWords(if (MyAxe.own(guitar)) "OK changes it" else "OK makes it yours", 12.sp, Color.White.copy(alpha = 0.85f))
        Spacer(Modifier.width(7.dp))
        Box(Modifier.width(6.dp).height(10.dp).drawBehind {
            val w = 1.8.dp.toPx()
            drawLine(lead, Offset(0f, 0f), Offset(size.width, size.height / 2f), w, StrokeCap.Round)
            drawLine(lead, Offset(size.width, size.height / 2f), Offset(0f, size.height), w, StrokeCap.Round)
        })
    }
}

/** The panel's page for the instrument itself: it large, and under it what can be changed. */
@Composable
internal fun AxePage(editor: AxeEditor, width: Dp, height: Dp?) {
    val guitar = Jam.guitar
    Column(Modifier.width(width).then(if (height != null) Modifier.height(height) else Modifier)) {
        val a = MyAxe.of(guitar)
        PageHead(ownerOf(guitar), "${a.finish.label} · ${a.board.label.lowercase()} neck · ${a.strings} strings")
        Spacer(Modifier.height(4.dp))
        // (its own light round it, so it runs a little past the page's words at both ends)
        LiveAxe(guitar, Modifier.fillMaxWidth().aspectRatio(AxePlan.WIDE / AxePlan.HIGH), editor.moved, glow = 0.8f)
        Spacer(Modifier.height(10.dp))
        // (three rows or four: they share the room, the sheet keeps its size)
        AxeRows(editor, guitar, big = false, modifier = if (height != null) Modifier.weight(1f).padding(bottom = 10.dp) else Modifier)
        PanelWords(if (guitar) "Left and right try one on · the whole mode takes its colour" else "Left and right try one on · Bass Dojo takes its colour too", 11.sp, Color.White.copy(alpha = 0.6f), Modifier.padding(start = 4.dp))
    }
}

/**
 * What can be changed, a row each: the colours as they look, the rest in words. The focus is the
 * white plate on the one the instrument wears, in the row the remote is on; left and right move
 * it, and the instrument changes under it in the same frame.
 */
@Composable
internal fun AxeRows(editor: AxeEditor, guitar: Boolean, big: Boolean, modifier: Modifier = Modifier) {
    val glow = accentOf(guitar)
    Column(modifier, verticalArrangement = if (big) Arrangement.spacedBy(9.dp) else Arrangement.SpaceEvenly) {
        for (row in editor.rows(guitar)) {
            val here = editor.row == row
            val lit by animateFloatAsState(if (here) 1f else 0f, spring(dampingRatio = 1f, stiffness = 900f), label = "AxeRow")
            val (all, now) = editor.choices(row, guitar)
            Row(Modifier.fillMaxWidth().height(if (big) 38.dp else 31.dp), verticalAlignment = Alignment.CenterVertically) {
                PanelWords(row.label, if (big) 15.sp else 12.sp, Color.White.copy(alpha = 0.62f + 0.38f * lit), Modifier.width(if (big) 92.dp else 54.dp))
                if (row == AxeRow.Finish) {
                    AxeFinish.values().forEachIndexed { i, f ->
                        val on = chosen(i == now)
                        Box(
                            Modifier.width(if (big) 44.dp else 22.5.dp).height(if (big) 38.dp else 28.dp).drawBehind {
                                val r = (if (big) 13f else 8f).dp.toPx() * (1f + 0.12f * on * lit)
                                if (on > 0.01f) {
                                    // (the plate round the one worn: white where the focus is, its own light elsewhere)
                                    drawCircle(lerp(f.glow, Color.White, lit).copy(alpha = on), r + (if (big) 4.5f else 2.8f).dp.toPx(), style = Stroke((if (big) 2.6f else 1.8f).dp.toPx()))
                                }
                                swatch(f, r)
                            }
                        )
                    }
                    if (big) {
                        Spacer(Modifier.width(14.dp))
                        PanelWords(all[now], 15.sp, Color.White.copy(alpha = 0.7f + 0.3f * lit))
                    }
                } else all.forEachIndexed { i, label ->
                    val on = chosen(i == now)
                    val plate = on * lit
                    Box(
                        Modifier.height(if (big) 34.dp else 26.dp).graphicsLayer { val s = 1f + 0.05f * plate; scaleX = s; scaleY = s }.drawBehind {
                            val r = CornerRadius(size.height / 2f)
                            // (on the Dojo's floor a dark bed first: its lines ran through the words)
                            if (big) drawRoundRect(Color(0xFF050B18).copy(alpha = 0.6f), cornerRadius = r)
                            drawRoundRect(Color.White.copy(alpha = 0.09f * (1f - on)), cornerRadius = r)
                            if (on > 0.01f) {
                                drawRoundRect(lerp(glow.copy(alpha = 0.22f), Color.White, lit).let { it.copy(alpha = it.alpha * on) }, cornerRadius = r)
                                drawRoundRect(glow.copy(alpha = 0.8f * on * (1f - lit)), cornerRadius = r, style = Stroke(1.5.dp.toPx()))
                            }
                        }.padding(horizontal = if (big) 18.dp else 11.dp),
                        contentAlignment = Alignment.Center
                    ) { PanelWords(label, if (big) 14.sp else 11.5.sp, if (plate > 0.5f) Ink else Color.White.copy(alpha = if (i == now) 1f else 0.75f), shade = plate < 0.5f) }
                    Spacer(Modifier.width(if (big) 10.dp else 6.dp))
                }
            }
        }
    }
}

/**
 * Whether it is the one worn, 1 or 0: there in the very frame of the press, as the instrument over it
 * changes; only the one it left fades. (Sprung both ways, the ring came after the bass had changed.)
 */
@Composable
private fun chosen(on: Boolean): Float {
    val left by animateFloatAsState(if (on) 1f else 0f, if (on) snap() else tween(140), label = "AxeChosen")
    return if (on) 1f else left
}

/** A finish as a drop of it: lit from above, a burst dark at its edge, a neon one a lit ring. */
private fun DrawScope.swatch(f: AxeFinish, r: Float) {
    val c = center
    if (f.kind == AxeFinish.Kind.Burst) drawCircle(Brush.radialGradient(0f to f.top, 0.5f to f.body, 0.85f to Color(0xFF8E2A0E), 1f to f.edge, center = c, radius = r), r, c)
    else drawCircle(Brush.linearGradient(listOf(f.top, f.body, lerp(f.body, f.edge, 0.5f)), Offset(c.x, c.y - r), Offset(c.x, c.y + r)), r, c)
    when (f.kind) {
        AxeFinish.Kind.Neon -> drawCircle(f.glow, r - 1.dp.toPx(), c, style = Stroke(2.dp.toPx()))
        AxeFinish.Kind.Sparkle -> for ((x, y) in listOf(-0.4f to -0.3f, 0.35f to -0.5f, 0.1f to 0.1f, -0.3f to 0.45f, 0.55f to 0.3f)) drawCircle(Color.White.copy(alpha = 0.85f), r * 0.09f, Offset(c.x + x * r, c.y + y * r))
        AxeFinish.Kind.Wood -> for (y in floatArrayOf(-0.35f, 0.1f, 0.5f)) drawLine(f.edge.copy(alpha = 0.45f), Offset(c.x - r * 0.75f, c.y + y * r), Offset(c.x + r * 0.75f, c.y + (y + 0.12f) * r), r * 0.09f)
        else -> {}
    }
    if (f.kind != AxeFinish.Kind.Neon) drawCircle(Color.White.copy(alpha = 0.28f), r - 0.5.dp.toPx(), c, style = Stroke(1.dp.toPx()))
}
