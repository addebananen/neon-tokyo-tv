package com.lumera.app.livetv

import com.lumera.app.ui.player.base.letGo
import com.lumera.app.ui.motion.osTrailingFade
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.lumera.app.ui.motion.osNeonRim
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.delay

/** At most this many channels at once in a multiview (the box decodes four HD pictures). */
internal const val MULTIVIEW_MAX = 4

/**
 * Neon Tokyo OS (the box): two to four live channels at once, as sport is watched (critic film
 * round 21: YouTube TV's multiview). The arrows move the frame, and the sound with it; OK puts
 * the framed channel on the whole screen; Back leaves. Every picture is kept to 960 x 540 (four
 * of them still fit the box's decoder), and each lets go of its decoder when this closes.
 */
@Composable
internal fun OsMultiview(
    channels: List<IptvChannel>,
    guide: Map<String, List<Programme>>,
    onFull: (IptvChannel) -> Unit,
    onClose: () -> Unit,
    /** The household's channels, favourites first, to swap one in from. */
    others: List<IptvChannel> = emptyList(),
    /** The picture at an index changes channel. */
    onSwap: (Int, IptvChannel) -> Unit = { _, _ -> },
    /** A channel joins the pictures (up to four); null where none can. */
    onAdd: ((IptvChannel) -> Unit)? = null
) {
    var framed by remember { mutableIntStateOf(0) }
    // (two layouts, Play/Pause between them, as Apple TV's multiview: a grid, or the framed
    // picture large with the others stacked beside it; two side by side left 40 % of the
    // screen's height empty, critic film round 35)
    var featured by remember { mutableStateOf(false) }
    // (the sound stays on a channel that plays: framed on one with no picture, the sound followed
    // the frame there and nothing was heard, critic film round 29)
    var soundAt by remember { mutableIntStateOf(0) }
    val dead = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    // Down from the lower pictures: a strip of the other channels, OK swaps the one picked in for
    // the framed picture, without leaving (critic film round 23: YouTube TV changes a picture in
    // place; here channels came only from the guide's menu)
    var picking by remember { mutableStateOf(false) }
    var pick by remember { mutableIntStateOf(0) }
    // (big picture with one beside it: the room over the small one holds "Add a channel", framed
    // with Up; OK opens the strip to add one, critic film round 37: a 367 x 213 px black void
    // stood there)
    var onAddTile by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val choices = remember(others, channels) { others.filter { o -> channels.none { it.id == o.id } }.take(60) }
    val focus = remember { FocusRequester() }
    OsScoresWhileMatches(channels.mapNotNull { c -> guide[c.epgId]?.firstOrNull { it.isOn(System.currentTimeMillis()) }?.title }, System.currentTimeMillis())
    val sound = rememberLiveSound()
    LiveOnScreen.Counted()
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { focus.requestFocus() }
        android.util.Log.i("NeonLive", "multiview: ${channels.joinToString { it.name }}")
    }
    // (a picture that fails while it has the sound hands it to the first that plays)
    val onDead: (Int) -> Unit = { i ->
        channels.getOrNull(i)?.let { c -> if (c.id !in dead) dead.add(c.id) }
        if (i == soundAt) channels.indices.firstOrNull { j -> channels[j].id !in dead }?.let { j ->
            soundAt = j
            android.util.Log.i("NeonLive", "multiview: sound to ${channels[j].name}, ${channels.getOrNull(i)?.name} has no picture")
        }
    }
    // Two side by side; three or four in a square of two by two (or the big picture)
    val columns = 2
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF02050D))
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent e.key == Key.Back
                // (OK and Play/Pause act once however long they are held: OK held on a picture
                // opened its channel, and held in the strip it added one channel after another;
                // the speed critic, round 22)
                if (e.nativeKeyEvent.repeatCount > 0 && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.MediaPlayPause)) return@onPreviewKeyEvent true
                val n = channels.size
                if (picking) {
                    when (e.key) {
                        Key.DirectionLeft -> pick = (pick - 1).coerceAtLeast(0)
                        Key.DirectionRight -> pick = (pick + 1).coerceAtMost(choices.lastIndex)
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            choices.getOrNull(pick)?.let { c ->
                                if (adding && onAdd != null) {
                                    android.util.Log.i("NeonLive", "multiview: ${c.name} added")
                                    onAdd(c)
                                    framed = n
                                    soundAt = n
                                } else {
                                    android.util.Log.i("NeonLive", "multiview: ${channels.getOrNull(framed)?.name} swapped for ${c.name}")
                                    onSwap(framed, c)
                                    // (the channel swapped in is heard, as the framed one is)
                                    soundAt = framed
                                }
                            }
                            picking = false
                            adding = false
                            onAddTile = false
                        }
                        Key.DirectionUp, Key.Back, Key.Escape -> { picking = false; adding = false }
                        else -> return@onPreviewKeyEvent false
                    }
                    return@onPreviewKeyEvent true
                }
                val canAdd = onAdd != null && choices.isNotEmpty()
                val addInBig = featured && n == 2 && canAdd
                // (three in the grid: the square's fourth place holds it, right of the third and
                // under the second, critic film round 38)
                val addInGrid = !featured && n == 3 && canAdd
                if (onAddTile) {
                    if (!addInBig && !addInGrid) onAddTile = false
                    else {
                        when (e.key) {
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                adding = true
                                picking = true
                                pick = 0
                                android.util.Log.i("NeonLive", "multiview: channel strip to add one")
                            }
                            Key.DirectionDown, Key.DirectionLeft -> if (addInBig || e.key == Key.DirectionLeft) onAddTile = false
                            Key.DirectionUp -> if (addInGrid) {
                                onAddTile = false
                                framed = 1
                                channels.getOrNull(1)?.let { c -> if (c.id !in dead) soundAt = 1 }
                            }
                            Key.Back, Key.Escape -> onClose()
                            Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { onAddTile = false; featured = !featured }
                            else -> {}
                        }
                        return@onPreviewKeyEvent true
                    }
                }
                // (three in the big picture: Up from the large one adds a fourth, the strip at once,
                // as the grid's fourth place does; nothing said how, critic film round 48)
                if (featured && n == 3 && canAdd && framed == 0 && e.key == Key.DirectionUp) {
                    adding = true
                    picking = true
                    pick = 0
                    android.util.Log.i("NeonLive", "multiview: channel strip to add a fourth")
                    return@onPreviewKeyEvent true
                }
                if ((addInBig && e.key == Key.DirectionUp) ||
                    (addInGrid && ((framed == 2 && e.key == Key.DirectionRight) || (framed == 1 && e.key == Key.DirectionDown)))
                ) {
                    onAddTile = true
                    android.util.Log.i("NeonLive", "multiview: add a channel in focus")
                    return@onPreviewKeyEvent true
                }
                if (e.key == Key.MediaPlayPause || e.key == Key.MediaPlay || e.key == Key.MediaPause) {
                    featured = !featured
                    android.util.Log.i("NeonLive", "multiview: ${if (featured) "big picture, ${channels.getOrNull(framed)?.name} large" else "grid"}")
                    return@onPreviewKeyEvent true
                }
                // (the second of three in the grid has the fourth place under it: not the last row)
                val lastRow = if (featured) framed == n - 1 || channels.getOrNull(framed)?.id in dead else framed + columns >= n && !(addInGrid && framed == 1)
                if (e.key == Key.DirectionDown && lastRow && choices.isNotEmpty()) {
                    picking = true
                    pick = 0
                    android.util.Log.i("NeonLive", "multiview: channel strip for ${channels.getOrNull(framed)?.name}")
                    return@onPreviewKeyEvent true
                }
                val next = if (featured) when (e.key) {
                    // (large, then the stack beside it in its order: Right and Down go on to
                    // the next, Left and Up back)
                    Key.DirectionLeft, Key.DirectionUp -> (framed - 1).coerceAtLeast(0)
                    Key.DirectionRight, Key.DirectionDown -> (framed + 1).coerceAtMost(n - 1)
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        channels.getOrNull(framed)?.let { c ->
                            android.util.Log.i("NeonLive", "multiview: ${c.name} on the whole screen")
                            onFull(c)
                        }
                        return@onPreviewKeyEvent true
                    }
                    Key.Back, Key.Escape -> { onClose(); return@onPreviewKeyEvent true }
                    else -> return@onPreviewKeyEvent false
                } else when (e.key) {
                    Key.DirectionLeft -> if (framed % columns > 0) framed - 1 else framed
                    Key.DirectionRight -> if (framed % columns < columns - 1 && framed + 1 < n) framed + 1 else framed
                    Key.DirectionUp -> if (framed - columns >= 0) framed - columns else framed
                    Key.DirectionDown -> if (framed + columns < n) framed + columns else framed
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        channels.getOrNull(framed)?.let { c ->
                            android.util.Log.i("NeonLive", "multiview: ${c.name} on the whole screen")
                            onFull(c)
                        }
                        return@onPreviewKeyEvent true
                    }
                    Key.Back, Key.Escape -> { onClose(); return@onPreviewKeyEvent true }
                    else -> return@onPreviewKeyEvent false
                }
                if (next != framed) {
                    framed = next
                    val c = channels.getOrNull(next)
                    if (c != null && c.id !in dead) {
                        soundAt = next
                        // (something else took the sound: moving it takes it back)
                        if (!sound.ours) sound.take()
                        android.util.Log.i("NeonLive", "multiview: sound from ${c.name}")
                    } else android.util.Log.i("NeonLive", "multiview: ${c?.name} has no picture, the sound stays on ${channels.getOrNull(soundAt)?.name}")
                }
                true
            }
            .focusable()
            // (on the player's 55 dp keyline, as the channel banner and the player stand: the
            // pictures began at 58 px against their 74, critic film round 23)
            .padding(horizontal = 55.dp, vertical = 28.dp)
    ) {
        // (a head over the pictures, what this is and where the sound comes from, the clock on
        // its right as the channel banner has it: the pictures floated under an empty black band,
        // critic film round 34)
        val clock by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
            while (true) { kotlinx.coroutines.delay(15_000L); value = System.currentTimeMillis() }
        }
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                listOfNotNull("MULTIVIEW", channels.getOrNull(soundAt)?.name?.let { "SOUND FROM ${it.uppercase()}" }).joinToString("  \u00B7  "),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(hhmm(clock), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        // (every picture in one place, laid out by where it stands: moving between the grid and
        // the big picture, each slides and grows to its new place, its player kept playing)
        // (the strip of channels takes the foot: the pictures step up 30 dp for it, over the empty
        // band they had above them, critic film round 65)
        val lift by androidx.compose.animation.core.animateDpAsState(if (picking) (-30).dp else 0.dp, androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 380f), label = "mvLift")
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { translationY = lift.toPx() }) {
            val addInGrid = !featured && channels.size == 3 && onAdd != null && choices.isNotEmpty()
            // (the big place for one that plays: framed on a channel with no picture the live match stood
            // small beside a large empty card, critic film round 71; the frame goes there all the same)
            var large by remember { mutableIntStateOf(framed) }
            val lively = channels.getOrNull(framed)?.let { it.id !in dead } == true || channels.none { it.id !in dead }
            val main = if (lively) framed else large.takeIf { i -> channels.getOrNull(i)?.let { it.id !in dead } == true } ?: channels.indexOfFirst { it.id !in dead }.coerceAtLeast(0)
            androidx.compose.runtime.SideEffect { large = main }
            val spots = remember(channels.size, featured, main, maxWidth, maxHeight, addInGrid) {
                multiviewSpots(channels.size, featured, main, maxWidth.value, maxHeight.value, addSlot = addInGrid)
            }
            channels.forEachIndexed { i, channel ->
                // (a picture swapped for another channel starts afresh: its own player, the old
                // one let go)
                androidx.compose.runtime.key(channel.id) {
                    val spot = spots.getOrNull(i)
                    if (spot != null) {
                        val glide = androidx.compose.animation.core.spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.9f, stiffness = 380f)
                        val x by androidx.compose.animation.core.animateDpAsState(spot.x.dp, glide, label = "mvX")
                        val y by androidx.compose.animation.core.animateDpAsState(spot.y.dp, glide, label = "mvY")
                        val w by androidx.compose.animation.core.animateDpAsState(spot.w.dp, glide, label = "mvW")
                        val hh by androidx.compose.animation.core.animateDpAsState(spot.h.dp, glide, label = "mvH")
                        val t = System.currentTimeMillis()
                        // (read as it is laid out: every picture was made again at every frame of the glide)
                        Column(Modifier.offset { androidx.compose.ui.unit.IntOffset(x.roundToPx(), y.roundToPx()) }.layout { m, c ->
                            val wide = w.roundToPx()
                            val p = m.measure(c.copy(minWidth = wide, maxWidth = wide))
                            layout(p.width, p.height) { p.place(0, 0) }
                        }) {
                            // (a match on: its score after its name, as the channel list has it,
                            // critic film round 38)
                            val onNowShow = guide[channel.epgId]?.firstOrNull { it.isOn(t) }
                            MultiviewTile(
                                channel = channel,
                                onNow = onNowShow?.title,
                                // (the score its own words at the caption's end, never cut: in a
                                // small picture "… · 3…" lost it, critic film round 39)
                                score = onNowShow?.let { p -> OsLiveScore.of(p.title, OsLiveScore.seen, t, p.start, p.stop)?.takeIf { !OsLiveScore.hidden }?.let { if (it.live) "\u25CF${it.words}" else it.words } },
                                framed = i == framed && !onAddTile,
                                quiet = picking,
                                bigCard = spot.w >= 400f,
                                sound = i == soundAt && sound.ours,
                                onDead = { onDead(i) },
                                // (a picture that came back: the sound and Move the sound are its
                                // own again, the speed critic, round 22)
                                onAlive = { dead.remove(channel.id) },
                                modifier = Modifier.fillMaxWidth(),
                                ratio = { if (hh.value > 1f) w.value / hh.value else 16f / 9f },
                                // (three or more: the letters on every tile, and the time left on
                                // none, the line at each tile's foot shows it: one side tile said
                                // "57 min left" and its neighbour nothing, critic film round 51)
                                // (and in the big picture with two: "Neon One" beside "HL" there,
                                // critic film round 52)
                                // (a tile with no lines under it says them in its foot, on a line
                                // under its name: in the grid and the stacked column the live tile
                                // lost "33 min left · Next 19:55 · SHL Studio" it had with two,
                                // critic film round 56; the next one's name gives way first)
                                left = null,
                                facts = if (!spot.info) onNowShow?.let { p ->
                                    val nx = guide[channel.epgId]?.firstOrNull { it.start >= p.stop }
                                    listOfNotNull(leftOf(p.stop - t), nx?.let { "Next ${hhmm(it.start)}  \u00B7  ${it.title}" }).joinToString("  \u00B7  ")
                                } else null,
                                factsShort = if (!spot.info) onNowShow?.let { p ->
                                    val nx = guide[channel.epgId]?.firstOrNull { it.start >= p.stop }
                                    listOfNotNull(leftOf(p.stop - t), nx?.let { "Next ${hhmm(it.start)}" }).joinToString("  \u00B7  ")
                                } else null,
                                share = if (!spot.info) onNowShow?.let { p -> ((t - p.start).toFloat() / (p.stop - p.start).coerceAtLeast(1L)).coerceIn(0f, 1f) } else null
                            )
                            // (under a picture with room below it: how far it has got and what
                            // comes next, where the screen stood empty, critic film round 23)
                            // (white with the frame only: with the Add tile framed, the first
                            // picture's line stayed white, critic film round 62)
                            if (spot.info) MultiviewInfo(guide[channel.epgId], i == framed && !onAddTile, hidden = picking)
                        }
                    }
                }
            }
            // ("Add a channel" in the room over a lone small picture)
            if (featured && channels.size == 2 && onAdd != null && choices.isNotEmpty() && main in 0..1) {
                val big = spots.getOrNull(main)
                val small = spots.getOrNull(1 - main)
                if (big != null && small != null) {
                    val top = big.y.coerceAtMost(small.y)
                    val room = small.y - top - MV_GAP
                    if (room >= 72f) MultiviewAddTile(
                        focused = onAddTile,
                        hint = "\u25B2",
                        modifier = Modifier.offset(x = small.x.dp, y = top.dp).width(small.w.dp).height(room.dp)
                    )
                }
            }
            // (and in the grid's fourth place beside a third picture)
            if (addInGrid) {
                val second = spots.getOrNull(1)
                val third = spots.getOrNull(2)
                if (second != null && third != null) MultiviewAddTile(
                    focused = onAddTile,
                    hint = "\u25B6",
                    modifier = Modifier.offset(x = second.x.dp, y = third.y.dp).width(second.w.dp).height((second.w * 9f / 16f).dp)
                )
            }
        }
        // The keys, quiet, at the foot, as keycaps as everywhere else (critic film round 23: bare
        // glyphs in running text here only)
        if (!picking) Row(
            Modifier.align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // (one order in every state, OK second: with the Add tile in focus ▶II came before OK
            // and "Move the sound" stood on a tile with no sound, critic film round 45)
            // ("Move" alone where the framed one takes no sound: the Add tile, or a picture that
            // does not play, critic film round 46)
            // (in the grid the keys that reach the other row too: "◄ ► Move" alone hid how to
            // get from the top row to the bottom one, critic film round 60)
            val gridRows = !featured && channels.size >= 3
            val moveKeys = when {
                !gridRows -> "\u25C0 \u25B6"
                onAddTile || framed >= columns -> "\u25C0 \u25B6 \u25B2"
                else -> "\u25C0 \u25B6 \u25BC"
            }
            // ("Move" in every state: the head says where the sound is, and "Move the sound" against
            // "Move" set the centred keys 42 px apart as the frame crossed a dead tile, critic film
            // round 63)
            com.lumera.app.os.OsKeyHint(moveKeys, "Move")
            com.lumera.app.os.OsKeyHint("OK", if (onAddTile) "Add a channel" else "Watch it alone")
            PlayPauseHint(if (featured) "Grid" else "Big picture")
            if (featured && channels.size == 3 && framed == 0 && onAdd != null && choices.isNotEmpty()) com.lumera.app.os.OsKeyHint("\u25B2", "Add a fourth")
            if (onAddTile) Unit
            else if (choices.isNotEmpty() && (if (featured) framed == channels.size - 1 || channels.getOrNull(framed)?.id in dead else framed + columns >= channels.size && !(framed == 1 && channels.size == 3 && onAdd != null))) com.lumera.app.os.OsKeyHint("\u25BC", "Change this channel")
            // (the words Back has everywhere else, critic film round 26: "Leave" only here)
            com.lumera.app.os.OsKeyHint("Back", "Close")
        }
        if (picking) MultiviewStrip(
            choices = choices,
            pick = pick,
            replacing = if (adding) "" else channels.getOrNull(framed)?.name.orEmpty(),
            guide = guide,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
    }
}

/** The room over a lone small picture: "+ Add a channel", a quiet outline until framed. */
@Composable
private fun MultiviewAddTile(focused: Boolean, hint: String, modifier: Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .background(if (focused) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.03f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .osNeonRim(14.dp) { if (focused) 1f else 0f },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Rounded.Add, contentDescription = null,
                tint = Color.White.copy(alpha = if (focused) 0.95f else 0.5f),
                modifier = Modifier.size(30.dp)
            )
            Spacer(Modifier.height(if (focused) 6.dp else 10.dp))
            // (the key and what it does on one line: "Add a channel" with "▲ Add one" under it said
            // it twice, critic film round 66)
            // (as a keycap, as every other hint: a bare glyph only here, critic film round 40)
            if (!focused) com.lumera.app.os.OsKeyHint(hint, "Add a channel", wordColor = Color.White.copy(alpha = 0.6f))
            else Text(
                "Add a channel",
                color = Color.White.copy(alpha = 0.95f),
                fontFamily = com.lumera.app.ui.theme.GlassFamily,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** Where a multiview picture stands, in dp from the pictures' area's top left, and whether its lines go under it. */
internal data class MultiviewSpot(val x: Float, val y: Float, val w: Float, val info: Boolean, val h: Float = w * 9f / 16f)

/** Every picture's height under its lines (the bar and "1 h left · Next …"). */
private const val MV_INFO = 42f
private const val MV_GAP = 14f

/**
 * The pictures' places in an area [full] x [tall] dp: the head over them takes the top 40 dp and
 * the keys the foot's 40. The grid: two side by side, 418 dp wide with their lines, or four in a
 * square 200 dp tall ([addSlot]: three keep the square's places, the fourth left to "Add a
 * channel"). The big picture ([featured]): the framed one large with its lines, the
 * others stacked beside it, top-aligned, the whole centred.
 */
internal fun multiviewSpots(n: Int, featured: Boolean, framed: Int, full: Float, tall: Float, addSlot: Boolean = false): List<MultiviewSpot> {
    if (n <= 0) return emptyList()
    val zoneTop = 40f
    val zone = (tall - 80f).coerceAtLeast(120f)
    fun h(w: Float) = w * 9f / 16f
    if (featured && n >= 2) {
        val k = n - 1
        var small = if (k <= 2) 276f else 222f
        while (small > 120f && k * h(small) + (k - 1) * MV_GAP > zone) small -= 2f
        // (the stacked ones say their lines in their own foot, alone or two: under a lone one and
        // inside each of two, adding a channel moved "33 min left · Next 11:51" into the picture,
        // critic film round 64; lines under the picture are the big one's and the two-up's)
        fun bigFor(s: Float) = (full - MV_GAP - s).let { b -> if (h(b) + MV_INFO > zone) (zone - MV_INFO) * 16f / 9f else b }
        val big = bigFor(small)
        // (two stacked: the big picture and the column as they stand with one, the two tiles
        // sharing the big picture's height, top and foot level with it: at 276 wide and 16:9 the
        // column stood 13 px below the frame (round 53), and narrowed to fit, the big picture
        // jumped as a channel was added and the column's caption was cut, critic film round 54)
        val tileH = if (k == 2) (h(big) - MV_GAP) / 2f else h(small)
        val stack = k * tileH + (k - 1) * MV_GAP
        val block = maxOf(h(big) + MV_INFO, stack)
        val x0 = (full - (big + MV_GAP + small)) / 2f
        val y0 = zoneTop + (zone - block) / 2f
        val main = framed.coerceIn(0, n - 1)
        // (the stack's foot on the big picture's, their lines level: hung from the top, the
        // column under a lone small picture stood black, a quarter of the screen, critic film
        // round 36)
        val pictures = k * tileH + (k - 1) * MV_GAP
        val stackTop = maxOf(y0, y0 + h(big) - pictures)
        var j = 0
        return List(n) { i ->
            if (i == main) MultiviewSpot(x0, y0, big, true)
            else MultiviewSpot(x0 + big + MV_GAP, stackTop + (j++) * (tileH + MV_GAP), small, false, tileH)
        }
    }
    if (n <= 2) {
        val w = minOf(418f, (full - MV_GAP) / 2f)
        val y0 = zoneTop + (zone - (h(w) + MV_INFO)) / 2f
        val x0 = (full - (n * w + (n - 1) * MV_GAP)) / 2f
        return List(n) { i -> MultiviewSpot(x0 + i * (w + MV_GAP), y0, w, true) }
    }
    // (four in a square that leaves the keys' line its room at the foot, 200 dp tall, so the head
    // over them keeps its room)
    // (184 dp: at 200 the square met the head over it and stood 10 px over the keys, critic film
    // round 39; centred in the zone between them)
    val w = minOf(184f * 16f / 9f, (full - MV_GAP) / 2f)
    val rowsTall = 2 * h(w) + MV_GAP
    val y0 = zoneTop + (zone - rowsTall) / 2f
    return List(n) { i ->
        val r = i / 2
        // (three with a place to add a fourth: the third at the left, as in the square of four)
        val inRow = if (r == 0 || addSlot) 2 else n - 2
        val x0 = (full - (inRow * w + (inRow - 1) * MV_GAP)) / 2f
        MultiviewSpot(x0 + (i % 2) * (w + MV_GAP), y0 + r * (h(w) + MV_GAP), w, false)
    }
}

/** The channels to swap in for the framed picture, on a night band over the pictures' foot. */
@Composable
private fun MultiviewStrip(
    choices: List<IptvChannel>,
    pick: Int,
    replacing: String,
    guide: Map<String, List<Programme>>,
    modifier: Modifier = Modifier
) {
    val row = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(pick) { row.animateScrollToItem((pick - 1).coerceAtLeast(0)) }
    val now = remember { System.currentTimeMillis() }
    Column(
        modifier
            .fillMaxWidth()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Transparent, 0.3f to Color(0xE602050D), 1f to Color(0xFA02050D)))
            .padding(top = 28.dp)
    ) {
        Text(
            if (replacing.isEmpty()) "ADD A CHANNEL" else "IN PLACE OF ${replacing.uppercase()}",
            // (grey, as every list's head: cyan names the one thing featured, critic film round 31)
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.4.sp,
            maxLines = 1
        )
        Spacer(Modifier.height(10.dp))
        androidx.compose.foundation.lazy.LazyRow(
            state = row,
            userScrollEnabled = false,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            // (the channels past the edge melt out there, as other rows' do: the last card was cut
            // hard at the picture's edge, critic film round 26)
            modifier = Modifier.osTrailingFade(48.dp) { row.canScrollForward }
        ) {
            items(choices.size) { i ->
                val c = choices[i]
                val on = i == pick
                val shape = RoundedCornerShape(12.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .width(220.dp)
                        .height(75.dp)
                        .clip(shape)
                        .background(if (on) Color(0xFFF4FBFF) else Color.White.copy(alpha = 0.08f))
                        .border(1.dp, if (on) Color.Transparent else Color.White.copy(alpha = 0.12f), shape)
                        .padding(horizontal = 12.dp)
                ) {
                    Box(
                        Modifier.size(width = 40.dp, height = 28.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF0B1426)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (c.logo.isNotBlank()) coil.compose.AsyncImage(model = c.logo, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(3.dp))
                        else Text(osChannelLetters(c.name), color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    Spacer(Modifier.width(10.dp))
                    // (its number, how long is left and a line of how far in, as the channel list
                    // gives them, critic film round 38)
                    val show = guide[c.epgId]?.firstOrNull { it.isOn(now) }
                    Column(Modifier.weight(1f)) {
                        Text("${c.number}  \u00B7  ${c.name}", color = if (on) Color(0xFF0A1530) else Color.White.copy(alpha = 0.92f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val grey = if (on) Color(0xFF55607A) else Color.White.copy(alpha = 0.55f)
                        // (the programme's name on a line of its own, cut at a whole word, the
                        // guide's way: beside the time left "Shibuya After…" lost "Dark", critic
                        // film rounds 45 and 46)
                        if (show != null) OsGuideTitle(show.title, color = { grey }, fontSize = 12.sp, lineHeight = 15.sp, modifier = Modifier.fillMaxWidth())
                        if (show != null) {
                            Spacer(Modifier.height(3.dp))
                            // (the time left at the end of how far in, in a slot of its own: "58 min
                            // l…" kept the name and lost the time, critic film round 39; "58 min
                            // left", as everywhere, round 44)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f).height(2.dp).background(if (on) Color(0x220A1530) else Color.White.copy(alpha = 0.14f), RoundedCornerShape(1.dp))) {
                                    Box(Modifier.fillMaxWidth(show.progress(now)).height(2.dp).background(if (on) com.lumera.app.os.OsOn.ink else com.lumera.app.os.OsOn.lit, RoundedCornerShape(1.dp)))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(leftOf(show.stop - now), color = grey, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        // (centred at the foot, where the multiview's own keys stand: at the strip's left edge the
        // keys moved sides as it opened, critic film round 28)
        Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            com.lumera.app.os.OsKeyHint("OK", if (replacing.isEmpty()) "Add it" else "Swap it in")
            // (Back, as every other panel closes: "▲ Cancel" was the one, critic film round 41; Up still works)
            com.lumera.app.os.OsKeyHint("Back", "Cancel")
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MultiviewTile(
    channel: IptvChannel,
    onNow: String?,
    framed: Boolean,
    /** The strip under the pictures has the focus: the framed one keeps a thin line, no light. */
    quiet: Boolean = false,
    sound: Boolean,
    onDead: () -> Unit,
    onAlive: () -> Unit,
    modifier: Modifier,
    left: String? = null,
    score: String? = null,
    share: Float? = null,
    /** The tile's width over its height: 16:9, a little wider for two stacked beside the big one. */
    ratio: () -> Float = { 16f / 9f },
    /** Under the name in the foot, "33 min left · Next 19:55 · SHL Studio", where no lines stand under the tile. */
    facts: String? = null,
    /** [facts] without the next one's name, where that won't fit. */
    factsShort: String? = null,
    /** The no-picture card at the big picture's size: false in the grid's and the stack's tiles. */
    bigCard: Boolean = true
) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val deadNow by androidx.compose.runtime.rememberUpdatedState(onDead)
    val aliveNow by androidx.compose.runtime.rememberUpdatedState(onAlive)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val cut = remember { com.lumera.app.ui.player.base.NetworkCut(context, scope) }
    // A channel that stopped for another reason (the provider's own error, or its stream ended) is
    // asked for again too, after a wait that grows: it stood dead until the multiview was left
    val again = remember { LiveAgain(firstMs = 4_000L) }
    var stopped by remember { mutableIntStateOf(0) }
    val player = remember {
        val renderers = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(3_000, 10_000, 800, 1_500)
            .setTargetBufferBytes(10 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        ExoPlayer.Builder(context, renderers)
            .setLoadControl(load)
            .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(streamHttp).setUserAgent("NeonTokyoTV")))
            // (the four share the sound out: none takes the focus from another)
            .setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), false)
            .build()
            .apply {
                volume = 0f
                playWhenReady = true
                trackSelectionParameters = trackSelectionParameters.buildUpon().setMaxVideoSize(960, 540).build()
            }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                shown = true
                failed = false
                cut.back()
                again.plays()
                aliveNow()
                android.util.Log.i("NeonLive", "multiview: playing ${channel.name}")
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
                shown = false
                deadNow()
                android.util.Log.i("NeonLive", "multiview: no picture on ${channel.name} (${error.errorCodeName})")
                // (the network was gone for a moment: on again, live)
                val waits = cut.lost(error) {
                    player.seekToDefaultPosition()
                    player.prepare()
                }
                if (!waits) stopped++
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) stopped++
            }
        }
        player.addListener(listener)
        player.setMediaItem(MediaItem.Builder().setUri(channel.url).setMediaId(channel.name).build())
        player.prepare()
        onDispose {
            player.removeListener(listener)
            player.letGo()
        }
    }
    PlayerRests(player, live = true, onRest = cut::back)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(stopped) {
        if (stopped == 0) return@LaunchedEffect
        delay(again.waitMs())
        // (never behind Home, where the pictures rest; back in front they start anew by themselves)
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return@LaunchedEffect
        if (player.playbackState != Player.STATE_IDLE && player.playbackState != Player.STATE_ENDED) return@LaunchedEffect
        // (an ended stream has to be stopped first: prepare does nothing to it)
        player.stop()
        player.seekToDefaultPosition()
        player.prepare()
    }
    // The sound follows the frame, to a channel that plays
    LaunchedEffect(sound) { player.volume = if (sound) 1f else 0f }
    val lit by animateFloatAsState(if (framed) 1f else 0f, tween(180), label = "multiview")
    val bright by animateFloatAsState(if (quiet) 0f else 1f, tween(160), label = "multiviewBright")
    val picture by animateFloatAsState(if (shown) 1f else 0f, tween(380), label = "multiviewPicture")
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .layout { m, c ->
                val high = (c.maxWidth / ratio()).toInt()
                val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(c.maxWidth, high))
                layout(p.width, p.height) { p.place(0, 0) }
            }
            .graphicsLayer { alpha = 0.72f + 0.28f * lit }
            // (one light at a time: beside the strip's white plate it was a second focus, critic
            // film round 67)
            .osNeonRim(14.dp) { lit * bright }
            .clip(shape)
            .background(Color(0xFF050B1E))
            .border(
                if (framed && quiet) 2.dp else 1.dp,
                if (framed && quiet) com.lumera.app.os.OsOn.lit.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.14f), shape
            )
    ) {
        // (no picture: the one card for it, the guide window's, its letters over what is on,
        // critic film round 39)
        // (the channel by its name too, before what is on, cut at the programme's end: with the
        // foot's label gone, "N1" alone named it, where the guide's card says "Neon One", critic
        // film round 54)
        if (failed) OsNoPicture(
            letters = osChannelLetters(channel.name),
            name = if (onNow != null) "${channel.name}  \u00B7  $onNow" else channel.name,
            // (sized to its tile: in the stack and the grid the big card's 18 sp name outweighed
            // the live picture beside it, critic film round 63)
            big = bigCard,
            modifier = Modifier.fillMaxSize().padding(bottom = 26.dp)
        )
        // The channel's name while its picture comes
        else Column(Modifier.fillMaxSize().padding(24.dp).graphicsLayer { alpha = 1f - picture }, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(width = 22.dp, height = 2.dp).background(com.lumera.app.os.OsOn.lit.copy(alpha = 0.9f), RoundedCornerShape(1.dp)))
            Spacer(Modifier.size(8.dp))
            // (what is on, when the guide knows: the foot names the channel already, and "Neon One"
            // stood twice in one tile, critic film round 28)
            Text(
                onNow ?: channel.name,
                color = Color.White.copy(alpha = 0.88f),
                fontFamily = com.lumera.app.ui.theme.GlassFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        AndroidView(
            factory = { ctx -> TextureView(ctx).also { player.setVideoTextureView(it) } },
            onRelease = { player.clearVideoTextureView(it) },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = picture }
        )
        // (the name line's height, so the speaker stands on its middle, as the score pill does:
        // top-set it stood 7 px above it, critic film round 59)
        var nameLineH by remember { mutableStateOf(0) }
        val tileDensity = androidx.compose.ui.platform.LocalDensity.current
        // Its name and what is on, on a night foot; the framed one says the sound is its
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                .padding(start = 14.dp, end = 14.dp, top = 22.dp, bottom = 10.dp),
            // (the speaker on the name's line in every layout: with the facts line under it, it
            // floated between the two, critic film round 58)
            verticalAlignment = Alignment.Top
        ) {
            // (no red dot before the name: every tile is live, and the guide, its menus and
            // Recordings keep the bare red dot for "recording", critic film round 27)
            // (the caption cut at a whole word, never on a dash or two letters, and the score after
            // it with no hole between: "SH…", "SHL: Luleå –…" and a gap before "· 3 – 1", critic
            // film round 40)
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
                val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                // (on the screen's own text style: a bare TextStyle set the caption in Roboto beside
                // the OS face under it, critic film round 41; measured with the same one)
                val style = androidx.compose.material3.LocalTextStyle.current.merge(
                    androidx.compose.ui.text.TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
                )
                // (the score in the small live pill every other score has, its dot when live
                // ("\u25CF" first): plain "· 3 – 1" here alone, critic film round 42)
                val scoreLive = score?.startsWith("\u25CF") == true
                val scoreWords = score?.removePrefix("\u25CF")
                val pillStyle = style.merge(androidx.compose.ui.text.TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold))
                val pillExtraPx = with(androidx.compose.ui.platform.LocalDensity.current) { (8.dp + 16.dp + if (scoreLive) 10.dp else 0.dp).roundToPx() }
                // (with no picture the middle names the programme, so the foot the channel alone)
                val programme = if (picture < 0.5f && onNow != null) null else onNow
                val room = constraints.maxWidth
                // (one caption in every layout, "Channel · Programme" and the score, the time left
                // at the end only where it fits after them: in the grid the time took the room and
                // the programme went, critic film round 44)
                val leftStyle = style.merge(androidx.compose.ui.text.TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal))
                val leftGapPx = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.roundToPx() }
                // (once one tile of the layout needs the letters, every tile has them: "HL" beside
                // "Neon One" and "Tokyo Nights" in one grid read as three kinds of name, critic film
                // round 51)
                // (the full name on every tile again, the programme cut first: with the no-picture
                // tiles saying "Neon One · City Lights Quiz", the live one's "HL" was the odd one,
                // critic film round 55; the letters only where the name and six letters won't fit)
                val channelName = channel.name
                val (words, showLeft) = remember(channelName, programme, scoreWords, scoreLive, left, room) {
                    val scorePx = scoreWords?.let { measurer.measure(it, pillStyle, softWrap = false, maxLines = 1).size.width + pillExtraPx } ?: 0
                    val leftPx = left?.let { measurer.measure(it, leftStyle, softWrap = false, maxLines = 1).size.width + leftGapPx } ?: 0
                    fun fit(spare: Int) = osCaptionFit(channelName, programme) { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width <= room - scorePx - spare - 2 }
                    val withLeft = fit(leftPx)
                    // (the channel's name gives way before the time left or the programme's end: on a
                    // small live picture "Hockey Live · SHL: Luleå – Frölunda" left no room for
                    // "33 min left", which every picture-less tile said, critic film round 46)
                    // (whole, else cut at a whole word: in a side column "Hockey Live · SHL: Luleå…"
                    // still left no room for the time, critic film round 47)
                    // (after the channel's letters, "HL · SHL: Luleå…", so no tile loses its channel,
                    // critic film round 49)
                    // (the letters whenever the full name would cut the programme, and the time left
                    // given up before the programme is cut: the bar at the tile's foot shows it, critic
                    // film round 50: "Hockey Live · SHL: Luleå…" where "HL · SHL: Luleå – Frölunda" fit)
                    val letters = osChannelLetters(channel.name)
                    fun fits(text: String, spare: Int) = measurer.measure(text, style, softWrap = false, maxLines = 1).size.width <= room - scorePx - spare - 2
                    fun lettersWhole(spare: Int) = programme?.let { "$letters  \u00B7  $it" }?.takeIf { fits(it, spare) }
                    fun lettersCut(spare: Int) = programme?.let { p -> osProgrammeFit(p) { fits("$letters  \u00B7  $it", spare) } }?.let { "$letters  \u00B7  $it" }
                    fun nameCut(spare: Int) = programme?.let { p -> osProgrammeFit(p) { fits("$channelName  \u00B7  $it", spare) } }?.let { "$channelName  \u00B7  $it" }
                    val whole = "$channelName  \u00B7  ${programme.orEmpty()}"
                    when {
                        programme == null -> withLeft to (left != null)
                        left != null && fits(whole, leftPx) -> whole to true
                        fits(whole, 0) -> whole to false
                        // (a match never loses its other side: where there is a line under it for
                        // the channel, the match has the first to itself, critic film round 67)
                        facts != null && OsTeams.teamsOf(programme).size == 2 && fits(programme, 0) -> programme to false
                        nameCut(0) != null -> nameCut(0)!! to false
                        lettersWhole(0) != null -> lettersWhole(0)!! to false
                        lettersCut(0) != null -> lettersCut(0)!! to false
                        else -> channelName to (left != null)
                    }
                }
                Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().onSizeChanged { nameLineH = it.height }, verticalAlignment = Alignment.CenterVertically) {
                    // (none on a tile with no picture: its card names the channel in the middle, and
                    // "N1" stood twice in one tile, critic film round 53; the mute mark stays)
                    // (kept in its place unseen, so the facts line under it stands at the live
                    // tile's height, critic film round 57)
                    Text(
                        words,
                        color = Color.White.copy(alpha = if (failed) 0f else 0.9f),
                        style = style,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (scoreWords != null) {
                        Spacer(Modifier.width(8.dp))
                        Row(
                            Modifier
                                // (navy, as the banner's and the guide's: light glass on the
                                // picture hid the 5 dp dot, critic film round 43)
                                .background(Color(0xE60A1426), RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (scoreLive) {
                                Box(Modifier.size(5.dp).background(OsRecRed, androidx.compose.foundation.shape.CircleShape))
                                Spacer(Modifier.width(5.dp))
                            }
                            Text(scoreWords, color = Color.White.copy(alpha = 0.92f), style = pillStyle, maxLines = 1, softWrap = false)
                        }
                    }
                    // (a small picture with no lines under it says how long is left at its
                    // caption's end: with three, the small ones lost the line they had with two,
                    // critic film round 38)
                    if (showLeft && left != null) {
                        Spacer(Modifier.width(10.dp))
                        Spacer(Modifier.weight(1f))
                        Text(left, color = Color.White.copy(alpha = 0.62f), style = leftStyle, maxLines = 1, softWrap = false)
                    }
                }
                // (on a tile with no picture too: Neon One lost "59 min left · Next 21:22" in the
                // grid and the column, where the two-up said it under the tile, critic film round 57)
                if (facts != null && facts.isNotBlank()) {
                    val alone = !failed && programme != null && words == programme
                    var short by remember(facts, alone) { mutableStateOf(false) }
                    Text(
                        if (alone) "${channel.name}  \u00B7  ${facts.substringBefore("  \u00B7  ")}"
                        else if (short && factsShort != null) factsShort else facts,
                        color = Color.White.copy(alpha = 0.62f),
                        style = leftStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { if (!short && it.hasVisualOverflow) short = true },
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                }
            }
            // (the speaker in a slot of its own: it touched the score's last digit, critic film round 40)
            if (sound || (framed && failed)) Spacer(Modifier.width(10.dp))
            val lineH = with(tileDensity) { nameLineH.toDp() }.coerceAtLeast(16.dp)
            if (sound) Box(Modifier.height(lineH), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Sound",
                    tint = com.lumera.app.os.OsOn.lit,
                    modifier = Modifier.size(16.dp)
                )
            // (at the end of the line under it: its own name is unseen here, and the mark hung beside
            // nothing, critic film round 72)
            } else if (framed && failed) Box(Modifier.align(Alignment.Bottom).height(lineH), contentAlignment = Alignment.Center) {
                Icon(
                    // (framed with nothing to hear: the speaker struck through, the sound left where it plays)
                    Icons.AutoMirrored.Rounded.VolumeOff,
                    contentDescription = "No sound",
                    tint = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        // (a picture with no lines under it: how far what is on has got, along its foot, as the
        // two-picture layout's bar under it says, critic film round 46)
        // (inside the frame on the framed one: under the white frame it went, critic film round 47)
        if (share != null) Box(
            Modifier
                .align(Alignment.BottomStart)
                // (on the tile's inner edge in both: framed, it stood 16 px in from the sides
                // while the others ran to the rim, critic film round 55)
                // (framed: clear of the white frame on every side, as the words over it stand, and
                // cyan like the rest: a white line on the frame read as a thicker corner, critic
                // film round 65)
                .padding(start = if (framed) 14.dp else 0.dp, end = if (framed) 14.dp else 0.dp, bottom = if (framed) 7.dp else 0.dp)
                .fillMaxWidth()
                .height(2.dp)
                .background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(1.dp))
        ) {
            // (cyan as every other live progress line, white on the framed one alone: white and
            // grey here stood apart from the guide's, the strip's and On TV now's, critic film
            // round 61)
            Box(Modifier.fillMaxWidth(share).height(2.dp).background(com.lumera.app.os.OsOn.lit.copy(alpha = 0.9f)))
        }
    }
}


/** Under a tile of two: a thin bar of how far what is on has got, then "1 h 3 min left · Next 17:15 …". */
@Composable
private fun MultiviewInfo(programmes: List<Programme>?, framed: Boolean, hidden: Boolean = false) {
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
        while (true) { kotlinx.coroutines.delay(30_000L); value = System.currentTimeMillis() }
    }
    val nn = remember(programmes, now / 60_000L) { programmes?.nowNext(now) }
    val on = nn?.now ?: return
    // (gone while the strip of channels is up: its head "IN PLACE OF …" printed over these lines,
    // critic film round 25)
    val shown by animateFloatAsState(if (hidden) 0f else 1f, tween(if (hidden) 160 else 320), label = "multiviewInfo")
    androidx.compose.foundation.layout.Column(Modifier.graphicsLayer { alpha = shown }) {
    Spacer(Modifier.size(12.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .height(2.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(Color.White.copy(alpha = 0.2f))
    ) {
        val share = if (on.stop > on.start) ((now - on.start).toFloat() / (on.stop - on.start)).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth(share).height(2.dp).background(if (framed) Color.White.copy(alpha = 0.92f) else com.lumera.app.os.OsOn.lit.copy(alpha = 0.9f)))
    }
    Spacer(Modifier.size(8.dp))
    Text(
        listOfNotNull(leftOf(on.stop - now), nn.next?.let { "Next ${hhmm(it.start)}  \u00B7  ${it.title}" }).joinToString("  \u00B7  "),
        color = Color.White.copy(alpha = if (framed) 0.82f else 0.6f),
        fontSize = 15.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
    }
}

/** The programme alone, as [osCaptionFit] cuts it: whole, else cut at a whole word ("SHL: Luleå…"), else null. */
internal fun osProgrammeFit(programme: String, fits: (String) -> Boolean): String? {
    if (fits(programme)) return programme
    val words = programme.split(' ').filter { it.isNotBlank() }
    for (k in words.size - 1 downTo 1) {
        val part = words.take(k).joinToString(" ").trimEnd(' ', '\u2013', '\u2014', '-', ':', ',', ';', '\u00B7')
        if (part.count { it.isLetterOrDigit() } < 6) continue
        if (fits("$part\u2026")) return "$part\u2026"
    }
    return null
}

/**
 * A multiview caption that fits ([fits]): "Hockey Live · SHL: Luleå – Frölunda" whole, else the
 * programme cut at a whole word with the dots ("SHL: Luleå…", never on its dash or colon, never
 * under six letters), else the channel alone.
 */
internal fun osCaptionFit(channel: String, programme: String?, fits: (String) -> Boolean): String {
    if (programme.isNullOrBlank()) return channel
    val whole = "$channel  \u00B7  $programme"
    if (fits(whole)) return whole
    val words = programme.split(' ').filter { it.isNotBlank() }
    for (k in words.size - 1 downTo 1) {
        val part = words.take(k).joinToString(" ").trimEnd(' ', '\u2013', '\u2014', '-', ':', ',', ';', '\u00B7')
        if (part.count { it.isLetterOrDigit() } < 6) continue
        val cut = "$channel  \u00B7  $part\u2026"
        if (fits(cut)) return cut
    }
    return channel
}
