package com.lumera.app.launcher

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lumera.app.overlay.GameCapture
import kotlinx.coroutines.delay

/** A capture's card on the Games tab: 16:9, the picture itself, the game and when under it. */
internal val CaptureTile = 190.dp to 107.dp

/** "Today 21:04", "Yesterday 18:30", "Monday 12:10", "12 December": when a capture was kept. */
internal fun captureWhen(context: android.content.Context, at: Long, now: Long = System.currentTimeMillis()): String {
    val day = 86_400_000L
    val zone = java.util.TimeZone.getDefault()
    fun dayOf(t: Long) = (t + zone.getOffset(t)) / day
    val gap = dayOf(now) - dayOf(at)
    val clock = com.lumera.app.os.osClock(context, at)
    return when {
        gap <= 0L -> "Today $clock"
        gap == 1L -> "Yesterday $clock"
        gap < 7L -> java.text.SimpleDateFormat("EEEE", java.util.Locale.ENGLISH).format(java.util.Date(at)) + " $clock"
        else -> java.text.SimpleDateFormat("d MMMM", java.util.Locale.ENGLISH).format(java.util.Date(at))
    }
}

@Composable
internal fun CaptureCard(
    capture: GameCapture.Capture,
    shape: RoundedCornerShape,
    onFocusColor: (String?, String, Color) -> Unit,
    onSpot: (Spot) -> Unit,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val brand = Color(0xFF39C6FF)
    NeonTile(
        width = CaptureTile.first,
        height = CaptureTile.second,
        shape = shape,
        color = Color(0xFF0B1228),
        onClick = onClick,
        onFocus = { onFocusColor(null, capture.game, brand) },
        onFocusRect = { onSpot(Spot(it, brand)) },
        caption = capture.game + "  \u00B7  " + captureWhen(context, capture.at),
        captionAlways = true
    ) {
        // The picture made small by the system's own media store (run 162: a sized image request
        // for it drew nothing on the card, while the full picture opened fine)
        val thumb by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, capture.uri) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    if (android.os.Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(capture.uri, android.util.Size(480, 270), null)
                    else context.contentResolver.openInputStream(capture.uri)?.use { s ->
                        android.graphics.BitmapFactory.decodeStream(s, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 })
                    }
                }.onFailure { android.util.Log.w("HomeCaptures", "no thumbnail: ${it.message}") }.getOrNull()?.asImageBitmap()
            }
        }
        val t = thumb
        if (t != null) androidx.compose.foundation.Image(
            t,
            contentDescription = capture.game,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(shape)
        )
    }
}

/**
 * A capture over the whole screen: the picture as it was kept, the game and when at its foot.
 * Left and right go through the others, Back leaves.
 */
@Composable
internal fun CaptureViewer(captures: List<GameCapture.Capture>, start: Int, onClose: () -> Unit) {
    if (captures.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val context = LocalContext.current
    var at by remember { mutableIntStateOf(start.coerceIn(0, captures.size - 1)) }
    val focus = remember { FocusRequester() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LaunchedEffect(Unit) {
            android.util.Log.i("HomeCaptures", "viewing ${captures.size}")
            repeat(3) { runCatching { focus.requestFocus() }; delay(80) }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusRequester(focus)
                .focusable()
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionLeft -> { if (at > 0) at--; true }
                        Key.DirectionRight -> { if (at < captures.size - 1) at++; true }
                        else -> false
                    }
                }
        ) {
            Crossfade(targetState = at, animationSpec = tween(260), label = "capture") { i ->
                AsyncImage(
                    model = remember(i) { ImageRequest.Builder(context).data(captures[i].uri).build() },
                    contentDescription = captures[i].game,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // The game and when, on a shade at the foot, and where this one is among them
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(150.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
            )
            Column(Modifier.align(Alignment.BottomStart).padding(start = 56.dp, bottom = 40.dp)) {
                val c = captures[at]
                BasicText(c.game, style = TextStyle(fontFamily = OutfitFamily, fontSize = 22.sp, color = Color.White))
                Spacer(Modifier.height(4.dp))
                BasicText(
                    captureWhen(context, c.at) + "   \u00B7   ${at + 1} of ${captures.size}",
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Color.White.copy(alpha = 0.65f))
                )
            }
            if (captures.size > 1) BasicText(
                "\u25C0  \u25B6  Browse   \u00B7   Back to the tab",
                style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.5f)),
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 56.dp, bottom = 44.dp)
            )
        }
    }
}
