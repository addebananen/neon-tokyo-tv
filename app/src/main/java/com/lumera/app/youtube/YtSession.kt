package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: the music as it was: the song and its place, what was queued and who by, the radio
 * and the modes, kept on the box, so a video in between, YouTube closed or the box switched off
 * never costs an evening's queue (gap critic, 25 Dec: a queue of forty songs was gone with one
 * video). Offered as the music's first card ([lead]) and beside the search ([offer]) while no music plays.
 */
internal object YtSession {
    /** The id the "Continue" card carries. */
    const val CARD = "neon-go-on"
    private const val FILE = "yt_session.json"
    private const val PREFS = "yt_session"
    private const val KEEP_MS = 14L * 24 * 3_600_000
    /** So long the header offers the way back on every tab: after it, the music tab's card alone does. */
    private const val FRESH_MS = 6L * 3_600_000
    private const val SONGS = 100

    /** The music at one moment; [placeMs]: how far into [song]; [party]: the room's code while one ran. */
    class Kept(
        val song: YtVideo, val upNext: List<YtVideo>, val queued: Int, val hand: Set<String>, val addedBy: Map<String, String>,
        val radio: List<YtVideo>, val radioFor: String?, val heard: List<String>, val mix: List<String>,
        val repeat: YtRepeat, val shuffled: Boolean, val order: List<String>?, val party: String?, val at: Long, val placeMs: Long = 0L,
        /** what deals the songs after those chosen ([YtPlayback.dealer]) */
        val dealt: String? = null
    )

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    @Volatile private var app: Context? = null
    @Volatile private var kept: Kept? = null
    @Volatile private var playing = false
    /** What is kept is where someone was last awake, not where the music stopped for the night ([sleptFrom]). */
    @Volatile private var asleep = false
    /** Since when the music has played on from where the night left it, the place held all the same (0: it hasn't). */
    private var onSince = 0L
    private const val LET_GO_MS = 3L * 60_000

    /** The card back to the music, while none plays and there is some to go back to (null: nothing to offer). */
    val offer = MutableStateFlow<YtVideo?>(null)

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
        fromDisk()
    }

    /** Another's music from now on ([YtGuest]). */
    fun turned() {
        kept = null
        asleep = false
        tell()
        fromDisk()
    }

    /** What a guest listened to, let go ([pre]: how a guest's names begin). */
    fun wipe(context: Context, pre: String) { val f = File(context.filesDir, pre + FILE); io.launch { runCatching { f.delete() } } }

    private fun fromDisk() {
        val ctx = app ?: return
        val name = YtGuest.key(FILE)
        io.launch {
            val was = runCatching { File(ctx.filesDir, name).takeIf { it.isFile }?.let { read(JSONObject(it.readText())) } }
                .onFailure { Log.w("NeonYouTube", "session unreadable", it) }.getOrNull() ?: return@launch
            if (name != YtGuest.key(FILE)) return@launch
            val p = YtGuest.prefs(ctx, PREFS)
            val place = if (p.getString("id", null) == was.song.id) p.getLong("ms", 0L) else 0L
            // (music begun meanwhile is the newer one)
            if (kept == null) { kept = was.at(place); asleep = p.getBoolean("slept", false) }
            Log.i("NeonYouTube", "session from disk: ${was.song.id} at ${place / 1000} s, ${was.upNext.size} after it")
            tell()
        }
    }

    private fun Kept.at(ms: Long) = Kept(song, upNext, queued, hand, addedBy, radio, radioFor, heard, mix, repeat, shuffled, order, party, at, ms, dealt)

    /**
     * The night was slept through: [k], the music where a key was last pressed ([ms] into its song), is
     * what is gone back to, not the song the timer stopped at with the queue played to no one (critic
     * of an evening with music, 26 Dec). Offered though that song still stands paused.
     */
    fun sleptFrom(k: Kept, ms: Long) {
        keep(k.at(ms.coerceAtLeast(1L)))
        asleep = true
        onSince = 0L
        app?.let { YtGuest.prefs(it, PREFS) }?.edit()?.putString("id", k.song.id)?.putLong("ms", ms)?.putBoolean("slept", true)?.apply()
        Log.i("NeonYouTube", "session: held at ${k.song.id}, ${ms / 1000} s, where a key was last pressed")
        tell()
    }

    /** Whether the way back leads to where one fell asleep. */
    fun slept(): Boolean = asleep && now() != null

    /**
     * Whether where one fell asleep is held still: Play pressed half awake, on Home or a phone, goes on
     * from where the night ended, and the way back stands three minutes more (critic of an evening
     * with music, round 2: that one press let it go).
     */
    fun holds(): Boolean = asleep && (onSince == 0L || android.os.SystemClock.elapsedRealtime() - onSince < LET_GO_MS)

    /** It was gone back to, or let go in so many words. */
    fun takenUp() = awake()

    private fun awake() {
        onSince = 0L
        if (!asleep) return
        asleep = false
        app?.let { YtGuest.prefs(it, PREFS) }?.edit()?.remove("slept")?.apply()
    }

    /** The music as it is now, kept. */
    fun keep(k: Kept) {
        awake()
        val same = kept?.takeIf { it.song.id == k.song.id }?.placeMs ?: 0L
        kept = k.at(if (k.placeMs > 0L) k.placeMs else same)
        val ctx = app ?: return
        val name = YtGuest.key(FILE)
        io.launch {
            runCatching {
                val f = File(ctx.filesDir, name)
                val part = File(f.path + ".part")
                part.writeText(json(k).toString())
                if (!part.renameTo(f)) { f.delete(); part.renameTo(f) }
            }.onFailure { Log.w("NeonYouTube", "session not kept", it) }
        }
        tell()
    }

    /** How far into the song [id] the music is, written as it plays. */
    fun place(id: String, ms: Long) {
        // (paused for the night it says nothing; played on after all, the place held is let go)
        // (and what plays now is kept at once: only a new song did, and a stop within this one led
        // back to last night; code critic round 58)
        if (asleep) {
            if (!YtPlayback.isPlaying()) return
            if (onSince == 0L) onSince = android.os.SystemClock.elapsedRealtime()
            if (holds()) return
            awake()
            if (!YtPlayback.keepSession()) tell()
        }
        val k = kept?.takeIf { it.song.id == id } ?: return
        kept = k.at(ms)
        app?.let { YtGuest.prefs(it, PREFS) }?.edit()?.putString("id", id)?.putLong("ms", ms)?.apply()
    }

    /** Music plays now ([on]), or no longer does: what is offered follows. */
    fun playing(on: Boolean) { if (playing != on) { playing = on; tell() } }

    fun now(): Kept? = kept?.takeIf { System.currentTimeMillis() - it.at < KEEP_MS }

    /** The music let go: started fresh from now on. */
    fun forget() {
        kept = null
        asleep = false
        val ctx = app
        val name = YtGuest.key(FILE)
        if (ctx != null) {
            YtGuest.prefs(ctx, PREFS).edit().clear().apply()
            io.launch { runCatching { File(ctx.filesDir, name).delete() } }
        }
        tell()
    }

    private fun tell() { offer.value = if (playing && !asleep) null else now()?.let { card(it) } }

    /** Whether the music was on so lately that the way back stands on every tab. */
    fun fresh(): Boolean = now()?.let { System.currentTimeMillis() - it.at < FRESH_MS } == true

    private fun card(k: Kept): YtVideo {
        val n = k.upNext.size
        val name = com.lumera.app.youtube.ui.playerTitle(k.song.title)
        return YtVideo(
            id = CARD, title = "Continue: $name",
            // (whose song it is and what is left of it, then what comes after: "The radio goes on
            // after it" said neither; critic of an evening with music, round 3)
            subtitle = listOfNotNull(
                k.song.channel.ifBlank { null },
                (k.song.durationMs - k.placeMs).takeIf { k.song.durationMs > 0 && k.placeMs > 0 && it > 1_000L }?.let { "${com.lumera.app.youtube.ui.formatDuration(it)} left" },
                if (k.queued > 0) "${k.queued} in ${if (roomOpen(k)) "the party\u2019s" else "your"} queue" else if (n > 0) "then the radio" else null
            ).joinToString(" \u00B7 "),
            channel = "", channelId = null, thumb = CoverArt.known(k.song) ?: k.song.thumb, durationMs = 0L, badge = null,
            watchedPercent = if (k.song.durationMs > 0) (k.placeMs * 100 / k.song.durationMs).toInt().coerceIn(0, 100) else 0,
            isLive = false, isUpcoming = false, isShorts = false, kind = YtVideo.Kind.Playlist, playlistId = null, playlistIndex = 0, raw = null
        )
    }

    /** Whether the party it was heard at still stands: over, its songs are only a queue (function critic round 44). */
    private fun roomOpen(k: Kept): Boolean = k.party != null && (YtParty.info.value?.code == k.party || app?.let { YtParty.stillOpen(it, k.party) } == true)

    /** The music tab's first row with the way back to the music as its first card. */
    fun lead(row: YtRow?): YtRow? {
        val go = offer.value ?: return row
        val song = kept?.song?.id
        val r = row ?: YtRow(osEnListenAgain(), emptyList(), null, 0)
        return r.copy(items = listOf(go) + r.items.filter { it.id != CARD && it.id != song })
    }

    private fun osEnListenAgain() = com.lumera.app.os.osEn("Lyssna igen", "Listen again")

    // ---- On disk ----

    private fun songs(l: List<YtVideo>) = JSONArray().apply { l.take(SONGS).forEach { put(KeptPages.toJson(it)) } }
    private fun ids(l: Collection<String>) = JSONArray().apply { l.forEach { put(it) } }

    private fun json(k: Kept) = JSONObject().put("song", KeptPages.toJson(k.song)).put("next", songs(k.upNext)).put("queued", k.queued)
        .put("hand", ids(k.hand)).put("by", JSONObject().apply { k.addedBy.forEach { (id, n) -> put(id, n) } })
        .put("radio", songs(k.radio)).put("radioFor", k.radioFor.orEmpty()).put("heard", ids(k.heard)).put("mix", ids(k.mix))
        .put("repeat", k.repeat.name).put("shuffled", k.shuffled).apply { k.order?.let { put("order", ids(it)) } }
        .put("party", k.party.orEmpty()).put("at", k.at).put("dealt", k.dealt.orEmpty())

    private fun read(o: JSONObject): Kept? {
        fun songs(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { KeptPages.fromJson(a.getJSONObject(it)) } }.orEmpty()
        fun ids(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } }
        val next = songs("next")
        val by = o.optJSONObject("by")
        return Kept(
            KeptPages.fromJson(o.getJSONObject("song")) ?: return null, next, o.optInt("queued").coerceIn(0, next.size), ids("hand").orEmpty().toSet(),
            by?.keys()?.asSequence()?.associateWith { by.getString(it) }.orEmpty(),
            songs("radio"), o.optString("radioFor").ifEmpty { null }, ids("heard").orEmpty(), ids("mix").orEmpty(),
            runCatching { YtRepeat.valueOf(o.optString("repeat")) }.getOrDefault(YtRepeat.Off), o.optBoolean("shuffled"), ids("order"),
            o.optString("party").ifEmpty { null }, o.optLong("at"), dealt = o.optString("dealt").ifEmpty { null }
        )
    }
}
