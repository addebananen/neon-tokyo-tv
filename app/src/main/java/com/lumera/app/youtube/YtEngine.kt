package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import com.liskovsoft.googlecommon.common.helpers.NeonEdition
import com.liskovsoft.mediaserviceinterfaces.ContentService
import com.liskovsoft.mediaserviceinterfaces.MediaItemService
import com.liskovsoft.mediaserviceinterfaces.ServiceManager
import com.liskovsoft.mediaserviceinterfaces.SignInService
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import io.reactivex.Observable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx2.asFlow
import kotlinx.coroutines.rx2.awaitFirst
import kotlinx.coroutines.rx2.awaitFirstOrNull
import kotlinx.coroutines.withContext

/**
 * Neon Tokyo's door to YouTube. Underneath is SmartTube's engine (third_party/smarttube): it signs
 * in the way the YouTube TV app does (a code on youtube.com/activate), asks YouTube for the same
 * home feed, subscriptions, library and music the account sees everywhere else, turns videos into
 * playable streams and fetches SponsorBlock's segments. Everything here hands that on as plain
 * Kotlin values for the Neon screens, and runs off the main thread.
 */
object YtEngine {
    private const val TAG = "YtEngine"

    @Volatile private var ready = false

    private val manager: ServiceManager get() = YouTubeServiceManager.instance()
    val content: ContentService get() = manager.contentService
    val items: MediaItemService get() = manager.mediaItemService
    val signIn: SignInService get() = manager.signInService

    private val _account = MutableStateFlow<YtAccount?>(null)
    /** The signed-in Google account, or null while signed out. */
    val account: StateFlow<YtAccount?> = _account.asStateFlow()

    /**
     * Starts the engine once; cheap to call again. [warm] false: only to ask YouTube something, or
     * for a phone that may come; what a video needs is fetched ahead once someone else says true.
     */
    fun init(context: Context, warm: Boolean = true) {
        if (ready && (!warm || warmed)) return
        begin(context)
        // Fetches YouTube's player code and keys ahead (in the background, as SmartTube does at
        // start), so the first video does not wait for them
        // (Neon Tokyo OS: not in the box's first moments, when Home's film, glass and first frame
        // want the cores: health's 7.2 s first-frame freeze had the warm-up's script load beside
        // the film's first reads and the glass, the speed critic, round 7. A video asked for
        // sooner fetches what it needs itself)
        if (com.lumera.app.os.NeonOs.active && !warm) return
        synchronized(this) { if (warmed) return; warmed = true }
        if (com.lumera.app.os.NeonOs.active) {
            val up = android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()
            if (up < WARM_AFTER_START_MS) {
                Log.i(TAG, "player warm-up in ${(WARM_AFTER_START_MS - up) / 1000} s, once Home is up")
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ warmUp() }, WARM_AFTER_START_MS - up)
                return
            }
        }
        warmUp()
    }

    /** What a video needs fetched ahead has been asked for, once in this process. */
    @Volatile private var warmed = false

    private fun begin(context: Context) {
        if (ready) return
        synchronized(this) {
            if (ready) return
            // (Neon Tokyo OS: before the engine asks anything: what YouTube refuses is told, and so is
            // an account whose sign-in Google took back)
            if (com.lumera.app.os.NeonOs.active) {
                NeonEdition.os = true
                val p = context.applicationContext.getSharedPreferences(LOST_PREFS, Context.MODE_PRIVATE)
                lostPrefs = p
                _lost.value = p.getString("name", null)?.let { YtAccount(it, p.getString("email", null).orEmpty(), p.getString("avatar", null), selected = false) }
                NeonEdition.onSignInRefused = NeonEdition.OnSignInRefused { refused(it) }
            }
            GlobalPreferences.instance(context.applicationContext)
            ready = true
        }
        // (Neon Tokyo OS: a guest who had the TV before a restart, before anyone asks YouTube anything)
        YtGuest.wake(context)
    }

    private fun warmUp() {
        runCatching { manager.warmUpCacheIfNeeded() }.onFailure { Log.w(TAG, "Warm-up failed", it) }
    }

    /** How long after the app's process starts the OS fetches YouTube's player code ahead. */
    private const val WARM_AFTER_START_MS = 20_000L

    /**
     * A stream stopped working (expired after hours paused, refused): forgets the streams kept for
     * the last video, so the next ask gets fresh ones. With [otherClient], also asks as another
     * kind of YouTube client next time, which is how SmartTube gets past a client YouTube refuses.
     */
    fun freshStreams(otherClient: Boolean) {
        if (otherClient) switchedAt = android.os.SystemClock.elapsedRealtime()
        runCatching { if (otherClient) manager.switchNextClientNow() else manager.invalidateFormatCache() }
            .onFailure { Log.w(TAG, "Could not reset streams", it) }
    }

    /** When another kind of client was last asked for (0: the first one is in use). */
    @Volatile private var switchedAt = 0L

    /**
     * Neon Tokyo OS: YouTube asked as the best kind of client again. One refused for a moment left
     * every later video to the next in turn, for as long as the box was on, and a few such moments
     * to one with less picture (resilience critic, 25 Dec).
     */
    fun firstClientAgain() {
        if (switchedAt == 0L || !com.lumera.app.os.NeonOs.active) return
        switchedAt = 0L
        runCatching { manager.firstClientAgain() }.onFailure { Log.w(TAG, "Could not go back to the first client", it) }
        Log.i("NeonYouTube", "client: the first one again")
    }

    /** Reads the signed-in account again, off the main thread. */
    suspend fun refreshAccount(): YtAccount? = io {
        standIn?.let { s -> _account.value = s.account; return@io s.account }
        accountsRead()
        val acc = runCatching { signIn.selectedAccount }.getOrNull()
        val value = acc?.takeUnless { it.isEmpty }?.let { YtAccount(it.name.orEmpty(), it.email.orEmpty(), it.avatarImageUrl) }
        // (back in use: nothing is lost any more)
        if (value != null && value.key == _lost.value?.key) setLost(null)
        if (com.lumera.app.os.NeonOs.active && value?.key != _account.value?.key) { YtResume.turned(); YtLists.turned(); ownLists = emptyMap(); savedLists = emptySet(); subscribedTo = null }
        _account.value = value
        value
    }

    /**
     * Neon Tokyo OS: the accounts kept on the box are read on a thread of the engine's own as it
     * starts; asked before that thread was done, a signed-in owner was taken for nobody: a visit
     * without their feeds, and the pages kept for them thrown away (critic of the signed-in evening).
     */
    private fun accountsRead() {
        if (!com.lumera.app.os.NeonOs.active) return
        // (asked for before the engine is up, as a guest from before a restart is: waited for; taken for
        // nobody then, the owner was lost with the guest)
        val until = android.os.SystemClock.elapsedRealtime() + ACCOUNTS_READ_MS
        while (!ready && android.os.SystemClock.elapsedRealtime() < until) Thread.sleep(40)
        if (!ready) return
        val read = runCatching { (signIn as? com.liskovsoft.youtubeapi.service.YouTubeSignInService)?.awaitAccounts(ACCOUNTS_READ_MS) }.getOrNull()
        if (read == false) Log.w(TAG, "the accounts on the box were not read in ${ACCOUNTS_READ_MS / 1000} s")
    }

    private const val ACCOUNTS_READ_MS = 5_000L

    // ---- Neon Tokyo OS: a sign-in Google took back ----

    private const val LOST_PREFS = "yt_signin_lost"
    @Volatile private var lostPrefs: android.content.SharedPreferences? = null
    private val _lost = MutableStateFlow<YtAccount?>(null)

    /**
     * The account Google no longer takes (a password changed, the TV removed from the account), or
     * null. YouTube is asked as nobody meanwhile, so films and feeds go on, and the pages say who
     * should sign in again: before, the TV called them signed in while every list, like and video
     * failed (critic of the signed-in evening, 25 Dec).
     */
    val lost: StateFlow<YtAccount?> = _lost.asStateFlow()

    private fun setLost(a: YtAccount?) {
        _lost.value = a
        lostPrefs?.edit()?.apply { if (a == null) clear() else putString("name", a.name).putString("email", a.email).putString("avatar", a.avatar) }?.apply()
    }

    private val own = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val refusing = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Google refused [a]'s sign-in: asked once more, and set aside if it says the same. */
    private fun refused(a: com.liskovsoft.mediaserviceinterfaces.oauth.Account) {
        if (!refusing.compareAndSet(false, true)) return
        own.launch {
            try {
                Log.w(TAG, "sign-in refused, asked again in ${REFUSED_AGAIN_MS / 1000} s")
                kotlinx.coroutines.delay(REFUSED_AGAIN_MS)
                fun inUse() = signIn.selectedAccount?.let { nameOf(it) } == nameOf(a)
                if (!inUse()) return@launch
                val again = runCatching { (signIn as? com.liskovsoft.youtubeapi.service.YouTubeSignInService)?.checkAuth() }.exceptionOrNull()
                if (!NeonEdition.isRefused(again) || !inUse()) return@launch
                Log.w("NeonYouTube", "sign-in: Google no longer takes the account, asked as nobody until they sign in again")
                setLost(YtAccount(a.name.orEmpty(), a.email.orEmpty(), a.avatarImageUrl, selected = false))
                signIn.selectAccount(null)
                manager.invalidateCache()
                refreshAccount()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "refused sign-in not set aside", e)
            } finally {
                refusing.set(false)
            }
        }
    }

    private const val REFUSED_AGAIN_MS = 4_000L

    /** The account in [lost] taken off the box. */
    suspend fun forgetLost() = io {
        val who = _lost.value?.key ?: return@io
        runCatching { signIn.accounts.orEmpty().firstOrNull { nameOf(it) == who }?.let { signIn.removeAccount(it) } }.onFailure { Log.w(TAG, "Lost account not removed", it) }
        setLost(null)
    }

    /** Neon Tokyo OS, tests only: the account that stands in for one ([YtStandInAccount]); null on every real box. */
    @Volatile internal var standIn: YtStandInAccount? = null
        private set

    /** For CI: signed in as [name], an account made up of what a search finds (blank: signed out again). */
    internal suspend fun standInFor(name: String, refuses: Boolean, atHand: List<YtVideo> = emptyList()): Boolean {
        val s = name.takeIf { it.isNotBlank() }?.let { YtStandInAccount(it, refuses) }
        if (s != null && !s.fill(atHand)) return false
        standIn = s
        ownLists = emptyMap(); savedLists = emptySet(); subscribedTo = null
        refreshAccount()
        return true
    }

    /** For CI, which has no account: [name] shown as one Google signed out (blank: none). */
    fun loseForTest(name: String) = setLost(name.takeIf { it.isNotBlank() }?.let { YtAccount(it, "", null, selected = false) })

    fun allAccounts(): List<YtAccount> = runCatching {
        signIn.accounts.orEmpty().filterNot { it.isEmpty }.map { YtAccount(it.name.orEmpty(), it.email.orEmpty(), it.avatarImageUrl, it.isSelected) }
    }.getOrDefault(emptyList())

    // (two channels of one Google account share an email: told apart by name too)
    suspend fun switchAccount(to: YtAccount) = io {
        accountsRead()
        signIn.accounts.orEmpty().firstOrNull { nameOf(it) == to.key }?.let { signIn.selectAccount(it) }
        manager.invalidateCache()
        refreshAccount()
    }

    // ---- Neon Tokyo OS: guest mode ([YtGuest]) ----

    private fun nameOf(a: com.liskovsoft.mediaserviceinterfaces.oauth.Account): String = a.name.orEmpty() + "\u001F" + a.email.orEmpty()

    /** The account in use, as [asAgain] finds it back (null: none). */
    suspend fun who(): String? = io { accountsRead(); runCatching { signIn.selectedAccount?.takeUnless { it.isEmpty }?.let { nameOf(it) } }.getOrNull() }

    /** YouTube asked as nobody from now on; the accounts stay on the box. */
    suspend fun asNobody() = io {
        accountsRead()
        runCatching { signIn.selectAccount(null); manager.invalidateCache() }.onFailure { Log.w(TAG, "Account not set aside", it) }
        refreshAccount()
    }

    /** The account [who] in use again (null: none was). Null back: it was not found. */
    suspend fun asAgain(who: String?): YtAccount? = io {
        accountsRead()
        runCatching {
            if (who != null) signIn.accounts.orEmpty().firstOrNull { nameOf(it) == who }?.let { signIn.selectAccount(it) }
            manager.invalidateCache()
        }.onFailure { Log.w(TAG, "Account not taken back", it) }
        refreshAccount()
    }

    suspend fun signOut() = io {
        standIn?.let { standIn = null; refreshAccount(); return@io }
        signIn.selectedAccount?.let { signIn.removeAccount(it) }
        manager.invalidateCache()
        refreshAccount()
    }

    /**
     * The TV sign-in: the code to type on youtube.com/activate. The flow ends once the phone or
     * computer has said yes, and fails if the code ran out.
     */
    fun signInSteps(): Flow<SignInStep> = signIn.signInObserve().asFlow()
        .map<String, SignInStep> { SignInStep.Code(it) }
        .flowOn(Dispatchers.IO)

    // ── Feeds ─────────────────────────────────────────────────────────────────────────

    /** The home feed, row by row as YouTube sends them (the engine emits growing pages). */
    fun home(): Flow<List<YtRow>> = rows(content.homeObserve)
    fun music(): Flow<List<YtRow>> = rows(content.musicObserve)
    fun trending(): Flow<List<YtRow>> = rows(content.trendingObserve)
    fun gaming(): Flow<List<YtRow>> = rows(content.gamingObserve)
    fun news(): Flow<List<YtRow>> = rows(content.newsObserve)
    fun sports(): Flow<List<YtRow>> = rows(content.sportsObserve)
    fun live(): Flow<List<YtRow>> = rows(content.liveObserve)
    fun playlistRows(): Flow<List<YtRow>> = standIn?.playlistRows() ?: rows(content.playlistRowsObserve)
    fun channel(channelId: String): Flow<List<YtRow>> = rows(content.getChannelObserve(channelId))
    // (Neon Tokyo OS: a search waits SEARCH_S, not a page's 35 s: function critic round 11 met a
    // search that spun 71 s before it said anything)
    fun search(query: String, options: Int = 0): Flow<List<YtRow>> = rows(if (options == 0) content.getSearchObserve(query) else content.getSearchObserve(query, options), if (com.lumera.app.os.NeonOs.active) SEARCH_S else ROWS_S)
    /**
     * Neon Tokyo OS: a channel's latest uploads from its public feed (youtube.com/feeds), for a page
     * whose browse never answers: runs 493 and 517 opened the channel on an error alone.
     */
    // (read straight from the feed, not through the engine's RSS service: that one checks the feed
    // against the channel's own browse, the very call that had not answered, and timed out with
    // it; function critic round 11)
    suspend fun channelUploads(channelId: String, /** its Shorts too, marked as such */ shorts: Boolean = false): YtRow? = io {
        if (silentForTest) { kotlinx.coroutines.delay(20_000); return@io null }
        runCatching {
            val c = java.net.URL("https://www.youtube.com/feeds/videos.xml?channel_id=" + java.net.URLEncoder.encode(channelId, "UTF-8")).openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 8_000; c.readTimeout = 8_000
            try {
                if (c.responseCode != 200) { Log.w(TAG, "channel feed $channelId: HTTP ${c.responseCode}"); null }
                else c.inputStream.use { feedVideos(it, shorts = shorts) }
            } finally { c.disconnect() }
        }.onFailure { Log.w(TAG, "channel feed $channelId failed", it) }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { YtRow(com.lumera.app.os.osEn("Senaste videorna", "Latest videos"), it, null, 0) }
    }

    /**
     * Neon Tokyo OS: the feed's uploads with their lengths and live marks, which the feed does not
     * carry: read from the channel's own uploads list ("UU…") through the newest video's watch
     * page, a call apart from the channel page that did not answer. Each card keeps its place and
     * its key (the row may hold the focus); one the list does not name stays as the feed had it.
     */
    // (function critic round 12: the feed's cards had no lengths and no LIVE mark)
    suspend fun withUploadLengths(channelId: String, feed: YtRow): YtRow? {
        if (!channelId.startsWith("UC")) return null
        val newest = feed.items.firstOrNull { it.playable } ?: return null
        val list = "UU" + channelId.drop(2)
        val meta = kotlinx.coroutines.withTimeoutOrNull(12_000) { metadata(newest.copy(playlistId = list, playlistIndex = 0, raw = null)) } ?: return null
        val named = meta.suggestions.orEmpty()
            .flatMap { g -> g.mediaItems.orEmpty().mapNotNull { YtVideo.from(it) } }
            .filter { it.playable && it.playlistId == list }
            .associateBy { it.id }
        if (named.isEmpty()) return null
        var told = 0
        val items = feed.items.map { v ->
            val f = named[v.id] ?: return@map v
            if (f.durationMs <= 0L && !f.isLive && !f.isUpcoming) return@map v
            told++
            v.copy(durationMs = f.durationMs, isLive = f.isLive, isUpcoming = f.isUpcoming, badge = f.badge ?: v.badge, subtitle = if (f.isUpcoming && f.subtitle.isNotBlank()) f.subtitle else v.subtitle)
        }
        Log.i("NeonYouTube", "channel $channelId: lengths for $told of ${feed.items.size} feed uploads from its list")
        return if (told == 0) null else feed.copy(items = items)
    }

    /** Neon Tokyo OS: when each video read from a channel's feed came out, for lists that mix channels by date. */
    internal val publishedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Neon Tokyo OS: the videos of a channel's Atom feed, newest first (its Shorts left out, or with [shorts] marked as such). */
    internal fun feedVideos(input: java.io.InputStream, now: Long = System.currentTimeMillis(), shorts: Boolean = false): List<YtVideo> {
        val p = android.util.Xml.newPullParser()
        p.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, "UTF-8")
        val out = mutableListOf<YtVideo>()
        var inEntry = false; var inAuthor = false
        var id = ""; var title = ""; var author = ""; var channel: String? = null; var link = ""; var published = ""; var thumb: String? = null; var views = -1L
        var text = StringBuilder()
        while (true) {
            when (p.next()) {
                org.xmlpull.v1.XmlPullParser.END_DOCUMENT -> break
                org.xmlpull.v1.XmlPullParser.START_TAG -> {
                    text = StringBuilder()
                    when (p.name) {
                        "entry" -> { inEntry = true; id = ""; title = ""; author = ""; channel = null; link = ""; published = ""; thumb = null; views = -1L }
                        "author" -> inAuthor = true
                        "link" -> if (inEntry && p.getAttributeValue(null, "rel") == "alternate") link = p.getAttributeValue(null, "href").orEmpty()
                        "media:thumbnail" -> if (inEntry) thumb = p.getAttributeValue(null, "url")
                        "media:statistics" -> if (inEntry) views = p.getAttributeValue(null, "views")?.toLongOrNull() ?: -1L
                    }
                }
                org.xmlpull.v1.XmlPullParser.TEXT -> text.append(p.text)
                org.xmlpull.v1.XmlPullParser.END_TAG -> {
                    val t = text.toString().trim()
                    if (inEntry) when (p.name) {
                        "yt:videoId" -> id = t
                        "yt:channelId" -> channel = t
                        "title" -> if (!inAuthor) title = t
                        "name" -> if (inAuthor) author = t
                        "published" -> published = t
                        "author" -> inAuthor = false
                        "entry" -> {
                            inEntry = false
                            val short = "/shorts/" in link
                            if (id.isNotEmpty() && (shorts || !short)) {
                                val at = runCatching { java.time.OffsetDateTime.parse(published).toInstant().toEpochMilli() }.getOrNull()
                                if (at != null) {
                                    publishedAt[id] = at
                                    // (the oldest dates let go, not all of them: cleared while Subscriptions
                                    // sorted, those channels fell to the bottom; function critic round 19)
                                    if (publishedAt.size > 2_000) publishedAt.entries.sortedBy { it.value }.take(500).forEach { e -> publishedAt.remove(e.key, e.value) }
                                }
                                val meta = listOfNotNull(author.takeIf { it.isNotBlank() }, views.takeIf { it >= 0 }?.let { feedCount(it) + " views" }, at?.let { feedAge(now - it) }).joinToString(" \u00B7 ")
                                out += YtVideo(id, title, meta, author, channel, thumb ?: "https://i.ytimg.com/vi/$id/mqdefault.jpg", 0, null, 0, false, false, short, YtVideo.Kind.Video, null, -1, null)
                            }
                        }
                    }
                    text = StringBuilder()
                }
            }
        }
        return out
    }

    private fun feedCount(n: Long): String = when {
        n >= 1_000_000_000 -> String.format(java.util.Locale.UK, "%.1fB", n / 1e9).replace(".0B", "B")
        n >= 1_000_000 -> String.format(java.util.Locale.UK, "%.1fM", n / 1e6).replace(".0M", "M")
        n >= 1_000 -> String.format(java.util.Locale.UK, "%.0fK", n / 1e3)
        else -> n.toString()
    }

    private fun feedAge(ms: Long): String {
        val h = ms / 3_600_000L
        return when {
            h < 1 -> "just now"
            h < 24 -> "${h}h ago"
            h < 24 * 7 -> "${h / 24}d ago"
            h < 24 * 30 -> "${h / (24 * 7)}w ago"
            h < 24 * 365 -> "${h / (24 * 30)}mo ago"
            else -> "${h / (24 * 365)}y ago"
        }
    }

    /** Neon Tokyo OS: what one channel has that matches [query] (its page's own search). */
    suspend fun channelSearch(channelId: String, query: String): YtRow? = group(content.getChannelSearchObserve(channelId, query))

    /**
     * Neon Tokyo OS: the ways a channel's videos can be sorted (YouTube's "Latest", "Popular",
     * "Oldest" chips), each with the key of its first page. Empty when YouTube offers none.
     */
    suspend fun channelSorts(channelId: String): List<Pair<String, MediaGroup>> = io {
        runCatching { content.getChannelSortingOptionsObserve(channelId)?.off()?.awaitFirstOrNull() }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; Log.w(TAG, "No channel sorts", it) }.getOrNull()
            .orEmpty().mapNotNull { g -> g?.title?.takeIf { it.isNotBlank() }?.let { it to g } }
    }

    /** Neon Tokyo OS: a channel's videos in one of its [channelSorts] orders. */
    suspend fun channelSorted(sort: MediaGroup): YtRow? = group(content.continueGroupObserve(sort))

    suspend fun subscriptions(): YtRow? = standIn.let { s -> if (s != null) s.subscriptions() else group(content.subscriptionsObserve) }
    suspend fun subscribedChannels(): YtRow? {
        val asked = System.currentTimeMillis()
        return followed().also { if (it == null && failedAt < asked && _account.value != null) subscribedTo = emptySet() }
    }

    private suspend fun followed(): YtRow? = standIn.let { s -> if (s != null) s.subscribedChannels() else group(content.subscribedChannelsByNewContentObserve) }.also { r ->
        // (a channel opened here and seen to have nothing new since says so again the next time it has)
        if (com.lumera.app.os.NeonOs.active) r?.items?.forEach { if (it.raw?.hasNewContent() == false) YtChannelNews.opened.remove(it.key) }
        if (com.lumera.app.os.NeonOs.active && r != null) subscribedTo = r.items.mapNotNullTo(HashSet()) { (it.channelId ?: it.id).takeIf { id -> id.startsWith("UC") } }
    }

    /** Neon Tokyo OS: the channels the account follows, as last read (and as changed from this TV since); null: not read yet. */
    @Volatile var subscribedTo: Set<String>? = null
        private set

    suspend fun history(): YtRow? {
        val asked = System.currentTimeMillis()
        return standIn.let { s -> if (s != null) s.history() else group(content.historyObserve) }.also { if (com.lumera.app.os.NeonOs.active) YtResume.read(it, asked) }
    }
    suspend fun playlists(): YtRow? = standIn.let { s -> if (s != null) s.playlists() else group(content.playlistsObserve) }.also { r ->
        if (com.lumera.app.os.NeonOs.active && r != null) savedLists = r.items.mapNotNullTo(HashSet()) { YtLists.idOf(it) }
    }

    /** Neon Tokyo OS: every playlist in the account's library, its own and those saved there, as last read. */
    @Volatile var savedLists: Set<String> = emptySet()
        private set

    suspend fun shorts(): YtRow? = group(content.shortsObserve)

    /**
     * Neon Tokyo OS: what streams live now, from YouTube's Live page: its first rows' live videos
     * as one row (null when the page gives none).
     */
    suspend fun liveNow(): YtRow? = io {
        val rows = runCatching { kotlinx.coroutines.withTimeoutOrNull(12_000) { rows(content.liveObserve).firstOrNull() } }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; Log.w(TAG, "Live page failed", it) }.getOrNull().orEmpty()
        val live = rows.flatMap { it.items }.filter { it.isLive && it.playable }.distinctBy { it.id }.take(20)
        Log.i("NeonYouTube", "live now: ${live.size} streams from ${rows.size} rows")
        if (live.size < 3) null else YtRow("Live now", live, null, 0)
    }
    suspend fun open(item: YtVideo): YtRow? = standIn?.open(item) ?: group(content.getGroupObserve(item.raw))
    suspend fun more(row: YtRow): YtRow? = row.raw?.let { group(content.continueGroupObserve(it)) }

    suspend fun suggestions(text: String): List<String> = io {
        // Cancellable: each new letter typed drops the request for the one before
        runCatching { content.getSearchTagsObserve(text).off().awaitFirstOrNull().orEmpty().distinct() }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrDefault(emptyList())
    }

    // ── Playback ──────────────────────────────────────────────────────────────────────

    /**
     * The streams for [videoId]. Cancellable: skipping through songs quickly drops the requests
     * of the ones passed by, instead of leaving them running to the end on IO threads.
     */
    suspend fun formats(videoId: String): MediaItemFormatInfo = io {
        if (switchedAt != 0L && android.os.SystemClock.elapsedRealtime() - switchedAt > CLIENT_KEPT_MS) firstClientAgain()
        items.getFormatInfoObserve(videoId).off(0).awaitFirst()
    }
    /** How long another kind of client is kept once one was refused: two hours. */
    private const val CLIENT_KEPT_MS = 2 * 3_600_000L

    /** CI hook: a night as run 1056 had: a video's details and a channel's videos never come, the search does. */
    @Volatile var silentForTest = false

    suspend fun metadata(video: YtVideo): MediaItemMetadata? = io {
        if (silentForTest) { kotlinx.coroutines.delay(20_000); return@io null }
        runCatching {
            if (video.playlistId != null) {
                items.getMetadataObserve(video.id, video.playlistId, video.playlistIndex, video.raw?.params).off(METADATA_S).awaitFirstOrNull()
            } else {
                items.getMetadataObserve(video.id).off(METADATA_S).awaitFirstOrNull()
            }
        }.onFailure { Log.w(TAG, "No metadata for ${video.id}", it) }.getOrNull()
    }

    suspend fun sponsorSegments(videoId: String, categories: Set<String>): List<YtSegment> = io {
        if (categories.isEmpty()) return@io emptyList()
        runCatching {
            items.getSponsorSegmentsObserve(videoId, categories).off(20).awaitFirstOrNull().orEmpty()
                .map { YtSegment(it.startMs, it.endMs, it.category.orEmpty()) }
                .filter { it.endMs > it.startMs }
        }.onFailure { Log.w(TAG, "SponsorBlock unreachable for $videoId", it) }.getOrDefault(emptyList())
    }

    /** Tells YouTube how far into [videoId] the account got, so history and resume match the YouTube app. */
    suspend fun saveProgress(videoId: String, positionSec: Float) = io {
        runCatching { if (standIn == null) items.updateHistoryPositionObserve(videoId, positionSec).act().blockingSubscribe() }
            .onFailure { Log.w(TAG, "History not saved", it) }
            .also { if (com.lumera.app.os.NeonOs.active) YtResume.sent(videoId, it.isSuccess) }
    }

    /**
     * What a like or dislike is sent for. Neon Tokyo OS: a song from YouTube Music's own pages, an
     * album or the party has no engine item of its own (raw is null, and the engine read its id
     * off null and failed without a word); a bare one carrying the id does.
     */
    private fun actionItem(video: YtVideo): MediaItem? = video.raw
        ?: if (com.lumera.app.os.NeonOs.active && video.id.isNotEmpty()) com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem().apply { videoId = video.id } else null

    /**
     * Neon Tokyo OS: what was just changed on the account from this TV, once YouTube took it: the
     * rows and pages that show it follow at once (what was saved or followed stood out of its row
     * for up to twenty minutes; critic of the signed-in evening).
     */
    internal val changes = kotlinx.coroutines.flow.MutableSharedFlow<YtChange>(extraBufferCapacity = 32)

    // (one a newer press has gone past isn't shown again over it: [YtAtOnce])
    private fun Boolean.told(c: () -> YtChange): Boolean { if (this && com.lumera.app.os.NeonOs.active) c().let { if (!YtAtOnce.overtaken(it)) changes.tryEmit(it); Log.i("NeonYouTube", "account: ${it.said()}") }; return this }

    private fun YtChange.said(): String = when (this) {
        is YtChange.Liked -> "${video.id} ${if (on) "liked" else "no longer liked"}"
        is YtChange.Listed -> "$list ${if (on) "on" else "off"} $videoId"
        is YtChange.Subscribed -> "$channelId ${if (on) "followed" else "no longer followed"}"
        is YtChange.Dropped -> "$list gone"
        YtChange.Lists -> "its playlists changed"
        is YtChange.Renamed -> "$list has another name"
        is YtChange.Undone -> "taken back: ${of.said()}"
    }

    /** True when YouTube took it (signed out, or no answer: false). */
    suspend fun like(video: YtVideo, on: Boolean): Boolean = io {
        (standIn?.like(video, on) ?: runCatching { (if (on) items.setLikeObserve(actionItem(video)) else items.removeLikeObserve(actionItem(video))).act().blockingSubscribe() }
            .onFailure { Log.w(TAG, "Like ${video.id} not taken", it) }.isSuccess).told { YtChange.Liked(video, on) }
    }

    /** True when YouTube took it. */
    suspend fun subscribe(channelId: String, on: Boolean): Boolean = io {
        (standIn?.subscribe(channelId, on) ?: runCatching { (if (on) items.subscribeObserve(channelId) else items.unsubscribeObserve(channelId)).act().blockingSubscribe() }
            .onFailure { Log.w(TAG, "Subscribe $channelId not taken", it) }.isSuccess)
            .also { if (it) subscribedTo = subscribedTo?.let { s -> if (on) s + channelId else s - channelId } }.told { YtChange.Subscribed(channelId, on) }
    }

    /** Neon Tokyo OS: a thumbs down (or taken back); a like and a dislike never stand together. True when YouTube took it. */
    suspend fun dislike(video: YtVideo, on: Boolean): Boolean = io {
        runCatching { (if (on) items.setDislikeObserve(actionItem(video)) else items.removeDislikeObserve(actionItem(video))).act().blockingSubscribe() }
            .onFailure { Log.w(TAG, "Dislike ${video.id} not taken", it) }.isSuccess.told { YtChange.Liked(video, false) }
    }

    /** Neon Tokyo OS: the dislikes YouTube no longer shows, counted by Return YouTube Dislike (null: unknown). */
    suspend fun dislikes(videoId: String): String? = io {
        runCatching { items.getDislikeDataObserve(videoId).off(20).awaitFirstOrNull()?.dislikeCount?.takeIf { it.isNotBlank() } }
            .onFailure { Log.w(TAG, "No dislike count for $videoId", it) }.getOrNull()
    }

    /** The account's playlists, each marked if [videoId] is in it (Watch later first, as YouTube lists them). */
    /** Neon Tokyo OS: as [playlistsFor], null when YouTube didn't answer (not "none on this account"). */
    suspend fun playlistsOrNull(videoId: String): List<YtPlaylistSlot>? = io {
        standIn?.let { s -> return@io s.slots(videoId).also { keepOwn(it) } }
        runCatching { items.getPlaylistsInfoObserve(videoId).off().awaitFirstOrNull().orEmpty() }
            .onFailure { Log.w(TAG, "No playlists for $videoId", it) }.getOrNull()
            ?.mapNotNull { p -> p.playlistId?.let { YtPlaylistSlot(it, p.title.orEmpty(), p.isSelected) } }
            ?.also { keepOwn(it) }
    }

    suspend fun playlistsFor(videoId: String): List<YtPlaylistSlot> = io {
        standIn?.let { s -> return@io s.slots(videoId).also { keepOwn(it) } }
        runCatching { items.getPlaylistsInfoObserve(videoId).off().awaitFirstOrNull().orEmpty() }
            .onFailure { Log.w(TAG, "No playlists for $videoId", it) }.getOrDefault(emptyList())
            .mapNotNull { p -> p.playlistId?.let { YtPlaylistSlot(it, p.title.orEmpty(), p.isSelected) } }
            .also { keepOwn(it) }
    }

    /** Puts [videoId] in the playlist [playlistId] ("WL": Watch later), or takes it out. True when YouTube took it. */
    suspend fun keepIn(playlistId: String, videoId: String, on: Boolean): Boolean = io {
        (standIn?.keepIn(playlistId, videoId, on) ?: runCatching {
            (if (on) items.addToPlaylistObserve(playlistId, videoId) else items.removeFromPlaylistObserve(playlistId, videoId)).act().blockingSubscribe()
        }.onFailure { Log.w(TAG, "Playlist $playlistId not changed", it) }.isSuccess).told { YtChange.Listed(playlistId, videoId, on) }
    }

    /**
     * Neon Tokyo OS: a new private playlist named [name] with [videoId] in it, as YouTube's own
     * "New playlist" in Save (function critic round 14). True when YouTube made it.
     */
    suspend fun newPlaylist(name: String, videoId: String): Boolean = io {
        (standIn?.make(name, videoId) ?: runCatching { items.createPlaylistObserve(name, videoId).act().blockingSubscribe() }
            .onFailure { Log.w(TAG, "Playlist \"$name\" not made", it) }.isSuccess)
            .also { Log.i("NeonYouTube", "new playlist \"${name.take(40)}\" with $videoId: ${if (it) "made" else "refused"}") }
            .told { YtChange.Lists }
    }

    /**
     * Neon Tokyo OS: the account's own playlists by their ids, as YouTube last listed them for a video
     * (Watch later among them); the Library's others are lists of someone else's saved there.
     */
    @Volatile var ownLists: Map<String, String> = emptyMap()
        private set

    private fun keepOwn(lists: List<YtPlaylistSlot>) { if (com.lumera.app.os.NeonOs.active && lists.isNotEmpty()) ownLists = lists.associate { it.id to it.title } }

    /** Neon Tokyo OS: the account's own playlist [id] by another name. True when YouTube took it. */
    suspend fun renameList(id: String, name: String): Boolean = io {
        (standIn?.rename(id, name) ?: runCatching { items.renamePlaylistObserve(id, name).act().blockingSubscribe() }
            .onFailure { Log.w(TAG, "Playlist $id not renamed", it) }.isSuccess)
            .also { if (it) ownLists = ownLists + (id to name) }.told { YtChange.Renamed(id, name) }
    }

    /**
     * Neon Tokyo OS: one's [own] playlist [id] deleted, or someone else's let out of the library: only
     * ever the one of the two that was asked for (the engine's own removal goes on to delete when
     * letting go is refused). True when YouTube took it.
     */
    suspend fun dropList(id: String, own: Boolean): Boolean = io {
        (standIn?.drop(id) ?: runCatching {
            val service = items as com.liskovsoft.youtubeapi.service.YouTubeMediaItemService
            Observable.fromCallable { service.dropPlaylist(id, own); true }.act().blockingFirst()
        }
            .onFailure { Log.w(TAG, "Playlist $id not deleted", it) }.isSuccess)
            .also { if (it) { ownLists = ownLists - id; savedLists = savedLists - id } }.told { YtChange.Dropped(id) }
    }

    /** Saves a whole playlist to the account's library. */
    suspend fun savePlaylist(item: YtVideo): Boolean {
        standIn?.let { s -> return s.save(item).also { if (it) (YtLists.idOf(item) ?: item.playlistId ?: item.id).removePrefix("VL").let { l -> savedLists = savedLists + l } }.told { YtChange.Lists } }
        item.raw?.let { raw -> return io { runCatching { items.savePlaylistObserve(raw).act().blockingSubscribe() }.isSuccess.also { if (it) YtLists.idOf(item)?.let { l -> savedLists = savedLists + l } }.told { YtChange.Lists } } }
        // Neon Tokyo OS: a YouTube Music card carries no engine item (function critic round 8: Save
        // always failed on them): its list's own id is saved, an album's being the list its Play
        // button plays (OLAK5uy_…), read from the album's page
        if (!com.lumera.app.os.NeonOs.active) return false
        var id = (item.playlistId ?: item.id).removePrefix("VL")
        if (id.startsWith("MPREb_")) id = YtMusicApi.page(id)?.shuffleId?.removePrefix("VL") ?: return false
        if (id.isBlank() || id.startsWith("UC")) return false
        val ok = io { runCatching { items.savePlaylistObserve(id).act().blockingSubscribe() }.isSuccess.also { if (it) savedLists = savedLists + id }.told { YtChange.Lists } }
        Log.i("NeonYouTube", "save to library: $id ${if (ok) "saved" else "refused"}")
        return ok
    }

    /** "Not interested": YouTube shows fewer like it. False when the card carries no way to say so. */
    /** Neon Tokyo OS, signed in: [item], a card of the account's history, taken out of it. True when YouTube took it. */
    /** Neon Tokyo OS, signed in: what is watched no longer kept in the account's history ([on]), or kept again. True when YouTube took it. */
    suspend fun pauseHistory(on: Boolean): Boolean = io {
        (standIn?.pauses() ?: runCatching { Observable.fromCallable { content.enableHistory(!on); true }.act().blockingFirst() }
            .onFailure { Log.w(TAG, "History not ${if (on) "paused" else "kept again"}", it) }.isSuccess)
            .also { Log.i("NeonYouTube", "account: history ${if (on) "paused" else "kept again"}: ${if (it) "taken" else "refused"}") }
    }

    /** Neon Tokyo OS, signed in: the account's whole history let go, on every device. True when YouTube took it. */
    suspend fun clearHistory(): Boolean = io {
        (standIn?.clearHistory() ?: runCatching { Observable.fromCallable { content.clearHistory(); true }.act().blockingFirst() }
            .onFailure { Log.w(TAG, "History not cleared", it) }.isSuccess)
            .also { if (it) YtResume.turned(); Log.i("NeonYouTube", "account: history cleared: ${if (it) "taken" else "refused"}") }.told { YtChange.Dropped(YtLists.HISTORY) }
    }

    /** Neon Tokyo OS, signed in: what was searched for with the account, let go. True when YouTube took it. */
    suspend fun clearSearches(): Boolean = io {
        standIn?.pauses() ?: runCatching { Observable.fromCallable { content.clearSearchHistory(); true }.act().blockingFirst() }
            .onFailure { Log.w(TAG, "Searches not cleared", it) }.isSuccess
    }

    suspend fun forgetWatched(item: YtVideo): Boolean = (standIn?.forget(item.id) ?: notInterested(item)).told { YtChange.Listed(YtLists.HISTORY, item.id, false) }

    suspend fun notInterested(item: YtVideo): Boolean = io {
        val token = item.raw?.feedbackToken ?: return@io false
        runCatching { items.markAsNotInterestedObserve(token).act().blockingSubscribe() }.isSuccess
    }

    /**
     * Neon Tokyo OS: "Don't recommend channel" said to YouTube as well, signed in, with the card's
     * second feedback token (the one its own menu has for the channel). False when the card has none
     * or YouTube refused (function critic round 40: the channel was turned down on this TV alone).
     */
    suspend fun notChannel(item: YtVideo): Boolean = io {
        if (account.value == null) return@io false
        val token = item.raw?.feedbackToken2?.takeIf { it.isNotBlank() && it != item.raw?.feedbackToken } ?: return@io false
        runCatching { items.markAsNotInterestedObserve(token).act().blockingSubscribe() }.isSuccess
    }

    /** A page of a video's comments ([key] from its metadata, then each page's next key). */
    suspend fun comments(key: String): YtCommentPage? = io {
        runCatching { manager.commentsService.getCommentsObserve(key).off().awaitFirstOrNull() }
            .onFailure { Log.w(TAG, "No comments", it) }.getOrNull()
            ?.let { g ->
                YtCommentPage(
                    g.comments.orEmpty().filter { !it.isEmpty }.map { c ->
                        YtComment(c.authorName.orEmpty(), c.authorPhoto, c.message.orEmpty(), c.publishedDate.orEmpty(), c.likeCount.orEmpty(), c.replyCount.orEmpty(), c.nestedCommentsKey?.takeIf { it.isNotBlank() })
                    },
                    g.nextCommentsKey
                )
            }
    }

    /**
     * Neon Tokyo OS: a live video's chat as it comes ([key] from its metadata). Ends with the
     * stream; quiet on any failure (a stream without chat, a dropped connection).
     */
    fun liveChat(key: String): Flow<YtChatLine> = manager.liveChatService.openLiveChatObserve(key).asFlow()
        .map {
            chatLine(it).also { l ->
                if (l.poll != null) Log.i(TAG, "live chat: a poll with ${l.poll.choices.size} choices${if (l.poll.choices.any { c -> c.second != null }) ", its shares" else ""}")
                if (l.sticker != null) Log.i(TAG, "live chat: a Super Sticker")
            }
        }
        .catch { Log.w(TAG, "Live chat ended: ${it.message}") }
        .flowOn(Dispatchers.IO)

    /**
     * Neon Tokyo OS: one part of a finished stream's chat replay from [offsetMs] in the video on:
     * its messages with their place in the video, and the next part's key (null at the end).
     * Null when YouTube gave nothing (function critic round 21: a replay's chat waited for ever).
     */
    suspend fun chatReplay(key: String, offsetMs: Long): Pair<List<Pair<Long, YtChatLine>>, String?>? = withContext(Dispatchers.IO) {
        val part = runCatching { manager.liveChatService.getChatReplay(key, offsetMs) }.onFailure { Log.w(TAG, "chat replay: ${it.message}") }.getOrNull()
            ?: return@withContext null
        val lines = part.items.orEmpty().map { c -> c.offsetMs to chatLine(c) }
        Log.i(TAG, "chat replay: ${lines.size} messages from ${offsetMs / 1000} s${if (part.nextKey == null) ", the end" else ""}")
        lines to part.nextKey
    }

    private fun chatLine(it: com.liskovsoft.mediaserviceinterfaces.data.ChatItem): YtChatLine {
        val poll = it.pollQuestion?.let { q ->
            val shares = it.pollShares.orEmpty()
            YtChatPoll(q, it.pollChoices.orEmpty().mapIndexed { i, c -> c to shares.getOrNull(i)?.takeIf { s -> s.isNotBlank() } }, it.pollNote)
        }
        return YtChatLine(it.id.orEmpty(), it.authorName.orEmpty(), it.authorPhoto, it.message.orEmpty(), it.amount, it.color, it.role, it.note, it.isPinned, it.isUnpinned,
            sticker = it.sticker, bannerId = it.bannerId, poll = poll, pollClosed = it.isPollClosed)
    }

    // ── Helpers ───────────────────────────────────────────────────────────────────────

    /** When a list last went unanswered past ROWS_S: an empty answer then is "no answer", not "no results". */
    @Volatile var noAnswerAt = 0L
        private set

    /** Neon Tokyo OS: when a single row last failed or went unanswered: what is on screen then stays. */
    @Volatile var failedAt = 0L
        private set

    /** A search the box makes for itself: without the owner's account and history. Null: no answer. */
    suspend fun searchQuietly(query: String): List<YtRow>? = kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
        com.liskovsoft.youtubeapi.search.v2.QuietSearch.search(query)
    }?.mapNotNull { YtRow.from(it) }

    private fun rows(source: Observable<List<MediaGroup>>, seconds: Long = ROWS_S): Flow<List<YtRow>> = source.off(seconds).asFlow()
        // (a source that went quiet past ROWS_S ends as if it had no more, never as a crash)
        .catch { e -> if (e is java.util.concurrent.TimeoutException) { noAnswerAt = System.currentTimeMillis(); Log.w(TAG, "rows: no answer in $seconds s") } else throw e }
        .map { groups ->
            val kept = groups.mapNotNull { YtRow.from(it) }
            if (kept.size < groups.size) Log.i("NeonYouTube", "chunk groups=${groups.size} kept=${kept.size} items=${groups.sumOf { it?.mediaItems?.size ?: 0 }}")
            kept
        }
        .flowOn(Dispatchers.IO)

    private suspend fun group(source: Observable<MediaGroup>): YtRow? = io {
        runCatching { source.off(ROWS_S).awaitFirstOrNull() }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
            if (it is java.util.concurrent.TimeoutException) noAnswerAt = System.currentTimeMillis()
            failedAt = System.currentTimeMillis()
            Log.w(TAG, "Group failed", it)
        }.getOrNull()?.let { YtRow.from(it) }
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    /**
     * The engine's requests do their network work as they are subscribed to: subscribed on the
     * coroutine's own thread, a cancel or a withTimeout round them waited for the blocking call to
     * end (function critic round 9: a 15 s guard round a channel or a live search never let go).
     * Subscribed on Rx's IO threads instead, the coroutine lets go at once, and past [seconds] with
     * no answer the request fails (null for the callers that take one).
     */
    private fun <T : Any> Observable<T>.off(seconds: Long = 30): Observable<T> =
        subscribeOn(io.reactivex.schedulers.Schedulers.io()).let { if (seconds > 0) it.timeout(seconds, java.util.concurrent.TimeUnit.SECONDS) else it }

    /** Neon Tokyo OS: an action (a like, a save, a subscribe) gives up past [ACTION_S] with no answer. */
    private fun <T : Any> Observable<T>.act(): Observable<T> = if (com.lumera.app.os.NeonOs.active) off(ACTION_S) else this

    private const val METADATA_S = 25L
    private const val ROWS_S = 35L
    private const val SEARCH_S = 20L
    /** How long a list is waited for before it counts as unanswered. */
    const val ROWS_MS = ROWS_S * 1000L
    /** A like, a save, a subscribe: past this with no answer it failed (function critic round 10). */
    private const val ACTION_S = 15L
}

/** Neon Tokyo OS: a change made on the account from this TV ([YtEngine.changes]). */
internal sealed interface YtChange {
    data class Liked(val video: YtVideo, val on: Boolean) : YtChange
    /** [videoId] put in the playlist [list] ("WL": Watch later), or taken out of it. */
    data class Listed(val list: String, val videoId: String, val on: Boolean) : YtChange
    data class Subscribed(val channelId: String, val on: Boolean) : YtChange
    /** A playlist made or saved. */
    data object Lists : YtChange
    /** The playlist [list] is called [name] from now on. */
    data class Renamed(val list: String, val name: String) : YtChange
    /** The playlist [list] deleted, or let out of the library. */
    data class Dropped(val list: String) : YtChange
    /** YouTube said no to [of], which showed as made already ([YtAtOnce]): everything as it was. */
    data class Undone(val of: YtChange) : YtChange
}

sealed interface SignInStep {
    data class Code(val code: String) : SignInStep
}

data class YtAccount(val name: String, val email: String, val avatar: String?, val selected: Boolean = true) {
    /** This account among the others: one Google account's channels share an email. */
    val key: String get() = name + "\u001F" + email
    /** What a change of account is told by. */
    val ident: String get() = if (com.lumera.app.os.NeonOs.active) key else email
}

data class YtSegment(val startMs: Long, val endMs: Long, val category: String)

/** One of the account's playlists, and whether the video asked about is in it. */
data class YtPlaylistSlot(val id: String, val title: String, val has: Boolean)

/** A page of comments and the key of the next one (null: the last). */
data class YtCommentPage(val comments: List<YtComment>, val next: String?)
data class YtComment(
    val author: String, val photo: String?, val text: String, val published: String, val likes: String, val replies: String,
    /** Neon Tokyo OS: the key of its replies' first page (null: none to open) */
    val repliesKey: String? = null
)

/** A row of cards, as YouTube groups them ("Recommended", "Mixes", a channel's uploads...). */
data class YtRow(
    val title: String, val items: List<YtVideo>, val raw: MediaGroup?, val type: Int,
    /** Neon Tokyo OS: the row's place on the page, kept as a fresh answer takes over from the last one ([HomeRows.freshen]) */
    val seat: String? = null,
    /** Neon Tokyo OS, signed in: the account's playlist whose videos these are ([YtLists]); null: none, or not known */
    val list: String? = null,
    /** Neon Tokyo OS, a [WHOLE] row: the record's or the artist's page whose songs these are */
    val page: String? = null
) {
    val canGrow: Boolean get() = raw?.nextPageKey != null

    /** This row with the next page YouTube sent added on; with none, a row that grows no more. */
    fun grownBy(more: YtRow?): YtRow =
        if (more == null) copy(raw = null) else copy(items = (items + more.items).distinctBy { it.key }, raw = more.raw)

    companion object {
        /** Neon Tokyo OS, a [type]: a record's or an artist's songs in their order: one picked plays on through the rest of them. */
        const val WHOLE = -77

        fun from(group: MediaGroup?): YtRow? {
            group ?: return null
            val list = group.mediaItems.orEmpty().mapNotNull { YtVideo.from(it) }
            if (list.isEmpty()) return null
            return YtRow(group.title.orEmpty(), list, group, group.type)
        }
    }
}

/** Neon Tokyo OS: one message in a live video's chat. */
data class YtChatLine(
    val id: String, val author: String, val photo: String?, val text: String,
    /** Neon Tokyo OS: a Super Chat's amount and colour (ARGB, 0 none). */
    val amount: String? = null, val color: Long = 0L,
    /** Neon Tokyo OS: "owner", "moderator", "verified" or "member". */
    val role: String? = null,
    /** Neon Tokyo OS: a membership message's own line ("New member"). */
    val note: String? = null,
    /** Neon Tokyo OS: the message pinned over the chat. */
    val pinned: Boolean = false,
    /** Neon Tokyo OS: the pinned message taken down (no message of its own). */
    val unpinned: Boolean = false,
    /** Neon Tokyo OS: a Super Sticker's picture. */
    val sticker: String? = null,
    /** Neon Tokyo OS: the banner pinned or taken down, by its id. */
    val bannerId: String? = null,
    /** Neon Tokyo OS: a poll the channel asks, as it stands now. */
    val poll: YtChatPoll? = null,
    /** Neon Tokyo OS: the poll's panel closed. */
    val pollClosed: Boolean = false
)

/** Neon Tokyo OS: a live chat's poll: its question, its choices with their shares ("45%", null unknown). */
data class YtChatPoll(val question: String, val choices: List<Pair<String, String?>>, val note: String? = null)

/** One card: a video, a song, a channel or a playlist. */
data class YtVideo(
    val id: String,
    val title: String,
    val subtitle: String,
    val channel: String,
    val channelId: String?,
    val thumb: String?,
    val durationMs: Long,
    val badge: String?,
    val watchedPercent: Int,
    val isLive: Boolean,
    val isUpcoming: Boolean,
    val isShorts: Boolean,
    val kind: Kind,
    val playlistId: String?,
    val playlistIndex: Int,
    val raw: MediaItem?
) {
    enum class Kind { Video, Music, Channel, Playlist }

    // (Neon Tokyo OS: a card with no id of its own, a page YouTube names by a key alone, is told by its
    // title: a row of them shared one key, and all but one were dropped)
    val key: String get() = if (id.isEmpty() && com.lumera.app.os.NeonOs.active) "$kind:~$title:${playlistId.orEmpty()}:$playlistIndex" else "$kind:$id:${playlistId.orEmpty()}:$playlistIndex"
    val playable: Boolean get() = (kind == Kind.Video || kind == Kind.Music) && id.isNotEmpty()

    /** A sharper picture than the card's for the big backdrop. */
    val wideThumb: String? get() = if (playable) "https://i.ytimg.com/vi/$id/hq720.jpg" else thumb

    companion object {
        fun from(item: MediaItem): YtVideo? {
            val kind = when (item.type) {
                MediaItem.TYPE_CHANNEL -> Kind.Channel
                MediaItem.TYPE_PLAYLIST -> Kind.Playlist
                MediaItem.TYPE_MUSIC -> Kind.Music
                // (Neon Tokyo OS: a followed channel's card, which the engine types as a list of videos)
                // (with its own id or without: the few YouTube names by a key alone find it as they open)
                else -> if (com.lumera.app.os.NeonOs.active && item.videoId == null && item.playlistId == null &&
                    (item.channelId?.startsWith("UC") == true || (item.type == MediaGroup.TYPE_CHANNEL_UPLOADS && item.channelId == null))) Kind.Channel else Kind.Video
            }
            val id = item.videoId ?: item.channelId?.takeIf { kind == Kind.Channel } ?: item.playlistId?.takeIf { kind == Kind.Playlist } ?: ""
            // Neon Tokyo OS: a title reads as a title, without a tail of #tags (they stay in YouTube)
            val title = item.title?.trim().orEmpty().let { raw ->
                if (!com.lumera.app.os.NeonOs.active) raw
                // A title that is only tags says less than who made it
                else osTitle(raw).takeUnless { it.startsWith("#") && it.getOrNull(1)?.isDigit() != true } ?: item.author?.trim()?.takeIf { it.isNotEmpty() } ?: raw
            }
            if (id.isEmpty() && item.reloadPageKey == null && item.channelId == null) return null
            if (title.isEmpty()) return null
            val author = item.author?.let { if (com.lumera.app.os.NeonOs.active) it.unmarked() else it }?.trim().orEmpty()
            val name = if (com.lumera.app.os.NeonOs.active) bylineName(author) else author
            val second = item.secondTitle?.toString()?.let { if (com.lumera.app.os.NeonOs.active) it.unmarked() else it }?.trim().orEmpty()
            return YtVideo(
                id = id,
                title = title,
                // (the byline's facts kept under the card when the channel field held them alone)
                subtitle = if (name != author) HomeRows.cardLine(author.removePrefix(name).trim(' ', '\u2022', '\u00B7', '|'), second) else second,
                channel = name,
                channelId = item.channelId,
                // (Neon Tokyo OS: a video YouTube sends without a picture, many in a video's Up next,
                // gets its own still from its id: run 352's Up next cards were blank)
                thumb = item.cardImageUrl?.takeIf { it.isNotBlank() }
                    ?: if (com.lumera.app.os.NeonOs.active && (kind == Kind.Video || kind == Kind.Music) && !item.videoId.isNullOrBlank()) "https://i.ytimg.com/vi/${item.videoId}/mqdefault.jpg" else item.cardImageUrl,
                durationMs = item.durationMs,
                badge = item.badgeText?.takeIf { it.isNotBlank() },
                watchedPercent = item.percentWatched.coerceIn(0, 100),
                isLive = item.isLive,
                isUpcoming = item.isUpcoming,
                isShorts = item.isShorts,
                kind = kind,
                playlistId = item.playlistId,
                playlistIndex = item.playlistIndex,
                raw = item
            )
        }

        /** A bare video, from its id (a link, a hand-off from another device). */
        fun bare(videoId: String, title: String = "") = YtVideo(
            videoId, title, "", "", null, "https://i.ytimg.com/vi/$videoId/mqdefault.jpg", 0, null, 0,
            false, false, false, Kind.Video, null, -1, null
        )
    }
}

// (a number alone is no tag: "Harbour Days #2" is its second part, and lost its number here)
private val tagWord = Regex("(?<=\\s|^)#(?=[\\p{N}_]*\\p{L})[\\p{L}\\p{N}_]+")
private val manySpaces = Regex("\\s{2,}")
// (capitals set apart letter by letter, four to twelve of them, and the year after them: a card broke
// the line in the middle of the year; run 748, m-113. "1 2 3 4" alone is a title of its own.)
private const val AIR = "[\\s\\u00A0\\u2000-\\u200A\\u3000]"
private val spelledOut = Regex("(?<![\\p{L}\\p{N}])(?<!\\p{Lu}$AIR)(\\p{Lu}(?:$AIR\\p{Lu}){3,11})(?![\\p{L}\\p{N}])(?!$AIR\\p{Lu}(?!\\p{L}))(?:$AIR+(\\p{N}(?:$AIR\\p{N}){1,3})(?![\\p{L}\\p{N}]))?")
private val air = Regex(AIR)

/** "Appreciate today 💚 #pov #wordoftheday" -> "Appreciate today 💚"; a title of only tags keeps them. */
internal fun osTitle(raw: String): String {
    val whole = raw.replace(spelledOut) { m -> listOf(m.groupValues[1], m.groupValues[2]).filter { it.isNotEmpty() }.joinToString(" ") { it.replace(air, "") } }
    val cut = whole.replace(tagWord, "").replace(manySpaces, " ").replace(" , ", ", ").trim().trimEnd('|', '/', '-', '·', ' ')
    return if (cut.length >= 3) cut else whole
}
