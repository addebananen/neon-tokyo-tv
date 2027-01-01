package com.lumera.app.launcher

import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.lumera.app.os.OsAccess
import com.lumera.app.os.osPress

/**
 * Neon Tokyo OS: a name typed with the remote, laid over Settings as its own page (Settings ›
 * Profiles › a profile › Name). On the left the face the name makes (its first letter) or a tag,
 * and the name as it is typed; on the right a grid of keys six across, as the OS's search has
 * (Adrian chose a compact grid over the one-row alphabet), the letters Swedish names need
 * included, and under them Space, Delete and Done. Letters start each word in capitals. A
 * keyboard's own keys type too. Back leaves the name as it was.
 */
@Composable
internal fun OsNameSheet(
    title: String,
    initial: String,
    face: HomeProfile?,
    maxLength: Int = 20,
    /** Keys after the letters: the digits on every sheet, so there is one keyboard (round 64 counted three); a note has its stops too. */
    extra: String = Digits,
    /** The sign on the left where there is no face (Find a setting: a magnifier). */
    mark: Glyph = Glyph.Tag,
    /** Over Home itself rather than over Settings (the theme picker): the night over Home is drawn here. */
    night: Boolean = false,
    /** What stands on the room's TV as the name is typed, where that is neither a face nor words (the cat), and its light. */
    onTv: (@Composable (String) -> Unit)? = null,
    tvLight: Color = Color(0xFF4FA8FF),
    /** Words rather than a name: a capital only where a sentence starts. */
    words: Boolean = false,
    /** Nothing at all is an answer too: Done with every letter gone gives an empty one. */
    blank: Boolean = false,
    /** Names that are asked for most: they lie on the line while nothing is written, and one press is the answer. */
    likely: List<String> = emptyList(),
    onDone: (String) -> Unit,
    onClose: () -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    // (one of the names that lie ready, while it has the focus: what stands on the TV says it already)
    var near by remember { mutableStateOf<String?>(null) }
    fun type(c: Char) { name = if (words) written(name, c, maxLength) else typed(name, c, maxLength) }
    fun space() { name = spaced(name, maxLength) }
    fun delete() { if (name.isNotEmpty()) name = name.dropLast(1) }
    fun done() {
        val clean = name.trim().replace(Regex(" +"), " ")
        Log.i("OsName", "done ${if (clean.isEmpty()) "(kept)" else clean}")
        if (clean.isNotEmpty() || (blank && initial.isNotEmpty())) onDone(clean) else onClose()
    }
    LaunchedEffect(Unit) { Log.i("OsName", "open $title") }
    // A phone's keyboard types the name too: it comes up by itself on a phone with the remote open
    com.lumera.app.remote_input.phone.PhoneTypes(name, hint = title, onSubmit = { done() }) { typed ->
        // (letters, spaces, ' and -, and the characters this sheet's keys add, such as a look's digits)
        name = typed.filter { it.isLetter() || it == ' ' || it in "'\u2019-" || it in extra }.take(maxLength)
        Log.i("OsName", "typed from the phone")
    }
    OverASheet()
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
            onDispose { }
        }
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(if (OsAccess.still) 220 else 420, easing = FastOutSlowInEasing)) }
        val first = remember { FocusRequester() }
        val keysFirst = remember { FocusRequester() }
        var landed by remember { mutableStateOf(false) }
        FocusOnceShown(first) { landed }
        Row(
            Modifier
                .fillMaxSize()
                // (over Home the night comes first and the keys out of it: they crossed the picker's own words, critic t13)
                .drawBehind { if (night) sheetNight((rise.value * 1.7f).coerceAtMost(1f)) }
                .graphicsLayer {
                    alpha = if (night) ((rise.value - 0.35f) / 0.65f).coerceIn(0f, 1f) else rise.value
                    if (!OsAccess.still) translationY = (1f - rise.value) * 14.dp.toPx()
                }
                // A keyboard's own keys type as well (a phone's or a USB keyboard)
                .typesNames(extra, onKey = { type(it) }, onSpace = { space() }, onDelete = { delete() }, onDone = { done() })
                .padding(start = Side, end = Side, top = 44.dp, bottom = 24.dp)
        ) {
            // The face the name makes, and the name as it is typed, where Settings shows the row in focus
            Box(Modifier.weight(0.4f).fillMaxHeight()) {
                // (the room where Settings has it, up at its TV: what is typed stands on it as it is typed.
                // Round 62: the room gave way to a flat disc here)
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    RoomFront(if (face != null) faceLight(face) else tvLight, if (OsAccess.still) 0 else name.length / 3) {
                        if (onTv != null) onTv(name.ifEmpty { near.orEmpty() }) else if (face != null) PersonOnTv(face.copy(name = name)) else WordsOnTv(mark, name)
                    }
                    Spacer(Modifier.height(78.dp))
                }
                Row(Modifier.align(Alignment.BottomStart), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    SheetHint("OK", "Type")
                    SheetHint("Hold OK", "Capital")
                    SheetHint("Back", if (initial.isBlank()) (if (words || mark == Glyph.Search) "Cancel" else if (blank) "Skip" else "No name") else if (words) "Keep it" else "Keep \u2018$initial\u2019")
                }
            }
            Spacer(Modifier.width(40.dp))
            Column(Modifier.weight(0.6f).fillMaxHeight()) {
                OsSheetTitle(title, Modifier.padding(start = 18.dp))
                Spacer(Modifier.height(18.dp))
                // (as wide as the keys under it, round t2: the line ran on past the grid)
                Box(Modifier.padding(start = 18.dp).width(KeysWide)) {
                    NameLine(if (words && name.length > 26) "\u2026" + name.takeLast(25) else name, Modifier, caret = near == null)
                    if (name.isEmpty() && initial.isEmpty() && likely.isNotEmpty()) Row(Modifier.padding(start = 14.dp, top = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        likely.forEachIndexed { i, n ->
                            Key(n, Modifier.height(34.dp).then(if (i == 0) Modifier.focusRequester(first) else Modifier), onFocus = { landed = true; near = n }, side = 11.dp) {
                                Log.i("OsName", "done $n")
                                onDone(n)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
                Keys(
                    keys = Letters + extra.toList(),
                    first = if (likely.isEmpty() || initial.isNotEmpty()) first else keysFirst,
                    onLanded = { landed = true; near = null },
                    onKey = { type(it) },
                    onSpace = { space() },
                    onDelete = { delete() },
                    onDone = { done() },
                    capital = if (words) written(name, 'a', maxLength + 1).last() == 'A' else name.isEmpty() || name.last() == ' ' || name.last() == '-',
                    modifier = Modifier.padding(start = 18.dp)
                )
            }
        }
    }
}

/** [text] with [c] typed after it: a capital only where a sentence starts. */
internal fun written(text: String, c: Char, max: Int): String {
    if (text.length >= max) return text
    val said = text.trimEnd()
    val starts = said.isEmpty() || (said.last() in ".!?" && said.length < text.length)
    return text + if (starts) c.uppercaseChar() else c
}

/** [name] with [c] typed after it: each word starting in a capital, no longer than [max]. */
internal fun typed(name: String, c: Char, max: Int): String {
    if (name.length >= max) return name
    val capital = name.isEmpty() || name.last() == ' ' || name.last() == '-'
    return name + if (capital) c.uppercaseChar() else c
}

/** [name] with a space after it (one between words, none first). */
internal fun spaced(name: String, max: Int): String = if (name.isNotEmpty() && name.last() != ' ' && name.length < max) "$name " else name

/** A keyboard's own keys typing a name (a phone's or a USB keyboard), beside the remote's grid. */
internal fun Modifier.typesNames(extra: String, onKey: (Char) -> Unit, onSpace: () -> Unit, onDelete: () -> Unit, onDone: () -> Unit): Modifier =
    onPreviewKeyEvent { e ->
        val k = e.nativeKeyEvent
        if (k.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
        val c = k.unicodeChar.toChar()
        when {
            k.keyCode == KeyEvent.KEYCODE_DEL -> { onDelete(); true }
            k.keyCode == KeyEvent.KEYCODE_SPACE -> { onSpace(); true }
            k.keyCode == KeyEvent.KEYCODE_ENTER && k.isFromKeyboard() -> { onDone(); true }
            c.isLetter() || c == '-' || c == '\'' || c == '\u2019' || (c in extra) -> { onKey(c.lowercaseChar()); true }
            else -> false
        }
    }

/** The name as it stands, large on one line over a fine rule, the caret blinking after it. */
@Composable
internal fun NameLine(name: String, modifier: Modifier, centred: Boolean = false, /** Nothing is being written: no caret. */ caret: Boolean = true) {
    val blink = rememberInfiniteTransition(label = "caret")
    // (never quite gone between blinks: round t2's still caught it off and read no caret)
    val on by blink.animateFloat(1f, 0.3f, infiniteRepeatable(tween(560), RepeatMode.Reverse), label = "caretOn")
    Column(modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (centred) Arrangement.Center else Arrangement.Start,
            modifier = Modifier.height(44.dp).then(if (centred) Modifier.fillMaxWidth() else Modifier)
        ) {
            BasicText(
                name,
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 30.sp, color = Color.White),
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
            Box(
                Modifier
                    .padding(start = 3.dp)
                    .size(2.dp, 30.dp)
                    .graphicsLayer { alpha = if (!caret) 0f else if (OsAccess.still) 1f else on }
                    .background(Color.White)
            )
        }
        if (!centred) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.3f)))
    }
}

/** The digits, after the letters on every sheet. */
internal const val Digits = "0123456789"

/** The letters six across (Swedish names' Å, Ä and Ö among them), then Space, Delete and Done. */
internal val Letters = "abcdefghijklmnopqrstuvwxyzåäö-".toList()

@Composable
internal fun Keys(
    keys: List<Char>,
    first: FocusRequester,
    onLanded: () -> Unit,
    onKey: (Char) -> Unit,
    onSpace: () -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier,
    /** The next letter is a capital: the keys say what they type, as the OS's search keys do (round 66 counted three keyboards). */
    capital: Boolean = true
) {
    val gap = 6.dp
    // (shorter keys when there are more rows of them, so the grid still ends above the foot)
    val tall = if (keys.size > 36) 34.dp else 40.dp
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        keys.chunked(6).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEachIndexed { i, c ->
                    Key(
                        if (capital) c.uppercase() else c.toString(),
                        Modifier.width(KeyW).height(tall).then(if (r == 0 && i == 0) Modifier.focusRequester(first) else Modifier),
                        onFocus = onLanded,
                        // (held, a letter is the other size: "McKay", critic t14)
                        onHold = if (c.isLetter()) ({ if (capital) onKey(c) else onKey(c.uppercaseChar()) }) else null
                    ) { onKey(c) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            // (the apostrophe beside Space on every keyboard: alone on a row of its own it pushed
            // Space, Delete and Done down, round t12)
            val wide = KeyW * 2 + gap
            val rest = (KeyW * 3 + gap) / 2
            Key("Space", Modifier.width(wide).height(tall), onFocus = onLanded, onClick = onSpace)
            Key("\u2019", Modifier.width(KeyW).height(tall), onFocus = onLanded) { onKey('\u2019') }
            Key("Delete", Modifier.width(rest).height(tall), onFocus = onLanded, onClick = onDelete)
            Key("Done", Modifier.width(rest).height(tall), onFocus = onLanded, strong = true, onClick = onDone)
        }
    }
}

private val KeyW = 54.dp

/** The key grid's width: six keys and the five gaps between them. */
internal val KeysWide = KeyW * 6 + 6.dp * 5

/** A key: a breath of glass at rest, the OS's white plate with dark writing in focus. */
@Composable
private fun Key(label: String, modifier: Modifier, onFocus: () -> Unit, strong: Boolean = false, onHold: (() -> Unit)? = null, /** The air beside its word, for a key as wide as what it says. */ side: androidx.compose.ui.unit.Dp = 0.dp, onClick: () -> Unit) {
    // (held to its end; and pressed here at all: a press that began on the page before is not an answer on this one)
    val held = remember { booleanArrayOf(false, false) }
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 120 else 200), label = "key")
    Box(
        modifier
            .osPress()
            .graphicsLayer {
                val grow = if (OsAccess.still) 1f else 1f + 0.06f * lit
                scaleX = grow; scaleY = grow
            }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .onPreviewKeyEvent { e ->
                val k = e.nativeKeyEvent
                val ok = k.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || (k.keyCode == KeyEvent.KEYCODE_ENTER && !k.isFromKeyboard())
                if (ok && k.action == KeyEvent.ACTION_DOWN && k.repeatCount == 0) held[1] = true
                if (ok && onHold != null && k.action == KeyEvent.ACTION_DOWN) {
                    if (k.repeatCount == 0) held[0] = false
                    else if (!held[0] && k.eventTime - k.downTime >= android.view.ViewConfiguration.getLongPressTimeout()) { held[0] = true; onHold() }
                }
                if (ok && k.action == KeyEvent.ACTION_UP) { if (held[0]) held[0] = false else if (held[1]) onClick(); held[1] = false; true } else ok
            }
            .focusable()
            .clip(RoundedCornerShape(10.dp))
            .drawBehind {
                // (Done stands out at rest as the way out: round t2 found it the same as Space and
                // Delete; round t4 its blue plate a third accent; round t7 its cyan rim the only cyan
                // key of the OS: now a key as the others, a step brighter, its word in a firmer weight)
                val rest = Color.White.copy(alpha = (if (OsAccess.contrast) 0.14f else 0.08f) + (if (strong) 0.08f else 0f))
                drawRect(lerp(rest, Color.White.copy(alpha = 0.95f), lit))
            },
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            label,
            modifier = Modifier.padding(horizontal = side),
            style = TextStyle(
                fontFamily = OutfitFamily, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium, fontSize = if (label.length > 1) 14.sp else 17.sp,
                color = lerp(Color.White, Color(0xFF0A1222), lit)
            )
        )
    }
}

/** A key from a real keyboard (a phone's or a USB one), not the remote's OK. */
private fun KeyEvent.isFromKeyboard(): Boolean =
    device?.keyboardType == android.view.InputDevice.KEYBOARD_TYPE_ALPHABETIC
