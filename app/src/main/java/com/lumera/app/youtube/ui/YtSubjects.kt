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
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtRow
import com.lumera.app.youtube.YtScreen
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull

/** Neon Tokyo OS: a subject one can be in the mood for, its own colour and sign, and what YouTube is asked for it. */
internal class Subject(val name: String, private val queries: List<String>, val tint: Color, val icon: ImageVector) {
    /** This evening's way of asking, another tomorrow: the same page met one every evening (critic, 26 Dec, round 2). */
    val query: String get() = com.lumera.app.youtube.YtPassed.tonight(queries, 1).firstOrNull() ?: queries.first()
}

/** Neon Tokyo OS: the doors over Explore, the calm and the wide ones first. */
internal val SUBJECTS = listOf(
    Subject("Nature", listOf("nature documentary", "wildlife film 4k", "ocean documentary"), Color(0xFF2E9E6B), Icons.Rounded.Forest),
    Subject("Travel", listOf("travel documentary", "walking tour city", "train journey"), Color(0xFF2F8FC4), Icons.Rounded.FlightTakeoff),
    Subject("Cooking", listOf("cooking", "chef cooks at home", "street food"), Color(0xFFD9822B), Icons.Rounded.Restaurant),
    Subject("Science", listOf("science explained", "physics documentary", "how it works engineering"), Color(0xFF6C63D9), Icons.Rounded.Science),
    Subject("Comedy", listOf("stand up comedy", "comedy sketch", "funny interview"), Color(0xFFD94F87), Icons.Rounded.TheaterComedy),
    Subject("Tech", listOf("tech review", "how computers work", "gadgets this month"), Color(0xFF3C7DD9), Icons.Rounded.Memory),
    Subject("Ice hockey", listOf("ice hockey highlights", "SHL h\u00F6jdpunkter", "NHL highlights"), Color(0xFF35A7B8), Icons.Rounded.SportsHockey),
    Subject("Football", listOf("football highlights", "Allsvenskan h\u00F6jdpunkter", "Champions League highlights"), Color(0xFF4C9A3A), Icons.Rounded.SportsSoccer),
    Subject("Cars", listOf("car review", "car restoration", "classic car drive"), Color(0xFFC4483C), Icons.Rounded.DirectionsCar),
    Subject("Space", listOf("space documentary", "astronomy explained", "rocket launch"), Color(0xFF4B55B8), Icons.Rounded.RocketLaunch),
    Subject("History", listOf("history documentary", "ancient history documentary", "history of the 20th century"), Color(0xFFB08A46), Icons.Rounded.AccountBalance),
    Subject("Trailers", listOf("official trailer", "new movie trailer", "series trailer"), Color(0xFF9A4BC4), Icons.Rounded.Movie),
    Subject("Concerts", listOf("live concert full", "festival full set", "live session"), Color(0xFFC43F9B), Icons.Rounded.MusicNote),
    Subject("Calm", listOf("relaxing scenery 4k", "rain sounds window", "slow train ride 4k"), Color(0xFF4E8F86), Icons.Rounded.Spa)
)

/** What a subject's page can be narrowed to, and what YouTube calls it. */
private val KINDS = listOf(
    "All" to 0, "Long" to SearchOptions.DURATION_OVER_20, "4\u201320 min" to SearchOptions.DURATION_BETWEEN_4_20,
    "New this week" to SearchOptions.UPLOAD_DATE_THIS_WEEK, "Live now" to SearchOptions.FEATURE_LIVE
)

/** What of an answer stands on a subject's page, its later pages too. */
internal fun onSubject(r: YtRow): YtRow = r.copy(items = r.items.filter { it.playable && !it.isShorts })

/** What YouTube has on [s]; an empty row when it has none, null when it didn't answer. */
private suspend fun found(s: Subject, options: Int): YtRow? {
    val asked = System.currentTimeMillis()
    var failed = false
    val r = YtEngine.search(s.query, options or SearchOptions.TYPE_VIDEO).catch { failed = true }.firstOrNull()?.firstOrNull()
    if (r != null) return onSubject(r).copy(title = s.name)
    return if (failed || YtEngine.noAnswerAt >= asked || !YtPlayback.onlineNow()) null else YtRow(s.name, emptyList(), null, 0)
}

/** [s]'s own page. */
internal fun subjectPage(s: Subject): YtScreen.Grid =
    YtScreen.Grid(s.name, "EXPLORE", kinds = KINDS.map { (name, options) -> name to suspend { found(s, options) } }) { found(s, 0) }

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
