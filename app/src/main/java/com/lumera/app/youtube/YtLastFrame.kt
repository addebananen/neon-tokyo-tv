package com.lumera.app.youtube

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * Neon Tokyo OS: the picture each video begun here was left on. Continue watching, and Home where it leads
 * with one, show that and not the video's poster: the moment one stopped at is known at a glance, the poster
 * is the same for everyone (critic round 80). Kept beside its place ([LocalResume]) and gone with it.
 */
internal object YtLastFrame {
    private const val WIDE = 1280
    /** A video that plays on gives a new one this seldom; one that is paused or left, at once. */
    private const val EVERY_MS = 45_000L

    /** What stood on the screen as YouTube was left, for its player to come back to. */
    class Shot(val id: String, val atMs: Long, val picture: ImageBitmap)
    @Volatile var shot: Shot? = null

    @Volatile private var app: Context? = null
    @Volatile private var there: Map<String, File>? = null
    val news = MutableStateFlow(0)
    private val files = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var took: Pair<String, Long>? = null
    private var tookAt = 0L

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    private fun dir(c: Context) = File(c.filesDir, "yt_left").apply { mkdirs() }

    /** Which there are, read once; [YtFrames]' way with a guest: theirs are named so. */
    @Synchronized fun ready(): Map<String, File> = there ?: (app?.let { c ->
        val guest = YtGuest.has()
        runCatching { dir(c).listFiles()?.filter { it.name.endsWith(".jpg") && it.name.startsWith("guest_") == guest }?.associateBy { it.name.removePrefix("guest_").removeSuffix(".jpg") } }.getOrNull().orEmpty()
            .also { there = it }
    } ?: emptyMap())

    /** Where the picture of [id] lies; null: none was kept. */
    fun of(id: String): String? = ready()[id]?.let { "file://${it.path}" }

    /** [id] stands at [atMs]: its picture taken, [now] as it is being paused or left, else once in a while. */
    fun note(id: String, atMs: Long, now: Boolean, /** it is YouTube itself that is left: held on to until one is back */ leaving: Boolean = false) {
        val c = app ?: return
        if (!com.lumera.app.os.NeonOs.active || id.length != 11 || YtPlayback.picture.value?.hdr == true) return
        val clock = android.os.SystemClock.elapsedRealtime()
        if (!now && took?.first == id && clock - tookAt < EVERY_MS) return
        if (!leaving && took?.let { it.first == id && kotlin.math.abs(it.second - atMs) < 1_500L } == true) return
        took = id to atMs; tookAt = clock
        main.launch {
            val b = com.lumera.app.youtube.ui.pictureNow(WIDE) ?: return@launch
            if (leaving) shot = Shot(id, atMs, b.asImageBitmap())
            files.launch { keep(c, id, atMs, b) }
        }
    }

    private fun keep(c: Context, id: String, atMs: Long, b: Bitmap) {
        // (a black between two scenes is no picture to know a film by: the one before it stays)
        if (!com.lumera.app.youtube.ui.litEnough(b.width, b.height) { x, y -> b.getPixel(x, y).let { (((it shr 16) and 255) * 3 + ((it shr 8) and 255) * 6 + (it and 255)) / 10 } }) return
        // (let go of while it was on its way, or never kept: a history that is paused has no pictures either)
        if (LocalResume.get(id) == null) return
        val f = File(dir(c), YtGuest.key("$id.jpg"))
        val part = File(f.path + ".part")
        val wrote = runCatching { part.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } && part.renameTo(f) }.getOrDefault(false)
        if (!wrote) { part.delete(); return }
        synchronized(this) {
            val all = ready() + (id to f)
            val old = over(all.mapValues { it.value.lastModified() })
            old.forEach { all[it]?.delete() }
            there = all - old.toSet()
        }
        news.value++
        Log.i("NeonYouTube", "left: $id at ${atMs / 1000} s, its picture kept, ${b.width}x${b.height}, ${f.length() / 1024} kB, ${ready().size} there")
    }

    /** As many as Continue watching ever shows, and some: the oldest go. */
    internal const val MOST = 40
    internal fun over(times: Map<String, Long>): List<String> = times.entries.sortedByDescending { it.value }.drop(MOST).map { it.key }

    @Synchronized fun forget(id: String) {
        val f = ready()[id] ?: return
        there = ready() - id
        files.launch { runCatching { f.delete() } }
        news.value++
    }

    /** The history let go of. */
    @Synchronized fun clear() {
        val all = ready().values.toList()
        there = emptyMap(); shot = null; took = null
        files.launch { all.forEach { runCatching { it.delete() } } }
        news.value++
    }

    /** Someone else has the TV: theirs, and a guest's gone with the guest. */
    @Synchronized fun turned() {
        there = null; shot = null; took = null
        if (!YtGuest.has()) app?.let { c -> files.launch { runCatching { dir(c).listFiles()?.filter { it.name.startsWith("guest_") }?.forEach { it.delete() } } } }
        news.value++
    }
}
