package com.lumera.app.album

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lumera.app.launcher.OutfitFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Beside Home's tabs: how long ago the picture behind them was taken, on the very days it was. [picture]: the file Home wears. */
@Composable
internal fun AlbumMemory(picture: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val setup by AlbumStore.setup.collectAsState()
    // (looked at again now and then: tomorrow it is another day, and next week no longer true)
    val said by produceState<String?>(null, picture, setup.dates) {
        while (true) {
            value = if (picture == null) null else withContext(Dispatchers.IO) { runCatching { AlbumWallpaper.memory(context) }.getOrNull() }
            delay(if (picture == null) Long.MAX_VALUE else 20 * 60_000L)
        }
    }
    said?.let {
        BasicText(it, modifier, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Color.White.copy(alpha = 0.92f), shadow = Shadow(Color(0x99030712), Offset(0f, 2f), 14f)))
    }
}
