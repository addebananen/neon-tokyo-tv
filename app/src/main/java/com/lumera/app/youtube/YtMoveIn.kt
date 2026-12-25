package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: what was saved on this TV before anyone signed in, moved to the account when it is
 * asked for. Signed in, the TV's own Watch later, likes, followed channels and playlists stood
 * nowhere, as if they were lost (critic of the signed-in evening, 25 Dec). One thing at a time, each
 * let go of here only once YouTube has taken it: what is refused, or not come to yet, is still here.
 */
internal object YtMoveIn {
    /** One of the TV's own playlists, in its own order. */
    class TvList(val key: String, val name: String, val videos: List<YtVideo>)

    /** All there is to move, each as the TV shows it, the newest first. */
    class Saved(
        val later: List<YtVideo> = emptyList(), val liked: List<YtVideo> = emptyList(), val follows: List<YtFollows.Followed> = emptyList(),
        val lists: List<TvList> = emptyList(), val pages: List<YtVideo> = emptyList()
    ) {
        /** The things to move, a playlist's videos counted one by one. */
        val size: Int get() = later.size + liked.size + follows.size + lists.sumOf { it.videos.size } + pages.size

        /** How many there are of each kind, with its name, those there are none of left out. */
        fun lines(): List<Pair<Int, String>> = listOf(
            Triple(later.size, "video in Watch later", "videos in Watch later"), Triple(liked.size, "like", "likes"), Triple(follows.size, "channel you follow", "channels you follow"),
            Triple(lists.size, "playlist", "playlists"), Triple(pages.size, "saved album or playlist", "saved albums and playlists")
        ).filter { it.first > 0 }.map { (n, one, many) -> n to if (n == 1) one else many }

        /** How long it takes to move, in words. */
        val takes: String get() = (size * EACH_MS / 60_000L).let { if (it < 2) "about a minute" else "about $it minutes" }

        /** A few pictures of it, no two the same. */
        fun covers(max: Int): List<YtVideo> = (later.take(2) + liked.take(2) + lists.flatMap { it.videos.take(1) } + later.drop(2) + liked.drop(2) + lists.flatMap { it.videos.drop(1) } + pages)
            .filter { !it.thumb.isNullOrBlank() }.distinctBy { it.id }.take(max)
    }

    sealed interface Step {
        /** Told apart from every other. */
        val key: String
        class Follow(val who: YtFollows.Followed) : Step { override val key get() = "f:" + who.id }
        class Later(val video: YtVideo) : Step { override val key get() = "l:" + video.id }
        class Like(val video: YtVideo) : Step { override val key get() = "k:" + video.id }
        class Page(val card: YtVideo) : Step { override val key get() = "s:" + card.id }
        class Song(val list: TvList, val video: YtVideo) : Step { override val key get() = list.key + ":" + video.id }
    }

    /**
     * [saved] one by one: whom one follows first, then the oldest saved and liked before the newer,
     * so they stand in the account as they stood here, each playlist from its top.
     */
    fun steps(saved: Saved): List<Step> =
        saved.follows.asReversed().map { Step.Follow(it) } + saved.later.asReversed().map { Step.Later(it) } + saved.liked.asReversed().map { Step.Like(it) } +
            saved.pages.asReversed().map { Step.Page(it) } + saved.lists.asReversed().flatMap { l -> l.videos.map { Step.Song(l, it) } }

    /** What is saved on this TV now. */
    fun now(): Saved = Saved(
        YtLocalLists.items(YtLocalLists.WATCH_LATER), (MusicListens.liked() + YtLocalLists.items(YtLocalLists.LIKED)).distinctBy { it.id }, YtFollows.all(),
        YtLocalLists.lists().map { (k, n) -> TvList(k, n, YtLocalLists.items(k)) }.filter { it.videos.isNotEmpty() }, MusicListens.saved()
    )

    /** Whether there is anything to move for the one who is signed in. */
    fun offers(): Boolean = com.lumera.app.os.NeonOs.active && YtEngine.account.value != null && !YtGuest.has() && job?.isActive != true && now().size > 0

    /** Whether the one who just signed in is to be asked: not one who has said before that it stays here. */
    fun asks(context: Context): Boolean = offers() && YtEngine.account.value?.key?.let { MusicListens.seedOwner(it) !in kept(context) } == true

    /** What is saved here stays here: not asked about again as this account signs in (it stands under Account). */
    fun keepsHere(context: Context) {
        val who = YtEngine.account.value?.key ?: return
        prefs(context).edit().putStringSet(KEPT, kept(context) + MusicListens.seedOwner(who)).apply()
    }
    private fun prefs(context: Context) = context.getSharedPreferences("neon_yt_move_in", Context.MODE_PRIVATE)
    private fun kept(context: Context): Set<String> = prefs(context).getStringSet(KEPT, null).orEmpty()

    /** How far it has come ([done] of [of]); null: nothing is being moved. */
    data class At(val done: Int, val of: Int, val stopping: Boolean = false)
    private val _at = MutableStateFlow<At?>(null)
    val at = _at.asStateFlow()
    /** How it went, for the screen to say. */
    val said = MutableSharedFlow<String>(extraBufferCapacity = 2)

    // (its own: leaving YouTube half way doesn't stop it)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    /** What YouTube wouldn't take, by its [Step.key]. */
    private val refused = HashSet<String>()

    /** Moves it all to the account signed in. */
    fun start() {
        if (!offers()) return
        val whose = YtEngine.account.value?.key ?: return
        // (what YouTube wouldn't have the last time comes last: a few videos gone from YouTube at the
        // front would stop it at the same place each time)
        val steps = steps(now()).sortedBy { it.key in refused }
        job = scope.launch {
            val ids = HashMap<String, String>()
            val without = HashSet<String>()
            var taken = 0
            var row = 0
            try {
                Log.i("NeonYouTube", "move in: ${steps.size} things")
                for ((i, s) in steps.withIndex()) {
                    if (_at.value?.stopping == true) {
                        Log.i("NeonYouTube", "move in: stopped at $taken of ${steps.size}")
                        said.tryEmit(if (taken == 0) "Nothing was moved" else "Stopped. What isn\u2019t in your account yet is still on this TV")
                        return@launch
                    }
                    _at.value = At(i, steps.size)
                    // (someone else, or a guest, since: it is not theirs)
                    if (YtEngine.account.value?.key != whose || YtGuest.has()) return@launch
                    if (s is Step.Song && s.list.key in without) continue
                    if (take(s, ids, without)) { letGo(s); refused -= s.key; taken++; row = 0 } else { refused += s.key; if (++row >= REFUSED) break }
                    // (slower while it says no)
                    delay(APART_MS * (1 + row * 2))
                }
                Log.i("NeonYouTube", "move in: $taken of ${steps.size} taken")
                said.tryEmit(over(taken, steps.size, stopped = row >= REFUSED))
            } finally {
                _at.value = null
            }
        }
    }

    /** No more is moved after the one on its way; what has been is in the account, the rest here. */
    fun stop() { _at.value = _at.value?.copy(stopping = true) }

    /** How it went, in words. */
    fun over(taken: Int, of: Int, stopped: Boolean): String = when {
        taken >= of -> "All that was saved on this TV is in your account now"
        taken == 0 -> "YouTube didn\u2019t take it. It is all still on this TV"
        stopped -> "YouTube stopped taking it: $taken of $of moved, the rest is still on this TV"
        else -> "$taken of $of moved. What YouTube didn\u2019t take is still on this TV"
    }

    private suspend fun take(s: Step, ids: HashMap<String, String>, without: HashSet<String>): Boolean = when (s) {
        is Step.Follow -> YtEngine.subscribe(s.who.id, true)
        is Step.Later -> keep(YtLists.LATER, s.video.id)
        is Step.Like -> YtEngine.like(s.video, true)
        is Step.Page -> YtEngine.savePlaylist(s.card)
        is Step.Song -> ids[s.list.key]?.let { keep(it, s.video.id) } ?: begin(s, ids, without)
    }

    /** [video] into the account's [list]; one that stands there already is there, whatever YouTube says of adding it again. */
    private suspend fun keep(list: String, video: String): Boolean =
        YtEngine.keepIn(list, video, true) || YtEngine.playlistsOrNull(video)?.any { it.id == list && it.has } == true

    /** The first video of one of the TV's playlists: into the account's own of that name, or a new one made with it. */
    private suspend fun begin(s: Step.Song, ids: HashMap<String, String>, without: HashSet<String>): Boolean {
        // (one begun before and broken off is gone on with, never made twice; not known: not made, asked again with the next)
        val before = YtEngine.playlistsOrNull(s.video.id) ?: return false
        before.firstOrNull { it.title == s.list.name }?.let { ids[s.list.key] = it.id; return it.has || keep(it.id, s.video.id) }
        if (!YtEngine.newPlaylist(s.list.name, s.video.id)) return false
        // (YouTube can take some seconds to list a new one)
        for (wait in longArrayOf(0L, 1_500L, 3_000L, 5_000L, 8_000L)) {
            if (wait > 0) delay(wait)
            val new = YtEngine.playlistsOrNull(s.video.id).orEmpty().firstOrNull { it.title == s.list.name && before.none { b -> b.id == it.id } } ?: continue
            ids[s.list.key] = new.id
            return true
        }
        // (made, but not to be found: the rest of it stays here for another time)
        Log.w("NeonYouTube", "move in: a new playlist was not listed")
        without += s.list.key
        return true
    }

    private fun letGo(s: Step) {
        when (s) {
            is Step.Follow -> if (YtFollows.isFollowed(s.who.id)) YtFollows.toggle(s.who.id, s.who.name, s.who.thumb)
            is Step.Later -> YtLocalLists.set(YtLocalLists.WATCH_LATER, s.video, false)
            is Step.Like -> {
                if (MusicListens.isLiked(s.video.id)) MusicListens.like(s.video, false)
                if (YtLocalLists.has(YtLocalLists.LIKED, s.video.id)) YtLocalLists.set(YtLocalLists.LIKED, s.video, false)
            }
            is Step.Page -> if (MusicListens.isSaved(s.card.id)) MusicListens.toggleSaved(s.card)
            is Step.Song -> { YtLocalLists.set(s.list.key, s.video, false); if (YtLocalLists.items(s.list.key).isEmpty()) YtLocalLists.dropList(s.list.key) }
        }
    }

    /** Asked for one by one, so YouTube takes them as someone's own. */
    private const val APART_MS = 350L
    /** So many refused in a row: it takes no more. */
    private const val REFUSED = 6
    /** What one takes, asked for and waited out. */
    private const val EACH_MS = 800L
    private const val KEPT = "kept_here"
}
