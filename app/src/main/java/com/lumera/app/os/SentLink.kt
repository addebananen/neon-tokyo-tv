package com.lumera.app.os

/**
 * Neon Tokyo OS: a link sent from the phone (pasted into the phone remote's search, or shared to
 * it), told apart so the box can open it where it belongs: a YouTube video in the OS's own
 * YouTube player, a YouTube Music song in its Now Playing, a Spotify link in Spotify.
 *
 * Pure Kotlin, so it is tested without Android.
 */
sealed class SentLink {
    /** Neon Tokyo OS: the box looks something up about it before it can open. */
    val asksTheWeb: Boolean get() = this is YouTubePlaylist || this is YouTubeChannel || this is Film || this is Web

    /** What is said on the TV as it comes. */
    val coming: String get() = when (this) {
        is YouTubePlaylist -> "Opening the playlist\u2026"
        is YouTubeChannel -> "Opening the channel\u2026"
        is Film -> if (type == "series") "Opening the series\u2026" else "Opening the title\u2026"
        is Web -> "Opening the page from $host\u2026"
        else -> "Opening it\u2026"
    }

    /**
     * A YouTube video, short or live stream, by its 11-character id; [startS] where the link
     * starts it (`t=1m35s`, `start=95`), [list] and [index] the playlist it was in (`list=PL…`).
     */
    data class YouTube(val id: String, val startS: Int = 0, val list: String? = null, val index: Int = -1) : SentLink()

    /** A YouTube playlist on its own (`youtube.com/playlist?list=PL…`): played from its first video. */
    data class YouTubePlaylist(val list: String) : SentLink()

    /**
     * A YouTube channel: by its id where the link has it (`/channel/UC…`), else by its [handle]
     * (`/@name`, or the older `/c/name` and `/user/name`), which the box looks up.
     */
    data class YouTubeChannel(val channelId: String?, val handle: String?) : SentLink()

    /** A song or video from music.youtube.com, played as music. */
    data class YouTubeMusic(val id: String) : SentLink()

    /** A Spotify track, album, playlist, artist, show or episode, as Spotify's own link. */
    data class Spotify(val url: String) : SentLink()

    /**
     * A film or series by its IMDb id ("tt0111161"), from an IMDb page or a Stremio link, opened
     * on its page in Neon Tokyo; [type] is "movie" or "series" where the link says, else null.
     */
    data class Film(val id: String, val type: String?) : SentLink()

    /** A video file or stream (.mp4, .mkv, .webm, .mov, .m3u8, .mpd), played in Neon Tokyo's own player. */
    data class Media(val url: String) : SentLink()

    /**
     * Any other web page (a Netflix title, an SVT Play programme, a news clip): opened in the TV
     * app that takes such links, else looked up by the page's title in Neon Tokyo.
     */
    data class Web(val url: String, val host: String) : SentLink()

    companion object {
        private val VideoId = Regex("[A-Za-z0-9_-]{11}")
        private val ListId = Regex("[A-Za-z0-9_-]{10,64}")
        private val ChannelId = Regex("UC[A-Za-z0-9_-]{22}")
        private val Handle = Regex("[A-Za-z0-9._-]{3,100}")
        private val HMS = Regex("""(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s?)?""")

        /** Seconds from YouTube's `t`/`start` forms: "95", "95s", "1m35s", "1h2m3s"; 0 when none. */
        internal fun seconds(t: String?): Int {
            val v = t?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return 0
            val m = HMS.matchEntire(v) ?: return 0
            val (h, mi, se) = m.destructured
            val total = (h.toIntOrNull() ?: 0) * 3600 + (mi.toIntOrNull() ?: 0) * 60 + (se.toIntOrNull() ?: 0)
            return total.coerceIn(0, 24 * 3600)
        }
        private val ImdbId = Regex("tt\\d{7,9}")
        private val StremioDetail = Regex("""detail/(movie|series)/(tt\d{7,9})""")
        private val MediaEnds = setOf("mp4", "m4v", "mkv", "webm", "mov", "m3u8", "mpd")
        /** Hosts the box reads itself: a link of theirs it can't place is searched as words, not opened as a page. */
        private fun known(host: String) = listOf("youtube.com", "youtu.be", "youtube-nocookie.com", "imdb.com", "stremio.com", "strem.io", "spotify.com", "spotify.link")
            .any { host == it || host.endsWith(".$it") }

        /** What [text] links to, or null when it is no link the box opens itself (a search, then). */
        fun of(text: String): SentLink? {
            // A link pasted from a share sheet often comes with words round it ("Watch this: …")
            val raw = Regex("""(?:https?://|spotify:|stremio:)\S+""", RegexOption.IGNORE_CASE).find(text.trim())?.value ?: return null
            val link = raw.trimEnd('.', ',', ')', '!', '?', '"', '\u201D')
            // Stremio's own links say the kind too: stremio:///detail/movie/tt…, web.stremio.com/#/detail/series/tt…
            if (link.startsWith("stremio:", ignoreCase = true)) {
                return StremioDetail.find(link)?.let { Film(it.groupValues[2], it.groupValues[1]) }
            }
            if (link.startsWith("spotify:", ignoreCase = true)) {
                return if (Regex("""spotify:(track|album|playlist|artist|show|episode):[A-Za-z0-9]+""", RegexOption.IGNORE_CASE).matches(link)) Spotify(link) else null
            }
            val afterScheme = link.substringAfter("://")
            val host = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':').lowercase()
            val rest = afterScheme.removePrefix(afterScheme.substringBefore('/').substringBefore('?').substringBefore('#'))
            val path = rest.substringBefore('?').substringBefore('#')
            val query = rest.substringAfter('?', "").substringBefore('#')
            // (a start in the fragment too: youtube.com/watch?v=…#t=95)
            val fragment = rest.substringAfter('#', "")
            fun param(name: String): String? = (query.split('&') + fragment.split('&')).firstNotNullOfOrNull { p ->
                val k = p.substringBefore('=')
                if (k == name) p.substringAfter('=', "") else null
            }
            fun id(s: String?): String? = s?.take(11)?.takeIf { VideoId.matches(it) }
            fun video(id: String) = YouTube(
                id,
                startS = seconds(param("t") ?: param("start")),
                list = param("list")?.takeIf { ListId.matches(it) },
                index = param("index")?.toIntOrNull()?.let { it - 1 }?.takeIf { it >= 0 } ?: -1
            )
            return when {
                host == "youtu.be" -> id(path.trim('/').substringBefore('/'))?.let { video(it) }
                host == "music.youtube.com" -> id(param("v"))?.let { YouTubeMusic(it) }
                host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com") -> {
                    val seg = path.trim('/').split('/')
                    val first = seg.firstOrNull().orEmpty()
                    when {
                        first == "playlist" -> param("list")?.takeIf { ListId.matches(it) }?.let { YouTubePlaylist(it) }
                        first == "channel" && seg.size >= 2 && ChannelId.matches(seg[1]) -> YouTubeChannel(seg[1], null)
                        first.startsWith("@") && Handle.matches(first.drop(1)) -> YouTubeChannel(null, first)
                        first in setOf("c", "user") && seg.size >= 2 && Handle.matches(seg[1]) -> YouTubeChannel(null, "$first/${seg[1]}")
                        else -> when {
                            first == "watch" -> id(param("v"))
                            seg.size >= 2 && first in setOf("shorts", "live", "embed", "v") -> id(seg[1])
                            else -> null
                        }?.let { video(it) }
                    }
                }
                host == "imdb.com" || host.endsWith(".imdb.com") -> {
                    val seg = path.trim('/').split('/')
                    if (seg.size >= 2 && seg[0] == "title" && ImdbId.matches(seg[1])) Film(seg[1], null) else null
                }
                host == "web.stremio.com" || host == "app.strem.io" || host == "stremio.com" || host == "www.stremio.com" ->
                    StremioDetail.find(link)?.let { Film(it.groupValues[2], it.groupValues[1]) }
                host == "open.spotify.com" || host == "spotify.link" -> {
                    val seg = path.trim('/').split('/').filter { it.isNotEmpty() && !it.startsWith("intl-") }
                    if (host == "spotify.link" && seg.isNotEmpty()) Spotify(link)
                    else if (seg.size >= 2 && seg[0] in setOf("track", "album", "playlist", "artist", "show", "episode")) Spotify("https://open.spotify.com/${seg[0]}/${seg[1]}")
                    else null
                }
                // A file or stream of its own, by the path's ending (.../film.mp4, .../master.m3u8)
                path.substringAfterLast('/').substringAfterLast('.', "").lowercase() in MediaEnds -> Media(link)
                // Any other page, where it is a page (http or https with a host)
                !known(host) && host.contains('.') && link.startsWith("http", ignoreCase = true) -> Web(link, host.removePrefix("www."))
                else -> null
            }
        }
    }
}
