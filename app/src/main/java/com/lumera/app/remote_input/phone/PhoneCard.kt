package com.lumera.app.remote_input.phone

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.gson.JsonObject
import com.lumera.app.launcher.Track
import java.io.ByteArrayOutputStream
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Neon Tokyo OS: what a paired phone shows on its lock screen while the TV plays (phone/: the Neon
 * Remote apps, and the page itself): the title, the channel or the series, where it is, and the
 * film's picture or the video's thumbnail as large as the phone can lay it behind the card.
 *
 * The phone holds one thin line, /api/card, that says only this and only when it changed: it stays
 * open while the phone lies on the table, so it does not count as a phone with the remote open.
 */
internal object PhoneCard {
    private const val TAG = "PhoneCard"
    /** Its pictures' longest side: a phone's card is about 1100 px wide. */
    private const val WIDE = 1280

    /** What the lock screens show of [t], or null for what has a card of its own on the phone already. */
    fun shows(t: Track?): Boolean = t != null && t.title.isNotBlank() && !t.packageName.startsWith("com.spotify.")

    /** "film", "youtube" or "app": which of the TV's players it is. */
    fun kind(t: Track, own: String): String = when {
        t.packageName != own -> "app"
        t.tag?.contains("neon-film") == true -> "film"
        t.tag?.contains("neon-youtube") == true -> "youtube"
        else -> "app"
    }

    /** A word for the picture of [t]: another picture, another word, so a phone keeps the one it has. */
    fun artId(t: Track): String? {
        if (t.artUri == null && t.art == null) return null
        // (the cover comes a moment after the title: then the word changes, and the phone asks again)
        return Integer.toHexString("${t.packageName}|${t.title}|${t.artist}|${t.artUri}|${t.artUri == null && t.art != null}".hashCode())
    }

    /** The last picture made, by its word. */
    @Volatile private var kept: Pair<String, ByteArray>? = null

    /** What a phone was last told of: it may ask for that picture just after its line went quiet, when nobody listens to the players. */
    @Volatile private var told: Track? = null

    fun told(t: Track) { told = t }

    /** The picture of what plays, as a JPEG, if it still is the one called [id]. Blocks: never on the main thread. */
    fun art(context: Context, now: Track?, id: String?): ByteArray? {
        val t = now?.takeIf { id == null || artId(it) == id } ?: told ?: return null
        val word = artId(t) ?: return null
        if (id != null && id != word) return null
        kept?.let { (k, bytes) -> if (k == word) return bytes }
        synchronized(this) {
            kept?.let { (k, bytes) -> if (k == word) return bytes }
            val from = t.artUri?.let(::larger).orEmpty()
            val whole = from.firstNotNullOfOrNull { load(context, it) }
            val bitmap = whole ?: t.art ?: return null
            val bytes = runCatching {
                ByteArrayOutputStream(160_000).also { trimmed(bitmap).compress(Bitmap.CompressFormat.JPEG, 84, it) }.toByteArray()
            }.onFailure { Log.w(TAG, "no picture", it) }.getOrNull() ?: return null
            Log.i(TAG, "picture $word: ${bitmap.width}x${bitmap.height}, ${bytes.size / 1024} kB${if (whole == null) ", the small one" else ""}")
            // (the small one only until the large one can be had: asked for again next time)
            if (whole != null || t.artUri == null) kept = word to bytes
            return bytes
        }
    }

    /**
     * [url] and, before it, the same picture larger where it is known to lie: YouTube's small
     * thumbnail is 480x360 with black bars above and below, its large one is the video's own frame.
     */
    fun larger(url: String): List<String> {
        val m = Regex("^(https://i\\d?\\.ytimg\\.com/vi(?:_webp)?/[A-Za-z0-9_-]{6,20})/(?:hq|mq|sd)?default\\.jpg.*$").find(url) ?: return listOf(url)
        return listOf("${m.groupValues[1]}/maxresdefault.jpg", "${m.groupValues[1]}/hq720.jpg", url)
    }

    private fun load(context: Context, url: String): Bitmap? = runCatching {
        runBlocking {
            withTimeoutOrNull(5_000) {
                // (the app's own loader: a poster host the home network can't reach has its stand-in there)
                val r = coil.Coil.imageLoader(context).execute(
                    coil.request.ImageRequest.Builder(context).data(url).size(WIDE, WIDE).allowHardware(false)
                        .memoryCachePolicy(coil.request.CachePolicy.DISABLED).build()
                )
                (r.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
            }
        }
    }.getOrNull()

    /** YouTube's 4:3 thumbnails without their black bars; everything else as it is, no larger than it is. */
    private fun trimmed(b: Bitmap): Bitmap {
        if (b.width * 3 != b.height * 4 || b.width > 640) return b
        val h = b.width * 9 / 16
        return Bitmap.createBitmap(b, 0, (b.height - h) / 2, b.width, h)
    }

    /**
     * The box's proof that it is the one the phone paired with: the phone sends a word it just made
     * up, the box answers with that word signed with the key only the two of them have. So a phone
     * never says its key to a stranger's device that happens to have the same address elsewhere.
     */
    fun proof(token: String, asked: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(token.toByteArray(), "HmacSHA256")) }
        return mac.doFinal("neon-card:$asked".toByteArray()).joinToString("") { "%02x".format(it) }
    }

    /** What changed between two cards, the position running on as it should left out. */
    fun same(a: JsonObject?, b: JsonObject, passedMs: Long): Boolean {
        if (a == null) return false
        fun rest(o: JsonObject) = o.deepCopy().apply { getAsJsonObject("playing")?.remove("position") }
        if (rest(a) != rest(b)) return false
        val was = a.getAsJsonObject("playing") ?: return true
        val now = b.getAsJsonObject("playing") ?: return true
        val due = was.get("position").asLong + (passedMs * was.get("speed").asFloat).toLong()
        return kotlin.math.abs(now.get("position").asLong - due) < 1_500
    }
}
