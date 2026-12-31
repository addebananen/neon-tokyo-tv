package com.lumera.app.album

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lumera.app.launcher.HomeProfiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The album on the theme picker's screensaver card: the view chosen, drawn of the album's own pictures. */
@Composable
internal fun AlbumDreamCard() {
    val app = LocalContext.current.applicationContext
    FromFile { withContext(Dispatchers.Default) { AlbumStore.load(app).let { AlbumCards.card(app, AlbumStore.setup.value.view, it) } }?.asImageBitmap() }
}

/** One's own picture on the theme picker's wallpaper card: the one on Home, or the newest there is. */
@Composable
internal fun OwnPhotoCard() {
    val app = LocalContext.current.applicationContext
    FromFile { withContext(Dispatchers.IO) { ownPicture(app) } }
}

private fun ownPicture(context: Context): ImageBitmap? {
    val on = HomeProfiles.get(context).active().background?.takeIf { it.endsWith(".jpg") }
    val b = if (on != null) BitmapFactory.decodeFile(on, BitmapFactory.Options().apply { inSampleSize = 4 })
    else AlbumStore.load(context).let { all -> all.firstOrNull { AlbumWallpaper.fills(it) } ?: all.firstOrNull() }?.let { BitmapFactory.decodeFile(AlbumStore.thumb(context, it).path) }
    return b?.asImageBitmap()
}

@Composable
private fun FromFile(read: suspend () -> ImageBitmap?) {
    val picture by produceState<ImageBitmap?>(null) { value = runCatching { read() }.getOrNull() }
    val p = picture
    if (p != null) Image(p, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) else Blank()
}

/** Three plain prints on a dark table, where there are no pictures yet. */
@Composable
private fun Blank() {
    Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF2B2F3D), Color(0xFF0B0E16)))), contentAlignment = Alignment.Center) {
        remember {
            listOf(
                Triple(-34f, -10f, listOf(Color(0xFF14264F), Color(0xFF6D3B7D), Color(0xFFFF8A6B))),
                Triple(34f, 9f, listOf(Color(0xFF0B2A3D), Color(0xFF1C8A96), Color(0xFFBFF3E6))),
                Triple(0f, -2f, listOf(Color(0xFF2A0F4F), Color(0xFFB0307E), Color(0xFFFFB066)))
            )
        }.forEach { (x, turn, colours) ->
            Box(Modifier.offset(x = x.dp).rotate(turn).shadow(5.dp).background(Color(0xFFF4F1EA)).padding(2.5.dp)) {
                Box(Modifier.size(46.dp, 38.dp).background(Brush.verticalGradient(colours)))
            }
        }
    }
}
