package com.lumera.app.youtube.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.Forest
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.SportsHockey
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions
import com.lumera.app.ui.motion.osLeadingFade
import com.lumera.app.ui.motion.osTrailingFade
import com.lumera.app.youtube.YtRow

/** Neon Tokyo OS: a subject one can be in the mood for, its own colour and sign, and what YouTube is asked for it. */
internal class Subject(val name: String, /** a shelf's name and what is searched for it */ private val ways: List<Pair<String, String>>, val tint: Color, val icon: ImageVector) {
    /** Its shelves, another first each evening: the same page met one every evening (critic, 26 Dec, round 2). */
    val shelves: List<Pair<String, String>> get() = com.lumera.app.youtube.YtPassed.tonight(ways, 1).let { first -> first + ways.filter { it !in first } }
}

/** Neon Tokyo OS: the doors over Explore, the calm and the wide ones first. */
internal val SUBJECTS = listOf(
    Subject("Nature", listOf("Documentaries" to "nature documentary", "Wildlife" to "wildlife film 4k", "The ocean" to "ocean documentary"), Color(0xFF2E9E6B), Icons.Rounded.Forest),
    Subject("Travel", listOf("Documentaries" to "travel documentary", "City walks" to "walking tour city", "By train" to "train journey"), Color(0xFF2F8FC4), Icons.Rounded.FlightTakeoff),
    Subject("Cooking", listOf("Recipes" to "cooking", "Chefs at home" to "chef cooks at home", "Street food" to "street food"), Color(0xFFD9822B), Icons.Rounded.Restaurant),
    Subject("Science", listOf("Explained" to "science explained", "Physics" to "physics documentary", "How it works" to "how it works engineering"), Color(0xFF6C63D9), Icons.Rounded.Science),
    Subject("Comedy", listOf("Stand-up" to "stand up comedy", "Sketches" to "comedy sketch", "Funny interviews" to "funny interview"), Color(0xFFD94F87), Icons.Rounded.TheaterComedy),
    Subject("Tech", listOf("Reviews" to "tech review", "How computers work" to "how computers work", "New gadgets" to "gadgets this month"), Color(0xFF3C7DD9), Icons.Rounded.Memory),
    Subject("Ice hockey", listOf("Highlights" to "ice hockey highlights", "SHL" to "SHL h\u00F6jdpunkter", "NHL" to "NHL highlights"), Color(0xFF35A7B8), Icons.Rounded.SportsHockey),
    Subject("Football", listOf("Highlights" to "football highlights", "Allsvenskan" to "Allsvenskan h\u00F6jdpunkter", "Champions League" to "Champions League highlights"), Color(0xFF4C9A3A), Icons.Rounded.SportsSoccer),
    Subject("Cars", listOf("Reviews" to "car review", "Restorations" to "car restoration", "Classics" to "classic car drive"), Color(0xFFC4483C), Icons.Rounded.DirectionsCar),
    Subject("Space", listOf("Documentaries" to "space documentary", "Astronomy" to "astronomy explained", "Launches" to "rocket launch"), Color(0xFF4B55B8), Icons.Rounded.RocketLaunch),
    Subject("History", listOf("Documentaries" to "history documentary", "The ancient world" to "ancient history documentary", "The 20th century" to "history of the 20th century"), Color(0xFFB08A46), Icons.Rounded.AccountBalance),
    Subject("Trailers", listOf("Official trailers" to "official trailer", "New films" to "new movie trailer", "Series" to "series trailer"), Color(0xFF9A4BC4), Icons.Rounded.Movie),
    Subject("Concerts", listOf("Whole concerts" to "live concert full", "Festivals" to "festival full set", "Live sessions" to "live session"), Color(0xFFC43F9B), Icons.Rounded.MusicNote),
    Subject("Calm", listOf("Scenery" to "relaxing scenery 4k", "Rain" to "rain sounds window", "Slow journeys" to "slow train ride 4k"), Color(0xFF4E8F86), Icons.Rounded.Spa)
)

/** What a subject's page can be narrowed to, and what YouTube calls it. */
internal val KINDS = listOf(
    "All" to 0, "Long" to SearchOptions.DURATION_OVER_20, "4\u201320 min" to SearchOptions.DURATION_BETWEEN_4_20,
    "New this week" to SearchOptions.UPLOAD_DATE_THIS_WEEK, "Live now" to SearchOptions.FEATURE_LIVE
)

/** What of an answer stands on a subject's page, its later pages too: none turned down, what has been seen last. */
internal fun onSubject(r: YtRow): YtRow = r.copy(items = (com.lumera.app.youtube.HomeRows.recommended(r)?.items.orEmpty()).filter { it.playable && !it.isShorts }
    .partition { !com.lumera.app.youtube.LocalResume.done(it.id) }.let { (fresh, seen) -> fresh + seen })

/**
 * Neon Tokyo OS: Explore's first row, a door to each of [SUBJECTS]: the tab was YouTube's own four
 * pages, music first, and nothing else could be explored in it (critic of finding something to
 * watch, 26 Dec).
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun SubjectDoors(state: LazyListState, first: FocusRequester, onFocused: () -> Unit, onOpen: (Subject) -> Unit) {
    val gutter = LocalYtGutter.current
    val density = LocalDensity.current
    // (a row inside the page's own pivot scrolls by its own: the last doors were never brought in)
    val pivot = remember(density, gutter) { com.lumera.app.ui.home.FocusPivotSpec(customOffset = with(density) { gutter.toPx() }) }
    CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot) { LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth().focusRestorer { if (state.firstVisibleItemIndex == 0) first else FocusRequester.Default }
            .osLeadingFade(clearUntil = gutter - Yt.CardGap, opaqueAt = gutter - 5.dp)
            .osTrailingFade(gutter + 72.dp, clear = 14.dp) { state.canScrollForward },
        contentPadding = PaddingValues(start = gutter, end = gutter, top = 10.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        itemsIndexed(SUBJECTS, key = { _, s -> s.name }) { i, s ->
            Door(s, if (i == 0) Modifier.focusRequester(first) else Modifier, onFocused) { onOpen(s) }
        }
    } }
}

@Composable
private fun Door(s: Subject, modifier: Modifier, onFocused: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "door")
    Box(
        modifier
            .width(148.dp)
            .height(76.dp)
            .graphicsLayer { val z = 1f + 0.06f * lit; scaleX = z; scaleY = z }
            .ytFocusRing(Yt.GlowCore, Yt.CardCorner) { lit }
            .clip(RoundedCornerShape(Yt.CardCorner))
            // (the subject's colour deep enough for white words over all of it)
            .background(Brush.linearGradient(listOf(lerp(s.tint, Yt.Night, 0.28f), lerp(s.tint, Yt.Night, 0.66f))))
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        // (its sign large and leaning out of the corner, as on a sleeve)
        Icon(
            s.icon, null, tint = Color.White.copy(alpha = 0.26f),
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = 10.dp, y = 12.dp).size(66.dp)
                .graphicsLayer { rotationZ = -12f; val z = 1f + 0.08f * lit; scaleX = z; scaleY = z }
        )
        Text(s.name, style = Yt.body(15.sp, Color.White, FontWeight.SemiBold), maxLines = 1, modifier = Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 10.dp))
    }
}
