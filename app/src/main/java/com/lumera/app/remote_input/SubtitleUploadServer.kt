package com.lumera.app.remote_input

import android.content.Context
import android.os.Handler
import android.os.Looper
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.File
import java.net.BindException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Neon Tokyo OS: the page a phone opens from the code in the player's subtitle menu. It picks a
 * subtitle file (.srt, .vtt, .ass) and sends it here; the player adds it and turns it on. Every
 * address starts with a random [token] only the code carries, as the photo page's does.
 */
class SubtitleUploadServer(
    port: Int,
    private val context: Context,
    private val token: String,
    filmName: String,
    private val listener: Listener
) : NanoHTTPD(port) {

    interface Listener {
        /** The page was opened on a phone; called on the main thread. */
        fun onPhoneConnected() {}

        /** A subtitle file arrived, saved as UTF-8; called on the main thread. */
        fun onSubtitleReceived(file: File, language: String?)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val base = "/$token"
    private val page: String by lazy {
        context.assets.open("subtitle_upload.html").bufferedReader().use { it.readText() }
            .replace("{{BASE}}", base)
            .replace("{{TITLE}}", AvatarUploadServer.escapeHtml(filmName.ifBlank { "this film" }))
    }

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        if (uri == "/ping") return DisconnectBanner.pingResponse()
        if (uri != base && !uri.startsWith("$base/")) return text(Response.Status.NOT_FOUND, "Not found")
        return when (uri.removePrefix(base)) {
            "", "/" -> if (session.method == Method.GET) servePage() else text(Response.Status.NOT_FOUND, "Not found")
            "/subtitle" -> if (session.method == Method.POST) receive(session) else text(Response.Status.NOT_FOUND, "Not found")
            else -> text(Response.Status.NOT_FOUND, "Not found")
        }
    }

    private fun servePage(): Response {
        mainHandler.post { listener.onPhoneConnected() }
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page).apply {
            addHeader("Cache-Control", "no-store")
        }
    }

    private fun receive(session: IHTTPSession): Response = try {
        val length = session.headers["content-length"]?.toLongOrNull() ?: -1L
        when {
            length <= 0L -> text(Response.Status.BAD_REQUEST, "No file arrived. Try again.")
            length > MAX_BYTES -> text(Response.Status.BAD_REQUEST, "That file is too big for subtitles.")
            else -> {
                val bytes = ByteArray(length.toInt())
                DataInputStream(session.inputStream).readFully(bytes)
                val name = session.parameters["name"]?.firstOrNull().orEmpty()
                val words = decode(bytes)
                val ext = subtitleKind(name, words)
                if (ext == null) text(Response.Status.BAD_REQUEST, "That file isn't subtitles. Pick an .srt, .vtt or .ass file.")
                else {
                    val dir = File(context.cacheDir, "phone-subtitles").apply { mkdirs() }
                    // (only the newest few: each is a film's worth of words)
                    dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { it.delete() }
                    val file = File(dir, "phone-${System.currentTimeMillis()}.$ext")
                    file.writeText(words, Charsets.UTF_8)
                    val language = languageOf(name)
                    android.util.Log.i("NeonSubs", "phone subtitle: ${bytes.size} bytes, $ext, ${language ?: "no language"}")
                    mainHandler.post { listener.onSubtitleReceived(file, language) }
                    text(Response.Status.OK, "OK")
                }
            }
        }
    } catch (e: Exception) {
        android.util.Log.w("NeonSubs", "phone subtitle failed", e)
        text(Response.Status.INTERNAL_ERROR, "The TV couldn't take that file. Try again.")
    }

    private fun text(status: Response.Status, body: String): Response =
        newFixedLengthResponse(status, "text/plain; charset=utf-8", body).apply { addHeader("Cache-Control", "no-store") }

    companion object {
        private const val MAX_BYTES = 4L * 1024 * 1024

        /** The file's words: UTF-8 (with or without its mark) when it is, else Windows-1252, as most older .srt files are. */
        internal fun decode(bytes: ByteArray): String {
            val start = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0
            if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            return try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, start, bytes.size - start))
                    .toString()
            } catch (e: CharacterCodingException) {
                String(bytes, start, bytes.size - start, Charset.forName("windows-1252"))
            }
        }

        /** "srt", "vtt" or "ass" by the file's name, else by what it holds; null when it isn't subtitles. */
        internal fun subtitleKind(name: String, words: String): String? {
            val head = words.trimStart().take(400)
            return when {
                head.startsWith("WEBVTT") -> "vtt"
                head.contains("[Script Info]", ignoreCase = true) -> "ass"
                Regex("\\d{1,2}:\\d{2}:\\d{2}[,.]\\d{1,3}\\s*-->").containsMatchIn(words.take(4000)) ->
                    if (name.endsWith(".vtt", true)) "vtt" else "srt"
                else -> null
            }
        }

        /** The language a file's name gives ("Dune.2021.sv.srt", "Dune Swedish.srt"), as a code; null when it gives none. */
        internal fun languageOf(name: String): String? {
            val stem = name.lowercase().substringBeforeLast('.')
            val words = Regex("[a-z]+").findAll(stem).map { it.value }.toSet()
            // (a code only as the name's last part, "Dune.sv": "Say No" is not Norwegian)
            val code = Regex("[._-]([a-z]{2,3})$").find(stem)?.groupValues?.get(1)
            fun said(vararg w: String) = w.any { it in words }
            return when {
                said("swedish", "svenska") || code == "sv" || code == "swe" -> "sv"
                said("english") || code == "en" || code == "eng" -> "en"
                said("norwegian", "norsk") || code == "no" || code == "nor" || code == "nb" -> "no"
                said("danish", "dansk") || code == "da" || code == "dan" -> "da"
                said("finnish", "suomi") || code == "fi" || code == "fin" -> "fi"
                else -> null
            }
        }
    }
}

/** Runs one [SubtitleUploadServer] at a time for the player, on the first free port from 8095. */
class PhoneSubtitles {
    @Volatile
    private var server: SubtitleUploadServer? = null

    // Set once the film is left, so a server that finishes starting after that stops right away
    @Volatile
    private var closed = false

    val running: Boolean get() = server != null

    /** Starts the server (or keeps the one running); returns where the phone finds it, or null without a network. */
    suspend fun start(context: Context, filmName: String, listener: SubtitleUploadServer.Listener): ServerInfo? {
        closed = false
        return serve(context, filmName, listener)
    }

    private suspend fun serve(context: Context, filmName: String, listener: SubtitleUploadServer.Listener): ServerInfo? = withContext(Dispatchers.IO) {
        val ip = NetworkUtils.getLocalIpAddress() ?: return@withContext null
        val token = AvatarServerManager.newToken()
        for (port in 8095..8105) {
            try {
                val s = SubtitleUploadServer(port, context.applicationContext, token, filmName, listener)
                s.start()
                // (one at a time: the one before it, or one asked for twice, goes)
                val before = server
                server = s
                runCatching { before?.stop() }
                if (closed) {
                    stop()
                    return@withContext null
                }
                return@withContext ServerInfo(ip, port, "/$token")
            } catch (e: BindException) {
                continue
            } catch (e: Exception) {
                continue
            }
        }
        null
    }

    /** Stops it, after [graceMs] so the phone hears its file arrived. */
    fun stop(graceMs: Long = 0L) {
        closed = true
        val running = server ?: return
        server = null
        if (graceMs <= 0L) runCatching { running.stop() } else Handler(Looper.getMainLooper()).postDelayed({ runCatching { running.stop() } }, graceMs)
    }
}
