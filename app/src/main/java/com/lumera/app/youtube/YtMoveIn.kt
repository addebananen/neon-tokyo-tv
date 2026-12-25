package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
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
 * (They are let go of some at a time, [TOGETHER]: each going writes its list and makes the rows of it
 * again. One moved and not let go of, the box having gone off, is only asked for once more.)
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
            val moved = ArrayList<Step>()
            var taken = 0
            var gone = 0
            var row = 0
            try {
                Log.i("NeonYouTube", "move in: ${steps.size} things")
                for ((i, s) in steps.withIndex()) {
                    if (_at.value?.stopping == true) {
                        letGo(moved)
                        Log.i("NeonYouTube", "move in: stopped at $taken of ${steps.size}")
                        said.tryEmit(if (taken == 0) "Nothing was moved" else "Stopped. What isn\u2019t in your account yet is still on this TV")
                        return@launch
                    }
                    _at.value = At(i, steps.size)
                    // (someone else, or a guest, since: it is not theirs)
                    if (YtEngine.account.value?.key != whose || YtGuest.has()) return@launch
                    if (s is Step.Song && s.list.key in without) continue
                    // (let go of here meanwhile, by whoever sits here: not wanted in the account either)
                    if (!stands(s)) { gone++; continue }
                    val ok = try { take(s, ids, without) } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("NeonYouTube", "move in: ${s.key} failed", e); false }
                    if (ok) { moved += s; refused -= s.key; taken++; row = 0 } else { refused += s.key; if (++row >= REFUSED) break }
                    if (moved.size >= TOGETHER) letGo(moved)
                    // (slower while it says no)
                    delay(APART_MS * (1 + row * 2))
                }
                letGo(moved)
                Log.i("NeonYouTube", "move in: $taken of ${steps.size - gone} taken")
                said.tryEmit(over(taken, steps.size - gone, stopped = row >= REFUSED))
            } finally {
                letGo(moved)
                _at.value = null
            }
        }
    }

    /** No more is moved after the one on its way; what has been is in the account, the rest here. */
    fun stop() { _at.value = _at.value?.copy(stopping = true) }

    /** Waits for the last of a move that was broken off, another account's, to be done with. */
    suspend fun settle() { job?.join() }

    /** How it went, in words. */
    fun over(taken: Int, of: Int, stopped: Boolean): String = when {
        of == 0 -> "Nothing was left to move"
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
        // (never Watch later itself for a list of that name, nor one another of the TV's lists went into)
        before.firstOrNull { it.title == s.list.name && !YtLists.fixed(it.id) && it.id !in ids.values }?.let { ids[s.list.key] = it.id; return it.has || keep(it.id, s.video.id) }
        // (a no can be an answer that was only late: the rest of it waits for another time, when the
        // list is found by its name if it was made after all, never made a second time now)
        if (!YtEngine.newPlaylist(s.list.name, s.video.id)) { without += s.list.key; return false }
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

    /** Whether [s] is still kept on this TV. */
    private fun stands(s: Step): Boolean = when (s) {
        is Step.Follow -> YtFollows.isFollowed(s.who.id)
        is Step.Later -> YtLocalLists.has(YtLocalLists.WATCH_LATER, s.video.id)
        is Step.Like -> MusicListens.isLiked(s.video.id) || YtLocalLists.has(YtLocalLists.LIKED, s.video.id)
        is Step.Page -> MusicListens.isSaved(s.card.id)
        is Step.Song -> YtLocalLists.has(s.list.key, s.video.id)
    }

    /** What has [moved] is let go of here, and forgotten as moved. */
    private fun letGo(moved: MutableList<Step>) {
        // (a guest's own things are here now: the owner's are asked for once more another time)
        if (YtGuest.has()) moved.clear()
        if (moved.isEmpty()) return
        moved.filterIsInstance<Step.Follow>().mapTo(HashSet()) { it.who.id }.let { if (it.isNotEmpty()) YtFollows.letGo(it) }
        moved.filterIsInstance<Step.Later>().mapTo(HashSet()) { it.video.id }.let { if (it.isNotEmpty()) YtLocalLists.takeOut(YtLocalLists.WATCH_LATER, it) }
        moved.filterIsInstance<Step.Like>().mapTo(HashSet()) { it.video.id }.let { if (it.isNotEmpty()) { MusicListens.unlike(it); YtLocalLists.takeOut(YtLocalLists.LIKED, it) } }
        moved.filterIsInstance<Step.Page>().forEach { if (MusicListens.isSaved(it.card.id)) MusicListens.toggleSaved(it.card) }
        moved.filterIsInstance<Step.Song>().groupBy({ it.list.key }, { it.video.id }).forEach { (list, ids) -> YtLocalLists.takeOut(list, ids.toSet()) }
        moved.clear()
    }

    /** Asked for one by one, so YouTube takes them as someone's own. */
    private const val APART_MS = 350L
    /** So many refused in a row: it takes no more. */
    private const val REFUSED = 6
    /** So many are let go of here at once. */
    private const val TOGETHER = 20
    /** What one takes, asked for and waited out. */
    private const val EACH_MS = 800L
    private const val KEPT = "kept_here"
}
