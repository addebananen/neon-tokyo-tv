package com.lumera.app.album

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.launcher.OutfitFamily
import com.lumera.app.launcher.PhotoArrival
import com.lumera.app.launcher.SeatColours
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Beside Home's tabs: whose the picture behind them is, the evening it was sent from a phone (with that phone's colour), else
 * how long ago it was taken, on the very days it was. [picture]: the file Home wears.
 */
@Composable
internal fun AlbumMemory(picture: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val setup by AlbumStore.setup.collectAsState()
    // (looked at again now and then: tomorrow it is another day, and next week no longer true)
    val said by produceState<Pair<String, Color?>?>(null, picture, setup.dates) {
        while (true) {
            value = if (picture == null) null else withContext(Dispatchers.IO) { runCatching {
                PhotoArrival.by(context, AlbumWallpaper.worn(context))?.let { (name, seat) -> "From $name" to seat?.let { s -> SeatColours[s % SeatColours.size] } }
                    ?: AlbumWallpaper.memory(context)?.let { m -> m to null }
            }.getOrNull() }
            delay(if (picture == null) Long.MAX_VALUE else 20 * 60_000L)
        }
    }
    said?.let { (words, colour) -> MemoryWords(words, colour, modifier) }
}

/** What is said of Home's picture, on a breath of night of its own: it lay on a striped shirt (whole-OS critic, round 66). */
@Composable
internal fun MemoryWords(words: String, colour: Color?, modifier: Modifier = Modifier) {
    Row(
        modifier.drawBehind {
            // (an ellipse with no edge anywhere, well beyond the words)
            val rx = size.width / 2 + 64.dp.toPx()
            val ry = size.height / 2 + 34.dp.toPx()
            withTransform({ translate(center.x, center.y); scale(rx, ry, Offset.Zero) }) { drawCircle(Pool, 1f, Offset.Zero) }
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (colour != null) {
            Box(Modifier.size(8.dp).background(colour, CircleShape))
            Spacer(Modifier.width(8.dp))
        }
        BasicText(words, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Color.White, shadow = Shadow(Color(0x99030712), Offset(0f, 2f), 14f)))
    }
}

private val Pool = Brush.radialGradient(*Array(9) { val u = 1f - it / 8f; it / 8f to Color(0xFF030712).copy(alpha = 0.62f * u * u * (3 - 2 * u)) }, center = Offset.Zero, radius = 1f)
