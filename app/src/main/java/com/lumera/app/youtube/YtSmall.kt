package com.lumera.app.youtube

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Neon Tokyo OS: what Home's first cards look like, a thumbnail of each a stamp large, kept beside the page
 * itself ([KeptPages]) and read with it. A new process has no picture in memory, so Home came up as four
 * flat plates with names under them until each had been opened from the disk (critic round 79, whole-OS
 * rounds 67 and 69). A stamp drawn large is the picture out of focus, and the sharp one comes in over it.
 *
 * Also which frame of each video words can stand over, so what leads Home has its picture at once.
 */
internal object YtSmall {
    private const val FILE = "small.bin"
    private const val VERSION = 1
    /** A stamp's width; its height follows the card's shape. */
    private const val WIDE = 96
    /** As many as the first screens of Home hold, some 1.5 kB each. */
    private const val MOST = 90
    private const val A_ROW = 7

    private val stamps = ConcurrentHashMap<String, ImageBitmap>()
    /** The same as they lie in the file: one more card is one more picture read, not all ninety again. */
    private val packed = ConcurrentHashMap<String, ByteArray>()
    private val frames = ConcurrentHashMap<String, String>()
    /** What the file holds, in order: an unchanged Home is not written again. */
    @Volatile private var held: List<String> = emptyList()

    /** The stamp of [id], null where none was kept. */
    fun of(id: String): ImageBitmap? = stamps[id]

    /** The frame [id] is known by from before ("": it has none), null: not known. */
    fun frame(key: String): String? = frames[key]
    fun noteFrame(key: String, url: String) { if (frames.size < 400) frames[key] = url }

    /** [lead|id]: the frame a lead stands on, beside its card's own picture. */
    fun leadKey(id: String) = "lead|$id"

    private fun file(dir: File) = File(dir, FILE)

    /** With the page, on its worker. */
    fun read(dir: File) {
        if (stamps.isNotEmpty()) return
        val f = file(dir).takeIf { it.isFile } ?: return
        runCatching {
            DataInputStream(f.inputStream().buffered(32 * 1024)).use { s ->
                if (s.readInt() != VERSION) return
                repeat(s.readInt().coerceIn(0, 400)) { frames[s.readUTF()] = s.readUTF() }
                val all = ArrayList<String>()
                repeat(s.readInt().coerceIn(0, MOST)) {
                    val id = s.readUTF()
                    val b = ByteArray(s.readInt().coerceIn(0, 64 * 1024)).also { s.readFully(it) }
                    BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 })?.let { stamps[id] = it.asImageBitmap(); packed[id] = b; all += id }
                }
                held = all
            }
            Log.i("NeonYouTube", "home's pictures ready from disk: ${stamps.size} small ones, ${frames.size} frames known")
        }.onFailure { Log.w("NeonYouTube", "home's small pictures unreadable", it) }
    }

    /** What [page] would open on, in the order one sees it: its first rows before the ones further down. */
    fun wanted(page: KeptPages.Page): List<YtVideo> {
        val rows = (listOf("resume", "subs", "live", "because1", "because2").mapNotNull { page.extras[it] } + page.rows)
        return rows.flatMap { r -> r.items.take(A_ROW) }.filter { it.id.isNotBlank() && !it.thumb.isNullOrBlank() }.distinctBy { it.id }.take(MOST - 2)
    }

    /** The stamps of [page]'s cards, from what the box already has of them: nothing is fetched for it but the first two rows'. */
    suspend fun keep(context: Context, dir: File, page: KeptPages.Page, lead: YtVideo?, /** the first rows as they are laid out now */ first: List<YtVideo> = emptyList()) {
        val cards = (first.filter { it.id.isNotBlank() && !it.thumb.isNullOrBlank() } + wanted(page)).distinctBy { it.id }.take(MOST - 2)
        val keys = cards.map { it.id } + listOfNotNull(lead?.let { leadKey(it.id) })
        if (keys == held || cards.isEmpty()) return
        val loader = coil.Coil.imageLoader(context)
        suspend fun stamp(url: String, fetch: Boolean = false): Bitmap? = runCatching {
            val r = loader.execute(coil.request.ImageRequest.Builder(context).data(url).size(WIDE, WIDE * 9 / 16).scale(coil.size.Scale.FILL).allowHardware(false)
                .networkCachePolicy(if (fetch) coil.request.CachePolicy.ENABLED else coil.request.CachePolicy.DISABLED).memoryCachePolicy(coil.request.CachePolicy.DISABLED).build())
            ((r as? coil.request.SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                // (YouTube's grey "no picture" is no picture)
                ?.takeIf { !(it.width == 120 && it.height == 90) }
        }.getOrNull()
        val got = ArrayList<Pair<String, ByteArray>>()
        fun take(key: String, b: Bitmap?) {
            if (b == null) return
            val bytes = ByteArrayOutputStream(2_048).also { o ->
                @Suppress("DEPRECATION")
                b.compress(if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP, 62, o)
            }.toByteArray()
            got += key to bytes
            packed[key] = bytes
            stamps[key] = b.copy(Bitmap.Config.RGB_565, false)?.asImageBitmap() ?: return
        }
        lead?.let { l -> frames["${l.id}|large"]?.takeIf { it.isNotEmpty() }?.let { take(leadKey(l.id), stamp(it)) } }
        var fresh = got.size
        // (what Home opens on is never an empty plate: kept before its pictures had come, it was; walk 1191)
        val seen = (first + page.rows.take(2).flatMap { it.items.take(5) }).map { it.id }.toSet()
        // (those one is in the middle of stand on the picture they were left on, another each time: [YtLastFrame])
        val begun = page.extras["resume"]?.items.orEmpty().mapNotNull { v -> YtLastFrame.of(v.id)?.let { v.id to it } }.toMap()
        cards.forEach { v -> val own = begun[v.id]; if (own != null) { val b4 = packed[v.id]; take(v.id, stamp(own)); if (b4 == null || got.lastOrNull()?.second?.contentEquals(b4) != true) fresh++; return@forEach }; val was = packed[v.id]?.takeIf { stamps.containsKey(v.id) }; if (was != null) got += v.id to was else { take(v.id, stamp(v.thumb!!, v.id in seen)); if (got.lastOrNull()?.first == v.id) fresh++ } }
        if (got.size < minOf(4, cards.size) || (fresh == 0 && got.map { it.first } == held)) return
        // (only what the page still shows stays in memory)
        val now = got.map { it.first }.toSet()
        stamps.keys.retainAll(now); packed.keys.retainAll(now)
        runCatching {
            dir.mkdirs()
            val part = File(dir, "$FILE.part")
            val known = frames.entries.map { it.key to it.value }.let { l -> l.filter { it.first.substringBefore('|') in now } + l.filter { it.first.substringBefore('|') !in now } }.take(200)
            DataOutputStream(part.outputStream().buffered(32 * 1024)).use { s ->
                s.writeInt(VERSION)
                s.writeInt(known.size); known.forEach { (k, u) -> s.writeUTF(k); s.writeUTF(u) }
                s.writeInt(got.size); got.forEach { (k, b) -> s.writeUTF(k); s.writeInt(b.size); s.write(b) }
            }
            val f = file(dir)
            if (!part.renameTo(f)) { f.delete(); part.renameTo(f) }
            // (one whose picture had not come yet is looked for again at the next writing)
            held = got.map { it.first }
            Log.i("NeonYouTube", "home's pictures kept small: ${got.size} of ${keys.size}, $fresh of them new, ${first.count { v -> got.any { it.first == v.id } }} of ${first.size} first, ${f.length() / 1024} kB")
        }.onFailure { Log.w("NeonYouTube", "home's small pictures not kept", it) }
    }

    fun clear() { stamps.clear(); packed.clear(); frames.clear(); held = emptyList() }
}
