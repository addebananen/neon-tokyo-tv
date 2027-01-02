package com.lumera.app.ui.home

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.ui.theme.GlassFamily

/**
 * Neon Tokyo OS: what a title in the film app's rows can do without opening its page. OK held on
 * a poster opens it, as tvOS's context menus do: Play (or Resume), its page, My list, Mark as
 * watched, and for a film left half way, Remove from Continue watching.
 */
object OsTitleMenu {
    /** The title in focus in the rows (null on a folder, a View more card or the menu at the left). */
    @Volatile var focused: MetaItem? = null

    /** Whether [focused] is in the Continue watching row. */
    @Volatile var focusedContinues: Boolean = false

    /** A title whose page should play it as soon as it opens (Play in the menu). */
    @Volatile var playNow: String? = null

    /** Whether OK held this long opens the menu: a long press, or about half a second of repeats. */
    fun isHold(e: android.view.KeyEvent): Boolean = e.isLongPress || e.repeatCount >= 8
}

/** A sheet with its top right corner folded, drawn to stand beside the menu's other icons. */
internal val OsCornerIcon: ImageVector by lazy {
    ImageVector.Builder("OsCorner", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            stroke = androidx.compose.ui.graphics.SolidColor(Color.White), strokeLineWidth = 2f,
            strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round, strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round
        ) {
            moveTo(13f, 3.5f); lineTo(7f, 3.5f); quadTo(5f, 3.5f, 5f, 5.5f); lineTo(5f, 18.5f); quadTo(5f, 20.5f, 7f, 20.5f)
            lineTo(17f, 20.5f); quadTo(19f, 20.5f, 19f, 18.5f); lineTo(19f, 9.5f); close()
            moveTo(13f, 3.5f); lineTo(13f, 8f); quadTo(13f, 9.5f, 14.5f, 9.5f); lineTo(19f, 9.5f)
        }
    }.build()
}

/** One thing the menu can do. */
private class MenuAction(val label: String, val icon: ImageVector, val run: () -> Unit)

@Composable
internal fun OsTitleMenuSheet(
    item: MetaItem,
    continues: Boolean,
    viewModel: HomeViewModel,
    onOpen: (MetaItem) -> Unit,
    onDismiss: () -> Unit
) {
    var inList by remember(item.id) { mutableStateOf<Boolean?>(null) }
    var rating by remember(item.id) { mutableStateOf(viewModel.ratingOf(item)) }
    LaunchedEffect(item.id) { inList = viewModel.inMyList(item) }
    val film = item.type == "movie"
    val context = androidx.compose.ui.platform.LocalContext.current
    val everyone by viewModel.household.collectAsState()
    val me = everyone.firstOrNull { it.id == OsFolds.me }?.takeIf { com.lumera.app.os.NeonOs.box }
    val others = remember(everyone, me) { everyone.filter { it.id != me?.id }.map { it.name.trim() }.filter { it.isNotEmpty() } + if (com.lumera.app.NtTab.folds) listOf("Sara") else emptyList() }
    val actions = buildList {
        add(MenuAction(if (continues) "Resume" else "Play", Icons.Rounded.PlayArrow) {
            android.util.Log.i("TitleMenu", "play ${item.id}")
            OsTitleMenu.playNow = item.id
            onDismiss()
            onOpen(item)
        })
        // ("About the film", as the Live TV menu names the same page: two names for one action,
        // critic film round 46)
        add(MenuAction(if (film) "About the film" else "About the series", Icons.Rounded.Info) {
            onDismiss()
            onOpen(item)
        })
        // (always there: read a moment after the menu opened, its row pushed those under it down a
        // step as the thumb was on its way to them)
        add(
            // (the bookmark, as the title page, the rail and the Watchlist say it: a "+" here alone,
            // critic film round 45)
            if (inList == true) MenuAction("Remove from watchlist", Icons.Rounded.Bookmark) { viewModel.setInMyList(item, false); onDismiss() }
            else MenuAction("Add to watchlist", Icons.Rounded.BookmarkBorder) { viewModel.setInMyList(item, true); onDismiss() }
        )
        // (for the others at home: its corner folded, as in a magazine left on the table)
        if (others.isNotEmpty() && me != null) add(
            if (OsFolds.mine(item.id, me.id)) MenuAction("Smooth its corner again", OsCornerIcon) { OsFolds.unfold(context, item.id, me.id); onDismiss() }
            else MenuAction("Fold its corner for " + (others.singleOrNull() ?: "the others"), OsCornerIcon) { OsFolds.fold(context, item, me.id, me.name.trim()); onDismiss() }
        )
        if (film) add(MenuAction("Mark as watched", Icons.Outlined.CheckCircle) { viewModel.markFilmWatched(item); onDismiss() })
        if (film && continues) add(MenuAction("Remove from Continue watching", Icons.Rounded.Close) { viewModel.forgetFilmProgress(item); onDismiss() })
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(40)
        runCatching { first.requestFocus() }
    }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 320f)) }
    LaunchedEffect(Unit) { android.util.Log.i("TitleMenu", "open ${item.id}") }
    com.lumera.app.ui.navigation.OsRailDim.While()
    // (Back closes the menu wherever the focus went: with it in the rows behind, Back lit the rail
    // and left the menu standing)
    androidx.activity.compose.BackHandler { onDismiss() }

    Box(
        Modifier
            .fillMaxSize()
            .keepFocusIn()
            .graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) }
            // (the page under it dimmed further, the card opaque: the rows read through it,
            // critic film round 5; round 7: at 88 % the page's logo still read above the card,
            // and a blur is not drawn on every box's Android; round 27: at 95 % the hero's white
            // logo still stood out over the card's corner)
            .background(Color(0xFA050B1E))
            .onPreviewKeyEvent { e ->
                // Back closes the menu, nothing under it
                if (e.key == Key.Back || e.key == Key.Escape) {
                    if (e.type == KeyEventType.KeyUp) onDismiss()
                    true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        val shape = RoundedCornerShape(26.dp)
        Row(
            Modifier
                .graphicsLayer {
                    val t = appear.value
                    val s = 0.94f + 0.06f * t
                    scaleX = s; scaleY = s
                    translationY = (1f - t) * 18.dp.toPx()
                }
                .width(680.dp)
                // (the poster as tall as the menu beside it, down to the ratings, round 6)
                .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xFF142640), Color(0xFF0A1426))))
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.06f))), shape)
                .padding(22.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Box(
                Modifier
                    // (two to three against a menu of five lines: narrower its name was cut, critic film round 73)
                    .width(if (actions.size >= 5) 240.dp else 204.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.06f))
            ) {
                if (!item.poster.isNullOrBlank()) {
                    AsyncImage(model = item.poster, contentDescription = item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    item.name,
                    color = Color.White, fontFamily = GlassFamily, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                // (in the hero's order: kind, genre, year, critic film round 4; and a film's length
                // and its IMDb rating as the hero goes on, round 8)
                val facts = listOfNotNull(
                    if (film) "Film" else "Series",
                    item.genres?.firstOrNull(),
                    item.releaseInfo?.take(4)?.takeIf { y -> y.length == 4 && y.all { it.isDigit() } }
                ).joinToString("  ·  ")
                val length = if (film) com.lumera.app.domain.SmartHome.runtimeMinutes(item.runtime)?.takeIf { it > 0 }?.let { com.lumera.app.ui.details.osLength(it) } else null
                // (the age rating in its box after the year, as Home's hero shows it for the same
                // title behind this menu: the menu left it out, critic film round 25)
                val age = OsHomeSeasons.ages[item.id]?.trim()?.takeIf { it.isNotEmpty() }
                // (IMDb as its badge and the number, as the hero and the pause screen write it:
                // "IMDb 8.1" in words was a third way, critic film round 11)
                val imdb = item.imdbRating?.trim()?.takeIf { r -> r.isNotEmpty() && r != "0" && r != "0.0" }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(facts, color = Color.White.copy(alpha = 0.6f), fontFamily = GlassFamily, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (age != null) {
                        Text("  ·  ", color = Color.White.copy(alpha = 0.6f), fontFamily = GlassFamily, fontSize = 14.sp)
                        Text(
                            age,
                            // (the line's own grey at medium weight, critic film round 27: bold it was the loudest fact)
                            color = Color.White.copy(alpha = 0.6f), fontFamily = GlassFamily, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                            modifier = Modifier
                                .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                                // (one size with Home's hero and the title page, 14 sp in a 20 sp
                                // line, critic film round 26: the menu's box stood a third taller)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                    if (length != null) {
                        Text("  ·  ", color = Color.White.copy(alpha = 0.6f), fontFamily = GlassFamily, fontSize = 14.sp)
                        Text(length, color = Color.White.copy(alpha = 0.6f), fontFamily = GlassFamily, fontSize = 14.sp, maxLines = 1)
                    }
                    if (imdb != null) {
                        if (facts.isNotEmpty()) Text("  ·  ", color = Color.White.copy(alpha = 0.6f), fontFamily = GlassFamily, fontSize = 14.sp)
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(com.lumera.app.R.drawable.imdb_logo),
                            contentDescription = "IMDb",
                            modifier = Modifier.height(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(imdb, color = Color.White.copy(alpha = 0.86f), fontFamily = GlassFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(16.dp))
                actions.forEachIndexed { i, a ->
                    MenuRow(a, if (i == 0) Modifier.focusRequester(first) else Modifier)
                    if (i < actions.lastIndex) Spacer(Modifier.height(6.dp))
                }
                // What the profile thought of it (it steers its own rows, and Trakt hears it)
                Spacer(Modifier.height(16.dp))
                com.lumera.app.ui.player.os.OsRateButtons(
                    rating = rating,
                    onRate = { key ->
                        rating = key
                        viewModel.rate(item, key)
                    },
                    wide = true,
                    modifier = Modifier.padding(start = 2.dp)
                )
            }
        }
    }
}

/** The arrows never leave what this holds for the page behind it; a focus asked for by name does (as it closes). */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.keepFocusIn(): Modifier = this
    .focusProperties {
        exit = { way ->
            if (way == FocusDirection.Left || way == FocusDirection.Right || way == FocusDirection.Up || way == FocusDirection.Down) FocusRequester.Cancel
            else FocusRequester.Default
        }
    }
    .focusGroup()

@Composable
private fun MenuRow(action: MenuAction, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(150), label = "titleMenuRow")
    val ink = lerp(Color.White.copy(alpha = 0.88f), Color(0xFF0A1726), lit)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(lerp(Color.Transparent, Color(0xF2F4F9FF), lit))
            .clickable(interactionSource = interaction, indication = null) { action.run() }
            .focusable(interactionSource = interaction)
            .padding(horizontal = 12.dp)
    ) {
        Icon(action.icon, contentDescription = null, tint = ink.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(action.label, color = ink, fontFamily = GlassFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
