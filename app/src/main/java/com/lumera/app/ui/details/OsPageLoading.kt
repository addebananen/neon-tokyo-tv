package com.lumera.app.ui.details

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.os.OsComingSoon
import com.lumera.app.os.OsFocus
import com.lumera.app.os.OsGhostLine
import com.lumera.app.os.OsSteady
import com.lumera.app.os.rememberOsBreath
import com.lumera.app.ui.components.NeonText
import com.lumera.app.ui.components.NeonType
import com.lumera.app.ui.components.OsHeroLogoFit
import com.lumera.app.ui.components.TitleLogo
import com.lumera.app.ui.components.tidySynopsis
import com.lumera.app.ui.theme.themed
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: a title's page from its first frame, made of what the pressed card knew: its logo,
 * its facts, its story and Play with the focus on it, each where the page itself puts them (Adrian,
 * 30 December: a page answers at once; whole-OS critic round 63: a film's page took up to two
 * seconds to stand the first time). OK on Play is remembered ([early]) and the film starts as the
 * page is there to start it, a tube under the title until then. What the card didn't know stands as
 * a quiet line in its place, after the usual moment. It leaves as the page's own light comes up over
 * the very same words ([page], 0 to 1).
 */
@Composable
internal fun OsPageLoading(card: MetaItem, resume: String?, waits: Boolean, early: MutableState<Boolean>, /** An arrow pressed before there was anywhere to go: the page takes it as it stands. */ turned: Array<Key?>, /** Its name from the very first frame, its logo over it once that is here. */ named: Boolean = false, page: () -> Float) {
    val ghosts = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(OsSteady.AFTER)
        ghosts.animateTo(1f, tween(OsSteady.SWAP))
    }
    val text = MaterialTheme.colorScheme.onBackground
    val story = remember(card.description) { tidySynopsis(card.description.orEmpty()) }
    val series = card.type == "series"
    val coming = remember(card.id, card.released) { !series && OsComingSoon.dayFor(card.id, card.released) != null }
    val play = remember { FocusRequester() }
    LaunchedEffect(waits) { if (waits) OsFocus.whenThere(play) }
    // (the hero's own box: DetailsScreen's "hero" item, the best source's line kept free at its foot)
    Column(
        Modifier
            .fillMaxWidth()
            .height(422.dp)
            .padding(start = 48.dp, end = 48.dp, top = 60.dp, bottom = 54.dp)
            // (the page brings the same words up over these: full until it is nearly there, so
            // nothing dips between them)
            .graphicsLayer { val p = page(); alpha = 1f - p * p * p },
        verticalArrangement = Arrangement.Bottom
    ) {
        val name: @Composable () -> Unit = {
            NeonText(
                text = card.name,
                style = NeonType.headline(36.sp, glow = MaterialTheme.colorScheme.primary).themed(),
                color = text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                softWrap = true
            )
        }
        if (card.logo.isNullOrBlank()) name()
        else TitleLogo(card.logo, card.name, Modifier.widthIn(max = 450.dp).heightIn(max = 90.dp), fit = OsHeroLogoFit, named = named, fallback = name)
        Spacer(Modifier.height(14.dp))
        // (type, genre and year, which lead the page's line; what comes after them there comes after)
        val facts = remember(card, coming) {
            listOfNotNull(
                if (series) "Series" else "Film",
                card.genres?.firstOrNull()?.replaceFirstChar { it.uppercase() }?.takeIf { it.isNotBlank() },
                extractPrimaryYear(card.releaseInfo).takeIf { it != "----" && !coming }
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.osTubeWait(early.value).graphicsLayer { alpha = if (early.value) 0f else 1f }
        ) {
            facts.forEachIndexed { i, fact ->
                if (i > 0) MetaDot(text)
                Text(fact, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = text.copy(alpha = 0.95f), maxLines = 1)
            }
        }
        Spacer(Modifier.height(16.dp))
        // (cut for its "More" as the page's own is, so the third line does not change under it)
        if (story.isNotEmpty()) com.lumera.app.os.OsMoreText(
            text = story,
            heading = card.name,
            style = MaterialTheme.typography.bodyLarge.copy(shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 10f)),
            color = text,
            maxLines = 3,
            modifier = Modifier.widthIn(max = 500.dp).focusProperties { canFocus = false }
        ) else {
            val breath = rememberOsBreath()
            Column(Modifier.graphicsLayer { alpha = ghosts.value }) {
                OsGhostLine(breath, 500.dp)
                Spacer(Modifier.height(12.dp))
                OsGhostLine(breath, 480.dp)
                Spacer(Modifier.height(12.dp))
                OsGhostLine(breath, 300.dp)
                Spacer(Modifier.height(6.dp))
            }
        }
        Spacer(Modifier.height(26.dp))
        // (a film not out yet has its reminder here, which the page words)
        if (coming) Spacer(Modifier.height(42.dp))
        else Box(
            // (nowhere else to go yet: an arrow must not carry the focus off to the menu)
            Modifier.onPreviewKeyEvent { e ->
                if (!waits) return@onPreviewKeyEvent false
                val arrow = e.key == Key.DirectionRight || e.key == Key.DirectionUp || e.key == Key.DirectionDown
                if (arrow && e.type == KeyEventType.KeyDown) turned[0] = e.key
                arrow
            }
        ) {
            val at = remember(resume) { resume?.let { parseSeasonEpisodeFromPlaybackId(it) } }
            val word = if (resume != null || card.progress > 0f) "Resume" else "Play"
            // (nobody had it at the last visit: the page's own first word, critic film round 74)
            val nobody = remember(card.id) { !series && OsSourceNews.noneKnown("${card.type}:${card.id}") }
            ExpandableIconButton(
                label = if (nobody) "Look again" else if (series && at != null) "$word S${at.first} E${at.second}" else word,
                icon = if (nobody) Icons.Rounded.Search else Icons.Default.PlayArrow,
                alwaysLabel = true,
                pinLeft = true,
                modifier = Modifier.focusRequester(play),
                onClick = { if (waits) early.value = true }
            )
        }
    }
}

/**
 * The shade over a title's picture: dark behind the words on the left. Deep enough for the story by
 * itself, one long slope: a pool of its own under the words stood as a box, its left and right sides
 * to be seen on a dark picture (critic film rounds 61 and 65).
 */
internal fun osHeroShade(bg: Color): Brush = Brush.horizontalGradient(
    0.0f to bg,
    0.12f to bg.copy(alpha = 0.96f),
    0.26f to bg.copy(alpha = 0.91f),
    0.4f to bg.copy(alpha = 0.84f),
    0.52f to bg.copy(alpha = 0.7f),
    0.64f to bg.copy(alpha = 0.46f),
    0.76f to bg.copy(alpha = 0.2f),
    0.9f to bg.copy(alpha = 0.05f),
    1.0f to Color.Transparent
)

/**
 * Neon Tokyo OS: a title sent here before the film app was up (from a phone, from Home): its page
 * already, with its picture, its name and its Play, while the app makes ready behind it. The page
 * itself comes up over the very same words. ("Setting out your films" stood on an empty screen over
 * a film the box knew, whole-OS critic round 68.)
 */
@Composable
internal fun OsPageOnItsWay(card: MetaItem) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val bg = MaterialTheme.colorScheme.background
    val art = remember(card.id) { com.lumera.app.ui.components.backdropRequest(context, card.background, card.poster) }
    val soft = remember(card.id) { if (card.background.isNullOrBlank()) null else com.lumera.app.ui.components.backdropRequest(context, null, card.poster) }
    val play = remember(card.id) { mutableStateOf(false) }
    val turned = remember(card.id) { arrayOfNulls<Key>(1) }
    LaunchedEffect(play.value) {
        if (play.value) com.lumera.app.ui.components.DetailsHint.playAsked = "${card.type}:${card.id}"
    }
    LaunchedEffect(card.id) { android.util.Log.i("NeonFilm", "page on its way: ${card.name}") }
    Box(Modifier.fillMaxSize().background(bg)) {
        // (what the banner has read already, at once: whole-OS critic round 70 found the poster in the banner
        // and the page under it bare navy)
        remember(card.id) { com.lumera.app.overlay.Handed.last?.takeIf { it.title == card.name } }?.soft?.let { b ->
            androidx.compose.foundation.Image(b, null, Modifier.fillMaxSize().graphicsLayer { alpha = 0.5f }, contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        }
        // (the poster's colours first: the banner over it has the poster already, and the page was bare navy
        // until its picture came, critic film round 72)
        if (soft != null) coil.compose.AsyncImage(
            model = soft.request, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.5f }
        )
        if (art != null) coil.compose.AsyncImage(
            model = art.request, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (art.wash) 0.5f else 0.84f }
        )
        Box(Modifier.fillMaxSize().background(osHeroShade(bg)).background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to bg.copy(alpha = 0.78f))))
        OsPageLoading(card, resume = null, waits = true, early = play, turned = turned, named = true) { 0f }
    }
}
