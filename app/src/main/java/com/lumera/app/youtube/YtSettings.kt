package com.lumera.app.youtube

import android.content.Context
import com.lumera.app.os.osEn
import android.content.SharedPreferences
import com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment

/** The YouTube mode's own choices, kept on the TV. */
class YtSettings private constructor(private val own: SharedPreferences, private val guests: SharedPreferences) {

    /** Where they are read and written: a guest's own copy while one has the TV ([YtGuest]). */
    private val prefs: SharedPreferences get() = if (YtGuest.has()) guests else own

    /**
     * Neon Tokyo OS: a guest comes: they begin with the choices as they are, and what they change
     * (Autoplay, captions, the quality, the fade between songs) goes with them (function critic
     * round 45: a guest's captions stayed on for the owner).
     */
    fun forGuest() {
        val e = guests.edit().clear()
        own.all.forEach { (k, v) ->
            if (k.endsWith(KEY_HISTORY)) return@forEach
            when (v) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Float -> e.putFloat(k, v)
                is String -> e.putString(k, v)
                is Set<*> -> e.putStringSet(k, v.filterIsInstance<String>().toSet())
            }
        }
        e.apply()
    }

    /** SponsorBlock: which kinds of segment are skipped by themselves. */
    var skipCategories: Set<String>
        get() = prefs.getStringSet(KEY_SKIP, DEFAULT_SKIP) ?: DEFAULT_SKIP
        set(value) = prefs.edit().putStringSet(KEY_SKIP, value).apply()

    /**
     * Neon Tokyo OS: SponsorBlock kinds that are offered rather than skipped: a "Skip intro" chip
     * shows while one plays (intros, recaps and credits are often wanted, ads never).
     */
    var askCategories: Set<String>
        get() = prefs.getStringSet(KEY_ASK, DEFAULT_ASK) ?: DEFAULT_ASK
        set(value) = prefs.edit().putStringSet(KEY_ASK, value).apply()

    var sponsorBlock: Boolean
        get() = prefs.getBoolean(KEY_SB, true)
        set(value) = prefs.edit().putBoolean(KEY_SB, value).apply()

    /** The tallest picture to stream: 0 lets the TV take what it can show (up to 4K). */
    var maxHeight: Int
        get() = prefs.getInt(KEY_MAX_HEIGHT, 0)
        set(value) = prefs.edit().putInt(KEY_MAX_HEIGHT, value).apply()

    /** Plays the next video when one ends, as YouTube's autoplay does. */
    var autoplay: Boolean
        get() = prefs.getBoolean(KEY_AUTOPLAY, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTOPLAY, value).apply()

    /** The YouTube and YT Music tiles on Neon Home open this mode instead of Google's apps. */
    var homeTilesOpenNeon: Boolean
        get() = prefs.getBoolean(KEY_TILES, true)
        set(value) = prefs.edit().putBoolean(KEY_TILES, value).apply()

    /** Music keeps playing on Neon Home and in other apps until it is paused. */
    var musicInBackground: Boolean
        get() = prefs.getBoolean(KEY_BG_MUSIC, true)
        set(value) = prefs.edit().putBoolean(KEY_BG_MUSIC, value).apply()

    /** The language of the subtitles last picked ("" for none): the next videos show the same. */
    var captionLang: String
        get() = prefs.getString(KEY_CAPTIONS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CAPTIONS, value).apply()

    /** Neon Tokyo OS: the language last shown, kept when they are turned off: OK on the subtitles' button brings it back. */
    var captionLast: String
        get() = prefs.getString("captions_last", "") ?: ""
        set(value) = prefs.edit().putString("captions_last", value).apply()

    /** Neon Tokyo OS: how many times the subtitles' button has said what holding OK on it does. */
    var captionHints: Int
        get() = prefs.getInt("captions_hints", 0)
        set(value) = prefs.edit().putInt("captions_hints", value).apply()

    /** Neon Tokyo OS: what picking another song or video does while something plays ([PICKS]). */
    var onPick: String
        get() = prefs.getString("on_pick", null) ?: PICKS.first().first
        set(value) = prefs.edit().putString("on_pick", value).apply()

    /** Neon Tokyo OS: how large the subtitles are drawn, times the standard size (0.8 to 1.5). */
    var captionScale: Float
        get() = prefs.getFloat(KEY_CAPTION_SCALE, 1f)
        set(value) = prefs.edit().putFloat(KEY_CAPTION_SCALE, value).apply()

    /** The line's speed last measured while playing (bits a second), so the next video starts at the right quality. */
    var lastBandwidth: Long
        get() = prefs.getLong(KEY_BANDWIDTH, 0L)
        set(value) = prefs.edit().putLong(KEY_BANDWIDTH, value).apply()

    /** Neon Tokyo OS: loud videos and songs are turned down to YouTube's level, as YouTube itself does. */
    var evenLoudness: Boolean
        get() = prefs.getBoolean(KEY_LOUDNESS, true)
        set(value) = prefs.edit().putBoolean(KEY_LOUDNESS, value).apply()

    /** Neon Tokyo OS: HDR videos play in HDR when the TV shows it (off: always SDR). */
    var hdr: Boolean
        get() = prefs.getBoolean(KEY_HDR, true)
        set(value) = prefs.edit().putBoolean(KEY_HDR, value).apply()

    /** Neon Tokyo OS: a live video's chat shows beside it (on unless turned off, as on YouTube's TV app). */
    var liveChat: Boolean
        get() = prefs.getBoolean("live_chat", true)
        set(value) = prefs.edit().putBoolean("live_chat", value).apply()

    /** Neon Tokyo OS: a Short that ends goes on to the next by itself, hands free (off: it loops, as YouTube's do). */
    var shortsFlow: Boolean
        get() = prefs.getBoolean("shorts_flow", false)
        set(value) = prefs.edit().putBoolean("shorts_flow", value).apply()

    /** Neon Tokyo OS: a card rested on plays a few silent seconds of its video (on the TCL only when chosen). */
    var movingPreviews: Boolean
        get() = prefs.getBoolean("moving_previews", com.lumera.app.os.NeonOs.box)
        set(value) = prefs.edit().putBoolean("moving_previews", value).apply()

    /** Neon Tokyo OS: how many visits have been told that OK held opens a card's menu, and whether it has been opened. */
    var holdHints: Int
        get() = prefs.getInt("hold_hints", 0)
        set(value) = prefs.edit().putInt("hold_hints", value).apply()
    var cardMenuKnown: Boolean
        get() = prefs.getBoolean("card_menu_known", false)
        set(value) = prefs.edit().putBoolean("card_menu_known", value).apply()

    /** Neon Tokyo OS: how often the bar of what plays has said that Play/Pause held opens it, and whether it has been. */
    var playHoldHints: Int
        get() = prefs.getInt("play_hold_hints", 0)
        set(value) = prefs.edit().putInt("play_hold_hints", value).apply()
    var playHoldKnown: Boolean
        get() = prefs.getBoolean("play_hold_known", false)
        set(value) = prefs.edit().putBoolean("play_hold_known", value).apply()

    /** Neon Tokyo OS: the chat in a column beside the picture (off: over its right side). */
    var chatBeside: Boolean
        get() = prefs.getBoolean("chat_beside", true)
        set(value) = prefs.edit().putBoolean("chat_beside", value).apply()

    /**
     * Neon Tokyo OS: a finished stream's chat replay shows beside it; off unless turned on, as
     * YouTube's TV app has it (function critic round 22: it shared the live chat's switch and
     * covered every past stream's picture).
     */
    var chatReplay: Boolean
        get() = prefs.getBoolean("chat_replay", false)
        set(value) = prefs.edit().putBoolean("chat_replay", value).apply()

    /**
     * Neon Tokyo OS: seconds one song fades out and the next fades in over, as YouTube Music's
     * crossfade on a phone (0: off, songs run into each other as they are).
     */
    var songFade: Int
        get() = prefs.getInt("song_fade", 0)
        set(value) = prefs.edit().putInt("song_fade", value).apply()

    /** Neon Tokyo OS: what the screen looks like while the music has it ([com.lumera.app.youtube.ui.RestLook]'s key). */
    val restLookChosen: Boolean get() = prefs.contains("rest_look")
    var restLook: String
        get() = prefs.getString("rest_look", null) ?: "sleeve"
        set(value) = prefs.edit().putString("rest_look", value).apply()

    /** Neon Tokyo OS: how one's own wall of sleeves hangs ([com.lumera.app.youtube.ui.WallHang]'s key). */
    var wallHang: String
        get() = prefs.getString("wall_hang", null) ?: "even"
        set(value) = prefs.edit().putString("wall_hang", value).apply()

    /** Neon Tokyo OS: how often Play of a paused video has said that holding it keeps the frame, and whether one has. */
    var frameHints: Int
        get() = prefs.getInt("frame_hints", 0)
        set(value) = prefs.edit().putInt("frame_hints", value).apply()

    /** Neon Tokyo OS: which way the music's radio leans ([YtSteer], as its place in it). */
    var radioLeans: Int
        get() = prefs.getInt("radio_leans", 0)
        set(value) = prefs.edit().putInt("radio_leans", value).apply()

    /** Neon Tokyo OS: what the music's sleep timer was last set to ([YtPlayback.Sleep.minutes]), offered first the next night. */
    var sleepLast: Int
        get() = prefs.getInt("sleep_last", 30)
        set(value) = prefs.edit().putInt("sleep_last", value).apply()

    /** The music player shows the song's words instead of the queue. */
    var showLyrics: Boolean
        get() = prefs.getBoolean(KEY_LYRICS, false)
        set(value) = prefs.edit().putBoolean(KEY_LYRICS, value).apply()

    /** What was searched for, newest first, as YouTube's own search lists it before you type. */
    var searchHistory: List<String>
        get() = prefs.getString(YtGuest.key(KEY_HISTORY), "").orEmpty().split('\u001F').filter { it.isNotBlank() }
        set(value) = prefs.edit().putString(YtGuest.key(KEY_HISTORY), value.take(MAX_HISTORY).joinToString("\u001F")).apply()

    /** Neon Tokyo OS: the accounts whose YouTube history was paused from this TV, by [MusicListens.seedOwner]'s name for each (YouTube doesn't say). */
    var historyPaused: Set<String>
        get() = own.getStringSet("history_paused", null).orEmpty()
        set(value) = own.edit().putStringSet("history_paused", value).apply()

    /** What a guest chose and searched for, let go ([YtGuest]). */
    fun wipeGuest() {
        guests.edit().clear().apply()
        // (searches kept beside the owner's by a guest before the guests' choices had a set of their own)
        own.edit().remove("guest_$KEY_HISTORY").apply()
    }

    /**
     * Neon Tokyo OS: whether the TV keeps what is watched and heard here (History on this TV, the
     * songs behind Listen again and Quick picks, searches); off pauses it, as YouTube's own
     * "Pause watch history" (function critic round 21).
     */
    var keepHistory: Boolean
        get() = prefs.getBoolean("keep_history", true)
        set(value) = prefs.edit().putBoolean("keep_history", value).apply()

    /** Puts [query] first in the search history (once, whatever its case). */
    fun rememberSearch(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        if (com.lumera.app.os.NeonOs.active && !keepHistory) return
        searchHistory = listOf(q) + searchHistory.filterNot { it.equals(q, ignoreCase = true) }
    }

    /** One past search taken out. */
    fun forgetSearch(query: String) {
        searchHistory = searchHistory.filterNot { it.equals(query.trim(), ignoreCase = true) }
    }

    companion object {
        private const val KEY_HISTORY = "search_history"
        private const val MAX_HISTORY = 20
        private const val KEY_LYRICS = "show_lyrics"
        private const val KEY_LOUDNESS = "even_loudness"
        private const val KEY_HDR = "hdr"
        private const val KEY_BANDWIDTH = "last_bandwidth"
        private const val KEY_CAPTIONS = "captions_lang"
        private const val KEY_CAPTION_SCALE = "captions_scale"
        private const val KEY_SKIP = "sb_skip"
        private const val KEY_ASK = "sb_ask"
        private const val KEY_SB = "sb_on"
        private const val KEY_MAX_HEIGHT = "max_height"
        private const val KEY_AUTOPLAY = "autoplay"
        private const val KEY_TILES = "home_tiles_neon"
        private const val KEY_BG_MUSIC = "music_background"

        val DEFAULT_SKIP = setOf(
            SponsorSegment.CATEGORY_SPONSOR,
            SponsorSegment.CATEGORY_SELF_PROMO,
            SponsorSegment.CATEGORY_INTERACTION,
            SponsorSegment.CATEGORY_MUSIC_OFF_TOPIC
        )

        val DEFAULT_ASK = setOf(
            SponsorSegment.CATEGORY_INTRO,
            SponsorSegment.CATEGORY_OUTRO,
            SponsorSegment.CATEGORY_PREVIEW_RECAP,
            SponsorSegment.CATEGORY_FILLER
        )

        /** Every kind SponsorBlock knows, with the Swedish name shown in settings and on the skip toast. */
        val CATEGORIES = linkedMapOf(
            SponsorSegment.CATEGORY_SPONSOR to "Sponsor",
            SponsorSegment.CATEGORY_SELF_PROMO to osEn("Egenreklam", "Self-promotion"),
            SponsorSegment.CATEGORY_INTERACTION to osEn("Gilla och prenumerera", "Like and subscribe"),
            SponsorSegment.CATEGORY_INTRO to "Intro",
            SponsorSegment.CATEGORY_OUTRO to osEn("Eftertexter", "End credits"),
            SponsorSegment.CATEGORY_PREVIEW_RECAP to osEn("Förhandstitt och repris", "Preview and recap"),
            SponsorSegment.CATEGORY_FILLER to osEn("Utfyllnad", "Filler"),
            SponsorSegment.CATEGORY_MUSIC_OFF_TOPIC to osEn("Prat i musikvideor", "Non-music part") // (the name the skip note gives it too: looks critic round 16)
        )

        /** Neon Tokyo OS: what a pick does while something plays: asked first unless set otherwise. */
        val PICKS = listOf("ask" to "Ask", "now" to "Play now", "next" to "Play next", "last" to "Add to queue")

        val QUALITIES = listOf(0 to osEn("Bästa (upp till 4K)", "Best (up to 4K)"), 2160 to "4K", 1440 to "1440p", 1080 to "1080p", 720 to "720p")

        @Volatile private var instance: YtSettings? = null
        fun get(context: Context): YtSettings = instance ?: synchronized(this) {
            instance ?: YtSettings(
                context.applicationContext.getSharedPreferences("neon_youtube", Context.MODE_PRIVATE),
                context.applicationContext.getSharedPreferences("guest_neon_youtube", Context.MODE_PRIVATE)
            ).also { instance = it }
        }
    }
}
