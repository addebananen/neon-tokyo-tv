package com.lumera.app.ui.player.os

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.Bookmark
import coil.compose.AsyncImage
import com.lumera.app.data.tmdb.TmdbMetaPreview
import com.lumera.app.ui.motion.osNeonRim
import com.lumera.app.ui.theme.GlassFamily
import com.lumera.app.ui.watchlist.OsWatched

/**
 * Neon Tokyo OS: "where do I know them from?", asked of every film. With the film paused, Down goes in
 * among its faces, and beside the one in focus stands what this household itself has seen them in, on
 * which day, before what the rest of the world knows them for. Prime Video names who is on screen; only
 * the box that kept your tickets knows where you met them.
 */
object OsWhoIsIt {
    const val MOST = 4

    /** One title they are in: [seen] is the day this profile saw it ("16 Dec"), null when it hasn't. */
    data class From(
        val name: String, val poster: String?, val seen: String?, val year: String?, val part: String?,
        val tmdbId: Int = 0, val series: Boolean = false,
        /** It is on this profile's Watchlist. */
        val kept: Boolean = false
    )

    /** One title whatever its number is: its kind and its plain name. */
    fun key(type: String, name: String): String = (if (type == "tv" || type == "series") "series" else "movie") + plain(name)

    /** Letters and figures alone: "Dune: Part Two" is "Dune - Part Two". */
    fun plain(t: String): String = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "")

    /**
     * What to show of [credits]: the titles in [watched] first, last seen first, then what they are best
     * known for. [not] is the film on now. [day] writes when one was seen.
     */
    fun from(credits: List<TmdbMetaPreview>, watched: List<OsWatched>, not: String, now: Long, /** What is on the Watchlist, by [key]. */ kept: Set<String> = emptySet(), day: (Long) -> String): List<From> {
        fun kind(t: String) = if (t == "tv" || t == "series") "series" else "movie"
        val here = plain(not)
        val theirs = credits.filter { plain(it.name).let { n -> n.isNotEmpty() && n != here } }.distinctBy { kind(it.type) + plain(it.name) }
        val byName = theirs.associateBy { kind(it.type) + plain(it.name) }
        val byId = theirs.associateBy { "tmdb:${it.tmdbId}" }
        // (talk shows and award nights: everybody was on them)
        fun self(c: TmdbMetaPreview) = c.role?.trim()?.lowercase()?.let { it == "self" || it.startsWith("self ") || it.startsWith("himself") || it.startsWith("herself") } == true
        val year = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).year
        val seen = watched.sortedByDescending { it.at }.mapNotNull { w ->
            (byId[w.item.id] ?: byName[kind(w.item.type) + plain(w.item.name)])?.let { c -> c to w }
        }.distinctBy { it.first.tmdbId }.take(MOST)
        val ids = seen.mapTo(HashSet()) { it.first.tmdbId }
        val known = theirs.filter { c -> c.tmdbId !in ids && !self(c) && c.poster != null && (c.releaseInfo?.take(4)?.toIntOrNull() ?: 9999) <= year }
            .sortedByDescending { com.lumera.app.ui.cast.osKnownFor(it.votes, it.billing) }
            .take(MOST - seen.size)
        fun of(c: TmdbMetaPreview, seen: String?, poster: String?) = From(
            c.name, c.poster ?: poster, seen, c.releaseInfo?.take(4).takeIf { seen == null }, part(c),
            c.tmdbId, kind(c.type) == "series", key(c.type, c.name) in kept
        )
        return seen.map { (c, w) -> of(c, day(w.at), w.item.poster) } + known.map { of(it, null, null) }
    }

    private fun part(c: TmdbMetaPreview): String? = c.role?.substringBefore(" / ")?.replace(Regex("\\s*\\((?:voice|uncredited)[^)]*\\)", RegexOption.IGNORE_CASE), "")?.trim()?.takeIf { it.isNotEmpty() }

    /** The words over the posters. */
    fun heading(from: List<From>): String = when (from.count { it.seen != null }) {
        0 -> "BEST KNOWN FOR"
        from.size -> "WHERE YOU HAVE SEEN THEM"
        else -> "WHERE YOU KNOW THEM FROM"
    }
}

/**
 * The person in focus, in the place of the film's own words: name, whom they play, and the titles.
 * [from] is null while it is being asked.
 */
@Composable
internal fun OsWhoBlock(name: String, part: String?, film: String, from: List<OsWhoIsIt.From>?, /** The title in focus, -1 while the face has it. */ at: Int = -1, modifier: Modifier = Modifier) {
    AnimatedContent(
        name, modifier = modifier,
        transitionSpec = { (fadeIn(tween(200, delayMillis = 40))) togetherWith fadeOut(tween(110)) }, label = "who"
    ) { who ->
        // (the one fading out keeps its own name; its titles are the last it had)
        Column {
            Text(
                who, color = Color.White, fontFamily = GlassFamily, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (who == name && !part.isNullOrBlank()) Text(
                part.substringBefore(" / ") + if (film.isBlank()) "" else " in $film", color = Color.White.copy(alpha = 0.72f), fontFamily = GlassFamily, fontSize = 15.sp, lineHeight = 20.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(16.dp))
            if (who == name) Titles(from, at)
        }
    }
}

private val POSTER_W = 86.dp
private val POSTER_H = 129.dp

@Composable
private fun Titles(from: List<OsWhoIsIt.From>?, at: Int) {
    val come by animateFloatAsState(if (from == null) 0f else 1f, tween(220), label = "whoTitles")
    Column {
        Text(
            when { from == null -> " "; from.isEmpty() -> "Nothing else is known of them yet"; else -> OsWhoIsIt.heading(from) },
            color = if (from.isNullOrEmpty()) Color.White.copy(alpha = 0.6f) else com.lumera.app.os.OsOn.lit, fontFamily = GlassFamily,
            fontSize = if (from.isNullOrEmpty()) 13.sp else 11.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = if (from.isNullOrEmpty()) 0.sp else 1.4.sp, maxLines = 1, modifier = Modifier.graphicsLayer { alpha = come }
        )
        Spacer(Modifier.height(10.dp))
        // (their places stand from the first, empty: nothing moves as the titles come)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.height(POSTER_H + 42.dp)) {
            repeat(from?.size ?: OsWhoIsIt.MOST) { i ->
                val t = from?.getOrNull(i)
                Column(Modifier.width(POSTER_W)) {
                    val on = animateFloatAsState(if (i == at) 1f else 0f, tween(if (i == at) 180 else 140), label = "whoTitle")
                    Box(
                        Modifier
                            .graphicsLayer {
                                val s = 1f + 0.08f * on.value
                                scaleX = s; scaleY = s
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (i == 0) 0f else 0.5f, 1f)
                            }
                            .osNeonRim(9.dp) { on.value }
                            .size(POSTER_W, POSTER_H).clip(RoundedCornerShape(9.dp)).background(Color.White.copy(alpha = 0.07f))
                    ) {
                        if (t != null && !t.poster.isNullOrBlank()) AsyncImage(
                            model = t.poster, contentDescription = t.name, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = come }
                        )
                        // (on the Watchlist: the mark its button has everywhere)
                        if (t?.kept == true) Box(
                            Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(5.dp).size(20.dp).background(Color(0xCC07101F), androidx.compose.foundation.shape.CircleShape),
                            contentAlignment = androidx.compose.ui.Alignment.Center
                        ) {
                            androidx.compose.material3.Icon(
                                androidx.compose.material.icons.Icons.Rounded.Bookmark, contentDescription = "On your Watchlist",
                                tint = com.lumera.app.os.OsOn.lit, modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    if (t != null) {
                        Text(
                            t.name, color = Color.White.copy(alpha = 0.92f), fontFamily = GlassFamily, fontSize = 12.sp, lineHeight = 15.sp,
                            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = come }
                        )
                        Text(
                            if (t.seen != null) "\u2713 ${t.seen}" else t.year.orEmpty(),
                            color = if (t.seen != null) com.lumera.app.os.OsOn.lit else Color.White.copy(alpha = 0.58f), fontFamily = GlassFamily,
                            fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer { alpha = come }
                        )
                    }
                }
            }
        }
    }
}
