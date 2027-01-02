package com.lumera.app.ui.details

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.data.Online
import com.lumera.app.ui.theme.Glass
import com.lumera.app.ui.components.OsHeroLogoFit
import com.lumera.app.ui.theme.themed
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import com.lumera.app.livetv.LiveRecordings
import com.lumera.app.os.osArrive
import com.lumera.app.ui.motion.osNeonRim
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** Plays a recording kept on the box (its file's address) on the whole screen; null where none are kept. */
val LocalOsPlayKept = androidx.compose.runtime.staticCompositionLocalOf<((String) -> Unit)?> { null }

/**
 * Neon Tokyo OS: a title's page that got nothing to show, because the box has no network or because
 * no add-on answered. Try again has the focus; without a network the page also opens by itself when
 * the box is back on one, and what is kept on the box itself stands below to watch meanwhile. It
 * stands in the look's own light: flat navy read as a page that had broken (whole-OS critic round 63).
 */
@Composable
internal fun OsPageFailed(
    why: String = "None of your add-ons answered. It may work in a moment.",
    /** The title whose page it is, named while it waits. */
    title: String? = null,
    /** Its logo, where the card it was opened from had one. */
    logo: String? = null,
    /** A picture of it this box keeps, to stand behind; null with one there already or none known. */
    picture: String? = null,
    /** Its own picture stands behind: the look's light keeps out of it. */
    onPicture: Boolean = false,
    /** Being looked for again: the key says so from the press on. */
    looking: Boolean = false,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val retry by rememberUpdatedState(onRetry)
    val looked by rememberUpdatedState(looking)
    val offline = remember { !Online.connected(context) }
    val button = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // (the first frame has nothing to give the focus to yet)
        repeat(10) {
            withFrameNanos { }
            if (focused) return@LaunchedEffect
            runCatching { button.requestFocus() }
        }
    }
    LaunchedEffect(Unit) {
        if (!offline) return@LaunchedEffect
        // (a network's first moment has no names looked up yet; and this page stays up while it looks,
        // so an ask that came too soon is asked again from here: it stood for good, health run 1079)
        var wait = 1_000L
        while (true) {
            while (!Online.connected(context)) delay(1_000L)
            delay(wait)
            retry()
            delay(300L)
            androidx.compose.runtime.snapshotFlow { looked }.first { !it }
            wait = (wait * 2).coerceAtMost(30_000L)
        }
    }

    // (pressed without a network nothing on the page changed at all, critic film round 71: it looks for
    // a moment one can see, then says that it did, and when)
    var tries by remember { mutableStateOf(0) }
    var trying by remember { mutableStateOf(false) }
    var still by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(tries) {
        if (tries == 0) return@LaunchedEffect
        trying = true
        delay(700L)
        trying = false
        still = com.lumera.app.livetv.hhmm(System.currentTimeMillis())
    }
    val asks = looking || trying

    val playKept = LocalOsPlayKept.current
    val kept by androidx.compose.runtime.produceState(emptyList<LiveRecordings.Recording>()) {
        if (!offline || playKept == null) return@produceState
        withContext(Dispatchers.IO) { runCatching { LiveRecordings.init(context.applicationContext) } }
        value = LiveRecordings.list.filter { it.state == LiveRecordings.DONE }.sortedBy { it.seen }.take(4)
    }
    val light = com.lumera.app.ui.motion.OsLookLight.primary
    if (picture != null) {
        val wash = remember(picture) { com.lumera.app.ui.components.backdropRequest(context, null, picture) }
        coil.compose.AsyncImage(
            model = wash?.request, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize().osArrive().graphicsLayer { alpha = 0.5f }
        )
    }
    Box(
        Modifier.fillMaxSize().drawBehind {
            if (onPicture) {
                drawRect(Brush.horizontalGradient(listOf(Color(0xB3050A16), Color(0x66050A16), Color.Transparent)))
                return@drawBehind
            }
            // (the look's light from where the page's picture would have been, and the night rising from the foot)
            drawRect(Brush.radialGradient(
                listOf(light.copy(alpha = 0.34f), light.copy(alpha = 0.12f), Color.Transparent),
                center = Offset(size.width * 0.84f, size.height * 0.1f), radius = size.width * 0.62f
            ))
            drawRect(Brush.radialGradient(
                listOf(com.lumera.app.ui.components.NeonPalette.Magenta.copy(alpha = 0.13f), Color.Transparent),
                center = Offset(size.width * 0.98f, size.height * 0.86f), radius = size.width * 0.4f
            ))
        },
        contentAlignment = Alignment.CenterStart
    ) {
        Column(
            modifier = Modifier.padding(start = 48.dp, bottom = if (kept.isEmpty()) 0.dp else 150.dp).widthIn(max = 520.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // (the title itself first: what didn't open, then why)
            if (!title.isNullOrBlank() && !logo.isNullOrBlank()) com.lumera.app.ui.components.TitleLogo(
                logo, title, Modifier.padding(bottom = 10.dp).widthIn(max = 380.dp).heightIn(max = 84.dp), fit = OsHeroLogoFit
            ) { FailedName(title) }
            else if (!title.isNullOrBlank()) FailedName(title)
            Text(
                text = if (offline) "No network right now" else "This page didn\u2019t open",
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp, fontWeight = FontWeight.SemiBold).themed(),
                color = Color.White
            )
            Text(
                text = if (offline) com.lumera.app.os.osTv((if (title.isNullOrBlank()) "It" else if (logo.isNullOrBlank()) "It" else title) + " opens by itself once the box is online" + (if (still == null) "." else "")) + (still?.let { "  \u00B7  Looked again at $it" } ?: "")
                else why + (still?.takeIf { !asks }?.let { "  \u00B7  Asked again at $it" } ?: ""),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp).themed(),
                color = Color.White.copy(alpha = 0.72f)
            )
            val lit by animateFloatAsState(if (focused) 1f else 0f, Glass.Fade, label = "failedPill")
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(top = 14.dp)
                    // (grown from the page's own line, critic film round 68)
                    .graphicsLayer { val s = 1f + (Glass.LIFT_SMALL - 1f) * lit; scaleX = s; scaleY = s; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }
                    .height(50.dp)
                    .widthIn(min = 180.dp)
                    .clip(RoundedCornerShape(25.dp))
                    .background(lerp(Color.White.copy(alpha = 0.16f), Glass.PaneFocused, lit))
                    .focusRequester(button)
                    .onFocusChanged { focused = it.isFocused }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (!asks) { tries++; retry() } }
                    .padding(horizontal = 30.dp)
            ) {
                Text(
                    text = if (asks) "Looking\u2026" else "Try again",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold).themed(),
                    color = lerp(Color.White, Glass.OnFocused, lit)
                )
            }
        }
        // (its poster, which the box keeps: the page was words on an empty wash, critic film round 74)
        if (picture != null) coil.compose.AsyncImage(
            model = picture, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 120.dp).size(width = 212.dp, height = 318.dp).osArrive().clip(RoundedCornerShape(16.dp))
        )
        if (kept.isNotEmpty() && playKept != null) Column(
            Modifier.align(Alignment.BottomStart).padding(start = 48.dp, end = 48.dp, bottom = 40.dp).osArrive()
        ) {
            Text(
                "On this box, no network needed",
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold).themed(),
                color = Color.White.copy(alpha = 0.9f)
            )
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                kept.forEach { r -> KeptTile(r) { playKept(android.net.Uri.fromFile(java.io.File(r.file)).toString()) } }
            }
        }
    }
}

/** A recording kept on the box: what, and where it was from; OK plays it. */
@Composable
private fun KeptTile(r: LiveRecordings.Recording, onPlay: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, Glass.Fade, label = "keptTile")
    // (a frame of it, from a little way in: read off the main thread, once)
    val frame by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, r.file) {
        value = withContext(Dispatchers.IO) { keptFrame(r.file) }
    }
    Column(
        Modifier
            .graphicsLayer { val s = 1f + (Glass.LIFT_SMALL - 1f) * lit; scaleX = s; scaleY = s }
            .size(width = 205.dp, height = 115.dp)
            .then(Modifier.osNeonRim(14.dp) { lit })
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.1f))
            .drawBehind {
                frame?.let { drawImage(it, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())) }
                if (frame != null) drawRect(Brush.verticalGradient(0.2f to Color.Transparent, 1f to Color(0xE6050B1E)))
            }
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onPlay)
            .padding(start = 14.dp, end = 14.dp, bottom = 11.dp),
        verticalArrangement = Arrangement.Bottom
    ) {
        Text(
            r.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold).themed(),
            color = Color.White
        )
        Text(
            r.channelName + "  \u00B7  " + (if (r.seen) "watched" else keptLong(r.stop - r.start)),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp).themed(),
            color = Color.White.copy(alpha = 0.76f)
        )
    }
}

/** "1 h 35 min", as every length is written. */
private fun keptLong(ms: Long): String {
    val m = (ms / 60_000L).coerceAtLeast(1L)
    return if (m >= 60L) "${m / 60} h ${m % 60} min".replace(" 0 min", "") else "$m min"
}

/** A small frame of the recording in [file], half a minute in (or its first), or null where it can't be read. */
private fun keptFrame(file: String): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val read = android.media.MediaMetadataRetriever()
    try {
        read.setDataSource(file)
        val sync = android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        val at = 30_000_000L
        if (android.os.Build.VERSION.SDK_INT >= 27) (read.getScaledFrameAtTime(at, sync, 410, 230) ?: read.getScaledFrameAtTime(0L, sync, 410, 230))?.asImageBitmap()
        else null
    } finally { read.release() }
}.getOrNull()

/** The title that didn't open, by name where it has no logo here. */
@Composable
private fun FailedName(title: String) {
    Text(
        title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White.copy(alpha = 0.72f),
        style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold).themed()
    )
}
