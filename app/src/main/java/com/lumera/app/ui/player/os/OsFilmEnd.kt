package com.lumera.app.ui.player.os

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.data.tmdb.TmdbMetaPreview
import com.lumera.app.ui.components.NeonPalette
import com.lumera.app.ui.player.base.PlayerEdge

/** How small the film gets in the corner while its credits roll beside what to watch next. */
internal const val FILM_END_SCALE = 0.46f

/** Where the shrunk film's top stands. */
internal val FilmEndTop = 36.dp

/**
 * Neon Tokyo OS: a film's credits are rolling. The film steps back into the top left corner
 * (the player scales it, [FILM_END_SCALE]) and still plays there; beside it, its title and the
 * keys; under it, "More like this", the first poster in focus. OK opens that title's page, Back
 * gives the credits the whole screen again (critic film round 3: Netflix's post-play).
 */
@Composable
internal fun OsFilmEnd(
    title: String,
    items: List<TmdbMetaPreview>,
    onOpen: (TmdbMetaPreview) -> Unit,
    modifier: Modifier = Modifier,
    /** What the profile thought of the film (-1, 1, 2; 0 not said), and saying it; null: no rating. */
    rating: Int = 0,
    onRate: ((Int) -> Unit)? = null,
    /** A scene the film keeps in or after its credits ("A scene after the credits"), or null. */
    scene: String? = null,
    /** Its colours, a stripe for each part of it, sliding in under it; null with too little of it seen. */
    colours: IntArray? = null
) {
    // (Back gives the credits the screen again: with a scene to come, that is what it is for)
    val backWord = if (scene != null) "Stay for the scene" else "Watch the credits"
    val first = remember { FocusRequester() }
    val like = remember { FocusRequester() }
    // The pick in focus in the row (the last one while the rating has focus)
    var picked by remember(items) { mutableStateOf(items.firstOrNull()) }
    // The rating in focus: the keys say what they do there, the pick below fades back
    var rating_ by remember { mutableStateOf(false) }
    var rateFocus by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(450)
        runCatching { first.requestFocus() }
        android.util.Log.i("NeonMoments", "film end shown: ${items.size} to offer")
    }
    Box(modifier.fillMaxSize()) {
        // The night under the row, deepening to the foot (the film's corner stays clear above it)
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.5f to Color(0x99050812), 1f to Color(0xF2050812)))
        )
        // The film in its own colours, under its picture and as wide as it: what its ticket carries
        if (colours != null) OsFilmBand(
            colours, width = 960.dp * FILM_END_SCALE, height = 9.dp,
            modifier = Modifier.padding(start = PlayerEdge, top = FilmEndTop + 540.dp * FILM_END_SCALE + 10.dp)
        )
        // (named the first few times, right under it: a bare band read as a second progress bar,
        // critic film round 68, and at the end of the row's head as that row's button, round 69)
        if (colours != null) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val named = remember { OsFilmColours.named(context) }
            if (named) Text(
                "The film\u2019s colours",
                color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.padding(start = PlayerEdge, top = FilmEndTop + 540.dp * FILM_END_SCALE + 23.dp).width(960.dp * FILM_END_SCALE)
            )
        }
        // Beside the film: what is ending and what the viewer thought of it, then the pick in
        // focus below (its name, facts and story, critic film round 5: the column stood half
        // empty and "OK Open its page" under the film's own title read as that film's page)
        Column(
            Modifier
                .padding(start = PlayerEdge + 442.dp + 32.dp, top = FilmEndTop + 4.dp, end = PlayerEdge)
        ) {
            // (grey, as the player's other small heads, SUBTITLES, SCENES, SOURCES: the one cyan
            // head is the pick's, WATCH NEXT, critic film round 27)
            Text(
                "CREDITS",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.4.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                title,
                color = Color.White,
                fontSize = 22.sp,
                lineHeight = 27.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // A scene still to come in the credits, so the viewer stays for it (TMDB's keywords)
            if (scene != null) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Rounded.Theaters,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.82f),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(scene, color = Color.White.copy(alpha = 0.82f), fontSize = 15.sp, maxLines = 1)
                }
            }
            // How was it: Up from the row (Netflix's thumbs, with a third for a favourite); it
            // steers the profile's own rows and goes to Trakt when linked
            if (onRate != null) {
                Spacer(Modifier.height(10.dp))
                OsRateButtons(
                    modifier = Modifier.onFocusChanged { rating_ = it.hasFocus },
                    rating = rating,
                    onRate = onRate,
                    wide = true,
                    modifierOf = { key ->
                        (if (key == 1) Modifier.focusRequester(like) else Modifier)
                            .onFocusChanged { if (it.isFocused) rateFocus = key }
                    }
                )
            }
            // (with the rating in focus: its keys and the way back to the credits, and the pick
            // below stays, faded, where Down goes: the column stood empty beside the film and
            // "Back" was not said, critic film round 9)
            if (rating_) {
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    // (on the one chosen OK takes it back; on another it changes to that one,
                    // critic film round 12: "Change rating" on the chosen pill said neither)
                    EndKey("OK", when {
                        rating == 0 -> "Rate it"
                        rateFocus == rating -> "Remove rating"
                        else -> "Change rating"
                    })
                    EndKey("Back", backWord)
                }
            }
            // (quieter while the rating has the focus, never so faint it reads as switched off:
            // at .42 its title stood at 4.1:1 and its story at 2.6:1, whole-OS round 56; and
            // headed by what it is, the pick to watch next)
            // (the head keeps its whole cyan while the rating has the focus, as UP NEXT and TOP
            // RESULT do: dimmed with the pick it read teal, critic film round 33)
            picked?.let { p -> Column {
                Spacer(Modifier.height(16.dp))
                Text(
                    "WATCH NEXT",
                    color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp
                )
                Spacer(Modifier.height(6.dp))
                // (a still of the pick beside its words, so the column shows where OK goes: words
                // alone read as notes about the film just seen, critic film round 11)
                // (the still 120 x 68 and the facts on the name's line: with two lines of story
                // the block ran into "More like this", critic film round 33)
                Row(Modifier.alpha(if (rating_) 0.7f else 1f), verticalAlignment = Alignment.Top) {
                p.backdrop?.takeIf { it.isNotBlank() }?.let { still ->
                    AsyncImage(
                        model = still,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(120.dp)
                            .height(68.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.width(16.dp))
                }
                Column(Modifier.weight(1f)) {
                // (the kind only for a series: under a film's credits, every title of More like
                // this a film, "Film · 2021" said what the row already does, critic film round 60)
                val facts = listOfNotNull(
                    if (p.type == "series") "Series" else null,
                    p.releaseInfo?.take(4)?.takeIf { y -> y.length == 4 && y.all { it.isDigit() } }
                    // (no "★ 7.8": TMDB's score beside the IMDb 8.0 that search and the page show for
                    // the same film read as two ratings, critic film round 24; its page has IMDb's)
                ).joinToString("  ·  ")
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        append(p.name)
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, fontWeight = FontWeight.Normal))
                        append("   $facts")
                        pop()
                    },
                    color = Color.White.copy(alpha = 0.96f),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                p.description?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(3.dp))
                    // (on a whole word, critic film round 19: "finds hi…"; two lines, the
                    // column no taller than the still beside it: one said nothing, "Paul
                    // Atreides, a brilliant and…", critic film round 32)
                    com.lumera.app.os.OsWholeWordText(
                        it,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        maxLines = 2
                    )
                }
                }
                }
                if (!rating_) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        EndKey("OK", "Open its page")
                        EndKey("Back", backWord)
                    }
                }
            } }
        }
        // Under it: what to watch next
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(bottom = 26.dp)
        ) {
            Text(
                "More like this",
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = PlayerEdge)
            )
            Spacer(Modifier.height(12.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(start = PlayerEdge, end = PlayerEdge)
            ) {
                // (the ones out at home first, then those still to come or in cinemas only, with
                // their chip: "Dune: Part Three" stood among them as if it played, critic film
                // round 46)
                val shown = items.take(10).sortedBy { com.lumera.app.os.OsComingSoon.rowChip(it.releaseDate, film = it.type == "movie") != null }
                itemsIndexed(shown, key = { _, it -> it.tmdbId }) { i, item ->
                    // (Up from any poster: the rating, "Like it" first)
                    val up = if (onRate != null) Modifier.focusProperties { this.up = like } else Modifier
                    EndPoster(item, up.then(if (i == 0) Modifier.focusRequester(first) else Modifier), onFocused = { picked = item }) { onOpen(item) }
                }
            }
        }
    }
}

@Composable
private fun EndPoster(item: TmdbMetaPreview, modifier: Modifier, onFocused: () -> Unit, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val lift by animateFloatAsState(if (focused) 1.07f else 1f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "endPoster")
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.width(100.dp)) {
        Box(
            modifier
                .size(width = 100.dp, height = 150.dp)
                .graphicsLayer { scaleX = lift; scaleY = lift }
                .clip(shape)
                .background(Color(0xFF101828))
                .border(if (focused) 2.dp else 0.dp, if (focused) com.lumera.app.ui.motion.OsLookLight.ring else Color.Transparent, shape)
                .clickable(interactionSource = source, indication = null, onClick = onClick)
                .focusable(interactionSource = source)
        ) {
            if (item.poster != null) {
                AsyncImage(model = item.poster, contentDescription = item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    item.name,
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 13.sp,
                    maxLines = 3,
                    modifier = Modifier.align(Alignment.Center).padding(8.dp)
                )
            }
            // A title not out at home says so, as the title page's rows do ("In cinemas")
            val notOut = remember(item.releaseDate, item.type) { com.lumera.app.os.OsComingSoon.rowChip(item.releaseDate, film = item.type == "movie") }
            if (notOut != null) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(40.dp)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                )
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(7.dp))
                        .border(1.dp, Color.White.copy(alpha = if (focused) 0.95f else 0.6f), RoundedCornerShape(7.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(notOut, color = Color.White, style = androidx.tv.material3.MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // (no name under each poster: the one in focus is named whole in the column on the right,
        // where a name cut to "Episo…" under it said less, critic film round 5)
    }
}

/** A key in its chip, then the word, as every hint over the film says it. */
@Composable
private fun EndKey(key: String, word: String) {
    // (round 7: the OS's one keycap)
    com.lumera.app.os.OsKeyHint(key, word)
}
