package com.lumera.app.youtube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.KeyboardCapslock
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** How many times a name's keys have left the screen: the search behind them takes the phone's words again. */
internal object YtNaming { var closed by mutableIntStateOf(0) }

/** The longest name YouTube takes. */
internal const val NAME_MOST = 150

private const val SHIFT = 32
private const val SIGNS = 33
private const val SPACE = 34
private const val DELETE = 35
private const val CLEAR = 36

/**
 * Neon Tokyo OS: a playlist's name, typed on the same keys as the search's. The box's own keyboard
 * came up over the buttons, and once put away it could keep every key of the remote (run 778). A
 * phone on the same network types into it too, and so does a real keyboard, whose Enter is [done].
 * [ideas] are names ready to take; [onDone] null: left as it was.
 */
@Composable
internal fun NameTyping(
    was: String,
    done: String,
    hint: String,
    active: Boolean = true,
    note: String? = null,
    ideas: List<String> = emptyList(),
    /** stands between the name and the keys, and takes the focus with Up from them (the colours of [YtTints]) */
    over: (@Composable () -> Unit)? = null,
    /** with names ready over the keys: each row a little lower, so the buttons stand whole under them */
    tight: Boolean = false,
    onDone: (String?) -> Unit
) {
    var name by remember { mutableStateOf(was) }
    // (a name begins with a capital by itself; Shift gives one more)
    var caps by remember { mutableStateOf(was.isBlank()) }
    var signs by remember { mutableStateOf(false) }
    // (one press makes one playlist: a second OK while YouTube answers made two; function critic round 16)
    var sent by remember { mutableStateOf(false) }
    // (Enter is Done only after letters from a real keyboard: some remotes send it for OK)
    val byHand = remember { booleanArrayOf(false, false) }
    val keys = remember { List(CLEAR + 1) { FocusRequester() } }
    val doneChip = remember { FocusRequester() }
    var last by remember { mutableIntStateOf(0) }
    var inside by remember { mutableStateOf(false) }

    fun set(to: String) { name = to.take(NAME_MOST); if (name.isBlank()) caps = true }
    fun put(s: String) { set(name + s); if (s.isNotBlank()) caps = false }
    fun space() { if (name.isNotEmpty() && !name.endsWith(" ")) put(" ") }
    fun finish() { if (name.isNotBlank() && !sent) { sent = true; onDone(name.trim()) } }

    // (asked again while the page under it has the focus: a menu or a card that lets go later than
    // this came took it back, and the typing went nowhere)
    LaunchedEffect(active, inside) { while (active && !inside) { delay(120); runCatching { keys[last].requestFocus() } } }
    if (active) com.lumera.app.remote_input.phone.PhoneTypes(name, hint = hint, app = "YouTube", onSubmit = { finish() }) { set(it) }
    DisposableEffect(Unit) { onDispose { YtNaming.closed++ } }

    val tall = if (tight) 33.dp else KEY_TALL
    // (the chips carry air under them for a chosen one's dot, which none here has)
    val chips = if (tight) Modifier.height(42.dp).wrapContentHeight(Alignment.Top, unbounded = true) else Modifier
    Column(
        Modifier
            .onFocusChanged { inside = it.hasFocus }
            .onPreviewKeyEvent { e ->
                if (e.key == Key.Enter && byHand[0]) {
                    // (on its way up, so the card that gets the focus back is not pressed by it)
                    if (e.type == KeyEventType.KeyDown) byHand[1] = true
                    else if (byHand[1]) { byHand[1] = false; finish() }
                    return@onPreviewKeyEvent true
                }
                val down = e.type == KeyEventType.KeyDown
                if (e.key == Key.Backspace) { if (down) { byHand[0] = true; set(name.dropLast(1)) }; return@onPreviewKeyEvent true }
                val c = e.nativeKeyEvent.unicodeChar
                if (c <= 0 || Character.isISOControl(c)) return@onPreviewKeyEvent false
                if (down) { byHand[0] = true; if (c == ' '.code) space() else put(String(Character.toChars(c))) }
                true
            }
    ) {
        NameBox(name, hint)
        if (note != null) Text(note, style = Yt.body(13.sp, Yt.Muted), modifier = Modifier.padding(top = 8.dp))
        if (ideas.isNotEmpty()) Row(Modifier.padding(top = 12.dp).then(chips), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ideas.forEachIndexed { i, idea ->
                TextChip(idea, modifier = Modifier.focusProperties {
                    up = FocusRequester.Cancel
                    if (i == 0) left = FocusRequester.Cancel
                    if (i == ideas.lastIndex) right = FocusRequester.Cancel
                }) { byHand[0] = false; set(idea); caps = false; runCatching { doneChip.requestFocus() } }
            }
        }
        over?.invoke()
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            (if (signs) SYMBOLS_OF_SIX else LETTERS_OF_SIX).chunked(6).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    row.forEachIndexed { c, k ->
                        val i = r * 6 + c
                        val shown = if (caps && !signs) k.uppercase() else k
                        KbKey(shown, keys[i], { last = i }, tall = tall, edge = Modifier.focusProperties {
                            if (c == 0) left = FocusRequester.Cancel
                            if (c == row.lastIndex) right = FocusRequester.Cancel
                            if (r == 0 && ideas.isEmpty() && over == null) up = FocusRequester.Cancel
                        }) { byHand[0] = false; put(shown) }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                val low = Modifier.focusProperties { down = doneChip }
                KbKey(null, keys[SHIFT], { last = SHIFT }, icon = Icons.Rounded.KeyboardCapslock, label = "Capital letter", weight = 1.2f, lit = caps && !signs,
                    tall = tall, edge = Modifier.focusProperties { down = doneChip; left = FocusRequester.Cancel }) { if (signs) signs = false else caps = !caps }
                KbKey(if (signs) "ABC" else "&123", keys[SIGNS], { last = SIGNS }, weight = 1.4f, small = true, tall = tall, edge = low) { signs = !signs }
                KbKey(null, keys[SPACE], { last = SPACE }, icon = Icons.Rounded.SpaceBar, label = "Space", weight = 2.6f, tall = tall, edge = low) { byHand[0] = false; space() }
                KbKey(null, keys[DELETE], { last = DELETE }, icon = Icons.AutoMirrored.Rounded.Backspace, label = "Delete", weight = 1.2f, tall = tall, edge = low) { byHand[0] = false; set(name.dropLast(1)) }
                KbKey(null, keys[CLEAR], { last = CLEAR }, icon = Icons.Rounded.Clear, label = "Clear", weight = 1.2f,
                    tall = tall, edge = Modifier.focusProperties { down = doneChip; right = FocusRequester.Cancel }) { byHand[0] = false; set("") }
            }
        }
        Row(Modifier.padding(top = 12.dp).then(chips), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextChip(done, lit = name.isNotBlank(), modifier = Modifier.focusRequester(doneChip).focusProperties { left = FocusRequester.Cancel; down = FocusRequester.Cancel; up = keys[SHIFT] }) { finish() }
            TextChip("Cancel", modifier = Modifier.focusProperties { right = FocusRequester.Cancel; down = FocusRequester.Cancel; up = keys[SIGNS] }) { onDone(null) }
        }
    }
}

/** The name so far, its end by the caret however long it is. */
@Composable
private fun NameBox(name: String, hint: String) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // (a still caret: nothing redraws the screen for good; see the search's)
        val caret = @Composable { Box(Modifier.padding(horizontal = 1.dp).width(2.dp).height(22.dp).background(Yt.Glow)) }
        if (name.isEmpty()) {
            caret()
            Text(hint, style = Yt.body(17.sp, Yt.Muted), maxLines = 1)
        } else {
            val run = rememberScrollState()
            LaunchedEffect(name, run.maxValue) { run.scrollTo(run.maxValue) }
            Text(name, style = Yt.body(17.sp, Yt.Text, FontWeight.Medium), maxLines = 1, softWrap = false, modifier = Modifier.weight(1f, fill = false).horizontalScroll(run, enabled = false))
            caret()
        }
    }
}

/** What a colour of one's own can be besides the picture's own two: clear over the night, and none of them the focus's white. */
private val TINTS = listOf(Color(0xFF58C7C0), Color(0xFFF2B056), Color(0xFFB48CF2))

/**
 * Neon Tokyo OS: the colours [card] can have here, one of them lit: its picture's own, three more, and
 * YouTube's red again. OK on one is enough: it is in that colour behind the keys at once (critic round
 * 77: he could move and name things, and make none of them look his).
 */
@Composable
internal fun YtTints(card: com.lumera.app.youtube.YtVideo, /** it has a picture to take one from (a row has none) */ pictured: Boolean = true) {
    val mine = com.lumera.app.youtube.YtMine
    val id = remember(card) { mine.idOf(card) }
    val news by mine.news.collectAsState()
    val now = remember(id, news) { mine.tint(id)?.let { Color(it) } }
    val context = androidx.compose.ui.platform.LocalContext.current
    val its by androidx.compose.runtime.produceState<Color?>(null, card.thumb) {
        if (pictured) value = runCatching { ambientOf(context, card.thumb) }.getOrNull()?.takeIf { it.alpha > 0f }?.let { c -> androidx.compose.ui.graphics.lerp(c, Color.White, 0.18f).copy(alpha = 1f) }
    }
    // (its place kept from the start: found a moment later, it pushed another colour in under the focus; critic round 78)
    val all = (if (pictured) listOf<Color?>(null, its) else listOf<Color?>(null)) + TINTS
    val called = if (pictured) listOf("No colour", "From its picture", "Sea", "Amber", "Violet") else listOf("No colour", "Sea", "Amber", "Violet")
    var held by remember { mutableIntStateOf(-1) }
    // (pressed before the picture's colour is known: taken as it comes, not a press that did nothing; critic round 79)
    var wanted by remember(id) { mutableStateOf(false) }
    LaunchedEffect(its, wanted) { its?.let { c -> if (wanted) { wanted = false; mine.setTint(id, c.toArgb()) } } }
    Row(Modifier.padding(top = 12.dp).focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        all.forEachIndexed { i, c ->
            var here by remember { mutableStateOf(false) }
            val on = c == now && (i == 0 || c != null)
            Box(
                Modifier.size(28.dp)
                    .focusProperties { up = FocusRequester.Cancel; if (i == 0) left = FocusRequester.Cancel; if (i == all.lastIndex) right = FocusRequester.Cancel }
                    .onFocusChanged { here = it.isFocused; if (it.isFocused) held = i else if (held == i) held = -1 }
                    .drawBehind {
                        if (here) drawCircle(Color.White, size.minDimension / 2f + 4.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx()))
                        // (none of one's own: an empty ring; a red disc there gave no red line; looks critic round 80)
                        if (c == null) drawCircle(Color.White, size.minDimension / 2f - 1.dp.toPx(), alpha = if (i == 0) 0.6f else 0.28f, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())) else drawCircle(c)
                        if (on || (c == null && i == 1 && wanted)) drawCircle(if (c == null) Color.White else Yt.Night, 4.dp.toPx())
                    }
                    .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClickLabel = called[i]) { if (i == 0 || c != null) { wanted = false; mine.setTint(id, c?.toArgb()) } else wanted = true }
            )
        }
        // (each says its name; what is chosen shows on its cards and by its name everywhere)
        Text(if (held >= 0) called[held] else "Its colour here", style = Yt.body(13.sp, if (held >= 0) Yt.Text else Yt.Muted), maxLines = 1, modifier = Modifier.padding(start = 4.dp))
    }
}

/**
 * Names ready for a new playlist that begins with [video]: who made it, the evening it is made, and
 * for music what most are made for. Typing on a TV is slow.
 */
internal fun nameIdeas(video: com.lumera.app.youtube.YtVideo?, music: Boolean, now: Long = System.currentTimeMillis(), zone: java.util.TimeZone = java.util.TimeZone.getDefault()): List<String> {
    // (as many as one line of chips holds)
    var room = 36
    val who = video?.channel.orEmpty().removeSuffix(" - Topic").let { if (music) com.lumera.app.youtube.CoverRules.lead(it) else it }.trim()
    return listOfNotNull(who.takeIf { it.length in 2..15 }, com.lumera.app.youtube.MusicDiary.nameOf(now, now, zone), if (music) "Party" else "Watch together")
        .distinctBy { it.lowercase() }.filter { room -= it.length; room >= 0 }
}

/** Low enough that the name, two ready ones, six rows of keys and the two buttons stand whole in the card menu's panel. */
/** (as tall as the OS's other naming boxes' and the search's: these were a third smaller; whole-OS critic round 68) */
private val KEY_TALL = 36.dp
