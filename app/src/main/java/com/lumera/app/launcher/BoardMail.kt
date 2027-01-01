package com.lumera.app.launcher

import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSounds

/*
 * A note written to whoever is on Home, read and answered in one press: the answer stands on the
 * other one's Home the next time they sit down, over what it answers.
 */

/** What can be said back at once; the first only says that it has been read, the last is written. */
internal enum class NoteAnswer(val words: String) {
    Read("Got it"), Coming("On my way"), Love("Love that"), Fine("Sounds good"), Write("Write back");

    /** What a press on it does, said under the line. */
    fun says(to: String): String = when (this) {
        Read -> "$to sees that you have read it"
        Write -> "In your own words"
        else -> "Waits on $to\u2019s Home"
    }
}

/**
 * [note] with its answers. [onAnswer] gets the one chosen (never [NoteAnswer.Write], which opens the
 * keys: [write]); an answer lifts off to the one it is for before the page goes.
 */
@Composable
internal fun MailPage(note: BoardNote, now: Long, face: @Composable (HomeProfile, Dp) -> Unit, onAnswer: (NoteAnswer) -> Unit, onWrite: () -> Unit, onClose: () -> Unit) {
    val from = note.who
    // (one whose writer is no longer on the box can only be read)
    val answers = remember(from) { if (from == null) listOf(NoteAnswer.Read) else NoteAnswer.entries }
    var at by remember { mutableIntStateOf(0) }
    var sent by remember { mutableStateOf<NoteAnswer?>(null) }
    val armed = remember { booleanArrayOf(false) }
    val gone = remember { Animatable(0f) }
    LaunchedEffect(Unit) { Log.i("HomeBoard", "mail from ${from?.name}, ${answers.size} answers") }
    LaunchedEffect(sent) {
        val s = sent ?: return@LaunchedEffect
        gone.animateTo(1f, tween(if (OsAccess.still) 120 else 240, delayMillis = 170))
        onAnswer(s)
    }
    BoardPage("A note for you", onClose, onKey = { e, down ->
        val code = e.keyCode
        when {
            sent != null -> true
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (down) {
                    val to = at + if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                    if (to in answers.indices) { at = to; OsSounds.play(OsSounds.Kind.Move) } else OsSounds.play(OsSounds.Kind.Edge)
                }
                true
            }
            code in GalleryOk -> {
                if (down && e.repeatCount == 0) armed[0] = true
                else if (!down && armed[0]) {
                    armed[0] = false
                    OsSounds.play(OsSounds.Kind.Select)
                    if (answers[at] == NoteAnswer.Write) onWrite() else sent = answers[at]
                }
                true
            }
            else -> false
        }
    }) { MailView(note, now, answers, at, { gone.value }, face, sent = sent != null) }
}

@Composable
internal fun BoxScope.MailView(note: BoardNote, now: Long, answers: List<NoteAnswer>, at: Int, gone: () -> Float, face: @Composable (HomeProfile, Dp) -> Unit, sent: Boolean = false) {
    BoardTitle("A note for you")
    // (the press is answered where it was made: its pill takes a tick and the others go, before the note flies off, h17)
    val told by animateFloatAsState(if (sent) 1f else 0f, tween(90), label = "Told")
    val shape = RoundedCornerShape(22.dp)
    val ink = note.who?.let { faceLight(it) } ?: Color(0xFF8FD0FF)
    Row(
        Modifier.align(Alignment.TopCenter).padding(top = 84.dp).width(672.dp).height(214.dp)
            .graphicsLayer { alpha = 1f - gone(); translationY = -46.dp.toPx() * gone(); scaleX = 1f - 0.06f * gone(); scaleY = scaleX }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xC24A6AA6), Color(0xC22A4378))))
            .background(Brush.horizontalGradient(0f to ink.copy(alpha = 0.2f), 0.5f to Color.Transparent))
            .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
            .padding(horizontal = 34.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        note.who?.let { face(it, 88.dp); Spacer(Modifier.width(30.dp)) }
        Column(Modifier.weight(1f)) {
            note.re?.let { BoardWords("You wrote: $it", 14.5f, Modifier.padding(bottom = 7.dp), alpha = 0.72f) }
            BoardWords(note.words, if (note.words.length <= 24) 38f else if (note.words.length <= 60) 29f else 24f, bold = true, lines = 4)
            BoardWords(note.copy(re = null).under(now, mine = true), 14.5f, Modifier.padding(top = 9.dp), alpha = 0.78f)
        }
    }
    Row(Modifier.align(Alignment.TopCenter).padding(top = 334.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        answers.forEachIndexed { i, a ->
            key(a) {
                val on by animateFloatAsState(if (i == at) 1f else 0f, tween(120), label = "Answer")
                Box(
                    Modifier.graphicsLayer { alpha = (if (i == at) 1f else 1f - 0.8f * told) * (1f - gone()) }.height(54.dp).clip(RoundedCornerShape(27.dp)).background(Color.White.copy(alpha = 0.1f + 0.84f * on)).padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (i == at && told > 0f) Canvas(Modifier.size(20.dp)) {
                        val p = androidx.compose.ui.graphics.Path().apply { moveTo(size.width * 0.14f, size.height * 0.54f); lineTo(size.width * 0.4f, size.height * 0.78f); lineTo(size.width * 0.88f, size.height * 0.24f) }
                        drawPath(p, Color(0xFF0A1530), alpha = told, style = androidx.compose.ui.graphics.drawscope.Stroke(2.6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                    }
                    BoardWords(a.words, 18f, if (i == at) Modifier.graphicsLayer { alpha = 1f - told } else Modifier, color = lerp(Color.White, Color(0xFF0A1530), on), bold = true) }
            }
        }
    }
    BoardWords(answers[at].says(note.who?.name ?: "Whoever wrote it"), 16f, Modifier.align(Alignment.TopCenter).padding(top = 408.dp), alpha = 0.82f)
    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
        if (answers.size > 1) SheetHint("\u25C0 \u25B6", "Choose")
        SheetHint("OK", if (answers[at] == NoteAnswer.Write) "Write" else "Send")
        SheetHint("Back", "Leave it for later")
    }
}
