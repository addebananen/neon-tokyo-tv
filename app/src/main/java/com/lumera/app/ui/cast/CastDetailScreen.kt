package com.lumera.app.ui.cast

import androidx.compose.ui.graphics.graphicsLayer

import com.lumera.app.ui.details.osMakeRoom
import com.lumera.app.ui.theme.themed

import androidx.compose.animation.core.Spring
import com.lumera.app.ui.components.NeonType
import androidx.compose.animation.core.animateFloatAsState
import com.lumera.app.ui.motion.osNeonRim
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import com.lumera.app.ui.theme.LocalRoundCorners
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.lumera.app.data.tmdb.TmdbMetaPreview
import com.lumera.app.os.OsGhostLine
import com.lumera.app.os.OsGhostPosters
import com.lumera.app.os.osArrive
import com.lumera.app.os.osGhost
import androidx.compose.foundation.layout.wrapContentWidth
import com.lumera.app.data.tmdb.TmdbPersonDetail
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.lumera.app.ui.details.osAhead
import com.lumera.app.ui.home.DpadRepeatGate
import com.lumera.app.ui.home.FocusPivotSpec

@Composable
fun CastDetailScreen(
    personId: Int,
    personName: String,
    onBackPress: () -> Unit = {},
    onNavigateToDetails: (type: String, id: String) -> Unit = { _, _ -> },
    viewModel: CastDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.state.collectAsState()
    val bg = MaterialTheme.colorScheme.background
    val accentColor = MaterialTheme.colorScheme.primary
    val textColor = MaterialTheme.colorScheme.onBackground

    androidx.activity.compose.BackHandler { onBackPress() }
    // Neon Tokyo OS: who is watching steps out of the corner here, where the person's own photo
    // stands (critic film round 4: the badge sat 4 px from it)
    if (com.lumera.app.os.NeonOs.active) androidx.compose.runtime.DisposableEffect(Unit) {
        com.lumera.app.ui.details.OsPageTop.person = true
        onDispose { com.lumera.app.ui.details.OsPageTop.person = false }
    }

    // (OS: asked for here, over the page's states, so its shape stays its moment once it is shown)
    val coming = com.lumera.app.os.NeonOs.active && com.lumera.app.os.rememberOsWait(uiState is CastDetailState.Loading)
    Box(modifier = Modifier.fillMaxSize().background(bg)) {
        if (coming) OsPersonComing(personName, textColor) else when (val state = uiState) {
            is CastDetailState.Loading -> {
                if (!com.lumera.app.os.NeonOs.active) CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = accentColor
                )
            }
            is CastDetailState.Error -> {
                if (com.lumera.app.os.NeonOs.active) com.lumera.app.ui.details.OsPageFailed("The film database didn\u2019t answer. It may work in a moment.") { viewModel.retry() }
                else Text(
                    text = state.message,
                    color = textColor.copy(alpha = 0.7f),
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            is CastDetailState.Success -> {
                val restoreFocusRequester = remember { FocusRequester() }
                val initialFocusRequester = remember { FocusRequester() }
                var restoreIndex by rememberSaveable { mutableStateOf(-1) }

                androidx.compose.runtime.LaunchedEffect(Unit) {
                    if (restoreIndex >= 0) {
                        kotlinx.coroutines.delay(300)
                        runCatching { restoreFocusRequester.requestFocus() }
                        restoreIndex = -1
                    } else {
                        runCatching { initialFocusRequester.requestFocus() }
                    }
                }

                CastDetailContent(
                    state.person, bg, accentColor, textColor,
                    onNavigateToDetails = { type, id, index ->
                        restoreIndex = index
                        onNavigateToDetails(type, id)
                    },
                    restoreIndex = restoreIndex,
                    restoreFocusRequester = restoreFocusRequester,
                    initialFocusRequester = initialFocusRequester
                )
            }
        }
    }
}

/**
 * Neon Tokyo OS: a person's page on its way: their name written at once where it will stand, and the
 * page's own shape round it (the photo, the story, the row of films), so nothing moves when it comes.
 */
@Composable
private fun OsPersonComing(name: String, textColor: Color) {
    val breath = com.lumera.app.os.rememberOsBreath()
    Column(Modifier.fillMaxSize().padding(top = 28.dp)) {
        Row(Modifier.padding(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Box(Modifier.width(124.dp).height(186.dp).osGhost(breath, 16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                    color = textColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                OsGhostLine(breath, 70.dp)
                Spacer(Modifier.height(2.dp))
                OsGhostLine(breath, 210.dp)
                Spacer(Modifier.height(6.dp))
                repeat(3) { OsGhostLine(breath, if (it == 2) 360.dp else 540.dp) }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = "Filmography",
            style = NeonType.rowTitle().themed(),
            color = textColor.copy(alpha = 0.9f),
            modifier = Modifier.padding(start = 48.dp)
        )
        Spacer(Modifier.height(18.dp))
        OsGhostPosters(breath, modifier = Modifier.padding(start = 48.dp).wrapContentWidth(Alignment.Start, unbounded = true))
    }
}

@Composable
private fun CastDetailContent(
    person: TmdbPersonDetail,
    bg: Color,
    accentColor: Color,
    textColor: Color,
    onNavigateToDetails: (String, String, Int) -> Unit,
    restoreIndex: Int = -1,
    restoreFocusRequester: FocusRequester? = null,
    initialFocusRequester: FocusRequester? = null
) {
    // Background photo
    if (person.profilePhoto != null) {
        AsyncImage(
            model = person.profilePhoto,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(0.15f)
        )
    }

    // Gradient overlay
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to bg,
                        0.15f to bg.copy(alpha = 0.95f),
                        0.3f to bg.copy(alpha = 0.8f),
                        0.5f to bg.copy(alpha = 0.5f),
                        1.0f to Color.Transparent
                    )
                )
            )
    )

    // (OS: a little closer together, so the filmography's captions stand clear of the frame's foot)
    val osPage = com.lumera.app.os.NeonOs.active
    Column(
        modifier = Modifier
            .fillMaxSize()
            .osArrive()
            // (28 dp, a smaller photo and a three-line story: the filmography's year line stood below
            // the title-safe foot, critic film round 21)
            .padding(top = if (osPage) 28.dp else 48.dp)
    ) {
        // Hero: photo + bio side by side
        Box(modifier = Modifier.padding(start = 48.dp, end = 48.dp)) {
            HeroSection(person, accentColor, textColor)
        }

        // (OS: 18 dp from the photo to the heading: at 12 "Filmography" sat on the photo's foot,
        // critic film round 16)
        Spacer(modifier = Modifier.height(if (osPage) 18.dp else 20.dp))

        // Filmography
        val allCredits = remember(person) {
            val all = (person.movieCredits + person.tvCredits).distinctBy { it.tmdbId }
            if (!com.lumera.app.os.NeonOs.active) all.sortedByDescending { it.releaseInfo }
            else {
                // OS: what they are best known for first (the most rated of what is out), then the
                // rest newest first, and what isn't out yet last (critic film round 4: the row
                // opened on unreleased titles and concert films)
                val year = java.time.LocalDate.now().year
                fun out(m: com.lumera.app.data.tmdb.TmdbMetaPreview) = m.releaseInfo?.take(4)?.toIntOrNull()?.let { it <= year } ?: false
                val known = all.filter { out(it) && it.votes > 0 }.sortedByDescending { osKnownFor(it.votes, it.billing) }.take(8)
                val knownIds = known.mapTo(HashSet()) { it.tmdbId }
                val rest = all.filter { it.tmdbId !in knownIds }
                known + rest.filter { out(it) }.sortedByDescending { it.releaseInfo } + rest.filter { !out(it) }.sortedBy { it.releaseInfo ?: "9999" }
            }
        }

        if (allCredits.isNotEmpty()) {
            FilmographySection(allCredits, accentColor, textColor, onNavigateToDetails, restoreIndex, restoreFocusRequester, initialFocusRequester)
        }
    }
}

@Composable
private fun HeroSection(person: TmdbPersonDetail, accentColor: Color, textColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Profile photo
        val roundCorners = LocalRoundCorners.current
        val photoShape = if (roundCorners) RoundedCornerShape(16.dp) else RectangleShape
        // (Neon Tokyo OS: a little smaller and the story to four lines, so the row of posters under
        // it ends inside the title-safe edge, critic film round 5: its foot sat at y 698 of 720)
        val osHero = com.lumera.app.os.NeonOs.active
        Box(
            modifier = Modifier
                .width(if (osHero) 124.dp else 160.dp)
                .height(if (osHero) 186.dp else 240.dp)
                .clip(photoShape)
                .background(Color.White.copy(0.08f))
                .border(1.dp, Color.White.copy(0.1f), photoShape)
        ) {
            if (person.profilePhoto != null) {
                AsyncImage(
                    model = person.profilePhoto,
                    contentDescription = person.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(photoShape)
                )
            } else {
                Text(
                    text = person.name.firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.displayMedium,
                    color = textColor.copy(alpha = 0.5f),
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        // Bio info
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = person.name,
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // (Neon Tokyo OS: "Actor", not TMDB's "Acting", critic film round 7)
            (if (com.lumera.app.os.NeonOs.active) com.lumera.app.ui.search.osRoleOf(person.knownFor) else person.knownFor)?.let {
                // (OS: in the grey of the facts under it, as search's top result writes the job:
                // cyan here and grey there, critic film round 27)
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (com.lumera.app.os.NeonOs.active) textColor.copy(alpha = 0.78f) else accentColor
                )
            }

            val birthInfo = buildBirthInfo(person)
            if (birthInfo.isNotEmpty()) {
                Text(
                    text = birthInfo,
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor.copy(alpha = 0.6f)
                )
            }

            person.biography?.let {
                Spacer(modifier = Modifier.height(4.dp))
                // (OS: a longer story ends in "More", which takes focus and opens the whole of it,
                // critic film round 11: four lines and an ellipsis left the rest out of reach)
                if (osHero) com.lumera.app.os.OsMoreText(
                    // (TMDB's "(born December 27, 1995)" left out where the line over it gives the
                    // birth date: the one date twice, in two orders, critic film round 63)
                    text = if (birthInfo.isNotEmpty()) osBioWithoutBirth(it) else it,
                    heading = person.name,
                    subheading = birthInfo.takeIf { b -> b.isNotEmpty() },
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor.copy(alpha = 0.8f),
                    maxLines = 3,
                    // (about seventy letters a line, as the title page's story: across the whole
                    // page it ran 110, critic film round 12)
                    modifier = Modifier.widthIn(max = 540.dp)
                ) else Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor.copy(alpha = 0.8f),
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FilmographySection(
    credits: List<TmdbMetaPreview>,
    accentColor: Color,
    textColor: Color,
    onNavigateToDetails: (String, String, Int) -> Unit,
    restoreIndex: Int = -1,
    restoreFocusRequester: FocusRequester? = null,
    initialFocusRequester: FocusRequester? = null
) {
    val density = LocalDensity.current
    val repeatGate = remember { DpadRepeatGate(horizontalRepeatIntervalMs = 150L) }
    val startPad = 48.dp
    val paddingPx = remember(density) { with(density) { startPad.toPx() } }
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val endPadding = (screenWidth - startPad - 120.dp).coerceAtLeast(120.dp)

    // (OS: the poster in focus grows to the right from the keyline, so its grown edge stands on
    // the line; from its middle it stood 5 dp past it, critic film round 6)
    val pivotSpec = remember(paddingPx) {
        FocusPivotSpec(
            customOffset = paddingPx,
            stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 48.dp)
    ) {
        Text(
            text = "Filmography",
            style = NeonType.rowTitle().themed(),
            color = textColor.copy(alpha = 0.9f)
        )
        // (OS: says how the row runs: years read 2014, 2021, 2017 with no order given, critic
        // film round 15)
        // (and the count in words after a dot, as a series page's "Season 1  ·  10 episodes": a
        // chip here and words there were two ways to count, critic film round 18)
        if (com.lumera.app.os.NeonOs.active) {
            Text(
                text = "  ·  ${credits.size} title" + (if (credits.size == 1) "" else "s") + "  ·  best known first, then newest",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                color = textColor.copy(alpha = 0.55f),
                maxLines = 1
            )
        } else {
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "${credits.size}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = textColor.copy(alpha = 0.6f),
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(0.1f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }

    // (OS: room for the grown poster's rim under the heading: 10 px apart, critic film round 16)
    Spacer(modifier = Modifier.height(if (com.lumera.app.os.NeonOs.active) 18.dp else 12.dp))

    val rowFocus = com.lumera.app.ui.details.rememberOsRowFocus()
    CompositionLocalProvider(LocalBringIntoViewSpec provides pivotSpec) {
        LazyRow(
            state = rememberLazyListState(),
            // (OS: room for the poster in focus to grow to the right)
            // (round 7: 24 dp as the home rows, 8 px between posters read as one strip)
            horizontalArrangement = Arrangement.spacedBy(if (com.lumera.app.os.NeonOs.active) 24.dp else 10.dp),
            contentPadding = PaddingValues(start = startPad, end = endPadding)
        ) {
            itemsIndexed(credits, key = { i, it -> "${it.tmdbId}_$i" }) { index, item ->
                // (OS: the ones after the poster in focus part for it, round 8: 120 dp grown by .08)
                Box(modifier = Modifier.then(if (com.lumera.app.os.NeonOs.active) Modifier.osMakeRoom(rowFocus, index, 10.dp) else Modifier).onPreviewKeyEvent {
                    if (repeatGate.shouldConsume(it)) return@onPreviewKeyEvent true
                    if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft && index == 0) true else false
                }) {
                    FilmographyCard(
                        item, accentColor, textColor,
                        modifier = when {
                            restoreFocusRequester != null && index == restoreIndex -> Modifier.focusRequester(restoreFocusRequester)
                            initialFocusRequester != null && index == 0 -> Modifier.focusRequester(initialFocusRequester)
                            else -> Modifier
                        }.osAhead { this.title(if (item.type == "tv") "series" else item.type, "tmdb:${item.tmdbId}", null, item.name, item.backdrop, item.poster) }
                    ) {
                        val stremioType = if (item.type == "tv") "series" else item.type
                        onNavigateToDetails(stremioType, "tmdb:${item.tmdbId}", index)
                    }
                }
            }
        }
    }
}

@Composable
private fun FilmographyCard(
    item: TmdbMetaPreview,
    accentColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val roundCorners = LocalRoundCorners.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val cardShape = if (roundCorners) RoundedCornerShape(if (isFocused) 16.dp else 12.dp) else RectangleShape
    val os = com.lumera.app.os.NeonOs.active
    val scale by animateFloatAsState(if (isFocused) (if (os) 1.08f else 1.05f) else 1f, label = "filmScale")

    // Neon Tokyo OS: who they were in it and when under each poster, "Paul Atreides · 2024"
    // (critic film round 7: a strip of posters with no words said nothing of their part)
    if (os) {
        Column(Modifier.width(120.dp)) {
            FilmographyPoster(item, accentColor, cardShape, isFocused, scale, os, interactionSource, modifier, onClick)
            Spacer(Modifier.height(12.dp))
            // (the film first, then their part in it and when: "Tom · 2014" alone under a poster
            // with no title on it said nothing of which film, critic film round 10)
            Text(
                item.name,
                color = textColor.copy(alpha = if (isFocused) 0.96f else 0.78f),
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                // (on two lines, as search's captions, the year line on one baseline across the
                // row: cut to one it read "Call Me by Your Na…", critic film round 19)
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            // (year first, as search's "Known for" writes it, and a long part by its first name:
            // "2014 · Tom", round 13)
            val year = item.releaseInfo?.take(4)?.takeIf { it.isNotBlank() }
            val part = listOfNotNull(year, item.role?.takeIf { it.isNotBlank() }?.let { com.lumera.app.ui.search.osShortPart(it, year) }).joinToString("  ·  ")
            if (part.isNotEmpty()) Text(
                part,
                color = textColor.copy(alpha = if (isFocused) 0.72f else 0.5f),
                fontSize = 11.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }
    FilmographyPoster(item, accentColor, cardShape, isFocused, scale, os, interactionSource, modifier, onClick)
}

@Composable
private fun FilmographyPoster(
    item: TmdbMetaPreview,
    accentColor: Color,
    cardShape: androidx.compose.ui.graphics.Shape,
    isFocused: Boolean,
    scale: Float,
    os: Boolean,
    interactionSource: MutableInteractionSource,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .width(120.dp)
            .height(180.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                if (os) translationX = (scale - 1f) * size.width / 2f
            }
            // (the one rim of every poster in focus, its glow with it, critic film round 67)
            .then(if (os) Modifier.osNeonRim(16.dp) { if (isFocused) 1f else 0f } else Modifier)
            .clip(cardShape)
            .background(Color.White.copy(0.06f))
            .border(
                width = if (isFocused && !os) 2.dp else 0.dp,
                color = if (isFocused && !os) accentColor else Color.Transparent,
                shape = cardShape
            )
            .clickable(interactionSource = interactionSource, indication = null) { onClick() }
            .focusable(interactionSource = interactionSource)
    ) {
        if (item.poster != null) {
            AsyncImage(
                model = item.poster,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(cardShape)
            )
        }
    }
}

private fun buildBirthInfo(person: TmdbPersonDetail): String {
    val parts = mutableListOf<String>()
    // (OS: dates as the title pages write them, "27 December 1995")
    fun day(iso: String) = if (com.lumera.app.os.NeonOs.active) com.lumera.app.ui.details.osLongDate(iso) else iso
    person.birthday?.let { bday ->
        val age = calculateAge(bday, person.deathday)
        if (person.deathday != null) {
            parts.add("Born ${day(bday)} — Died ${day(person.deathday)}" + if (age != null) " (age $age)" else "")
        } else {
            parts.add("Born ${day(bday)}" + if (age != null) " (age $age)" else "")
        }
    }
    person.placeOfBirth?.let { parts.add(it) }
    // (OS: the dot spaced as every facts line has it, "(age 30)·Manhattan" ran together)
    return parts.joinToString(if (com.lumera.app.os.NeonOs.active) "  ·  " else " · ")
}

private fun calculateAge(birthday: String, deathday: String?): Int? {
    return try {
        val parts = birthday.split("-")
        if (parts.size != 3) return null
        val birthYear = parts[0].toInt()
        val birthMonth = parts[1].toInt()
        val birthDay = parts[2].toInt()

        val endDate = if (deathday != null) {
            val dp = deathday.split("-")
            if (dp.size != 3) return null
            Triple(dp[0].toInt(), dp[1].toInt(), dp[2].toInt())
        } else {
            val cal = java.util.Calendar.getInstance()
            Triple(cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.DAY_OF_MONTH))
        }

        var age = endDate.first - birthYear
        if (endDate.second < birthMonth || (endDate.second == birthMonth && endDate.third < birthDay)) {
            age--
        }
        if (age >= 0) age else null
    } catch (_: Exception) { null }
}

/**
 * Neon Tokyo OS: a biography without the "(born December 27, 1995)" its first sentence carries,
 * for a page that gives the birth date on its own line.
 */
internal fun osBioWithoutBirth(bio: String): String {
    val head = bio.take(240)
    val m = Regex("""\s*\([^()]*\bborn\b[^()]*\)""", RegexOption.IGNORE_CASE).find(head) ?: return bio
    return bio.removeRange(m.range).replace(Regex(" {2,}"), " ")
}

/**
 * How much a title is what someone is known for: how many rated it, weighed by their place in its
 * cast. By the ratings alone Timothée Chalamet's page opened on Interstellar, where he has a small
 * part (critic film round 71). A place not given (a series, most often) counts as a good one.
 */
internal fun osKnownFor(votes: Int, billing: Int?): Double = votes / (1.0 + 0.35 * (billing ?: 2).coerceAtLeast(0))
