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

    /** What RetroArch says it is doing: "PLAYING" or "PAUSED" with the game and its console (or the player's name), else null (no answer). */
    data class Status(val paused: Boolean, val game: String?, val system: String? = null)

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

    /**
     * The keys that put RetroArch's slot in use on [slot] wherever it stands: down to its floor,
     * -1, where STATE_SLOT_MINUS stops, then up (RetroArch 1.22 has no command that saves into a
     * slot by its number, and it sets the slot again as each game loads). The OS starts each game
     * on slot 0 and asks for 0-3, so [floorSteps] is well past any slot it ever leaves it on.
     */
    fun slotKeys(slot: Int, floorSteps: Int = 12): List<String> =
        List(floorSteps) { "STATE_SLOT_MINUS" } + List(slot.coerceAtLeast(-1) + 1) { "STATE_SLOT_PLUS" }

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
        // (all between the console and the checksum: "Legend of Zelda, The" has a comma of its own)
        val game = words.substringAfter(' ', "").substringAfter(',', "").substringBeforeLast(",crc32=").trim().takeIf { it.isNotEmpty() }
        val system = words.substringAfter(' ', "").substringBefore(',', "").trim().takeIf { it.isNotEmpty() }
        return Status(state == "PAUSED", game, system)
    }

    /** RetroArch's names for consoles (libretro's core info) and the box's consoles each may be. */
    private val SYSTEMS = mapOf(
        "nes" to setOf("NES", "Famicom Disk"),
        "super_nes" to setOf("SNES"),
        "game_boy" to setOf("Game Boy", "GB Color"),
        "game_boy_advance" to setOf("GBA", "Game Boy", "GB Color"),
        "nintendo_64" to setOf("N64"),
        "nintendo_ds" to setOf("DS"),
        "mega_drive" to setOf("Mega Drive", "Master System", "Game Gear", "Mega-CD", "32X"),
        "playstation" to setOf("PlayStation"),
        "pc_engine" to setOf("PC Engine")
    )

    /**
     * Whether RetroArch's [system] is [console]: by libretro's name for it, or by the name of the
     * player the box has for it (where RetroArch has no info file for a player it says the player's
     * own name, "Snes9x"). Used only to tell two games with one name apart.
     */
    fun playedOn(console: String, system: String?): Boolean {
        system ?: return false
        SYSTEMS[system]?.let { return console in it }
        fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val player = key(system)
        return player.isNotEmpty() && RetroCoreList.forConsole(console)?.let { key(it).startsWith(player) } == true
    }

    /**
     * Whether RetroArch's name for what it plays ([said]) is one of [names]: the same words once the
     * release's tags are off, or one with a subtitle after it ("Zelda" and "Zelda - The Wind"). Never
     * a sequel ("Super Mario World" and "Super Mario World 2"); function critic 14.
     */
    fun sameName(names: List<String>, said: String): Boolean {
        fun plain(s: String) = s.lowercase().replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ").replace('_', ' ').replace(Regex("\\s+"), " ").trim()
        fun key(s: String) = s.filter { it.isLetterOrDigit() }
        val s = plain(said)
        if (key(s).isEmpty()) return true
        return names.map { plain(it) }.filter { key(it).isNotEmpty() }.any { n ->
            val (short, long) = if (n.length <= s.length) n to s else s to n
            key(n) == key(s) || (long.startsWith(short) && long.removePrefix(short).trimStart().let { it.startsWith("-") || it.startsWith(":") })
        }
    }

    // ── The OS's RetroArch settings ──

    private const val FOLDER = "Settings"
    private const val FILE = "neon-retroarch.cfg"

    /** The settings file's path, as RetroArch opens it. */
    val settingsPath: String get() = "${GameDrop.ROOT_PATH}/$FOLDER/$FILE"

    /**
     * The settings a game from Games starts RetroArch with: RetroArch's own file first (its folders,
     * its cores, every choice made in its menu), then the OS's few on top. Kept beside the games
     * sent to the box, for a RetroArch with all-files access, where the box has no root to put it
     * in RetroArch's own data ([RetroStage], as the Play Store's RetroArch needs); written again
     * before each game. Null where it couldn't be written (RetroArch's own file is used then).
     */
    fun settings(context: Context, own: String?, console: String): String? {
        val text = settingsText(own, console, saves = "${GameDrop.ROOT_PATH}/$SAVES_FOLDER/${RetroStage.folderOf(console)}")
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
            savesFolder(context)
            savesFolder(context, console)
            settingsPath
        }.onFailure { Log.w(TAG, "settings: ${it.message}") }.getOrNull()
    }

    /** Makes sure the saves' folder ([console]: that console's in it) is there for RetroArch to save into (a note in it says what it is), once. */
    internal fun savesFolder(context: Context, console: String? = null) {
        val resolver = context.contentResolver
        val relative = "${Environment.DIRECTORY_DOWNLOADS}/${GameDrop.ROOT}/$SAVES_FOLDER/" + (console?.let { RetroStage.folderOf(it) + "/" } ?: "")
        runCatching {
            val have = resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Downloads._ID),
                "${MediaStore.Downloads.RELATIVE_PATH} = ?", arrayOf(relative), null
            )?.use { it.count > 0 } ?: false
            if (have) return
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, "About these saves.txt")
                put(MediaStore.Downloads.RELATIVE_PATH, relative)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
            resolver.openOutputStream(uri)?.use { it.write("Your classic games' saves and save states, kept by Neon Tokyo OS beside the games.\n".toByteArray()) }
        }.onFailure { Log.w(TAG, "saves folder: ${it.message}") }
    }

    /** The folder the games' saves and save states are kept in, beside the games (backed up with them). */
    const val SAVES_FOLDER = "Saves"

    /**
     * Consoles light enough for the box to run twice over, so RetroArch runs a frame ahead and a
     * press shows a frame (16 ms) sooner: the 8- and 16-bit consoles and the handhelds before the DS.
     */
    // (not the GBA: mGBA run twice over each frame is too much for the box's small cores;
    // function critic 3)
    /** Consoles whose frames can run long on the box's cores: their sound kept with more room. */
    private val HEAVY_SOUND = setOf("N64", "DS", "PlayStation", "PSP", "PS2", "Saturn", "Dreamcast", "Mega-CD", "32X", "GameCube", "Wii")

    private val AHEAD = setOf("NES", "SNES", "Game Boy", "GB Color", "Mega Drive", "Master System", "Game Gear", "PC Engine", "Atari 2600")

    /** Handhelds: their small screens scaled by whole steps, every pixel the same size on the TV. */
    // (not the DS: its two screens side by side are 512 wide, so whole steps left it a band
    // across the middle of a 1080 picture; function critic 4)
    private val HANDHELDS = setOf("Game Boy", "GB Color", "GBA", "Game Gear")

    /**
     * The 2D TV consoles: by whole steps too (a Super Nintendo's 224 lines at 4.82 times on a
     * 1080 picture made rows of 4 and 5 pixels that shimmer as it scrolls), RetroArch's "smart"
     * pick filling the height where only the overscan is cut (5 times, 216 of 224 lines).
     */
    private val PIXEL_TV = setOf("NES", "Famicom Disk", "SNES", "Mega Drive", "Master System", "PC Engine", "Atari 2600", "Atari 7800", "Neo Geo Pocket", "Virtual Boy")

    /** Whether [console]'s picture is scaled by whole steps. */
    fun wholeSteps(console: String?): Boolean = console in HANDHELDS || console in PIXEL_TV

    /** Whether [console] runs a frame ahead. */
    fun runsAhead(console: String?): Boolean = console in AHEAD

    /** Whether [console] keeps the last seconds to go back through (the game menu's Rewind): the same light ones. */
    fun rewinds(console: String?): Boolean = console in AHEAD

    /**
     * The settings' words ([own]: RetroArch's own file, read first; [console]: the game's, "SNES";
     * [saves] and [system]: the folders RetroArch saves into and finds BIOS files in, beside the
     * games by default, in RetroArch's own data where the box put the game there, [RetroStage]).
     */
    fun settingsText(
        own: String?,
        console: String? = null,
        saves: String = "${GameDrop.ROOT_PATH}/$SAVES_FOLDER",
        system: String = "${GameDrop.ROOT_PATH}/${GameDrop.BIOS_FOLDER}",
        coreOptions: String? = null,
        picture: RetroPicture.Look = RetroPicture.Look.Sharp,
        /** Where the game's own memory is kept, where that is not beside the save states ([RetroStage.memory]). */
        memory: String = saves
    ): String = buildString {
        appendLine("# Neon Tokyo OS: RetroArch as a console. Written before each game from Games;")
        appendLine("# these few first, then RetroArch's own settings for everything else.")
        // (RetroArch's settings files: the first time a key is read wins, and keys already read
        // win over an #include's; so the OS's keys come first and RetroArch's own file last, or
        // once RetroArch had saved its own file every key it holds would win over these;
        // function critic 2)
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
        appendLine("system_directory = \"$system\"")
        // The OS says a controller has connected, in its own banner; RetroArch's toasts stay quiet
        appendLine("notification_show_autoconfig = \"false\"")
        appendLine("notification_show_remap_load = \"false\"")
        appendLine("notification_show_config_override_load = \"false\"")
        appendLine("notification_show_set_initial_disk = \"false\"")
        // No words of RetroArch's own over the game (its "Paused", "Saved state to slot 0"): the
        // OS's menu and banners say what happened, and a screenshot of a paused game is clean
        appendLine("video_font_enable = \"false\"")
        // (and none of its drawn widgets either: the slot's picture as the game menu steps the slot
        // in use, "Saved state", fast forward's mark; function critic 6)
        appendLine("menu_enable_widgets = \"false\"")
        // GL, RetroArch's own on Android and the one every core the box fetches draws with (the
        // N64's GLES3 core above all), whatever was picked in RetroArch's menu before; one thread,
        // so no frame waits in a queue of its own (function critic 6)
        appendLine("video_driver = \"gl\"")
        appendLine("video_threaded = \"false\"")
        // (OpenSL ES, the only Android sound RetroArch 1.22 has: no AAudio in that build)
        appendLine("audio_driver = \"opensl\"")
        // The whole TV, smoothly
        appendLine("video_fullscreen = \"true\"")
        appendLine("video_vsync = \"true\"")
        appendLine("pause_nonactive = \"false\"")
        // As little lag as the box allows: RetroArch waits as late in each frame as it safely can
        // before it reads the controller, and the light consoles run a frame ahead
        appendLine("video_frame_delay_auto = \"true\"")
        // (a frame ahead by preemptive frames: RetroArch runs the frame again only when a button
        // changes, with no second copy of the core, about half run-ahead's work on the box's small
        // cores and the same frame sooner; run-ahead's second instance may fail on scoped storage;
        // function critic 6. RetroArch 1.22 runs it where run-ahead is off, runloop.c)
        val ahead = runsAhead(console)
        appendLine("run_ahead_enabled = \"false\"")
        appendLine("preemptive_frames_enable = \"$ahead\"")
        appendLine("run_ahead_frames = \"1\"")
        appendLine("run_ahead_secondary_instance = \"false\"")
        // The game menu's Rewind on the light consoles: the last seconds kept, every second frame
        // (half the work of every frame, the same way back)
        val back = rewinds(console)
        appendLine("rewind_enable = \"$back\"")
        if (back) appendLine("rewind_granularity = \"2\"")
        // (and a frame less queued on the light consoles where RetroArch draws with Vulkan)
        appendLine("video_max_swapchain_images = \"${if (ahead) 2 else 3}\"")
        // (and with GL, RetroArch's own on Android, the GPU waited for each frame on the light
        // consoles, so none is queued ahead of the screen; function critic 4: the line above is
        // Vulkan's alone)
        appendLine("video_hard_sync = \"$ahead\"")
        appendLine("video_hard_sync_frames = \"0\"")
        // Sound a box can keep up with, well under RetroArch's Android default (128 ms, set for
        // phones), so it stays with the picture: 48 ms (function critic 10: 64 put the sound four
        // frames behind), the 3D and disc consoles, whose frames can run long on the box's small
        // cores, at 64 so the sound never breaks up
        appendLine("audio_latency = \"${if (console in HEAVY_SOUND) 64 else 48}\"")
        // Sharp pixels, never smeared; a handheld's small screen by whole steps
        appendLine("video_smooth = \"false\"")
        // (the game's own picture, or the look chosen for it, [RetroPicture]: its preset beside
        // this file, found by RetroArch as its "global" one)
        appendLine("video_shader_enable = \"${picture != RetroPicture.Look.Sharp}\"")
        appendLine("auto_shaders_enable = \"true\"")
        appendLine("video_scale_integer = \"${wholeSteps(console)}\"")
        // (RetroArch's "smart" whole steps: one step more where only the overscan is cut, so a
        // 240-line console fills a 1080 picture; builds before it read none and take fewer steps)
        appendLine("video_scale_integer_scaling = \"2\"")
        // The saves and save states in the console's own folder, named by the game (the OS's game
        // menu shows the save states with their pictures)
        appendLine("savefile_directory = \"$memory\"")
        appendLine("savestate_directory = \"$saves\"")
        appendLine("sort_savefiles_enable = \"false\"")
        appendLine("sort_savefiles_by_content_enable = \"false\"")
        appendLine("sort_savestates_enable = \"false\"")
        appendLine("sort_savestates_by_content_enable = \"false\"")
        // Quit from the OS's menu at once, no "press again" (and the older builds' name for it)
        appendLine("confirm_quit = \"false\"")
        appendLine("quit_press_twice = \"false\"")
        // The game's own saves (its battery) written every 10 s while it plays, so a game the box
        // stops (the app switcher's close, a power cut) loses 10 s at most, never the session
        appendLine("autosave_interval = \"10\"")
        // The game menu's Speed: fast forward at three times, not as fast as the box can (0, its
        // default, runs a light game too fast to play)
        appendLine("fastforward_ratio = \"3.000000\"")
        // Every game starts on save slot 0, so the game menu knows the slot RetroArch saves into
        // (RetroArch 1.22 saves by its slot in use only)
        appendLine("state_slot = \"0\"")
        // (and nothing of RetroArch's own moves or thins the slots: no new slot number per save,
        // none cleared away; function critic 7)
        // (states written as they are, not packed: an N64's or a PlayStation's state written in a
        // blink on the box's small cores, so the game menu's "Saved" comes at once; function critic 8)
        appendLine("savestate_file_compression = \"false\"")
        appendLine("savestate_auto_index = \"false\"")
        appendLine("savestate_max_keep = \"0\"")
        // Each core's options in one file the box starts with what plays best on a TV
        // ([RetroStage.coreOptionsText]: a DS's two screens side by side, its touch on a stick)
        if (coreOptions != null) {
            appendLine("global_core_options = \"true\"")
            appendLine("core_options_path = \"$coreOptions\"")
        }
        // RetroArch's own settings for all the rest (its folders, its cores, its menu's choices)
        if (!own.isNullOrBlank()) appendLine("#include \"$own\"")
    }
}
