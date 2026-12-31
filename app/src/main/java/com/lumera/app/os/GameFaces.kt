package com.lumera.app.os

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

/**
 * Neon Tokyo OS: a game in a picture of one's own. Either of the two a game has can be changed, its
 * wide picture (behind it in its channel, the game view and on its card) and its cover, for a
 * screen kept from it or a photo out of the album. Chosen once and used wherever the game stands;
 * its own come back the moment one's own is taken off. Kept by the game's name, as captures are, so
 * it outlives the game being sent again. Nothing here leaves the box.
 */
internal object GameFaces {
    private const val TAG = "GameFaces"
    private const val PREFS = "neon_game_faces"

    enum class Slot(val key: String) { Picture("picture"), Cover("cover") }

    /** Bumped at each change, for what shows whether one is worn. */
    var changed by mutableIntStateOf(0)
        private set

    @Volatile private var kept: Set<String>? = null

    private fun dir(context: Context) = File(context.applicationContext.filesDir, "game_faces")
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** A name as a file's: letters and digits, and its own number, so two names never share one. */
    internal fun slug(name: String): String {
        val plain = name.trim().lowercase()
        val short = plain.map { if (it.isLetterOrDigit() && it.code < 128) it else '-' }.joinToString("").replace(Regex("-+"), "-").trim('-').take(40)
        return "$short-${plain.hashCode().toUInt().toString(36)}"
    }

    private fun fileName(name: String, slot: Slot) = "${slug(name)}.${slot.key}.jpg"

    /** Whether [name] wears one of one's own in [slot]; from memory after the first look. */
    fun has(context: Context, name: String, slot: Slot): Boolean {
        val all = kept ?: synchronized(this) { kept ?: dir(context).list().orEmpty().toSet().also { kept = it } }
        return fileName(name, slot) in all
    }

    fun file(context: Context, name: String, slot: Slot): File? =
        if (has(context, name, slot)) File(dir(context), fileName(name, slot)) else null

    /** [name]'s own picture in [slot], or null. Not for the main thread. */
    fun read(context: Context, name: String, slot: Slot): ImageBitmap? {
        val f = file(context, name, slot) ?: return null
        return runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull()?.asImageBitmap()
    }

    /** What [name]'s own picture in [slot] was made from (a capture's address, a photo's id), or null. */
    fun from(context: Context, name: String, slot: Slot): String? =
        if (has(context, name, slot)) prefs(context).getString("${slug(name)}.${slot.key}", null) else null

    private fun before(context: Context, name: String, slot: Slot) = File(dir(context), "${slug(name)}.${slot.key}.before")

    /**
     * [pic] is [name]'s from now on. [lent]: put on from a capture's own page, where one press more
     * takes it off again; what was worn before the first such stands by for [giveBack]. Not for the
     * main thread.
     */
    fun put(context: Context, name: String, slot: Slot, pic: Bitmap, from: String, lent: Boolean = false): Boolean {
        val out = File(dir(context).apply { mkdirs() }, fileName(name, slot))
        val key = "${slug(name)}.${slot.key}"
        val was = from(context, name, slot)
        val stood = before(context, name, slot)
        if (!lent) { stood.delete(); prefs(context).edit().remove("$key.lent").remove("$key.before").apply() }
        else if (prefs(context).getString("$key.lent", null).let { it == null || it != was }) {
            stood.delete()
            if (was != null && out.length() > 0L) {
                // (no room to keep it: then it stays on, rather than being lost)
                if (runCatching { out.copyTo(stood, overwrite = true).length() == out.length() }.getOrDefault(false).not()) { stood.delete(); return false }
                prefs(context).edit().putString("$key.before", was).apply()
            } else prefs(context).edit().remove("$key.before").apply()
        }
        val ok = runCatching { com.lumera.app.data.WholeFile.picture(out, pic, Bitmap.CompressFormat.JPEG, 94); out.length() > 0L }.getOrDefault(false)
        if (!ok) return false
        prefs(context).edit().putString(key, from).apply { if (lent) putString("$key.lent", from) }.apply()
        kept = dir(context).list().orEmpty().toSet()
        Log.i(TAG, "$name: ${slot.key} of one's own (${pic.width}x${pic.height})")
        tell(context, name)
        return true
    }

    /** What [name] wore before a capture was lent to it: one of one's own, else its own. Not for the main thread. */
    fun giveBack(context: Context, name: String, slot: Slot) {
        val key = "${slug(name)}.${slot.key}"
        val stood = before(context, name, slot)
        val from = prefs(context).getString("$key.before", null)
        if (from == null || stood.length() <= 0L || !stood.renameTo(File(dir(context), fileName(name, slot)))) return clear(context, name, slot)
        prefs(context).edit().putString(key, from).remove("$key.lent").remove("$key.before").apply()
        Log.i(TAG, "$name: ${slot.key} as it was before")
        tell(context, name)
    }

    /** [name]'s own again. Not for the main thread. */
    fun clear(context: Context, name: String, slot: Slot) {
        val key = "${slug(name)}.${slot.key}"
        File(dir(context), fileName(name, slot)).delete()
        before(context, name, slot).delete()
        prefs(context).edit().remove(key).remove("$key.lent").remove("$key.before").apply()
        kept = dir(context).list().orEmpty().toSet()
        Log.i(TAG, "$name: its own ${slot.key} again")
        tell(context, name)
    }

    /** Every place that keeps the game's pictures in memory reads them again, then those shown change once. */
    private fun tell(context: Context, name: String) {
        RetroLibrary.faceChanged(context, name)
        com.lumera.app.launcher.steamFaceChanged(context, name)
        android.os.Handler(android.os.Looper.getMainLooper()).post { changed++; RetroLibrary.artAgain(); SteamArt.again() }
    }
}
