package com.lumera.app.youtube.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtModel
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay

/** Search: type with the TV's keyboard (or its microphone), pick a suggestion, results as rows. */
@Composable
fun YtSearch(model: YtModel, open: OpenCard) {
    // Kept in the model too: coming back to Search shows what you searched for above its results.
    // The field itself reads local state, so fast typing never waits a frame for a flow
    var query by remember { mutableStateOf(model.searchQuery.value) }
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var fieldFocused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val results by model.searchResults.collectAsState()
    val glow by animateFloatAsState(if (fieldFocused) 1f else 0f, tween(220), label = "field")
    // Opened from the Search pill or with OK in the menu: the field takes the focus and the
    // keyboard comes up. Just passing over Search in the menu leaves the focus in the menu.
    val field = remember { androidx.compose.ui.focus.FocusRequester() }
    val ask by model.searchFocus.collectAsState()
    LaunchedEffect(ask) {
        if (ask != 0L && System.nanoTime() - ask < 2_000_000_000L) { delay(180); runCatching { field.requestFocus() } }
    }

    LaunchedEffect(query) {
        if (query.isBlank()) { suggestions = emptyList(); return@LaunchedEffect }
        delay(220)
        suggestions = YtEngine.suggestions(query).take(8)
    }

    // After a search the focus goes down to the first result, ready to browse
    val firstResult = remember { androidx.compose.ui.focus.FocusRequester() }
    var landOnResults by remember { mutableStateOf(false) }
    fun go(q: String) {
        query = q
        model.searchQuery.value = q
        keyboard?.hide()
        landOnResults = true
        model.search(q)
    }
    val haveResults = results.rows.isNotEmpty()
    LaunchedEffect(haveResults, landOnResults) {
        if (haveResults && landOnResults) {
            delay(90)
            runCatching { firstResult.requestFocus() }
            landOnResults = false
        }
    }

    Column(Modifier.fillMaxSize().padding(top = 48.dp)) {
        Text("SÖK", style = YtType.eyebrow(12.sp), modifier = Modifier.padding(start = Yt.Gutter))
        Row(
            Modifier
                .padding(start = Yt.Gutter, end = 120.dp, top = 10.dp)
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(Color.White.copy(alpha = 0.06f + 0.06f * glow))
                .border(1.5.dp, Color.White.copy(alpha = 0.18f + 0.82f * glow), RoundedCornerShape(32.dp))
                .padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, null, tint = Yt.Text, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(14.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Sök på YouTube", style = Yt.body(20.sp, Yt.Muted))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it; model.searchQuery.value = it },
                    singleLine = true,
                    textStyle = Yt.body(20.sp, Yt.Text),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { go(query) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(field).onFocusChanged { fieldFocused = it.isFocused }
                )
            }
        }
        AnimatedVisibility(suggestions.isNotEmpty(), enter = fadeIn() + slideInVertically { -it / 3 }, exit = fadeOut() + slideOutVertically { -it / 3 }) {
            LazyRow(contentPadding = PaddingValues(horizontal = Yt.Gutter, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(suggestions, key = { it }) { s -> SuggestionChip(s) { go(s) } }
            }
        }
        when {
            results.rows.isEmpty() && results.loading -> Box(Modifier.fillMaxWidth().padding(60.dp), contentAlignment = Alignment.Center) { NeonSpinner() }
            results.rows.isEmpty() && results.error != null -> EmptyNote(results.error!!)
            results.rows.isEmpty() -> EmptyNote("Sök efter videor, kanaler, låtar och spellistor")
            // Results look like Home: Shorts upright, songs with square covers, the same calm glide
            else -> YtRowsPivot { LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(results.rows, key = { i, r -> "${r.title}|${r.items.firstOrNull()?.key}#$i" }) { i, row ->
                    YtRowView(
                        row,
                        onOpen = { v, r -> open(v, r, v.kind == YtVideo.Kind.Music) },
                        onFocused = { model.focused.value = it },
                        onNeedMore = { model.more(model.searchResults, it) },
                        square = row.items.count { it.kind == YtVideo.Kind.Music } * 2 > row.items.size,
                        vertical = com.lumera.app.youtube.HomeRows.isShorts(row),
                        firstRequester = if (i == 0) firstResult else null
                    )
                }
            } }
        }
    }
}

@Composable
private fun SuggestionChip(text: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "sug")
    Text(
        text,
        style = Yt.body(15.sp, if (focused) Yt.Night else Yt.Text),
        modifier = Modifier
            .graphicsLayer { val s = 1f + 0.06f * f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(20.dp))
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.08f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp)
    )
}
