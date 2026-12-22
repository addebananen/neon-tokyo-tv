package com.lumera.app.youtube.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.youtube.YtParty
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/**
 * Neon Tokyo OS: the party's own sheet. The code to join stays at the left, as it was; at the
 * right the host runs the night: who may skip, whether guests take turns, a pause on new songs,
 * and the guests themselves (OK twice takes one out, with their songs still to come).
 */
@Composable
internal fun OsPartySheet(visible: Boolean, onClose: () -> Unit) {
    val party by YtParty.info.collectAsState()
    val context = LocalContext.current
    AnimatedVisibility(visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(160))) {
        val done = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { delay(80); done.requestFocus() } }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)), contentAlignment = Alignment.Center) {
            val pop = remember { Animatable(0.94f) }
            LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 380f)) }
            Row(
                Modifier
                    .width(824.dp)
                    .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0xF2141416))
                    .border(1.dp, Yt.Glow.copy(alpha = 0.18f), RoundedCornerShape(28.dp))
                    .padding(28.dp)
            ) {
                Column(Modifier.width(340.dp)) {
                    Text("Listen together", style = YtType.headline(26.sp))
                    Text(
                        if (party?.scanOnly == true) "Phones that scan the QR add songs, Spotify links too."
                        else "Anyone with the code adds songs from their phone, Spotify links too.",
                        style = Yt.body(14.sp, Yt.Muted), modifier = Modifier.padding(top = 6.dp, bottom = 18.dp)
                    )
                    party?.let { CodeCard(it) } ?: Box(Modifier.fillMaxWidth().height(176.dp), contentAlignment = Alignment.Center) { NeonSpinner(size = 40.dp) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 18.dp)) {
                        Box(Modifier.focusRequester(done)) { TextChip("Done", lit = true, onClick = onClose) }
                        if (party != null) {
                            TextChip("New code") { YtParty.newCode(context) }
                            TextChip("End party") { YtParty.stop(); onClose() }
                        }
                    }
                }
                Spacer(Modifier.width(32.dp))
                Column(Modifier.weight(1f)) {
                    val p = party
                    Eyebrow("TONIGHT\u2019S RULES")
                    val skip = p?.skip ?: YtParty.SkipRule.Vote
                    PickRow(PickItem(0, "Skipping", when (skip) {
                        YtParty.SkipRule.Vote -> "By vote"
                        YtParty.SkipRule.Anyone -> "Anyone"
                        YtParty.SkipRule.TvOnly -> "Only this TV"
                    }), on = false, more = false, modifier = Modifier) {
                        YtParty.setSkipRule(when (skip) {
                            YtParty.SkipRule.Vote -> YtParty.SkipRule.Anyone
                            YtParty.SkipRule.Anyone -> YtParty.SkipRule.TvOnly
                            YtParty.SkipRule.TvOnly -> YtParty.SkipRule.Vote
                        })
                    }
                    PickRow(PickItem(1, "Guests\u2019 songs", if (p?.turns != false) "Take turns" else "As they come"), on = false, more = false, modifier = Modifier) {
                        YtParty.setTurns(p?.turns == false)
                    }
                    PickRow(PickItem(2, "Adding songs", if (p?.paused == true) "Paused" else "Open"), on = false, more = false, modifier = Modifier) {
                        YtParty.setPaused(p?.paused != true)
                    }
                    // Who gets in: the typed code (it knocks, the TV lets it in) or the QR alone
                    var joinFocused by remember { mutableStateOf(false) }
                    PickRow(PickItem(3, "Joining", if (p?.scanOnly == true) "QR only" else "Code or QR"), on = false, more = false,
                        modifier = Modifier.onFocusChanged { joinFocused = it.isFocused }) {
                        YtParty.setScanOnly(p?.scanOnly != true)
                    }
                    // What the three rows mean tonight, in one line under them
                    val people = p?.people.orEmpty()
                    val need = if (people.size <= 1) 1 else maxOf(2, (people.size + 1) / 2)
                    Text(
                        when {
                            joinFocused && p?.scanOnly == true -> "Only a phone that scans the QR gets in; the code alone won\u2019t."
                            joinFocused -> "A typed code asks the TV, which lets the phone in."
                            p?.paused == true -> "Guests can\u2019t add songs until you open it again."
                            skip == YtParty.SkipRule.Vote -> if (need <= 1) "One guest skips at once; with more here, half of them have to ask." else "$need guests have to ask before a song is skipped."
                            skip == YtParty.SkipRule.Anyone -> "Any guest skips the song at once."
                            else -> "Phones can\u2019t skip; the remote still can."
                        },
                        style = Yt.body(13.sp, Yt.Muted), maxLines = 2,
                        modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 14.dp)
                    )
                    Eyebrow(if (people.isEmpty()) "GUESTS" else "GUESTS \u00B7 ${people.size}")
                    if (people.isEmpty()) {
                        Text("Nobody has joined yet. Scan the code with a phone camera.", style = Yt.body(14.sp, Yt.Muted), modifier = Modifier.padding(start = 16.dp, top = 6.dp))
                    } else {
                        LazyColumn(Modifier.heightIn(max = 120.dp)) {
                            items(people, key = { it.id }) { person -> GuestRow(person) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Eyebrow(text: String) {
    Text(text, style = YtType.eyebrow(11.sp, Yt.Muted), modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
}

/** A guest: their songs still to come at the right. OK once asks, OK again takes them out. */
@Composable
private fun GuestRow(person: YtParty.Person) {
    var armed by remember(person.id) { mutableStateOf(false) }
    val note = when {
        armed -> "OK again removes them"
        person.songs == 1 -> "1 song to come"
        person.songs > 1 -> "${person.songs} songs to come"
        else -> "No songs queued"
    }
    PickRow(
        PickItem(person.id.hashCode(), person.name, note), on = armed, more = false,
        modifier = Modifier.onFocusChanged { if (!it.isFocused) armed = false }
    ) {
        if (armed) YtParty.removeGuest(person.id) else armed = true
    }
}

/** The code, the address and the QR, with how the room is doing. */
@Composable
private fun CodeCard(info: YtParty.Info) {
    val qr = remember(info.url) { com.lumera.app.ui.profiles.qrCode(info.url, 300) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Green while the TV reaches the internet relay, amber while it reconnects
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (info.online) Color(0xFF3DFFA8) else Yt.Sun))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when { !info.online -> "PARTY \u00B7 CONNECTING"; info.scanOnly -> "PARTY \u00B7 QR ONLY"; else -> "PARTY \u00B7 OPEN" },
                        style = YtType.eyebrow(11.sp, Yt.Sun)
                    )
                }
                Spacer(Modifier.height(6.dp))
                // (QR only: the code still names the room, dimmed: typing it isn't enough tonight)
                Text(info.pretty, style = YtType.display(40.sp, if (info.scanOnly) Yt.Muted else Yt.Text), maxLines = 1)
                Text(info.shortUrl, style = Yt.body(13.sp, Yt.Text, FontWeight.Medium), maxLines = 1)
            }
            if (qr != null) Image(qr.asImageBitmap(), null, Modifier.size(104.dp).clip(RoundedCornerShape(10.dp)))
        }
        AnimatedContent(info.lastEvent, transitionSpec = { (fadeIn(tween(200)) + slideInVertically { it / 2 }) togetherWith fadeOut(tween(150)) }, label = "partyEvent") { e ->
            Text(
                if (e != null) "\u266A $e" else "Works on any network, 4G too.",
                style = Yt.body(13.sp, if (e != null) Yt.Sun else Yt.Muted, FontWeight.Medium),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

private class Bubble(val id: Long, val reaction: YtParty.Reaction, val x: Float, val wobble: Float)

/**
 * Neon Tokyo OS: guests' reactions float up the right edge, each with its sender's name, over
 * whatever is on screen; a vote to skip shows under them while it lasts.
 */
@Composable
internal fun PartyReactions(modifier: Modifier = Modifier) {
    val party by YtParty.info.collectAsState()
    val bubbles = remember { mutableStateListOf<Bubble>() }
    LaunchedEffect(Unit) {
        var next = 0L
        YtParty.reactions.collect { r ->
            val n = next++
            bubbles.add(Bubble(n, r, x = ((n * 37) % 5 - 2) * 18f, wobble = 0.8f + (n % 3) * 0.35f))
            if (bubbles.size > 16) bubbles.removeAt(0)
        }
    }
    Column(modifier.width(260.dp), horizontalAlignment = Alignment.End) {
        Box(Modifier.width(200.dp).height(340.dp)) {
            bubbles.forEach { b -> key(b.id) { Floating(b, Modifier.align(Alignment.BottomCenter)) { bubbles.remove(b) } } }
        }
        AnimatedVisibility(party?.vote != null, enter = fadeIn(tween(200)) + slideInVertically { it / 2 }, exit = fadeOut(tween(220))) {
            var last by remember { mutableStateOf(party?.vote) }
            party?.vote?.let { last = it }
            last?.let { VotePill(it) }
        }
    }
}

@Composable
private fun Floating(b: Bubble, modifier: Modifier, onDone: () -> Unit) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(3200, easing = LinearEasing)); onDone() }
    val rise = with(LocalDensity.current) { 300.dp.toPx() }
    val sway = with(LocalDensity.current) { 12.dp.toPx() }
    val shift = with(LocalDensity.current) { b.x.dp.toPx() }
    Column(
        modifier.graphicsLayer {
            val p = t.value
            // Up fast then slower, a sway as it goes, a pop at the start and a fade at the top
            val up = FastOutSlowInEasing.transform(p)
            translationY = -rise * up
            translationX = shift + sin(p * 2f * PI.toFloat() * b.wobble) * sway
            val pop = if (p < 0.12f) 0.5f + 0.65f * (p / 0.12f) else if (p < 0.22f) 1.15f - 0.15f * ((p - 0.12f) / 0.1f) else 1f
            scaleX = pop; scaleY = pop
            alpha = if (p < 0.06f) p / 0.06f else if (p > 0.7f) ((1f - p) / 0.3f).coerceIn(0f, 1f) else 1f
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(b.reaction.emoji, style = TextStyle(fontSize = 42.sp))
        Text(
            b.reaction.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = Yt.body(12.sp, Color.White, FontWeight.SemiBold).copy(shadow = Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 8f))
        )
    }
}

/** "Sara and Erik want to skip" with a dot for each vote it takes. */
@Composable
private fun VotePill(v: YtParty.Vote) {
    val who = when (v.names.size) {
        1 -> "${v.names[0]} wants to skip"
        2 -> "${v.names[0]} and ${v.names[1]} want to skip"
        else -> "${v.names[0]} and ${v.names.size - 1} more want to skip"
    }
    Row(
        Modifier
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xF0141416))
            .border(1.dp, Yt.Glow.copy(alpha = 0.3f), RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(who, style = Yt.body(13.sp, Yt.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(10.dp))
        repeat(v.need) { i ->
            Box(Modifier.padding(start = if (i > 0) 4.dp else 0.dp).size(8.dp).clip(CircleShape).background(if (i < v.names.size) Yt.Glow else Color.White.copy(alpha = 0.25f)))
        }
    }
}
