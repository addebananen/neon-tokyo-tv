package com.lumera.app.album

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.launcher.HomeProfiles
import com.lumera.app.launcher.OutfitFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The album on the theme picker's screensaver card: the view chosen, drawn of the album's own pictures. */
@Composable
internal fun AlbumDreamCard() {
    val app = LocalContext.current.applicationContext
    val photos by AlbumStore.photos.collectAsState()
    val setup = AlbumStore.setup.collectAsState().value
    val view = setup.view
    FromFile(listOf(photos, view, setup.many, setup.frames), AlbumCards.ready(view, photos)) { withContext(Dispatchers.Default) { AlbumCards.card(app, AlbumStore.setup.value.view, AlbumStore.load(app)) } }
}

/**
 * The large picture beside the album's card: the view worn first, then every other one there is, each of the
 * album's own pictures and by its name, for as long as one looks at it. It was the card once more, larger and soft.
 */
@Composable
internal fun AlbumDreamViews() {
    val app = LocalContext.current.applicationContext
    val photos by AlbumStore.photos.collectAsState()
    val setup = AlbumStore.setup.collectAsState().value
    val worn = setup.view
    // (the card itself until the first is drawn: nothing is ever blank)
    var now by remember { mutableStateOf(AlbumCards.ready(worn, photos)?.let { worn to it.asImageBitmap() }) }
    LaunchedEffect(photos, worn, setup.many, setup.frames) {
        withContext(Dispatchers.IO) { AlbumStore.load(app) }
        val all = AlbumStore.photos.value
        val round = (listOf(worn) + AlbumView.entries.filter { it != worn && it != AlbumView.Mix }).filter { it.of(all.size) == it }
        if (all.isEmpty()) return@LaunchedEffect
        var i = 0
        while (true) {
            val v = round[i++ % round.size]
            val since = android.os.SystemClock.uptimeMillis()
            val b = withContext(Dispatchers.Default) { runCatching { AlbumCards.card(app, v, all, large = true) }.getOrNull() }
            if (b != null) {
                b.prepareToDraw()
                // (the one before has had its time, however quickly this was read)
                if (i > 1) kotlinx.coroutines.delay((3200L - (android.os.SystemClock.uptimeMillis() - since)).coerceAtLeast(0L))
                now = v to b.asImageBitmap()
            } else kotlinx.coroutines.delay(3200L)
            if (round.size == 1 || (com.lumera.app.os.OsAccess.still && i > 0)) return@LaunchedEffect
        }
    }
    val n = now
    if (n == null) { AlbumDreamCard(); return }
    Crossfade(n, animationSpec = tween(520), label = "albumViews") { (v, picture) ->
        Box(Modifier.fillMaxSize()) {
            // (a show, not a row of stills: each comes slowly nearer for as long as it is there, or goes away)
            val near = remember { androidx.compose.animation.core.Animatable(0f) }
            val still = com.lumera.app.os.OsAccess.still
            LaunchedEffect(Unit) { if (!still) near.animateTo(1f, tween(6_500, easing = androidx.compose.animation.core.LinearEasing)) }
            val comes = v.ordinal % 2 == 0
            Image(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { if (!still) (1.005f + 0.06f * (if (comes) near.value else 1f - near.value)).let { scaleX = it; scaleY = it } })
            BasicText(
                v.title, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, color = Color.White),
                modifier = Modifier.align(Alignment.TopEnd).padding(9.dp).background(Color(0xB3060C1C), RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
    }
}

/** One's own picture on the theme picker's wallpaper card: the one on Home, or the newest there is. */
@Composable
internal fun OwnPhotoCard() {
    val app = LocalContext.current.applicationContext
    val on = onHome(app)
    val photos by AlbumStore.photos.collectAsState()
    // (no photo at all is known at once: its card stood empty while that was read, whole-OS round 70)
    val bare = remember(on, photos) { on == null && photos.isEmpty() && !AlbumStore.any(app) }
    FromFile(on ?: photos.firstOrNull()?.id, on?.let(AlbumCards::small), bare) { withContext(Dispatchers.IO) { ownPicture(app, on) } }
}

private fun onHome(context: Context): String? = HomeProfiles.get(context).active().background?.takeIf { it.endsWith(".jpg") }

/** (the one on Home read once in small and kept: it is 4K, and the card read it anew each time it came by, critic round 27) */
private fun ownPicture(context: Context, on: String?): Bitmap? =
    (if (on != null) AlbumCards.small(on) ?: BitmapFactory.decodeFile(on, BitmapFactory.Options().apply { inSampleSize = 4 })?.also { AlbumCards.keep(on, it) } else null)
        // (or the newest there is, when that file can't be read)
        ?: AlbumStore.load(context).let { all -> all.firstOrNull { AlbumWallpaper.fills(it) } ?: all.firstOrNull() }?.let { BitmapFactory.decodeFile(AlbumStore.thumb(context, it).path) }

@Composable
private fun FromFile(of: Any?, ready: Bitmap?, bare: Boolean = false, read: suspend () -> Bitmap?) {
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
    else if (none || bare) Blank() else Box(Modifier.fillMaxSize().background(Table))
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
