@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.lumera.app.livetv

import androidx.compose.material.icons.rounded.SportsHockey
import com.lumera.app.os.osPress
import com.lumera.app.os.osLabelSpaced
import com.lumera.app.os.osPageHead
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FiberSmartRecord
import androidx.compose.material.icons.rounded.ArrowLeft
import androidx.compose.material.icons.rounded.ArrowRight
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.MoreTime
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.outlined.NotificationAdd
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.lumera.app.data.model.ProfileEntity
import com.lumera.app.remote_input.ServerInfo
import com.lumera.app.ui.components.NeonPalette
import com.lumera.app.ui.components.NeonText
import com.lumera.app.ui.components.NeonType
import com.lumera.app.ui.motion.osTopFade
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import com.lumera.app.ui.motion.osBottomFade
import com.lumera.app.ui.motion.osMoreBelow
import com.lumera.app.ui.motion.osMoreAbove
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import androidx.compose.foundation.relocation.bringIntoViewRequester
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val FAVOURITES = "\u0000fav"
private const val ALL = "\u0000all"
private const val SEARCH = "\u0000search"
private const val POPULAR = "\u0000popular"
private const val LIST = "\u0000list:"
private const val SPORT = "\u0000sport:"

/** How long the focus rests on a group before the channel list follows it. */
private const val GROUP_SETTLE_MS = 180L

/**
 * Live TV: the household's IPTV channels in their groups, with each profile's favourites first.
 * The groups are on the left and the selection follows the focus, so moving down the groups
 * shows each one's channels at once; holding OK on a channel makes it a favourite, and holding
 * it on a group hides that group for this profile.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LiveTvScreen(
    currentProfile: ProfileEntity?,
    entryRequester: FocusRequester,
    drawerRequester: FocusRequester,
    /** Neon Tokyo OS on the box: plays a recording (its file's address) in the film player. */
    onPlayRecording: ((String) -> Unit)? = null,
    /** Neon Tokyo OS: opens the page of the film or series a programme is. */
    onOpenTitle: ((com.lumera.app.data.tmdb.TmdbTitleHit) -> Unit)? = null
) {
    val context = LocalContext.current
    // Neon Tokyo OS on the box: recordings kept to its storage (and those set for later going again)
    val recordable = com.lumera.app.BuildConfig.NEON_OS && onPlayRecording != null
    // (off the main thread: the kept list from prefs, gson and a look at every file, speed round 12;
    // the app reads it at its start too, so this is most often nothing)
    LaunchedEffect(recordable) { if (recordable) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { LiveRecordings.init(context) } }
    // (a followed programme's coming airings set as each guide comes in)
    val followGuide = seenGuide()
    val followState by LiveTv.state.collectAsState()
    LaunchedEffect(recordable, followGuide, followState) {
        if (!recordable || followGuide.isEmpty()) return@LaunchedEffect
        val ready = followState as? LiveTv.State.Ready ?: return@LaunchedEffect
        withContext(Dispatchers.Default) { LiveRecordings.keepFollowed(context, ready.index.channels, followGuide) }
    }
    // (a followed team's coming matches get their reminders as each guide comes in)
    LaunchedEffect(followGuide, followState) {
        if (!com.lumera.app.os.NeonOs.active || followGuide.isEmpty()) return@LaunchedEffect
        OsTeams.load(context)
        if (OsTeams.followed.isEmpty()) return@LaunchedEffect
        val ready = followState as? LiveTv.State.Ready ?: return@LaunchedEffect
        val teams = OsTeams.followed
        val found = withContext(Dispatchers.Default) { OsTeams.matches(ready.index.channels, followGuide, System.currentTimeMillis(), teams) }
        val n = OsTeams.remind(found)
        if (n > 0) android.util.Log.i("NeonLive", "teams: $n reminders from the guide")
    }
    // (and a team recorded has its coming matches set as each guide comes in)
    LaunchedEffect(recordable, followGuide, followState) {
        if (!com.lumera.app.os.NeonOs.active || !recordable || followGuide.isEmpty()) return@LaunchedEffect
        OsTeams.load(context)
        if (OsTeams.recorded.isEmpty()) return@LaunchedEffect
        val ready = followState as? LiveTv.State.Ready ?: return@LaunchedEffect
        val n = withContext(Dispatchers.Default) { OsTeams.recordAll(context, ready.index.channels, followGuide, System.currentTimeMillis()) }
        if (n > 0) android.util.Log.i("NeonLive", "teams: $n recordings from the guide")
    }
    var recordingsOpen by remember { mutableStateOf(false) }
    var recordingMenu by remember { mutableStateOf<LiveRecordings.Recording?>(null) }
    val scope = rememberCoroutineScope()
    val profileId = currentProfile?.id ?: 0
    val state by LiveTv.state.collectAsState()
    val guide = followGuide

    var favourites by remember(profileId) { mutableStateOf(LiveTv.favourites(context, profileId)) }
    var hidden by remember(profileId) { mutableStateOf(LiveTv.hiddenGroups(context, profileId)) }
    var lists by remember(profileId) { mutableStateOf<Map<String, List<String>>>(LiveTv.lists(context, profileId)) }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var channelMenu by remember { mutableStateOf<IptvChannel?>(null) }
    // Neon Tokyo OS (the box): the channels picked for a multiview, and whether it is up
    val multiviewable = com.lumera.app.BuildConfig.NEON_OS
    var multiPicks by remember { mutableStateOf<List<IptvChannel>>(emptyList()) }
    var multiOpen by remember { mutableStateOf(false) }
    // (OS: the list the menu's channel was held in, for "Watch from the start" to play it among,
    // and that ask, which the player answers once it is up)
    var menuList by remember { mutableStateOf<List<IptvChannel>>(emptyList()) }
    var startOverNext by remember { mutableStateOf(false) }
    // (OS: "Earlier on" a channel: the channel whose past is listed, and the start of the programme
    // chosen there, which the player plays off the archive once it is up)
    var earlierMenu by remember { mutableStateOf<IptvChannel?>(null) }
    var replayNext by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    // (and the moment within it, for a match left midway)
    var replayTo by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var listMenu by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf<IptvChannel?>(null) }
    var showHidden by remember { mutableStateOf(false) }
    var group by remember(profileId) { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf<Pair<List<IptvChannel>, Int>?>(null) }
    // Counts the channels asked for from outside (Home, a phone): a player already up keeps to the
    // channel it was opened on, so another one asked for gets a player of its own
    var ask by remember { mutableIntStateOf(0) }
    var setup by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var lastPlayed by remember(profileId) { mutableStateOf(LiveTv.lastChannel(context, profileId)) }
    // OS: the channel just watched on the whole screen; back in the guide it plays on in the
    // guide's window with its sound until the focus moves to another channel ([playedAt]: when
    // the player closed, so the focus coming back to the row first clicked doesn't let it go)
    var playedOn by remember { mutableStateOf<String?>(null) }
    var playedAt by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // After the phone adds a service the button that had the focus is gone; the list takes it
    var focusList by remember { mutableStateOf(false) }
    // Neon Tokyo OS: the channel in focus, whose programme the guide shows large above the rows
    var guideFocus by remember { mutableStateOf<IptvChannel?>(null) }
    // Neon Tokyo OS: how far past now the guide's time line starts (Right / fast forward)
    var guideShift by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    // ...and the time looked at further along it, a programme lit where it stands ([guideRight])
    var guideLook by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var guideEnter by remember { mutableStateOf(false) }
    val osGuide = com.lumera.app.os.NeonOs.active
    // OS: the groups fold away while the focus is in the guide's rows, so the time line gets
    // their width, and unfold when it goes back to them (Left from the rows, or Back)
    var folded by remember { mutableStateOf(false) }
    var inGrid by remember { mutableStateOf(false) }
    val shownGroup = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    /** What stands over the page is put away for something asked for from outside. */
    fun clearPanels() {
        searching = false; menu = false; setup = false; multiOpen = false; startOverNext = false
        channelMenu = null; earlierMenu = null; listMenu = null; naming = null
        replayNext = 0L
        replayTo = 0L
    }
    /** Plays the channel at [at] in [among], asked for from outside; one that is on already stays on. */
    fun playAsked(among: List<IptvChannel>, at: Int, from: Long = 0L, to: Long = 0L) {
        clearPanels()
        if (from == 0L && playing != null && lastPlayed == among.getOrNull(at)?.id) return
        replayNext = from
        replayTo = to
        ask++
        playing = among to at
    }
    fun toGroups() {
        folded = false
        // Back on the group shown; were it scrolled out of the list, the one beside the row
        if (runCatching { shownGroup.requestFocus() }.isFailure) focusManager.moveFocus(FocusDirection.Left)
    }

    // Neon Tokyo OS: a programme the viewer asked to be reminded of, about to start, stands over
    // the guide; OK tunes to it, Back puts it away (the channel's own player shows it there)
    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            clock = System.currentTimeMillis()
            LiveReminders.sweep(clock)
        }
    }
    val due = if (osGuide && playing == null) LiveReminders.due(clock) else null
    // (whether the guide shows its hero and window now: the reminder stands in the window then)
    var guideHeroShown by remember { mutableStateOf(false) }
    LaunchedEffect(playedOn) { if (playedOn == null && com.lumera.app.os.NeonOs.box) LiveHandOver.drop() }
    LaunchedEffect(due) { if (due != null) android.util.Log.i("NeonLive", "reminder due: ${due.title}") }
    var eatKeyUp by remember { mutableStateOf(-1) }

    // Looked at again while the page stands: the box keeps the app for days, and a guide read once
    // ended a day on. A page opened before the network was up asks again as it comes
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            var tries = 0
            while (true) {
                val offline = !com.lumera.app.data.Online.connected(context)
                LiveTv.load(context)
                if (offline) do delay(5_000) while (!com.lumera.app.data.Online.connected(context))
                else {
                    // (no channels came: again in half a minute, then further apart, not in half an
                    // hour; a list too big for the memory only fills it again)
                    val failed = (LiveTv.state.value as? LiveTv.State.Failed)?.let { !it.message.startsWith(LiveTv.TOO_BIG) } == true
                    delay(if (failed) (30_000L shl tries.coerceAtMost(4)).coerceAtMost(5 * 60_000L) else 30 * 60_000L)
                    tries = if (failed) tries + 1 else 0
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            // Behind the full screen player the list waits; it catches up when the player closes
            if (playing == null) now = System.currentTimeMillis()
        }
    }

    BackHandler {
        // OS: Back from the guide's rows goes to the groups first, and from there to the menu
        if (osGuide && inGrid) toGroups() else drawerRequester.requestFocus()
    }

    val isTopNav = currentProfile?.navPosition == "top"
    val startPadding = if (isTopNav) 50.dp else 120.dp
    // (OS: 28 dp, on the title-safe line, so the guide has its sixth row, critic film round 17)
    val topPadding = if (isTopNav) 96.dp else if (osGuide) 28.dp else 36.dp

    Box(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { e ->
                val code = e.nativeKeyEvent.keyCode
                if (e.type == KeyEventType.KeyUp && code == eatKeyUp) {
                    eatKeyUp = -1
                    return@onPreviewKeyEvent true
                }
                val r = due ?: return@onPreviewKeyEvent false
                if (e.type != KeyEventType.KeyDown || e.nativeKeyEvent.repeatCount != 0) return@onPreviewKeyEvent false
                when (code) {
                    // (Play/Pause tunes to it; OK stays with the guide's rows, as the reminder is a
                    // notice beside them and not a focus: holding OK, it tuned the reminder's
                    // channel when OK was meant for another, critic film round 24)
                    android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, android.view.KeyEvent.KEYCODE_MEDIA_PLAY -> {
                        val all = (state as? LiveTv.State.Ready)?.channels.orEmpty()
                        val at = all.indexOfFirst { it.id == r.channelId }
                        LiveReminders.dismiss(r)
                        eatKeyUp = code
                        if (at >= 0) {
                            android.util.Log.i("NeonLive", "reminder: tune ${all[at].name}")
                            playing = all to at
                        }
                        true
                    }
                    android.view.KeyEvent.KEYCODE_BACK -> {
                        LiveReminders.dismiss(r)
                        eatKeyUp = code
                        true
                    }
                    else -> false
                }
            }
    ) {
        // (asked here, not in the wait itself: its shortest time ended with it, and the ring only flashed)
        val tuning = com.lumera.app.os.rememberOsWait(state == LiveTv.State.Loading, after = 350L)
        when (val s = if (osGuide && tuning) LiveTv.State.Loading else state) {
            LiveTv.State.Empty -> Invite(
                eyebrow = "LIVE TV",
                headline = "Add your IPTV service",
                body = "Scan a code with your phone and type your Xtream login or playlist link there. Your favourite channels then wait for you here, in their own groups.",
                action = "Add with my phone",
                entryRequester = entryRequester,
                onAction = { setup = true }
            )
            LiveTv.State.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val progress by LiveTv.progress.collectAsState()
                // (the OS: the list kept from last time is read in a moment, and then this page never shows)
                if (!osGuide || tuning) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = NeonPalette.Magenta, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(18.dp))
                    NeonText("Tuning in the channels", style = NeonType.headline(24.sp))
                    Spacer(Modifier.height(8.dp))
                    // A big provider's list takes a while; this shows it is still coming in
                    Text(progress?.let { "$it…" } ?: " ", color = if (osGuide) Color.White.copy(alpha = 0.7f) else NeonPalette.Lilac, fontSize = 15.sp)
                }
                // Somewhere for the focus to rest while the list loads
                Box(Modifier.size(1.dp).focusRequester(entryRequester).focusable())
            }
            is LiveTv.State.Failed -> if (s.channels.isEmpty()) {
                Invite(
                    eyebrow = "LIVE TV",
                    headline = "The channels did not load",
                    body = s.message + ". Try again, or add the service anew if its login has changed.",
                    action = "Try again",
                    secondary = "Change service",
                    entryRequester = entryRequester,
                    onAction = { scope.launch { LiveTv.load(context, force = true) } },
                    onSecondary = { setup = true }
                )
            } else Unit
            is LiveTv.State.Ready -> Unit
        }

        // Worked out off the main thread when the list loads: a big provider's list froze the TV here
        val index = when (val s = state) {
            is LiveTv.State.Ready -> s.index
            is LiveTv.State.Failed -> s.index
            else -> ChannelIndex.EMPTY
        }
        // Rebuilt every ten minutes, so a match that has started moves to the top; off the main thread too
        val sports by produceState<Map<String, List<IptvChannel>>>(emptyMap(), index, guide, now / 600_000) {
            value = withContext(Dispatchers.Default) { index.sports(guide, System.currentTimeMillis()) }
        }
        val channels = index.channels
        if (channels.isNotEmpty()) {
            val byId = index.byId
            val groups = index.groups
            val favouriteChannels = remember(favourites, byId) { favourites.mapNotNull { byId[it] } }
            val favouriteSet = remember(favourites) { favourites.toHashSet() }
            val listCounts = remember(lists, byId) { lists.mapValues { (_, ids) -> ids.count { it in byId } } }
            val shownGroups = remember(groups, hidden) { groups.filter { it !in hidden } }
            val hiddenGroups = remember(groups, hidden) { groups.filter { it in hidden } }
            val shownCount = remember(index, hidden) { channels.count { it.group !in hidden } }
            val popular = index.popular
            val searchable = index.searchable
            val selected = group ?: if (favouriteChannels.isNotEmpty()) FAVOURITES else ALL
            // The list follows the group once the focus rests on it: running down the groups of a
            // big provider built a whole page of channel rows, logos and all, on every step
            var shown by remember(profileId) { mutableStateOf(selected) }
            LaunchedEffect(selected) {
                if (shown != selected) {
                    delay(GROUP_SETTLE_MS)
                    shown = selected
                }
            }
            // Worked out off the main thread: All channels or a search runs down tens of thousands
            // of channels. The last list stays up until the next one is ready, so nothing blinks.
            fun quick(pick: String): List<IptvChannel>? = when {
                pick == FAVOURITES -> favouriteChannels
                pick == POPULAR -> popular
                pick.startsWith(LIST) -> lists[pick.removePrefix(LIST)].orEmpty().mapNotNull { byId[it] }
                pick.startsWith(SPORT) -> sports[pick.removePrefix(SPORT)].orEmpty()
                pick == ALL -> channels.takeIf { hidden.isEmpty() }
                pick != SEARCH -> index.byGroup[pick].orEmpty()
                else -> null
            }
            // (OS: the household's own team leads All channels and Favourites while it plays, OsMyTeam.
            // Third: the same channels by their numbers, which channel up and down go by)
            fun led(pick: String) = osGuide && (pick == ALL || pick == FAVOURITES)
            fun ledBy(pick: String, all: List<IptvChannel>, first: List<String>) = Triple(pick, if (led(pick)) OsMyTeam.lead(all, first) else all, all)
            val made by produceState(remember(profileId) { quick(shown)?.let { ledBy(shown, it, OsMyTeam.led) } ?: Triple("", emptyList<IptvChannel>(), emptyList<IptvChannel>()) }, shown, index, favouriteChannels, lists, query, sports, hidden, OsTeams.followed) {
                val pick = shown
                val ready = quick(pick) ?: withContext(Dispatchers.Default) {
                    if (pick == ALL) channels.filter { it.group !in hidden }
                    else {
                        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
                        if (words.isEmpty()) emptyList()
                        else channels.filterIndexed { i, _ -> words.all { it in searchable[i] } }.take(400)
                    }
                }
                if (!led(pick)) {
                    value = ledBy(pick, ready, emptyList())
                    return@produceState
                }
                if (value.first != pick) value = ledBy(pick, ready, OsMyTeam.led)
                // (from the whole list, so a match is found whichever group is open)
                if (guide.isEmpty()) return@produceState
                val first = withContext(Dispatchers.Default) {
                    OsMyTeam.on(ready, guide, System.currentTimeMillis(), OsMyTeam.mine(context)).take(OsMyTeam.MOST).map { it.id }
                }
                if (first != OsMyTeam.led) android.util.Log.i("NeonGuide", "your team leads: ${first.mapNotNull { byId[it]?.name }}")
                OsMyTeam.led = first
                value = ledBy(pick, ready, first)
            }
            val list = made.second
            val byNumber = made.third
            val teamRows = remember(list, byNumber) { if (list === byNumber) emptySet() else OsMyTeam.led.toHashSet() }
            // "No channels" only once the list for the group shown has been worked out
            val listReady = made.first == shown
            // OS: the screen never opens on an empty page. With no favourites (or the guide asked
            // for) coming in from the menu lands on All channels, not on Favourites
            val entryOnAll = osGuide && (favouriteChannels.isEmpty() || guideEnter)
            // OS: the groups fold while the focus is in the rows (read in layout and drawing only,
            // so the screen is not composed again on every frame of it)
            val rail = animateFloatAsState(if (osGuide && folded && list.isNotEmpty()) 0f else 1f, tween(250), label = "groups")
            val counts = index.counts
            // A channel picked on Neon Home: played at once, among the favourites when it is one
            val wanted by LiveTv.wanted.collectAsState()
            LaunchedEffect(wanted, byId) {
                val asked = wanted ?: return@LaunchedEffect
                // The guide itself, its first channel in focus (the CI's OS pass opens it so)
                if (asked == LiveTv.GUIDE) {
                    LiveTv.want(null)
                    clearPanels()
                    playing = null
                    group = ALL
                    guideEnter = true
                    return@LaunchedEffect
                }
                if (asked.startsWith(LiveTv.MATCH_PREFIX)) {
                    // A game from Neon Home's Today row: the channel whose guide shows it, on now or
                    // soonest; with none, the hockey channels to pick from
                    val names = asked.removePrefix(LiveTv.MATCH_PREFIX).split('|').map { it.lowercase() }.filter { it.length >= 3 }
                    val at = System.currentTimeMillis()
                    val found = withContext(Dispatchers.Default) {
                        channels.mapNotNull { channel ->
                            val shows = guide[channel.epgId] ?: return@mapNotNull null
                            val game = shows.filter { p -> p.stop > at && p.start < at + 6 * 60 * 60_000L && names.count { it in p.title.lowercase() }.let { n -> n >= 2 || (n >= 1 && with(SportChannels) { SportChannels.hockey.matches(p.title) }) } }
                                .minByOrNull { it.start } ?: return@mapNotNull null
                            Triple(channel, game.start, names.count { it in game.title.lowercase() })
                        }.sortedWith(compareByDescending<Triple<IptvChannel, Long, Int>> { it.third }.thenBy { it.second }).firstOrNull()?.first
                    }
                    if (found != null) playAsked(listOf(found), 0)
                    else {
                        // (to pick from: not behind the channel that was on)
                        clearPanels()
                        playing = null
                        group = SPORT + SportChannels.hockey.key
                        focusList = true
                    }
                    LiveTv.want(null)
                    return@LaunchedEffect
                }
                val channel = byId[asked]
                if (channel == null) {
                    // (gone from the service: left waiting, asking for it again did nothing at all)
                    if (byId.isNotEmpty()) LiveTv.want(null)
                    return@LaunchedEffect
                }
                // (OS: one not among the favourites plays among all the channels, so its banner
                // counts them and Up and Down change channel, as one tuned from the guide: tuned
                // from the film home's On TV now it stood alone, "OK Start over" and the clock,
                // critic film rounds 39-40)
                val among = favouriteChannels.takeIf { channel in it }
                    ?: channels.takeIf { osGuide && channel in it }
                    ?: listOf(channel)
                playAsked(among, among.indexOf(channel), from = LiveTv.wantedFrom(), to = LiveTv.wantedTo())
                LiveTv.want(null)
            }
            LaunchedEffect(focusList) {
                if (!focusList) return@LaunchedEffect
                delay(150)
                runCatching { entryRequester.requestFocus() }
                focusList = false
            }

            Row(
                Modifier
                    .fillMaxSize()
                    // Under the full screen player the list is not drawn at all (its focus and
                    // place are kept): on a TV's graphics chip it was a whole screen of rows,
                    // logos and gradients drawn again under every frame of the picture
                    .graphicsLayer { alpha = if (playing != null) 0f else 1f }
                    .padding(start = startPadding, top = topPadding, end = 48.dp)
            ) {
                // Groups. OS: they fold to nothing while the focus is in the guide's rows; inside
                // they keep their width and are cut and faded, so no name is squeezed on the way
                Column(
                    (if (osGuide) Modifier
                        .graphicsLayer {
                            alpha = rail.value
                            clip = rail.value < 1f
                        }
                        .layout { measurable, constraints ->
                            val full = 250.dp.roundToPx()
                            val placeable = measurable.measure(constraints.copy(minWidth = full, maxWidth = full))
                            // The gap to the channels folds with them
                            layout(((full + 18.dp.roundToPx()) * rail.value).roundToInt(), placeable.height) {
                                placeable.placeRelative(0, 0)
                            }
                        }
                    else Modifier.width(250.dp)).fillMaxHeight()
                ) {
                    NeonText("LIVE TV", style = NeonType.eyebrow(13.sp).osLabelSpaced(3f).let { if (osGuide) it.osPageHead() else it })
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if ((state as? LiveTv.State.Ready)?.refreshing == true) "Updating the channels…" else "${channels.size} channels",
                        color = if (osGuide) Color.White.copy(alpha = 0.7f) else NeonPalette.Lilac,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(14.dp))
                    val groupState = rememberLazyListState()
                    LazyColumn(
                        state = groupState,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(bottom = 40.dp, end = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            // OS: scrolled, the groups melt under the count instead of being cut hard
                            .osTopFade(30.dp, clear = 0.15f) { groupState.firstVisibleItemIndex > 0 || groupState.firstVisibleItemScrollOffset > 0 }
                            .then(if (osGuide) Modifier.onFocusChanged { if (it.hasFocus) folded = false } else Modifier)
                    ) {
                        item(key = SEARCH) {
                            GroupItem(
                                // OS: a real search glyph at icon size before the words (the ⌕ sat small)
                                if (osGuide) (if (query.isBlank()) "Search channels" else "“$query”")
                                else if (query.isBlank()) "⌕  Search channels" else "⌕  “$query”",
                                null, selected == SEARCH,
                                onFocus = { group = SEARCH },
                                onClick = { searching = true },
                                glyph = osGuide,
                                shownRequester = shownGroup
                            )
                        }
                        item(key = FAVOURITES) {
                            GroupItem(
                                "★  Favourites", favouriteChannels.size, selected == FAVOURITES,
                                modifier = if (entryOnAll) Modifier else Modifier.focusRequester(entryRequester),
                                onFocus = { group = FAVOURITES },
                                shownRequester = shownGroup
                            )
                        }
                        // (the box's recordings: OK opens them, the channels beside stay as they are)
                        if (recordable && LiveRecordings.list.isNotEmpty()) item(key = "recordings") {
                            GroupItem(
                                "●  Recordings", LiveRecordings.list.size, false,
                                onClick = { recordingsOpen = true }
                            )
                        }
                        items(lists.keys.toList(), key = { "l:$it" }) { name ->
                            GroupItem(
                                "✦  $name", listCounts[name] ?: 0, selected == LIST + name,
                                onFocus = { group = LIST + name },
                                onHold = { listMenu = name },
                                shownRequester = shownGroup
                            )
                        }
                        if (popular.size >= 2) item(key = POPULAR) {
                            GroupItem("Popular in Sweden", popular.size, selected == POPULAR, onFocus = { group = POPULAR }, shownRequester = shownGroup)
                        }
                        for (sport in SportChannels.all) {
                            val found = sports[sport.key].orEmpty()
                            if (found.isNotEmpty()) item(key = SPORT + sport.key) {
                                GroupItem(sport.title, found.size, selected == SPORT + sport.key, onFocus = { group = SPORT + sport.key }, shownRequester = shownGroup)
                            }
                        }
                        item(key = ALL) {
                            GroupItem(
                                "All channels", shownCount, selected == ALL,
                                modifier = if (entryOnAll) Modifier.focusRequester(entryRequester) else Modifier,
                                onFocus = { group = ALL },
                                shownRequester = shownGroup
                            )
                        }
                        items(shownGroups, key = { "g:$it" }) { name ->
                            GroupItem(
                                name, counts[name] ?: 0, selected == name,
                                shownRequester = shownGroup,
                                onFocus = { group = name },
                                onHold = {
                                    LiveTv.setGroupHidden(context, profileId, name, true)
                                    hidden = hidden + name
                                    group = ALL
                                }
                            )
                        }
                        if (hiddenGroups.isNotEmpty()) {
                            item(key = "hidden-toggle") {
                                GroupItem(
                                    if (showHidden) "Hide hidden groups" else "Hidden groups",
                                    hiddenGroups.size, false, dim = true,
                                    onClick = { showHidden = !showHidden }
                                )
                            }
                            if (showHidden) items(hiddenGroups, key = { "h:$it" }) { name ->
                                GroupItem(
                                    name, counts[name] ?: 0, selected == name, dim = true,
                                    shownRequester = shownGroup,
                                    onFocus = { group = name },
                                    onHold = {
                                        LiveTv.setGroupHidden(context, profileId, name, false)
                                        hidden = hidden - name
                                    }
                                )
                            }
                        }
                        item(key = "service") {
                            GroupItem(
                                "Service settings", null, false, dim = true,
                                modifier = Modifier.padding(top = 10.dp),
                                onClick = { menu = true }
                            )
                        }
                    }
                }

                // OS: the gap folds with the groups (it is in their width above)
                if (!osGuide) Spacer(Modifier.width(18.dp))

                // Channels
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    // The heading and hint name the group whose channels are shown; a reminder
                    // that is due stands at the line's far end (OS guide)
                    // (at the rows' foot on the right, over the last row's fade: at the head line's
                    // end it squeezed the group's name to "All c…", critic film round 30)
                    // (held while a menu is open, back on its Close: it stood out right of the
                    // open channel menu, its Watch and Close keys behind a modal, critic film
                    // round 31)
                    val menuUp = channelMenu != null || recordingsOpen || recordingMenu != null ||
                        earlierMenu != null || listMenu != null || naming != null || menu
                    val dueLine = if (osGuide && list.isNotEmpty() && !menuUp) due else null
                    Box(if (osGuide) Modifier.fillMaxWidth().height(28.dp) else Modifier.fillMaxWidth()) {
                    Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                    NeonText(
                        when {
                            shown == FAVOURITES -> "Favourites"
                            shown == ALL -> "All channels"
                            shown == POPULAR -> "Popular in Sweden"
                            shown == SEARCH -> if (query.isBlank()) "Search" else "“$query”"
                            shown.startsWith(LIST) -> shown.removePrefix(LIST)
                            shown.startsWith(SPORT) -> SportChannels.all.first { SPORT + it.key == shown }.title
                            else -> shown
                        },
                        // OS: the group's name a size under the programme's own, which leads the page (critic round 17)
                        style = NeonType.headline(if (osGuide) 21.sp else 28.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    // (OS: the keys stand on the time line they move, see OsGuideRuler: beside the
                    // group's name they were a fifth line packed into the head, whole-OS round 62)
                    }
                    }
                    // OS: the empty Favourites and Search pages say how to fill them in the line
                    // below; the hint under the heading said it again
                    val saidBelow = osGuide && list.isEmpty() && listReady &&
                        (selected == FAVOURITES || (selected == SEARCH && query.isBlank()))
                    val heroNow = osGuide && list.isNotEmpty()
                    SideEffect { guideHeroShown = heroNow }
                    if (osGuide && list.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        // (the board falls into place as the guide opens and with each group)
                        OsGuideHead(
                            { guideFocus }, list, guide, now, guideShift, guideLook,
                            quiet = folded && playing == null && !multiOpen,
                            playedOn = playedOn,
                            onLeft = { if (playing == null) playedOn = null }
                        )
                        OsGuideRuler(now, Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 4.dp), shift = guideShift, look = guideLook, keys = folded)
                    } else if (!saidBelow) Text(
                        when {
                            shown in index.groupSet -> "Hold OK on a channel to add it to a list · hold OK on a group to hide it"
                            shown.startsWith(LIST) -> "Hold OK on a channel to add or remove it · hold OK on the list to delete it"
                            shown == SEARCH -> "Press OK on Search to type, by name, in any language the provider uses"
                            shown.startsWith(SPORT) -> "Channels with a match on now come first, then the next match from the guide"
                            else -> "Hold OK on a channel to add it to Favourites or a list of your own"
                        },
                        color = if (osGuide) Color.White.copy(alpha = 0.7f) else NeonPalette.Lilac.copy(alpha = 0.8f),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
                    )
                    if (list.isEmpty() && listReady) {
                        Text(
                            when {
                                selected == FAVOURITES -> "No favourites yet. Hold OK on a channel to add it here."
                                selected == SEARCH && query.isBlank() -> "Press OK on Search channels and type a name."
                                selected == SEARCH -> "No channel is called anything like that."
                                else -> "No channels here."
                            },
                            color = if (osGuide) Color.White.copy(alpha = 0.7f) else NeonPalette.Lilac,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(top = 24.dp)
                        )
                    }
                    val listState = rememberLazyListState()
                    val firstRow = remember { FocusRequester() }
                    LaunchedEffect(made.first) { if (list.isNotEmpty()) listState.scrollToItem(0) }
                    // (your team's row came to the top as the guide opened: it is seen, not above the edge)
                    LaunchedEffect(teamRows) {
                        if (teamRows.isNotEmpty() && listState.firstVisibleItemIndex in 1..teamRows.size) listState.scrollToItem(0)
                    }
                    LaunchedEffect(guideEnter, made.first, list.size) {
                        if (!guideEnter || made.first != ALL || list.isEmpty()) return@LaunchedEffect
                        // After the menu's own focus on the screen (200 ms after it opens, on All
                        // channels then), which would take it off the rows and unfold the groups
                        if (osGuide) delay(320)
                        repeat(20) {
                            withFrameNanos { }
                            if (runCatching { firstRow.requestFocus() }.isSuccess) {
                                guideEnter = false
                                return@LaunchedEffect
                            }
                        }
                    }
                    // Right pressed before the list caught up with the group in focus: the list
                    // takes that group at once, and the focus goes to its first channel, never to
                    // a row of the old group that is about to go
                    var enterFresh by remember { mutableStateOf(false) }
                    // Back up in the groups before the list caught up: the focus stays there
                    LaunchedEffect(selected) { enterFresh = false }
                    LaunchedEffect(enterFresh, made.first) {
                        if (!enterFresh || made.first != shown) return@LaunchedEffect
                        repeat(10) {
                            withFrameNanos { }
                            if (runCatching { firstRow.requestFocus() }.isSuccess) {
                                enterFresh = false
                                return@LaunchedEffect
                            }
                        }
                        enterFresh = false
                    }
                    // OS: the row in focus stays second from the top and the guide moves under it,
                    // as a TV guide does; rows go by whole, so none stands cut off under the time line
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val bringSpec = if (osGuide) remember(density) { with(density) { GuidePivot((6.dp + GUIDE_ROW + GUIDE_ROW_GAP).toPx()) } }
                        else androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
                    // Each row's own requester, for the page keys: they scroll the guide to the row a page
                    // on and put the focus there (moving the focus a row at a time six times over lost
                    // rows not laid out yet: the first CI run landed three rows short)
                    val pageRequesters = remember(list) { HashMap<String, FocusRequester>() }
                    fun pageRequester(id: String) = pageRequesters.getOrPut(id) { FocusRequester() }
                    // (the row a page down landed on and how many rows it went: a page up from
                    // there goes back by as many, so the two keys undo each other; counted afresh
                    // the rows seen whole can be one fewer once the row in focus is second from the
                    // top, and channel up stopped a row short of the top)
                    var pageBack by remember(list) { mutableStateOf(-1 to 0) }
                    // OS: back from the whole screen after zapping, the focus goes to the channel
                    // that was playing (it plays on in the window), not the row first clicked
                    if (osGuide) LaunchedEffect(playedOn, playing == null) {
                        val id = playedOn ?: return@LaunchedEffect
                        if (playing != null || guideFocus?.id == id) return@LaunchedEffect
                        val at = list.indexOfFirst { it.id == id }
                        if (at < 0) return@LaunchedEffect
                        delay(80)
                        if (listState.layoutInfo.visibleItemsInfo.none { it.index == at }) listState.scrollToItem((at - 1).coerceAtLeast(0))
                        delay(40)
                        runCatching { pageRequester(id).requestFocus() }
                        android.util.Log.i("NeonLive", "back in the guide on ${list[at].name}")
                    }
                    // (a list of one country's channels does not say it on every row)
                    val plainNames = remember(list) { osGuide && OsChannelNames.oneCountry(list) }
                    // (a reminder that is due has a band of its own at the rows' foot: over them it
                    // hid the last row and its programme, whole-OS critic round 63)
                    val dueRoom by androidx.compose.animation.core.animateDpAsState(if (dueLine != null) 62.dp else 0.dp, androidx.compose.animation.core.tween(220), label = "dueRoom")
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides bringSpec) {
                        LazyColumn(
                            state = listState,
                            // Across from the groups lands on the top of the list, not on whichever row is level with the group
                            modifier = Modifier
                                .weight(1f)
                                // A row half gone under the time line fades out rather than stand cut off there
                                // (the list's top 3 dp kept clear once scrolled: a sliver of the row above stood
                                // under the time line, critic film round 5; the rows rest at one height, at the
                                // top as further down, where they stood 6 dp lower, critic film round 66)
                                .then(if (osGuide) Modifier.osTopFade(6.dp, clear = 0.5f) { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } else Modifier)
                                // ...and the rows going on below the screen's foot melt into it
                                .then(if (osGuide) Modifier.padding(bottom = dueRoom).osBottomFade(56.dp) { listState.canScrollForward } else Modifier)
                                .then(
                                    if (osGuide) Modifier
                                        .onFocusChanged {
                                            inGrid = it.hasFocus
                                            if (it.hasFocus) folded = true
                                        }
                                        .onPreviewKeyEvent { e ->
                                            // Back with the time line moved on brings it to now first, as a TV
                                            // guide's does (down and up both kept, so Back leaves nothing else)
                                            if (e.key == Key.Back && (guideShift > 0L || guideLook > now)) {
                                                if (e.type == KeyEventType.KeyUp) {
                                                    guideShift = 0L
                                                    guideLook = 0L
                                                    android.util.Log.i("NeonGuide", "now again")
                                                }
                                                return@onPreviewKeyEvent true
                                            }
                                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                            when (e.key) {
                                                // Neon Tokyo OS: Right moves the time line an hour later, up to twenty;
                                                // Left back towards now first (critic round 1: no way to see what is on
                                                // later, and the "›" cells at the rows' ends had no job). Fast forward
                                                // and rewind go two hours at a time (critic film round 5)
                                                Key.DirectionRight -> {
                                                    // (the next programme lights where it stands, and the line moves
                                                    // on only when that is past its end, critic film round 69)
                                                    val (to, look) = guideRight(guide[guideFocus?.epgId].orEmpty(), System.currentTimeMillis(), guideShift, guideLook, guideSpan)
                                                    if (to != guideShift) android.util.Log.i("NeonGuide", "later: +${to / 3_600_000L} h")
                                                    else if (look != guideLook) android.util.Log.i("NeonGuide", "next: ${hhmm(look)}")
                                                    guideShift = to
                                                    guideLook = look
                                                    true
                                                }
                                                Key.MediaFastForward -> {
                                                    if (guideShift < GUIDE_SHIFT_MAX) {
                                                        guideShift = (guideShift + 2 * GUIDE_SHIFT_STEP).coerceAtMost(GUIDE_SHIFT_MAX)
                                                        guideLook = guideOnto(guide[guideFocus?.epgId].orEmpty(), System.currentTimeMillis(), guideShift, guideSpan)
                                                        android.util.Log.i("NeonGuide", "later: +${guideShift / 3_600_000L} h")
                                                    }
                                                    true
                                                }
                                                Key.MediaRewind -> {
                                                    guideShift = (guideShift - 2 * GUIDE_SHIFT_STEP).coerceAtLeast(0L)
                                                    guideLook = guideOnto(guide[guideFocus?.epgId].orEmpty(), System.currentTimeMillis(), guideShift, guideSpan)
                                                    true
                                                }
                                                // Channel up and down (and page keys) turn the guide a page, six
                                                // channels, at a time
                                                Key.ChannelDown, Key.PageDown, Key.ChannelUp, Key.PageUp -> {
                                                    val down = e.key == Key.ChannelDown || e.key == Key.PageDown
                                                    val at = list.indexOfFirst { it.id == guideFocus?.id }.coerceAtLeast(0)
                                                    // (a page is the rows seen whole, so none is skipped unseen, round 6)
                                                    val info = listState.layoutInfo
                                                    val page = info.visibleItemsInfo.count { it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset }
                                                        .takeIf { it > 1 } ?: GUIDE_PAGE
                                                    val step = if (!down && pageBack.first == at && pageBack.second > 0) pageBack.second else page
                                                    val target = (if (down) at + step else at - step).coerceIn(0, list.lastIndex.coerceAtLeast(0))
                                                    pageBack = if (down) target to (target - at) else -1 to 0
                                                    if (target != at && list.isNotEmpty()) scope.launch {
                                                        // (second from the top, where the guide keeps the row in focus)
                                                        listState.scrollToItem((target - 1).coerceAtLeast(0))
                                                        withFrameNanos { }
                                                        runCatching { pageRequester(list[target].id).requestFocus() }
                                                        android.util.Log.i("NeonGuide", "page ${if (down) "down" else "up"}: ${list[target].name}")
                                                    }
                                                    true
                                                }
                                                // The groups are folded away beside the rows: Left goes back to them
                                                Key.DirectionLeft -> {
                                                    val back = guideLeft(guide[guideFocus?.epgId].orEmpty(), System.currentTimeMillis(), guideShift, guideLook)
                                                    if (back == null) { guideLook = 0L; toGroups() } else {
                                                        if (back.first != guideShift) android.util.Log.i("NeonGuide", "earlier: +${back.first / 3_600_000L} h")
                                                        guideShift = back.first
                                                        guideLook = back.second
                                                    }
                                                    true
                                                }
                                                // ...and the top and the end of the guide are walls, not a way into
                                                // them (with the menu on top, Up from the first row goes to it)
                                                Key.DirectionUp -> {
                                                    val top = guideFocus?.id == list.firstOrNull()?.id
                                                    if (top && isTopNav) runCatching { drawerRequester.requestFocus() }
                                                    top
                                                }
                                                Key.DirectionDown -> guideFocus?.id == list.lastOrNull()?.id
                                                else -> false
                                            }
                                        }
                                    else Modifier
                                )
                                .focusProperties {
                                    enter = {
                                        when {
                                            shown != selected -> {
                                                shown = selected
                                                enterFresh = true
                                                FocusRequester.Cancel
                                            }
                                            listState.firstVisibleItemIndex == 0 -> firstRow
                                            else -> FocusRequester.Default
                                        }
                                    }
                                }
                                .focusGroup(),
                            verticalArrangement = Arrangement.spacedBy(if (osGuide) GUIDE_ROW_GAP else 8.dp),
                            contentPadding = PaddingValues(top = if (osGuide) 6.dp else 4.dp, bottom = 48.dp, start = 4.dp, end = 4.dp)
                        ) {
                            itemsIndexed(list, key = { _, it -> it.id }) { index, channel ->
                                if (osGuide) OsGuideRow(
                                    modifier = (if (index == 0) Modifier.focusRequester(firstRow) else Modifier).focusRequester(pageRequester(channel.id)),
                                    channel = channel,
                                    country = channel.country.takeUnless { plainNames },
                                    programmes = guide[channel.epgId],
                                    now = now,
                                    favourite = channel.id in favouriteSet,
                                    last = channel.id == lastPlayed,
                                    playingOn = channel.id == playedOn,
                                    shift = guideShift,
                                    look = guideLook,
                                    boardRow = { index - listState.firstVisibleItemIndex },
                                    onFocus = {
                                        guideFocus = channel
                                        if (playedOn != null && channel.id != playedOn && System.currentTimeMillis() - playedAt > 700L) playedOn = null
                                    },
                                    team = channel.id in teamRows,
                                    onClick = { playing = byNumber to byNumber.indexOf(channel) },
                                    onHold = { channelMenu = channel; menuList = byNumber }
                                ) else ChannelRow(
                                    modifier = if (index == 0) Modifier.focusRequester(firstRow) else Modifier,
                                    channel = channel,
                                    programmes = guide[channel.epgId],
                                    now = now,
                                    favourite = channel.id in favouriteSet,
                                    last = channel.id == lastPlayed,
                                    onClick = { playing = list to list.indexOf(channel) },
                                    onHold = { channelMenu = channel }
                                )
                            }
                        }
                    }
                    dueLine?.let {
                        OsLiveReminderLine(
                            it, clock,
                            Modifier
                                .align(Alignment.End)
                                // (takes no height of its own: it stands in the room the rows give it)
                                .layout { m, c ->
                                    val p = m.measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
                                    layout(p.width, 0) { p.place(-4.dp.roundToPx(), -p.height - 22.dp.roundToPx()) }
                                }
                        )
                    }
                }
            }
        }
        // (in the guide's own window when the guide shows one; else top right)
        if (!guideHeroShown) due?.let { OsLiveReminder(it, clock, canWatch = true, Modifier.align(Alignment.TopEnd).padding(top = 36.dp, end = 48.dp), playKey = true) }
    }

    playing?.let { (list, index) -> androidx.compose.runtime.key(ask) {
        LiveTvPlayer(
            channels = list,
            startIndex = index,
            guide = guide,
            isFavourite = { it.id in favourites },
            onToggleFavourite = { channel ->
                val on = channel.id !in favourites
                LiveTv.setFavourite(context, profileId, channel.id, on)
                favourites = LiveTv.favourites(context, profileId)
                on
            },
            onChannel = { channel ->
                LiveTv.setLastChannel(context, profileId, channel.id)
                lastPlayed = channel.id
            },
            onClose = {
                if (com.lumera.app.os.NeonOs.active) {
                    playedOn = lastPlayed
                    playedAt = System.currentTimeMillis()
                }
                playing = null
                startOverNext = false
                replayNext = 0L
                replayTo = 0L
                now = System.currentTimeMillis()
            },
            startOver = startOverNext,
            replayFrom = replayNext,
            replayTo = replayTo,
            handBack = guideHeroShown,
            profileId = profileId
        )
    } }

    if (multiOpen && multiPicks.size >= 2 && playing == null) {
        OsMultiview(
            channels = multiPicks,
            guide = guide,
            onFull = { c ->
                multiOpen = false
                playing = multiPicks to multiPicks.indexOf(c).coerceAtLeast(0)
            },
            onClose = { multiOpen = false },
            // (any channel to swap in for a picture, the profile's favourites first)
            others = remember(state, favourites) {
                val every = when (val s = state) {
                    is LiveTv.State.Ready -> s.index.channels
                    is LiveTv.State.Failed -> s.index.channels
                    else -> emptyList()
                }
                val loved = favourites.toSet()
                every.filter { it.id in loved } + every.filter { it.id !in loved }
            },
            onSwap = { at, c -> multiPicks = multiPicks.toMutableList().also { if (at in it.indices) it[at] = c } },
            onAdd = { c -> if (multiPicks.size < 4 && multiPicks.none { it.id == c.id }) multiPicks = multiPicks + c }
        )
    }

    if (searching) {
        TextDialog(
            title = "Search channels",
            initial = query,
            onChange = { query = it; group = SEARCH },
            onDone = { searching = false },
            action = "Show"
        )
    }

    channelMenu?.let { channel ->
        fun toggleIn(name: String) {
            val now = lists[name].orEmpty()
            val next = lists.toMutableMap().apply { put(name, if (channel.id in now) now - channel.id else now + channel.id) }
            LiveTv.setLists(context, profileId, next)
            lists = LiveTv.lists(context, profileId)
        }
        // Neon Tokyo OS: what comes next on it (with the guide moved later, what is on at the
        // line's start), to be reminded of a minute before it starts
        // (whether the guide lights something still to come: moved on in time, and not a long one
        // that is on already)
        val ahead = remember(channel, guide, guideShift, guideLook) {
            val t = System.currentTimeMillis()
            val at = guideAt(t, guideShift, guideLook)
            at > t && guide[channel.epgId]?.firstOrNull { it.isOn(at) }?.isOn(t) != true
        }
        val remindable = remember(channel, guide, guideShift, guideLook) {
            if (!osGuide) null else {
                val t = System.currentTimeMillis()
                val progs = guide[channel.epgId].orEmpty()
                val from = guideAt(t, guideShift, guideLook)
                (progs.firstOrNull { it.isOn(from) } ?: progs.filter { it.start >= from }.minByOrNull { it.start })
                    ?.takeIf { it.start > t }
                    ?: progs.filter { it.start > t }.minByOrNull { it.start }
            }
        }
        // (OS: what is on now, from its start, where the provider keeps the channel's past)
        val replayable = remember(channel, guide, ahead) {
            if (!osGuide || ahead) null else {
                val t = System.currentTimeMillis()
                guide[channel.epgId]?.firstOrNull { it.isOn(t) }?.takeIf { Catchup.canStartOver(channel, it, t) }
            }
        }
        // (OS: what it showed before that its archive still keeps, a list of its own; not with the
        // time line moved on, as "Watch from the start")
        val earlierShows = remember(channel, guide, ahead) {
            if (!osGuide || ahead) emptyList() else Catchup.earlier(channel, guide[channel.epgId], System.currentTimeMillis())
        }
        // (with the guide moved later the menu is about the programme its first item reminds of:
        // titled by it, the channel and its time under it, the channel's own items below the
        // divider; the channel over "Remind me" read as a reminder for the channel, critic film
        // round 17)
        val aboutLater = osGuide && ahead && remindable != null
        // (what is on now and what comes next, for the menu's heads and its title's line)
        val tMenu = System.currentTimeMillis()
        val onNowP = if (ahead) null else guide[channel.epgId]?.firstOrNull { it.isOn(tMenu) }
        val nextP = remindable?.takeIf { it.start != onNowP?.start }
        val grouped = osGuide && !aboutLater && onNowP != null && nextP != null && (replayable != null || recordable)
        // (OS: the film or series a programme here is, to open its page: the title page said
        // "On TV Fri 21:00", the guide never led back to the title, critic film round 34)
        val pageTitles = remember(onNowP?.title, nextP?.title, remindable?.title) {
            listOfNotNull(onNowP, nextP ?: remindable).map { it.title }.distinct()
        }
        val pages by produceState(emptyMap<String, com.lumera.app.data.tmdb.TmdbTitleHit>(), pageTitles) {
            if (!osGuide || onOpenTitle == null) return@produceState
            value = pageTitles.mapNotNull { t -> osFindTitle(context, t)?.let { t to it } }.toMap()
            android.util.Log.i("NeonLive", "menu: pages for ${pageTitles.joinToString()}: ${value.keys.joinToString().ifEmpty { "none" }}")
        }
        // (OS: the same programme's other airings, for [againBlock]: every channel's hours gone through,
        // away from the main thread and once, not at each look at the clock; the speed critic, round 22)
        val againOf = if (osGuide && !aboutLater) onNowP ?: remindable else null
        val others by produceState(emptyList<Pair<IptvChannel, Programme>>(), channel.id, againOf?.title, againOf?.start, guide) {
            val p = againOf ?: run { value = emptyList(); return@produceState }
            val every = when (val s = LiveTv.state.value) {
                is LiveTv.State.Ready -> s.index.channels
                is LiveTv.State.Failed -> s.index.channels
                else -> emptyList()
            }
            value = withContext(Dispatchers.Default) {
                val from = System.currentTimeMillis()
                every.asSequence()
                    .flatMap { c -> guide[c.epgId].orEmpty().asSequence().filter { it.title == p.title && it.start > from && !(c.id == channel.id && it.start == p.start) }.map { c to it } }
                    .sortedBy { it.second.start }
                    .take(2)
                    .toList()
            }
        }
        // (a value line's step back, Left: Right and OK are the line's own action)
        val stepBacks = HashMap<String, () -> Unit>()
        val stepLines = HashMap<String, () -> Unit>()
        // (rules stepped while the menu is open: what they no longer keep goes once it closes)
        val stepped = remember(channel.id) { mutableSetOf<String>() }
        ChoiceDialog(
            title = if (aboutLater) remindable!!.title else channel.name,
            choices = buildList<Pair<String, () -> Unit>> {
                // (OS: what is on now and what comes next, each under a small head of its own, when
                // the menu has lines about both: mixed, "Record · 15:45" stood under "Remind me ·
                // 17:15", critic film round 23)
                fun recordLine(p: Programme, what: String) {
                    val set = LiveRecordings.has(channel.id, p.start)
                    val under = LiveRecordings.isRecording(channel.id, p.start)
                    // (an airing the box has kept whole: it plays, as "Record" again would write over
                    // the kept file; beside "Stop recording every" a plain "Record" read as if the
                    // rule had passed it by, critic film round 24)
                    val kept = if (set) null else LiveRecordings.keptOf(channel.id, p.start)
                    if (kept != null) {
                        add("Play the recording$what" to {
                            android.util.Log.i("NeonRecord", "play: ${kept.title}")
                            onPlayRecording?.invoke(android.net.Uri.fromFile(java.io.File(kept.file)).toString())
                            Unit
                        })
                        return
                    }
                    // (one airing of a programme kept every time is skipped, as the recordings'
                    // own menu says it: the rule stays)
                    val skip = set && !under && LiveRecordings.follows(channel.id, p.title)
                    add((if (under) "Stop recording$what" else if (skip) "Skip this one$what" else if (set) "Cancel recording$what" else "Record$what") to {
                        if (set) LiveRecordings.cancel(LiveRecordings.idOf(channel.id, p.start))
                        else if (!LiveRecordings.record(context, channel, p)) android.util.Log.i("NeonRecord", "not set: ${p.title} (no room or already kept)")
                        Unit
                    })
                    // (one set or under way can go on half an hour past its end, for a match that
                    // runs over, and end on time again, critic film round 25)
                    if (set) {
                        val over = LiveRecordings.runsOver(channel.id, p.start)
                        add((if (over) "End the recording on time" else "Keep recording 30 min past the end") to {
                            LiveRecordings.runOver(LiveRecordings.idOf(channel.id, p.start), !over)
                        })
                    }
                }
                // ([values]: the rule's own lines under it; one programme's only, so their words
                // name one rule)
                fun everyLine(p: Programme, values: Boolean = true) {
                    val rule = LiveRecordings.ruleOf(channel.id, p.title)
                    // (none for a film: a rule on it records the same film at every re-airing, and
                    // the title page's menu for the same airing offers Record and Remind me alone,
                    // critic film round 56; its other airings stand under AGAIN; a rule already set
                    // can still be stopped here)
                    if (rule == null && pages[p.title]?.type == "movie") return
                    // (nor for a match: a rule on "SHL: Luleå – Frölunda" recorded its replays the
                    // same night; a team is recorded from the TEAMS block, critic film round 57)
                    if (rule == null && osGuide && OsTeams.teamsOf(p.title).size == 2) return
                    if (rule != null) {
                        add("Stop recording every \u201C${p.title}\u201D" to {
                            LiveRecordings.unfollow(channel.id, p.title)
                        })
                        if (!values) return
                        // (the rule's own choices under it, as Plex DVR and YouTube TV have them:
                        // the newest five only, and no repeats, critic film round 26)
                        // (each line says what is set, and under it what OK makes of it: worded as the
                        // other way round, "Keep every one, not only the last 5" never said which was
                        // set, critic film round 28)
                        // (OK steps through every one, the last 10, 5, 3 and the newest only,
                        // critic film round 29)
                        // (a value line, ◄ ► stepping through the choices with the menu open, as
                        // a TV's settings do: OK alone stepped on and the choices were unseen,
                        // with no way back, critic film rounds 33 and 35)
                        // (one line, its chevrons saying ◄ ► steps it: the keycap line under it said
                        // it twice, critic film round 49)
                        // (its name at the menu's line, its value at the right: "Keep · ‹ Last 10 ›";
                        // the words kept the chevron's room at rest, 27 px in, critic film round 50)
                        val keepLine = "${CHOICE_STEP}Keep\t${osKeepValue(rule.keep)}"
                        val keepOn: () -> Unit = {
                            LiveRecordings.keepNext(channel.id, p.title, prune = false)
                            stepped += p.title
                            android.util.Log.i("NeonLive", "menu: ${p.title} keeps ${osKeepWords(LiveRecordings.ruleOf(channel.id, p.title)?.keep ?: 0)}")
                        }
                        add(keepLine to keepOn)
                        stepLines[keepLine] = keepOn
                        stepBacks[keepLine] = {
                            LiveRecordings.keepBack(channel.id, p.title, prune = false)
                            stepped += p.title
                            android.util.Log.i("NeonLive", "menu: ${p.title} keeps ${osKeepWords(LiveRecordings.ruleOf(channel.id, p.title)?.keep ?: 0)}")
                        }
                        // ("Records · New only / New and repeats", as TiVo and YouTube TV put it:
                        // "Repeats · Recorded" read as "already recorded", critic film round 52)
                        val repeatsLine = "${CHOICE_STEP}Records\t${if (rule.newOnly) "New only" else "New and repeats"}"
                        val repeatsFlip: () -> Unit = {
                            LiveRecordings.newOnly(context, channel, p.title, !rule.newOnly, guide[channel.epgId])
                        }
                        add(repeatsLine to repeatsFlip)
                        // (two values: either way flips it)
                        stepLines[repeatsLine] = repeatsFlip
                        stepBacks[repeatsLine] = repeatsFlip
                    } else add("Record every \u201C${p.title}\u201D" to {
                        LiveRecordings.follow(context, channel, p.title, guide[channel.epgId])
                    })
                }
                fun watchFromStart(p: Programme, what: String) {
                    add("Watch from the start$what" to {
                        val among = menuList.takeIf { channel in it } ?: listOf(channel)
                        android.util.Log.i("NeonLive", "menu: watch ${channel.name} from the start")
                        startOverNext = true
                        playing = among to among.indexOf(channel)
                    })
                }
                fun earlierLine() {
                    add("Earlier on ${channel.name}" to {
                        android.util.Log.i("NeonLive", "menu: earlier on ${channel.name}, ${earlierShows.size} kept")
                        earlierMenu = channel
                    })
                }
                fun remindLine(p: Programme, named: String) {
                    val set = LiveReminders.has(channel.id, p.start)
                    add((if (set) "Cancel reminder$named" else "Remind me$named") to {
                        LiveReminders.toggle(LiveReminders.Reminder(channel.id, channel.name, p.title, p.start))
                    })
                }
                // (a programme TMDB knows, its page first under its own head: under the divider,
                // among the channel's actions, it stood away from the head that named it, critic
                // film round 36)
                val aboutShown = HashSet<String>()
                fun aboutLine(p: Programme) {
                    val hit = pages[p.title] ?: return
                    if (!aboutShown.add(p.title)) return
                    add("${if (hit.type == "series") "About the series" else "About the film"}" to {
                        android.util.Log.i("NeonLive", "menu: open the page of ${p.title} (${hit.type} ${hit.tmdbId})")
                        OsTitleEntry.fromLive = osTitleKey(hit.name)
                        onOpenTitle?.invoke(hit)
                        Unit
                    })
                }
                // OS: the same programme on again, later or on another channel (YouTube TV's other
                // airings): up to two, each with its day, time and channel; OK sets a reminder on
                // that one, or takes it off (critic film round 28)
                // (right after its own programme's lines, NOW, then AGAIN, then NEXT: under NEXT's
                // lines "AGAIN · Blue Harbour" read as Dune's replay, critic film round 57)
                var againDone = false
                fun againBlock() {
                    if (againDone) return
                    againDone = true
                    if (!(osGuide && !aboutLater)) return
                    val p = onNowP ?: remindable ?: return
                    if (others.isNotEmpty()) {
                        // ("Again" when it only comes back on this channel, which is then not named
                        // on each line: "Also on" over two airings on Hockey Live itself read as
                        // other channels, critic film round 30)
                        val here = others.all { it.first.id == channel.id }
                        add("${CHOICE_HEAD}${if (here) "Again" else "Also on"}  ·  ${p.title}" to {})
                        val far = java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.ENGLISH)
                        others.forEach { (c, o) ->
                            val set = LiveReminders.has(c.id, o.start)
                            // (its range and how long until it, as every airing line says it; the
                            // channel only when it is another, critic film round 52)
                            // (to the half hour on every line of the block, so the line read and
                            // its neighbour never trade "in 3 h" and "in 5 h 11 min" as the focus
                            // moves, critic film round 58; the head and Watchlist keep the minutes)
                            val words = "${osDayWord(o.start, tMenu, far)} ${hhmm(o.start)} \u2013 ${hhmm(o.stop)}" +
                                (if (!here) "  \u00B7  ${c.name}" else "") +
                                (osStartsInHalf(o.start, tMenu)?.let { "  \u00B7  $it" } ?: "")
                            // (an airing the box will record says so, in the guide's own ring
                            // and a grey line, as its guide cell, Recordings and Coming up mark it:
                            // here alone it wore a bare bell, critic film round 59; OK still reminds)
                            val rec = recordable && LiveRecordings.has(c.id, o.start)
                            val recWords = if (!rec) null else if (LiveRecordings.follows(c.id, o.title)) "Will record  \u00B7  every time" else "Will record"
                            // (the bell keeps the icon column, what OK does; the red mark heads the
                            // grey line: in the column it read as "Record every", critic film round 60)
                            val markLetter = if (set) 'n' else 'b'
                            val recLetter = if (LiveRecordings.follows(c.id, o.title)) 'e' else 's'
                            val second = when {
                                recWords != null && set -> "$CHOICE_MARK$recLetter$recWords  \u00B7  reminder set$CHOICE_ON_FOCUS" + "OK takes it off"
                                recWords != null -> "$CHOICE_MARK$recLetter$recWords$CHOICE_ON_FOCUS" + "OK Remind"
                                set -> "Reminder set$CHOICE_ON_FOCUS" + "OK takes it off"
                                else -> "$CHOICE_ON_FOCUS" + "OK Remind"
                            }
                            add("$CHOICE_MARK$markLetter$words\n$second" to {
                                val on = LiveReminders.toggle(LiveReminders.Reminder(c.id, c.name, o.title, o.start))
                                android.util.Log.i("NeonLive", "also on: ${o.title} ${hhmm(o.start)} on ${c.name}, reminder ${if (on) "set" else "off"}")
                                Unit
                            })
                        }
                    }
                }
                if (grouped) {
                    add("${CHOICE_HEAD}Now  ·  ${onNowP!!.title}" to {})
                    aboutLine(onNowP)
                    replayable?.let { watchFromStart(it, "") }
                    if (earlierShows.isNotEmpty()) earlierLine()
                    if (recordable) { recordLine(onNowP, ""); everyLine(onNowP) }
                    againBlock()
                    // (a dot between the time and the title, as the list and the guide's head write
                    // it, critic film round 24)
                    // (and how soon, as the guide's own menu says it for the same programme:
                    // "NEXT · 13:13 · IN 38 MIN · SHL STUDIO", critic film round 53)
                    add("${CHOICE_HEAD}Next  ·  ${hhmm(nextP!!.start)}${osStartsInHalf(nextP.start, System.currentTimeMillis())?.let { "  ·  $it" } ?: ""}  ·  ${nextP.title}" to {})
                    aboutLine(nextP)
                    // (Record before Remind me, as in every menu of the OS: the title page's and the
                    // look-ahead's said them the other way round, critic film round 51)
                    // (and Record every under NEXT too, as the look-ahead's and the guide's menus
                    // offer it for the same programme, critic film round 52)
                    if (recordable) { recordLine(nextP, ""); if (nextP.title != onNowP.title) everyLine(nextP, values = false) }
                    remindLine(nextP, "")
                } else {
                replayable?.let { watchFromStart(it, "  ·  ${hhmm(it.start)} ${it.title}") }
                if (earlierShows.isNotEmpty()) earlierLine()
                // (OS on the box: what is on now, and the programme the reminder is about, kept to
                // the box from its start to its end, critic film rounds 19-21)
                // (Record, Record every, then Remind me, one order in every menu, critic film
                // round 51)
                if (recordable) {
                    // (as Remind me: with the guide moved later the head names the programme, so
                    // "Record · 00:22 Overtime" said it twice, critic film round 26)
                    listOfNotNull(onNowP, remindable).distinctBy { it.start }.forEach { p ->
                        recordLine(p, if (osGuide && ahead) "" else "  ·  ${hhmm(p.start)} ${p.title}")
                    }
                    // Every time it is on, from now on (YouTube TV's series recording, critic film round 22)
                    (onNowP ?: remindable)?.let { everyLine(it) }
                }
                remindable?.let { p ->
                    // (with the guide moved later the menu's head names the programme, so the
                    // item says only what it does, critic film round 9)
                    remindLine(p, if (osGuide && ahead) "" else "  ·  ${hhmm(p.start)} ${p.title}")
                }
                }
                // (OS: a match on the channel today, its two teams to follow: every match of theirs
                // on any channel reminded of, now and as each guide comes in, as YouTube TV follows
                // a team, critic film round 27)
                if (osGuide && !aboutLater) {
                    val match = listOfNotNull(onNowP, nextP).firstOrNull { OsTeams.teamsOf(it.title).isNotEmpty() }
                        ?: guide[channel.epgId].orEmpty().firstOrNull { it.stop > tMenu && it.start < tMenu + 24 * 3_600_000L && OsTeams.teamsOf(it.title).isNotEmpty() }
                    match?.let { m ->
                        OsTeams.load(context)
                        val every = when (val s = state) {
                            is LiveTv.State.Ready -> s.index.channels
                            is LiveTv.State.Failed -> s.index.channels
                            else -> emptyList()
                        }
                        // (under their own head, the match they come from: under "Next · Hockey
                        // Highlights" they read as that programme's, critic film round 28)
                        // (the sides by name, "Teams · Luleå and Frölunda": the match's title
                        // again said what the NOW head over it says, critic film round 40)
                        add("${CHOICE_HEAD}Teams  ·  ${OsTeams.teamsOf(m.title).joinToString(" and ").ifEmpty { m.title }}" to {})
                        OsTeams.teamsOf(m.title).forEach { team ->
                            val on = OsTeams.follows(team)
                            add((if (on) "Stop reminding me of every $team match" else "Remind me of every $team match") to {
                                OsTeams.follow(context, team, !on, every, guide)
                            })
                            // (and recorded, each match once, as YouTube TV records a team: the
                            // match's own title rule recorded its replays, critic film round 57)
                            if (recordable) {
                                val rec = OsTeams.records(team)
                                // (and what it covers on a grey line, as Hide scores says its
                                // own, critic film round 58)
                                add((if (rec) "Stop recording every $team match\nThe matches to come are taken off" else "Record every $team match\nEach match once, on any channel") to {
                                    OsTeams.recordEvery(context, team, !rec, every, guide)
                                })
                            }
                        }
                    }
                }
                if (!againDone) againBlock()
                if (isNotEmpty()) add(CHOICE_DIVIDER to {})
                // (first under the divider, a line of its own that names its title: last of the
                // programme's lines it stood under "AGAIN · Blue Harbour" and read as that one's,
                // run 648; below every programme line, so one come in late moves none of them)
                pages.forEach { (t, hit) ->
                    if (t in aboutShown) return@forEach
                    add("${if (hit.type == "series") "About the series" else "About the film"}  \u00B7  $t" to {
                        android.util.Log.i("NeonLive", "menu: open the page of $t (${hit.type} ${hit.tmdbId})")
                        OsTitleEntry.fromLive = osTitleKey(hit.name)
                        onOpenTitle?.invoke(hit)
                        Unit
                    })
                }
                // (a match on now: its scores hidden, or shown again, for every match at once, so
                // one can be watched later unspoilt, as YouTube TV does, critic film round 38)
                if (osGuide && onNowP != null && OsTeams.teamsOf(onNowP.title).size == 2) {
                    val hiddenNow = OsLiveScore.hidden
                    add((if (hiddenNow) "Show scores\nEvery match\u2019s score is hidden" else "Hide scores\nFor every match, until you show them") to {
                        OsLiveScore.setHidden(context, !hiddenNow)
                        android.util.Log.i("NeonLive", "score: scores ${if (hiddenNow) "shown" else "hidden"}")
                        Unit
                    })
                }
                // (OS on the box: up to four channels at once, as sport is watched, critic film
                // round 21: "Add to multiview", then "Watch 2 in multiview")
                if (multiviewable) {
                    val inIt = multiPicks.any { it.id == channel.id }
                    if (inIt) add("Remove from multiview" to { multiPicks = multiPicks.filterNot { it.id == channel.id } })
                    else if (multiPicks.size < MULTIVIEW_MAX) add("Add to multiview\nStays in the guide" to {
                        multiPicks = multiPicks + channel
                        android.util.Log.i("NeonLive", "multiview: ${channel.name} added (${multiPicks.size})")
                        Unit
                    })
                    val withIt = if (inIt) multiPicks else (multiPicks + channel).take(MULTIVIEW_MAX)
                    // ("Watch 3 in multiview" read as "watch channel 3", critic film round 27)
                    // (with this channel added, said so: "4 channels" over a multiview of three
                    // read as a miscount, critic film round 59)
                    if (withIt.size >= 2) add((if (inIt) "Open multiview  \u00B7  ${withIt.size} channels" else "Open multiview with it  \u00B7  ${withIt.size} channels") to { multiPicks = withIt; multiOpen = true })
                }
                // (OS: in sentence case, as every other line of the menu, critic film round 19)
                val favWord = if (com.lumera.app.os.NeonOs.active) "favourites" else "Favourites"
                add((if (channel.id in favourites) "Remove from $favWord" else "Add to $favWord") to {
                    LiveTv.setFavourite(context, profileId, channel.id, channel.id !in favourites)
                    favourites = LiveTv.favourites(context, profileId)
                })
                lists.forEach { (name, ids) ->
                    add((if (channel.id in ids) "Remove from $name" else "Add to $name") to { toggleIn(name) })
                }
                add("New list with this channel" to { naming = channel })
            },
            onDismiss = {
                stepped.forEach { LiveRecordings.settle(channel.id, it) }
                stepped.clear()
                channelMenu = null
            },
            // (OS: the channel at the menu's head, its number, logo and what is on now)
            // (with the guide moved later, the programme the menu's reminder is about: "On now"
            // over "Remind me · 22:04 Overtime" named two programmes, critic film round 7)
            subtitle = if (osGuide) {
                val t = System.currentTimeMillis()
                // ("Later 00:28  ·  Overtime": the time with its word, as "On now  ·  title", round 11)
                // ("Hockey Live · 07:49 · in 1 h 34 min", in the words the guide's head, the banner
                // and the reminder use: "Later 07:49" stood alone, critic film round 20)
                if (aboutLater) {
                    val at = remindable!!.start
                    val wait = ((at - t) / 60_000L).coerceAtLeast(1)
                    // (with its day, "Tonight 00:28", as the guide's head behind it says it, critic
                    // film round 42)
                    val dayWord = osDayWord(at, t, java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.ENGLISH))
                    // (the airing as the title page's and the look-ahead's menus say it, its day and
                    // range, then the channel, then how long: "Today 10:53 – 12:23 · Hockey Live ·
                    // in 38 min", critic film round 51)
                    "$dayWord ${hhmm(at)} \u2013 ${hhmm(remindable.stop)}  ·  ${channel.name}" + (osStartsInHalf(at, t) ?: "in $wait min").let { "  ·  $it" }
                }
                // (with the menu's own NOW and NEXT heads, the channel's number and group, not
                // "On now · Football Tonight" twice over, critic film round 24)
                else if (grouped) listOfNotNull("Channel ${channel.number}", channel.group.takeIf { it.isNotBlank() }).joinToString("  ·  ")
                else guide[channel.epgId]?.firstOrNull { it.isOn(t) }?.let { "On now  ·  ${it.title}" }
            } else null,
            logo = if (osGuide) channel.logo else null,
            logoName = channel.name,
            onStep = { line, forward ->
                val act = if (forward) stepLines[line] else stepBacks[line]
                act?.invoke()
                act != null
            }
        )
    }

    if (recordingsOpen) {
        val all = LiveRecordings.list
        val day = remember { java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.ENGLISH) }
        // (each under the head of its state, with its icon, and the line under the title counts
        // as the heads do: "3 kept" stood over one recording now, one set and one kept, and the
        // rows had no icons, critic film round 26)
        val now = all.filter { it.state == LiveRecordings.RECORDING }
        val set = all.filter { it.state == LiveRecordings.SCHEDULED }.sortedBy { it.start }
        // (seen to the end, under a head of their own with a way to clear them, Plex DVR's
        // "Delete watched", critic film round 27)
        val kept = all.filter { it.state == LiveRecordings.DONE && !it.seen }
        val watched = all.filter { it.state == LiveRecordings.DONE && it.seen }
        val lost = all.filter { it.state == LiveRecordings.FAILED }
        fun count(n: Int, one: String) = n.takeIf { it > 0 }?.let { "$it $one" }
        // ("1 set · 1 every time" over one row read as two recordings: the airings set, and how
        // many of them come from a rule, in one part, critic film round 27)
        val followed = set.count { LiveRecordings.follows(it.channelId, it.title) }
        // (the rules as rules, "1 every-time rule", and only what no rule sets "to record": "1 set,
        // every time" read as a riddle, critic film round 45, "1 to record, every time" as a
        // fragment, round 46)
        val rules = LiveRecordings.rules.size
        val ruleWords = rules.takeIf { it > 0 }?.let { if (it == 1) "1 every-time rule" else "$it every-time rules" }
        val setWords = when {
            set.isEmpty() -> ruleWords?.let { "$it, nothing on yet" }
            ruleWords == null -> "${set.size} to record"
            followed == set.size -> ruleWords
            else -> "${set.size - followed} to record  \u00B7  $ruleWords"
        }
        ChoiceDialog(
            title = "Recordings",
            subtitle = listOfNotNull(
                count(now.size, "recording"),
                count(kept.size + watched.size, "kept"),
                setWords,
                // (the room as time, "room for about 3 h": "5.2 GB free" told a viewer nothing,
                // critic film round 46)
                LiveRecordings.roomHours()?.let { h -> if (h >= 1) "room for about $h h" else "almost full" }
            ).joinToString("  ·  "),
            choices = buildList<Pair<String, () -> Unit>> {
                fun group(head: String, rows: List<LiveRecordings.Recording>, line: (LiveRecordings.Recording) -> Pair<Char, String>) {
                    if (rows.isEmpty()) return
                    add(CHOICE_HEAD + head to {})
                    rows.forEach { r -> val (m, words) = line(r); add("$CHOICE_MARK$m$words" to { recordingMenu = r }) }
                }
                // (two lines, the title in white over its when in grey: on one, the focused row
                // cut "every ti…", the one word that said it is a rule; and "Tonight 02:40" in the
                // guide's own words, not "Thu 24 Dec 02:40" for today, critic film round 27)
                // (the channel first: "Nordic Sport · Today 02:13", a list of programmes from
                // many channels named none, critic film round 29)
                // (the time first, the channel after it, as Coming up and the title page say an
                // airing: "Tonight 21:22 · Cinema Blue", critic film round 39)
                fun at(r: LiveRecordings.Recording) = "${osDayWord(r.start, System.currentTimeMillis(), day)} ${hhmm(r.start)}  \u00B7  ${r.channelName}"
                group("Recording now", now) { r -> 'r' to "${r.title}\nUntil ${hhmm(r.stop)}  \u00B7  ${r.channelName}" }
                // ("To record": a bare "SET" over the recordings to come read as a word missing,
                // critic film round 30)
                // ("Will record", as Coming up and the title page say it: "TO RECORD" here alone,
                // critic film round 39)
                group("Will record", set) { r ->
                    val every = LiveRecordings.follows(r.channelId, r.title)
                    // ("Every time" first, as Coming up's head says it: at the line's end here,
                    // critic film round 42)
                    // (and its whole airing, as every other airing line says it: "Today 15:23 ·
                    // Nordic Sport" was the last in the short form, critic film round 53)
                    val t = System.currentTimeMillis()
                    // (how soon at the title line's right, as the rule menu sets "Every one": at the
                    // grey line's end it was the first to give way, and the line said none, critic
                    // film round 62)
                    val ahead = "${osDayWord(r.start, t, day)} ${hhmm(r.start)} \u2013 ${hhmm(r.stop)}  \u00B7  ${r.channelName}"
                    val soon = osStartsInHalf(r.start, t)?.let { "\t$it" } ?: ""
                    (if (every) 'e' else 's') to "${r.title}$soon\n${if (every) "Every time  \u00B7  " else ""}$ahead"
                }
                // (where it was left, "12 min left", as Continue watching says it)
                fun left(r: LiveRecordings.Recording): String {
                    val length = r.lengthMs.takeIf { it > 0L } ?: (r.stop - r.start)
                    return if (r.seenMs > 0L) "  \u00B7  ${((length - r.seenMs) / 60_000L).coerceAtLeast(1L)} min left" else ""
                }
                // ("1 h 35 min", as every other length is written: "95 min" here alone, critic film round 45)
                fun length(r: LiveRecordings.Recording) = com.lumera.app.ui.details.osLength(((r.stop - r.start).coerceAtLeast(60_000L) / 60_000L).toInt())
                group("Kept", kept) { r -> 'k' to "${r.title}\n${at(r)}  \u00B7  ${length(r)}${left(r)}" }
                group("Watched", watched) { r -> 'w' to "${r.title}\n${at(r)}  \u00B7  ${length(r)}" }
                if (watched.isNotEmpty()) add((if (watched.size == 1) "Delete the watched one" else "Delete the ${watched.size} watched ones") to { LiveRecordings.deleteWatched() })
                group("Not kept", lost) { r -> 'x' to "${r.title}\n${at(r)}" }
            },
            onDismiss = { recordingsOpen = false }
        )
    }

    recordingMenu?.let { r ->
        val day = remember { java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.ENGLISH) }
        ChoiceDialog(
            title = r.title,
            subtitle = listOfNotNull(
                r.channelName,
                "${day.format(java.util.Date(r.start))}, ${hhmm(r.start)} – ${hhmm(r.stop)}",
                r.problem
            ).joinToString("  ·  "),
            choices = buildList<Pair<String, () -> Unit>> {
                val kept = java.io.File(r.file).length() > 0
                val fileUrl = android.net.Uri.fromFile(java.io.File(r.file)).toString()
                // (a recording left part way says where it picks up, and offers its start, as a
                // film's page does, critic film round 27)
                val resumable = kept && r.state == LiveRecordings.DONE && !r.seen && r.seenMs > 0L
                if (resumable) {
                    add("Play from ${clockOf(r.seenMs)}" to {
                        android.util.Log.i("NeonRecord", "play: ${r.title} from ${r.seenMs / 1000} s")
                        recordingsOpen = false
                        onPlayRecording?.invoke(fileUrl)
                    })
                    add("Play from the start" to {
                        android.util.Log.i("NeonRecord", "play: ${r.title} from the start")
                        recordingsOpen = false
                        LiveRecordings.fromStartOnce = fileUrl
                        onPlayRecording?.invoke(fileUrl)
                    })
                } else if (kept && (r.state == LiveRecordings.DONE || r.state == LiveRecordings.RECORDING)) add("Play" to {
                    android.util.Log.i("NeonRecord", "play: ${r.title}")
                    recordingsOpen = false
                    if (r.seen) LiveRecordings.fromStartOnce = fileUrl
                    onPlayRecording?.invoke(fileUrl)
                })
                when (r.state) {
                    LiveRecordings.RECORDING -> add("Stop recording" to { LiveRecordings.cancel(r.id) })
                    LiveRecordings.SCHEDULED -> add((if (LiveRecordings.follows(r.channelId, r.title)) "Skip this one" else "Cancel recording") to { LiveRecordings.cancel(r.id) })
                    else -> add("Delete recording" to { LiveRecordings.delete(r.id) })
                }
                if (LiveRecordings.follows(r.channelId, r.title)) add("Stop recording every \u201C${r.title}\u201D" to {
                    LiveRecordings.unfollow(r.channelId, r.title)
                })
            },
            // (back to the list, which the choice closed; Play keeps it closed)
            onDismiss = { recordingMenu = null; recordingsOpen = LiveRecordings.list.isNotEmpty() },
            logoName = r.channelName
        )
    }

    earlierMenu?.let { channel ->
        val t = remember(channel) { System.currentTimeMillis() }
        val shows = remember(channel, guide) { Catchup.earlier(channel, guide[channel.epgId], t) }
        ChoiceDialog(
            title = "Earlier on ${channel.name}",
            choices = shows.map { p ->
                "${hhmm(p.start)}  ·  ${p.title}" to {
                    val among = menuList.takeIf { channel in it } ?: listOf(channel)
                    android.util.Log.i("NeonLive", "earlier: ${channel.name} ${hhmm(p.start)}")
                    startOverNext = false
                    replayTo = 0L
                    replayNext = p.start
                    playing = among to among.indexOf(channel)
                }
            },
            onDismiss = { earlierMenu = null },
            subtitle = "From the channel\u2019s archive",
            logo = channel.logo
        )
    }

    naming?.let { channel ->
        TextDialog(
            title = "Name the new list",
            initial = "",
            onChange = {},
            onDone = { name ->
                val clean = name.trim().take(30)
                if (clean.isNotEmpty()) {
                    val next = lists.toMutableMap().apply { put(clean, (get(clean).orEmpty() - channel.id) + channel.id) }
                    LiveTv.setLists(context, profileId, next)
                    lists = LiveTv.lists(context, profileId)
                }
                naming = null
            },
            action = "Make list"
        )
    }

    listMenu?.let { name ->
        ChoiceDialog(
            title = name,
            choices = listOf<Pair<String, () -> Unit>>("Delete this list" to {
                LiveTv.setLists(context, profileId, lists - name)
                lists = LiveTv.lists(context, profileId)
                // OS: back to where the screen opens (All channels when there are no favourites)
                if (group == LIST + name) group = if (osGuide) null else FAVOURITES
            }),
            onDismiss = { listMenu = null }
        )
    }

    if (setup) {
        LiveTvSetupDialog(
            onDismiss = { setup = false },
            onConnected = {
                setup = false
                group = null
                focusList = true
                scope.launch { LiveTv.load(context, force = true) }
            }
        )
    }

    if (menu) {
        ServiceMenu(
            onRefresh = { menu = false; scope.launch { LiveTv.load(context, force = true) } },
            onChange = { menu = false; setup = true },
            onRemove = { menu = false; scope.launch { LiveTv.remove(context) } },
            onDismiss = { menu = false }
        )
    }
}

/**
 * OK pressed and let go is a click; OK held until the remote reports a long press is a hold,
 * and its release then does nothing more. A release whose press this did not see (the press
 * that opened the screen) is ignored.
 */
internal fun Modifier.okPress(onClick: () -> Unit, onHold: (() -> Unit)?): Modifier = composed {
    var down by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    // (gives under the thumb as every button of the OS: it takes the keys itself, past `clickable`)
    osPress().onPreviewKeyEvent { e ->
        if (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter) return@onPreviewKeyEvent false
        when (e.type) {
            KeyEventType.KeyDown -> {
                val native = e.nativeKeyEvent
                if (native.repeatCount == 0) {
                    down = true
                    held = false
                } else if (down && !held && onHold != null && (native.isLongPress || native.repeatCount >= 8)) {
                    held = true
                    onHold()
                }
                true
            }
            KeyEventType.KeyUp -> {
                if (down && !held) onClick()
                down = false
                held = false
                true
            }
            else -> false
        }
    }
}

/**
 * The guide's head: what is on, and beside it the channel in focus live and silent once the focus
 * rests on it (only while the rows have the focus and nothing plays: [quiet]). [focus] is read in
 * here and nowhere above: read by the whole screen, every step through the rows composed all of it
 * anew, groups, rows and menus (the speed critic, round 24).
 */
@Composable
private fun OsGuideHead(
    focus: () -> IptvChannel?,
    list: List<IptvChannel>,
    guide: Map<String, List<Programme>>,
    now: Long,
    shift: Long,
    look: Long,
    quiet: Boolean,
    playedOn: String?,
    onLeft: () -> Unit
) {
    val at = focus()
    val hero = remember(at, list) { at?.takeIf { c -> list.any { it.id == c.id } } ?: list.first() }
    Row(verticalAlignment = Alignment.Top) {
        // (a reminder that is due no longer takes the hero's room: it is a line at the head's far
        // end, so the story and "Next …" stay whole, critic film round 25)
        OsGuideHero(hero, guide[hero.epgId], now, Modifier.weight(1f), shift = shift, look = look)
        Spacer(Modifier.width(20.dp))
        val previewActive = quiet && at != null
        // (into the groups, a menu over it, multiview: the sound is let go for good)
        LaunchedEffect(previewActive) { if (!previewActive) onLeft() }
        // (its top on the group's name, its foot on the programme's times: under the name line it
        // pushed the time line down past them, whole-OS critic round 62)
        OsGuidePreview(
            hero, active = previewActive, warm = hero.id == playedOn,
            modifier = Modifier.layout { m, c ->
                val p = m.measure(c)
                val up = GUIDE_PREVIEW_LIFT.roundToPx()
                layout(p.width, (p.height - up).coerceAtLeast(0)) { p.place(0, -up) }
            }
        )
    }
}

@Composable
private fun GroupItem(
    name: String,
    count: Int?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    dim: Boolean = false,
    onFocus: () -> Unit = {},
    onClick: () -> Unit = {},
    onHold: (() -> Unit)? = null,
    // OS only: a search glyph before the name, and the requester the group shown answers to
    // (Left or Back from the guide's rows comes back to it)
    glyph: Boolean = false,
    shownRequester: FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    // Neon Tokyo OS: the OS's own focus, white glass with dark writing, and a faint capsule on the group shown
    val os = com.lumera.app.os.NeonOs.active
    val background by animateColorAsState(
        when {
            os && focused -> Color(0xFFF4FBFF)
            os && selected -> Color.White.copy(alpha = 0.10f)
            focused -> NeonPalette.Magenta.copy(alpha = 0.22f)
            selected -> NeonPalette.Violet.copy(alpha = 0.55f)
            else -> Color.Transparent
        },
        tween(if (os && !focused) 150 else 160), label = "group"
    )
    Row(
        modifier
            .then(if (os && selected && shownRequester != null) Modifier.focusRequester(shownRequester) else Modifier)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .border(1.5.dp, if (focused && !os) NeonPalette.Magenta else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .okPress(onClick, onHold)
            .focusable()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val ink = when {
            os && focused -> Color(0xFF0A1530)
            os && selected -> Color.White
            os -> Color.White.copy(alpha = if (dim) 0.45f else 0.68f)
            focused || selected -> NeonPalette.Text
            dim -> NeonPalette.Lilac.copy(alpha = 0.65f)
            else -> NeonPalette.Lilac
        }
        if (os && glyph) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(
            name,
            color = ink,
            fontSize = 16.sp,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (count != null) {
            Text("$count", color = if (os) (if (focused) Color(0xFF0A1530).copy(alpha = 0.6f) else Color.White.copy(alpha = 0.45f)) else if (focused) com.lumera.app.os.OsOn.lit else NeonPalette.Lilac.copy(alpha = 0.6f), fontSize = 13.sp)
        }
    }
}

private val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
internal fun hhmm(time: Long): String = clock.format(Date(time))

@Composable
private fun ChannelRow(
    modifier: Modifier = Modifier,
    channel: IptvChannel,
    programmes: List<Programme>?,
    now: Long,
    favourite: Boolean,
    last: Boolean,
    onClick: () -> Unit,
    onHold: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val lift by animateFloatAsState(if (focused) 1f else 0f, tween(180), label = "lift")
    val shape = RoundedCornerShape(14.dp)
    val nowNext = remember(programmes, now) { programmes?.nowNext(now) }
    Row(
        modifier
            .fillMaxWidth()
            .height(78.dp)
            .graphicsLayer {
                val scale = 1f + 0.015f * lift
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                if (focused) Brush.horizontalGradient(listOf(NeonPalette.Magenta.copy(alpha = 0.30f), NeonPalette.Violet.copy(alpha = 0.55f)))
                else Brush.horizontalGradient(listOf(NeonPalette.Panel.copy(alpha = 0.72f), NeonPalette.Panel.copy(alpha = 0.45f)))
            )
            .border(if (focused) 2.dp else 1.dp, if (focused) NeonPalette.Magenta else Color.White.copy(alpha = 0.06f), shape)
            .onFocusChanged { focused = it.isFocused }
            .okPress(onClick, onHold)
            .focusable()
            .semantics { contentDescription = channel.name }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "${channel.number}",
            color = if (focused) com.lumera.app.os.OsOn.lit else NeonPalette.Lilac.copy(alpha = 0.7f),
            fontSize = 15.sp,
            textAlign = TextAlign.End,
            modifier = Modifier.width(40.dp)
        )
        Spacer(Modifier.width(14.dp))
        Box(
            Modifier
                .size(width = 96.dp, height = 54.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = if (focused) 0.12f else 0.06f)),
            contentAlignment = Alignment.Center
        ) {
            if (channel.logo.isNotBlank()) {
                AsyncImage(
                    model = channel.logo,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(6.dp)
                )
            } else {
                Text(channel.name.take(3).uppercase(), color = NeonPalette.Lilac, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    channel.name,
                    color = NeonPalette.Text,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (favourite) Text("  ★", color = NeonPalette.Sun, fontSize = 15.sp)
                if (last) Text("  · last watched", color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.8f), fontSize = 12.sp)
            }
            val on = nowNext?.now
            val next = nowNext?.next
            if (on != null) {
                Text(
                    "${hhmm(on.start)}  ${on.title}",
                    color = NeonPalette.Lilac,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
            }
            // How far into the programme, and what comes after it, on one line under the name
            if (on != null || next != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (on != null) {
                        Progress(on.progress(now), Modifier.width(120.dp))
                        Spacer(Modifier.width(10.dp))
                    }
                    if (next != null) {
                        Text(
                            "NEXT ${hhmm(next.start)}  ${next.title}",
                            color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.75f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun Progress(value: Float, modifier: Modifier = Modifier, track: Float = 0.12f) {
    Box(modifier.height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = track))) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(value.coerceIn(0f, 1f))
                // Neon Tokyo OS: cyan as the guide's own bars beside it (round 22: pink to cyan here,
                // cyan in the cells)
                .background(if (com.lumera.app.os.NeonOs.active) SolidColor(com.lumera.app.os.OsOn.lit) else Brush.horizontalGradient(listOf(NeonPalette.Magenta, com.lumera.app.os.OsOn.lit)))
        )
    }
}

@Composable
private fun Invite(
    eyebrow: String,
    headline: String,
    body: String,
    action: String,
    entryRequester: FocusRequester,
    onAction: () -> Unit,
    secondary: String? = null,
    onSecondary: () -> Unit = {}
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 560.dp)) {
            NeonText(eyebrow, style = NeonType.eyebrow(13.sp))
            Spacer(Modifier.height(8.dp))
            NeonText(headline, style = NeonType.headline(32.sp), textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(body, color = if (com.lumera.app.os.NeonOs.active) Color.White.copy(alpha = 0.7f) else NeonPalette.Lilac, fontSize = 16.sp, lineHeight = 24.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                NeonButton(action, Modifier.focusRequester(entryRequester), onAction)
                if (secondary != null) NeonButton(secondary, onClick = onSecondary, quiet = true)
            }
        }
    }
}

@Composable
internal fun NeonButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit, quiet: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier
            .clip(shape)
            .background(
                when {
                    focused -> Brush.horizontalGradient(listOf(NeonPalette.Magenta, Color(0xFFFF7AC0)))
                    quiet -> Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.06f)))
                    else -> Brush.horizontalGradient(listOf(NeonPalette.Magenta.copy(alpha = 0.35f), NeonPalette.Violet))
                }
            )
            .border(1.5.dp, if (focused) Color.White.copy(alpha = 0.7f) else NeonPalette.Magenta.copy(alpha = 0.5f), shape)
            .onFocusChanged { focused = it.isFocused }
            .okPress(onClick, null)
            .focusable()
            .padding(horizontal = 26.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (focused) Color(0xFF1A0420) else NeonPalette.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ServiceMenu(onRefresh: () -> Unit, onChange: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    var confirmRemove by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(NeonPalette.Night)
                .border(1.dp, NeonPalette.Magenta.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            NeonText("IPTV SERVICE", style = NeonType.eyebrow(13.sp))
            if (!confirmRemove) {
                NeonButton("Refresh channels and guide", Modifier.fillMaxWidth().focusRequester(first), onRefresh)
                NeonButton("Change service", Modifier.fillMaxWidth(), onChange, quiet = true)
                NeonButton("Remove service", Modifier.fillMaxWidth(), { confirmRemove = true }, quiet = true)
            } else {
                Text("Remove the service from this TV? Favourites are kept.", color = NeonPalette.Lilac, fontSize = 15.sp, textAlign = TextAlign.Center)
                NeonButton("Remove", Modifier.fillMaxWidth().focusRequester(first), onRemove)
                NeonButton("Keep it", Modifier.fillMaxWidth(), { confirmRemove = false }, quiet = true)
            }
        }
    }
    LaunchedEffect(confirmRemove) {
        delay(80)
        runCatching { first.requestFocus() }
    }
}

@Composable
fun LiveTvSetupDialog(onDismiss: () -> Unit, onConnected: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { IptvSetupServer.Manager() }
    var info by remember { mutableStateOf<ServerInfo?>(null) }
    var qr by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        val started = manager.start(context) { onConnected() }
        if (started == null) failed = true else {
            info = started
            qr = qrCode(started.url)
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { manager.stop() } }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Brush.verticalGradient(listOf(NeonPalette.Violet, NeonPalette.Night)))
                .border(1.dp, NeonPalette.Magenta.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .focusRequester(focus)
                .focusable()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            NeonText("LIVE TV", style = NeonType.eyebrow(13.sp).osLabelSpaced(3f))
            Spacer(Modifier.height(6.dp))
            NeonText("Scan with your phone", style = NeonType.headline(26.sp))
            Spacer(Modifier.height(8.dp))
            Text(
                "Type your Xtream login or playlist link on the phone. The TV checks it with your provider and keeps it encrypted.",
                color = NeonPalette.Lilac, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            val code = qr
            when {
                failed -> Text("The TV is not on a network the phone can reach.", color = Color(0xFFFF8FB8), textAlign = TextAlign.Center)
                code != null -> {
                    Box(Modifier.size(210.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(8.dp)) {
                        Image(code.asImageBitmap(), contentDescription = "QR code", modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(info?.url.orEmpty(), color = NeonPalette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                else -> CircularProgressIndicator(color = NeonPalette.Magenta, modifier = Modifier.size(40.dp))
            }
        }
    }
    LaunchedEffect(Unit) {
        delay(100)
        runCatching { focus.requestFocus() }
    }
}

private fun qrCode(url: String, size: Int = 512): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(matrix.width * matrix.height) { i ->
        if (matrix[i % matrix.width, i / matrix.width]) 0xFF0D0721.toInt() else 0xFFFFFFFF.toInt()
    }
    Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.RGB_565)
}.getOrNull()

/** A short menu of choices, each closing it; Back or Cancel closes it with nothing done. */
@Composable
internal fun ChoiceDialog(
    title: String,
    choices: List<Pair<String, () -> Unit>>,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    logo: String? = null,
    /** Whose letters stand in the tile when [logo] is blank (the channel's, not a programme's). */
    logoName: String? = null,
    /** The line the focus starts on (the Rate menu starts on "Like it", critic film round 21). */
    focusIndex: Int = 0,
    /** Left and Right on a line that steps through values (true: taken), the menu staying open. */
    onStep: ((label: String, forward: Boolean) -> Boolean)? = null
) {
    val first = remember { FocusRequester() }
    val focusAt = focusIndex.takeIf { it in choices.indices && choices[it].first != CHOICE_DIVIDER && !choices[it].first.startsWith(CHOICE_HEAD) }
        ?: choices.indexOfFirst { it.first != CHOICE_DIVIDER && !it.first.startsWith(CHOICE_HEAD) }.coerceAtLeast(0)
    // Opened by holding OK: the rest of that press (its repeats and its release) must not choose
    // the first line; only a key pressed afresh in here counts
    var armed by remember { mutableStateOf(false) }
    val guard = Modifier.onPreviewKeyEvent { e ->
        if (armed) return@onPreviewKeyEvent false
        val code = e.nativeKeyEvent.keyCode
        val ok = code == android.view.KeyEvent.KEYCODE_DPAD_CENTER || code == android.view.KeyEvent.KEYCODE_ENTER ||
            code == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
            armed = true
            false
        } else ok
    }
    // Neon Tokyo OS: the film app's own menu (hold OK on a title): a glass card, the channel at its
    // head, left-set lines with their icons, white in focus; Back closes it, so no Cancel line
    // (critic film round 4: pink pills and a Cancel button, unlike every other menu of the OS)
    if (com.lumera.app.os.NeonOs.active) {
        Dialog(onDismissRequest = onDismiss) {
            val shape = RoundedCornerShape(26.dp)
            Column(
                guard
                    .width(440.dp)
                    .clip(shape)
                    // (opaque: the guide's words read through at .96, critic film round 5)
                    .background(Brush.verticalGradient(listOf(Color(0xFF142640), Color(0xFF0A1426))))
                    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.06f))), shape)
                    .padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = if (logo == null) 12.dp else 4.dp, bottom = 14.dp)) {
                    // (with no tile before it the title starts on the groups' own line, critic film round 66)
                    if (logo != null) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(width = 60.dp, height = 36.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.1f))
                        ) {
                            if (logo.isNotBlank()) AsyncImage(model = logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
                            // (the channel's letters, as its tile in the guide: titled by a programme,
                            // "OVE" from "Overtime" read as a channel called OVE, critic film round 19)
                            else Text(logoName?.let { osChannelLetters(it) } ?: title.take(3).uppercase(), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.width(14.dp))
                    }
                    Column {
                        Text(title, color = Color.White, fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (subtitle != null) Text(subtitle, color = Color.White.copy(alpha = 0.6f), fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                // (a hairline between the programme's lines and the channel's, as the player's
                // Picture & sound sets Technical info apart, critic film round 13)
                // (the lines scroll inside the card, its head pinned, the foot melting out while
                // more lie below: twelve lines ran the card off the screen's top and foot, critic
                // film round 24)
                val linesScroll = androidx.compose.foundation.rememberScrollState()
                // (scrolled on, the head of the section the top lines are in stays pinned under the
                // menu's head, as a TV's sticky list heads do: "Play the recording" and "Record"
                // lost what they act on once "NOW · FOOTBALL TONIGHT" had gone up, critic film
                // round 30)
                // (kept while the menu keeps its number of lines, not by the list: its actions are
                // new lambdas at each recomposition, so the places were dropped while the menu stood
                // open (a recording's line changing, a page found), and a line that did not move is
                // never placed again to give its place back: the NOW head went with nothing pinned
                // for it, critic film round 55's x-live-recording-menu)
                val lineWords = choices.size
                val headAt = remember(lineWords) { androidx.compose.runtime.mutableStateMapOf<Int, Int>() }
                // (and where each line stands, so the head pinned is the one of the first line seen
                // whole: the last head gone up was pinned over no lines of its own, its section
                // gone and the next one's head coming up under it, critic film round 36)
                val rowAt = remember(lineWords) { androidx.compose.runtime.mutableStateMapOf<Int, Int>() }
                val lines = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
                val menuDensity = androidx.compose.ui.platform.LocalDensity.current
                // (scrolled on, a line comes to rest whole under the top fade, 42 dp down, so under a
                // pinned head the first line stands as far below it as at rest; the focus never
                // pivots lines to the middle, critic film rounds 35-36)
                // (32 dp: at 42 the first line stood 68 px under a pinned head, 55 at rest, critic
                // film round 37)
                val reservePx = with(menuDensity) { 32.dp.toPx() }
                val headClearPx = with(menuDensity) { 6.dp.toPx() }
                // (a section starts at the top whenever the line in focus lets it: the menu scrolls
                // to the section's first line, its head pinned over it, so no head stands over half
                // its lines with the rest gone up under it ("NEXT · SHL STUDIO" over "Remind me",
                // Record gone), critic film round 52)
                val rowH = remember(lineWords) { androidx.compose.runtime.mutableStateMapOf<Int, Int>() }
                var focusedRow by remember(lineWords) { mutableStateOf(-1) }
                val footReservePx = with(menuDensity) { 64.dp.toPx() }
                LaunchedEffect(focusedRow) {
                    val r = focusedRow
                    if (r < 0) return@LaunchedEffect
                    // (once the focus's own scroll and a line's growth have settled)
                    delay(220)
                    val head = headAt.keys.filter { it < r }.maxOrNull() ?: return@LaunchedEffect
                    if ((head + 1 until r).any { choices[it].first == CHOICE_DIVIDER }) return@LaunchedEffect
                    val firstRow = rowAt.keys.filter { it > head }.minOrNull() ?: return@LaunchedEffect
                    val target = ((rowAt[firstRow] ?: return@LaunchedEffect) - reservePx).roundToInt().coerceAtLeast(0)
                    val bottom = (rowAt[r] ?: return@LaunchedEffect) + (rowH[r] ?: 0)
                    val view = linesScroll.viewportSize
                    if (view <= 0 || linesScroll.maxValue <= 0 || target > linesScroll.maxValue) return@LaunchedEffect
                    if (bottom > target + view - footReservePx) return@LaunchedEffect
                    if (kotlin.math.abs(linesScroll.value - target) > 2) linesScroll.animateScrollTo(target)
                }
                val pinned by remember(lineWords) {
                    androidx.compose.runtime.derivedStateOf {
                        val y = linesScroll.value
                        if (y <= 0) null else {
                            val firstRow = rowAt.entries.filter { it.value >= y + reservePx - headClearPx }.minByOrNull { it.value }?.key
                            val section = if (firstRow == null) null else headAt.keys.filter { it < firstRow }.maxOrNull()
                            // (none while that head stands in its place, below the fade)
                            section?.takeIf { (headAt[it] ?: 0) - y < reservePx - headClearPx }
                        }
                    }
                }
                Box {
                OsMenuScroll(reservePx, with(menuDensity) { 64.dp.toPx() }) {
                Column(
                    Modifier
                        .heightIn(max = 384.dp)
                        // (and a chevron there: the fade fell on a gap and read as padding,
                        // critic film round 25)
                        .osMoreBelow { linesScroll.canScrollForward }
                        .osBottomFade(64.dp, clearFoot = 24.dp) { linesScroll.canScrollForward }
                        // (scrolled on, the lines melt in under the menu's head: a section's head
                        // stood cut in half against it, critic film round 28; over 40 dp, none of
                        // it in the top 12, so no half line can be read there, round 29)
                        // (with a head pinned there, its band clear of the lines a little longer, and
                        // the lines melting in over a longer reach under it: at 48 dp the first line
                        // stood whole 25 dp under the pinned head, closer than any head to its lines,
                        // critic film round 31)
                        // (with a head pinned, the lines go out under it over a short 12 dp, whole
                        // below that: over 68 dp the row just under the head stood at half ink and
                        // read as an action turned off, critic film round 34; an up chevron at the
                        // top right says what went up)
                        .osMoreAbove { linesScroll.value > 0 }
                        // (clear down to 30 dp, the room a head has over its first row at rest:
                        // at 26 the row stood 14 px under the pinned head, against 40 at rest,
                        // critic film round 35)
                        // (with a head pinned, nothing of a line above the first whole one's place:
                        // clear to 30 dp, at 23 the foot of "Play the recording" still printed under
                        // the pinned head, critic film round 39)
                        .osTopFade(32.dp, clear = if (pinned != null) 0.94f else 0.375f) { linesScroll.value > 0 }
                        .verticalScroll(linesScroll)
                        .onPlaced { lines[0] = it }
                ) {
                choices.forEachIndexed { index, (label, action) ->
                    if (label == CHOICE_DIVIDER) {
                        if (index in 1 until choices.lastIndex) Box(
                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f))
                        )
                        return@forEachIndexed
                    }
                    // (a small head over the lines about one programme: "NOW · SHL STUDIO", critic
                    // film round 23: the lines for two programmes were mixed)
                    if (label.startsWith(CHOICE_HEAD)) {
                        Text(
                            label.removePrefix(CHOICE_HEAD).uppercase(),
                            color = Color.White.copy(alpha = 0.5f),
                            fontFamily = com.lumera.app.ui.theme.GlassFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.2.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(start = 12.dp, end = 12.dp, top = if (index == 0) 0.dp else 10.dp, bottom = 6.dp)
                                .onPlaced { c ->
                                    // (where the head stands among the lines, the scroll aside)
                                    lines[0]?.takeIf { it.isAttached && c.isAttached }?.let { headAt[index] = it.localPositionOf(c, androidx.compose.ui.geometry.Offset.Zero).y.roundToInt() }
                                }
                                // (gone while it is the one pinned, or up under the fade: half a
                                // head showed there under its pinned copy)
                                .graphicsLayer {
                                    val y = linesScroll.value
                                    // (never gone with no head pinned in its place)
                                    alpha = if (pinned == index || (pinned != null && y > 0 && (headAt[index] ?: Int.MAX_VALUE) - y < reservePx - headClearPx)) 0f else 1f
                                }
                        )
                        return@forEachIndexed
                    }
                    OsChoiceRow(
                        label,
                        (if (index == focusAt) Modifier.focusRequester(first) else Modifier).then(
                            Modifier.onPlaced { c ->
                                lines[0]?.takeIf { it.isAttached && c.isAttached }?.let { rowAt[index] = it.localPositionOf(c, androidx.compose.ui.geometry.Offset.Zero).y.roundToInt() }
                                rowH[index] = c.size.height
                            }
                                .onFocusChanged { if (it.isFocused) focusedRow = index }
                        ).then(
                            if (onStep == null) Modifier else Modifier.onPreviewKeyEvent { e ->
                                val right = e.key == Key.DirectionRight
                                if (e.type != KeyEventType.KeyDown || (!right && e.key != Key.DirectionLeft)) false
                                else onStep(label, right)
                            }
                        )
                    ) {
                        // (OK on a value line steps it on, as Right does, the menu staying open)
                        if (onStep == null || !label.startsWith(CHOICE_STEP) || !onStep(label, true)) { onDismiss(); action() }
                    }
                    if (index < choices.lastIndex && choices[index + 1].first != CHOICE_DIVIDER) Spacer(Modifier.height(6.dp))
                }
                }
                }
                pinned?.let { at ->
                    Text(
                        choices[at].first.removePrefix(CHOICE_HEAD).uppercase(),
                        color = Color.White.copy(alpha = 0.5f),
                        fontFamily = com.lumera.app.ui.theme.GlassFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 12.dp, end = 40.dp, top = 2.dp)
                    )
                }
                }
            }
        }
        LaunchedEffect(Unit) {
            delay(80)
            runCatching { first.requestFocus() }
        }
        return
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            guard
                .width(460.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(NeonPalette.Night)
                .border(1.dp, NeonPalette.Magenta.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            NeonText(title, style = NeonType.headline(22.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            choices.filter { it.first != CHOICE_DIVIDER && !it.first.startsWith(CHOICE_HEAD) }.forEachIndexed { index, (label, action) ->
                NeonButton(
                    label,
                    Modifier.fillMaxWidth().then(if (index == 0) Modifier.focusRequester(first) else Modifier),
                    { onDismiss(); action() },
                    quiet = index > 0
                )
            }
            NeonButton("Cancel", Modifier.fillMaxWidth(), onDismiss, quiet = true)
        }
    }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { first.requestFocus() }
    }
}

/** OS: one line of [ChoiceDialog]'s glass menu: its icon (told by what it does) and its words. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun OsChoiceRow(line: String, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    // (a value line: ‹ › round its value, Left and Right step it, CHOICE_STEP)
    val step = line.startsWith(CHOICE_STEP)
    val label = if (step) line.substring(CHOICE_STEP.length) else line
    val lit by animateFloatAsState(if (focused) 1f else 0f, androidx.compose.animation.core.tween(150), label = "choiceRow")
    val ink = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.88f), Color(0xFF0A1726), lit)
    // (a line marked with its state, as the Recordings list's are: CHOICE_MARK, then a letter)
    val mark = if (label.length > 2 && label.startsWith(CHOICE_MARK)) label[1] else null
    val marked = if (mark != null) label.substring(2) else label
    // (a marked line may have a second, grey line: "Football Tonight" over "Tonight 02:40 · every time")
    val words = marked.substringBefore('\n')
    val below = marked.substringAfter('\n', "").ifEmpty { null }
    val icon = when {
        mark == 'r' -> Icons.Rounded.FiberManualRecord
        mark == 'e' -> Icons.Rounded.FiberSmartRecord
        mark == 's' -> Icons.Rounded.Schedule
        // (kept: a tray, as the guide marks it; ▶ is Play's alone, critic film round 29)
        // (the guide's red dot with a tick now, the same mark in both: five marks for three
        // states, critic film round 34)
        mark == 'k' -> Icons.Rounded.CheckCircle
        mark == 'w' -> Icons.Rounded.CheckCircleOutline
        mark == 'x' -> Icons.Rounded.Close
        // (another airing: a bell to set, a struck bell once set)
        mark == 'b' -> Icons.Outlined.NotificationAdd
        mark == 'n' -> Icons.Outlined.NotificationsOff
        mark != null -> null
        // (a stack for how many are kept and the repeat arrows for repeats: the clock is "Earlier
        // on" and the alert badge read as a warning, critic film round 28)
        label.startsWith("Keep\t") -> Icons.Outlined.Layers
        label.startsWith("Records\t") -> Icons.Rounded.Repeat
        label.startsWith("Watch from the start") -> Icons.Rounded.Replay
        // (the multiview's own line had none: it stood as words alone among icons, round 23)
        // (opening it its own mark, the grid going big: one grid for Add and Open said nothing of
        // the difference, critic film round 60; the four corners of the whole screen, where the
        // two arrows read as "open elsewhere", round 61)
        label.startsWith("Open multiview") -> Icons.Outlined.Fullscreen
        // (adding to it the same grid: a list-plus beside the grid read as two features, critic
        // film round 25; drawn in outline as the bells and stars beside it, round 32)
        label.startsWith("Add to multiview") || label.startsWith("Remove from multiview") -> Icons.Outlined.GridView
        label.startsWith("Skip this one") -> Icons.Rounded.SkipNext
        label.startsWith("Earlier on ") -> Icons.Rounded.History
        // (a programme from the archive: "18:00  ·  Morning Skate")
        label.length > 5 && label[2] == ':' && label[0].isDigit() -> Icons.Rounded.Replay
        label.startsWith("About the ") -> Icons.Outlined.Info
        label.startsWith("Remind me") -> Icons.Outlined.NotificationAdd
        label.startsWith("Cancel reminder") -> Icons.Outlined.NotificationsOff
        label.startsWith("Stop reminding") -> Icons.Outlined.NotificationsOff
        label == "Add to Favourites" || label == "Add to favourites" -> Icons.Rounded.StarBorder
        label == "Remove from Favourites" || label == "Remove from favourites" -> Icons.Rounded.Star
        label.startsWith("Add to ") -> Icons.AutoMirrored.Rounded.PlaylistAdd
        label.startsWith("Remove from ") -> Icons.Rounded.PlaylistRemove
        label.startsWith("New list") -> Icons.Rounded.Add
        label.startsWith("Delete") -> Icons.Rounded.DeleteOutline
        label.startsWith("Hide") -> Icons.Rounded.VisibilityOff
        // (an episode's menu on a series page)
        label == "Choose a source" -> Icons.Rounded.Tune
        label == "Story so far" -> Icons.Rounded.AutoStories
        label == "Mark as watched" -> Icons.Rounded.CheckCircleOutline
        label == "Mark as unwatched" -> Icons.Rounded.RemoveDone
        label == "Mark watched up to here" -> Icons.Rounded.DoneAll
        label.startsWith("Show") -> Icons.Rounded.Visibility
        // (a title's rating, from its page)
        label == "Love it" -> Icons.Rounded.FavoriteBorder
        label == "Like it" -> com.lumera.app.ui.player.os.OsThumbs.UpOpen
        label == "Not for me" -> com.lumera.app.ui.player.os.OsThumbs.DownOpen
        label == "Remove rating" -> Icons.Rounded.Close
        // (a ticket's menu: whom it was seen with)
        label.startsWith("Watched with ") -> Icons.Outlined.PersonAdd
        label == "Stamp it with a word" || label == "Another word for it" -> Icons.Rounded.Approval
        label.startsWith("Not with ") -> Icons.Outlined.PersonRemove
        label.startsWith("Clear from ") -> Icons.Rounded.Close
        // (and a match's: how it went, and the match again)
        label == "Tell me how it ended" -> Icons.Rounded.Flip
        label == "Watch it again" -> Icons.Rounded.Replay
        label.startsWith("Play on from ") -> Icons.Rounded.PlayArrow
        // (the goals so far in a match)
        label.contains("\u2019s goal  \u00B7  ") || label.startsWith("A goal  \u00B7  ") -> Icons.Rounded.SportsHockey
        label == "Back to live" -> Icons.Rounded.SkipNext
        // (a recording's lines, OS on the box)
        // (every airing: a dot in its ring, one airing the dot alone: the two read the same,
        // critic film round 25)
        // (the offer in the legend's rule shape, a dot in a full ring, in the line's own ink: the
        // dot with its crescent read as a switch, critic film round 39)
        label.startsWith("Record every") -> Icons.Rounded.RadioButtonChecked
        label == "Keep recording 30 min past the end" -> Icons.Rounded.MoreTime
        label == "End the recording on time" -> Icons.Rounded.Schedule
        label.startsWith("Record") -> Icons.Rounded.FiberManualRecord
        label.startsWith("Stop recording") || label.startsWith("Cancel recording") -> Icons.Rounded.Stop
        label.startsWith("Play from the start") -> Icons.Rounded.Replay
        label == "Play" || label.startsWith("Play the recording") || label.startsWith("Play from ") -> Icons.Rounded.PlayArrow
        else -> null
    }
    // (a second line shown on the line in focus only lets the line be one line tall without it:
    // held at two lines' height, the bell floated under "Today 14:10", critic film round 32)
    val onFocusOnly = below?.startsWith(CHOICE_ON_FOCUS) == true
    // (and now never grown: the key's words stand at the line's right end in focus, as a value
    // stands on a value line; grown to two lines in focus, each Down traded 20 px between two
    // lines, the jump the season row had, critic film round 54)
    val twoLines = below != null && !onFocusOnly
    val rowHeight by androidx.compose.animation.core.animateDpAsState(if (twoLines) 56.dp else 42.dp, androidx.compose.animation.core.tween(150), label = "choiceRowHeight")
    // (grown to two lines in focus, it is brought into view again at its new height: scrolled to
    // at one line's, its foot lay under the menu's foot fade, critic film round 37)
    val bring = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(focused, onFocusOnly) {
        if (focused && onFocusOnly) {
            delay(170)
            runCatching { bring.bringIntoView() }
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(rowHeight)
            .then(if (onFocusOnly) Modifier.bringIntoViewRequester(bring) else Modifier)
            .clip(RoundedCornerShape(12.dp))
            .background(androidx.compose.ui.graphics.lerp(Color.Transparent, Color(0xF2F4F9FF), lit))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .focusable(interactionSource = interaction)
            .padding(horizontal = 12.dp)
    ) {
        // (recording in the red of LIVE: white, the dot and the square read as radio buttons,
        // critic film round 23)
        // (red for a state only, recording, set or kept; an offer, "Record", "Record every",
        // "Stop recording", in the line's own ink: offers in the states' red said they were already
        // set, critic film round 38)
        val red = mark != null && (mark == 'r' || mark == 'e' || mark == 'k')
        // (a record-every rule and a set recording in the guide's own red marks, a dot in a ring
        // and a ring: the menu's crescent icon and clock were two more marks for the same states,
        // critic film round 37)
        val recMark = when (mark) {
            'e' -> 'e'
            's' -> 's'
            else -> null
        }
        if (recMark != null) Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { OsRecMark(recMark, Modifier.size(15.dp)) }
        else if (icon != null) Icon(icon, contentDescription = null, tint = if (red) OsRecRed else ink.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
        else Spacer(Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        // (a value line's words between ‹ ›: the chevrons say Left and Right step it, faint at
        // rest, full in focus, as the Settings value rows of the OS)
        val head: @Composable () -> Unit = {
            if (!step && onFocusOnly && below != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // (the key's words only while in focus, so the lines at rest keep their whole width:
                // "Tonight 23:30 – 00:00 · in 5 h 14 …" was cut for a hint not shown; in focus
                // "· in …" gives way first, critic film round 54's shots)
                // (first to whole hours, "in 5 h", then off: never a line ending in "…", critic
                // film round 55; to the nearest half hour, "in 5½ h", round 57)
                val soonCut = "  \u00B7  in "
                val soonShort = remember(words) {
                    if (!words.contains(soonCut)) words
                    else words.substringBeforeLast(soonCut) + soonCut + (osHalfHours(words.substringAfterLast(soonCut)) ?: words.substringAfterLast(soonCut))
                }
                var soonStep by remember(words) { mutableStateOf(0) }
                val shownWords = if (!focused || !words.contains(soonCut)) words else when (soonStep) {
                    0 -> words
                    1 -> soonShort
                    else -> words.substringBeforeLast(soonCut)
                }
                Text(
                    shownWords, color = ink, fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    onTextLayout = { if (focused && soonStep < 2 && it.hasVisualOverflow && words.contains(soonCut)) soonStep = if (soonStep == 0 && soonShort != words) 1 else 2 }
                )
                val hint = below.removePrefix(CHOICE_ON_FOCUS)
                val hintOk = hint.startsWith("OK ")
                if (focused || lit > 0.01f) Row(
                    Modifier
                        .padding(start = 10.dp)
                        .graphicsLayer { alpha = lit }
                        .semantics(mergeDescendants = true) { contentDescription = "$hint this airing" },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hintOk) {
                        Box(
                            Modifier
                                .height(22.dp)
                                .background(ink.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                                .border(1.dp, ink.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("OK", color = ink.copy(alpha = 0.85f), fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                        Spacer(Modifier.width(7.dp))
                    }
                    Text(if (hintOk) hint.removePrefix("OK ") else hint, color = ink.copy(alpha = 0.7f), fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                }
            }
            // (a line with a quiet value at its right, "Football Tonight\tin 2½ h": the name cut
            // first, the value whole)
            else if (!step && '\t' in words) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(words.substringBefore('\t'), color = ink, fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                Text(words.substringAfter('\t'), color = ink.copy(alpha = 0.66f), fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                // (ending where the value lines' values end, inside their chevron's room: 16 px in
                // here against 43 px for "Every one", critic film round 63)
                Spacer(Modifier.width(20.dp))
            }
            else if (!step) Text(words, color = ink, fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // (a named value, "Keep\tLast 10": the name on the menu's line, the value at the right
            // between its chevrons, as a TV's settings rows; at rest the chevrons go, the value
            // stays where it is)
            else if ('\t' in words) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val chevron = ink.copy(alpha = 0.85f * lit)
                Text(words.substringBefore('\t'), color = ink, fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = chevron, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(2.dp))
                Text(words.substringAfter('\t'), color = ink.copy(alpha = 0.72f + 0.28f * lit), fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                Spacer(Modifier.width(2.dp))
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = chevron, modifier = Modifier.size(18.dp))
            }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                // (on the line in focus only: at rest ‹ › on every value line read as a row of
                // switches, critic film round 49)
                val chevron = ink.copy(alpha = 0.85f * lit)
                Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = chevron, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(2.dp))
                Text(words, color = ink, fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(2.dp))
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = chevron, modifier = Modifier.size(18.dp))
            }
        }
        if (below == null || !twoLines) head()
        else Column {
            head()
            // (a key's words only on the line in focus: "OK reminds you of this one" stood
            // under every airing, critic film round 31)
            // (a line that opens with the arrow keys draws them as a small keycap, as every other
            // hint does: "◄ ► changes how many are kept" was two bare glyphs, critic film round 41)
            // (words kept on every line, then a key's words on the line in focus only, after the
            // mark in the middle: "Reminder set · OK takes it off" stood under each AGAIN line
            // while the focus was on TEAMS, its OK a plain word, critic film round 53)
            val whole = below.removePrefix(CHOICE_ON_FOCUS)
            val cut = whole.indexOf(CHOICE_ON_FOCUS)
            val rawLine = if (cut > 0) whole.substring(0, cut) else whole
            // (a state mark at the head of the grey line, CHOICE_MARK and its letter: the icon
            // column keeps what OK does, critic film round 60)
            val recLead = rawLine.takeIf { it.length > 2 && it.startsWith(CHOICE_MARK) }?.get(1)
            val line = if (recLead != null) rawLine.substring(2) else rawLine
            val tail = if (cut > 0) whole.substring(cut + CHOICE_ON_FOCUS.length) else null
            val arrows = "\u25C0 \u25B6 "
            // (and one that opens with OK, its keycap: "OK reminds you of this one" was the one
            // hint in plain words, critic film round 45)
            @Composable
            fun okCap() {
                Box(
                    Modifier
                        .height(20.dp)
                        .background(ink.copy(alpha = 0.12f), RoundedCornerShape(5.dp))
                        .border(1.dp, ink.copy(alpha = 0.18f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("OK", color = ink.copy(alpha = 0.85f), fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.width(6.dp))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = if (onFocusOnly) Modifier.graphicsLayer { alpha = lit } else Modifier
            ) {
                if (recLead == 'e' || recLead == 's') {
                    OsRecMark(recLead, Modifier.size(11.dp))
                    Spacer(Modifier.width(5.dp))
                }
                if (line.startsWith(arrows)) {
                    // (the arrows drawn as icons, centred: as text they sat 4 px tall on the cap's
                    // foot, an empty grey box, critic film round 42)
                    Row(
                        Modifier
                            .height(18.dp)
                            .background(ink.copy(alpha = 0.12f), RoundedCornerShape(5.dp))
                            .border(1.dp, ink.copy(alpha = 0.18f), RoundedCornerShape(5.dp))
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.ArrowLeft, contentDescription = null, tint = ink.copy(alpha = 0.82f), modifier = Modifier.size(16.dp))
                        Icon(Icons.Rounded.ArrowRight, contentDescription = null, tint = ink.copy(alpha = 0.82f), modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                }
                val okKey = line.startsWith("OK ")
                if (okKey) okCap()
                // (how soon, "· in 2 h 37 min", gives way when the line would be cut: the rest of
                // the airing says more, critic film round 53's Recordings line cut "in 2 h 37…")
                // (first to whole hours, "· in 2 h", as the menus' lines step: Recordings' rule
                // line lost its countdown whole where "in 2 h" fitted, critic film round 56)
                val soonCut = "  \u00B7  in "
                var soonStep by remember(line) { mutableStateOf(0) }
                Text(
                    line.removePrefix(arrows).let { if (okKey) it.removePrefix("OK ") else it }
                        .let {
                            if (soonStep == 0 || !it.contains(soonCut)) it
                            else if (soonStep == 1) it.substringBeforeLast(soonCut) + soonCut + (osHalfHours(it.substringAfterLast(soonCut)) ?: it.substringAfterLast(soonCut))
                            else it.substringBeforeLast(soonCut)
                        },
                    color = ink.copy(alpha = 0.62f), fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    onTextLayout = {
                        if (soonStep < 2 && it.hasVisualOverflow && line.contains(soonCut)) {
                            val hours = osHalfHours(line.substringAfterLast(soonCut)) != null
                            soonStep = if (soonStep == 0 && hours) 1 else 2
                        }
                    }
                )
                if (tail != null) {
                    Row(Modifier.graphicsLayer { alpha = lit }, verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(12.dp))
                        val tailOk = tail.startsWith("OK ")
                        if (tailOk) okCap()
                        Text(
                            if (tailOk) tail.removePrefix("OK ") else tail,
                            color = ink.copy(alpha = 0.62f), fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** A line of text typed with the TV's keyboard (or a phone's Google TV remote). */
@Composable
private fun TextDialog(title: String, initial: String, onChange: (String) -> Unit, onDone: (String) -> Unit, action: String) {
    var text by remember { mutableStateOf(initial) }
    val field = remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Dialog(onDismissRequest = { onDone(text) }) {
        Column(
            Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(NeonPalette.Night)
                .border(1.dp, NeonPalette.Magenta.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            NeonText(title, style = NeonType.headline(22.sp))
            androidx.compose.foundation.text.BasicTextField(
                value = text,
                onValueChange = { text = it; onChange(it) },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = NeonPalette.Text, fontSize = 20.sp),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(com.lumera.app.os.OsOn.lit),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { keyboard?.hide(); onDone(text) }),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.35f))
                    .border(1.5.dp, com.lumera.app.os.OsOn.lit.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .focusRequester(field)
                    .semantics { contentDescription = title }
            )
            NeonButton(action, Modifier.fillMaxWidth(), { keyboard?.hide(); onDone(text) })
        }
    }
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { field.requestFocus() }
        keyboard?.show()
    }
}

/** In [ChoiceDialog]'s choices: not a line to choose but a hairline between two groups. */
internal const val CHOICE_DIVIDER = "\u2500"

/** In [ChoiceDialog]'s choices: a label starting with this is a small head, not a line to choose. */
internal const val CHOICE_HEAD = "\u2063"

/** Before a menu line's second line: shown on the line in focus only (an invisible mark). */
internal const val CHOICE_ON_FOCUS = "\u2062"

/**
 * Before a choice's words, with a letter after it, the line's state as its icon: r recording now,
 * e kept every time, s set, k kept, w kept and watched, x not kept (the Recordings list); b another airing to be reminded of, n one already reminded of (the channel menu).
 */
internal const val CHOICE_MARK = "\u2064"

/** A menu line that steps through values with Left and Right (the menu's onStep says how). */
internal const val CHOICE_STEP = "\u2061"

/**
 * Neon Tokyo OS: a menu's lines scroll only as far as the line in focus needs, and come to rest
 * whole: [topPx] under the top (clear of its fade, where a pinned head stands) and [footPx] over
 * the foot (clear of the fade while more lies below), never pivoted to the middle as the TV's
 * lists are (critic film rounds 35-36: the line under a pinned head stood closer than at rest).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun OsMenuScroll(topPx: Float, footPx: Float, content: @Composable () -> Unit) {
    val spec = remember(topPx, footPx) {
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val top = topPx.coerceAtMost(containerSize / 3f)
                val foot = footPx.coerceAtMost(containerSize / 3f)
                val end = offset + size
                return when {
                    size > containerSize - top - foot -> offset - top
                    offset < top -> offset - top
                    end > containerSize - foot -> end - (containerSize - foot)
                    else -> 0f
                }
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides spec,
        content = content
    )
}
