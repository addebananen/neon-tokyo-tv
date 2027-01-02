package com.lumera.app.ui.watchlist

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.domain.CategoryRow
import com.lumera.app.domain.HomeRowItem
import com.lumera.app.livetv.okPress
import com.lumera.app.os.OsOn
import com.lumera.app.ui.home.FocusPivotSpec
import com.lumera.app.ui.motion.neonFocus
import com.lumera.app.ui.motion.osLeadingFade
import com.lumera.app.ui.theme.GlassFamily

/**
 * What an empty watchlist offers to begin with: titles out of the person's own rows, one from each
 * row in turn so no row owns the page, none seen already, each with a poster to show.
 */
internal fun osListIdeas(rows: List<HomeRowItem>, seen: Set<String>, max: Int = 12): List<MetaItem> {
    val decks = rows.filterIsInstance<CategoryRow>().map { r ->
        r.items.filter { it.id !in seen && !it.poster.isNullOrBlank() && (it.type == "movie" || it.type == "series") }
    }.filter { it.isNotEmpty() }
    val out = LinkedHashMap<String, MetaItem>()
    val deepest = decks.maxOfOrNull { it.size } ?: 0
    for (i in 0 until deepest) for (deck in decks) {
        val item = deck.getOrNull(i) ?: continue
        out.putIfAbsent(item.id, item)
        if (out.size >= max) return out.values.toList()
    }
    return out.values.toList()
}

/**
 * Neon Tokyo OS: an empty watchlist begins itself. The page was one grey line and a button to
 * somewhere else (whole-OS critic, round 64: "a bare Watchlist"); now a row of titles out of the
 * person's own rows stands there, and OK on one saves it on the spot: its bookmark fills in the
 * OS's blue at the press, the count over the page goes up, and the row stays put so the next one is
 * one press away. OK held opens the title's page.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun OsListStart(
    ideas: List<MetaItem>,
    kept: Set<String>,
    startPadding: Dp,
    /** The page's way in: the first poster. */
    entryRequester: FocusRequester?,
    drawerRequester: FocusRequester,
    onKeep: (MetaItem, Boolean) -> Unit,
    onOpen: (MetaItem) -> Unit,
    /** The posters' width: smaller where other rows stand under it. */
    wide: Dp = 150.dp
) {
    var at by remember { mutableIntStateOf(0) }
    var inRow by remember { mutableStateOf(false) }
    val keyline = with(LocalDensity.current) { startPadding.toPx() }
    val pivot = remember(keyline) { FocusPivotSpec(customOffset = keyline, stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }) }
    LaunchedEffect(ideas) { android.util.Log.i("NeonFilm", "watchlist start: ${ideas.size} ideas, first ${ideas.firstOrNull()?.name}") }
    Column {
        CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot) {
            LazyRow(
                // (gone before the menu's icons, as the home's rows: they stood on a poster, critic
                // film round 69)
                Modifier
                    .onFocusChanged { inRow = it.hasFocus }
                    .osLeadingFade(clearUntil = startPadding - 16.dp, opaqueAt = startPadding - 6.dp, tail = 40.dp)
                    .focusGroup(),
                contentPadding = PaddingValues(start = startPadding, end = 160.dp, top = 14.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                itemsIndexed(ideas, key = { _, m -> m.id }) { i, m ->
                    IdeaPoster(
                        m, saved = m.id in kept, wide = wide, order = i,
                        modifier = Modifier
                            .then(if (i == 0) Modifier.focusProperties { left = drawerRequester } else Modifier)
                            .then(if (i == 0 && entryRequester != null) Modifier.focusRequester(entryRequester) else Modifier)
                            .onFocusChanged { if (it.isFocused) at = i },
                        onClick = {
                            android.util.Log.i("NeonFilm", "watchlist start: ${if (m.id in kept) "off" else "keep"} ${m.name}")
                            onKeep(m, m.id !in kept)
                        },
                        onHold = { onOpen(m) }
                    )
                }
            }
        }
        // (the one in focus, in one place under the row: a caption under each poster was ten
        // lines of names under ten names already on the posters)
        ideas.getOrNull(at)?.let { m ->
            val saved = m.id in kept
            Row(Modifier.padding(start = startPadding, end = 50.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    m.name,
                    fontFamily = GlassFamily, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.94f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                val facts = listOfNotNull(
                    if (m.type == "series") "Series" else "Film",
                    m.releaseInfo?.let { r -> Regex("\\d{4}").find(r)?.value }
                ).joinToString("  \u00B7  ")
                Text("   $facts", fontFamily = GlassFamily, fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1, softWrap = false)
                // (what OK does, only while it would: with a ticket in focus under it two OKs stood on
                // the page, critic film round 69; their room is kept)
                Row(Modifier.graphicsLayer { alpha = if (inRow) 1f else 0f }, verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(22.dp))
                    com.lumera.app.os.OsKeyHint("OK", if (saved) "Take it off" else "Save", small = true)
                    Spacer(Modifier.width(16.dp))
                    // (a hold in the keycap the whole OS says it in, "Hold OK": a round OK beside the
                    // square one read as another key, critic film round 73)
                    com.lumera.app.os.OsKeyHint("Hold OK", if (m.type == "series") "See the series" else "See the film", small = true)
                }
            }
        }
    }
}

@Composable
private fun IdeaPoster(m: MetaItem, saved: Boolean, wide: Dp, order: Int, modifier: Modifier, onClick: () -> Unit, onHold: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)
    // (not saved: a step back in the dark, as a lamp not lit yet; saved or in focus: at full)
    val lamp = animateFloatAsState(if (saved || focused) 1f else 0.62f, tween(if (saved || focused) 160 else 260), label = "ideaLamp")
    val fill = animateFloatAsState(if (saved) 1f else 0f, tween(180), label = "ideaFill")
    // (the bookmark gives a small jump as it fills, never as the page opens on ones already saved)
    val jump = remember { Animatable(1f) }
    val was = remember { booleanArrayOf(saved) }
    LaunchedEffect(saved) {
        if (saved && !was[0] && com.lumera.app.ui.motion.NeonMotion.enabled) {
            jump.snapTo(0.72f)
            jump.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 520f))
        }
        was[0] = saved
    }
    // (they are dealt in one after another as the page opens, 30 ms apart)
    val dealt = remember { Animatable(if (com.lumera.app.ui.motion.NeonMotion.enabled) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (dealt.value < 1f) dealt.animateTo(1f, tween(240, delayMillis = 30 * order.coerceAtMost(7), easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    Box(
        modifier
            .width(wide)
            .height(wide * 1.5f)
            .graphicsLayer {
                alpha = dealt.value
                translationY = (1f - dealt.value) * 18.dp.toPx()
            }
            .neonFocus(focused, shape, lift = 1.06f, glow = androidx.compose.material3.MaterialTheme.colorScheme.primary, shadow = 8.dp, pinLeft = true)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f))
            .okPress(onClick, onHold)
            .focusable(interactionSource = source)
            .semantics { contentDescription = if (saved) "${m.name}, on your list" else m.name }
    ) {
        AsyncImage(
            model = m.poster, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().drawWithContent {
                drawContent()
                val dark = 1f - lamp.value
                if (dark > 0f) drawRect(Color(0xFF050B1E), alpha = dark)
            }
        )
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(9.dp)
                .size(32.dp)
                .graphicsLayer { scaleX = jump.value; scaleY = jump.value }
                .clip(CircleShape)
                .background(Color(0xCC0A1426))
                .drawWithContent {
                    if (fill.value > 0f) drawCircle(Brush.linearGradient(listOf(OsOn.from, OsOn.to)), alpha = fill.value)
                    drawContent()
                }
                .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
        }
    }
}

/** The small glass pill beside the empty list's words: to the films, or to the list just begun. */
@Composable
internal fun OsListPill(words: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val pill = RoundedCornerShape(18.dp)
    Box(
        modifier
            .height(36.dp)
            .clip(pill)
            .background(if (focused) Color(0xFFEEF3FA) else Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = if (focused) 0f else 0.14f), pill)
            .clickable(interactionSource = source, indication = null) { onClick() }
            .focusable(interactionSource = source)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            words,
            fontFamily = GlassFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            color = if (focused) Color(0xFF0A1426) else Color.White.copy(alpha = 0.86f)
        )
    }
}
