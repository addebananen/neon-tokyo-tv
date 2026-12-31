package com.lumera.app.youtube.ui

import androidx.compose.animation.AnimatedContent
import com.lumera.app.os.osEn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.lumera.app.os.osGhost
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.lumera.app.youtube.YtAccount
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtModel
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtScreen
import com.lumera.app.youtube.YtSettings
import com.lumera.app.youtube.SignInStep
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Neon Tokyo OS: the account page's parts, one chip each over its rows ([accountParts]). */
internal enum class AccountPart(val title: String) { Accounts("Accounts"), Phone("Phone"), History("History"), Playback("Playback"), Skipping("Skipping") }

/** The parts shown: a guest has no phone to link and no history to look after here. */
internal fun accountParts(guest: Boolean): List<AccountPart> =
    AccountPart.values().filter { !guest || (it != AccountPart.Phone && it != AccountPart.History) }

/** The account tab: who is signed in, and the YouTube mode's settings. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun YtAccountScreen(model: YtModel, account: YtAccount?) {
    val context = LocalContext.current
    val settings = remember { YtSettings.get(context) }
    val scope = rememberCoroutineScope()
    // Settings are plain preferences; bumping this re-reads them on screen
    var rev by remember { mutableIntStateOf(0) }
    val accounts = remember(account, rev, YtEngine.lost.collectAsState().value) { YtEngine.allAccounts() }
    val guest by com.lumera.app.youtube.YtGuest.on.collectAsState()
    // (Neon Tokyo OS: the one Google signed out, until they sign in again: [YtEngine.lost])
    val lostNow by YtEngine.lost.collectAsState()
    val lost = lostNow.takeIf { !guest && account == null }

    // (Neon Tokyo OS: the page's heading stays put over its rows, which melt away under it and at
    // the screen's foot, the focused row held about half way down: the list ran cut flat at
    // both ends; looks critic round 23)
    val os = com.lumera.app.os.NeonOs.active
    // (Neon Tokyo OS: what was saved on this TV before the sign-in, to go to the account when asked
    // for: [YtMoveIn]; its row stays once it has all gone, with the focus on it)
    val moving by com.lumera.app.youtube.YtMoveIn.at.collectAsState()
    var moved by remember(account?.key) { mutableStateOf(false) }
    if (moving != null) androidx.compose.runtime.SideEffect { moved = true }
    // (counted again as any of it is let go of here)
    val kept = if (os && account != null) com.lumera.app.youtube.YtLocalLists.changes.collectAsState().value + com.lumera.app.youtube.MusicListens.changes.collectAsState().value + com.lumera.app.youtube.YtFollows.changes.collectAsState().value else 0
    val waiting = remember(account?.key, guest, moving == null, kept) { if (os && account != null && !guest && moving == null) com.lumera.app.youtube.YtMoveIn.now() else null }

    // (the corner video stood over the rows' switches and values, those at the page's foot never seen;
    // run 776: they end beside it)
    val corner = os && model.corner.collectAsState().value
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    // (said once it is on screen: the CI walk reads it when the screen's text can't be read)
    if (os) androidx.compose.runtime.LaunchedEffect(Unit) { android.util.Log.i("NeonYouTube", "account page shown") }
    // (Neon Tokyo OS: five short parts under chips, the one in focus shown, never one list of
    // twenty-eight rows to go down through: gap critic, 25 Dec)
    val parts = remember(guest) { accountParts(guest) }
    var partName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(AccountPart.Accounts.name) }
    val part = parts.firstOrNull { it.name == partName } ?: AccountPart.Accounts
    val chips = remember { AccountPart.values().associateWith { FocusRequester() } }
    // (back from a page of its own, the sign-in or the question after it, with the row it was opened
    // from gone: the part's chip)
    val partNow by androidx.compose.runtime.rememberUpdatedState(part)
    if (os) LaunchedEffect(Unit) { model.focusLost.collect { delay(40); runCatching { chips.getValue(partNow).requestFocus() } } }
    val partIn = remember { Animatable(1f) }
    if (os) LaunchedEffect(part) {
        android.util.Log.i("NeonYouTube", "account: ${part.title}")
        list.scrollToItem(0)
        partIn.snapTo(0f)
        partIn.animateTo(1f, tween(220))
    }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    fun on(p: AccountPart) = !os || part == p
    // (from the menu to the chip of the part shown, whatever row stands level with it)
    Column(Modifier.fillMaxSize().then(if (os) Modifier.focusProperties { enter = { chips.getValue(part) } }.focusGroup() else Modifier)) {
    // (the page's title as every page's, not one more eyebrow over the groups' eyebrows: looks
    // critic round 25 read "ACCOUNT" and "YOUR PHONE" as two headings in one, m-118)
    if (os) Text("Account", style = YtType.headline(28.sp), modifier = Modifier.padding(start = Yt.Gutter, top = 40.dp, bottom = 4.dp))
    if (os) Row(
        Modifier.padding(start = Yt.Gutter, top = 10.dp)
            .focusProperties { enter = { chips.getValue(part) } }
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        parts.forEach { p ->
            TextChip(p.title, lit = p == part, chosen = p == part, filter = true,
                modifier = Modifier.focusRequester(chips.getValue(p)).onFocusChanged { if (it.isFocused && partName != p.name) partName = p.name }) {
                focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
            }
        }
    }
    val listMod = if (os) Modifier.weight(1f).graphicsLayer { alpha = partIn.value; translationY = (1f - partIn.value) * 10.dp.toPx() }.accountFades({ list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 }, { list.canScrollForward }) else Modifier.weight(1f)
    val body: @Composable () -> Unit = {
    LazyColumn(state = list, modifier = listMod, contentPadding = PaddingValues(start = Yt.Gutter, end = if (corner) 346.dp else 160.dp, top = if (os) 8.dp else 48.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (on(AccountPart.Accounts)) item {
            if (!os) Text(osEn("KONTO", "ACCOUNT"), style = YtType.eyebrow(12.sp))
            Row(Modifier.padding(top = if (os) 0.dp else 10.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (account?.avatar != null) {
                    AsyncImage(account.avatar, null, Modifier.size(72.dp).clip(CircleShape))
                    Spacer(Modifier.width(20.dp))
                } else if (os && account != null) {
                    // (one with no picture of its own: its letter, where the others have their face)
                    InitialDisc(account.name.ifBlank { account.email }, 72.dp)
                    Spacer(Modifier.width(20.dp))
                } else if (os && account == null && lost?.avatar != null) {
                    AsyncImage(lost.avatar, null, Modifier.size(56.dp).clip(CircleShape), alpha = 0.7f)
                    Spacer(Modifier.width(18.dp))
                } else if (os && lost != null) {
                    InitialDisc(lost.name.ifBlank { lost.email }, 56.dp, Modifier.graphicsLayer { alpha = 0.7f })
                    Spacer(Modifier.width(18.dp))
                } else if (os && account == null) {
                    // (Neon Tokyo OS: signed out, a plain person in a disc beside a status line, not a
                    // second headline as large as the page's own: looks critic round 28, m-119)
                    Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Person, null, tint = Yt.Muted, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.width(18.dp))
                }
                Column {
                    Text(account?.name?.ifBlank { null } ?: if (guest) "Guest" else if (lost != null) "${lost.name} is signed out" else osEn("Inte inloggad", "Not signed in"), style = if (os && account == null) Yt.body(22.sp, Yt.Text, androidx.compose.ui.text.font.FontWeight.SemiBold) else YtType.headline(30.sp))
                    Text(account?.email?.ifBlank { null } ?: if (guest) "Nothing watched, liked or searched here is kept" else if (lost != null) "Google asked for a new sign-in. Your likes, lists and history are safe in your account" else if (os && account != null) "Signed in on this TV" else osEn("Logga in för dina rekommendationer, prenumerationer och din musik", "Sign in for your recommendations, subscriptions and music"), style = Yt.body(15.sp, Yt.Muted))
                }
            }
        }
        // Neon Tokyo OS: the TV lent out: nothing of the owner's shown, nothing of the guest's kept
        // ([YtGuest]); and no account or history to reach for while it is
        // (under the sign-in while no one has: that is what an empty YouTube asks for first)
        val guestRow: @Composable () -> Unit = {
            SettingRow(if (guest) "End guest mode" else "Guest mode", if (guest) "Your own YouTube comes back as you left it" else "For someone else on this TV: nothing they watch reaches your history or your picks", accent = guest) {
                if (guest) com.lumera.app.youtube.YtGuest.end() else com.lumera.app.youtube.YtGuest.start()
            }
        }
        if (os && on(AccountPart.Accounts) && (guest || account != null)) item(key = "guest") { guestRow() }
        if (!guest && on(AccountPart.Accounts)) item {
            SettingRow(if (lost != null) "Sign in again as ${lost.name}" else if (account == null) osEn("Logga in med Google", "Sign in with Google") else osEn("Lägg till ett konto", "Add an account"), osEn("Med en kod på youtube.com/activate", "With a code at youtube.com/activate"), accent = account == null, opens = true) {
                model.push(YtScreen.SignIn)
            }
        }
        if (os && on(AccountPart.Accounts) && !guest && account == null) item(key = "guest") { guestRow() }
        if (lost != null && on(AccountPart.Accounts)) item(key = "forget-lost") {
            ClearRow("Take ${lost.name} off this TV", "Nothing in the account itself changes", again = "Press OK again to take it off") { scope.launch { YtEngine.forgetLost(); rev++ } }
        }
        if (!guest && on(AccountPart.Accounts)) accounts.filter { !it.selected && it.key != lostNow?.key }.distinctBy { it.key }.forEach { other ->
            item(key = "acc-${other.key}") {
                SettingRow(osEn("Byt till ${other.name}", "Switch to ${other.name}"), other.email) {
                    scope.launch { YtEngine.switchAccount(other); model.resetAll(); rev++ }
                }
            }
        }
        if (os && !guest && account != null && on(AccountPart.Accounts) && (moving != null || moved || (waiting?.size ?: 0) > 0)) item(key = "move-in") {
            val m = moving
            val left = waiting?.size ?: 0
            // (one row throughout, so the focus stays on it as what it says changes)
            SettingRow(
                when {
                    m != null -> if (m.stopping) "Stopping\u2026" else "Moving to your account  \u00B7  ${m.done} of ${m.of}"
                    left > 0 -> if (moved) "Move the rest to your account" else "Move what\u2019s saved on this TV to your account"
                    else -> "All that was saved here is in your account"
                },
                when {
                    m != null -> "OK stops it: what hasn\u2019t been moved stays on this TV"
                    left > 0 -> waiting?.lines()?.joinToString("  \u00B7  ") { (n, what) -> "$n $what" }
                    else -> "See it in your Library"
                },
                opens = m == null && left == 0
            ) {
                when {
                    m != null -> com.lumera.app.youtube.YtMoveIn.stop()
                    left > 0 -> com.lumera.app.youtube.YtMoveIn.start()
                    else -> model.tab.value = com.lumera.app.youtube.YtTab.Library
                }
            }
        }
        if (account != null && on(AccountPart.Accounts)) item {
            val out: () -> Unit = { scope.launch { YtEngine.signOut(); model.resetAll(); rev++ } }
            // (Neon Tokyo OS: asked twice, as all that takes a phone to undo: one OK too many in the
            // list signed the box out)
            if (os) ClearRow("Sign out", account.email.ifBlank { "Everything in your account stays in it" }, again = "Press OK again to sign out", onClear = out)
            else SettingRow(osEn("Logga ut", "Sign out"), account.email, onClick = out)
        }

        // Neon Tokyo OS: the YouTube app on a phone plays here (Cast, or linked with the TV code).
        // The box's own DIAL/Cast receiver: the TCL has Google's own Cast built in.
        if (com.lumera.app.os.NeonOs.box && !guest && on(AccountPart.Phone)) {
            item {
                val on = com.lumera.app.youtube.YtCast.isOn(context).also { rev }
                ToggleRow(osEn("Syns under Casta i YouTube-appen", "Show up under Cast in the YouTube app"), osEn("Mobiler på samma wifi väljer boxen som en TV", "Phones on the same Wi-Fi pick the box like a TV"), on) {
                    com.lumera.app.youtube.YtCast.setOn(context, !on); rev++
                }
            }
            item {
                SettingRow(osEn("Länka med TV-kod", "Link with TV code"), osEn("En gång per mobil, fungerar även hemifrån", "Once per phone, works away from home too"), opens = true) { model.push(YtScreen.LinkPhone) }
            }
        }

        // Neon Tokyo OS: what the TV keeps of what is watched and heard here, paused or let go, as
        // YouTube's own history settings have it (function critic round 21 found no way to either)
        if (com.lumera.app.os.NeonOs.active && !guest && on(AccountPart.History)) {
            // (signed in, the account's own first, paused and let go from here as in YouTube's app: it
            // stood that a phone was needed for it; critic of the signed-in evening, 25 Dec)
            if (account != null) {
                val whose = com.lumera.app.youtube.MusicListens.seedOwner(account.key)
                val refused = "YouTube didn\u2019t take it, try again"
                item(key = "account-pause") {
                    val paused = whose in settings.historyPaused.also { rev }
                    SettingRow(if (paused) "Turn your YouTube history back on" else "Pause your YouTube history",
                        if (paused) "Paused: nothing you watch is kept in your account" else "What you watch is no longer kept in your account, on any device") {
                        // (turned at the press, back only if YouTube says no)
                        fun keep(on: Boolean) { settings.historyPaused = if (on) settings.historyPaused + whose else settings.historyPaused - whose; rev++ }
                        keep(!paused)
                        model.toast(if (paused) "Your YouTube history is on again" else "Your YouTube history is paused")
                        scope.launch { if (!YtEngine.pauseHistory(!paused)) { keep(paused); model.toast(refused) } }
                    }
                }
                item(key = "account-clear") { ClearRow("Clear your YouTube history", "Every video watched with your account on any device, and all that was watched on this TV") {
                    model.toast("Clearing your YouTube history\u2026")
                    scope.launch {
                        val ok = YtEngine.clearHistory()
                        if (ok) com.lumera.app.youtube.LocalResume.clearHistory()
                        model.toast(if (ok) "Your YouTube history is cleared" else refused)
                    }
                } }
                item(key = "account-searches") { ClearRow("Clear your YouTube searches", "Everything searched for with your account on any device, and on this TV") {
                    model.toast("Clearing your YouTube searches\u2026")
                    scope.launch {
                        val ok = YtEngine.clearSearches()
                        if (ok) settings.searchHistory = emptyList()
                        model.toast(if (ok) "Your YouTube searches are cleared" else refused)
                    }
                } }
            }
            item {
                ToggleRow("Keep history on this TV", "Videos watched, songs heard and searches, for History, Listen again and Quick picks", settings.keepHistory.also { rev }) {
                    settings.keepHistory = !settings.keepHistory; rev++
                }
            }
            item(key = "clear-history") { ClearRow("Clear history on this TV", "Videos watched here, where each was left, and searches") {
                com.lumera.app.youtube.LocalResume.clearHistory(); settings.searchHistory = emptyList(); model.toast("History on this TV cleared")
            } }
            item(key = "clear-heard") { ClearRow("Clear songs heard on this TV", "Listen again and the songs behind Quick picks") {
                com.lumera.app.youtube.MusicListens.clearHeard(); model.toast("Songs heard on this TV cleared")
            } }
            item(key = "clear-likes") { ClearRow("Clear likes and dislikes on this TV", "Songs and videos liked, disliked or turned down here") {
                com.lumera.app.youtube.MusicListens.clearLikes()
                listOf(com.lumera.app.youtube.YtLocalLists.LIKED, com.lumera.app.youtube.YtLocalLists.DISLIKED, com.lumera.app.youtube.YtLocalLists.NOT_WANTED).forEach { com.lumera.app.youtube.YtLocalLists.clear(it) }
                com.lumera.app.youtube.YtPlayback.likesCleared()
                model.toast("Likes and dislikes on this TV cleared")
            } }
        }

        if (!os) item { Group("SPONSORBLOCK") }
        if (on(AccountPart.Skipping)) item {
            ToggleRow(osEn("Hoppa över segment", "Skip segments"), osEn("Sponsorer och liknande hoppas över automatiskt", if (os) "Sponsors and similar are skipped automatically, as SponsorBlock\u2019s viewers marked them" else "Sponsors and similar are skipped automatically"), settings.sponsorBlock.also { rev }) {
                settings.sponsorBlock = !settings.sponsorBlock; rev++
            }
        }
        if (on(AccountPart.Skipping)) YtSettings.CATEGORIES.forEach { (key, label) ->
            item(key = "sb-$key") {
                val on = key in settings.skipCategories.also { rev }
                ToggleRow(label, null, on, enabled = settings.sponsorBlock) {
                    settings.skipCategories = if (on) settings.skipCategories - key else settings.skipCategories + key
                    rev++
                }
            }
        }

        if (!os) item { Group(osEn("UPPSPELNING", "PLAYBACK")) }
        if (on(AccountPart.Playback)) {
        item {
            val current = YtSettings.QUALITIES.firstOrNull { it.first == settings.maxHeight.also { rev } } ?: YtSettings.QUALITIES.first()
            SettingRow(osEn("Högsta kvalitet", "Highest quality"), if (com.lumera.app.os.NeonOs.active) null else current.second, value = current.second) {
                val i = YtSettings.QUALITIES.indexOf(current)
                settings.maxHeight = YtSettings.QUALITIES[(i + 1) % YtSettings.QUALITIES.size].first
                YtPlayback.applySettings(context)
                rev++
            }
        }
        item { ToggleRow(osEn("Spela nästa automatiskt", "Autoplay next"), null, settings.autoplay.also { rev }) { settings.autoplay = !settings.autoplay; rev++ } }
        // Neon Tokyo OS: the box's own picture and sound
        if (com.lumera.app.os.NeonOs.active) {
            item { ToggleRow("HDR", "HDR videos in HDR when the TV shows it", settings.hdr.also { rev }) { settings.hdr = !settings.hdr; rev++ } }
            item { ToggleRow("Moving previews", "A card you rest on shows a few silent moments of its video", settings.movingPreviews.also { rev }) { settings.movingPreviews = !settings.movingPreviews; rev++ } }
            // (the player's own switch, "Play one after another": found only over a Short, it was seldom
            // found; function critic round 45)
            item { ToggleRow("Shorts play one after another", "Off: each one loops until you press Down", settings.shortsFlow.also { rev }) { YtPlayback.shortsFlow(context, !settings.shortsFlow); shortsFlowOn.value = settings.shortsFlow; rev++ } }
            // (asked each time unless one of the three is always wanted: gap critic 2, 25 Dec)
            item {
                val pick = YtSettings.PICKS.firstOrNull { it.first == settings.onPick.also { rev } } ?: YtSettings.PICKS.first()
                SettingRow("When something is already playing", "A party always asks", value = pick.second) {
                    settings.onPick = YtSettings.PICKS[(YtSettings.PICKS.indexOf(pick) + 1) % YtSettings.PICKS.size].first
                    rev++
                }
            }
            // (chosen on the screen itself from a song's More; here for who looks for it among the settings)
            item {
                remember { YtRestLook.init(context) }
                SettingRow("Screen while music plays", "Sleeve, a turning record, a wall of your own covers or the artist", value = YtRestLook.now.title) {
                    YtRestLook.set(context, with(RestLook) { YtRestLook.now.step(1) })
                }
            }
            item { ToggleRow("Same volume for everything", "Loud videos and songs are turned down, quiet ones up", settings.evenLoudness.also { rev }) { settings.evenLoudness = !settings.evenLoudness; YtPlayback.evenTurned(); rev++ } }
        }
        item { ToggleRow(osEn("Musik fortsätter i bakgrunden", "Music keeps playing in the background"), osEn("Även på Neon Home och i andra appar", "Also on Home and in other apps"), settings.musicInBackground.also { rev }) { settings.musicInBackground = !settings.musicInBackground; rev++ } }
        // (Neon Tokyo OS: there is no other YouTube for the tiles to open)
        if (!os) item { ToggleRow(osEn("YouTube-rutorna på Neon Home öppnar Neon-läget", "YouTube tiles on Home open Neon mode"), osEn("Av: Googles egna YouTube- och YT Music-appar", "Off: Google's own YouTube and YT Music apps"), settings.homeTilesOpenNeon.also { rev }) { settings.homeTilesOpenNeon = !settings.homeTilesOpenNeon; rev++ } }
        item {
            Text(
                osEn("Motorn kommer från SmartTube (GPL-3.0) och uppdateras automatiskt. Premium gäller som vanligt: ingen reklam blockeras här.", "Built on SmartTube, free software (GPL-3.0). Your Premium works here."),
                style = Yt.body(12.sp, Yt.Muted), modifier = Modifier.padding(top = 24.dp)
            )
        }
        }
    }
    }
    // (held low enough that the section's heading and a row or two stay in sight over the focus:
    // at 150 dp run 643's walk scrolled ON THIS TV away above the row it was on)
    if (os) YtRowsPivot(at = 260.dp, content = body) else body()
    }
}

/** Neon Tokyo OS: the account list melts away over 40 dp under its heading once scrolled, and over
 * 64 dp at the screen's foot while more is below. */
private fun Modifier.accountFades(top: () -> Boolean, foot: () -> Boolean): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        if (top()) {
            val h = 56.dp.toPx().coerceAtMost(size.height / 2)
            // (a clear 16 dp under the heading, then 40 dp of fade: a row half faded right under
            // "Account" read as a card stuck to it; looks critic round 36, m-121; 24 dp of fade
            // still left its second line readable, round 38)
            drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.29f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = h), size = androidx.compose.ui.geometry.Size(size.width, h), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }
        if (foot()) {
            val h = 64.dp.toPx().coerceAtMost(size.height / 2)
            drawRect(Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - h, endY = size.height), topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - h), size = androidx.compose.ui.geometry.Size(size.width, h), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }
    }

/** Neon Tokyo OS: a row that lets something go: OK once says so on the row, OK again does it. */
@Composable
private fun ClearRow(title: String, subtitle: String, again: String? = null, onClear: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    // (the ask lapses after a few seconds, as the party's End party does)
    LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(4_000); armed = false } }
    // (the second press says what goes for good, not only its own name again: looks critic round 48)
    SettingRow(if (armed) again ?: "Press OK again to clear" else title, if (armed) (if (again == null) "$title. This can\u2019t be undone" else title) else subtitle) {
        if (armed) { armed = false; onClear() } else armed = true
    }
}

@Composable
private fun Group(text: String) {
    Text(text, style = YtType.eyebrow(11.sp, Yt.Muted), modifier = Modifier.padding(top = 22.dp, bottom = 2.dp))
}

@Composable
fun SettingRow(title: String, subtitle: String?, accent: Boolean = false, enabled: Boolean = true, trailing: (@Composable () -> Unit)? = null, opens: Boolean = false, value: String? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "row")
    Row(
        Modifier
            .fillMaxWidth()
            // (Neon Tokyo OS: not grown in focus, the white plate is the focus, as the track rows':
            // grown, it stood 7 px past the page's keyline; looks critic round 39, m-120)
            .graphicsLayer { val s = if (com.lumera.app.os.NeonOs.active) 1f else 1f + 0.015f * f; scaleX = s; scaleY = s; alpha = if (enabled) 1f else 0.45f }
            .clip(RoundedCornerShape(16.dp))
            .background(
                when {
                    focused -> androidx.compose.ui.graphics.SolidColor(Color.White)
                    accent -> androidx.compose.ui.graphics.SolidColor(Color.White.copy(alpha = 0.10f))
                    else -> androidx.compose.ui.graphics.SolidColor(Color.White.copy(alpha = 0.05f))
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            // Focused, the row turns white and its words dark, as on Apple TV's settings
            Text(title, style = Yt.body(17.sp, if (focused) Color.Black else Yt.Text, FontWeight.Medium))
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = Yt.body(13.sp, if (focused) Color(0xFF555555) else Yt.Muted), maxLines = 2)
        }
        trailing?.invoke()
        // (Neon Tokyo OS: what it is set to at the right, OK stepping to the next, as in the player's
        // settings: looks critic round 44, m-137)
        if (value != null && com.lumera.app.os.NeonOs.active) Text("$value  \u203A", style = Yt.body(15.sp, if (focused) Color.Black.copy(alpha = 0.7f) else Yt.Muted, FontWeight.Medium), maxLines = 1, modifier = Modifier.padding(start = 12.dp))
        // (Neon Tokyo OS: a row that opens a page of its own says so with "›", as the player's
        // sheets' rows do: looks critic round 30 found Sign in and Link with TV code without it)
        if (trailing == null && opens && com.lumera.app.os.NeonOs.active) Text("\u203A", style = Yt.body(22.sp, if (focused) Color.Black.copy(alpha = 0.7f) else Yt.Muted, FontWeight.Medium), modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String?, on: Boolean, enabled: Boolean = true, onToggle: () -> Unit) {
    SettingRow(title, subtitle, enabled = enabled, trailing = { NeonSwitch(on) }, onClick = onToggle)
}

@Composable
private fun NeonSwitch(on: Boolean) {
    val t by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "sw")
    Box(
        Modifier
            .width(54.dp)
            .height(30.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(androidx.compose.ui.graphics.lerp(Color(0xFF5A5A5A), if (com.lumera.app.os.NeonOs.active) Yt.Red else Color(0xFF34C759), t)) // (OS: YouTube's red, as every lit thing in it; green read as another app's: looks critic round 23)
    ) {
        Box(
            Modifier
                .padding(4.dp)
                .size(22.dp)
                .graphicsLayer { translationX = 24.dp.toPx() * t }
                .background(Color.White, CircleShape)
        )
    }
}

/**
 * Signing in, the TV way: a code to type on youtube.com/activate from a phone or computer that is
 * already signed in. A fresh code comes by itself if the old one runs out.
 */
@Composable
fun YtSignInScreen(onDone: () -> Unit) {
    var code by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val url = "https://www.youtube.com/activate"
    val qr = remember { com.lumera.app.ui.profiles.qrCode(url, 420) }

    LaunchedEffect(attempt) {
        code = null; problem = null
        try {
            YtEngine.signInSteps().collect { step -> if (step is SignInStep.Code) code = step.code }
            // (Neon Tokyo OS: Google said yes but not who: no sign-in to go on with, a new code)
            if (YtEngine.refreshAccount() == null && com.lumera.app.os.NeonOs.active) error("no account came with the sign-in")
            onDone()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = osEn("Koden gick ut eller YouTube svarade inte. Hämtar en ny…", "The code expired or YouTube didn't answer. Getting a new one…")
            delay(2500)
            attempt++
        }
    }

    // Neon Tokyo OS: as "Link with TV code" is laid out: the steps at the left, the code large in its
    // own card at the right with the square to scan (it stood in Swedish and in another page's clothes;
    // critic of the signed-in evening)
    if (com.lumera.app.os.NeonOs.active) { OsSignIn(code, problem, qr); return }
    Box(Modifier.fillMaxSize()) {
        YtBackground()
        Row(Modifier.fillMaxSize().padding(horizontal = 96.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("LOGGA IN", style = YtType.eyebrow(13.sp))
                Text(osEn("Logga in på YouTube", "Sign in to YouTube"), style = YtType.display(40.sp))
                Spacer(Modifier.height(24.dp))
                Step(1, osEn("Öppna youtube.com/activate på mobilen eller datorn (eller skanna koden)", "Open youtube.com/activate on your phone or computer (or scan the code)"))
                Step(2, osEn("Skriv in koden här nedanför", "Enter the code shown below"))
                Step(3, osEn("Välj ditt Google-konto och tryck Tillåt", "Pick your Google account and press Allow"))
                Spacer(Modifier.height(28.dp))
                AnimatedContent(code, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, label = "code") { c ->
                    if (c == null) NeonSpinner() else CodeTiles(c)
                }
                problem?.let { Text(it, style = Yt.body(14.sp, Yt.Sun), modifier = Modifier.padding(top = 16.dp)) }
            }
            if (qr != null) {
                Box(contentAlignment = Alignment.Center) {
                    Image(qr.asImageBitmap(), "youtube.com/activate", Modifier.size(260.dp).clip(RoundedCornerShape(22.dp)))
                    ScanLine(Modifier.size(260.dp))
                }
            }
        }
    }
}

/** Neon Tokyo OS: the sign-in page, on the sheets' keyline: what to do, and the code with its square. */
@Composable
private fun OsSignIn(code: String?, problem: String?, qr: android.graphics.Bitmap?) {
    // (not while someone else is signed in: then another account is being added)
    val again = YtEngine.lost.collectAsState().value.takeIf { YtEngine.account.collectAsState().value == null }
    Box(Modifier.fillMaxSize()) {
        YtBackground()
        Row(
            Modifier.fillMaxSize().padding(start = com.lumera.app.launcher.Side, end = com.lumera.app.launcher.Side, top = 40.dp, bottom = 30.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(Modifier.weight(1f)) {
                com.lumera.app.launcher.OsSheetTitle(again?.let { "Sign in again as ${it.name.take(28)}" } ?: "Sign in to YouTube")
                Spacer(Modifier.height(20.dp))
                Step(1, "Scan the square with your phone, or open youtube.com/activate on any screen")
                Step(2, "Enter the code shown here")
                Step(3, "Pick your Google account and press Allow")
                Spacer(Modifier.height(20.dp))
                Text(
                    "Your feed, subscriptions, playlists and liked music come with you, and what you watch here is in your history everywhere.",
                    style = Yt.body(15.sp, Yt.Muted).copy(lineHeight = 21.sp)
                )
                problem?.let { Text(it, style = Yt.body(14.sp, Yt.Sun), modifier = Modifier.padding(top = 12.dp)) }
            }
            Spacer(Modifier.width(40.dp))
            Column(
                Modifier
                    .padding(top = 56.dp)
                    .width(440.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .border(1.dp, Yt.Line, RoundedCornerShape(26.dp))
                    .padding(horizontal = 28.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (qr != null) Image(qr.asImageBitmap(), "youtube.com/activate", Modifier.size(168.dp).clip(RoundedCornerShape(16.dp)))
                Spacer(Modifier.height(20.dp))
                Box(Modifier.height(64.dp), contentAlignment = Alignment.Center) {
                    AnimatedContent(code, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, label = "code") { c ->
                        if (c == null) CodeComing(8, 42.dp, 6.dp) else CodeTiles(c, room = 384.dp)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(if (code == null) " " else "A new code comes by itself if this one runs out", style = Yt.body(13.sp, Yt.Muted))
            }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(start = com.lumera.app.launcher.Side, bottom = 24.dp)) {
            com.lumera.app.launcher.SheetHint("Back", "Close")
        }
    }
}

/**
 * Neon Tokyo OS: "Link with TV code". The phone's YouTube app asks for a code (Settings › Watch on
 * TV › Link with TV code); the box shows one, and from then on the phone finds the box by itself,
 * on any network. A fresh code comes after a while, as YouTube's codes run out.
 */
@Composable
fun YtLinkPhoneScreen() {
    val context = LocalContext.current
    var code by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val phone by com.lumera.app.youtube.YtCast.phone.collectAsState()
    val name = remember { com.lumera.app.os.share.ScreenShare.name(context) }

    LaunchedEffect(attempt) {
        problem = null
        val got = com.lumera.app.youtube.YtCast.pairingCode(context)
        if (got == null) {
            problem = "YouTube didn\u2019t answer. Trying again…"
            delay(4000)
        } else {
            code = got
            android.util.Log.i("YtCast", "link screen drawn")
            // YouTube's codes last a few minutes: a fresh one before this one runs out
            delay(4 * 60_000L)
        }
        attempt++
    }

    // (round 52: on the OS keyline, the steps at the left and the code large in a card of its own at
    // the right, where the eye goes; a key hint at the foot as on every OS page)
    Box(Modifier.fillMaxSize()) {
        YtBackground()
        // Neon Tokyo OS: the sheets' own title and top keyline, as Connect your phone and the room
        // have them (round 53: an eyebrow, a heavier 38 sp title and a block starting lower)
        val os = com.lumera.app.os.NeonOs.active
        Row(
            Modifier.fillMaxSize().padding(start = com.lumera.app.launcher.Side, end = com.lumera.app.launcher.Side, top = if (os) 40.dp else 52.dp, bottom = 30.dp),
            verticalAlignment = if (os) Alignment.Top else Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                if (os) {
                    com.lumera.app.launcher.OsSheetTitle("Link with TV code")
                    Spacer(Modifier.height(20.dp))
                } else {
                    Text("YOUR PHONE", style = YtType.eyebrow(13.sp))
                    Spacer(Modifier.height(4.dp))
                    Text("Link with TV code", style = YtType.display(38.sp))
                    Spacer(Modifier.height(22.dp))
                }
                Step(1, "Open the YouTube app on your phone")
                Step(2, "Tap your picture, then Settings › Watch on TV")
                Step(3, "Tap Link with TV code and enter this code")
                Spacer(Modifier.height(20.dp))
                Text(
                    phone?.let { "$it is connected. Tap Cast in the YouTube app to play here." }
                        ?: "Once linked, the phone lists $name under Cast, at home or away. On the same Wi-Fi it\u2019s there without a code.",
                    style = Yt.body(15.sp, if (phone != null) Yt.Text else Yt.Muted).copy(lineHeight = 21.sp)
                )
                problem?.let { Text(it, style = Yt.body(14.sp, Yt.Sun), modifier = Modifier.padding(top = 12.dp)) }
            }
            Spacer(Modifier.width(40.dp))
            Column(
                Modifier
                    .padding(top = if (os) 56.dp else 0.dp)
                    .width(if (os) 500.dp else 400.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .border(1.dp, Yt.Line, RoundedCornerShape(26.dp))
                    .padding(horizontal = 28.dp, vertical = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("TV CODE", style = YtType.eyebrow(12.sp))
                Spacer(Modifier.height(18.dp))
                Box(Modifier.height(if (os) 84.dp else 132.dp), contentAlignment = Alignment.Center) {
                    AnimatedContent(code, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, label = "tvcode") { c ->
                        if (c == null) { if (os) CodeComing(12, 30.dp, 5.dp, by = 4) else NeonSpinner() } else LinkCodeTiles(c)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    if (code == null) "Getting a code from YouTube\u2026" else "A new code comes by itself every few minutes",
                    style = Yt.body(13.sp, Yt.Muted)
                )
            }
        }
        if (os) {
            // (the OS's own foot hint, on the sheets' baseline)
            Box(Modifier.align(Alignment.BottomStart).padding(start = com.lumera.app.launcher.Side, bottom = 24.dp)) {
                com.lumera.app.launcher.SheetHint("Back", "Close")
            }
        } else Row(
            Modifier.align(Alignment.BottomStart).padding(start = com.lumera.app.launcher.Side, bottom = 30.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                Text("Back", style = Yt.body(11.sp, Color.White.copy(alpha = 0.9f), FontWeight.Medium))
            }
            Spacer(Modifier.width(8.dp))
            Text("Close", style = Yt.body(13.sp, Color.White.copy(alpha = 0.8f)))
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    // Neon Tokyo OS: the OS's own numbered step (its badge and step type), as every sheet has it
    if (com.lumera.app.os.NeonOs.active) { com.lumera.app.launcher.OsStep(n, text, Modifier.padding(vertical = 6.dp)); return }
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).background(Color.White.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
            Text("$n", style = Yt.body(14.sp, Color.White, FontWeight.Bold))
        }
        Spacer(Modifier.width(14.dp))
        Text(text, style = Yt.body(17.sp, Yt.Text))
    }
}

/** The code, one neon tile per letter, dropping in one after the other. */
/** Neon Tokyo OS: a code on its way: its [count] tiles, empty, where the letters will drop in. */
@Composable
private fun CodeComing(count: Int, wide: androidx.compose.ui.unit.Dp, gap: androidx.compose.ui.unit.Dp, by: Int = count) {
    val breath = com.lumera.app.os.rememberOsBreath()
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        repeat((count + by - 1) / by) { Row(horizontalArrangement = Arrangement.spacedBy(gap)) { repeat(by) { Box(Modifier.size(width = wide, height = 54.dp).osGhost(breath, 10.dp)) } } }
    }
}

@Composable
private fun CodeTiles(code: String, room: androidx.compose.ui.unit.Dp? = null) {
    // (Neon Tokyo OS: as large as the card has [room] for: eight letters, or nine in threes)
    val letters = code.count { it != '-' && it != ' ' }.coerceAtLeast(1)
    val tile = if (room == null) 38.dp else ((room - 6.dp * (code.length - 1) - 16.dp * (code.length - letters)) / letters).coerceIn(24.dp, 42.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        // Google's codes are up to 11 characters (ABC-DEF-GHI): sized so all fit beside the QR
        code.forEachIndexed { i, ch ->
            val drop = remember(code) { Animatable(0f) }
            LaunchedEffect(code) { delay(i * 70L); drop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 300f)) }
            if (ch == '-' || ch == ' ') {
                Text("–", style = YtType.display(if (room == null) 30.sp else 22.sp), modifier = Modifier.padding(horizontal = 2.dp).graphicsLayer { alpha = drop.value })
            } else {
                Box(
                    Modifier
                        .size(width = tile, height = 54.dp)
                        .graphicsLayer { alpha = drop.value.coerceIn(0f, 1f); translationY = -30.dp.toPx() * (1 - drop.value) }
                        .clip(RoundedCornerShape(10.dp))
                        .background(Yt.Panel)
                        .border(1.dp, Yt.Line, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(ch.toString(), style = YtType.display(28.sp))
                }
            }
        }
    }
}

/**
 * The code, one tile per letter, dropping in one after the other: three groups of four on one line
 * (two lines of six read as two codes; whole-OS critic rounds 57 and 58).
 */
@Composable
private fun LinkCodeTiles(code: String) {
    val groups = code.filterNot { it == ' ' || it == '-' }.chunked(4)
    var at = 0
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // (never more on a line than the card has room for, should YouTube make them longer)
        groups.chunked(3).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                line.forEach { group ->
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        group.forEach { ch ->
                            val i = at++
                            val drop = remember(code) { Animatable(0f) }
                            LaunchedEffect(code) { delay(i * 70L); drop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 300f)) }
                            Box(
                                Modifier
                                    .size(width = 30.dp, height = 54.dp)
                                    .graphicsLayer { alpha = drop.value.coerceIn(0f, 1f); translationY = -30.dp.toPx() * (1 - drop.value) }
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Yt.Panel)
                                    .border(1.dp, Yt.Line, RoundedCornerShape(9.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(ch.toString(), style = YtType.display(32.sp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanLine(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "scan")
    val y by t.animateFloat(0.05f, 0.95f, infiniteRepeatable(tween(2200, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "y")
    Canvas(modifier.graphicsLayer()) {
        val yy = size.height * y
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.22f), Color.Transparent), yy - 24f, yy + 24f), Offset(0f, yy - 24f), androidx.compose.ui.geometry.Size(size.width, 48f))
    }
}

/**
 * A small now-playing pill over the tabs while music plays, so the music is one press away. Neon Tokyo
 * OS: it tells what song came on, for five seconds, and goes: the way to it is the sleeve in the
 * page's head (one mark for what plays, not three: looks critic round 66).
 */
@Composable
fun MiniPlayer(modifier: Modifier = Modifier, onOpen: (YtScreen) -> Unit) {
    val now by YtPlayback.state.collectAsState()
    val context = LocalContext.current
    val player = YtPlayback.playerOrNull
    var playing by remember(player) { mutableStateOf(player?.isPlaying == true) }
    DisposableEffect(player) {
        val l = object : Player.Listener { override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying } }
        player?.addListener(l)
        onDispose { player?.removeListener(l) }
    }
    val v = now.video
    // (Neon Tokyo OS: the first few times, what holding the remote's Play/Pause does, on the bar's
    // own second line for a moment)
    var tip by remember { mutableStateOf(false) }
    val tabsShown = LocalTabsShown.current
    if (com.lumera.app.os.NeonOs.active) androidx.compose.runtime.LaunchedEffect(v != null && now.music && tabsShown) {
        tip = false
        val settings = com.lumera.app.youtube.YtSettings.get(context)
        if (v == null || !now.music || !tabsShown || settings.playHoldKnown || settings.playHoldHints >= 3) return@LaunchedEffect
        kotlinx.coroutines.delay(2_500)
        settings.playHoldHints++
        tip = true
        kotlinx.coroutines.delay(8_000)
        tip = false
    }
    val os = com.lumera.app.os.NeonOs.active
    var fresh by remember { mutableStateOf(!os) }
    var told by remember { mutableStateOf<String?>(null) }
    if (os) androidx.compose.runtime.LaunchedEffect(v?.id.takeIf { now.music }, tabsShown) {
        // (once a song: each Back from a page told it again; code critic round 65)
        fresh = false
        if (!tabsShown || !now.music || v == null || v.id == told) return@LaunchedEffect
        kotlinx.coroutines.delay(400)
        fresh = true
        kotlinx.coroutines.delay(5_000)
        fresh = false
        told = v.id
    }
    AnimatedVisibility(v != null && now.music && (fresh || tip), modifier = modifier, enter = fadeIn() + slideInHorizontally { it / 2 }, exit = fadeOut()) {
        var focused by remember { mutableStateOf(false) }
        val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "mini")
        Row(
            Modifier
                .graphicsLayer { val s = 1f + 0.05f * f; scaleX = s; scaleY = s }
                .clip(RoundedCornerShape(36.dp))
                .background(Yt.Panel)
                .border(1.5.dp, Color.White.copy(alpha = 0.12f + 0.88f * f), RoundedCornerShape(36.dp))
                .onFocusChanged { focused = it.isFocused }
                .then(if (os) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, indication = null) { onOpen(YtScreen.NowPlaying) })
                .padding(8.dp)
                .width(320.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                AsyncImage((if (os) v?.let { com.lumera.app.youtube.CoverArt.known(it) } else null) ?: "https://i.ytimg.com/vi/${v?.id}/mqdefault.jpg", null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.size(48.dp).clip(CircleShape))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                CutText(now.title, style = Yt.body(14.sp, Yt.Text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (tip) Text("Hold Play/Pause to open", style = Yt.body(12.sp, Yt.Text, FontWeight.Medium), maxLines = 1)
                else Text(now.channel, style = Yt.body(12.sp, Yt.Muted), maxLines = 1)
            }
            QueueBadge(now.queued, Modifier.padding(end = 8.dp))
            // (no button in the OS, so no button's mark)
            if (!os) Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Yt.Text, modifier = Modifier.padding(end = 10.dp).size(26.dp))
        }
    }
}
