package com.lumera.app.overlay

import android.accessibilityservice.AccessibilityService
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.Display
import androidx.annotation.RequiresApi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Neon Tokyo OS: a game's screen kept as a picture, from the game bar (Create on a DualSense,
 * Select on other pads), as a console's capture button keeps one. The whole screen at its own
 * size, saved with the box's other pictures under Pictures/Neon Tokyo and named for the game and
 * the moment; the Games tab shows the newest under Captures.
 *
 * A game behind copy protection (a film service, mostly) comes out black: then nothing is kept.
 */
internal object GameCapture {
    private const val TAG = "GameCapture"

    /** Where the pictures go, with the box's other pictures. */
    const val FOLDER = "Pictures/Neon Tokyo"

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "game-capture").apply { isDaemon = true } }

    /** A kept picture (or a clip, [videoMs] long): where it is, the game it is of, and when. */
    data class Capture(val uri: Uri, val game: String, val at: Long, val videoMs: Long = 0L) {
        val clip: Boolean get() = videoMs > 0L
    }

    /** Takes the screen as it is now; [done] runs on the main thread with the picture, or null. */
    fun take(service: AccessibilityService, game: String, done: (Uri?) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) return done(null)
        // (asked from the worker, so a slow answer never holds the game menu's own keys)
        worker.execute {
            runCatching { shoot(service, game, done = done) }.onFailure {
                Log.w(TAG, "No capture: ${it.javaClass.simpleName}")
                main.post { done(null) }
            }
        }
    }

    @RequiresApi(30)
    private fun shoot(service: AccessibilityService, game: String, again: Boolean = true, done: (Uri?) -> Unit) {
        service.takeScreenshot(Display.DEFAULT_DISPLAY, worker, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(shot: AccessibilityService.ScreenshotResult) {
                val buffer = shot.hardwareBuffer
                val uri = try {
                    val hardware = Bitmap.wrapHardwareBuffer(buffer, shot.colorSpace)
                    val soft = hardware?.copy(Bitmap.Config.ARGB_8888, false)
                    hardware?.recycle()
                    // (an emulator's picture is never protected: its true fade to black is kept as it is,
                    // never said to be "kept to itself"; function critic 13)
                    val emulated = com.lumera.app.os.OsGames.inFront?.let { com.lumera.app.os.OsGames.serviceOf(it)?.name == "RetroArch" || it == com.lumera.app.os.RetroLibrary.DOLPHIN } == true
                    soft?.let { pic -> (if (!emulated && black(pic)) null else save(service, pic, game)).also { pic.recycle() } }
                        // (into the album too, where that was asked for on the captures' wall)
                        ?.also { runCatching { com.lumera.app.launcher.CaptureUse.newOne(service, Capture(it, game, System.currentTimeMillis())) } }
                } catch (e: Throwable) {
                    Log.w(TAG, "Capture failed: ${e.javaClass.simpleName}")
                    null
                } finally {
                    buffer.close()
                }
                Log.i(TAG, if (uri != null) "kept $game" else "nothing kept of $game")
                main.post { done(uri) }
            }

            override fun onFailure(errorCode: Int) {
                Log.i(TAG, "No capture, code $errorCode")
                // (busy for a moment, as when another was taken just before: once more. A game that
                // keeps its picture to itself says so at once)
                val may = again && errorCode != AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS && errorCode != 6
                if (may) main.postDelayed({ worker.execute { runCatching { shoot(service, game, again = false, done = done) }.onFailure { main.post { done(null) } } } }, 450)
                else main.post { done(null) }
            }
        })
    }

    /**
     * Black through and through, as a protected picture comes out (a few points across it are
     * enough): pure black only, so a dark cave or a night scene is kept (function critic 12 found
     * dark frames thrown away as "protected").
     */
    private fun black(pic: Bitmap): Boolean {
        for (y in 1..7) for (x in 1..11) {
            val c = pic.getPixel(pic.width * x / 12, pic.height * y / 8)
            if (((c shr 16) and 255) + ((c shr 8) and 255) + (c and 255) > 0) return false
        }
        return true
    }

    @RequiresApi(30)
    internal fun save(context: Context, pic: Bitmap, game: String, at: Long = System.currentTimeMillis()): Uri? {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date(at))
        val clean = clean(game)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$clean $stamp.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, FOLDER)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            // (false: the box has no room left for it, and half a picture is none)
            val whole = resolver.openOutputStream(uri)?.use { pic.compress(Bitmap.CompressFormat.JPEG, 93, it) } ?: error("no stream")
            if (!whole) error("not written")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            uri
        }.getOrElse {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    /** Deletes a picture kept here (the box's own file: no permission asked); true when it went. */
    fun delete(context: Context, uri: Uri): Boolean =
        runCatching { context.contentResolver.delete(uri, null, null) > 0 }
            .onFailure { Log.w(TAG, "Not deleted: ${it.javaClass.simpleName}") }
            .getOrDefault(false)

    /** The moment in a kept file's name ("Game 2026-12-18 21.04.33"), or null. */
    internal fun stampOf(name: String): Long? = STAMP.find(name)?.let { m ->
        runCatching { SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).parse(m.groupValues[1])?.time }.getOrNull()
    }
    private val STAMP = Regex("\\s(\\d{4}-\\d{2}-\\d{2} \\d{2}\\.\\d{2}\\.\\d{2})$")

    /** [game] as it can stand in a file's name. */
    private fun clean(game: String) = game.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifBlank { "Screen" }

    /**
     * [game] as a capture's name is compared with a game's: a colon and the like can't stand in a
     * file's name, so "NieR: Automata" comes back from one as "NieR  Automata".
     */
    internal fun key(game: String): String = clean(game).lowercase().replace(Regex("\\s+"), " ")

    /** The newest pictures kept here, newest first (the box's own: they need no permission to read). */
    fun list(context: Context, max: Int = 12): List<Capture> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        return runCatching {
            val out = ArrayList<Capture>()
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED),
                "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
                arrayOf("$FOLDER%"),
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { c ->
                while (c.moveToNext() && out.size < max) {
                    val id = c.getLong(0)
                    val name = c.getString(1).orEmpty().substringBeforeLast('.')
                    // "Game 2026-12-18 21.04.33": the game is the name before its date
                    val game = name.replace(Regex("\\s\\d{4}-\\d{2}-\\d{2} \\d{2}\\.\\d{2}\\.\\d{2}$"), "").ifBlank { "Screen" }
                    out += Capture(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), game, stampOf(name) ?: (c.getLong(2) * 1000L))
                }
            }
            out
        }.getOrDefault(emptyList())
    }
}
