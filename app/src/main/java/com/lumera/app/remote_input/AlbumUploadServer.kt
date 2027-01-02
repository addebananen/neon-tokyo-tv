package com.lumera.app.remote_input

import android.content.Context
import com.lumera.app.R
import com.lumera.app.album.AlbumStore
import com.lumera.app.album.Photo
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Takes pictures for the album from a phone on the same network: the page behind the QR code on the
 * album's page picks any number of them and sends each as the very file it is, two at a time. Nothing
 * is made smaller or cut on the way. The address starts with a random [token] only the code carries.
 */
internal class AlbumUploadServer(port: Int, private val context: Context, private val token: String, private val listener: Listener) : NanoHTTPD(port) {
    /** Called from the server's own threads. */
    interface Listener {
        fun onPhone()
        /** [key]: the one its small copy came under ([onSmall]), or null. */
        fun onPicture(photo: Photo, twice: Boolean, key: String?)
        /** What the phone is about to send, as a small copy of its own making: on the table long before the picture itself is here. */
        fun onSmall(key: String, small: android.graphics.Bitmap)
        /** The one under [key] isn't coming. */
        fun onNot(key: String)
        /** One that was sent is on Home now, asked for on the phone. */
        fun onHome(photo: Photo)
        /** The phone has sent all it had. */
        fun onDone()
        /** How many the phone still has to send. */
        fun onLeft(left: Int)
    }

    private val now = java.util.concurrent.atomic.AtomicInteger()
    /** A picture is on its way in this very moment. */
    val taking: Boolean get() = now.get() > 0

    private val base = "/$token"
    private val page: String by lazy { context.assets.open("album_upload.html").bufferedReader().use { it.readText() }.replace("{{BASE}}", base) }

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        if (uri == "/ping") return DisconnectBanner.pingResponse()
        if (uri != base && !uri.startsWith("$base/")) return refuse(Response.Status.NOT_FOUND, "Not found")
        return when (uri.removePrefix(base)) {
            "", "/" -> { listener.onPhone(); newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page).apply { addHeader("Cache-Control", "no-store") } }
            "/status" -> { if (session.queryParameterString?.contains("done") == true) { listener.onLeft(0); listener.onDone() }; json("{\"count\":${AlbumStore.photos.value.size},\"most\":${AlbumStore.MOST}}") }
            "/photo" -> if (session.method == Method.POST) try { now.incrementAndGet(); take(session) } catch (e: Exception) {
                // (the phone always hears how it went, and tries that picture again)
                android.util.Log.w("AlbumUpload", "a picture couldn't be taken in", e)
                refuse(Response.Status.INTERNAL_ERROR, "The box couldn't take it in. Try again.")
            } finally { now.decrementAndGet() } else refuse(Response.Status.NOT_FOUND, "Not found")
            "/home" -> if (session.method == Method.POST) home(session) else refuse(Response.Status.NOT_FOUND, "Not found")
            "/words" -> if (session.method == Method.POST) words(session) else refuse(Response.Status.NOT_FOUND, "Not found")
            "/small" -> if (session.method == Method.POST) small(session) else refuse(Response.Status.NOT_FOUND, "Not found")
            "/awake.mp4" -> stream(context.assets.open("dream_video_awake.mp4"), "video/mp4")
            "/hand.ttf" -> stream(context.resources.openRawResource(R.font.caveat_medium), "font/ttf")
            "/outfit-medium.ttf" -> stream(context.resources.openRawResource(R.font.outfit_medium), "font/ttf")
            "/outfit-semibold.ttf" -> stream(context.resources.openRawResource(R.font.outfit_semibold), "font/ttf")
            else -> refuse(Response.Status.NOT_FOUND, "Not found")
        }
    }

    /** One of those the phone has sent, behind Home: answered once it is there. */
    private fun home(session: IHTTPSession): Response {
        // (nothing comes with it, or what comes is read, so the connection can be used again)
        session.headers["content-length"]?.toIntOrNull()?.takeIf { it in 1..1024 }?.let { n -> runCatching { java.io.DataInputStream(session.inputStream).readFully(ByteArray(n)) } }
        val id = session.headers["x-photo"]
        val photo = AlbumStore.photos.value.firstOrNull { it.id == id } ?: return refuse(Response.Status.NOT_FOUND, "It isn't in the album any more.")
        val there = java.util.concurrent.CountDownLatch(1)
        var done = false
        // (one the phone has given up on isn't put up behind its back)
        val off = java.util.concurrent.atomic.AtomicBoolean()
        com.lumera.app.album.AlbumWallpaper.making { try { if (off.compareAndSet(false, true)) done = com.lumera.app.album.AlbumWallpaper.wear(context, photo) } finally { there.countDown() } }
        // (not begun in half a minute: never; begun, it is seen through)
        if (!there.await(30, java.util.concurrent.TimeUnit.SECONDS) && !off.compareAndSet(false, true)) there.await(60, java.util.concurrent.TimeUnit.SECONDS)
        if (!done) return refuse(Response.Status.INTERNAL_ERROR, "It couldn't be put on Home.")
        listener.onHome(photo)
        return json("{\"ok\":true}")
    }

    /** A few words written on the phone on one of those it has sent. */
    private fun words(session: IHTTPSession): Response {
        val size = session.headers["content-length"]?.toIntOrNull() ?: 0
        if (size !in 0..1024) return refuse(Response.Status.BAD_REQUEST, "Too long")
        val bytes = ByteArray(size)
        try { java.io.DataInputStream(session.inputStream).readFully(bytes) } catch (_: IOException) { return refuse(Response.Status.BAD_REQUEST, "It stopped halfway.") }
        val id = session.headers["x-photo"]
        val photo = AlbumStore.photos.value.firstOrNull { it.id == id } ?: return refuse(Response.Status.NOT_FOUND, "It isn't in the album any more.")
        AlbumStore.write(context, photo, String(bytes, Charsets.UTF_8))
        return json("{\"ok\":true}")
    }

    private fun key(session: IHTTPSession): String? = session.headers["x-key"]?.takeIf { it.length in 1..40 }

    private fun small(session: IHTTPSession): Response {
        val key = key(session)
        val size = session.headers["content-length"]?.toIntOrNull() ?: 0
        if (key == null || size !in 1..MOST_SMALL) return refuse(Response.Status.BAD_REQUEST, "Not a small picture")
        val bytes = ByteArray(size)
        try { java.io.DataInputStream(session.inputStream).readFully(bytes) } catch (_: IOException) { return refuse(Response.Status.BAD_REQUEST, "It stopped halfway.") }
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, size, bounds)
        if (bounds.outWidth in 1..800 && bounds.outHeight in 1..800) android.graphics.BitmapFactory.decodeByteArray(bytes, 0, size)?.let { listener.onSmall(key, it) }
        return json("{\"ok\":true}")
    }

    private fun take(session: IHTTPSession): Response {
        val key = key(session)
        session.headers["x-left"]?.toIntOrNull()?.let { listener.onLeft(it.coerceIn(0, 9_999)) }
        return when (val r = PhotoIntake.take(context, session)) {
            is PhotoIntake.Got.In -> {
                listener.onPicture(r.photo, r.twice, key)
                json(if (r.twice) "{\"ok\":true,\"twice\":true,\"id\":\"${r.photo.id}\"}" else "{\"ok\":true,\"id\":\"${r.photo.id}\",\"w\":${r.photo.w},\"h\":${r.photo.h}}")
            }
            is PhotoIntake.Got.No -> { if (!r.again && key != null) listener.onNot(key); refuse(if (r.again) Response.Status.INTERNAL_ERROR else Response.Status.BAD_REQUEST, r.why) }
        }
    }

    private fun json(text: String) = newFixedLengthResponse(Response.Status.OK, "application/json", text).apply { addHeader("Cache-Control", "no-store") }
    // (with its length told: a phone won't play a film that comes without one)
    private fun stream(input: java.io.InputStream, type: String): Response {
        val bytes = input.use { it.readBytes() }
        return newFixedLengthResponse(Response.Status.OK, type, bytes.inputStream(), bytes.size.toLong()).apply { addHeader("Cache-Control", "max-age=86400") }
    }
    // (a body that wasn't read to its end leaves the rest on the connection, so it is closed)
    private fun refuse(status: Response.Status, why: String) = newFixedLengthResponse(status, MIME_PLAINTEXT, why).apply { addHeader("Connection", "close") }

    companion object {
        private const val MOST_SMALL = 200 * 1024

        /** Up on the first free port, and where the phone finds it; null without a network. */
        suspend fun open(context: Context, listener: Listener): Pair<AlbumUploadServer, ServerInfo>? = withContext(Dispatchers.IO) {
            val ip = NetworkUtils.getLocalIpAddress() ?: return@withContext null
            val token = AvatarServerManager.newToken()
            for (port in 8080..8090) {
                val server = AlbumUploadServer(port, context.applicationContext, token, listener)
                if (runCatching { server.start(20_000) }.isSuccess) return@withContext server to ServerInfo(ip, port, "/$token")
            }
            null
        }
    }
}

/**
 * One picture off a phone into the album, whichever page sends it (the album's own, or the phone's
 * remote): the request's body is the file itself, its name in X-Name.
 */
internal object PhotoIntake {
    private const val MOST_BYTES = 80L * 1024 * 1024

    sealed class Got {
        /** In the album ([twice]: it already was). */
        class In(val photo: Photo, val twice: Boolean) : Got()
        /** [again]: it broke off, so the same one may well arrive the next time. */
        class No(val why: String, val again: Boolean = false) : Got()
    }

    fun take(context: Context, session: NanoHTTPD.IHTTPSession): Got {
        val size = session.headers["content-length"]?.toLongOrNull() ?: 0L
        if (size <= 0L) return Got.No("Nothing arrived. Try again.")
        if (size > MOST_BYTES) return Got.No("Over 80 MB, too big for the album.")
        if (!AlbumStore.roomFor(context, size)) return Got.No("The box is out of space.")
        val name = runCatching { java.net.URLDecoder.decode(session.headers["x-name"].orEmpty(), "UTF-8") }.getOrDefault("").take(200)
        val file = AlbumStore.partial(context)
        try {
            val input = session.inputStream
            val buffer = ByteArray(256 * 1024)
            var left = size
            file.outputStream().use { out ->
                while (left > 0) {
                    val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                    if (n < 0) throw IOException("stopped with $left of $size left")
                    out.write(buffer, 0, n)
                    left -= n
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("AlbumUpload", "a picture broke off: ${e.message}")
            file.delete()
            return Got.No("It stopped halfway.", again = true)
        }
        return when (val r = AlbumStore.add(context, file, name, session.headers["x-saved"]?.toLongOrNull() ?: 0L)) {
            is AlbumStore.Added.In -> Got.In(r.photo, false)
            is AlbumStore.Added.Twice -> Got.In(r.photo, true)
            AlbumStore.Added.NotAPicture -> Got.No("The box can't read this kind of picture.")
            AlbumStore.Added.Full -> Got.No("The album is full (${AlbumStore.MOST} pictures).")
        }
    }
}
