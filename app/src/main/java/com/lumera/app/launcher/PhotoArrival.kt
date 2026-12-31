package com.lumera.app.launcher

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lumera.app.album.AlbumRead
import com.lumera.app.album.AlbumStore
import com.lumera.app.album.AlbumWallpaper
import com.lumera.app.album.Photo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Neon Tokyo OS: a picture handed over from a phone to the TV's wall. It leaves the phone by its top
 * edge and comes up here from the screen's lower one as a paper print, stands a moment while it is
 * made into Home's picture, then loses its paper and grows into the wall. The wait is the print.
 */
internal object PhotoArrival {
    /** The one on its way up now (set only while Home is what the screen shows). */
    var coming by mutableStateOf<Photo?>(null)
        internal set

    @Volatile internal var home = false

    /**
     * The album's picture [id] behind Home for who is there now, or Home as it was before (null).
     * True once it hangs there. Waits a second or two: never on the main thread.
     */
    fun hang(context: Context, id: String?, name: String = "", seat: Int? = null): Boolean {
        val app = context.applicationContext
        val photo = id?.let { i -> AlbumStore.load(app).firstOrNull { it.id == i } ?: return false }
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        if (photo != null && home) main.post { coming = photo }
        val done = java.util.concurrent.CompletableFuture<Boolean>()
        // (in the line where captures are put on Home too: two asked for quickly end as the last one)
        CaptureUse.behind {
            // (noted before it hangs: Home reads it as the wall changes)
            val by = app.getSharedPreferences(NOTED, Context.MODE_PRIVATE).edit()
            if (photo == null || name.isEmpty()) by.clear().apply() else by.putString("by", "${photo.id}|${seat ?: -1}|${System.currentTimeMillis()}|$name").apply()
            done.complete(runCatching {
                if (photo != null) CaptureUse.albumToHome(app, photo)
                else CaptureUse.hungFromPhone(app).also { if (it) CaptureUse.offHome(app) }
            }.onFailure { Log.w("PhotoArrival", "the wall: ${it.message}") }.getOrDefault(false))
        }
        val ok = runCatching { done.get(20, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(false)
        if (!ok) main.post { if (coming === photo) coming = null }
        Log.i("PhotoArrival", if (photo == null) "off the wall: $ok" else "on the wall: $ok, ${if (home) "seen on Home" else "Home is not in front"}")
        return ok
    }

    /** Whose picture [id] is, hung on Home this very evening: what they are called and their phone's seat. */
    fun by(context: Context, id: String?): Pair<String, Int?>? =
        read(context.applicationContext.getSharedPreferences(NOTED, Context.MODE_PRIVATE).getString("by", null), id, System.currentTimeMillis())

    /** (it stands until five in the morning after: then it is simply Home's picture) */
    internal fun read(said: String?, id: String?, now: Long): Pair<String, Int?>? {
        val (of, seat, at, name) = said?.split('|', limit = 4)?.takeIf { it.size == 4 } ?: return null
        val then = at.toLongOrNull() ?: return null
        if (of != id || now < then) return null
        val ends = java.util.Calendar.getInstance().apply {
            timeInMillis = then - 5 * 3_600_000L
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0)
            add(java.util.Calendar.DAY_OF_YEAR, 1); add(java.util.Calendar.HOUR_OF_DAY, 5)
        }.timeInMillis
        return if (now < ends) name to seat.toIntOrNull()?.takeIf { it >= 0 } else null
    }

    private const val NOTED = "neon_photo_by"
}

private val Paper = Color(0xFFF4F1EA)

/** The print on its way: over Home, only while one comes. [wall] is the picture Home has now. */
@Composable
internal fun PhotoArrives(wall: String?) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val seen = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) PhotoArrival.home = true
            if (e == Lifecycle.Event.ON_PAUSE) { PhotoArrival.home = false; PhotoArrival.coming = null }
        }
        owner.lifecycle.addObserver(seen)
        onDispose { owner.lifecycle.removeObserver(seen); PhotoArrival.home = false; PhotoArrival.coming = null }
    }
    val photo = PhotoArrival.coming ?: return
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val pw = constraints.maxWidth.toFloat()
        val ph = constraints.maxHeight.toFloat()
        val now by rememberUpdatedState(wall)
        val before = remember(photo) { wall }
        var print by remember(photo) { mutableStateOf<Bitmap?>(null) }
        // up: 0 below the screen, 1 standing; grown: 0 a print, 1 the wall; gone: the last of it
        val up = remember(photo) { Animatable(0f) }
        val grown = remember(photo) { Animatable(0f) }
        val gone = remember(photo) { Animatable(0f) }
        val k = remember(photo, pw, ph) { min(pw * 0.42f / photo.w, ph * 0.56f / photo.h) }
        val w = photo.w * k
        val h = photo.h * k
        LaunchedEffect(photo) {
            val still = com.lumera.app.os.OsAccess.still
            // (read at the size it grows to on the way, half the wall's: it is only that large while it moves)
            val s = min(1f, max(w, h) * 1.5f / max(photo.w, photo.h))
            print = withContext(Dispatchers.IO) { AlbumRead.picture(photo, (photo.w * s).roundToInt().coerceAtLeast(1), (photo.h * s).roundToInt().coerceAtLeast(1)) }
            if (print == null) { PhotoArrival.coming = null; return@LaunchedEffect }
            if (still) up.snapTo(1f) else {
                up.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 120f))
                delay(260)
            }
            withTimeoutOrNull(20_000) { snapshotFlow { now }.first { it != before } }
            // (the wall itself comes up behind it in 650 ms: the print is gone as that ends)
            coroutineScope {
                if (!still) launch { grown.animateTo(1f, tween(620, easing = FastOutSlowInEasing)) }
                launch { delay(if (still) 0L else 420L); gone.animateTo(1f, tween(380, easing = LinearEasing)) }
            }
            if (PhotoArrival.coming === photo) PhotoArrival.coming = null
            Log.i("PhotoArrival", "the print is gone, Home stands on it")
        }
        val shown = print ?: return@BoxWithConstraints
        val edge = with(androidx.compose.ui.platform.LocalDensity.current) { 9.dp.toPx() }
        val foot = edge * 3.4f
        // The one that fills the screen grows to its edges; a smaller one stands at its own size there
        val full = remember(photo, pw, ph) { if (AlbumWallpaper.fills(photo)) max(pw / w, ph / h) else 1.16f }
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.42f * up.value.coerceIn(0f, 1f) * (1f - grown.value) * (1f - gone.value)) })
        Box(
            Modifier
                .size(with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.ui.unit.DpSize(w.toDp(), h.toDp()) })
                .graphicsLayer {
                    val rest = 1f - up.value
                    val g = grown.value
                    translationY = rest * (ph * 0.5f + h * 0.75f) - foot * 0.5f * (1f - g)
                    rotationZ = (-2.4f + rest * 9f) * (1f - g)
                    val s = 1f + (full - 1f) * g
                    scaleX = s
                    scaleY = s
                    alpha = 1f - gone.value
                    // (its own layer for the fade, or the paper shows through the picture)
                    compositingStrategy = if (gone.value > 0f) androidx.compose.ui.graphics.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.CompositingStrategy.Auto
                    clip = false
                }
                .drawBehind {
                    val paper = (1f - grown.value * 2.4f).coerceIn(0f, 1f)
                    if (paper <= 0f) return@drawBehind
                    // Its shadow: a few soft sheets, no blur
                    for (i in 5 downTo 1) {
                        val o = edge * 0.55f * i
                        drawRoundRect(Color.Black, Offset(-edge - o, -edge - o + edge * 1.1f), Size(size.width + (edge + o) * 2f, size.height + edge + foot + o * 2f), CornerRadius(o), alpha = 0.075f * paper)
                    }
                    drawRoundRect(Paper, Offset(-edge, -edge), Size(size.width + edge * 2f, size.height + edge + foot), CornerRadius(edge * 0.3f), alpha = paper)
                }
        ) {
            Image(shown.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        }
    }
}
