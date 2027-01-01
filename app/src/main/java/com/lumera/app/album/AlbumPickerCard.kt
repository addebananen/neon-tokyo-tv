package com.lumera.app.album

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
    val photos by AlbumStore.photos.collectAsState()
    val view = AlbumStore.setup.collectAsState().value.view
    FromFile(photos to view, AlbumCards.ready(view, photos)) { withContext(Dispatchers.Default) { AlbumCards.card(app, AlbumStore.setup.value.view, AlbumStore.load(app)) } }
}

/** One's own picture on the theme picker's wallpaper card: the one on Home, or the newest there is. */
@Composable
internal fun OwnPhotoCard() {
    val app = LocalContext.current.applicationContext
    val on = onHome(app)
    val photos by AlbumStore.photos.collectAsState()
    FromFile(on ?: photos.firstOrNull()?.id, on?.let(AlbumCards::small)) { withContext(Dispatchers.IO) { ownPicture(app, on) } }
}

private fun onHome(context: Context): String? = HomeProfiles.get(context).active().background?.takeIf { it.endsWith(".jpg") }

/** (the one on Home read once in small and kept: it is 4K, and the card read it anew each time it came by, critic round 27) */
private fun ownPicture(context: Context, on: String?): Bitmap? =
    (if (on != null) AlbumCards.small(on) ?: BitmapFactory.decodeFile(on, BitmapFactory.Options().apply { inSampleSize = 4 })?.also { AlbumCards.keep(on, it) } else null)
        // (or the newest there is, when that file can't be read)
        ?: AlbumStore.load(context).let { all -> all.firstOrNull { AlbumWallpaper.fills(it) } ?: all.firstOrNull() }?.let { BitmapFactory.decodeFile(AlbumStore.thumb(context, it).path) }

@Composable
private fun FromFile(of: Any?, ready: Bitmap?, read: suspend () -> Bitmap?) {
    var picture by remember { mutableStateOf(ready?.asImageBitmap()) }
    // (the plain prints say that there are no pictures: never while they are only being read)
    var none by remember { mutableStateOf(false) }
    LaunchedEffect(of) {
        val b = ready ?: runCatching { read() }.getOrNull()
        picture = b?.asImageBitmap()
        none = b == null
    }
    val p = picture
    if (p != null) Image(p, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    else if (none) Blank() else Box(Modifier.fillMaxSize().background(Table))
}

/** The table the prints lie on, there from the first frame: a picture still being read was a black hole in the row. */
private val Table = Brush.radialGradient(listOf(Color(0xFF4A5170), Color(0xFF1B2136)))

/** Three plain prints on a dusk-blue table (all but black it was a hole in the row, round t12), where there are no pictures yet. */
@Composable
private fun Blank() {
    Box(Modifier.fillMaxSize().background(Table), contentAlignment = Alignment.Center) {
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
