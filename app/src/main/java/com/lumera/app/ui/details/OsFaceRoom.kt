package com.lumera.app.ui.details

import android.content.Context
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import com.lumera.app.album.AlbumFaces
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Neon Tokyo OS: a title page's picture makes room for the words. Its logo, facts and story stand on
 * the left, and where the picture had somebody's face there they were written over it (Home Alone:
 * "7.5" on the boy's chin; the film critic round 70, the whole-OS critic round 66). The album's own
 * face finder looks at the picture once, on the box, and the picture stands as far to the right as
 * it takes, no further than it can without cutting somebody else in two.
 */
internal object OsFaceRoom {
    /** Where the words stand, as shares of the screen. */
    private const val WORDS_TO = 0.55f
    private const val WORDS_TOP = 0.15f
    private const val WORDS_FOOT = 0.72f
    /** The most it is moved: the shade on the left hides what it leaves. */
    const val MOST = 0.3f
    private const val PREFS = "os_face_room"
    private const val KEPT = 600

    private val known = java.util.concurrent.ConcurrentHashMap<String, Float>()
    private val one = Mutex()

    /** What is known of [url] already, without looking: null when nobody has looked. */
    fun of(url: String?): Float? = url?.let { known[it] }

    /**
     * How far right a picture with [faces] (the middle of the eyes and how far apart they are, as
     * [com.lumera.app.album.Photo.faces] keeps them) goes, as a share of its width.
     */
    fun shift(faces: FloatArray?): Float {
        if (faces == null || faces.size < 3) return 0f
        class Face(val x: Float, val top: Float, val foot: Float, val half: Float)
        // (a head is some two and a half times as wide as its eyes are apart, and the screen 16:9)
        val all = (0 until faces.size / 3).map { i ->
            val (x, y, eyes) = Triple(faces[i * 3], faces[i * 3 + 1], faces[i * 3 + 2])
            val half = eyes * 1.25f
            Face(x, y - half * 1.25f * 16f / 9f, y + half * 1.45f * 16f / 9f, half)
        }
        // (small ones far off are part of the scene, and no one reads them)
        val seen = all.filter { it.half > 0.022f }
        val covered = seen.filter { it.x - it.half < WORDS_TO && it.foot > WORDS_TOP && it.top < WORDS_FOOT }
        if (covered.isEmpty()) return 0f
        fun cost(s: Float): Float = seen.sumOf { f ->
            val from = f.x - f.half + s
            val to = f.x + f.half + s
            val wide = 2 * f.half
            val inRows = f.foot > WORDS_TOP && f.top < WORDS_FOOT
            val under = if (inRows) ((min(to, WORDS_TO) - from) / wide).coerceIn(0f, 1f) else 0f
            val cut = ((to - 1f) / wide).coerceIn(0f, 1f)
            // (half a face at the edge is worse than one gone from the picture)
            val edge = if (cut >= 1f) 0.45f else if (cut > 0.12f) 0.6f + 0.4f * cut else 0f
            (wide * (under + edge)).toDouble()
        }.toFloat() + 0.03f * s
        var best = 0f
        var least = cost(0f)
        var s = 0.01f
        while (s <= MOST) { cost(s).let { if (it < least - 1e-4f) { least = it; best = s } }; s += 0.01f }
        return best
    }

    /** Looks at [url]'s picture, once: then it is known, here and the next evening. */
    suspend fun look(context: Context, url: String?): Float {
        if (url.isNullOrBlank() || !NeonOs.box) return 0f
        known[url]?.let { return it }
        return one.withLock { withContext(Dispatchers.Default) {
            known[url]?.let { return@withContext it }
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val key = Integer.toHexString(url.hashCode()) + url.length
            if (prefs.contains(key)) return@withContext prefs.getFloat(key, 0f).also { known[url] = it }
            val began = android.os.SystemClock.elapsedRealtime()
            val picture = (coil.Coil.imageLoader(context).execute(
                coil.request.ImageRequest.Builder(context).data(url).size(WIDE, HIGH).scale(coil.size.Scale.FILL).precision(coil.size.Precision.EXACT)
                    .allowHardware(false).memoryCachePolicy(coil.request.CachePolicy.DISABLED).build()
            ) as? coil.request.SuccessResult)?.drawable?.toBitmap(WIDE, HIGH) ?: return@withContext 0f
            val px = IntArray(WIDE * HIGH).also { picture.getPixels(it, 0, WIDE, 0, 0, WIDE, HIGH) }
            val faces = runCatching { AlbumFaces.find(px, WIDE, HIGH) }.getOrNull()
            val s = shift(faces)
            known[url] = s
            if (prefs.all.size > KEPT) prefs.edit().clear().apply()
            prefs.edit().putFloat(key, s).apply()
            Log.i("NeonFilm", "face room: ${(faces?.size ?: 0) / 3} faces, ${(s * 100).roundToInt()} % right, in ${android.os.SystemClock.elapsedRealtime() - began} ms")
            s
        } }
    }

    private const val WIDE = 384
    private const val HIGH = 216
}

/** A face found this long after its page came up no longer moves the picture. */
private const val LATE_MS = 700L

/** How far right [url]'s picture stands: at once where it is known, else a slow step aside as it is found. */
@Composable
internal fun rememberFaceRoom(url: String?): State<Float> {
    val context = LocalContext.current
    val at = remember(url) { Animatable(OsFaceRoom.of(url) ?: 0f) }
    LaunchedEffect(url) {
        val began = android.os.SystemClock.uptimeMillis()
        val to = OsFaceRoom.look(context.applicationContext, url)
        if (to == at.value) return@LaunchedEffect
        // (a page being read stays still: found late it stands right from the next time; speed critic, round 32)
        if (android.os.SystemClock.uptimeMillis() - began > LATE_MS) return@LaunchedEffect
        if (OsAccess.reduceMotion) at.snapTo(to) else at.animateTo(to, tween(900, easing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)))
    }
    return at.asState()
}

/** The picture under this, [by] of its width to the right, its left edge gone in the page's own [night]. */
internal fun Modifier.osFaceRoom(by: State<Float>, night: Color): Modifier = drawWithContent {
    val s = by.value
    if (s <= 0.001f) { drawContent(); return@drawWithContent }
    val dx = size.width * s
    translate(left = dx) { this@drawWithContent.drawContent() }
    // (from just inside the edge, drawn closer as the picture is: nothing of it ends in a line)
    val soft = max(0.16f, s)
    drawRect(
        Brush.horizontalGradient(
            0f to night, 0.06f to night, 0.3f to night.copy(alpha = 0.72f), 0.65f to night.copy(alpha = 0.24f), 1f to Color.Transparent,
            startX = dx - size.width * 0.01f, endX = dx + size.width * (soft + 0.1f)
        ),
        size = androidx.compose.ui.geometry.Size(dx + size.width * (soft + 0.1f), size.height)
    )
}
