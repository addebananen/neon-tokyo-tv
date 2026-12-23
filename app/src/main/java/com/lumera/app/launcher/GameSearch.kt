package com.lumera.app.launcher

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.lumera.app.os.GameFind
import com.lumera.app.os.OsAccess

/**
 * Neon Tokyo OS: the game view's Search. The OS search's own grid of keys on the left with what was
 * typed over it, and on the right the games it finds as covers, the best answer first (a name that
 * starts so, then one whose words do, then initials: "smw" is Super Mario World); nothing typed
 * lists every game by name. OK on a cover plays it, OK held opens its options, Back goes back to the
 * view. Laid out as the game's options are, over Home's blur.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun GameSearch(games: List<AnyGame>, typed: String, onPlay: (AnyGame) -> Unit, onHold: (AnyGame) -> Unit, onDone: () -> Unit) {
    val query = remember { mutableStateOf(typed) }
    val found = remember(games, query.value) { GameFind.find(games, query.value) { it.title } }
    // (a box that lies wide, a Super Nintendo's, two columns at the row's height as in the game
    // view, not letterboxed in a tall cover; games critic round 3)
    val context = androidx.compose.ui.platform.LocalContext.current
    val wide by androidx.compose.runtime.produceState(emptySet<String>(), found, com.lumera.app.os.RetroLibrary.artCame) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            found.filter { g -> g.classic != null && com.lumera.app.os.RetroLibrary.isWide(context, g.classic) == true }.map { it.key }.toSet()
        }
    }
    LaunchedEffect(Unit) { Log.i(TAG, "open") }
    LaunchedEffect(query.value, found.size) { if (query.value.isNotBlank()) Log.i(TAG, "\"${query.value}\": ${found.size} found") }
    DisposableEffect(Unit) { onDispose { Log.i(TAG, "closed") } }
    VeilsHome()

    Dialog(
        onDismissRequest = onDone,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        val view = LocalView.current
        val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            blurBehind(window, blur)
            onDispose { }
        }
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(if (OsAccess.still) 260 else 480, easing = FastOutSlowInEasing)) }
        val told = remember { booleanArrayOf(false) }
        val keys = remember { FocusRequester() }
        val results = remember { FocusRequester() }
        var keysHave by remember { mutableStateOf(false) }
        var inResults by remember { mutableStateOf(false) }
        FocusOnceShown(keys) { keysHave || inResults }
        Box(Modifier.fillMaxSize().drawBehind {
            sheetNight(rise.value)
            if (!told[0] && rise.value >= 1f) { told[0] = true; Log.i(TAG, "drawn") }
        }) {
            Row(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = rise.value
                        if (!OsAccess.still) translationY = (1f - rise.value) * 18.dp.toPx()
                    }
                    .padding(start = Side, end = Side, top = 44.dp, bottom = 24.dp)
            ) {
                // The keys, what was typed over them, and what the keys do at the foot
                Column(Modifier.width(360.dp).fillMaxHeight()) {
                    BasicText(
                        "Search your games",
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 30.sp, color = Color.White),
                        maxLines = 1
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x990B1A33))
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NeonGlyph(Glyph.Search, Color.White.copy(alpha = 0.6f), Modifier.size(20.dp), plain = true)
                        Spacer(Modifier.width(12.dp))
                        BasicText(
                            query.value.ifEmpty { "A game's name" },
                            style = TextStyle(
                                fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 22.sp,
                                color = if (query.value.isEmpty()) Color.White.copy(alpha = 0.32f) else Color.White
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!inResults) Box(Modifier.padding(start = 2.dp).width(2.dp).height(24.dp).background(OsChosen.copy(alpha = 0.9f)))
                    }
                    Spacer(Modifier.height(18.dp))
                    com.lumera.app.ui.search.OsNameKeys(
                        nameState = query,
                        onDone = { if (found.isNotEmpty()) runCatching { results.requestFocus() } },
                        entryRequester = keys,
                        doneLabel = "Results",
                        doneWhenEmpty = true,
                        modifier = Modifier.onFocusChanged { keysHave = it.hasFocus; if (it.hasFocus) inResults = false }.focusGroup()
                    )
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                        if (inResults) {
                            SheetHint("OK", "Play")
                            SheetHint("Hold OK", "Options")
                        } else SheetHint("OK", "Type")
                        SheetHint("Back", "Close")
                    }
                }
                Spacer(Modifier.width(40.dp))
                // What it found, as the view's covers
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    BasicText(
                        when {
                            query.value.isBlank() -> if (found.size == 1) "1 game, by name" else "${found.size} games, by name"
                            found.isEmpty() -> "No game called \u201C${query.value.trim()}\u201D"
                            found.size == 1 -> "1 game"
                            else -> "${found.size} games"
                        },
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = Color.White.copy(alpha = 0.72f)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    val grid = rememberLazyGridState()
                    LaunchedEffect(query.value) { if (grid.firstVisibleItemIndex > 0) grid.scrollToItem(0) }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        state = grid,
                        horizontalArrangement = Arrangement.spacedBy(CoverGap),
                        verticalArrangement = Arrangement.spacedBy(CoverGap),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp, start = 6.dp, end = 6.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .onFocusChanged { inResults = it.hasFocus }
                            // (Right from the keys lands on the best answer, not the nearest cover)
                            .focusProperties { enter = { results } }
                            .focusGroup()
                    ) {
                        itemsIndexed(found, key = { _, g -> g.key }, span = { _, g -> androidx.compose.foundation.lazy.grid.GridItemSpan(if (g.key in wide) minOf(2, maxLineSpan) else 1) }) { i, g ->
                            // (each answer named under its cover, and where it plays: a box's own
                            // art often has no title to read at this size; visual critic 3)
                            Column {
                                Cover(
                                    g,
                                    wide = g.key in wide,
                                    modifier = if (i == 0) Modifier.focusRequester(results) else Modifier,
                                    waiting = false,
                                    onFocus = { },
                                    onPlay = { Log.i(TAG, "play ${g.title}"); onPlay(g) },
                                    onHold = { onHold(g) },
                                    named = false
                                )
                                BasicText(
                                    g.title,
                                    style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 17.sp, color = Color.White.copy(alpha = 0.92f)),
                                    // (two lines, so "Super Mario World" is read whole; games critic 4)
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 2.dp, top = 8.dp)
                                )
                                BasicText(
                                    g.classic?.console?.short ?: g.pc?.let { "PC" } ?: "On the box",
                                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f)),
                                    maxLines = 1,
                                    modifier = Modifier.padding(start = 2.dp, top = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val TAG = "GameSearch"
