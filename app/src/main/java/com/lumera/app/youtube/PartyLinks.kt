package com.lumera.app.youtube

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The links a party's guests send from other apps. A guest may be anyone with the room's code, so
 * the TV only ever opens Spotify's own addresses, over https, and looks at every address a short
 * link leads to before it follows it: "contains spotify" let a guest have the TV fetch anything,
 * the home network's own pages too (function critic round 46).
 */
internal object PartyLinks {
    private const val PLAYER = "open.spotify.com"
    /** Spotify's share links, which lead to the player's address. */
    private val SHORT = setOf("spotify.link", "spoti.fi", "spotify.app.link")
    private const val MOST = 1_000_000L
    private const val HOPS = 5
    private val KINDS = Regex("^(?:intl-[a-z]{2,5})?$")

    /** The first address in [text] when it is one of Spotify's (null: it is not, or it isn't safe to open). */
    fun spotify(text: String): HttpUrl? {
        val raw = Regex("""https?://\S+""", RegexOption.IGNORE_CASE).find(text)?.value
            ?: Regex("""\b(?:open\.spotify\.com|spotify\.link|spoti\.fi|spotify\.app\.link)/\S+""", RegexOption.IGNORE_CASE).find(text)?.value?.let { "https://$it" }
            ?: return null
        return raw.toHttpUrlOrNull()?.let(::safe)
    }

    /** [url] over https when it is one of Spotify's own, with no port or name of its own in it. */
    fun safe(url: HttpUrl): HttpUrl? {
        if (url.host != PLAYER && url.host !in SHORT) return null
        if (url.port != HttpUrl.defaultPort(url.scheme) || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        return if (url.isHttps) url else url.newBuilder().scheme("https").build()
    }

    /** What a player address names: "track", "album", "playlist" ... and its id (null: neither). */
    fun named(url: HttpUrl): Pair<String, String>? {
        if (url.host != PLAYER) return null
        val parts = url.pathSegments.filter { it.isNotEmpty() }.let { if (it.firstOrNull()?.matches(KINDS) == true) it.drop(1) else it }
        val kind = parts.getOrNull(0) ?: return null
        val id = parts.getOrNull(1)?.takeIf { it.matches(Regex("[A-Za-z0-9]{6,40}")) } ?: return null
        return kind to id
    }

    /** What a Spotify page answers, and the address it came from; every hop on the way there is Spotify's own. */
    fun page(http: OkHttpClient, start: HttpUrl, agent: String = "Mozilla/5.0 (compatible; facebookexternalhit/1.1)"): Pair<HttpUrl, String>? {
        val still = http.newBuilder().followRedirects(false).followSslRedirects(false).build()
        var at = safe(start) ?: return null
        repeat(HOPS) {
            val next = still.newCall(Request.Builder().url(at).header("User-Agent", agent).build()).execute().use { r ->
                if (!r.isRedirect) return at to r.peekBody(MOST).string()
                r.header("Location")?.let { at.resolve(it) }?.let(::safe)
            } ?: return null
            at = next
        }
        return null
    }

    /** The page Spotify has for others to show a list in, for what [named] says. */
    fun embed(named: Pair<String, String>): HttpUrl? = "https://$PLAYER/embed/${named.first}/${named.second}".toHttpUrlOrNull()?.let(::safe)

    data class Track(val title: String, val artist: String, val durationMs: Long)

    /** A list's name and its songs from that page (null: not such a page, or made another way than it was). */
    fun songs(html: String): Pair<String, List<Track>>? {
        val json = Regex("<script[^>]+id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1) ?: return null
        val entity = runCatching { holding(JsonParser.parseString(json), "trackList", 0) }.getOrNull() ?: return null
        val list = entity.get("trackList")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
        fun JsonObject.text(k: String) = get(k)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().replace('\u00A0', ' ').trim()
        val tracks = list.mapNotNull { e ->
            val o = e.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            // (a podcast's part in a playlist is no song)
            if (o.text("uri").let { it.isNotEmpty() && !it.startsWith("spotify:track:") }) return@mapNotNull null
            Track(o.text("title"), o.text("subtitle").substringBefore(','), o.text("duration").toLongOrNull() ?: 0L).takeIf { it.title.isNotEmpty() && it.artist.isNotEmpty() }
        }
        return entity.text("name").ifEmpty { entity.text("title") } to tracks
    }

    /** The first object that has [key], from [at] down. */
    private fun holding(at: JsonElement, key: String, deep: Int): JsonObject? = when {
        deep > 14 -> null
        at.isJsonObject -> at.asJsonObject.let { o -> if (o.has(key)) o else o.entrySet().firstNotNullOfOrNull { holding(it.value, key, deep + 1) } }
        at.isJsonArray -> at.asJsonArray.firstNotNullOfOrNull { holding(it, key, deep + 1) }
        else -> null
    }
}
