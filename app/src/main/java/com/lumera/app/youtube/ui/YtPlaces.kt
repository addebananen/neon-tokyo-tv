package com.lumera.app.youtube.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import com.lumera.app.youtube.YtScreen
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: where one was on a page (an artist, an album, a channel, a list) while something
 * opened from it covers it: Back lands on the card it was opened from, the page scrolled as it was.
 * Each page has its own, for as long as it is under what is open.
 */
internal class YtPlace(private val kept: MutableState<String?>) {
    /** The spot to go back to, until it has the focus. */
    var wanted by mutableStateOf(kept.value)
    /** The page is come back to, not opened. */
    val back = kept.value != null
    /** The page has given the focus out once: a head that scrolls back in doesn't take it again. */
    var settled = false
    /** Something on the page has the focus. */
    var inside = false
    /** What the page gives the focus to as it opens ([settle]). */
    var first: FocusRequester? = null

    fun at(spot: String) { kept.value = spot }

    /** What was pressed won't be what one comes back to: the page's first button has the focus then, as on a page just opened. */
    fun forget() { kept.value = null }
}

internal val LocalYtPlace = compositionLocalOf<YtPlace?> { null }
/** The row a card stands in: the same video can be on a page twice. */
internal val LocalYtPlaceRow = compositionLocalOf { "" }

/** The name [screen]'s place is kept under (null: a screen that keeps none, as the player). */
internal fun placeKey(screen: YtScreen?): String? = when (screen) {
    is YtScreen.Grid -> "grid|${screen.title}|${screen.eyebrow}"
    is YtScreen.Channel -> "channel|${screen.channelId}"
    is YtScreen.SubjectPage -> "subject|${screen.name}"
    is YtScreen.MusicPage -> "music|${screen.id}"
    // (a show's page goes by the episode to go on with, which is another one after watching)
    is YtScreen.Show -> if (com.lumera.app.os.NeonOs.active) "show|${screen.show.id}" else null
    is YtScreen.Frames -> "frames"
    is YtScreen.ChannelSearch -> "in|${screen.channelId}"
    else -> null
}

/** [screen]'s content, its lists' places and the card last in focus kept in [holder] while it is under another. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun YtKeepsPlace(holder: SaveableStateHolder, screen: YtScreen?, /** the page is the one in front, nothing over it */ front: () -> Boolean, content: @Composable () -> Unit) {
    val key = placeKey(screen)
    if (key == null) { content(); return }
    holder.SaveableStateProvider(key) {
        val kept = rememberSaveable { mutableStateOf<String?>(null) }
        val place = remember { YtPlace(kept) }
        // (a card that is gone since is not waited for for ever: it would take the focus whenever it came by)
        val focus = LocalFocusManager.current
        LaunchedEffect(place) {
            delay(2_500)
            if (place.wanted != null) {
                place.wanted = null
                if (!place.settled) focus.moveFocus(FocusDirection.Enter)
            }
        }
        // (a page in front never stands with nothing in focus: a channel whose first button wasn't
        // there yet as the focus was given out took no key at all; run 765, m-117)
        val page = remember { FocusRequester() }
        val held = remember { booleanArrayOf(false) }
        val inFront by rememberUpdatedState(front)
        LaunchedEffect(page) {
            var none = 0
            delay(1_200)
            while (true) {
                com.lumera.app.youtube.delayInFront(400)
                if (held[0] || !inFront()) { none = 0; continue }
                if (++none < 2) continue
                // (the page's own first button, waited for a little: asked for as a whole, a channel
                // gave the focus to its leftmost card and stood scrolled past its head; run 771, m-120)
                val own = place.first
                if (own == null || runCatching { own.requestFocus() }.isFailure) {
                    if (own != null && none < 6) continue
                    runCatching { page.requestFocus() }
                }
                none = 0
                delay(60)
                if (held[0]) { place.settled = true; android.util.Log.w("NeonYouTube", "focus: nothing had it on ${key.take(50)}, its first now does") }
            }
        }
        Box(Modifier.fillMaxSize().focusRequester(page).onFocusChanged { held[0] = it.hasFocus; place.inside = it.hasFocus }.focusGroup()) {
            CompositionLocalProvider(LocalYtPlace provides place, content = content)
        }
    }
}

/** The places of pages no longer open are let go of, once they have faded out. */
@Composable
internal fun YtPlacesOf(holder: SaveableStateHolder, stack: List<YtScreen>) {
    val known = remember { HashSet<String>() }
    LaunchedEffect(stack) {
        val now = stack.mapNotNull { placeKey(it) }.toSet()
        known += now
        delay(600)
        val gone = known - now
        gone.forEach { holder.removeState(it) }
        known -= gone
    }
}

/** What has the focus tells its page's place ([spot] within its row), and takes it back when the page is come back to. */
@Composable
internal fun Modifier.keepsPlace(spot: String): Modifier {
    val place = LocalYtPlace.current ?: return this
    val name = LocalYtPlaceRow.current + "|" + spot
    val me = remember { FocusRequester() }
    // (Back's own ask for the last card in focus is for this one too, not for one on the page that closes)
    val sink = LocalFocusSink.current
    if (place.wanted == name) LaunchedEffect(name) {
        // (a few frames for the list to stand where it stood)
        repeat(2) { withFrameNanos { } }
        if (place.wanted == name && runCatching { me.requestFocus() }.isSuccess) {
            place.wanted = null
            place.settled = true
            android.util.Log.i("NeonYouTube", "page: back on \"${name.take(60)}\"")
        }
    }
    return this.focusRequester(me).onFocusChanged { if (it.isFocused) { place.at(name); sink(me) } }
}

/**
 * The page's content is there: the focus goes to the card one left it from, or to [first] on a page
 * just opened. [toTop] brings [first] into sight when that card is gone from a page that stands
 * scrolled down.
 */
internal suspend fun YtPlace?.settle(first: FocusRequester, waitMs: Long = 80, toTop: suspend () -> Unit = {}) {
    if (this != null) this.first = first
    if (this != null && settled) return
    if (this != null && wanted != null) {
        repeat(45) { if (wanted != null) withFrameNanos { } }
        if (wanted == null) return
        wanted = null
        toTop()
        withFrameNanos { }
    } else delay(waitMs)
    // (Neon Tokyo OS: not there yet, on a TV busy with the page itself: asked again as it comes)
    repeat(if (this == null) 1 else 90) { n ->
        // (someone has gone on to something else on the page meanwhile)
        if (n > 0 && this?.inside == true) { this?.settled = true; return }
        if (runCatching { first.requestFocus() }.isSuccess) { this?.settled = true; return }
        withFrameNanos { }
    }
}
