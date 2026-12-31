package com.lumera.app.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.lumera.app.os.GameFaces
import com.lumera.app.os.RetroLeft
import com.lumera.app.os.RetroLibrary
import com.lumera.app.overlay.GameCapture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.min

/**
 * What a classic game's own screen shows, wherever it stands: the picture chosen for it, else the
 * very one it was left at (Continue is then what is already seen), else the moment found for it, else
 * the last screen kept from it. A game nobody has art of has the owner's own.
 */
@Composable
internal fun rememberGameScene(g: RetroLibrary.Game): ImageBitmap? {
    val context = LocalContext.current
    val found = rememberClassicScene(g)
    GameFaces.changed
    if (GameFaces.has(context, g.name, GameFaces.Slot.Picture)) return found
    val came = RetroLeft.came
    // (the one at the TV's own: another of the household has theirs, [com.lumera.app.os.RetroPeople])
    val me = com.lumera.app.os.RetroPeople.me(context)
    val left = produceState(RetroLeft.known(g)?.picture, g.path, came, me) {
        value = RetroLeft.known(g)?.picture
        if (value == null) value = withContext(Dispatchers.IO) { runCatching { RetroLeft.fromBox(context, g) }.getOrNull() }?.picture
    }.value
    if (left != null || found != null) return left ?: found
    val again = LastKept.changed
    return produceState<ImageBitmap?>(null, g.path, again) {
        value = withContext(Dispatchers.IO) { LastKept.file(context, g.name)?.let { f -> runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull()?.asImageBitmap() } }
    }.value
}

/**
 * The last screen kept from each game nobody has a picture of, as a file as large as such a picture is:
 * made once, and again as another is kept. Never on the main thread.
 */
internal object LastKept {
    var changed by mutableIntStateOf(0)
        private set
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    /** Games looked for with nothing kept from them. */
    private val none = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    private fun dir(context: Context) = File(context.cacheDir, "last-kept")
    private fun to(context: Context, name: String) = File(dir(context), "${GameFaces.slug(GameCapture.key(name))}.jpg")

    fun file(context: Context, name: String): File? {
        val f = to(context, name)
        if (f.length() > 0L) return f
        val key = GameCapture.key(name)
        if (key in none) return null
        val c = GameCapture.list(context, 600).firstOrNull { !it.clip && GameCapture.key(it.game) == key }
        if (c == null) { none += key; return null }
        return f.takeIf { make(context, c, it) }
    }

    private fun make(context: Context, c: GameCapture.Capture, f: File): Boolean = runCatching {
        val whole = CaptureUse.picture(context, c) ?: return false
        val most = if (CaptureUse.isClassic(c.game)) 1280 to 960 else 2560 to 1440
        val k = min(1f, min(most.first / whole.width.toFloat(), most.second / whole.height.toFloat()))
        val pic = if (k >= 1f) whole else Bitmap.createScaledBitmap(whole, (whole.width * k).toInt(), (whole.height * k).toInt(), true)
        f.parentFile?.mkdirs()
        com.lumera.app.data.WholeFile.picture(f, pic, Bitmap.CompressFormat.JPEG, 92)
        Log.i("LastKept", "${c.game}: ${pic.width}x${pic.height}")
        true
    }.getOrDefault(false)

    /** Just kept from a game: its picture where it has no other. Not for the main thread. */
    fun newOne(context: Context, c: GameCapture.Capture) = again(context, c.game)

    /** One of [name]'s screens came or went. Not for the main thread. */
    fun again(context: Context, name: String) {
        none -= GameCapture.key(name)
        // (made when it is asked for: most games have art of their own)
        val stood = to(context, name).delete()
        if (stood) steamFaceChanged(context, name)
        main.post { changed++ }
    }
}
