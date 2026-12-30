package com.lumera.app.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumera.app.data.model.stremio.MetaVideo
import com.lumera.app.data.tmdb.TmdbEpisodeEnrichment
import com.lumera.app.ui.motion.osBottomFade
import com.lumera.app.ui.motion.osTopFade
import com.lumera.app.os.OsKeyHint
import kotlinx.coroutines.launch

/**
 * "Story so far": what happened in the episodes just before [before], oldest first, in the story
 * sheet's own card (critic film round 29: coming back to a series after weeks, Apple TV and Prime
 * Video recap the last episodes). Only episodes before the one chosen, so nothing ahead is told.
 */
@Composable
internal fun OsStorySoFar(
    series: String,
    before: MetaVideo,
    episodes: List<MetaVideo>,
    onClose: () -> Unit,
    /** The page's own names and stories for the episodes ("S1:E3"), so the sheet says what the
     *  cards say: "Tomorrow is Tomorrow" here against "Tomorrow Is Tomorrow" on the card,
     *  critic film round 30. */
    cards: Map<String, TmdbEpisodeEnrichment> = emptyMap(),
    /** Plays [before]: read up, OK goes on to it (critic film round 40: the sheet ended in Close). */
    onPlay: (() -> Unit)? = null,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            runCatching { focus.requestFocus() }
            android.util.Log.i("NeonFilm", "story so far: ${episodes.size} before S${before.season} E${before.episode}")
        }
        Box(Modifier.fillMaxSize().background(Color(0xD9040812)), contentAlignment = Alignment.Center) {
            val shape = RoundedCornerShape(24.dp)
            Column(
                Modifier
                    .width(600.dp)
                    .heightIn(max = 460.dp)
                    .background(Brush.verticalGradient(listOf(Color(0xFF142640), Color(0xFF0A1426))), shape)
                    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.06f))), shape)
                    .padding(horizontal = 40.dp, vertical = 32.dp)
            ) {
                Text("Story so far", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Spacer(Modifier.height(4.dp))
                // (which episodes it tells, then before which: "before S1 E6" over E3 to E5 left
                // E1 and E2 seeming lost, critic film round 32)
                val told = episodes.firstOrNull()?.let { f ->
                    val l = episodes.last()
                    when {
                        episodes.size == 1 -> "S${f.season} E${f.episode}"
                        f.season == l.season -> "S${f.season} E${f.episode}\u2013${l.episode}"
                        else -> "S${f.season} E${f.episode} \u2013 S${l.season} E${l.episode}"
                    }
                }
                val beforeWords = if (episodes.lastOrNull()?.season == before.season) "before E${before.episode}" else "before S${before.season} E${before.episode}"
                Text(
                    "$series  \u00B7  " + (told?.let { "$it, $beforeWords" } ?: "before S${before.season} E${before.episode}"),
                    color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, lineHeight = 20.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(18.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .focusRequester(focus)
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionDown -> { scope.launch { scroll.animateScrollBy(180f) }; true }
                                Key.DirectionUp -> { scope.launch { scroll.animateScrollBy(-180f) }; true }
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onPlay?.invoke() ?: onClose(); true }
                                Key.DirectionLeft, Key.DirectionRight -> true
                                else -> false
                            }
                        }
                        .focusable()
                        // (the foot melts out while more lies below, and the top once read on,
                        // as the Live TV menus' lines do: E5's words stood cut flat by the
                        // card's foot, critic film round 30)
                        .osBottomFade(48.dp) { scroll.canScrollForward }
                        .osTopFade(32.dp, clear = 0f) { scroll.value > 0 }
                        .verticalScroll(scroll)
                ) {
                    episodes.forEach { ep ->
                        Column {
                            // (the season named only where the story crosses one)
                            val where = if (ep.season != before.season) "S${ep.season} E${ep.episode}" else "E${ep.episode}"
                            val page = cards["S${ep.season}:E${ep.episode}"]
                            val name = page?.title?.takeIf { it.isNotBlank() }
                                ?: ep.title.takeIf { it.isNotBlank() && !it.equals("Episode", ignoreCase = true) }
                            Text(
                                if (name != null) "$where  \u00B7  $name" else where,
                                color = Color.White.copy(alpha = 0.92f), fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                (page?.overview?.takeIf { it.isNotBlank() } ?: ep.overview).orEmpty().trim(),
                                color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, lineHeight = 24.sp
                            )
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val quiet = Color.White.copy(alpha = 0.6f)
                    if (onPlay != null) {
                        OsKeyHint("OK", "Play E${before.episode}")
                        Spacer(Modifier.width(24.dp))
                    }
                    if (scroll.maxValue > 0) {
                        OsKeyHint("▲ ▼", "Read on", wordColor = quiet)
                        Spacer(Modifier.width(24.dp))
                    }
                    OsKeyHint("Back", "Close", wordColor = quiet)
                }
            }
        }
    }
}
