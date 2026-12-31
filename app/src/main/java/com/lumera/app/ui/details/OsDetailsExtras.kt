package com.lumera.app.ui.details

import com.lumera.app.ui.motion.osLeadingFade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.data.tmdb.TmdbEnrichment
import com.lumera.app.data.tmdb.TmdbVideoInfo
import com.lumera.app.ui.home.FocusPivotSpec
import com.lumera.app.ui.theme.Glass
import com.lumera.app.ui.theme.glassLift
import com.lumera.app.ui.theme.themed

/**
 * Neon Tokyo OS: a title's trailers, teasers and clips in one row of pictures, as the Apple TV
 * app's "Trailers" shelf: each opens in the YouTube player the Trailer button uses.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OsExtrasRow(videos: List<TmdbVideoInfo>, backdrop: String? = null, stills: List<String> = emptyList(), onPlay: (TmdbVideoInfo) -> Unit) {
    val density = LocalDensity.current
    val pivot = remember(density) {
        // (the card in focus grows to the right from the keyline, so its grown edge stands on the
        // line too; see OsEpisodes)
        FocusPivotSpec(customOffset = with(density) { 48.dp.toPx() }, stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() })
    }
    val rowFocus = rememberOsRowFocus()
    CompositionLocalProvider(LocalBringIntoViewSpec provides pivot) {
        LazyRow(
            // (one leading fade for every row of the page, critic round 3)
            modifier = Modifier.osLeadingFade(clearUntil = 34.dp, opaqueAt = 41.dp, tail = 10.dp),
            // (room for the card in focus to grow to the right without reaching the next one)
            horizontalArrangement = Arrangement.spacedBy(32.dp),
            contentPadding = PaddingValues(start = 48.dp, end = 360.dp)
        ) {
            itemsIndexed(videos, key = { _, v -> v.key }) { i, v ->
                // (the ones after the card in focus part for it, round 8: 264 dp grown by .12)
                Box(Modifier.osMakeRoom(rowFocus, i, 32.dp)) {
                    // (each card its own picture of the title while its still is on its way, or
                    // with none: every stand-in showed the one backdrop, critic film round 26)
                    val own = if (stills.isEmpty()) backdrop else if (i == 0) backdrop ?: stills[0] else stills[(i - 1) % stills.size]
                    ExtraCard(v, first = i == 0, last = i == videos.lastIndex, fallback = own) { onPlay(v) }
                }
            }
        }
    }
}

@Composable
private fun ExtraCard(video: TmdbVideoInfo, first: Boolean, last: Boolean, fallback: String? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // (a video whose still YouTube no longer has shows the title's own picture, dimmed, under its
    // play mark: an empty grey card read as one still loading, critic film round 16)
    // (and the same under every still until it has come, the still fading in over it: the card
    // never shows as an empty plate, critic film round 17, where the still was slow or YouTube's
    // grey "no picture" stood in for one)
    // (YouTube's sharp 16:9 still first, hq720, then the 4:3 one TMDB names, letterboxed and soft:
    // that one alone read as washed out beside the page's art, critic film round 21)
    var stillStage by remember(video.key) { mutableStateOf(0) }
    val stillGone = stillStage >= 2 || (stillStage == 1 && video.thumbnail.isNullOrBlank())
    var stillIn by remember(video.key) { mutableStateOf(false) }
    val standIn = !stillIn
    val stillContext = androidx.compose.ui.platform.LocalContext.current
    val stillRequest = remember(video.key, video.thumbnail, stillStage) {
        val url = if (stillStage == 0) "https://i.ytimg.com/vi/${video.key}/hq720.jpg" else video.thumbnail
        coil.request.ImageRequest.Builder(stillContext).data(url).crossfade(220).build()
    }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(180), label = "extraCard")
    // (the title's picture that never came counts as none: the type stands in, never blank glass,
    // critic film round 60's "Official Trailer 2")
    var fallbackGone by remember(fallback) { mutableStateOf(false) }
    val fallbackShown = !fallback.isNullOrBlank() && !fallbackGone
    val shape = RoundedCornerShape(Glass.CardCorner)
    Column(Modifier.width(264.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .focusProperties {
                    if (first) left = FocusRequester.Cancel
                    if (last) right = FocusRequester.Cancel
                }
                .onFocusChanged { focused = it.isFocused }
                // (grown to the right: from its middle the first one stood 16 dp past the page's
                // 48 dp line, critic film round 6)
                .glassLift(focused, shape, pinLeft = true)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.07f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
                .focusable()
        ) {
            if (!fallback.isNullOrBlank() && !fallbackGone) AsyncImage(
                model = fallback,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { fallbackGone = true },
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (stillIn) 0f else 0.8f }
            )
            // (the title's picture standing in reads as a picture, with a small play mark at its
            // foot that says it is a video: dimmed to half under nothing, it read as an empty grey
            // slab, critic film round 38)
            // Until its still has come (or with none), the card is set in type as an artless poster
            // is: a short rule over its own name in the display face, so two cards without stills no
            // longer show the same picture side by side (critic film round 21)
            // (with a picture of its own under it, no word set over it: "TRAILER 2" painted on
            // repeated the name under the card, critic film round 26; with none at all, the type)
            if (standIn && !fallbackShown) Column(
                Modifier.fillMaxSize().padding(start = 16.dp, end = 48.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                Box(Modifier.size(width = 22.dp, height = 2.dp).background(com.lumera.app.os.OsOn.lit.copy(alpha = 0.9f), RoundedCornerShape(1.dp)))
                Spacer(Modifier.height(8.dp))
                // (what kind it is, "TRAILER 2": its name stands under the card, and set here too it
                // was said twice, critic film round 22)
                Text(
                    osExtraKind(video.type, video.name),
                    color = Color.White.copy(alpha = 0.9f),
                    fontFamily = com.lumera.app.ui.theme.GlassFamily,
                    fontSize = 17.sp,
                    lineHeight = 21.sp,
                    letterSpacing = 1.6.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!stillGone) AsyncImage(
                model = stillRequest,
                contentDescription = video.name,
                contentScale = ContentScale.Crop,
                onSuccess = { st ->
                    // YouTube's own grey "no picture" (120 x 90) is no still
                    val w = st.result.drawable.intrinsicWidth
                    if (w in 1..130) stillStage++ else stillIn = true
                },
                onError = { stillStage++ },
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.45f))))
            // (on every card at rest, its own still or not, over the still at the foot's right: on
            // the stand-ins alone, under the still that covered it, it said two kinds of card,
            // critic film round 62)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 12.dp)
                    .graphicsLayer { alpha = 1f - lit }
                    .size(26.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
            // A play mark on the one in focus only: these play, they don't open a page (critic
            // round 2: a disc on every still sat over faces and the trailers' own lettering)
            Box(
                Modifier
                    // (in the corner, grown from the small one there: over the middle it lay on faces and
                    // the trailers' own lettering, critic film round 69)
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 12.dp)
                    // (on every card alike, the stand-in too: in focus only, critic film round 21)
                    // (in focus only, the episode cards' own dark disc and white mark: a faint one
                    // on a card still waiting for its still made one card look to be in another
                    // state, critic film round 27; a card waiting shows the title's own picture)
                    .graphicsLayer { val s = 0.85f + 0.15f * lit; scaleX = s; scaleY = s; alpha = lit }
                    .size(34.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    // (a hairline rim so the disc reads on a dark still as on a light one: on a dark robe it all
                    // but vanished, critic film round 28)
                    .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        // Its name on one line, level along the row, and under it in grey what it is and when it came
        // out ("Trailer  ·  Feb 2024"; critic film round 18: the names alone gave no kind or age and
        // repeated the still's own title). (A kind's own line above, round 4, pushed one name down.)
        Text(
            text = video.name,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium).themed(),
            color = Color.White.copy(alpha = 0.82f + 0.18f * lit),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = osExtraLine(video.type, video.publishedAt),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp).themed(),
            color = Color.White.copy(alpha = 0.5f + 0.2f * lit),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Neon Tokyo OS: the facts of a title at the foot of its page, as the Apple TV app's
 * "Information": when, how long, rated, genres, language, country, who made it. One press of
 * Down reaches it, and its pane lights faintly while it has the focus.
 */
@Composable
internal fun OsInformation(
    enrichment: TmdbEnrichment,
    series: Boolean,
    modifier: Modifier = Modifier,
    story: String? = null,
    /** What Play starts, in words ("4K  ·  Dolby Vision  ·  Atmos 7.1  ·  Remux"). */
    bestSource: String? = null,
    /** The languages of the subtitles the title's addons offer, in words. */
    subtitles: String? = null,
    /** The sound's languages: as made, and what the sources add ([osAudioLanguages]). */
    audio: String? = null,
    /** The streaming services it is on here, by name ("Netflix", "SVT Play"). */
    streaming: List<String> = emptyList()
) {
    val facts = remember(enrichment, series, bestSource, subtitles, audio, streaming) {
        buildList {
            enrichment.releaseInfo?.takeIf { it.isNotBlank() }?.let { add((if (series) "First aired" else "Released") to osLongDate(it)) }
            enrichment.runtimeMinutes?.takeIf { it > 0 }?.let { m ->
                add((if (series) "Episodes" else "Runtime") to if (m >= 60) "${m / 60} h ${m % 60} min".replace(" 0 min", "") else "$m min")
            }
            enrichment.ageRating?.takeIf { it.isNotBlank() }?.let { add("Rated" to it) }
            if (series) enrichment.status?.takeIf { it.isNotBlank() }?.let { add("Status" to it) }
            enrichment.genres.takeIf { it.isNotEmpty() }?.let { add("Genres" to it.take(3).joinToString(", ")) }
            // (with the sound's languages beside it once the sources are in, critic film round 26)
            if (audio != null) add("Audio" to audio) else enrichment.language?.let { code ->
                val name = runCatching { java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.ENGLISH) }.getOrNull()
                name?.takeIf { it.isNotBlank() && !it.equals(code, true) }?.let { add("Original language" to it.replaceFirstChar { c -> c.uppercase() }) }
            }
            // (named, not coded: "COUNTRY US" sat beside "27 February 2024", critic round 3)
            enrichment.countries?.takeIf { it.isNotEmpty() }?.let { add((if (it.size > 1) "Countries" else "Country") to it.take(3).joinToString(", ") { c -> osCountryName(c) }) }
            enrichment.directorMembers.takeIf { it.isNotEmpty() }?.let { add((if (series) "Created by" else "Directed by") to it.take(2).joinToString(", ") { p -> p.name }) }
            enrichment.writerMembers.takeIf { it.isNotEmpty() && !series }?.let { add("Written by" to it.take(2).joinToString(", ") { p -> p.name }) }
            val studios = if (series) enrichment.networks else enrichment.productionCompanies
            studios.takeIf { it.isNotEmpty() }?.let { add((if (series) "Network" else "Studio") to it.take(2).joinToString(", ") { c -> c.name }) }
            // (a series' makers named here in words, the ones whose logo the From row leaves out
            // first, critic film round 53)
            if (series) enrichment.productionCompanies.sortedBy { !it.logo.isNullOrBlank() }.takeIf { it.isNotEmpty() }
                ?.let { add("Production" to it.take(2).joinToString(", ") { c -> c.name }) }
            // (and how it plays here: the best source's picture and sound, and the subtitles there
            // are, as the Apple TV app's Information lists formats and languages, critic film
            // round 21)
            bestSource?.takeIf { it.isNotBlank() }?.let { add("Best source" to it) }
            subtitles?.takeIf { it.isNotBlank() }?.let { add("Subtitles" to it) }
            // (and where else it streams in Sweden, as the Apple TV and Google TV apps say it,
            // critic film round 30)
            streaming.takeIf { it.isNotEmpty() }?.let { add("Also streaming on" to it.take(3).joinToString(", ")) }
        }
    }
    val about = story?.trim()?.takeIf { it.length > 40 }
    if (facts.isEmpty() && about == null) return
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(200), label = "information")
    Column(
        modifier
            // (the words on the page's 48 dp line in 18 dp of glass: 12 dp read cramped beside
            // the other cards, critic film round 6)
            .padding(horizontal = 30.dp)
            .fillMaxWidth()
            // (open as the page's other sections are, no glass card round it: in focus only a
            // cyan rule grows under its heading, as OK does nothing here, the focus only brings
            // the facts up; critic film round 21: "only Information is boxed")
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Text(
            "Information",
            style = com.lumera.app.ui.components.NeonType.rowTitle().themed(),
            color = Color.White.copy(alpha = 0.9f + 0.1f * lit)
        )
        Box(
            Modifier
                .padding(top = 6.dp)
                .width(28.dp * lit)
                .height(2.dp)
                .background(com.lumera.app.os.OsOn.lit.copy(alpha = 0.9f * lit), RoundedCornerShape(1.dp))
        )
        Spacer(Modifier.height(6.dp))
        // The whole story, which the top of the page cuts to three lines (critic round 2: "the
        // synopsis can never be read in full")
        if (about != null) {
            Text(
                about,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp).themed(),
                color = Color.White.copy(alpha = 0.86f),
                // (some 85 letters to a line: at 760 dp it ran 115, critic round 3)
                modifier = Modifier.widthIn(max = 600.dp)
            )
            if (facts.isNotEmpty()) Spacer(Modifier.height(20.dp))
        }
        // Four to a line, each a small label over its value
        facts.chunked(4).forEachIndexed { line, row ->
            if (line > 0) Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(
                            label.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.1.sp).themed(),
                            color = Color.White.copy(alpha = 0.5f),
                            maxLines = 1
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            value,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp).themed(),
                            color = Color.White.copy(alpha = 0.86f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** "2024-02-27" as "27 February 2024" (anything else as it came). */
internal fun osLongDate(iso: String): String = runCatching {
    val d = java.time.LocalDate.parse(iso.trim().take(10))
    "${d.dayOfMonth} ${d.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)} ${d.year}"
}.getOrDefault(iso)

/** A country's English name for an ISO code ("US" gives "United States"); anything else as given. */
internal fun osCountryName(code: String): String {
    val c = code.trim()
    if (c.length != 2 || !c.all { it.isLetter() }) return c
    val name = runCatching { java.util.Locale("", c.uppercase()).getDisplayCountry(java.util.Locale.ENGLISH) }.getOrNull()
    return name?.takeIf { it.isNotBlank() && !it.equals(c, true) } ?: c
}

/** Subtitle languages in words, the most offered first ("Swedish, English, Danish"), at most four. */
internal fun osSubtitleLanguages(codes: List<String?>): String? {
    val names = codes.mapNotNull { c ->
        val code = c?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        when (code) {
            "sv", "swe" -> "Swedish"
            "en", "eng" -> "English"
            "no", "nor", "nb", "nob", "nn", "nno" -> "Norwegian"
            "da", "dan" -> "Danish"
            "fi", "fin" -> "Finnish"
            else -> runCatching { java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.ENGLISH) }.getOrNull()
                ?.takeIf { it.isNotBlank() && !it.equals(code, true) }
                ?.replaceFirstChar { it.uppercase() }
        }
    }
    if (names.isEmpty()) return null
    return names.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(4).joinToString(", ") { it.key }
}

/**
 * Neon Tokyo OS: a company's name for a "From" tile in words, its trade words off the end
 * ("Michael De Luca Productions" is "Michael De Luca", "Warner Bros. Pictures" "Warner Bros."), so
 * a name stands on one line as a logo does (critic film round 24: two-line names beside one-line
 * logos read as two kinds of tile). A name that is only such words keeps them.
 */
internal fun osStudioShort(name: String): String {
    val trade = setOf(
        "productions", "production", "pictures", "picture", "entertainment", "studios", "studio",
        "films", "film", "company", "inc", "inc.", "llc", "ltd", "ltd.", "media", "co.", "corporation"
    )
    val words = name.trim().split(Regex("\\s+")).toMutableList()
    while (words.size > 1 && words.last().lowercase().trimEnd(',') in trade) words.removeAt(words.lastIndex)
    // (a comma left before "Inc." goes with it)
    return words.joinToString(" ").trimEnd(',', ' ').ifBlank { name.trim() }
}

/**
 * The sound's languages for Information, as Apple's lists them: the language it was made in, then
 * what the sources' names say they have beyond it, each with how many sources have it ("English
 * (original)  ·  Multi-audio in 2 of 9 sources  ·  Audio description in 1"); null with nothing to say
 * (critic film round 26: Information gave subtitles, not the sound's languages).
 */
internal fun osAudioLanguages(original: String?, releases: List<String>): String? {
    val made = original?.takeIf { it.isNotBlank() }?.let { "$it (original)" }
    val total = releases.size
    val counts = linkedMapOf<String, Int>()
    for (r in releases) {
        val said = osSourceLanguages(r)?.split(", ").orEmpty()
        // (subtitles are Information's own line: only what is heard counts here)
        for (tag in said) if (tag != "Nordic subs" && tag != "SDH") counts[tag] = (counts[tag] ?: 0) + 1
    }
    val more = counts.entries.sortedByDescending { it.value }.map { (tag, n) ->
        when {
            n == total && total > 1 -> "$tag in every source"
            n == 1 && total == 1 -> tag
            else -> "$tag in $n of $total source${if (total == 1) "" else "s"}"
        }
    }
    return (listOfNotNull(made) + more).takeIf { it.isNotEmpty() }?.joinToString("  \u00B7  ")
}
