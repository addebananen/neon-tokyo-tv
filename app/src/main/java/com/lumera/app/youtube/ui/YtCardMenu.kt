package com.lumera.app.youtube.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.FilterFrames
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.Job
import com.lumera.app.ui.motion.osTopFade
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: OK held on a YouTube card opens what you can do with it, as YouTube's TV app
 * does (play or listen, play next, queue, Watch later, a playlist, the channel, not interested).
 */
/** Neon Tokyo OS: does one of the card menu's moves ([CardAction]) with no menu: the activity's own hand. */
internal val LocalCardMove = androidx.compose.runtime.staticCompositionLocalOf<(YtVideo, CardAction) -> Unit> { { _, _ -> } }

object YtCardMenu {
    val shown = MutableStateFlow<YtVideo?>(null)

    /** Where the menu was asked from: a card, the song playing (Now Playing's More), or a song in Up next. */
    enum class Place { Card, Playing, Queue }
    var place = Place.Card
        private set

    /** Neon Tokyo OS: where Now Playing's More button stands on screen (its menu opens above it). */
    var playingButton: androidx.compose.ui.geometry.Rect? = null
    /** Neon Tokyo OS: where Now Playing's queue pane stands (a song's menu there opens inside it). */
    var queuePane: androidx.compose.ui.geometry.Rect? = null

    /** Neon Tokyo OS: the menu was asked on the page itself (its "Open" is left out). */
    var onPage = false
        private set
    /** Neon Tokyo OS: the show's page in front: its episodes, in their order. */
    var episodes: List<YtVideo> = emptyList()

    /** Neon Tokyo OS: the TV's own playlist the card was shown in (its menu acts on that one). */
    var listKey: String? = null
        private set
    /** Neon Tokyo OS: asked on a card in this TV's own Watch later (the watched ones can be cleared). */
    var later = false
        private set
    /** Neon Tokyo OS: asked on that list's own page ("Open" left out). */
    var listPage = false
        private set

    /** Neon Tokyo OS: the menu shows Share's code in its rows' place (Back goes back to the rows). */
    val sharing = MutableStateFlow(false)

    /** Neon Tokyo OS, signed in: the row or page of one of the account's lists the card was shown in. */
    internal var account: com.lumera.app.youtube.YtRow? = null
        private set
    /** Neon Tokyo OS, signed in: whether the card's channel was followed as the menu opened (what its row says is what it does); null: not known. */
    var follows: Boolean? = null
        private set

    /** Neon Tokyo OS: the row the card stands in, where rows can be arranged. */
    internal var row: RowSpot? = null
        private set

    /** Neon Tokyo OS: what OK on the card itself does (null: asked from no card of a row). */
    internal var plays: (() -> Unit)? = null
        private set

    /** Neon Tokyo OS: the album or artist whose songs are being asked for to play, by its card's id. */
    internal val working = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    /** Neon Tokyo OS: one of the menu's moves done from a button of its own (the search's Top result), as from a card. */
    internal fun asCard() { place = Place.Card; onPage = false; listKey = null; listPage = false; later = false; account = null; row = null }

    internal fun ask(video: YtVideo, from: Place = Place.Card, page: Boolean = false, list: String? = null, listPage: Boolean = false, later: Boolean = false, account: com.lumera.app.youtube.YtRow? = null, plays: (() -> Unit)? = null, row: RowSpot? = null) {
        sharing.value = false
        this.row = row
        this.plays = plays
        this.later = later
        this.account = account
        follows = if (video.kind == YtVideo.Kind.Channel) com.lumera.app.youtube.YtEngine.subscribedTo?.let { (video.channelId ?: video.id) in it } else null
        place = from
        onPage = page
        listKey = list
        this.listPage = listPage
        shown.value = video
        if (com.lumera.app.youtube.ui.artistOf(video) == null) com.lumera.app.youtube.YtWhose.want(video, channelName(video))
        // (and the song's record is read ahead while its menu is up)
        if (com.lumera.app.os.NeonOs.active && video.kind == YtVideo.Kind.Music) com.lumera.app.youtube.YtMusicApi.albumOf(video.id)?.let { id -> com.lumera.app.youtube.YtPagesKept.warm(com.lumera.app.youtube.YtMusicApi.albumCard(video, id, "")) }
        android.util.Log.i("NeonYouTube", "card menu: ${video.kind} ${video.id} ($from)")
    }

    /** Neon Tokyo OS: where a menu that just closed was asked from (Now Playing puts its focus back by it). */
    val closedFrom = kotlinx.coroutines.flow.MutableSharedFlow<Place>(extraBufferCapacity = 1)

    /** Whether [v] is what Home leads with because one let its channel, show or list lead. */
    internal var ledBy: (YtVideo) -> Boolean = { false }

    /** A screen closes: nothing of it is held here. */
    internal fun letGo() { if (shown.value == null) { plays = null; row = null } }

    /** When a menu last closed ([android.os.SystemClock.uptimeMillis]). */
    var closedAt = 0L
        private set

    fun close() {
        val was = shown.value
        shown.value = null
        if (was != null) closedAt = android.os.SystemClock.uptimeMillis()
        sharing.value = false
        if (was != null) closedFrom.tryEmit(place)
    }
}

/** What the card menu does; the screen that shows it carries each one out. */
enum class CardAction {
    Play, Listen, PlayNext, AddToQueue, WatchLater, SaveToPlaylist, Channel, NotInterested, Open, SaveToLibrary,
    StartRadio, MoveUp, MoveDown, Remove, Dislike, Party,
    /** Neon Tokyo OS: a queued song taken up, carried with the arrows and put down ([QueueCarry]). */
    Carry,
    /** Neon Tokyo OS: a song left out of the mixes for having been skipped twice, let back ([com.lumera.app.youtube.MusicListens.letBack]). */
    LetBack,
    /** Neon Tokyo OS: an artist played most here, wanted more, or all that is known of them let go ([com.lumera.app.youtube.MusicListens.artistsRow]). */
    MoreOf, ForgetArtist,
    /** Neon Tokyo OS: the song liked, from its card or its row in the queue. */
    Like,
    /** Neon Tokyo OS: told when the card's channel goes live, or no longer ([com.lumera.app.youtube.YtBells]). */
    Bell,
    /** Neon Tokyo OS: the album a YouTube Music song is on. */
    Album,
    /** Neon Tokyo OS: an episode on its show's page said to be watched, or not, or all of them up to it. */
    Seen, NotSeen, SeenTo,
    /** Neon Tokyo OS: a channel, a record or a list by one's own name for it ([com.lumera.app.youtube.YtMine.call]). */
    OwnName,
    /** Neon Tokyo OS: a card out of Continue watching ([com.lumera.app.youtube.YtLetGo]). */
    LetGo,
    /** Neon Tokyo OS: a search for the card's channel by its name, when its page isn't known. */
    MoreFrom,
    /**
     * Neon Tokyo OS: a YouTube Music album's, playlist's or artist's songs from its card, without
     * opening its page (function critic round 7 found Open its menu's one choice).
     */
    PagePlay, PageShuffle, PagePlayNext, PageAddToQueue, PageRadio,
    /** Neon Tokyo OS: a record left partway goes on from there, or shows where it plays ([com.lumera.app.youtube.YtMarks]). */
    PageGoOn,
    /** Neon Tokyo OS: the song's artist rests a month from the picks and the radios, or is let back ([com.lumera.app.youtube.MusicListens.rest]). */
    LessOf,
    /** Neon Tokyo OS: what has been seen to its end taken out of this TV's own Watch later. */
    ClearWatched,
    /** Neon Tokyo OS: the songs queued by hand taken out at once (a party's guests' songs stay). */
    ClearQueue,
    /** Neon Tokyo OS: the song's link as a QR a phone's camera opens (the menu shows it in its own place). */
    Share,
    /** Neon Tokyo OS: Now Playing's sleep timer; OK steps it on and the menu stays open. */
    Sleep,
    /** Neon Tokyo OS: what the screen looks like while the music has it, chosen on it ([RestLook]). */
    RestLook,
    /** Neon Tokyo OS: Now Playing's fade between songs; OK steps it on (Off, 3, 6, 10 s) and the menu stays open. */
    SongFade,
    /** Neon Tokyo OS: which way the radio after the queue leans; OK steps it on and the menu stays open. */
    RadioLeans,
    /** Neon Tokyo OS, signed out: a channel's card followed on this TV, or let go. */
    Follow,
    /** Neon Tokyo OS, signed out: a song taken out of Liked on this TV. */
    Unlike,
    /** Neon Tokyo OS, signed out: a video taken out of History on this TV. */
    Forget,
    /** Neon Tokyo OS, signed out: the TV's own playlist the card is in, opened as a page (Play all, Shuffle). */
    OpenList,
    /** Neon Tokyo OS, signed out: the card taken out of the TV's own playlist it is in. */
    LeaveList,
    /** Neon Tokyo OS, signed out: the TV's own playlist the card is in let go whole (asked twice). */
    DropList,
    /** Neon Tokyo OS, signed out: the song now and what is up next kept as a playlist on this TV. */
    SaveQueue,
    /** Neon Tokyo OS, signed out: a video turned down or disliked on this TV let back into the rows. */
    Restore,
    /** Neon Tokyo OS, signed out: the card one place up or down in the TV's own playlist whose page it is on. */
    ListUp, ListDown,
    /** Neon Tokyo OS: a card of the TV's own playlist played from its first (the Library's row of them). */
    PlayList,
    /** Neon Tokyo OS: the card's channel never recommended on this TV, or let back (function critic round 39). */
    NotChannel, RestoreChannel,
    /** Neon Tokyo OS: an episode's card: the first one of its show, found on its channel ([com.lumera.app.youtube.YtSeries]). */
    FromFirst,
    /** ... and the page of all of them, in order ([com.lumera.app.youtube.YtShows]). */
    Episodes,
    /** Neon Tokyo OS: a page of videos like the card's: what YouTube puts beside it, those about the same first. */
    Alike,
    /** Neon Tokyo OS, signed in: a video taken out of the account's list it was shown in: Watch later, the likes, a playlist, the history. */
    LeaveAccount,
    /** Neon Tokyo OS, signed in: what has been seen to its end taken out of the account's Watch later. */
    ClearAccount,
    /** Neon Tokyo OS: a playlist's card played from its first, or mixed, all of it. */
    CardPlay, CardShuffle,
    /** Neon Tokyo OS: a playlist's card given another name, the account's or this TV's own. */
    RenameList,
    /** Neon Tokyo OS, signed in: a playlist deleted, or someone else's let out of the library (asked twice). */
    DropAccount,
    /** Neon Tokyo OS, signed in: a channel's card followed on the account, or no longer. */
    Subscribe,
    /** Neon Tokyo OS: the row the card stands in taken up and carried with the arrows, left out of the page, and all those left out back ([com.lumera.app.youtube.YtMine]). */
    CarryRow, LeaveRowOut, BringRows,
    /** Neon Tokyo OS: the card carried along the row of one's own, and that row's own name. */
    CarryCard, NameRow,
    /** Neon Tokyo OS: that row in larger cards, or as the others are. */
    LargeRow,
    /** Neon Tokyo OS: a frame kept ([com.lumera.app.youtube.YtFrames]) put among the TV's own photos. */
    ToPhotos,
    /** Neon Tokyo OS: a channel, a show, a record or a list kept by the door, or away from there. */
    Door,
    /** Neon Tokyo OS: the card in a row of one's own on Home, or out of it; what one lets lead Home, or Home itself again ([com.lumera.app.youtube.YtMine]). */
    OwnRow, LeadHome,
    /** Neon Tokyo OS: the sleeve hung on one's own wall for good, or taken down. */
    Hang,
    /** Neon Tokyo OS: the card's picture is what its list on this TV wears, or the list's first again. */
    ListCover
}

/** Neon Tokyo OS: the row a card stands in, on a page whose rows are one's own to arrange. */
internal class RowSpot(/** its name (""): it can't be moved */ val name: String, /** whether it can go: a page keeps a few */ val goes: Boolean, /** how many are left out of the page */ val out: Int,
    val carry: () -> Unit, val leave: () -> Unit, val back: () -> Unit,
    /** a card of the row of one's own carried along it, and that row named (null: another row) */ val card: ((YtVideo) -> Unit)? = null, val call: (() -> Unit)? = null)
internal val LocalYtRowSpot = androidx.compose.runtime.compositionLocalOf<RowSpot?> { null }

/** Neon Tokyo OS: [actions], and after them what the card can be on one's own pages. */
private fun withOwn(video: YtVideo, place: YtCardMenu.Place, actions: List<Pair<CardAction, String>>): List<Pair<CardAction, String>> {
    if (!com.lumera.app.os.NeonOs.active || place != YtCardMenu.Place.Card) return actions
    val mine = com.lumera.app.youtube.YtMine
    return actions + buildList {
        val list = YtCardMenu.listKey
        if (list != null && list.startsWith("p") && com.lumera.app.youtube.YtLocalLists.items(list).let { l -> l.size > 1 && l.any { it.id == video.id } }) {
            val worn = mine.coverOf(list)
            // (the first one is the cover as it is)
            if (worn == video.id) add(CardAction.ListCover to "Use the first one as the cover again")
            else if (worn != null || com.lumera.app.youtube.YtLocalLists.items(list).first().id != video.id) add(CardAction.ListCover to "Use as the cover")
        }
        if (mine.doorFits(video)) add(CardAction.Door to when {
            // ("the door" was a riddle; critic round 78)
            mine.byDoor(video.id) -> "Take the shortcut away"
            else -> mine.doorGives()?.let { "Shortcut at the top right, for ${nameCut(com.lumera.app.youtube.YtLists.nameOf(it))}" } ?: "Shortcut at the top right"
        })
        if (mine.doorFits(video) && !video.id.startsWith(com.lumera.app.youtube.YtShows.CARD) && com.lumera.app.youtube.YtLocalLists.keyOfCard(video.id) == null && actions.none { it.first == CardAction.RenameList })
            add(CardAction.OwnName to "Your own name and colour")
        // (the channel, show or list, and the video it leads with)
        if (mine.leadFits(video)) add(CardAction.LeadHome to if (mine.leadsHome()?.id == video.id) "Let Home choose what leads" else if (video.id.startsWith(com.lumera.app.youtube.YtFrames.CARD)) "Open Home on this picture" else "Let it lead Home")
        else if (YtCardMenu.ledBy(video)) add(CardAction.LeadHome to "Let Home choose what leads")
        if (mine.rowFits(video)) add(CardAction.OwnRow to if (mine.inRow(video.id)) "Take out of your row" else "Put in your row")
        if (mine.hangs(video.id)) add(CardAction.Hang to "Take it down from your wall") else if (mine.sleeve(video) != null) add(CardAction.Hang to "Hang on your wall")
        YtCardMenu.row?.let { r ->
            if (r.card != null && mine.inRow(video.id) && mine.rowIds().size > 1) add(CardAction.CarryCard to "Move it along the row")
            if (r.call != null) {
                add(CardAction.LargeRow to if (mine.large()) "Smaller cards in this row" else "Larger cards in this row")
                add(CardAction.NameRow to "Its name and colour")
            }
            if (r.name.isNotEmpty()) {
                add(CardAction.CarryRow to "Move this row")
                if (r.goes) add(CardAction.LeaveRowOut to "Leave out \u201C${nameCut(r.name)}\u201D")
            }
            if (r.out > 0) add(CardAction.BringRows to if (r.out == 1) "Bring back the row left out" else "Bring back the ${r.out} rows left out")
        }
    }
}

/** What is one's own about a card, at its menu's head as marks: the row it stands in, the door, the wall ([withOwn]). */
private val MARKS = listOf(CardAction.CarryRow, CardAction.Door, CardAction.OwnRow, CardAction.Hang, CardAction.LeadHome)

/**
 * One of them: lit while it is so, its name said under the card's own while it has the focus. They were
 * the last rows of the menu, below its foot (critic round 76: what he can shape was not found).
 */
@Composable
private fun OwnMark(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, /** said under it, always: a mark alone said nothing until one stood on it (whole-OS round 66) */ short: String, lit: Boolean, modifier: Modifier, onFocus: (Boolean) -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val on by androidx.compose.animation.core.animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 90 else 120), label = "mark")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Box(
        modifier.size(40.dp)
            .graphicsLayer { val z = 1f + 0.06f * on; scaleX = z; scaleY = z }
            .onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }
            .drawBehind {
                drawCircle(androidx.compose.ui.graphics.Color.White.copy(alpha = if (lit) 0.18f else 0.08f))
                if (on > 0.01f) drawCircle(Yt.GlowCore, alpha = on)
            }
            .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Icon(icon, label, tint = androidx.compose.ui.graphics.lerp(if (lit) Yt.Red else Yt.Text, Yt.Night, on), modifier = Modifier.size(20.dp))
    }
    Text(short, style = Yt.body(11.sp, if (focused) Yt.Text else Yt.Muted, FontWeight.Medium), maxLines = 1, modifier = Modifier.padding(top = 3.dp))
    }
}

private class Hold { var job: Job? = null; var fired = false }

/** OK was held on something: its lift was kept from the button, which then lets the next press by once, as if nothing had the focus. */
internal object OkHeld { @Volatile var fresh = false }

/**
 * Neon Tokyo OS: OK held on a card (half a second, or the remote's own long press) calls [onHold]
 * instead of a click; a short press is still the card's own click.
 */
@Composable
internal fun Modifier.holdForMenu(/** OK goes down on it: what the press opens can begin (critic round 76) */ onPress: () -> Unit = {}, onHold: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val hold = remember { Hold() }
    return onPreviewKeyEvent { e ->
        if (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter) return@onPreviewKeyEvent false
        when (e.type) {
            KeyEventType.KeyDown -> {
                if (e.nativeKeyEvent.repeatCount == 0) {
                    hold.fired = false
                    hold.job?.cancel()
                    onPress()
                    hold.job = scope.launch { delay(550); hold.fired = true; OkHeld.fresh = true; onHold() }
                    false
                } else {
                    // the remote's own long press (and its repeats): once only
                    hold.job?.cancel()
                    if (!hold.fired) { hold.fired = true; OkHeld.fresh = true; onHold() }
                    true
                }
            }
            KeyEventType.KeyUp -> {
                hold.job?.cancel()
                if (hold.fired) { hold.fired = false; true } else false
            }
            else -> false
        }
    }
}

/**
 * The actions a card offers, by its kind and by what plays now; and by where the menu was
 * asked: the song playing, from Now
 * Playing's More (radio, party, dislike, playlist, artist); a song in Up next (play it now, its
 * place in your queue, out of it, a radio from it).
 */
/**
 * Who a card's song or video is by, and their page: the card's own, else (Neon Tokyo OS) what
 * the player read for it while it plays (critic round 5: a song from YouTube Music's radio often
 * carries no channel of its own, and its menu had no way to its artist).
 */
internal fun artistOf(video: YtVideo): Pair<String, String>? {
    video.channelId?.takeIf { video.channel.isNotBlank() }?.let { return it to video.channel }
    if (!com.lumera.app.os.NeonOs.active) return null
    val now = com.lumera.app.youtube.YtPlayback.state.value
    if (now.video?.id != video.id) return null
    val id = now.channelId ?: return null
    val name = video.channel.ifBlank { now.channel }.takeIf { it.isNotBlank() } ?: return null
    return id to name
}

/**
 * Neon Tokyo OS: the channel's name alone: a browse card's channel line can carry its views and
 * age after it ("IGN Movie Trailers • 113K views • 1 day", run 422's "More from" read so).
 */
internal fun channelName(video: YtVideo): String =
    video.channel.split(Regex("\\s*[\u2022\u00B7]\\s*")).firstOrNull()?.trim().orEmpty()

/** "Sleep timer", "Sleep timer: 30 min" (what is left, rounded up), "Sleep timer: end of song". */
internal fun sleepLabel(s: com.lumera.app.youtube.YtPlayback.Sleep?): String = when {
    s == null -> "Sleep timer"
    s.endOfSong -> "Sleep timer: end of song"
    s.endOfAlbum -> "Sleep timer: end of album"
    else -> "Sleep timer: ${((s.at - System.currentTimeMillis()).coerceAtLeast(0L) + 59_999L) / 60_000L} min"
}

private fun actionsFor(
    video: YtVideo, playing: Boolean, signedIn: Boolean, place: YtCardMenu.Place,
    now: com.lumera.app.youtube.YtNowPlaying, party: Boolean
): List<Pair<CardAction, String>> = buildList {
    // (Neon Tokyo OS: "Your mix" is played, nothing more: no page, channel or list of YouTube's)
    if (video.id == com.lumera.app.youtube.MusicListens.MIX_ID) { add(CardAction.Play to "Play your mix"); add(CardAction.PageShuffle to "Shuffle your mix"); return@buildList }
    // (a show followed here: the episode it is at, all of them, or out of the row)
    if (video.id.startsWith(com.lumera.app.youtube.YtShows.CARD)) {
        if (video.subtitle != com.lumera.app.youtube.YtShows.UP_TO_DATE) add(CardAction.Play to if (video.watchedPercent > 0) "Continue watching" else "Play the next one")
        add(CardAction.Episodes to "All episodes")
        // (one only found by a search is in no row to leave)
        if (!com.lumera.app.youtube.YtShows.offered.containsKey(video.id) || com.lumera.app.youtube.YtShows.now().any { it.id == video.id }) add(CardAction.Forget to "Remove from Your series")
        return@buildList
    }
    // (a channel's new videos in one card: [com.lumera.app.youtube.YtWhen.fold])
    if (video.id.startsWith(com.lumera.app.youtube.YtWhen.FOLD)) {
        add(CardAction.Open to "Open them all")
        artistOf(video)?.let { add(CardAction.Channel to "Go to ${nameCut(it.second)}") }
        return@buildList
    }
    // (the way back to the music: gone on with, or let go)
    if (video.id == com.lumera.app.youtube.YtSession.CARD) { add(CardAction.Play to "Continue listening"); add(CardAction.Forget to "Let it go"); return@buildList }
    // (an artist's mix from "Mixed for you" likewise: function critic round 42)
    if (video.id.startsWith(com.lumera.app.youtube.MusicListens.ARTIST_MIX)) { add(CardAction.Play to "Play mix"); return@buildList }
    // (a frame kept: [com.lumera.app.youtube.YtFrames])
    if (video.id.startsWith(com.lumera.app.youtube.YtFrames.CARD)) { add(CardAction.Play to "Play from here"); add(CardAction.ToPhotos to "Put among your photos"); add(CardAction.Forget to "Let it go"); return@buildList }
    // (an evening with music here: [com.lumera.app.youtube.MusicDiary])
    if (video.id.startsWith(com.lumera.app.youtube.MusicDiary.CARD)) { add(CardAction.Play to "Play it again"); add(CardAction.PageShuffle to "Shuffle"); add(CardAction.SaveQueue to if (signedIn) "Save as a playlist" else "Save as a playlist on this TV"); return@buildList }
    // (an artist who rests, in the Library: let back, or their page)
    if (video.id.startsWith(com.lumera.app.youtube.MusicListens.REST_CARD)) { add(CardAction.LessOf to "Play ${nameCut(video.title)} as before"); if (video.channelId != null) add(CardAction.Open to "Open the channel"); return@buildList }
    // (an artist played most here, in the Library)
    if (video.id.startsWith(com.lumera.app.youtube.MusicListens.ARTIST_CARD)) {
        val n = nameCut(video.title)
        add(CardAction.Open to "Open the artist")
        add(CardAction.MoreOf to "More of $n")
        add(CardAction.LessOf to "Less of $n")
        add(CardAction.ForgetArtist to "Forget what was played")
        return@buildList
    }
    val singer = artistOf(video)
    val artist = singer != null
    // ("Less of Mira Vale": out of the picks and the radios for a month, never out of a search)
    fun lessOf() {
        if (!com.lumera.app.os.NeonOs.active || video.kind != YtVideo.Kind.Music || !video.playable) return
        val name = nameCut(com.lumera.app.youtube.MusicListens.leadArtist(channelName(video))).ifBlank { return }
        if (com.lumera.app.youtube.MusicListens.skippedOut(video.id)) add(CardAction.LetBack to "Let it back in your mixes")
        add(CardAction.LessOf to if (com.lumera.app.youtube.MusicListens.rests(video)) "Play $name as before" else "Less of $name")
    }
    // (a song liked where it is met: only the one playing had a Like; critic of an evening with music, 26 Dec)
    fun likeIt() {
        if (!com.lumera.app.os.NeonOs.active || video.kind != YtVideo.Kind.Music || !video.playable) return
        val has = if (signedIn) com.lumera.app.youtube.YtLists.has(com.lumera.app.youtube.YtLists.LIKES, video.id) else com.lumera.app.youtube.MusicListens.isLiked(video.id)
        if (!has) add(CardAction.Like to "Like") else if (signedIn || place == YtCardMenu.Place.Queue) add(CardAction.Unlike to "Remove like")
    }
    val album = com.lumera.app.os.NeonOs.active && com.lumera.app.youtube.YtMusicApi.albumOf(video.id) != null
    if (place == YtCardMenu.Place.Playing) {
        add(CardAction.StartRadio to "Start radio from this song")
        add(CardAction.Party to if (party) "Party options" else "Listen together") // (the name the music tab and the party card give it: looks critic round 10)
        add(CardAction.Dislike to if (now.disliked) "Remove dislike" else "Dislike")
        lessOf()
        if (signedIn || com.lumera.app.os.NeonOs.active) add(CardAction.SaveToPlaylist to if (signedIn) "Save to playlist" else "Save to a playlist on this TV")
        if (album) add(CardAction.Album to "Go to album")
        if (artist) add(CardAction.Channel to "Go to ${singer!!.second}")
        // (a song whose artist's page isn't known still leads to more of them, by a search for the
        // name: function critic round 32 found no way there at all)
        // (named as the known page's move is, "Go to <artist>": it finds the artist's page first;
        // looks critic round 37 read "Go to" and "More from" in two menus for one move, m-133/m-136)
        else if (com.lumera.app.os.NeonOs.active && channelName(video).isNotBlank()) add(CardAction.MoreFrom to "Go to ${nameCut(channelName(video))}")
        // (function critic round 14: no sleep timer, which YouTube Music has on a phone)
        if (com.lumera.app.os.NeonOs.active) add(CardAction.Sleep to sleepLabel(com.lumera.app.youtube.YtPlayback.sleep.value))
        if (com.lumera.app.os.NeonOs.active && now.songMode && !party) add(CardAction.RestLook to "Screen while it plays: " + YtRestLook.now.title)
        // (function critic round 26: no crossfade, which YouTube Music has on a phone)
        if (com.lumera.app.os.NeonOs.active) add(CardAction.SongFade to "Fade between songs: " + com.lumera.app.youtube.YtPlayback.songFadeSeconds.value.let { if (it == 0) "Off" else "$it s" })
        // (not at a party: the room's own songs say what comes after them)
        if (com.lumera.app.os.NeonOs.active && now.songMode && !party) add(CardAction.RadioLeans to "Radio plays: " + com.lumera.app.youtube.YtPlayback.radioLeans.value.label)
        // (as the video player's More has it: function critic round 13 found no way to send the song to a phone)
        if (com.lumera.app.os.NeonOs.active && video.playable) add(CardAction.Share to "Share")
        // (function critic round 7: no way to empty a long queue but one song at a time)
        if (com.lumera.app.os.NeonOs.active && now.queued > 0 && now.upNext.take(now.queued).any { !now.addedBy.containsKey(it.id) || !party }) add(CardAction.ClearQueue to "Clear this queue")
        // (the evening's queue kept, as YouTube Music's "Save queue": function critic round 22)
        // (signed in, to the account's playlists, as YouTube Music's own does: function critic round 24)
        if (com.lumera.app.os.NeonOs.active && now.upNext.isNotEmpty()) add(CardAction.SaveQueue to if (signedIn) "Save queue as a playlist" else "Save queue as a playlist on this TV")
        return@buildList
    }
    if (place == YtCardMenu.Place.Queue) {
        val at = now.upNext.indexOfFirst { it.id == video.id }
        val own = at in 0 until now.queued
        add(CardAction.Play to "Play now")
        if (at != 0) add(CardAction.PlayNext to "Play next")
        // (a step up was a hold, a list and an OK, each time: ten songs up was forty presses; critic of
        // an evening with music, rounds 1 to 4)
        if (com.lumera.app.os.NeonOs.active) { if (own && now.queued > 1) add(CardAction.Carry to "Move it") }
        else {
            if (own && at > 0) add(CardAction.MoveUp to "Move up")
            if (own && at < now.queued - 1) add(CardAction.MoveDown to "Move down")
        }
        if (at >= 0) add(CardAction.Remove to "Remove from queue")
        // (the radio's own songs are weeded here: the artist too, for a month)
        if (at >= now.queued && !party) lessOf()
        likeIt()
        add(CardAction.StartRadio to "Start radio from this song")
        if (signedIn || com.lumera.app.os.NeonOs.active) add(CardAction.SaveToPlaylist to if (signedIn) "Save to playlist" else "Save to a playlist on this TV")
        if (album) add(CardAction.Album to "Go to album")
        if (artist) add(CardAction.Channel to "Go to ${singer!!.second}")
        // (named as the known page's move is, "Go to <artist>": it finds the artist's page first;
        // looks critic round 37 read "Go to" and "More from" in two menus for one move, m-133/m-136)
        else if (com.lumera.app.os.NeonOs.active && channelName(video).isNotBlank()) add(CardAction.MoreFrom to "Go to ${nameCut(channelName(video))}")
        // (as Now Playing's own More: function critic round 14 found no way to send a queued song to a phone)
        if (com.lumera.app.os.NeonOs.active && video.playable) add(CardAction.Share to "Share")
        return@buildList
    }
    val page = if (com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.YtMusicApi.pageOf(video) else null
    if (page != null) {
        val noun = when (page) {
            com.lumera.app.youtube.YtMusicParse.Type.Album -> "album"
            com.lumera.app.youtube.YtMusicParse.Type.Artist -> "artist"
            else -> "playlist"
        }
        if (!YtCardMenu.onPage) add(CardAction.Open to "Open the $noun")
        add(CardAction.PagePlay to "Play")
        add(CardAction.PageShuffle to "Shuffle")
        // (a YouTube video playlist kept on this TV: its videos queued as videos, and no radio of
        // songs from it; function critic round 19 found them queued as songs)
        val videoList = com.lumera.app.youtube.MusicListens.isVideoList(video.id)
        if (videoList) {
            add(CardAction.PagePlayNext to "Play next")
            add(CardAction.PageAddToQueue to "Add to queue")
            if (!signedIn) add(CardAction.SaveToLibrary to savedLabel(video, signedIn))
            return@buildList
        }
        // (Neon Tokyo OS: with nothing playing too, the first song then starting: function critic round 9)
        if ((playing || com.lumera.app.os.NeonOs.active) && page != com.lumera.app.youtube.YtMusicParse.Type.Artist) {
            add(CardAction.PagePlayNext to "Play next")
            add(CardAction.PageAddToQueue to "Add to queue")
        }
        add(CardAction.PageRadio to "Start radio")
        // (signed out too in the OS: it then says to sign in, rather than the row missing)
        // (never a Mix signed out: made for the song it began from, it can't be kept, and signing
        // in wouldn't help either; function critic round 19)
        if ((signedIn || com.lumera.app.os.NeonOs.active) && page != com.lumera.app.youtube.YtMusicParse.Type.Artist &&
            (signedIn || com.lumera.app.youtube.MusicListens.savedKey(video) != null)) add(CardAction.SaveToLibrary to savedLabel(video, signedIn))
        return@buildList
    }
    when (video.kind) {
        YtVideo.Kind.Channel -> {
            add(CardAction.Open to "Open the channel")
            // (Neon Tokyo OS: signed out, followed from its card too, as from its page: function
            // critic round 18)
            if (com.lumera.app.os.NeonOs.active && !signedIn && (video.channelId ?: video.id).startsWith("UC"))
                add(CardAction.Follow to if (com.lumera.app.youtube.YtFollows.isFollowed(video.channelId ?: video.id) || com.lumera.app.youtube.YtFollows.byMusic(video.id) != null) "Stop following" else "Follow")
            // (signed in, the account's own: critic of the signed-in evening found a followed channel's
            // card with no way to let go of it)
            if (com.lumera.app.os.NeonOs.active && signedIn && (video.channelId ?: video.id).startsWith("UC"))
                YtCardMenu.follows?.let { add(CardAction.Subscribe to if (it) "Unsubscribe" else "Subscribe") }
            if (com.lumera.app.os.NeonOs.active && !com.lumera.app.youtube.YtGuest.on.value && page == null && (video.channelId ?: video.id).startsWith("UC"))
                add(CardAction.Bell to if (com.lumera.app.youtube.YtBells.isSet(video.channelId ?: video.id)) "Stop telling me when live" else "Tell me when live")
            // (one turned down, as the Library's row shows them: let back from there; function critic round 40)
            if (com.lumera.app.os.NeonOs.active && com.lumera.app.youtube.YtLocalLists.channelIsTurnedDown(video))
                add(CardAction.RestoreChannel to "Recommend ${nameCut(video.title.ifBlank { channelName(video) })} again")
        }
        // (Neon Tokyo OS: a card of this TV's own playlist: opened, played or deleted from it;
        // function critic round 23)
        YtVideo.Kind.Playlist -> {
            val tvKey = com.lumera.app.youtube.YtLocalLists.keyOfCard(video.id)
            add(CardAction.Open to "Open the playlist")
            if (tvKey != null) {
                val n = com.lumera.app.youtube.YtLocalLists.listName(tvKey)?.take(32) ?: video.title.take(32)
                if (com.lumera.app.youtube.YtLocalLists.items(tvKey).isNotEmpty()) add(CardAction.PlayList to "Play all")
                if (com.lumera.app.youtube.YtLocalLists.listName(tvKey) != null) add(CardAction.RenameList to "Rename")
                add(CardAction.DropList to "Delete the playlist “$n”")
            } else {
                val id = if (com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.YtLists.idOf(video) else null
                if (com.lumera.app.os.NeonOs.active && (video.raw != null || com.lumera.app.youtube.YtEngine.standIn != null)) {
                    add(CardAction.CardPlay to "Play all")
                    add(CardAction.CardShuffle to "Shuffle")
                }
                // (one of the account's own is deleted, someone else's kept there let go; Watch later
                // and the likes are YouTube's own two, and stay)
                if (signedIn && id != null && com.lumera.app.youtube.YtLists.fixed(id)) Unit
                else if (signedIn && id != null && id in com.lumera.app.youtube.YtEngine.ownLists) { add(CardAction.RenameList to "Rename"); add(CardAction.DropAccount to "Delete the playlist “${video.title.take(32)}”") }
                // (only once it is known which are the account's own)
                else if (signedIn && id != null && com.lumera.app.youtube.YtEngine.ownLists.isNotEmpty() && id in com.lumera.app.youtube.YtEngine.savedLists) add(CardAction.DropAccount to "Remove “${video.title.take(32)}” from your library")
                else if (signedIn || (com.lumera.app.os.NeonOs.active && com.lumera.app.youtube.MusicListens.savedKey(video) != null)) add(CardAction.SaveToLibrary to savedLabel(video, signedIn))
            }
        }
        else -> {
            add(CardAction.Play to "Play")
            // (Neon Tokyo OS: an episode on its show's page: where one is in it can be said, for a show
            // begun elsewhere; function critic round 46)
            val run = if (com.lumera.app.os.NeonOs.active && place == YtCardMenu.Place.Card) YtCardMenu.episodes else emptyList()
            val inRun = run.indexOfFirst { it.id == video.id }
            if (inRun >= 0) {
                val done = com.lumera.app.youtube.LocalResume.done(video.id)
                add(if (done) CardAction.NotSeen to "Mark as not watched" else CardAction.Seen to "Mark as watched")
                if (run.take(inRun).any { !com.lumera.app.youtube.LocalResume.done(it.id) }) add(CardAction.SeenTo to "I\u2019ve watched up to here")
            }
            // (Neon Tokyo OS: an episode met in the middle of its show: gap critic, 25 Dec)
            if (com.lumera.app.os.NeonOs.active && video.kind == YtVideo.Kind.Video && !video.isLive && !video.isShorts && com.lumera.app.youtube.YtSeries.hasFirst(video.title))
                add(CardAction.FromFirst to com.lumera.app.youtube.YtSeries.firstWord(video.title))
            if (com.lumera.app.os.NeonOs.active && video.kind == YtVideo.Kind.Video && !video.isLive && !video.isShorts && !video.isUpcoming && com.lumera.app.youtube.YtShows.hasPage(video.title) && inRun < 0)
                add(CardAction.Episodes to com.lumera.app.youtube.YtSeries.allWord(video.title))
            // (a song plays as sound already: Play says it)
            if (!com.lumera.app.os.NeonOs.active || video.kind != YtVideo.Kind.Music) add(CardAction.Listen to "Listen (sound only)")
            // (Neon Tokyo OS: with nothing playing too, then starting it, a video as a video:
            // function critic round 15 found a video's queue rows missing until something played)
            if ((playing || com.lumera.app.os.NeonOs.active) && !video.isLive) {
                add(CardAction.PlayNext to "Play next")
                add(CardAction.AddToQueue to "Add to queue")
            }
            if (!(signedIn && YtCardMenu.account?.list == com.lumera.app.youtube.YtLists.LIKES)) likeIt()
            // (the account's own list it stands in: out of it from here; critic of the signed-in
            // evening found no way out of Watch later on the TV)
            val mine = YtCardMenu.account?.takeIf { signedIn && com.lumera.app.os.NeonOs.active && place == YtCardMenu.Place.Card }
            val kept = mine?.list
            if (signedIn) {
                if (kept == com.lumera.app.youtube.YtLists.LATER) {
                    add(CardAction.LeaveAccount to "Remove from Watch later")
                    com.lumera.app.youtube.YtLists.watched(mine).size.takeIf { it > 0 }?.let { add(CardAction.ClearAccount to "Clear watched \u00B7 $it${if (mine.canGrow) "+" else ""}") }
                } else {
                    if (kept != null && !com.lumera.app.youtube.YtLists.fixed(kept) && kept in com.lumera.app.youtube.YtEngine.ownLists)
                        add(CardAction.LeaveAccount to "Remove from “${com.lumera.app.youtube.YtEngine.ownLists[kept].orEmpty().ifBlank { mine.title }.take(32)}”")
                    // (kept there already, from here or as the Library has it: out of it; critics, round 47)
                    add(CardAction.WatchLater to if (com.lumera.app.os.NeonOs.active && com.lumera.app.youtube.YtLists.has(com.lumera.app.youtube.YtLists.LATER, video.id)) "Remove from Watch later" else "Save to Watch later")
                }
                add(CardAction.SaveToPlaylist to "Save to playlist")
            } else if (com.lumera.app.os.NeonOs.active && video.kind == YtVideo.Kind.Video && !video.isLive) {
                // (signed out, this TV's own Watch later: function critic round 18)
                add(CardAction.WatchLater to if (com.lumera.app.youtube.YtLocalLists.has(com.lumera.app.youtube.YtLocalLists.WATCH_LATER, video.id)) "Remove from Watch later" else "Save to Watch later")
                // (in its own row, once some of it has been seen: gap critic, 25 Dec)
                if (YtCardMenu.later) com.lumera.app.youtube.YtLocalLists.watchedLater().size.takeIf { it > 0 }?.let { add(CardAction.ClearWatched to "Clear watched \u00B7 $it") }
                // (and this TV's own playlists: function critic round 19)
                add(CardAction.SaveToPlaylist to "Save to a playlist on this TV")
            } else if (com.lumera.app.os.NeonOs.active && video.kind == YtVideo.Kind.Music && video.playable) {
                add(CardAction.SaveToPlaylist to "Save to a playlist on this TV")
            }
            if (video.kind == YtVideo.Kind.Music) add(CardAction.StartRadio to "Start radio")
            if (album) add(CardAction.Album to "Go to album")
            if (artist) add(CardAction.Channel to "Go to ${singer!!.second}")
            // (Neon Tokyo OS: a card that names its channel but not its page still leads to more of
            // it: looks critic round 7 found a signed-out card's menu with Play and Listen alone)
            // (a video's goes to the channel's own page, found from the video's details: function
            // critic round 16 found "More from" only a search for the name)
            else if (com.lumera.app.os.NeonOs.active && channelName(video).isNotBlank()) add(CardAction.MoreFrom to (if (video.kind == YtVideo.Kind.Video && video.playable) "Go to ${nameCut(channelName(video))}" else "More from ${nameCut(channelName(video))}"))
            // (out of Continue watching, signed in too, where only YouTube's site could: function critic round 46)
            if (com.lumera.app.os.NeonOs.active && place == YtCardMenu.Place.Card && video.id in com.lumera.app.youtube.YtLetGo.offered) add(CardAction.LetGo to "Remove from Continue watching")
            lessOf()
            // (what the history's own card says is about the history, not about what YouTube recommends)
            if (kept == com.lumera.app.youtube.YtLists.HISTORY) { if (com.lumera.app.youtube.YtLists.canForget(video)) add(CardAction.LeaveAccount to "Remove from History") }
            else if (video.raw?.feedbackToken != null) add(CardAction.NotInterested to "Not interested")
            // (Neon Tokyo OS, signed out: a video YouTube gave no way to turn down is turned down on
            // this TV, and one watched here can leave its history: function critic round 20)
            // (signed in too, in what is put forward: "Because you watched" and the rows read from the disk
            // carry no word to YouTube, and couldn't be refused; critic, 26 Dec, round 3)
            else if (com.lumera.app.os.NeonOs.active && (!signedIn || (kept == null && place == YtCardMenu.Place.Card)) && video.kind == YtVideo.Kind.Video && video.playable &&
                !(signedIn && com.lumera.app.youtube.YtLocalLists.has(com.lumera.app.youtube.YtLocalLists.NOT_WANTED, video.id))) add(CardAction.NotInterested to "Not interested")
            // (Neon Tokyo OS: the channel itself turned down, as YouTube's TV app offers, kept on this
            // TV signed in or out; let back from any of its cards: function critic round 39)
            if (com.lumera.app.os.NeonOs.active && video.kind == YtVideo.Kind.Video && video.playable && channelName(video).isNotBlank() && place == YtCardMenu.Place.Card) {
                if (com.lumera.app.youtube.YtLocalLists.channelTurnedDown(video)) add(CardAction.RestoreChannel to "Recommend ${nameCut(channelName(video))} again")
                // (naming the channel, as its undo does: looks critic round 40)
                else add(CardAction.NotChannel to "Don't recommend ${nameCut(channelName(video))}")
            }
            if (com.lumera.app.os.NeonOs.active && !signedIn && com.lumera.app.youtube.LocalResume.inHistory(video.id)) add(CardAction.Forget to "Remove from History on this TV")
            // (one turned down here, found again by a search or in the library's Turned down row,
            // can be let back: function critic round 22 found Not interested with no way back)
            if (com.lumera.app.os.NeonOs.active && (video.id in com.lumera.app.youtube.YtLocalLists.nope() || (signedIn && (com.lumera.app.youtube.YtLocalLists.has(com.lumera.app.youtube.YtLocalLists.NOT_WANTED, video.id) || com.lumera.app.youtube.YtLocalLists.has(com.lumera.app.youtube.YtLocalLists.DISLIKED, video.id)))))
                add(CardAction.Restore to if (com.lumera.app.youtube.YtLocalLists.has(com.lumera.app.youtube.YtLocalLists.NOT_WANTED, video.id)) "Undo Not interested" else "Remove dislike")
            // (the TV's own playlist it is in: opened whole, the card taken out, or the list let go;
            // function critic round 20 found those lists rows with nothing more to do)
            // (only for a card shown in that list's own row or page, and that list: function critic
            // round 21 found the first list holding it changed, and any card offering Delete)
            val listKey = YtCardMenu.listKey
            if (com.lumera.app.os.NeonOs.active && !signedIn && listKey != null && com.lumera.app.youtube.YtLocalLists.has(listKey, video.id)) com.lumera.app.youtube.YtLocalLists.listName(listKey)?.let { name ->
                val n = name.take(32)
                if (!YtCardMenu.listPage) add(CardAction.OpenList to "Open “$n”")
                // (on the list's own page, its order changed a place at a time: function critic round 22)
                if (YtCardMenu.listPage) {
                    val items = com.lumera.app.youtube.YtLocalLists.items(listKey)
                    val at = items.indexOfFirst { it.id == video.id }
                    if (at > 0) add(CardAction.ListUp to "Move up")
                    if (at in 0 until items.size - 1) add(CardAction.ListDown to "Move down")
                }
                add(CardAction.LeaveList to "Remove from “$n”")
                add(CardAction.DropList to "Delete the playlist “$n”")
            }
            // (a video's or song's link for a phone, from its card too: function critic round 15)
            if (com.lumera.app.os.NeonOs.active && video.playable) add(CardAction.Share to "Share")
            // (a song liked here can be taken back from its card, the Liked row's own too:
            // function critic round 18 found no way out of Liked on this TV but playing it)
            // (a video liked here too, from Liked videos on this TV: function critic round 19)
            if (com.lumera.app.os.NeonOs.active && !signedIn && (com.lumera.app.youtube.MusicListens.isLiked(video.id) ||
                    com.lumera.app.youtube.YtLocalLists.has(com.lumera.app.youtube.YtLocalLists.LIKED, video.id))) add(CardAction.Unlike to "Remove from Liked on this TV")
            if (kept == com.lumera.app.youtube.YtLists.LIKES) add(CardAction.LeaveAccount to if (video.kind == YtVideo.Kind.Music) "Remove from Liked songs" else "Remove from Liked videos")
            // (a video's menu in the order one uses it: what to do with it, more like it, and away with
            // it, then all the rest; Not interested stood eleventh, below the menu's foot; critic, 26 Dec)
            if (com.lumera.app.os.NeonOs.active && video.kind == YtVideo.Kind.Video && video.playable && place == YtCardMenu.Place.Card) {
                if (!video.isLive && !video.isShorts && !video.isUpcoming) add(CardAction.Alike to "More like this")
                val now = toList()
                clear()
                addAll(now.sortedBy { (a, _) -> VIDEO_ORDER.indexOf(a).let { if (it < 0) VIDEO_ORDER.size else it } })
            }
        }
    }
}

/** A panel's own pace: most of its way at once, and down softly. */
private val MENU_OUT = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 1f, 1f)
private val MENU_EASE = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** The first rows of a video card's menu; what isn't here comes after them, as it was put. */
private val VIDEO_ORDER = listOf(
    CardAction.Play, CardAction.NotSeen, CardAction.Seen, CardAction.SeenTo, CardAction.FromFirst, CardAction.Episodes, CardAction.LetGo,
    CardAction.PlayNext, CardAction.LeaveAccount, CardAction.WatchLater, CardAction.ClearAccount, CardAction.ClearWatched, CardAction.Alike,
    CardAction.Restore, CardAction.NotInterested, CardAction.RestoreChannel, CardAction.NotChannel, CardAction.Channel, CardAction.MoreFrom, CardAction.AddToQueue, CardAction.SaveToPlaylist
)

/**
 * The card menu: the card's picture and name at the top of a glass panel at the right, its
 * actions under it. Back closes it. (No dim over what is behind: the page, or the video, stays.)
 */
@OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
@Composable
fun CardMenuSheet(
    video: YtVideo?,
    /** Neon Tokyo OS: a shade from the panel's side over the screen behind (never over a playing video) */
    scrim: Boolean = false,
    onAction: (YtVideo, CardAction) -> Unit
) {
    val now by YtPlayback.state.collectAsState()
    val account by com.lumera.app.youtube.YtEngine.account.collectAsState()
    // (kept on screen while the panel slides away)
    var last by remember { mutableStateOf(video) }
    if (video != null) last = video
    var playlists by remember(video?.key) { mutableStateOf(false) }
    // (Neon Tokyo OS: Share shows the link's code in the menu's place of its rows)
    val sharing by YtCardMenu.sharing.collectAsState()
    var dropArmed by remember(video?.key) { mutableStateOf(false) }
    // (the ask lapses after a few seconds, so a stray OK later can't delete the list: function
    // critic round 22)
    LaunchedEffect(dropArmed) { if (dropArmed) { delay(4_000); dropArmed = false } }
    Box(Modifier.fillMaxSize()) {
        // Neon Tokyo OS: a card's menu opens beside its card, level with it, on the side with room
        // (looks critic round 7: it stood in the bottom corner, far from the card it was about)
        val anchorNow = remember(video?.key) {
            if (com.lumera.app.os.NeonOs.active && video != null && YtCardMenu.place == YtCardMenu.Place.Card) YtFocusSpot.rect else null
        }
        // (kept while the panel slides away: run 435's film showed it jump to the bottom corner,
        // its picture blank, as it closed)
        var anchorKept by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
        if (video != null) anchorKept = anchorNow
        val anchor = if (video != null) anchorNow else anchorKept
        // (the ring round the card's picture, as its focus ring stands, where the picture lies in
        // the card: looks critic round 35, m-71 against m-90; the page still dims round the whole card)
        // (looked at anew for each card: a round artist where a video's card had stood kept that one's
        // square ring; looks critic round 66, m-239)
        val askedFor = remember { arrayOfNulls<String>(1) }
        if (video != null) askedFor[0] = video.key
        val ringAt = remember(anchor, askedFor[0]) {
            val pic = YtFocusSpot.picture
            if (anchor != null && pic != null && anchor.contains(pic.center) && pic.width <= anchor.width + 1f) pic to YtFocusSpot.pictureCorner else null
        }
        // (beside its card: the page dims round the card, which stays lit with a ring, so the menu
        // reads as that card's: looks critic round 8 found the cards behind as bright as the menu
        // and the card itself unmarked. Over the video player only the ring: it is never dimmed)
        if (anchor != null) AnimatedVisibility(
            video != null && !playlists,
            // (behind the panel, not before it: the page was dark for five frames with nothing on it; looks critic round 79)
            enter = fadeIn(tween(180, 40)), exit = fadeOut(tween(140)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawBehind {
                    val pad = 6.dp.toPx()
                    val r = androidx.compose.ui.geometry.CornerRadius(Yt.CardCorner.toPx() + pad)
                    val at = androidx.compose.ui.geometry.Offset(anchor.left - pad, anchor.top - pad)
                    val box = androidx.compose.ui.geometry.Size(anchor.width + 2 * pad, anchor.height + 2 * pad)
                    if (scrim) {
                        // (0.55: at 0.42 the cards behind still read as in play; looks critic round 23, m-71)
                        // (0.62, the open menu's own shade: looks critic round 24 still read the
                        // cards at the sides near full brightness)
                        drawRect(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.62f))
                        // (its edge feathered over 8 dp, the shade let go in 1 dp steps that add up
                        // to a straight ramp, not a hard plate round the card: looks critic round 37,
                        // m-71; 14 dp in 2 dp steps reached the next card and showed terraces, round 38)
                        val step = 1.dp.toPx()
                        for (i in 8 downTo 1) {
                            val e = step * i
                            // (each ring's share so that what stays of the shade at ring j is (j - 0.5) / 8)
                            val a = 1f - (i - 0.5f) / (i + 0.5f)
                            drawRoundRect(
                                androidx.compose.ui.graphics.Color.Black.copy(alpha = a),
                                androidx.compose.ui.geometry.Offset(at.x - e, at.y - e),
                                androidx.compose.ui.geometry.Size(box.width + 2 * e, box.height + 2 * e),
                                androidx.compose.ui.geometry.CornerRadius(r.x + e),
                                blendMode = androidx.compose.ui.graphics.BlendMode.DstOut
                            )
                        }
                        drawRoundRect(androidx.compose.ui.graphics.Color.Black, at, box, r, blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
                    }
                    val ring = ringAt?.first
                    if (ring == null) drawRoundRect(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f), at, box, r, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx()))
                    else {
                        val gap = 3.dp.toPx()
                        drawRoundRect(
                            androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f),
                            androidx.compose.ui.geometry.Offset(ring.left - gap, ring.top - gap),
                            androidx.compose.ui.geometry.Size(ring.width + 2 * gap, ring.height + 2 * gap),
                            androidx.compose.ui.geometry.CornerRadius(ringAt.second.toPx() + gap),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx())
                        )
                    }
                })
        }
        // (Neon Tokyo OS: the menu stood bare over Now Playing's buttons and the cards, which read as
        // still in play: looks critic round 5. A shade from its side sets it apart, as tvOS does;
        // never over the video player, which is never dimmed)
        if (com.lumera.app.os.NeonOs.active && scrim && anchor == null) AnimatedVisibility(
            video != null && !playlists,
            // (behind the panel, not before it: the page was dark for five frames with nothing on it; looks critic round 79)
            enter = fadeIn(tween(180, 40)), exit = fadeOut(tween(140)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(
                // (evenly over the page, deeper only under the pane: a white sleeve stood in three greys; looks critic round 75)
                0f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.28f),
                0.56f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.28f),
                1f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.66f)
            )))
        }
        val density = androidx.compose.ui.platform.LocalDensity.current
        // (Neon Tokyo OS: the queue pane under its own menu dims, so no row peeks out half cut
        // under the menu's foot: looks critic round 12, m-122/123)
        val paneNow = YtCardMenu.queuePane.takeIf { com.lumera.app.os.NeonOs.active && anchor == null && (YtCardMenu.place == YtCardMenu.Place.Queue || YtCardMenu.place == YtCardMenu.Place.Playing) }
        if (paneNow != null) AnimatedVisibility(
            video != null && !playlists,
            enter = fadeIn(tween(200)), exit = fadeOut(tween(180))
        ) {
            Box(
                Modifier.offset { androidx.compose.ui.unit.IntOffset(paneNow.left.toInt(), paneNow.top.toInt()) }
                    .size(with(density) { paneNow.width.toDp() }, with(density) { paneNow.height.toDp() })
                    .clip(RoundedCornerShape(24.dp))
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.62f))
            )
        }
        androidx.compose.ui.layout.Layout(content = { AnimatedVisibility(
            video != null && !playlists,
            enter = if (com.lumera.app.os.NeonOs.active) fadeIn(tween(120)) + slideInHorizontally(tween(220, easing = MENU_EASE)) { with(density) { 16.dp.roundToPx() } } else fadeIn(tween(160)) + slideInHorizontally(tween(300)) { it / 6 },
            // (its words go first, the plate solid meanwhile: its rows lay on the cards' names as through glass; looks critic round 80)
            exit = if (com.lumera.app.os.NeonOs.active) fadeOut(tween(90, 50, MENU_OUT)) + slideOutHorizontally(tween(90, 50, MENU_OUT)) { with(density) { 10.dp.roundToPx() } } else fadeOut(tween(140)) + slideOutHorizontally(tween(220)) { it / 8 }
        ) {
            val v = last ?: return@AnimatedVisibility
            val party by com.lumera.app.youtube.YtParty.info.collectAsState()
            val place = YtCardMenu.place
            val menuContext = androidx.compose.ui.platform.LocalContext.current
            val sleepNow by com.lumera.app.youtube.YtPlayback.sleep.collectAsState()
            val fadeNow by com.lumera.app.youtube.YtPlayback.songFadeSeconds.collectAsState()
            val every = remember(v.key, YtCardMenu.account, YtCardMenu.row, YtCardMenu.follows, place, now.video != null, account != null, now.upNext, now.queued, now.disliked, party != null, sleepNow, fadeNow) {
                withOwn(v, place, actionsFor(v, now.video != null, account != null, place, now, party != null))
            }
            val marks = remember(every) { MARKS.mapNotNull { m -> every.firstOrNull { it.first == m } } }
            val actions = remember(every) { every.filter { it.first !in MARKS } }
            val firstMark = remember { FocusRequester() }
            var markSaid by remember(v.key) { mutableStateOf<String?>(null) }
            // (Neon Tokyo OS: the rows as they stand, so the CI finds a row by its name, not its place)
            if (com.lumera.app.os.NeonOs.active) LaunchedEffect(v.key, place) { android.util.Log.i("NeonYouTube", "card menu marks: " + marks.joinToString("|") { it.second }); android.util.Log.i("NeonYouTube", "card menu rows: " + actions.joinToString("|") { it.second }) }
            // (Neon Tokyo OS: Now Playing's menus open inside its queue pane, the pane's width,
            // clear of the buttons below: whole-OS critic round 55 found them spilling over the
            // pane, cutting its names and covering the YouTube button, m-120/121)
            val pane = YtCardMenu.queuePane.takeIf { com.lumera.app.os.NeonOs.active && anchor == null && (place == YtCardMenu.Place.Queue || place == YtCardMenu.Place.Playing) }
            // (on the pane's own edges, its own hairline: 6 dp in, two outlines ran side by side, looks critic round 12)
            val paneWidth = pane?.let { with(density) { it.width.toDp() } }
            val first = remember { FocusRequester() }
            val rowsScroll = androidx.compose.foundation.rememberScrollState()
            var inside by remember { mutableStateOf(false) }
            // (OK was still held when the panel came: its repeats and its lift must not press a row)
            var armed by remember(v.key) { mutableStateOf(false) }
            // (only while it is meant to show: closing, it slid away still taking the focus back
            // from More, and the screen then put it on Play, so Right went to Next; run 375)
            val open by androidx.compose.runtime.rememberUpdatedState(video != null && !playlists)
            LaunchedEffect(v.key) { if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.OsFocus.whenThere(first, 8); while (true) { com.lumera.app.youtube.delayInFront(if (inside) 400 else 60); if (!inside && open) runCatching { first.requestFocus() } } }
            // (back from Share's own page, the focus on Share again, not on the first row: function
            // critic round 28)
            val shareRow = remember { FocusRequester() }
            var shared by remember(v.key) { mutableStateOf(false) }
            LaunchedEffect(sharing) {
                if (sharing) shared = true
                else if (shared) repeat(6) { delay(50); runCatching { shareRow.requestFocus() } }
            }
            val words = transition.animateFloat({ tween(if (targetState == androidx.compose.animation.EnterExitState.PostExit) 50 else 0, easing = androidx.compose.animation.core.LinearEasing) }, label = "menuWords") { if (it == androidx.compose.animation.EnterExitState.PostExit && com.lumera.app.os.NeonOs.active) 0f else 1f }
            Column(
                Modifier
                    .onFocusChanged { inside = it.hasFocus }
                    .onPreviewKeyEvent { e ->
                        val center = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                        if (armed || !center) {
                            if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) armed = true
                            false
                        } else {
                            if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { armed = true; false } else true
                        }
                    }
                    .padding(end = if (paneWidth != null) 0.dp else 36.dp, bottom = if (paneWidth != null) 0.dp else 36.dp)
                    .width(paneWidth ?: 440.dp)
                    .clip(RoundedCornerShape(24.dp))
                    // (Neon Tokyo OS: solid, the cards' titles no longer read through it: critic round 4)
                    .background(Yt.Panel.copy(alpha = if (com.lumera.app.os.NeonOs.active) 1f else 0.95f))
                    .border(1.dp, if (paneWidth != null) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.12f) else Yt.Glow.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                    // (Neon Tokyo OS: in Now Playing's pane the rows run on to its foot, melting there,
                    // with no band of their own under them: looks critic round 32 found 45 px empty
                    // under the last row, m-133)
                    .graphicsLayer { alpha = words.value }
                    .padding(top = 14.dp, bottom = if (com.lumera.app.os.NeonOs.active && paneWidth != null) 2.dp else 14.dp)
            ) {
                // (Neon Tokyo OS: a header of words alone, beside its card, on the rows' words' line:
                // looks critic round 19 found it 26 dp left of them, m-71)
                // (in Now Playing's pane, the picture and the rows' words both on the pane's cover
                // line, as Your queue and Related have theirs: looks critic round 20, m-127/130)
                // (Neon Tokyo OS, sharing: "‹ SHARE" first, over what is shared, as the player's
                // panels name themselves at their top; it stood between the song and its code;
                // looks critic round 34, m-135)
                if (sharing && com.lumera.app.os.NeonOs.active) Text("\u2039  SHARE", style = YtType.eyebrow(12.sp), modifier = Modifier.padding(start = (if (anchor != null) 46.dp else if (paneWidth != null) 28.dp else 20.dp) - 14.dp, top = 2.dp, bottom = 12.dp))
                Row(Modifier.padding(start = if (com.lumera.app.os.NeonOs.active && anchor != null) 46.dp else if (paneWidth != null) 28.dp else 20.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    val round = v.kind == YtVideo.Kind.Channel
                    // Neon Tokyo OS: a song whose square cover is known (Now Playing shows it) wears
                    // that cover here too, not its video's still (round 306: Queen II's still over
                    // A Night at the Opera)
                    val cover = if (com.lumera.app.os.NeonOs.active && v.playable) com.lumera.app.youtube.CoverArt.known(v) else null
                    val shape = if (round) CircleShape else RoundedCornerShape(if (cover != null) 10.dp else 12.dp)
                    // (beside its card, the card itself is the picture: the header names it alone;
                    // looks critic round 8 found the same still twice side by side)
                    // (Neon Tokyo OS, in Now Playing's queue: square whatever the song wears, its
                    // video's still cropped to the middle, so the header keeps one shape and the
                    // title one place; looks critic round 13, m-123/m-124)
                    val squareHere = com.lumera.app.os.NeonOs.active && paneWidth != null
                    // (Neon Tokyo OS: nor beside Now Playing's own big cover, from its More button:
                    // looks critic round 26 found the cover twice, m-132..134)
                    if (anchor == null && !(com.lumera.app.os.NeonOs.active && YtCardMenu.place == YtCardMenu.Place.Playing)) {
                        AsyncImage(
                            cover ?: if (v.playable) "https://i.ytimg.com/vi/${v.id}/mqdefault.jpg" else v.thumb, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.width(if (round || cover != null || squareHere) 64.dp else 112.dp)
                                .aspectRatio(if (round || cover != null || squareHere) 1f else 16f / 9f).clip(if (squareHere && !round) RoundedCornerShape(10.dp) else shape).background(Color08)
                        )
                        Spacer(Modifier.width(14.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        CutText(if (com.lumera.app.os.NeonOs.active && !v.playable) com.lumera.app.youtube.YtLists.nameOf(v) else playerTitle(v.title), style = Yt.body(16.sp, Yt.Text, FontWeight.SemiBold).copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        // (Neon Tokyo OS: the channel alone, not YouTube's raw "• views • 12 hours ago"
                        // line, which no card writes so: looks critic round 18, m-71/m-79)
                        val who = if (com.lumera.app.os.NeonOs.active) channelName(v) else v.channel
                        val mark = markSaid
                        if (mark != null) CutText(mark, style = Yt.body(13.sp, Yt.Text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        else if (who.isNotBlank() && !round) CutText(who, style = Yt.body(13.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        // (its line kept where a channel's name alone stands, so nothing moves as a mark says its own)
                        else if (marks.isNotEmpty()) Text(" ", style = Yt.body(13.sp, Yt.Muted), maxLines = 1)
                    }
                    if (!sharing) marks.forEachIndexed { i, (action, label) ->
                        Spacer(Modifier.width(if (i == 0) 12.dp else 8.dp))
                        OwnMark(
                            when (action) { CardAction.CarryRow -> Icons.Rounded.SwapVert; CardAction.Door -> Icons.Rounded.PushPin; CardAction.OwnRow -> Icons.Rounded.BookmarkAdd; CardAction.LeadHome -> Icons.Rounded.Home; else -> Icons.Rounded.FilterFrames },
                            label, when (action) { CardAction.CarryRow -> "Move"; CardAction.Door -> "Shortcut"; CardAction.OwnRow -> "Your row"; CardAction.LeadHome -> if (com.lumera.app.youtube.YtMine.leadsHome()?.id == v.id || YtCardMenu.ledBy(v)) "Leads Home" else "Lead Home"; else -> "On wall" },
                            lit = when (action) { CardAction.Door -> com.lumera.app.youtube.YtMine.byDoor(v.id); CardAction.OwnRow -> com.lumera.app.youtube.YtMine.inRow(v.id); CardAction.Hang -> com.lumera.app.youtube.YtMine.hangs(v.id); CardAction.LeadHome -> com.lumera.app.youtube.YtMine.leadsHome()?.id == v.id || YtCardMenu.ledBy(v); else -> false },
                            modifier = (if (i == 0) Modifier.focusRequester(firstMark) else Modifier).focusProperties {
                                up = FocusRequester.Cancel; down = first
                                if (i == 0) left = FocusRequester.Cancel
                                if (i == marks.lastIndex) right = FocusRequester.Cancel
                            },
                            onFocus = { if (it) markSaid = label else if (markSaid == label) markSaid = null }
                        ) { onAction(v, action) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (sharing) {
                    // (a song opens in YouTube Music on the phone, a video on YouTube)
                    // (the song playing in Now Playing is music whatever its card was: run 570's
                    // Bohemian Rhapsody came as a video and shared a youtu.be link, m-125)
                    val asSong = v.kind == YtVideo.Kind.Music || (YtCardMenu.place != YtCardMenu.Place.Card && now.music)
                    // (Neon Tokyo OS: the song playing can be shared from where it is, as the player's
                    // Share has it: looks critic round 26)
                    val playingHere = com.lumera.app.os.NeonOs.active && YtCardMenu.place == YtCardMenu.Place.Playing && now.video?.id == v.id
                    var at by remember(v.id) { androidx.compose.runtime.mutableIntStateOf(if (playingHere) (com.lumera.app.youtube.YtPlayback.positionNowMs() / 1000L).toInt() else 0) }
                    var fromHere by remember(v.id) { mutableStateOf(false) }
                    // (the time follows the song until the switch holds it: it read 1:26 with the song
                    // at 1:29; looks critic round 28, m-134)
                    LaunchedEffect(v.id, fromHere, playingHere) { while (playingHere && !fromHere) { at = (com.lumera.app.youtube.YtPlayback.positionNowMs() / 1000L).toInt(); delay(1_000) } }
                    val timed = playingHere && at >= 5 && !v.isLive
                    val base = if (asSong) "https://music.youtube.com/watch?v=${v.id}" else "https://youtu.be/${v.id}"
                    val url = if (timed && fromHere) base + (if (asSong) "&t=$at" else "?t=$at") else base
                    val qr = remember(url) { com.lumera.app.ui.profiles.qrCode(url, 300) }
                    LaunchedEffect(url) { android.util.Log.i("NeonYouTube", "card menu: share link for ${v.id}") }
                    // (named as the player's Share panel is, the link whole on one line under the code:
                    // looks critic round 14 found it broken at "/" beside the code, m-125)
                    // (in Now Playing's pane on the line its rows' words start on: looks critic round 21, m-129)
                    // (the "‹" hung before the word, as the player's panels have it, Back going back to
                    // the menu's rows: looks critic round 26)
                    val os = com.lumera.app.os.NeonOs.active
                    Column(Modifier.padding(horizontal = if (paneWidth != null) 28.dp else 20.dp, vertical = 6.dp).then(if (timed) Modifier else Modifier.focusRequester(first).focusable())) {
                        if (!os) Text("SHARE", style = YtType.eyebrow(12.sp), modifier = Modifier.padding(bottom = 10.dp))
                        else Spacer(Modifier.height(4.dp))
                        // (the code, its link under it, and what to do in two lines under that, one
                        // column: the words in a narrow strip beside the code ran to five lines;
                        // looks critic round 15, m-126)
                        Box(Modifier.size(176.dp).clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Color.White).padding(9.dp)) {
                            if (qr != null) androidx.compose.foundation.Image(qr.asImageBitmap(), "QR code for the link", Modifier.fillMaxSize())
                        }
                        CutText(url.removePrefix("https://"), style = Yt.body(14.sp, Yt.Text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
                        Text(
                            if (asSong) "Point a phone\u2019s camera at the code to open the song in YouTube Music." else "Point a phone\u2019s camera at the code to open the video on YouTube.",
                            style = Yt.body(14.sp, Yt.Muted), maxLines = 3, modifier = Modifier.padding(top = 6.dp)
                        )
                        if (timed) PickRow(
                            PickItem(0, "Start at ${formatDuration(at * 1000L)}", if (fromHere) "On" else "Off", toggle = true), on = false, more = false, dot = false,
                            // (as wide as the menu's other rows, its plate from their edge to their edge:
                            // looks critic round 28 found it 43 px short at the right, m-134)
                            modifier = Modifier.padding(top = 10.dp).layout { m, c ->
                                val extra = 32.dp.roundToPx()
                                val w = if (c.hasBoundedWidth) c.maxWidth + extra else m.maxIntrinsicWidth(c.maxHeight)
                                val p = m.measure(c.copy(minWidth = w, maxWidth = w))
                                layout(if (c.hasBoundedWidth) c.maxWidth else p.width, p.height) { p.place(-16.dp.roundToPx(), 0) }
                            }.focusRequester(first)
                        ) { fromHere = !fromHere; android.util.Log.i("NeonYouTube", "card menu: share start at ${if (fromHere) "$at s" else "the start"}") }
                    }
                } else Column(
                    // (Neon Tokyo OS: the rows scroll inside the menu, the focused one brought into
                    // view, so a long list keeps to the pane or the screen: looks critic round 15
                    // found the menu 9 px past Now Playing's pane, the function critic rows past
                    // the screen's foot with no way to them)
                    // (and melting under the header once scrolled: the first row slid under it
                    // whole; looks critic round 20, m-128)
                    // (and no sliver of a row above the first left at the top: the clear band deeper;
                    // looks critic round 27, m-133)
                    // (and the foot melting too while rows wait below it, so a row cut through its
                    // words never stands at the bottom: looks critic round 22, m-71)
                    // (and a list longer than the room ends partway into a row, its words' top half
                    // melting at the foot, so it reads as going on: looks critic round 29 found Now
                    // Playing's More ending flush on Fade between songs with Share and Save queue
                    // hidden under it, m-134)
                    if (com.lumera.app.os.NeonOs.active) Modifier.weight(1f, fill = false).osTopFade(30.dp, clear = 0.45f) { rowsScroll.value > 0 }
                        .footFade(28.dp) { rowsScroll.value < rowsScroll.maxValue }
                        .layout { m, c ->
                            val pitch = 48.dp.roundToPx()
                            val peek = 36.dp.roundToPx()
                            // (in Now Playing's pane too, where its More opens: run 679 still ended on a
                            // whole row there, the next one's top under the foot's melt)
                            // (and as near the room's foot as a cut partway into a row allows, never a
                            // row's height short of it: looks critic round 31 found a dead band 65 px
                            // tall under the melt, m-133)
                            // (the row under the last whole one shown to 55 % of its height, so the top of
                            // its words reads as melting into the foot: 20 dp of it showed no words at
                            // all and read as an empty band under the menu; looks critic round 39, m-71)
                            val cap = if (c.hasBoundedHeight && actions.size * pitch > c.maxHeight) {
                                val r = c.maxHeight % pitch
                                val part = pitch * 55 / 100
                                // (and with no room for as much as that, what there is of it: a whole row was
                                // let go for a dp and a half; looks critic round 46, m-164)
                                if (r >= part) c.maxHeight - r + part else if (r >= 14.dp.roundToPx()) c.maxHeight else (c.maxHeight - r - pitch + part).coerceAtLeast(peek)
                            } else c.maxHeight
                            val p = m.measure(c.copy(minHeight = minOf(c.minHeight, cap), maxHeight = cap))
                            layout(p.width, p.height) { p.place(0, 0) }
                        }
                        .verticalScroll(rowsScroll) else Modifier
                ) {
                    actions.forEachIndexed { i, (action, label) ->
                        // (the sleep timer as the player's settings have it: its name, what it is set
                        // to on the right, a chevron; looks critic round 16 found "Sleep timer: 15 min")
                        val sleepRow = com.lumera.app.os.NeonOs.active && action == CardAction.Sleep
                        // (Delete the playlist asks once more right here: the first OK says so on
                        // the row itself, a second deletes; function critic round 21 found the
                        // menu had to be opened again for the second ask)
                        val drops = action == CardAction.DropList || action == CardAction.DropAccount || action == CardAction.ClearAccount
                        val shown = if (!drops || !dropArmed) label else if (action == CardAction.ClearAccount) "Press OK again to clear them" else if (label.startsWith("Remove")) "Press OK again to remove it" else "Press OK again to delete “" + label.substringAfter("“")
                        val fadeRow = action == CardAction.SongFade
                        PickRow(
                            if (sleepRow) PickItem(i, "Sleep timer", label.substringAfter(": ", "Off").replaceFirstChar { it.uppercase() })
                            else if (action == CardAction.RestLook) PickItem(i, "Screen while it plays", label.substringAfter(": "))
                            else if (fadeRow) PickItem(i, "Fade between songs", label.substringAfter(": "), toggle = true, cycles = true)
                            else if (action == CardAction.RadioLeans) PickItem(i, "Radio plays", label.substringAfter(": "), toggle = true, cycles = true)
                            else PickItem(i, shown, null),
                            on = false, more = action == CardAction.SaveToPlaylist || action == CardAction.Share || sleepRow || action == CardAction.RestLook,
                            // (in the pane no room kept for a chosen mark, which a menu never shows)
                            dot = paneWidth == null, lead = i == 0,
                            modifier = (if (i == 0) Modifier.focusRequester(first).then(if (marks.isNotEmpty()) Modifier.focusProperties { up = firstMark } else Modifier) else Modifier).let { if (action == CardAction.Share) it.focusRequester(shareRow) else it }.padding(horizontal = if (paneWidth != null) 12.dp else 10.dp)
                                .let { m -> if (drops) m.onFocusChanged { if (!it.isFocused && dropArmed) dropArmed = false } else m }
                        ) {
                            when (action) {
                                CardAction.SaveToPlaylist -> playlists = true
                                CardAction.Share -> YtCardMenu.sharing.value = true
                                // (over a song its choices stand in one line under it, not stepped through
                                // one press at a time; critic of an evening with music, 26 Dec)
                                CardAction.Sleep -> if (place == YtCardMenu.Place.Playing && now.songMode) { sleepAsked.tryEmit(Unit); onAction(v, action) } else com.lumera.app.youtube.YtPlayback.sleepNext()
                                CardAction.RestLook -> { restLookAsked.tryEmit(Unit); onAction(v, action) }
                                CardAction.SongFade -> com.lumera.app.youtube.YtPlayback.songFadeNext(menuContext)
                                CardAction.RadioLeans -> com.lumera.app.youtube.YtPlayback.radioLeansNext(menuContext)
                                CardAction.DropList, CardAction.DropAccount, CardAction.ClearAccount -> if (dropArmed) onAction(v, action) else dropArmed = true
                                else -> onAction(v, action)
                            }
                        }
                    }
                }
            }
        } }, modifier = Modifier.fillMaxSize()) { ms, c ->
            // (a hidden AnimatedVisibility lays out nothing at all)
            // (Neon Tokyo OS: inside Now Playing's queue pane the menu is the pane's own height, top
            // to foot, so no dimmed row peeks out under it: looks critic round 14, m-124/m-125)
            // (a list longer than the pane, which has no scroll, still runs on below it whole)
            val paneRect = YtCardMenu.queuePane.takeIf { com.lumera.app.os.NeonOs.active && anchor == null && (YtCardMenu.place == YtCardMenu.Place.Queue || YtCardMenu.place == YtCardMenu.Place.Playing) }
            val paneFill = paneRect?.height?.toInt()?.takeIf { it in 1..c.maxHeight }
            val paneRoom = paneRect?.let { (c.maxHeight - it.top.toInt()).coerceAtLeast(paneFill ?: 0) }
            // (the pane's own height exactly, its rows scrolling inside: looks critic round 15)
            // (beside a card, never past the screen's foot: 36 dp of air above and below, its rows
            // scrolling inside; looks critic round 21 found Share at the very edge, m-71)
            val besideCard = com.lumera.app.os.NeonOs.active && anchor != null && paneRect == null
            val airPx = with(density) { 36.dp.roundToPx() }
            val panel = ms.firstOrNull()?.measure(if (paneFill != null && paneRoom != null) c.copy(minWidth = 0, minHeight = paneFill, maxHeight = paneFill)
                else c.copy(minWidth = 0, minHeight = 0, maxHeight = if (besideCard) (c.maxHeight - 2 * airPx).coerceAtLeast(0) else c.maxHeight)) ?: return@Layout layout(c.maxWidth, c.maxHeight) {}
            layout(c.maxWidth, c.maxHeight) {
                val a = anchor
                val gap = with(density) { 18.dp.toPx() }
                val edge = with(density) { 36.dp.toPx() }
                // (the panel carries 36 dp of air at its right and foot of its own)
                val w = panel.width
                val h = panel.height
                val right = a?.let { it.right + gap }?.takeIf { it + w <= c.maxWidth }
                val left = a?.let { it.left - gap - w + edge }?.takeIf { it >= edge }
                val x = (right ?: left)
                val above = YtCardMenu.playingButton.takeIf { com.lumera.app.os.NeonOs.active && a == null && YtCardMenu.place == YtCardMenu.Place.Playing }
                val pane = YtCardMenu.queuePane.takeIf { com.lumera.app.os.NeonOs.active && a == null && (YtCardMenu.place == YtCardMenu.Place.Queue || YtCardMenu.place == YtCardMenu.Place.Playing) }
                if (pane != null) {
                    // (on the pane itself, its top to its foot)
                    panel.place(pane.left.toInt(), pane.top.toInt())
                } else if (above != null) {
                    // (Neon Tokyo OS: Now Playing's More opens above its button, its foot clear of the
                    // buttons' row, at the screen's right as before; a list too long to fit there
                    // keeps a little air at the top instead)
                    val foot = with(density) { 36.dp.toPx() }
                    val y = (above.top - with(density) { 14.dp.toPx() } - (h - foot)).coerceAtLeast(with(density) { 20.dp.toPx() })
                    panel.place(c.maxWidth - w, y.toInt())
                } else if (a == null || x == null) panel.place(c.maxWidth - w, c.maxHeight - h)
                else {
                    val y = (a.top - with(density) { 6.dp.toPx() }).coerceIn(edge, (c.maxHeight - h).toFloat().coerceAtLeast(edge))
                    panel.place(x.toInt(), y.toInt())
                }
            }
        }
        // Save to playlist: the account's playlists in the panel's place; Back closes all
        AnimatedVisibility(
            video != null && playlists,
            enter = fadeIn(tween(160)) + slideInHorizontally(tween(300)) { it / 6 },
            exit = fadeOut(tween(140)) + slideOutHorizontally(tween(220)) { it / 8 },
            modifier = Modifier.align(Alignment.BottomEnd)
        ) {
            val v = last ?: return@AnimatedVisibility
            // (over Now Playing, a song kept as a song, whatever card it came from, so its list
            // reaches the party's phones: function critic round 20 found a linked song kept as a video)
            val asSong = com.lumera.app.os.NeonOs.active && YtPlayback.state.value.songMode && v.kind == com.lumera.app.youtube.YtVideo.Kind.Video &&
                (YtCardMenu.place == YtCardMenu.Place.Queue || YtCardMenu.place == YtCardMenu.Place.Playing)
            PlaylistsSheet(v.id, active = playlists, back = false, video = if (asSong) v.copy(kind = com.lumera.app.youtube.YtVideo.Kind.Music) else v) { id, on ->
                if (id == "WL" && YtPlayback.state.value.video?.id == v.id) YtPlayback.markWatchLater(on)
            }
        }
    }
    LaunchedEffect(video == null) { if (video == null) playlists = false }
}

private val Color08 = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f)


/** Neon Tokyo OS: signed out, Save keeps an album or playlist on this TV (and takes it out again). */
private fun savedLabel(video: YtVideo, signedIn: Boolean): String = when {
    signedIn || !com.lumera.app.os.NeonOs.active -> "Save to your library"
    com.lumera.app.youtube.MusicListens.isSaved(video) -> "Take out of Saved on this TV"
    else -> "Save on this TV"
}

/** Neon Tokyo OS: a list that runs on below its foot melts away over [height] there, while [on]. */
private fun Modifier.footFade(height: androidx.compose.ui.unit.Dp, on: () -> Boolean): Modifier = drawWithContent {
    if (!on()) { drawContent(); return@drawWithContent }
    val h = height.toPx().coerceAtMost(size.height)
    val top = size.height - h
    val reach = 96.dp.toPx()
    clipRect(-reach, -reach, size.width + reach, top) { this@drawWithContent.drawContent() }
    drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(-reach, top, size.width + reach, size.height), androidx.compose.ui.graphics.Paint())
    clipRect(-reach, top, size.width + reach, size.height) { this@drawWithContent.drawContent() }
    drawRect(
        androidx.compose.ui.graphics.Brush.verticalGradient(0f to androidx.compose.ui.graphics.Color.Black, 0.85f to androidx.compose.ui.graphics.Color.Transparent, startY = top, endY = size.height),
        topLeft = androidx.compose.ui.geometry.Offset(-reach, top),
        size = androidx.compose.ui.geometry.Size(size.width + 2 * reach, h),
        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
    )
    drawContext.canvas.restore()
}

/** Neon Tokyo OS: a channel's name in a menu line, cut at a word with "…" past 34 letters (looks critic round 41 found names cut bare). */
internal fun nameCut(name: String): String {
    val n = name.trim()
    if (n.length <= 34) return n
    val c = n.take(33)
    val at = c.lastIndexOf(' ').takeIf { it >= 20 } ?: c.length
    return c.take(at).trimEnd(' ', ',', '-', '\u00B7', '|') + "\u2026"
}
