package com.lumera.app.launcher

import android.content.Context
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsAccess
import com.lumera.app.ui.theme.OutfitFamily

/**
 * Neon Tokyo OS: the cat that sits before the TV in Settings' room and in the welcome. It is the
 * box's own: it has a name and a coat the family gave it (Settings › Look & feel › The cat, or the
 * welcome), and goes by its name wherever the OS speaks of it.
 */
internal object OsCat {
    private const val PREFS = "neon_os_cat"
    const val LONGEST = 14

    /** What it is called, or empty while it has no name yet. */
    var name by mutableStateOf("")
        private set
    var coat by mutableStateOf(CatCoat.Midnight)
        private set
    /** A coat tried on in a list, before it is chosen. */
    var trying by mutableStateOf<CatCoat?>(null)
    private var loaded = false

    /** Its name, or "The cat" ([mid]: within a sentence). */
    fun called(mid: Boolean = false): String = name.ifEmpty { if (mid) "the cat" else "The cat" }

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(context)
        name = p.getString("name", "").orEmpty()
        coat = CatCoat.of(p.getString("coat", null))
    }

    fun call(context: Context, to: String) {
        name = to.trim().take(LONGEST)
        prefs(context).edit().putString("name", name).apply()
        Log.i("OsCat", "called $name")
    }

    fun dress(context: Context, to: CatCoat) {
        coat = to
        trying = null
        prefs(context).edit().putString("coat", to.key).apply()
        Log.i("OsCat", "coat ${to.key}")
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/**
 * The cat up at the room's TV: its portrait in [coat], [name] under it as it is typed. It looks
 * about and closes its eyes now and then for as long as somebody has just come, then sits still.
 */
@Composable
internal fun CatOnTv(coat: CatCoat, name: String, modifier: Modifier = Modifier, alive: Boolean = true) {
    val face = remember { CatFace() }
    // (at rest, and under Reduce motion, its eyes open)
    val time = remember { mutableFloatStateOf(2.4f) }
    LaunchedEffect(coat, name.isEmpty(), alive, OsAccess.still) {
        if (!alive || OsAccess.still) { time.floatValue = 2.4f; return@LaunchedEffect }
        val from = time.floatValue
        val t0 = withFrameNanos { it }
        while (true) {
            val t = (withFrameNanos { it } - t0) / 1e9f
            time.floatValue = from + t
            // (not in the middle of a blink)
            if (t > 24f && (from + t) % 6.4f > 1.4f) break
        }
    }
    Box(modifier.fillMaxSize().background(Color(0xFF060A1E))) {
        Canvas(Modifier.fillMaxSize()) { val t = time.floatValue; drawIntoCanvas { face.draw(it.nativeCanvas, size.width, size.height, coat, t) } }
        if (name.isNotBlank()) Box(
            Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(0.62f to Color.Transparent, 1f to Color(0xD9040A20))) }.padding(bottom = 9.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            BasicText(
                name, maxLines = 1,
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 22.sp, color = Color.White, shadow = androidx.compose.ui.graphics.Shadow(Color(0xCC020820), blurRadius = 12f))
            )
        }
    }
}

/** The light the cat's portrait throws into the room. */
internal val CatLight = Color(0xFF5B86F0)

/** The cat's name typed with the remote or the phone, its portrait on the room's TV as it gets it. */
@Composable
internal fun CatNameSheet(onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    OsNameSheet(
        title = "What is the cat called?", initial = OsCat.name, face = null, maxLength = OsCat.LONGEST, extra = "\u2019",
        onTv = { typed -> CatOnTv(OsCat.coat, typed) }, tvLight = CatLight,
        onDone = { OsCat.call(context, it); onClose() }, onClose = onClose
    )
}
