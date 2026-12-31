package com.lumera.app.youtube.ui

import androidx.compose.animation.AnimatedVisibility
import com.lumera.app.os.osEn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay

/** The bouncy spring the home screen uses: a little overshoot, settles fast. */
internal val bounce = spring<Float>(dampingRatio = 0.58f, stiffness = 420f)

/** What to do with a song picked while music is already playing. */
enum class QueueChoice { Next, Last, Now }

/**
 * Picking a song while music plays never cuts the music off by itself: a small card rises from
 * the bottom with what to do with it. "Spela nu" is first and focused (OK twice plays it), then
 * the two places in the queue.
 */
@Composable
fun AddToQueueSheet(video: YtVideo?, queued: Int, onChoice: (QueueChoice) -> Unit, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(video != null, enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss))
        }
        AnimatedVisibility(
            video != null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(dampingRatio = 0.7f, stiffness = 380f)) { it } + fadeIn(tween(120)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160))
        ) {
            // Keeps the last song on screen while the card slides away
            var shown by remember { mutableStateOf(video) }
            if (video != null) shown = video
            val v = shown ?: return@AnimatedVisibility
            val first = remember { FocusRequester() }
            LaunchedEffect(v.key) { delay(60); runCatching { first.requestFocus() } }
            Column(
                Modifier
                    .padding(bottom = 48.dp)
                    .width(720.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Yt.Panel)
                    .border(1.dp, Yt.Line, RoundedCornerShape(28.dp))
                    .padding(24.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // (the song's cover looked up when it isn't known yet: function critic round 22)
                    val sheetCover by androidx.compose.runtime.produceState(com.lumera.app.youtube.CoverArt.known(v), v.id) {
                        if (value == null && com.lumera.app.os.NeonOs.active) value = com.lumera.app.youtube.CoverArt.find(v)
                        // (its record's cover, as Now Playing and the queue show it: looks critic round 42)
                        if (value == null && com.lumera.app.os.NeonOs.active) value = com.lumera.app.youtube.YtMusicApi.recordCover(v)
                    }
                    AsyncImage(sheetCover ?: v.thumb ?: "https://i.ytimg.com/vi/${v.id}/mqdefault.jpg", null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(osEn("SPELA ELLER KÖA", "PLAY OR QUEUE"), style = YtType.eyebrow(10.sp))
                        CutText(v.title, style = Yt.body(20.sp, Yt.Text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(v.channel, style = Yt.body(14.sp, Yt.Muted), maxLines = 1)
                    }
                }
                Spacer(Modifier.height(20.dp))
                // Focus stays inside the card until a choice is made or Back closes it
                val stay = Modifier.focusProperties { up = FocusRequester.Cancel; down = FocusRequester.Cancel }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChoiceButton(Icons.Rounded.PlayArrow, osEn("Spela nu", "Play now"),
                        // (a video's card says what it is: run 352's m-80 said "switches song" over a video)
                        if (v.kind == YtVideo.Kind.Music) osEn("byter låt", "switches song") else osEn("byter video", "switches video"),
                        Modifier.weight(1f).focusRequester(first).then(stay).focusProperties { left = FocusRequester.Cancel }) { onChoice(QueueChoice.Now) }
                    ChoiceButton(Icons.AutoMirrored.Rounded.QueueMusic, osEn("Spela härnäst", "Play next"), osEn("direkt efter", "right after"), Modifier.weight(1f).then(stay)) { onChoice(QueueChoice.Next) }
                    ChoiceButton(Icons.AutoMirrored.Rounded.PlaylistAdd, osEn("Lägg i kön", "Add to queue"), if (queued > 0) osEn("som nr ${queued + 1}", "as #${queued + 1}") else osEn("sist", "last"),
                        Modifier.weight(1f).then(stay).focusProperties { right = FocusRequester.Cancel }) { onChoice(QueueChoice.Last) }
                }
            }
        }
    }
}

@Composable
private fun ChoiceButton(icon: ImageVector, label: String, hint: String, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, bounce, label = "choice")
    Column(
        modifier
            .graphicsLayer { val s = 1f + 0.06f * f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(18.dp))
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.07f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = if (focused) Yt.Night else Yt.Text, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = Yt.body(16.sp, if (focused) Yt.Night else Yt.Text, FontWeight.SemiBold), maxLines = 1)
        Text(hint, style = Yt.body(12.sp, if (focused) Yt.Night.copy(alpha = 0.6f) else Yt.Muted), maxLines = 1)
    }
}

/** Whether [text] says that something didn't go through. */
internal fun toastRefuses(text: String): Boolean = REFUSALS.containsMatchIn(text)
private val REFUSALS = Regex("try again|didn['\u2019]t|can['\u2019]t|couldn['\u2019]t|wasn['\u2019]t found|isn['\u2019]t answering|lost\\b|signed out|Not renamed|No network|^nothing\\b|^sign in\\b", RegexOption.IGNORE_CASE)

/** Whether [text] tells of what plays next: the queue's own mark beside it, never over words of anything else (looks critic round 66, m-82). */
internal fun toastOfQueue(text: String): Boolean = QUEUED.containsMatchIn(text)
private val QUEUED = Regex("\\bqueue|plays? (?:next|after|now)|\\bradio\\b|\\bparty\\b|\\bmix\\b|\\bsongs?\\b", RegexOption.IGNORE_CASE)
private val CAPTIONS = Regex("subtitle|caption", RegexOption.IGNORE_CASE)

/** How long [text] stands: two and a half seconds and a twentieth for each letter, six at most; what didn't go through never under four. */
internal fun toastMs(text: String): Long = (2_500L + 50L * (text.length - 20).coerceAtLeast(0)).coerceAtMost(6_000L).coerceAtLeast(if (toastRefuses(text)) 4_000L else 0L)

/** A pill that pops in at the top when a song lands in the queue, then floats away. */
/** Neon Tokyo OS: a word in passing stands at the top: what is read out there steps back meanwhile. */
internal val toastUp = mutableStateOf(false)

@Composable
fun QueueToast(message: Pair<String, Long>?, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf<String?>(null) }
    val os = com.lumera.app.os.NeonOs.active
    LaunchedEffect(message?.second) {
        val m = message ?: return@LaunchedEffect
        shown = m.first
        if (os && toastRefuses(m.first)) android.util.Log.i("NeonYouTube", "said: ${m.first}")
        if (os) toastUp.value = true
        delay(if (os) toastMs(m.first) else 2200L)
        shown = null
        toastUp.value = false
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { toastUp.value = false } }
    AnimatedVisibility(
        shown != null,
        modifier = modifier,
        // (Neon Tokyo OS: calm: up 8 dp and there, no bounce; looks critic round 72)
        enter = if (os) androidx.compose.animation.slideInVertically(tween(180)) { it / 5 } + fadeIn(tween(140)) else scaleIn(spring(dampingRatio = 0.5f, stiffness = 500f), initialScale = 0.6f) + fadeIn(tween(120)),
        exit = if (os) fadeOut(tween(160)) else scaleOut(tween(180), targetScale = 0.9f) + fadeOut(tween(180))
    ) {
        var last by remember { mutableStateOf("") }
        shown?.let { last = it }
        Row(
            Modifier
                .then(if (os) Modifier.widthIn(max = 480.dp) else Modifier)
                .clip(RoundedCornerShape(24.dp))
                // (Neon Tokyo OS: white is the focus's alone: a word in passing on the panels' own night)
                .background(if (os) Yt.Panel.copy(alpha = 0.97f) else Color(0xF0FFFFFF))
                .then(if (os) Modifier.border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp)) else Modifier)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // (Neon Tokyo OS: what didn't go through carries its own mark, and long words a second
            // line and the time to read them: critics, round 47)
            val refused = os && toastRefuses(last)
            Icon(if (refused) Icons.Rounded.ErrorOutline else if (!os || toastOfQueue(last)) Icons.AutoMirrored.Rounded.QueueMusic else if (CAPTIONS.containsMatchIn(last)) Icons.Rounded.ClosedCaption else Icons.Rounded.Check, null, tint = if (os) LitRed else if (refused) Yt.Red else Yt.Night, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(last, style = Yt.body(15.sp, if (os) Yt.Text else Yt.Night, FontWeight.SemiBold), maxLines = if (os) 2 else 1, overflow = if (os) androidx.compose.ui.text.style.TextOverflow.Ellipsis else androidx.compose.ui.text.style.TextOverflow.Clip)
        }
    }
}

/**
 * The number of songs you queued, as a small badge that jumps every time it changes, so adding a
 * song from anywhere is felt without looking.
 */
@Composable
fun QueueBadge(count: Int, modifier: Modifier = Modifier) {
    val pop = remember { Animatable(1f) }
    var last by remember { mutableStateOf(count) }
    LaunchedEffect(count) {
        if (count > last) { pop.snapTo(1.35f); pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium)) }
        last = count
    }
    AnimatedVisibility(count > 0, modifier = modifier, enter = scaleIn(bounce) + fadeIn(), exit = scaleOut() + fadeOut()) {
        Row(
            Modifier
                .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                .clip(RoundedCornerShape(12.dp))
                // (Neon Tokyo OS: a quiet glass chip with YouTube's red only in its mark: a solid red
                // pill read as an alert, looks critic round 6)
                .then(if (com.lumera.app.os.NeonOs.active) Modifier
                    .background(Color.White.copy(alpha = 0.09f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                    else Modifier.background(Yt.Red))
                .padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val os = com.lumera.app.os.NeonOs.active
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = if (os) Yt.Red else Color.White, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text("$count", style = Yt.body(12.sp, if (os) Yt.Text else Color.White, if (os) FontWeight.SemiBold else FontWeight.Bold))
        }
    }
}

/** For the rows of the music queue: springs in from the side, staggered. */
@Composable
fun rememberQueueEntrance(index: Int, /** Neon Tokyo OS: this row comes with the pane, or is new in it; one merely scrolled to stands there at once */ enters: Boolean = true): Animatable<Float, *> {
    val a = remember { Animatable(if (enters) 0f else 1f) }
    LaunchedEffect(Unit) { if (enters) { delay((index.coerceAtMost(8) * 30).toLong()); a.animateTo(1f, bounce) } }
    return a
}
