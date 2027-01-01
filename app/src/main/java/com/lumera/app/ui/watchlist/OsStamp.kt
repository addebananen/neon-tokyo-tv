package com.lumera.app.ui.watchlist

import android.content.Context
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsKeyHint
import com.lumera.app.os.OsSounds
import com.lumera.app.ui.theme.GlassFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: one word the viewer says about what they saw, stamped on its ticket as a cinema
 * stamps one. Kept for the profile on this box, seen again on the ticket and in Your year.
 */
internal object OsStamps {
    /** As many as stand side by side under the ticket. */
    val WORDS = listOf("Beautiful", "Funny", "Tense", "Warm", "Strange", "Sad", "Too long", "Fell asleep")

    private const val PREFS = "os_tickets_word"
    private fun key(profile: Int?, title: String) = "${profile ?: 0}|$title"

    fun of(context: Context, profile: Int?, title: String): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(profile, title), null)

    /** Every title this profile has a word on. */
    fun all(context: Context, profile: Int?): Map<String, String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.mapNotNull { (k, v) -> (v as? String)?.takeIf { k.startsWith("${profile ?: 0}|") }?.let { k.substringAfter('|') to it } }.toMap()

    fun set(context: Context, profile: Int?, title: String, word: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .apply { if (word == null) remove(key(profile, title)) else putString(key(profile, title), word) }.apply()
        Log.i("NeonWatched", if (word == null) "stamp taken off" else "stamped: $word")
    }
}

private val StampInk = Color(0xFFC2256F)
private val StampLight = Color(0xFFFF8FC4)

/** The stamp itself, a little askew: its ink on the white paper ([lit]), a light pink on the ticket at rest. */
@Composable
internal fun OsStamp(word: String, lit: () -> Float, modifier: Modifier = Modifier, show: () -> Float = { 1f }, press: () -> Float = { 0f }) {
    fun ink() = lerp(StampLight, StampInk, lit())
    BasicText(
        word.uppercase(),
        style = TextStyle(fontFamily = GlassFamily, fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp),
        color = ColorProducer { ink() },
        maxLines = 1, softWrap = false,
        modifier = modifier
            .graphicsLayer {
                rotationZ = -7f
                val s = 1f + 0.5f * press()
                scaleX = s; scaleY = s
                alpha = show()
            }
            .drawBehind {
                val c = ink()
                val line = 1.5.dp.toPx()
                drawRoundRect(c, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(5.dp.toPx()), style = Stroke(line))
                val hair = 0.75.dp.toPx()
                val i = 3.dp.toPx()
                drawRoundRect(c.copy(alpha = 0.6f), Offset(i, i), Size(size.width - 2 * i, size.height - 2 * i), CornerRadius(3.dp.toPx()), style = Stroke(hair))
            }
            .padding(horizontal = 9.dp, vertical = 5.dp)
    )
}

/**
 * Choosing the word: the ticket large, each word hanging over it as it is walked past; OK brings it
 * down on the paper. OK on the word already there lifts it off again.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun OsStampPicker(
    title: String,
    now: String?,
    /** The ticket, with the stamp on it drawn by the picker's own hand. */
    ticket: @Composable (stamp: @Composable () -> Unit) -> Unit,
    onSay: (String?) -> Unit,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val scope = rememberCoroutineScope()
        val words = OsStamps.WORDS
        val start = words.indexOf(now).coerceAtLeast(0)
        var at by remember { mutableIntStateOf(start) }
        val requesters = remember { List(words.size) { FocusRequester() } }
        val come = remember { Animatable(if (OsAccess.reduceMotion) 1f else 0f) }
        // (0 on the paper, 1 held over it)
        val held = remember { Animatable(if (now == null) 1f else 0f) }
        var done by remember { mutableStateOf(false) }
        var word by remember { mutableStateOf(now ?: words[start]) }
        // (what is on the paper, for the keys' words: they said "Stamp it" with the stamp down, critic
        // film round 70)
        var on by remember { mutableStateOf(now) }
        LaunchedEffect(Unit) {
            com.lumera.app.os.OsFocus.whenThere(requesters[start])
            come.animateTo(1f, tween(220))
        }
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = come.value }
                .background(Brush.verticalGradient(listOf(Color(0xF2050B1A), Color(0xF20A1732), Color(0xF22A1B45)))),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("One word for it", fontFamily = GlassFamily, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.96f))
                Spacer(Modifier.height(4.dp))
                Text("It stays on your ticket, and in your year", fontFamily = GlassFamily, fontSize = 15.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.7f))
                Spacer(Modifier.height(76.dp))
                Box(
                    Modifier.graphicsLayer {
                        // (the paper gives a little as the stamp lands on it)
                        val s = (1.5f + 0.06f * (1f - come.value)) - (if (done) 0.05f * landing(held.value) else 0f)
                        scaleX = s; scaleY = s
                    }.focusProperties { canFocus = false }
                ) {
                    ticket {
                        // (held a little in over the paper: it hung over the stub's perforation, critic film round 70)
                        OsStamp(word, lit = { 1f }, modifier = Modifier.graphicsLayer { translationX = -26.dp.toPx() * held.value }, show = { 1f - 0.5f * held.value }, press = { held.value })
                    }
                }
                Spacer(Modifier.height(78.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    words.forEachIndexed { i, w ->
                        WordChip(
                            w, on = w == now, modifier = Modifier.focusRequester(requesters[i])
                                .focusProperties {
                                    if (i == 0) left = FocusRequester.Cancel
                                    if (i == words.lastIndex) right = FocusRequester.Cancel
                                    up = FocusRequester.Cancel; down = FocusRequester.Cancel
                                },
                            onFocus = {
                                if (done) return@WordChip
                                at = i
                                word = w
                                scope.launch { if (w == now) held.animateTo(0f, tween(140)) else held.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 500f)) }
                            }
                        ) {
                            if (done) return@WordChip
                            done = true
                            if (w == now) {
                                OsSounds.play(OsSounds.Kind.Off, claim = true)
                                onSay(null)
                                on = null
                                scope.launch { held.animateTo(1f, tween(160)); onClose() }
                            } else {
                                word = w
                                on = w
                                onSay(w)
                                scope.launch {
                                    if (!OsAccess.reduceMotion) held.animateTo(0f, tween(110, easing = FastOutLinearInEasing)) else held.snapTo(0f)
                                    OsSounds.play(OsSounds.Kind.On, claim = true)
                                    delay(620)
                                    onClose()
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 22.dp)) {
                OsKeyHint("OK", if (words[at] == on) "Take it off" else "Stamp it", wordColor = Color.White.copy(alpha = 0.62f), small = true)
                Spacer(Modifier.width(18.dp))
                OsKeyHint("Back", if (on != null) "Done" else "Close", wordColor = Color.White.copy(alpha = 0.62f), small = true)
            }
        }
        LaunchedEffect(title) { Log.i("NeonWatched", "a word for it: $title") }
    }
}

/** How far the paper gives: most just as the stamp is down, nothing while it is held. */
private fun landing(held: Float): Float = (1f - held * 5f).coerceIn(0f, 1f)

@Composable
private fun WordChip(word: String, on: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "stampWord")
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(lerp(Color.White.copy(alpha = if (on) 0.3f else 0.1f), Color(0xFFF4FBFF), lit))
            .onFocusChanged { if (it.isFocused != focused) { focused = it.isFocused; if (focused) onFocus() } }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(word, fontFamily = GlassFamily, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, color = lerp(Color.White.copy(alpha = 0.9f), Color(0xFF0A1530), lit))
    }
}
