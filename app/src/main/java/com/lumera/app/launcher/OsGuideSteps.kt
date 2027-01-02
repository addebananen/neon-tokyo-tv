package com.lumera.app.launcher

import android.util.Log
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.album.AlbumActivity
import com.lumera.app.album.AlbumStore
import com.lumera.app.assist.Assist
import com.lumera.app.assist.AssistPrefs
import com.lumera.app.assist.AssistVoice
import com.lumera.app.assist.VoiceFace
import com.lumera.app.assist.VoiceInPerson
import com.lumera.app.assist.VoiceLink
import com.lumera.app.assist.lightOf
import com.lumera.app.dream.NeonDreamStyle
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsRest
import com.lumera.app.os.OsSounds
import com.lumera.app.os.noWidow
import com.lumera.app.os.osTv
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

private val GuideInk = Color(0xFF0A1222)
private val GuideLight = Color(0xFFBFD6FF)
private fun guideWords(size: Float, alpha: Float = 1f, weight: FontWeight = FontWeight.Medium) =
    TextStyle(fontFamily = OutfitFamily, fontWeight = weight, fontSize = size.sp, lineHeight = (size * 1.4f).sp, color = Color.White.copy(alpha = guideAlpha(alpha)))

private fun guideAlpha(alpha: Float): Float = if (OsAccess.contrast && alpha < 1f) (alpha + 0.2f).coerceAtMost(1f) else alpha

/** What a step of the guide tells the sheet round it: what OK does just now, and what Back does first. */
internal class GuideHands {
    /** OK's hint while it is not the step's usual one, by step. */
    var ok by mutableStateOf<String?>(null)
    /** Back belongs to the step itself while this is set: a question of its own is open. */
    var back: (() -> Unit)? = null
    /** A page of Home's own stands over the step: the step's words leave for it. */
    var covered by mutableStateOf(false)
    /** What Right does in the practice, while that isn't passing a press by. */
    var right by mutableStateOf<String?>(null)
    /** The step that spoke last: one on its way out must not take the next one's word with it. */
    var who: Any? = null
}

/** OK says [what] for as long as this is on the screen; null: the step's usual words. */
@Composable
internal fun GuideHands.Says(what: String?) {
    val me = remember { Any() }
    LaunchedEffect(what) { who = me; ok = what }
    DisposableEffect(Unit) { onDispose { if (who === me) ok = null } }
}

/** A new profile's first page: what the next two minutes do, seen on the TV at once. */
@Composable
internal fun PersonHello(profile: HomeProfile, onBegin: () -> Unit, onSkip: () -> Unit) {
    val begin = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    WelcomeFocus(begin, "person") { has }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Spacer(Modifier.weight(1f))
            BasicText("A Home\nof your own", style = WelcomeTitle.copy(fontSize = 54.sp, lineHeight = 60.sp))
            Spacer(Modifier.height(14.dp))
            BasicText(
                "Let\u2019s set up your Home together. You see everything on the TV before you choose, and can change it later.".noWidow(),
                style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide)
            )
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WelcomeButton("Begin", Modifier.focusRequester(begin), primary = true, first = true, onFocus = { has = it }, onClick = onBegin)
                WelcomeButton("Skip the set-up", onClick = onSkip)
            }
            Spacer(Modifier.height(WelcomeFoot))
        }
        AtTheTv(1.08f, Color(0xFFD9A8FF), Unit) { GuideTrailer(profile) }
    }
}

// ---- how Home moves ----

@Composable
internal fun MotionStep(profiles: HomeProfiles, profile: HomeProfile, hands: GuideHands, onNext: () -> Unit) {
    val still = OsAccess.still
    val context = LocalContext.current
    val worn = remember { HomeMotion.load(context); GuideMotion.worn(profile) }
    val first = remember { FocusRequester() }
    var at by remember { mutableStateOf<GuideMotion?>(null) }
    WelcomeFocus(first, "motion") { at != null }
    // (Reduce motion turned off right here: the four ways come in its place, and the focus with them)
    val before = remember { booleanArrayOf(still) }
    LaunchedEffect(still) { if (before[0] && !still) { delay(60); runCatching { first.requestFocus() } }; before[0] = still }
    hands.Says(if (still) "Choose" else null)
    val shown = at ?: worn
    val t = rememberGuideClock(shown, 1f)
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText("How should Home move?", style = WelcomeTitle)
            Spacer(Modifier.height(8.dp))
            BasicText(if (still) "Reduce motion is on, so Home stands still. It is kind to the eyes, and you can keep it that way." else "Watch the small TV. Your apps will move like this.", style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide))
            Spacer(Modifier.height(16.dp))
            // What moves, each line lit as it happens on the TV
            Column(Modifier.width(WelcomeWide), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MoveLine(Glyph.Tiles, "The app you land on", if (still) "Lights up, and stays put" else shown.tile, moves = true) { MiniFocus.at(t.floatValue).since in 0.05f..0.75f }
                MoveLine(Glyph.Picture, "The picture behind", if (still) "Stands still" else shown.picture, moves = !still && shown.lean != HomeMotion.Lean.Off) { MiniFocus.at(t.floatValue).since in 0.15f..0.95f }
                MoveLine(Glyph.Star, "The app\u2019s own icon", if (still) "Stands still" else shown.icon, moves = !still && shown.icons != HomeMotion.Icons.Off) { MiniFocus.at(t.floatValue).since in 0.3f..1.35f }
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.height(56.dp)) {
                BasicText(if (still) "Still" else shown.title, style = guideWords(20f))
                Spacer(Modifier.height(2.dp))
                BasicText(if (still) "Also in Settings \u203a Accessibility." else shown.says, style = guideWords(13f, 0.74f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (still) {
                    WelcomeButton("Keep it still", Modifier.focusRequester(first), primary = true, first = true, onFocus = { if (it) at = worn }, onClick = onNext)
                    WelcomeButton("Turn it off and choose") { OsAccess.set(context, reduceMotion = false) }
                } else GuideMotion.entries.forEach { m ->
                    WelcomeButton(
                        m.title, if (m == worn) Modifier.focusRequester(first) else Modifier, primary = true, first = m == worn, tight = true, chosen = m == worn,
                        onFocus = { if (it) at = m }
                    ) { m.put(context.applicationContext, profiles, profile); onNext() }
                }
            }
            Spacer(Modifier.height(WelcomeFoot))
        }
        Box {
            AtTheTv(1.08f, GuideLight, shown, aside = true) { MiniHome(profile, if (still) GuideMotion.Still else shown, { MiniFocus.at(t.floatValue) }) }
            GuideRemote(
                { MiniFocus.at(t.floatValue).let { f -> if (f.since > 1.5f || f.since < 0.35f) (if (f.since > 1.5f) MiniFocus.at(t.floatValue + 0.45f) else f).let { n -> if (n.way > 0) RemoteKey.Right else RemoteKey.Left } else null } },
                { MiniFocus.at(t.floatValue).since.let { s -> if (s < 0.3f) 1f - s / 0.3f else 0f } },
                RemoteAt
            )
        }
    }
}

/** Where the remote stands: at the right of the TV, over its foot. */
private val RemoteAt = Modifier.offset(x = 298.dp, y = 166.dp).graphicsLayer { rotationZ = 7f }

/** One of the things that move: its sign and words come alight for as long as it does. */
@Composable
private fun MoveLine(glyph: Glyph, name: String, what: String, moves: Boolean, on: () -> Boolean) {
    val now by remember(moves) { derivedStateOf { moves && on() } }
    val lit = animateFloatAsState(if (now) 1f else 0f, tween(if (now) 90 else 420), label = "MoveLine")
    val shape = RoundedCornerShape(16.dp)
    Row(
        // (no plate at rest: framed they looked like three buttons, whole-OS critic round 70; the light passes as it moves)
        Modifier.fillMaxWidth().height(44.dp).clip(shape).drawBehind { drawRect(Color(0xFF2B6CB0), alpha = 0.5f * lit.value) }.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NeonGlyph(glyph, { Color.White.copy(alpha = 0.55f + 0.45f * lit.value) }, Modifier.size(20.dp), plain = true)
        Spacer(Modifier.width(13.dp))
        BasicText(name, style = guideWords(14f, 0.72f), maxLines = 1, modifier = Modifier.width(150.dp))
        Crossfade(what, animationSpec = tween(200), label = "MoveWhat") { BasicText(it, style = guideWords(14f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

// ---- what plays when it rests ----

@Composable
internal fun RestStep(profile: HomeProfile, onNext: () -> Unit) {
    val context = LocalContext.current
    val worn = remember { NeonDreamStyle.get(context) }
    val minutes = remember { OsRest.load(context); OsRest.saverMinutes(context) }
    val offers = remember { OsGuide.rests.filter { it.first != NeonDreamStyle.ALBUM || com.lumera.app.os.NeonOs.box } }
    val first = remember { FocusRequester() }
    var at by remember { mutableStateOf<String?>(null) }
    WelcomeFocus(first, "rest") { at != null }
    val start = offers.firstOrNull { it.first == worn }?.first ?: offers.first().first
    val shown = at ?: start
    val t = rememberGuideClock(shown, 4f, round = 9f)
    // The evening in nine seconds: Home, the remote put down, the picture, a press, Home. It begins at
    // the picture itself, so what the focus is on is what one sees
    val told: () -> Float = { (t.floatValue + 1.5f) % 9f }
    val stage by remember { derivedStateOf { told().let { if (it < 1.5f) 0 else if (it < 7.6f) 1 else 2 } } }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText("When you take a break", style = WelcomeTitle)
            Spacer(Modifier.height(8.dp))
            BasicText("Leave the remote alone for a while, and the TV shows this.", style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide))
            Spacer(Modifier.height(18.dp))
            offers.chunked(2).forEachIndexed { r, pair ->
                if (r > 0) Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    pair.forEach { (key, name, _) ->
                        GuideCard(
                            name, inUse = key == worn, modifier = if (key == start) Modifier.focusRequester(first) else Modifier, waiting = key == start && at == null,
                            onFocus = { at = key },
                            onPick = {
                                NeonDreamStyle.set(context.applicationContext, key)
                                Log.i("OsGuide", "rests: $key")
                                // (an album with nothing in it: the page that takes photos from a phone, and back here)
                                if (key == NeonDreamStyle.ALBUM && !AlbumStore.any(context)) AlbumActivity.open(context, "photos", add = true)
                                onNext()
                            }
                        ) { if (key == NeonDreamStyle.ALBUM) GuidePrints(profile, large = false) else RestPictureOf(key, profile) }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            BasicText(offers.first { it.first == shown }.third, style = guideWords(13f, 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(WelcomeFoot))
        }
        // (as wide as the TV, whatever is written under it: the TV stood 56 px to the left of the other steps', critic t17)
        Column(Modifier.width(350.dp)) {
            Box {
                AtTheTv(1.08f, if (stage == 1) Color(0xFF8C7BFF) else GuideLight, shown, dark = if (stage == 1) 0.62f else 0f, aside = true) {
                    MiniHome(profile, GuideMotion.Calm, { MiniFocus.Rest })
                    val k by animateFloatAsState(if (stage == 1) 1f else 0f, tween(if (OsAccess.still) 100 else if (stage == 1) 900 else 300), label = "RestIn")
                    if (k > 0f) Box(Modifier.fillMaxSize().graphicsLayer {
                        alpha = k
                        val s = 1.02f + 0.008f * told()
                        scaleX = s; scaleY = s
                    }) { if (shown == NeonDreamStyle.ALBUM) GuidePrints(profile, large = true) else RestPictureOf(shown, profile) }
                }
                GuideRemote({ if (stage == 2 || told() > 7.2f) RemoteKey.Ok else null }, { (told() - 7.4f).let { if (it in 0f..0.5f) 1f - it / 0.5f else 0f } }, RemoteAt)
            }
            Spacer(Modifier.height(6.dp))
            // and the same told in words, the part that is on lit
            Row(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(392.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("Put the remote down", if (minutes <= 0) "The TV shows this" else "After ${OsRest.name(minutes)}, this", "Any button wakes it").forEachIndexed { i, w ->
                    if (i > 0) BasicText("\u203a", style = guideWords(13f, 0.4f))
                    val lit by animateFloatAsState(if (i == stage) 1f else 0.5f, tween(200), label = "RestTold")
                    BasicText(w, style = guideWords(13f), modifier = Modifier.graphicsLayer { alpha = lit }, maxLines = 1)
                }
            }
        }
    }
}

/** The album as it rests: one's own once there are any, and a few of the box's pictures as prints on a table until then. */
@Composable
private fun GuidePrints(profile: HomeProfile, large: Boolean) {
    val context = LocalContext.current
    val any = remember { AlbumStore.any(context) }
    if (any) { if (large) com.lumera.app.album.AlbumDreamViews() else RestPictureOf(NeonDreamStyle.ALBUM, profile); return }
    // (the box's own wallpapers, read small and off the main thread)
    val pictures by androidx.compose.runtime.produceState(guidePrintsKept ?: List<androidx.compose.ui.graphics.ImageBitmap?>(GuidePrintPlaces.size) { null }) {
        if (guidePrintsKept == null) guidePrintsKept = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            GuidePrintPlaces.map { p -> runCatching { android.graphics.BitmapFactory.decodeResource(context.resources, p.picture, android.graphics.BitmapFactory.Options().apply { inSampleSize = 6; inScaled = false }).asImageBitmap() }.getOrNull() }
        }
        guidePrintsKept?.let { value = it }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color(0xFF4A3426), Color(0xFF1C120D))))) {
        val w = maxWidth
        val h = maxHeight
        GuidePrintPlaces.forEachIndexed { i, p ->
            val wide = w * p.wide
            Box(
                Modifier.offset(x = w * p.x - wide / 2, y = h * p.y - wide * 0.36f).graphicsLayer { rotationZ = p.turn; shadowElevation = 6.dp.toPx() }
                    .size(wide, wide * 0.72f).background(Color(0xFFF6F2EA)).padding(wide * 0.035f)
            ) { pictures[i]?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) } ?: Box(Modifier.fillMaxSize().background(Color(0xFF2A4A5E))) }
        }
    }
}

@Volatile private var guidePrintsKept: List<androidx.compose.ui.graphics.ImageBitmap?>? = null

private class GuidePrint(val picture: Int, val x: Float, val y: Float, val wide: Float, val turn: Float)
private val GuidePrintPlaces = listOf(
    GuidePrint(com.lumera.app.R.drawable.home_style_nature, 0.17f, 0.3f, 0.36f, -9f), GuidePrint(com.lumera.app.R.drawable.home_style_icelake, 0.84f, 0.26f, 0.36f, 7f), GuidePrint(com.lumera.app.R.drawable.home_style_dusk, 0.2f, 0.82f, 0.36f, 6f),
    GuidePrint(com.lumera.app.R.drawable.home_style_aurora, 0.82f, 0.8f, 0.36f, -6f), GuidePrint(com.lumera.app.R.drawable.home_style_sakuratree, 0.5f, 0.52f, 0.42f, 2f)
)

// ---- which apps ----

/**
 * The apps that stand on Home: every app there is, the ones on Home lit and ticked; OK puts one there or
 * takes it away, and the small TV's own row makes room for it at once. Kept for this person alone.
 */
@Composable
internal fun AppsStep(profile: HomeProfile, hands: GuideHands, onNext: () -> Unit) {
    val context = LocalContext.current
    val start = remember { homeSlots(HomeRowKept.keys(context), emptyList()) }
    var mine by remember { mutableStateOf(start.map { it.key }) }
    // (the ones on Home first, as they stand there; the rest of them as they are read, never moving what is there)
    val all by androidx.compose.runtime.produceState(start) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val hidden = HomeOrder(context).hidden()
            val apps = HomeApps.load(context)
            val there = homeSlots(start.map { it.key }, apps)
            val known = there.flatMap { listOf(it.key) + it.known?.packages.orEmpty() }.toSet()
            there + apps.filter { it.packageName !in hidden && it.packageName !in known }.map { HomeSlot(it.packageName, it.known, it.label) }
        }
    }
    val slots = remember(all, mine) { mine.mapNotNull { k -> all.firstOrNull { it.key == k } } }
    val first = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    var at by remember { mutableStateOf<HomeSlot?>(null) }
    // (said once, in place of what the app is: a press that could do nothing)
    var no by remember { mutableStateOf<String?>(null) }
    WelcomeFocus(first, "apps") { has }
    hands.Says(if (has && at == null) "Continue" else if (at?.key in mine) "Take away" else if (at != null) "Put on Home" else null)
    fun turn(s: HomeSlot) {
        val next = if (s.key in mine) mine - s.key else mine + s.key
        no = when { next.isEmpty() -> "One app stays. Put another there first."; next.size > HomeRowKept.MOST -> "Six fit side by side. Take one away first."; else -> null }
        if (no != null) { OsSounds.play(OsSounds.Kind.Edge); return }
        mine = next
        HomeRowKept.put(context, next)
        Log.i("OsGuide", "apps: ${next.size}, ${if (s.key in next) "with" else "without"} ${s.name}")
    }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText("Which apps do you use?", style = WelcomeTitle)
            Spacer(Modifier.height(8.dp))
            BasicText("These go on your Home. The rest are under All apps.", style = WelcomeWords, maxLines = 1, modifier = Modifier.widthIn(max = WelcomeWide))
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                Modifier.width(WelcomeWide + 8.dp).height(212.dp).offset(x = (-4).dp), contentPadding = PaddingValues(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(all.chunked(4), key = { _, line -> line.first().key }) { r, line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        line.forEachIndexed { c, s ->
                            AppPick(s, profile, place = mine.indexOf(s.key) + 1, waiting = r == 0 && c == 0 && !has, modifier = if (r == 0 && c == 0) Modifier.focusRequester(first) else Modifier, onFocus = { has = true; at = s; no = null }) { turn(s) }
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            BasicText(
                no ?: at?.let { a -> if (a.key in mine) "${a.name} is on your Home." else "${a.name} waits under All apps." } ?: "You can swap one any time: hold OK on it on Home.",
                style = guideWords(13f, if (no != null) 1f else 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = WelcomeWide)
            )
            Spacer(Modifier.height(10.dp))
            WelcomeButton(if (mine.size == 1) "Continue with one app" else "Continue with ${mine.size} apps", primary = true, onFocus = { if (it) { has = true; at = null; no = null } }, onClick = onNext)
            Spacer(Modifier.height(WelcomeFoot))
        }
        val spot = at?.let { a -> mine.indexOf(a.key) } ?: 0
        val before = remember { intArrayOf(0) }
        val from = remember(spot) { before[0].also { before[0] = spot } }
        val t = rememberGuideClock(spot, 2f)
        AtTheTv(1.08f, GuideLight, mine.size) {
            // (the one in focus here has the focus there too; one that isn't on Home leaves the row at rest)
            MiniHome(profile, GuideMotion.worn(profile), { MiniFocus(from, spot, t.floatValue) }, apps = slots, names = 1f)
        }
    }
}

/** An app to put on Home: its icon as the look has it, its name, and while it is there its [place] in the row. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AppPick(s: HomeSlot, profile: HomeProfile, place: Int, waiting: Boolean, modifier: Modifier, onFocus: () -> Unit, onPick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val on = place > 0
    val lit = animateFloatAsState(if (focused || waiting) 1f else 0f, tween(130), label = "AppPick")
    val there = animateFloatAsState(if (on) 1f else 0f, tween(170), label = "AppOn")
    Surface(
        onClick = onPick,
        modifier = modifier.size(101.5.dp, 62.dp).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = OfferRound),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f, pressedScale = 0.96f),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent, pressedContainerColor = Color.Transparent)
    ) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(lerp(Color(0x330E2A55), Color(0xB32B5A9E), maxOf(there.value * 0.8f, lit.value))) }.litEdge(12.dp, { androidx.compose.ui.unit.lerp(1.dp, 2.dp, lit.value).toPx() }) { 0.12f + 0.2f * there.value + 0.68f * lit.value }) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val icon = Modifier.graphicsLayer { alpha = 0.7f + 0.3f * maxOf(there.value, lit.value) }
                s.known?.let { AppIconSample(it, profile.icons, profile.tint, icon.size(30.dp), painted = true) } ?: SlotSign(s, 30.dp, icon)
                Spacer(Modifier.height(4.dp))
                BasicText(s.name, style = guideWords(12f, if (on || focused) 1f else 0.74f).copy(lineHeight = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 7.dp))
            }
            if (on) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(15.dp).graphicsLayer { alpha = there.value }.clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { BasicText("$place", style = guideWords(10f, weight = FontWeight.SemiBold).copy(color = GuideInk, lineHeight = 11.sp)) }
        }
    }
}

// ---- widgets ----

@Composable
internal fun WidgetsStep(profile: HomeProfile, hands: GuideHands, onNext: () -> Unit) {
    val context = LocalContext.current
    var board by remember { mutableStateOf(HomeBoard.get(context, profile.id)) }
    val offers = OsGuide.offered
    val first = remember { FocusRequester() }
    val onward = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    var at by remember { mutableStateOf<GuideWidget?>(null) }
    WelcomeFocus(first, "widgets") { has }
    val room = remember(profile) { BoardRoom(profile, null, sea = false, hockey = false, sample = true) }
    // (a card that is about a day or a place asks which one, as it is put there)
    var ask by remember { mutableStateOf<GuideWidget?>(null) }
    var asked by remember { mutableStateOf<GuideWidget?>(null) }
    val again = remember { FocusRequester() }
    // (a day of one's own is set up here and now, on the page Home has for it: "do it later" taught nothing, critic t17)
    var ownDay by remember { mutableStateOf<BoardItem?>(null) }
    fun turn(w: GuideWidget) {
        val items = board.items
        val there = items.firstOrNull { it.kind == w.kind }
        val next = if (there != null) items - there else {
            val opts = offerOpts(w.kind, items)
            val made = HomeBoard.fresh(items, w.kind, opts)
            // (in the order they are offered here, which always fits; a board of one's own keeps its order)
            val order = offers.map { it.kind }
            val placed = (items + made).let { all -> if (all.all { it.kind in order }) all.sortedBy { order.indexOf(it.kind) } else all }
            listOf(placed, items + made, items + made.copy(size = BoardSize.Small)).firstOrNull { BoardRules.fits(it) } ?: items
        }
        if (next == items) { OsSounds.play(OsSounds.Kind.Edge); return }
        board = BoardSetup(next, inSight = next.isNotEmpty())
        HomeBoard.set(context, profile.id, board)
        if (there == null && (w.kind == BoardKind.Countdown || w.kind == BoardKind.City)) { asked = w; ask = w }
        Log.i("OsGuide", "widgets: ${next.joinToString { it.id }.ifEmpty { "none" }}")
    }
    /** The answer: shown on the small TV as it is looked at, kept as it is chosen ([keep]). */
    fun answer(w: GuideWidget, opts: Map<String, String>, keep: Boolean) {
        board = board.copy(items = board.items.map { if (it.kind == w.kind) it.copy(opts = opts) else it })
        if (keep) { HomeBoard.set(context, profile.id, board); Log.i("OsGuide", "${w.kind.name}: ${opts["name"] ?: opts["city"]}") }
    }
    fun closeAsk() { board = HomeBoard.get(context, profile.id); ask = null }
    hands.back = if (ask != null) ({ closeAsk() }) else null
    DisposableEffect(Unit) { onDispose { hands.back = null } }
    LaunchedEffect(ask) { if (ask == null && asked != null) { delay(40); runCatching { again.requestFocus() } } }
    hands.Says(if (ask != null) "Use this" else if (has && at == null) "Continue" else null)
    Row(Modifier.fillMaxSize()) {
        ask?.let { w -> AskWhich(w, board.items.firstOrNull { it.kind == w.kind }?.opts.orEmpty(), Modifier.weight(1f), onTry = { answer(w, it, false) }, onOwn = { ownDay = board.items.firstOrNull { it.kind == w.kind }?.copy(opts = emptyMap()) }) { answer(w, it, true); ask = null } }
        if (ask == null) Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText("Add something useful?", style = WelcomeTitle)
            Spacer(Modifier.height(8.dp))
            BasicText("Widgets are small cards under your apps. OK adds one, OK again takes it away.", style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide))
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                offers.chunked(3).forEachIndexed { r, line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        line.forEachIndexed { c, w ->
                            WidgetCard(
                                w, board.items.firstOrNull { it.kind == w.kind }, room, waiting = r == 0 && c == 0 && !has && at == null,
                                modifier = if (w == asked) Modifier.focusRequester(again) else if (r == 0 && c == 0) Modifier.focusRequester(first) else Modifier,
                                onFocus = { if (it) { has = true; at = w } }
                            ) { turn(w) }
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            BasicText(
                (at?.says ?: if (board.items.isEmpty()) "Just your apps, clean and calm. You can add one later: press Down on Home, then the plus." else "Hold OK on any of them on Home to move it, make it larger or take it away.").noWidow(),
                style = guideWords(13f, 0.8f), maxLines = 2, modifier = Modifier.height(38.dp).widthIn(max = WelcomeWide)
            )
            Spacer(Modifier.height(6.dp))
            WelcomeButton(
                when (val n = board.items.size) { 0 -> "Continue without any"; 1 -> "Continue with one"; else -> "Continue with $n" },
                Modifier.focusRequester(onward), primary = true, onFocus = { if (it) { has = true; at = null } }, onClick = onNext
            )
            Spacer(Modifier.height(WelcomeFoot))
        }
        AtTheTv(1.08f, GuideLight, board.items.size) { MiniHome(profile, GuideMotion.worn(profile), { MiniFocus.Rest }, widgets = board.items) }
    }
    ownDay?.let { day ->
        LaunchedEffect(Unit) { Log.i("OsGuide", "a day of one's own") }
        DisposableEffect(Unit) { hands.covered = true; onDispose { hands.covered = false } }
        CountdownSetUp(day, room, fresh = true, onDone = { made -> ownDay = null; ask?.let { answer(it, made.opts, true) }; ask = null }, onClose = { ownDay = null })
    }
}

/** What a widget starts with: the next day worth waiting for, a city; most need nothing. */
private fun offerOpts(kind: BoardKind, items: List<BoardItem> = emptyList()): Map<String, String> = when (kind) {
    BoardKind.Countdown -> nextDay(items, dayOf(System.currentTimeMillis()))
    BoardKind.City -> mapOf("city" to "newyork")
    else -> emptyMap()
}

/** Which day, or which city: a few to choose from, each on the small TV as the focus is on it. */
@Composable
private fun AskWhich(w: GuideWidget, now: Map<String, String>, modifier: Modifier, onTry: (Map<String, String>) -> Unit, onOwn: () -> Unit, onPick: (Map<String, String>) -> Unit) {
    val days = w.kind == BoardKind.Countdown
    val start = remember { now }
    val offers: List<Pair<String, Map<String, String>>> = remember {
        if (days) daysToWaitFor(dayOf(System.currentTimeMillis())).take(5) + ("One of my own" to start)
        else BoardCity.entries.map { it.title to mapOf("city" to it.key) }
    }
    val first = remember { FocusRequester() }
    var at by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { repeat(10) { if (at == null) { runCatching { first.requestFocus() }; delay(50) } }; Log.i("OsGuide", "asks ${w.kind.name}") }
    Column(modifier.fillMaxHeight()) {
        BasicText(if (days) "Which day?" else "Where do they live?", style = WelcomeTitle)
        Spacer(Modifier.height(8.dp))
        BasicText(if (days) "The card counts down to it, a little every day." else "The card shows the time there, and if it is day or night.", style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide))
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            offers.chunked(2).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    line.forEach { (name, opts) ->
                        val mine = opts == start && name != "One of my own"
                        WelcomeButton(
                            name, if (mine) Modifier.focusRequester(first) else Modifier, primary = true, first = mine, wide = 210.dp,
                            onFocus = { if (it) { at = name; onTry(opts) } }
                        ) { if (name == "One of my own") onOwn() else onPick(opts) }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        BasicText(
            if (at == "One of my own") "A birthday, a trip, the last day of school. OK, and you set it up." else if (days) "A birthday or a trip? Choose One of my own." else "You can change it on Home: hold OK on the card.",
            style = guideWords(13f, 0.8f), maxLines = 2, modifier = Modifier.height(38.dp).widthIn(max = WelcomeWide)
        )
        Spacer(Modifier.height(WelcomeFoot))
    }
}

/** A widget to add: itself, small, with what it shows; lit and ticked once it is on Home. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun WidgetCard(w: GuideWidget, /** As it stands on Home, once it does. */ mine: BoardItem?, room: BoardRoom, waiting: Boolean, modifier: Modifier, onFocus: (Boolean) -> Unit, onPick: () -> Unit) {
    val on = mine != null
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused || waiting) 1f else 0f, tween(150), label = "WidgetCard")
    val there by animateFloatAsState(if (on) 1f else 0f, tween(180), label = "WidgetOn")
    // (the day and the city that were chosen, not the ones it was offered with)
    val item = remember(w, mine?.opts) { BoardItem("offer-${w.kind.name}", w.kind, BoardSize.Small, mine?.opts ?: offerOpts(w.kind)) }
    val k = OfferWide / BoardCell
    Column {
        Surface(
            onClick = onPick,
            modifier = modifier.size(OfferWide, BoardRowHeight * k).onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }.graphicsLayer { val s = 1f + 0.07f * lit; scaleX = s; scaleY = s },
            shape = ClickableSurfaceDefaults.shape(shape = OfferRound),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.96f),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF0A1530), focusedContainerColor = Color(0xFF0A1530), pressedContainerColor = Color(0xFF0A1530))
        ) {
            Box(Modifier.fillMaxSize()) {
                // (on Home already: the card steps back, what is there stands on the TV)
                Box(Modifier.graphicsLayer { alpha = 0.72f + 0.28f * maxOf(lit, there) }) { SmallStand(item, room, k) }
                Box(Modifier.fillMaxSize().border(androidx.compose.ui.unit.lerp(1.dp, 2.dp, lit), Color.White.copy(alpha = 0.16f + 0.79f * lit), OfferRound))
                // (the OS's one sign for what is on: a white disc with a tick; a plus where there is none yet)
                Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(17.dp).clip(CircleShape).drawBehind { drawRect(lerp(Color(0x99081230), Color.White, there)) }, contentAlignment = Alignment.Center) {
                    if (on) NeonGlyph(Glyph.Check, GuideInk, Modifier.size(11.dp), plain = true)
                    else BasicText("+", style = guideWords(13f).copy(lineHeight = 13.sp))
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        BasicText(w.name, style = guideWords(12.5f, 0.7f + 0.3f * lit), maxLines = 1, modifier = Modifier.width(OfferWide))
    }
}

private val OfferWide = 136.dp
private val OfferRound = RoundedCornerShape(12.dp)

// ---- who answers ----

/**
 * The one to talk to: four of them, each met up at the TV as it is looked at. OK takes one, and it
 * comes down and says hello. What it needs to hear and speak is asked for here, in one press, or left
 * for later: nothing is fetched and no microphone is on without that press.
 */
@Composable
internal fun VoiceStep(profile: HomeProfile, hands: GuideHands, onNext: () -> Unit) {
    val context = LocalContext.current
    var mine by remember { mutableStateOf(AssistPrefs.voice(context, profile.id)) }
    // (Bluey has two voices: the one this profile has stands for both here)
    val offers = remember { AssistVoice.entries.filter { it.title != mine.title || it == mine }.distinctBy { it.title } }
    val first = remember { FocusRequester() }
    val onward = remember { FocusRequester() }
    var at by remember { mutableStateOf<AssistVoice?>(null) }
    var has by remember { mutableStateOf(false) }
    var met by remember { mutableIntStateOf(0) }
    WelcomeFocus(first, "voice") { has }
    val shown = at ?: mine
    val name = AssistPrefs.name(context, profile.id)
    val here = remember(Assist.fetched) { VoiceLink.here(context) }
    val coming = Assist.fetched != null
    // (asked once: whoever says no to the microphone goes on all the same, and can change it in Settings)
    var may by remember { mutableStateOf(context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> may = ok; asked = true }
    val set = (here || coming) && (may || asked)
    hands.Says(if (has && at == null) (if (set) "Continue" else "Turn on") else null)
    val t = rememberGuideClock(set to (at == null), 1.6f, round = 4.4f)
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText("Talk to your TV", style = WelcomeTitle)
            Spacer(Modifier.height(6.dp))
            BasicText("Ask for a film, a timer or the lamps. Who answers?", maxLines = 1, style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide))
            Spacer(Modifier.height(14.dp))
            offers.chunked(2).forEachIndexed { r, pair ->
                if (r > 0) Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    pair.forEach { v ->
                        GuideCard(
                            v.title, inUse = v == mine, high = 84.dp, lightens = true, modifier = if (v == mine) Modifier.focusRequester(first) else Modifier, waiting = v == mine && !has,
                            onFocus = { has = true; at = v },
                            onPick = {
                                mine = v; met++
                                AssistPrefs.setVoice(context, profile.id, v)
                                Assist.meet(v, AssistPrefs.swedishBefore(context))
                                Log.i("OsGuide", "answers: ${v.name}")
                                runCatching { onward.requestFocus() }
                            }
                        ) { VoiceFace(v) }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // (turned on here, and one stays to see how it is done: it went on to the next page, and nobody had been told, critic t17)
                WelcomeButton(if (set) "Continue" else "Turn on $name", Modifier.focusRequester(onward), primary = true, onFocus = { if (it) { has = true; at = null } }) {
                    if (set) onNext() else {
                        if (!here && !coming) Assist.fetchNow()
                        if (!may) runCatching { ask.launch(android.Manifest.permission.RECORD_AUDIO) }.onFailure { asked = true }
                        met++
                    }
                }
                if (!set) WelcomeButton("Later", onFocus = { if (it) { has = true; at = null } }, onClick = onNext)
            }
            Spacer(Modifier.height(WelcomeFoot))
        }
        Column(Modifier.width(350.dp)) {
            Box {
                AtTheTv(1.08f, lightOf(shown), shown, aside = true) {
                    // (down onto one's own Home: the screen stood empty until it had come, whole-OS critic round 70)
                    MiniHome(profile, GuideMotion.Calm, { MiniFocus.Rest }, widgets = remember { guideBoard(context, profile) })
                    VoiceInPerson(shown, met, over = true)
                }
                // (the button it is done with, lit and held)
                GuideRemote({ if (at == null) RemoteKey.Mic else null }, { if (at == null) micHeld(t.floatValue) else 0f }, RemoteAt)
            }
            Spacer(Modifier.height(6.dp))
            BasicText(
                at?.let { "${it.says}." } ?: if (here) "Hold the microphone on the remote and say hello." else if (coming) "$name is getting ready. You can go on." else "820 MB, once. What you say stays in this box.",
                style = guideWords(13f, 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** How far the microphone is pressed at [t]: held while one speaks, then let go, over and over. */
private fun micHeld(t: Float): Float {
    val u = t % 4.4f
    return ((u - 0.8f) / 0.15f).coerceIn(0f, 1f) * (1f - ((u - 3f) / 0.2f).coerceIn(0f, 1f))
}

// ---- what is where ----

/**
 * The Home that was just made, one place at a time: the small TV lights it and the line here says what
 * it is for. It goes round by itself; Up goes into the list, to look at one for as long as one likes.
 */
@Composable
internal fun TourStep(profile: HomeProfile, hands: GuideHands, onNext: () -> Unit) {
    val context = LocalContext.current
    val board = remember { guideBoard(context, profile) }
    val all = remember { OsGuide.tour(board.isNotEmpty()) }
    val onward = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    WelcomeFocus(onward, "tour") { has }
    var at by remember { mutableIntStateOf(0) }
    // (by itself only while the focus is on Continue)
    var own by remember { mutableStateOf(false) }
    LaunchedEffect(own) { if (!own) while (true) { delay(3_600); if (own) break; at = (at + 1) % all.size } }
    LaunchedEffect(at) { Log.i("OsGuide", "shows ${all[at].spot.name}") }
    hands.Says(if (own) "Next" else "Continue")
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val moves = remember(profile) { HomeMotion.load(context); GuideMotion.worn(profile) }
    val spot = all[at].spot
    val down = animateFloatAsState(if (board.isEmpty() && spot == GuideSpot.Widgets) 1f else 0f, tween(if (OsAccess.still) 0 else 300), label = "TourDown")
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText("This is your Home", style = WelcomeTitle)
            Spacer(Modifier.height(18.dp))
            Column(Modifier.width(WelcomeWide), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                all.forEachIndexed { i, p ->
                    PlaceLine(p, now = i == at, held = own && i == at, onFocus = { if (it) { own = true; at = i } else if (i == at) own = false }) { if (i < all.lastIndex) focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) else onNext() }
                }
            }
            Spacer(Modifier.weight(1f))
            WelcomeButton("Continue", Modifier.focusRequester(onward), primary = true, first = true, onFocus = { if (it) has = true }, onClick = onNext)
            Spacer(Modifier.height(WelcomeFoot))
        }
        AtTheTv(1.08f, GuideLight, spot) {
            MiniHome(profile, moves, { MiniFocus.Rest }, widgets = board, spot = spot, up = { down.value }, plus = if (board.isEmpty()) ({ down.value }) else null)
        }
    }
}

/** As high as [lit] says, between [low] and [high], read where it is laid out. */
private fun Modifier.litHeight(low: androidx.compose.ui.unit.Dp, high: androidx.compose.ui.unit.Dp, lit: () -> Float): Modifier = layout { it, limits ->
    val h = androidx.compose.ui.unit.lerp(low, high, lit()).roundToPx()
    val line = it.measure(limits.copy(minHeight = h, maxHeight = h))
    layout(line.width, h) { line.place(0, 0) }
}

/** A white edge as strong as [alpha] says, read where it is drawn. */
private fun Modifier.litEdge(corner: androidx.compose.ui.unit.Dp, width: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Float, alpha: () -> Float): Modifier = drawWithContent {
    drawContent()
    val w = width()
    drawRoundRect(
        Color.White.copy(alpha = alpha().coerceIn(0f, 1f)), androidx.compose.ui.geometry.Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
        androidx.compose.ui.geometry.CornerRadius(corner.toPx() - w / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(w)
    )
}

/** A place on Home: its sign and name, and what it is for while it is lit. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlaceLine(p: GuidePlace, now: Boolean, held: Boolean, onFocus: (Boolean) -> Unit, onPick: () -> Unit) {
    val lit = animateFloatAsState(if (now) 1f else 0f, tween(if (OsAccess.still) 80 else 240), label = "PlaceLine")
    val ring = animateFloatAsState(if (held) 1f else 0f, tween(140), label = "PlaceRing")
    // (read as it is laid out and drawn: the line was composed for each frame of it, critic round 33)
    val roomy by remember { derivedStateOf { lit.value > 0.6f } }
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onPick,
        modifier = Modifier.fillMaxWidth().litHeight(33.dp, 60.dp) { lit.value }.onFocusChanged { onFocus(it.isFocused) },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent, pressedContainerColor = Color.Transparent)
    ) {
        Row(
            Modifier.fillMaxSize().drawBehind { drawRect(lerp(Color(0x260E2A55), Color(0x8C1E4C86), lit.value)) }.litEdge(14.dp, { 1.6.dp.toPx() }) { 0.16f * lit.value + 0.8f * ring.value }.padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NeonGlyph(p.glyph, { Color.White.copy(alpha = 0.66f + 0.34f * lit.value) }, Modifier.size(19.dp), plain = true)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                BasicText(p.name, style = guideWords(15f).copy(lineHeight = 19.sp), maxLines = 1, modifier = Modifier.graphicsLayer { alpha = guideAlpha(0.76f + 0.24f * lit.value) })
                // (once the line has grown enough to hold it: it stood cut in half on its way, run 1155)
                if (roomy) BasicText(p.says, style = guideWords(13f, 0.84f).copy(lineHeight = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp).graphicsLayer { alpha = ((lit.value - 0.6f) / 0.4f).coerceIn(0f, 1f) })
            }
        }
    }
}

// ---- the buttons, tried for real ----

/**
 * Five presses, each on the real remote, the easy one first: the guide shows one, the person makes it, and the TV
 * answers. Right goes past one. Nothing of it does anything to Home, so nothing can go wrong.
 */
@Composable
internal fun PracticeStep(profile: HomeProfile, hands: GuideHands, onNext: () -> Unit) {
    val context = LocalContext.current
    // (on the very Home that was just made)
    val own = remember { guideBoard(context, profile) }
    val all = GuidePress.entries
    var at by remember { mutableIntStateOf(0) }
    var made by remember { mutableStateOf(emptySet<GuidePress>()) }
    // (0: shown; 1: just made by the person, and the answer stands)
    var won by remember { mutableStateOf(false) }
    var almost by remember { mutableStateOf<String?>(null) }
    val stage = remember { FocusRequester() }
    val onward = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    WelcomeFocus(stage, "practice") { has }
    val press = all.getOrNull(at)
    val done = press == null
    hands.Says(if (done) "Continue" else null)
    DisposableEffect(press) { hands.right = if (press == GuidePress.Arrow) "Try it" else null; onDispose { hands.right = null } }
    fun next() { won = false; almost = null; at = (at + 1).coerceAtMost(all.size) }
    fun hear(p: GuidePress?) {
        val now = press ?: return
        if (won) return
        if (p == now) { made = made + p; won = true; almost = null; OsSounds.play(OsSounds.Kind.Select); Log.i("OsGuide", "did ${p.name}"); return }
        almost = when {
            now == GuidePress.HomeTwice -> "Once more, a little quicker"
            now == GuidePress.HoldHome -> "Keep it down a little longer"
            else -> null
        }
    }
    // (a lambda, not ::hear: references to one local function are equal whatever they hold, and the first was kept)
    val hears by rememberUpdatedState<(GuidePress?) -> Unit> { hear(it) }
    LaunchedEffect(won, at) { if (won) { delay(2_800); next() } }
    LaunchedEffect(done) { if (done) { delay(60); runCatching { onward.requestFocus() } } }
    // The remote's Home is heard here for as long as this is what one sees
    val lives = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lives) {
        // (STARTED: a press of Home pauses the home screen just as it is handed over)
        lives.repeatOnLifecycle(Lifecycle.State.STARTED) {
            OsPractice.heard = { hears(it) }
            try { awaitCancellation() } finally { OsPractice.heard = null }
        }
    }
    DisposableEffect(Unit) { onDispose { OsPractice.heard = null } }
    var okDown by remember { mutableStateOf(0L) }
    LaunchedEffect(okDown) { if (okDown > 0L) { delay(480); if (okDown > 0L) hear(GuidePress.HoldOk) } }
    val t = rememberGuideClock(at to won, 3f)
    val last = remember { arrayOf(all.first()) }
    if (press != null) last[0] = press
    val shown = last[0]
    // (one's own press is answered at once and seen to happen: it was simply there)
    val mine = animateFloatAsState(if (won || done) 1f else 0f, tween(if (OsAccess.still || !(won || done)) 1 else 190), label = "PracticeMine")
    val answer: () -> Float = { if (won || done) mine.value else PressShow.at(shown, t.floatValue).answer }
    Row(
        Modifier.fillMaxSize()
    ) {
        Column(
            Modifier.weight(1f).fillMaxHeight()
        ) {
            BasicText(if (done) "Well done" else "Five presses to know", style = WelcomeTitle)
            Spacer(Modifier.height(8.dp))
            BasicText(if (done) "Arrows move, OK opens, Back goes back." else "Try each on your own remote. It is only practice.", style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide))
            Spacer(Modifier.height(18.dp))
            Column(
                Modifier.width(WelcomeWide)
                    .focusRequester(stage)
                    .onFocusChanged { has = it.isFocused }
                    .onPreviewKeyEvent { k ->
                        val e = k.nativeKeyEvent
                        if (done) return@onPreviewKeyEvent false
                        val down = e.action == KeyEvent.ACTION_DOWN
                        when (e.keyCode) {
                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
                                if (press == GuidePress.HoldOk) {
                                    if (down && e.repeatCount == 0) okDown = e.eventTime.coerceAtLeast(1L)
                                    else if (down && e.isLongPress) { okDown = 0L; hear(GuidePress.HoldOk) }
                                    else if (!down) { if (okDown > 0L && !won) almost = "Keep it down a little longer"; okDown = 0L }
                                }
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_DOWN -> { if (down && e.repeatCount == 0) { if (press == GuidePress.Down) hear(GuidePress.Down) else OsSounds.play(OsSounds.Kind.Edge) }; true }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> { if (down && e.repeatCount == 0) { if (press == GuidePress.Arrow && !won) hear(GuidePress.Arrow) else { OsSounds.play(OsSounds.Kind.Move); next() } }; true }
                            KeyEvent.KEYCODE_DPAD_LEFT -> { if (down && e.repeatCount == 0 && at > 0) { OsSounds.play(OsSounds.Kind.Move); won = false; almost = null; at -= 1 }; true }
                            KeyEvent.KEYCODE_DPAD_UP -> true
                            else -> false
                        }
                    }
                    .focusable(enabled = !done),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                all.forEachIndexed { i, p -> PressLine(p, now = i == at, made = p in made, words = if (i != at) null else if (won) p.done else almost ?: p.does, warm = i == at && !won && almost != null) }
            }
            Spacer(Modifier.weight(1f))
            if (done) WelcomeButton("Continue", Modifier.focusRequester(onward), primary = true, first = true, onClick = onNext)
            else Spacer(Modifier.height(44.dp))
            Spacer(Modifier.height(WelcomeFoot))
        }
        Box {
            AtTheTv(1.08f, GuideLight, shown, aside = true) { Crossfade(shown, animationSpec = tween(if (OsAccess.still) 80 else 240), label = "PracticeTv") { p -> PressOnTv(p, profile, own, answer) } }
            GuideRemote({ if (done) null else PressShow.at(shown, t.floatValue).key }, { if (won || done) 0f else PressShow.at(shown, t.floatValue).down }, RemoteAt)
        }
    }
}

/** One press of them: its keys, what it is for, and as it is its turn what to do; ticked once it is made. */
@Composable
private fun PressLine(p: GuidePress, now: Boolean, made: Boolean, words: String?, warm: Boolean) {
    val lit = animateFloatAsState(if (now) 1f else 0f, tween(if (OsAccess.still) 80 else 220), label = "PressLine")
    val roomy by remember { derivedStateOf { lit.value > 0.5f } }
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().litHeight(36.dp, 78.dp) { lit.value }.clip(shape)
            .drawBehind { drawRect(lerp(Color(0x330E2A55), Color(0x8C1E4C86), lit.value)) }
            .litEdge(16.dp, { (1f + 0.6f * lit.value).dp.toPx() }) { 0.08f + 0.6f * lit.value }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.width(132.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { p.keys.forEach { GuideKey(it) { lit.value } } }
        Column(Modifier.weight(1f)) {
            BasicText(p.title, style = guideWords(15f), maxLines = 1, modifier = Modifier.graphicsLayer { alpha = guideAlpha(0.72f + 0.28f * lit.value) })
            if (words != null && roomy) {
                Spacer(Modifier.height(2.dp))
                BasicText(words, style = guideWords(13f, 0.82f).let { if (warm) it.copy(color = Color(0xFFFFC98F)) else it }, maxLines = 2)
            }
        }
        if (made) Box(Modifier.size(20.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) { NeonGlyph(Glyph.Check, GuideInk, Modifier.size(13.dp), plain = true) }
    }
}

@Composable
private fun GuideKey(key: String, lit: () -> Float = { 1f }) {
    Box(Modifier.height(26.dp).clip(RoundedCornerShape(7.dp)).drawBehind { drawRect(Color.White.copy(alpha = 0.12f + 0.1f * lit())) }.padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
        BasicText(key, style = guideWords(13f, 0.92f).copy(lineHeight = 15.sp), maxLines = 1)
    }
}

// ---- done ----

/** All of it on the TV, by name; OK goes into that very Home. */
@Composable
internal fun GuideReady(profile: HomeProfile, room: Modifier, /** The look as it was called when it was picked just now. */ named: String?, onMore: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val done = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    WelcomeFocus(done, "ready") { has }
    val who = profile.name.takeUnless { it.isBlank() || it.startsWith("Profile") || it.equals("Home", true) || it.equals("Me", true) }
    val look = named ?: remember(profile) { wornLookName(context, profile) ?: osThemeShort(profile.style) }
    val moves = remember(profile) { HomeMotion.load(context); GuideMotion.worn(profile) }
    val rests = remember { NeonDreamStyle.get(context).let { k -> OsGuide.rests.firstOrNull { it.first == k }?.second ?: "My video" } }
    val board = remember { HomeBoard.get(context, profile.id) }
    val t = rememberGuideClock(Unit, 1f)
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText(who?.let { "All yours, $it" } ?: "All yours", style = WelcomeTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            BasicText("You made this. Change it in Settings \u203a Look & feel.", style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide))
            Spacer(Modifier.height(18.dp))
            Column(Modifier.width(WelcomeWide), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MadeLine(Glyph.Palette, "Look", look)
                MadeLine(Glyph.Motion, "Movement", if (OsAccess.still) "Still" else moves.title)
                MadeLine(Glyph.Dream, "Screensaver", rests)
                // (all that was chosen: the apps and the voice were left out, critic t17)
                if (com.lumera.app.os.NeonOs.box) MadeLine(Glyph.Grid, "Apps", remember { homeSlots(HomeRowKept.keys(context), emptyList()).map { it.name } }.let { l -> l.joinToString(", ").takeIf { it.length <= 30 } ?: "${l.take(2).joinToString(", ")} and ${l.size - 2} more" })
                if (com.lumera.app.os.NeonOs.box) MadeLine(Glyph.Tiles, "Widgets", when (val n = board.items.size) { 0 -> "None yet"; else -> board.items.joinToString(", ") { i -> OsGuide.widgets.firstOrNull { it.kind == i.kind }?.name ?: "Your own" }.takeIf { it.length <= 28 } ?: "$n under your apps" })
                if (OsGuide.voice) MadeLine(Glyph.Mic, "Voice", remember { AssistPrefs.name(context, profile.id) })
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WelcomeButton("Go to my Home", Modifier.focusRequester(done), primary = true, first = true, onFocus = { has = it }, onClick = onDone)
                WelcomeButton("What else can it do?", onClick = onMore)
            }
            Spacer(Modifier.height(WelcomeFoot))
        }
        Box(room) { AtTheTv(1.08f, rememberPictureGlow(roomWallpaper(profile)), Unit) { MiniHome(profile, moves, { MiniFocus.at(t.floatValue) }, widgets = board.items) } }
    }
}

@Composable
private fun MadeLine(glyph: Glyph, name: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(31.dp).background(Color.White.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) { NeonGlyph(glyph, Color.White, Modifier.size(17.dp), plain = true) }
        Spacer(Modifier.width(14.dp))
        BasicText(name, style = guideWords(15f, 0.66f), modifier = Modifier.width(112.dp))
        BasicText(value, style = guideWords(17f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---- what else there is ----

/** All the OS can do, one thing at a time: a list at the left, and the one in focus shown in the room with how it is done. */
@Composable
internal fun MoreStep(profile: HomeProfile) {
    val context = LocalContext.current
    val fresh = remember { OsGuide.fresh(context, profile.id).map { it.id }.toSet() }
    // (what is new stands first)
    val list = remember { OsGuide.shown.sortedByDescending { it.id in fresh } }
    LaunchedEffect(Unit) { OsGuide.seen(context, profile.id) }
    val first = remember { FocusRequester() }
    var at by remember { mutableIntStateOf(-1) }
    WelcomeFocus(first, "more") { at >= 0 }
    val shown = list[at.coerceAtLeast(0)]
    val own = remember { guideBoard(context, profile) }
    // (OK plays what is shown once more; only Back leaves)
    var again by remember { mutableIntStateOf(0) }
    // (its picture, a whole room, only for a row one stops at: held Down built one for each it passed)
    var pictured by remember { mutableIntStateOf(0) }
    LaunchedEffect(at) {
        if (at < 0) return@LaunchedEffect
        if (com.lumera.app.ui.motion.KeyPace.held()) delay(150)
        pictured = at
    }
    val inRoom = list[pictured.coerceIn(0, list.lastIndex)]
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(372.dp).fillMaxHeight()) {
            BasicText(osTv("What the box can do"), style = WelcomeTitle)
            Spacer(Modifier.height(14.dp))
            LazyColumn(
                Modifier.fillMaxSize().padding(bottom = 16.dp).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
                    drawContent()
                    val f = 26.dp.toPx() / size.height
                    drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Transparent, 4.dp.toPx() / size.height to Color.Black, 1f - f to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                },
                contentPadding = PaddingValues(top = 4.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                itemsIndexed(list, key = { _, m -> m.id }) { i, m ->
                    MoreRow(m, m.id in fresh, waiting = i == 0 && at < 0, if (i == 0) Modifier.focusRequester(first) else Modifier, onFocus = { at = i }, onPick = { again++ })
                }
            }
        }
        Spacer(Modifier.width(56.dp))
        Column(Modifier.fillMaxHeight().width(400.dp), horizontalAlignment = Alignment.Start) {
            Box(Modifier.height(284.dp).offset(y = (-34).dp)) {
                Crossfade(inRoom to again, animationSpec = tween(if (OsAccess.still) 80 else 220), label = "MoreTv") { (m, _) ->
                    val press = m.press
                    if (press != null) {
                        val t = rememberGuideClock(m.id, 3f)
                        Box {
                            AtTheTv(1.04f, GuideLight, m.id, aside = true) { PressOnTv(press, profile, own) { PressShow.at(press, t.floatValue).answer } }
                            GuideRemote({ PressShow.at(press, t.floatValue).key }, { PressShow.at(press, t.floatValue).down }, RemoteAt)
                        }
                    } else if (m.tv == GuideTv.Voice) {
                        val who = remember { AssistPrefs.voice(context, profile.id) }
                        val t = rememberGuideClock(m.id, 1.6f, round = 4.4f)
                        Box {
                            AtTheTv(1.04f, lightOf(who), m.id, aside = true) { MiniHome(profile, GuideMotion.Calm, { MiniFocus.Rest }, widgets = own); VoiceInPerson(who, 0, over = true) }
                            GuideRemote({ RemoteKey.Mic }, { micHeld(t.floatValue) }, RemoteAt)
                        }
                    } else if (m.tv == GuideTv.Beside) AtTheTv(1.04f, GuideLight, m.id) { BesideOnTv(profile) }
                    else m.scene?.let { OsRoom(it, profile, scale = 1.04f) }
                }
            }
            BasicText(shown.name, style = guideWords(21f), maxLines = 1)
            Spacer(Modifier.height(3.dp))
            BasicText(shown.says.noWidow(), style = guideWords(14.5f, 0.8f), maxLines = 2, modifier = Modifier.height(42.dp))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                shown.keys.forEach { GuideKey(it) }
                shown.where?.let { BasicText(it, style = guideWords(13.5f, 0.92f), maxLines = 1) }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MoreRow(m: GuideMore, new: Boolean, waiting: Boolean, modifier: Modifier, onFocus: () -> Unit, onPick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused || waiting) 1f else 0f, tween(150), label = "MoreRow")
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onPick,
        modifier = modifier.fillMaxWidth().height(42.dp).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent, pressedContainerColor = Color.Transparent)
    ) {
        Row(Modifier.fillMaxSize().btPane(shape, { lit }).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            val ink = lerp(Color.White, GuideInk, lit)
            NeonGlyph(m.glyph, ink, Modifier.size(19.dp), plain = true)
            Spacer(Modifier.width(13.dp))
            BasicText(m.name, style = guideWords(15f).copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (new) BasicText("New", style = guideWords(11.5f).copy(color = if (lit > 0.5f) GuideInk else Color(0xFF7FD6FF)))
        }
    }
}
