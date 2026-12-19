package com.lumera.app.os

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Neon Tokyo OS: RetroArch worked from the OS's own game bar, through RetroArch's network
 * commands (plain words over UDP on the box itself: SAVE_STATE, LOAD_STATE, PAUSE_TOGGLE, QUIT).
 * They are on for every game started from Games, whose RetroArch settings ([settings]) turn them
 * on with everything else a console would do by itself: a controller set up the moment it is
 * plugged in, the game saved as it is left and back where it was the next time, a PlayStation's
 * BIOS found among the games sent to the box. Nothing of RetroArch's own settings file changes.
 */
object RetroCommand {
    private const val TAG = "RetroCommand"
    const val PORT = 55355

    /** What RetroArch says it is doing: "PLAYING" or "PAUSED" with the game, else null (no answer). */
    data class Status(val paused: Boolean, val game: String?)

    /** Sends [command]; never on the main thread. */
    fun send(command: String) {
        runCatching {
            DatagramSocket().use { s ->
                val bytes = command.toByteArray()
                s.send(DatagramPacket(bytes, bytes.size, InetAddress.getLoopbackAddress(), PORT))
            }
            Log.i(TAG, "sent $command")
        }.onFailure { Log.w(TAG, "$command: ${it.message}") }
    }

    /** Asks RetroArch what it is doing; null when it doesn't answer in [timeoutMs]. Never on the main thread. */
    fun status(timeoutMs: Int = 350): Status? = runCatching {
        DatagramSocket().use { s ->
            s.soTimeout = timeoutMs
            val ask = "GET_STATUS".toByteArray()
            s.send(DatagramPacket(ask, ask.size, InetAddress.getLoopbackAddress(), PORT))
            val buf = ByteArray(1024)
            val p = DatagramPacket(buf, buf.size)
            s.receive(p)
            parse(String(p.data, 0, p.length).trim())
        }
    }.getOrNull()

    /** "GET_STATUS PAUSED snes,Super Mario World,crc32=…" → paused, the game's name; CONTENTLESS → null. */
    fun parse(answer: String): Status? {
        val words = answer.removePrefix("GET_STATUS").trim()
        val state = words.substringBefore(' ')
        if (state != "PLAYING" && state != "PAUSED") return null
        val game = words.substringAfter(' ', "").split(',').getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        return Status(state == "PAUSED", game)
    }

    // ── The OS's RetroArch settings ──

    private const val FOLDER = "Settings"
    private const val FILE = "neon-retroarch.cfg"

    /** The settings file's path, as RetroArch opens it. */
    val settingsPath: String get() = "${GameDrop.ROOT_PATH}/$FOLDER/$FILE"

    /**
     * The settings a game from Games starts RetroArch with: RetroArch's own file first (its folders,
     * its cores, every choice made in its menu), then the OS's few on top. Kept beside the games
     * sent to the box, so RetroArch (which has the box's all-files access) reads it; written again
     * before each game. Null where it couldn't be written (RetroArch's own file is used then).
     */
    fun settings(context: Context, own: String?): String? {
        val text = settingsText(own)
        val resolver = context.contentResolver
        val relative = "${Environment.DIRECTORY_DOWNLOADS}/${GameDrop.ROOT}/$FOLDER/"
        return runCatching {
            resolver.delete(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                "${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.DISPLAY_NAME} = ?",
                arrayOf(relative, FILE)
            )
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, FILE)
                put(MediaStore.Downloads.RELATIVE_PATH, relative)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("no place")
            resolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } ?: error("no stream")
            settingsPath
        }.onFailure { Log.w(TAG, "settings: ${it.message}") }.getOrNull()
    }

    /** The settings' words ([own]: RetroArch's own file, read first). */
    fun settingsText(own: String?): String = buildString {
        appendLine("# Neon Tokyo OS: RetroArch as a console. Written before each game from Games;")
        appendLine("# RetroArch's own settings are read first, these few go on top.")
        if (!own.isNullOrBlank()) appendLine("#include \"$own\"")
        // (never written back: RetroArch's own file keeps every choice made in its menu)
        appendLine("config_save_on_exit = \"false\"")
        // A controller set up as it is plugged in, by RetroArch's own profiles for each pad
        appendLine("input_autodetect_enable = \"true\"")
        appendLine("input_joypad_driver = \"android\"")
        // RetroArch's own menu on L3 + R3, out of the way: the OS's game bar (the PS or home
        // button) is the menu a player reaches for
        appendLine("input_menu_toggle_gamepad_combo = \"2\"")
        // The OS's bar works the game through these
        appendLine("network_cmd_enable = \"true\"")
        appendLine("network_cmd_port = \"$PORT\"")
        // Left where it was, back where it was: a console's resume
        appendLine("savestate_auto_save = \"true\"")
        appendLine("savestate_auto_load = \"true\"")
        appendLine("savestate_thumbnail_enable = \"true\"")
        // Start-up files from the games sent to the box
        appendLine("system_directory = \"${GameDrop.ROOT_PATH}/${GameDrop.BIOS_FOLDER}\"")
        // The OS says a controller has connected, in its own banner; RetroArch's toasts stay quiet
        appendLine("notification_show_autoconfig = \"false\"")
        appendLine("notification_show_remap_load = \"false\"")
        appendLine("notification_show_config_override_load = \"false\"")
        appendLine("notification_show_set_initial_disk = \"false\"")
        // The whole TV, smoothly
        appendLine("video_fullscreen = \"true\"")
        appendLine("video_vsync = \"true\"")
        appendLine("pause_nonactive = \"false\"")
    }
}
