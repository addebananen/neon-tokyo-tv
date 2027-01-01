package com.lumera.app.dojo

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.jam.BassMark
import com.lumera.app.launcher.LocalHomeLook
import com.lumera.app.launcher.NeonTile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Home's Today row: the day's practice (only for those who add it). The three lessons of the day
 * as three arcs round the bass, the days in a row, and the lesson that comes next: OK plays it at
 * once, two presses from anywhere to the first note.
 */
@Composable
internal fun DojoTodayCard(modifier: Modifier) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    LaunchedEffect(Unit) {
        while (true) {
            // (the file read off the main thread the first time; again now and then, for a new day)
            withContext(Dispatchers.IO) { DojoProgress.warm(context); OtherPlayer.load(context) }
            DojoProgress.init(context)
            delay(10 * 60_000L)
        }
    }
    val go = if (DojoProgress.ready) DojoProgress.continueAt() else null
    val color = go?.first?.color ?: Cyan
    val today = DojoProgress.today
    val goal = DojoProgress.DAILY_GOAL
    NeonTile(
        width = 252.dp, height = 84.dp, shape = RoundedCornerShape(look.corner), color = color,
        onClick = { open(context, go) },
        onFocus = {},
        modifier = modifier,
    ) { _ ->
        // (the last note played on it, dying away along its foot as the Dojo is left)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { com.lumera.app.jam.EchoLine(color, Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(18.dp)) }
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val done by animateFloatAsState(today.coerceAtMost(goal).toFloat(), tween(700), label = "DojoDay")
            Box(
                Modifier.size(58.dp).drawBehind {
                    drawCircle(color.copy(alpha = 0.14f))
                    val w = 3.5f * density
                    val at = Offset(w / 2f, w / 2f)
                    val s = Size(size.width - w, size.height - w)
                    val each = 360f / goal
                    val gap = 16f
                    for (i in 0 until goal) {
                        val from = -90f + i * each + gap / 2f
                        drawArc(look.text.copy(alpha = 0.35f), from, each - gap, false, at, s, style = Stroke(w, cap = StrokeCap.Round))
                        val k = (done - i).coerceIn(0f, 1f)
                        if (k > 0f) drawArc(if (today >= goal) Mint else color, from, (each - gap) * k, false, at, s, style = Stroke(w, cap = StrokeCap.Round))
                    }
                },
                contentAlignment = Alignment.Center
            ) {
                // (the skill that waits, in its own colour: the live bass's card beside it has the bass, round 17)
                if (go != null) Box(Modifier.size(40.dp).drawBehind { skillMark(go.first.id, color) }) else BassMark(color, Modifier.size(38.dp))
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Line(
                    "Bass Dojo" + when {
                        DojoProgress.streak > 0 -> " · ${DojoProgress.streak} ${if (DojoProgress.streak == 1) "day" else "days"} in a row"
                        else -> ""
                    }, 11.sp, bold = true
                )
                // (the lesson's own name large: what one press starts)
                Line(go?.let { (s, i) -> s.levels[i].name } ?: "Practice", 19.sp)
                Line(
                    when {
                        go == null -> "OK to open"
                        // (the reason to come back that is nobody else's: themself, from yesterday)
                        OtherPlayer.waits() -> OtherPlayer.take?.let { "${OtherPlayer.who(it)} is waiting too" } ?: ""
                        today >= goal -> "Today’s goal done · one more?"
                        else -> "${go.first.name} · level ${go.second + 1}"
                    }, 11.sp, alpha = 0.72f
                )
            }
        }
    }
}

private fun open(context: Context, go: Pair<Skill, Int>?) {
    val i = Intent(context, DojoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (go != null) i.putExtra("open", "lesson").putExtra("skill", go.first.id).putExtra("level", go.second)
    context.startActivity(i)
}

@Composable
private fun Line(text: String, size: TextUnit, color: Color? = null, alpha: Float = 1f, bold: Boolean = false) {
    val look = LocalHomeLook.current
    BasicText(
        text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            fontFamily = look.font,
            fontWeight = if (bold) FontWeight.SemiBold else look.weight,
            fontSize = size,
            color = (color ?: look.text).copy(alpha = alpha),
            shadow = look.shade?.let { Shadow(it, blurRadius = 8f) }
        )
    )
}
