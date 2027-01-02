package com.lumera.app.os

import android.content.Context
import java.io.File
import kotlin.concurrent.thread

/**
 * Neon Tokyo OS: the app's settings files read into memory on one background thread as the
 * process starts, so Home's first frame finds them loaded rather than reading each one from flash
 * on the main thread (a few ms each with a cold page cache at boot, a dozen of them before Home's
 * first frame). Home's own files first, then the other small ones; nothing is changed. Then the
 * OS's interface sounds are loaded, and the Live TV store and the voice check the search asks.
 */
internal object OsWarm {
    private const val MAX_BYTES = 64 * 1024L
    private const val MAX_FILES = 80

    /** What YouTube reads as it opens, however long it has grown (a year of songs passes [MAX_BYTES], and was read on the main thread from then on; the speed critic, round 21). */
    private val GROWS = setOf("yt_local_resume", "yt_local_lists", "yt_music_listens", "os_film_colours")

    /**
     * What Home and the Control Center read as they first come up (the glass's choice, Home's
     * own, the tide, sharing, games and clips, Today, the quiet clock, Quiet, rest, Cast, the
     * looks, sound, the screensaver, notices, AirPlay's; the Control Center's picture and
     * Bluetooth pages, read as it first opens over any app).
     */
    private val HOME_FIRST = listOf(
        "ui_look", "neon_home", "deep_blue_tide", "neon_screen_share", "neon_os_games", "neon_home_today",
        "os_quiet_clock", "neon_control", "neon_os_rest", "neon_yt_cast", "neon_os_app_looks", "neon_eq",
        "neon_dream", "neon_os_notices", "settings", "neon_os_picture", "neon_home_bluetooth",
        // (the app switcher's list, read as the film app leaves the front: StrictMode, round 12)
        "app_switcher",
        // (who plays what, for the Continue card: StrictMode, 1 Jan)
        "neon_retro_people",
        // (when the box took its update, said first in Settings)
        "neon_os_versions",
    )

    /**
     * What YouTube reads before its first frame, by name: one never written yet isn't among the
     * files found below, and was asked of the disk on the main thread (speed critic, round 32).
     */
    private val YOUTUBE = listOf(
        "yt_guest", "neon_youtube", "yt_dropped", "yt_habits", "yt_passed", "yt_shelves", "yt_follows", "yt_looked", "yt_new_music", "yt_marks",
        "yt_mine", "yt_reminders", "yt_local_lists", "yt_local_resume", "yt_channel_pictures", "yt_series", "yt_shows", "yt_shorts_seen", "yt_let_go",
        "yt_session", "yt_evening", "yt_kept_pages", "yt_music_listens", "yt_rates",
    )

    /** Every font of the app, Home's own first (the store holds sixteen). */
    private val LETTERS = listOf(
        com.lumera.app.R.font.outfit_medium,
        com.lumera.app.R.font.outfit_semibold,
        com.lumera.app.R.font.outfit_bold,
        com.lumera.app.R.font.outfit_regular,
        com.lumera.app.R.font.neon_jp,
        com.lumera.app.R.font.nunito_bold,
        com.lumera.app.R.font.nunito_bold_italic,
        com.lumera.app.R.font.kanit_medium,
        com.lumera.app.R.font.kanit_semibold_italic,
        com.lumera.app.R.font.kanit_medium_italic,
        com.lumera.app.R.font.oswald_medium,
        com.lumera.app.R.font.caveat_medium,
    )

    fun start(app: Context) {
        if (!NeonOs.active) return
        // (YouTube's Home as it was kept, pictures and all, beside the rest: behind other files it came after
        // YouTube's own first frame whenever YouTube was what started the box's app; critic round 79)
        if (NeonOs.box) runCatching { com.lumera.app.youtube.KeptPages.ahead(app) }
        thread(name = "neon-prefs-warm", isDaemon = true) {
            runCatching {
                // Home's own files first, their reads begun together (Android reads each on a
                // thread of its own as it is first named: a handful here), then waited for...
                val first = HOME_FIRST.mapNotNull { n -> runCatching { app.getSharedPreferences(n, Context.MODE_PRIVATE) }.getOrNull() }
                first.forEach { p -> runCatching { p.all } }
                // (and the letters: each font's file was read on the main thread by the first words set in
                // it, Compose asking the same store these go into; the bass thread found it in StrictMode)
                if (NeonOs.box) LETTERS.forEach { f -> runCatching { androidx.core.content.res.ResourcesCompat.getFont(app, f) } }
                // (the name in neon tubes on Who's watching? and the first setup; Android keeps it as it does the others)
                if (NeonOs.box) runCatching { android.graphics.Typeface.createFromAsset(app.assets, "fonts/tiltneon.ttf") }
                // (YouTube's own, which Home may be asked for at once)
                if (NeonOs.box) YOUTUBE.forEach { n -> runCatching { app.getSharedPreferences(n, Context.MODE_PRIVATE).all } }
                // ...then the rest, one after another on this thread (round 7's every file at
                // once started up to 80 threads beside Home's first frame, the speed critic, round 8)
                File(app.dataDir, "shared_prefs").listFiles().orEmpty()
                    .filter { it.name.endsWith(".xml") && (it.length() in 1..MAX_BYTES || it.name.removeSuffix(".xml") in GROWS) && it.name.removeSuffix(".xml") !in HOME_FIRST && (!NeonOs.box || it.name.removeSuffix(".xml") !in YOUTUBE) }
                    // (each file's time read once: one written meanwhile put the sort at odds with itself)
                    .map { it to it.lastModified() }.sortedByDescending { it.second }.map { it.first }
                    .take(MAX_FILES)
                    .forEach { f -> runCatching { app.getSharedPreferences(f.name.removeSuffix(".xml"), Context.MODE_PRIVATE).all } }
            }
            // Then what Home's widgets have kept, read once for every widget that shows it: the week's
            // forecast and a season of games were parsed in Home's first frame (speed critic, round 28)
            runCatching { com.lumera.app.launcher.HomeWeather.keptForecast(app) }
            runCatching { com.lumera.app.launcher.HomeHockey.kept(app) }
            // (the game gone on with: whether its file is still there is asked of the disk)
            if (NeonOs.box) runCatching { RetroLibrary.lastGame(app) }
            // (and what the one at the TV wears, a dozen readings of it: Settings says its name as it opens)
            if (NeonOs.box) runCatching {
                val who = com.lumera.app.launcher.HomeProfiles.get(app).active()
                com.lumera.app.launcher.wornLookName(app, who)
                com.lumera.app.launcher.wornOn(app, who, "Wallpaper")
            }
            // (and the album's list: a film's page, Look & feel and the album itself ask for it as they open)
            if (NeonOs.box) runCatching { com.lumera.app.album.AlbumStore.load(app) }
            // Then the OS's interface sounds (some twenty asset files opened), which Home otherwise
            // opened on its main thread just after its first frame
            runCatching { OsSounds.init(app) }
            // Then what the search's first opening asked on main (the speed critic, round 12): the
            // household's Live TV service, in an encrypted store (keystore, Tink, a file), and
            // whether the box takes a spoken search (the package manager)
            runCatching { com.lumera.app.livetv.LiveTv.source(app) }
            runCatching { com.lumera.app.ui.search.VoiceSearch.available(app) }
            // (and the lights' keys, in a store of the same kind)
            runCatching { com.lumera.app.launcher.HomeLights.warm(app) }
            // (and the calendars', which Home's "What comes" asks for while it draws)
            if (NeonOs.box) runCatching { com.lumera.app.assist.Calendars.any(app, com.lumera.app.launcher.HomeProfiles.get(app).active().id) }
            // Then the letters a film's start is lit in
            runCatching { com.lumera.app.ui.player.os.NeonStartFaces.warm(app) }
        }
    }
}
