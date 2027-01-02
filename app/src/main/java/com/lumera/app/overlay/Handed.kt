package com.lumera.app.overlay

import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.NeonGlyph
import com.lumera.app.launcher.OutfitFamily
import com.lumera.app.launcher.SeatColours

/**
 * Neon Tokyo OS: a film or a video handed over from a phone. The banner that says so stands at the
 * press, in that phone's own colour and with the name its owner goes by; the poster, which left the
 * phone by its top edge, comes up into it from below as soon as it is here.
 */
class Handed(
    /** That phone's colour ([SeatColours]), where it says which one it is. */
    val seat: Int?,
    /** What its owner is called, as they wrote it on the phone; empty when they didn't. */
    val name: String,
    val title: String,
    /** Where its picture is; only from the two places the phone's own page has them from ([art]). */
    val art: String?
) {
    val wide: Boolean = art?.contains("ytimg.com/") == true
    var pic by mutableStateOf<ImageBitmap?>(null)
    /** Its picture's colours alone, for the page that opens under the banner. */
    var soft by mutableStateOf<ImageBitmap?>(null)
        private set
    val from: String get() = if (name.isEmpty()) "From your phone" else "From $name"

    /** Reads the picture. Up to some seconds: never on the main thread. */
    fun read(): ImageBitmap? = art?.let { a ->
        runCatching {
            val c = java.net.URL(a).openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 3_000; c.readTimeout = 5_000
            try {
                val bytes = c.inputStream.use { s -> s.readNBytesUpTo(MOST_BYTES) }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { b ->
                    if (!wide) soft = runCatching { kotlinx.coroutines.runBlocking { com.lumera.app.ui.components.ColoursAlone.transform(b, coil.size.Size.ORIGINAL) } }.getOrNull()?.asImageBitmap()
                }?.asImageBitmap()
            } finally { c.disconnect() }
        }.onFailure { Log.i("OsBanner", "no picture of what was handed over: ${it.javaClass.simpleName}") }.getOrNull()
    }

    companion object {
        /** The one handed over last: the film app's first page is drawn in its colours while its own picture is on its way. */
        @Volatile var last: Handed? = null

        private const val MOST_BYTES = 2_000_000
        private val VIDEO = Regex("https://youtu\\.be/([A-Za-z0-9_-]{11})(\\?.*)?")

        /**
         * The picture's address for the TV, from the one the phone showed ([said]) and the [link]: larger, as
         * a banner on a 4K TV wants more of it than a phone's row. Null for any other place than those two.
         */
        fun art(said: String?, link: String): String? = when {
            said == null || said.length > 500 -> null
            said.startsWith("https://wsrv.nl/?url=images.metahub.space%2Fposter%2F") -> said.replace("&w=200&", "&w=400&")
            said.startsWith("https://i.ytimg.com/vi/") -> VIDEO.matchEntire(link)?.let { "https://i.ytimg.com/vi/${it.groupValues[1]}/hq720.jpg" } ?: said
            else -> null
        }

        /** A name as it may stand on the TV: one short line. */
        fun name(said: String?): String = said.orEmpty().replace(Regex("\\s+"), " ").trim().take(18)

        private fun java.io.InputStream.readNBytesUpTo(most: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val part = ByteArray(16 * 1024)
            while (out.size() < most) { val n = read(part); if (n < 0) break; out.write(part, 0, n) }
            return out.toByteArray()
        }
    }
}

/** What stands in the banner for a thing handed over: its picture, its name, and whose hand it came from. */
@Composable
internal fun RowScope.HandedUi(h: Handed) {
    val colour = h.seat?.let { SeatColours[it % SeatColours.size] }
    val corner = RoundedCornerShape(12.dp)
    val still = com.lumera.app.os.OsAccess.still
    val up = remember(h) { Animatable(0f) }
    LaunchedEffect(h, h.pic != null) {
        if (h.pic == null) return@LaunchedEffect
        if (still) up.snapTo(1f) else up.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 210f))
        Log.i("OsBanner", "picture up ${h.title}")
    }
    // (its room is there from the start, in the phone's colour: nothing moves aside when it comes)
    Box(
        Modifier.width(if (h.wide) 121.dp else 56.dp).height(if (h.wide) 68.dp else 84.dp).clip(corner)
            .background(Brush.verticalGradient((colour ?: Color(0xFF6FA8FF)).let { listOf(it.copy(alpha = 0.34f), it.copy(alpha = 0.12f)) })),
        contentAlignment = Alignment.Center
    ) {
        if (up.value < 1f) NeonGlyph(Glyph.Phone, Color.White.copy(alpha = 0.8f), Modifier.size(20.dp), plain = true)
        h.pic?.let {
            Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().graphicsLayer {
                val rest = 1f - up.value
                translationY = rest * size.height * 1.15f
                rotationZ = rest * 7f
            })
        }
        Box(Modifier.matchParentSize().border(1.dp, Color.White.copy(alpha = 0.16f), corner))
    }
    Spacer(Modifier.width(15.dp))
    Column(Modifier.widthIn(max = 300.dp)) {
        BasicText(
            h.title,
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 21.sp, color = Color.White),
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (colour != null) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colour))
                Spacer(Modifier.width(7.dp))
            }
            BasicText(
                h.from,
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Color.White.copy(alpha = 0.72f)),
                maxLines = 1
            )
        }
    }
}
