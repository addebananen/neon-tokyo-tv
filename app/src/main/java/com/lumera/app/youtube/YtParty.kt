package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.eclipse.paho.client.mqttv3.IMqttActionListener
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.IMqttToken
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONArray
import org.json.JSONObject
import com.lumera.app.os.NeonOs
import com.lumera.app.os.osEn
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Party mode over the internet. The TV shows a short room code; friends open Neon Tokyo's party
 * page on their phones (any network, 4G too), type the code once, and can search, add songs, paste
 * Spotify or YouTube links and dig through the host's liked songs and playlists. Many at once.
 *
 * Phones and TV meet on two free public MQTT brokers at the same time, so one going down does not
 * end the party; both sides reconnect on their own and the room stays the same for 12 hours.
 * Everything sent is encrypted with a key made from the room code (AES-GCM), and the topic name is
 * a hash of it, so the brokers only ever see noise.
 *
 * Neon Tokyo OS: the room's key is made from the code AND a secret that only the QR carries
 * (#CODE.SECRET), so nobody can find the room by trying codes. A phone that types the code knocks
 * in a lobby (its key stretched from the code with PBKDF2, slow to guess) and the TV hands it the
 * secret, unless the host has made it "QR only".
 */
object YtParty {
    private const val TAG = "YtParty"
    private const val PAGE = "https://addebananen.github.io/neon-tokyo-tv/party/"
    private val BROKERS = listOf("ssl://broker.emqx.io:8883", "ssl://broker.hivemq.com:8883")
    private const val ROOM_HOURS = 12L
    /** A party with nobody around and nothing playing for this long closes by itself. */
    private const val IDLE_END_MS = 3 * 60 * 60_000L
    /** Neon Tokyo OS: and one whose music plays on with no phone and no key for this long. */
    private const val ALONE_END_MS = 6 * 60 * 60_000L
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    /** A cover a phone may send with a song: Google's own picture hosts only, nothing else is loaded. */
    private val COVER = Regex("""^https://(lh3\.googleusercontent\.com|yt3\.ggpht\.com|yt3\.googleusercontent\.com|i\.ytimg\.com)/[A-Za-z0-9_\-./=?&%]{1,400}$""")

    data class Info(
        val code: String,
        val url: String,
        val guests: List<String>,
        val online: Boolean,
        val lastEvent: String? = null,
        /** Neon Tokyo OS: the host's rules and the guests by name, for the party's own sheet. */
        val skip: SkipRule = SkipRule.Anyone,
        val paused: Boolean = false,
        val turns: Boolean = true,
        /** Neon Tokyo OS: guests may pause and play the music from their phones (off: only the TV). */
        val guestPause: Boolean = false,
        val people: List<Person> = emptyList(),
        /** Neon Tokyo OS: only phones that scan the QR get in (the typed code is turned away). */
        val scanOnly: Boolean = false,
        /** Neon Tokyo OS: the party's last few happenings, newest first, for the host's sheet. */
        val recent: List<String> = emptyList(),
        /** When [lastEvent] came (uptime ms), so other notices wait their turn behind it. */
        val lastEventAt: Long = 0L,
        /** Neon Tokyo OS: the last round: each guest one song more, then the queue plays out and the party is over. */
        val last: Boolean = false,
        /** Neon Tokyo OS: with [last]: no more songs at all, what waits plays out and the party is over. */
        val closing: Boolean = false,
        /** Neon Tokyo OS: when the last round is called by itself (the wall clock), 0 when it isn't planned. */
        val lastAt: Long = 0L,
        /** Neon Tokyo OS: guests see the host's liked songs, playlists and what the TV played lately. */
        val library: Boolean = true
    ) {
        /** KX742M as KX7-42M, easier to read out loud. */
        val pretty: String get() = code.take(3) + "-" + code.drop(3)
        val shortUrl: String get() = PAGE.removePrefix("https://").trimEnd('/')
    }

    private val _info = MutableStateFlow<Info?>(null)
    val info: StateFlow<Info?> = _info.asStateFlow()

    /** Neon Tokyo OS: who may skip a song from a phone: any guest at once, or only the TV. (No votes: Adrian 2026-12-22.) */
    enum class SkipRule { Anyone, TvOnly }

    /**
     * A guest, with the songs of theirs still to come. [away]: their phone was last heard of more
     * than five minutes ago (in a pocket, most often: they are still at the party). [host]: their
     * phone runs the party beside the TV.
     */
    data class Person(val id: String, val name: String, val songs: Int, val away: Boolean = false, val host: Boolean = false)

    private val removed = HashSet<String>()
    /** Neon Tokyo OS: the phones the host let run the party (their ids). */
    private val hosts = HashSet<String>()
    /** Neon Tokyo OS: who has put their one song in since the last round began. */
    private val lastGiven = HashSet<String>()
    /** ... and who has said they want no more. */
    private val passed = HashSet<String>()
    /** The host's sleep timer stopped the music, and nobody has started it since. */
    private var timerStopped = false

    /** Neon Tokyo OS: the sleep timer ran out at a party: the phones are told whose doing the silence is. */
    fun timerRanOut() {
        if (!NeonOs.active || _info.value == null) return
        timerStopped = true
        event(osEn("Timern stoppade musiken", "The sleep timer stopped the music"))
        publishState(force = true)
    }
    /** Neon Tokyo OS: the asks taken lately (an id the phone gives each, sent again until it hears) and the song each put in. */
    private val taken = object : LinkedHashMap<String, String>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 400
    }
    /** Neon Tokyo OS: what played as the last round was called, and when it was. */
    private var roundFrom: String? = null
    private var roundAt = 0L
    /** Neon Tokyo OS: something has played since this party began. */
    private var begun = false
    /** Neon Tokyo OS: the paused stream a guest's song waits behind. */
    private var behind: String? = null
    /** Neon Tokyo OS: whole lists put in (an ask's id, as [taken]'s), and what the phone was told of each; empty while the TV still reads the list. */
    private val takenLists = object : LinkedHashMap<String, JSONObject>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, JSONObject>?) = size > 60
    }
    /** Neon Tokyo OS: when each phone last said something: thirty in ten seconds is more than anyone presses. */
    private val said = HashMap<String, ArrayDeque<Long>>()
    /** Neon Tokyo OS: when the newest guests came, so a flood of made-up ones stops at the door. */
    private val arrivals = ArrayDeque<Long>()

    private var scope: CoroutineScope? = null
    private var clients = emptyList<MqttAsyncClient>()
    private var crypto: PartyCrypto? = null
    private var base = ""
    /** Neon Tokyo OS: the lobby where a typed code knocks, and the room's secret it is handed. */
    private var lobby: PartyCrypto? = null
    private var lobbyBase = ""
    private var secret: String? = null
    private val knocks = HashMap<String, Long>()
    private var app: Context? = null

    private class Guest(
        var name: String, var seen: Long, val adds: ArrayDeque<Long> = ArrayDeque(), var asked: String = "",
        /** Neon Tokyo OS: the key their phone signs with ([PartySign]; null: a page from before it), and when they came. */
        var key: java.security.PublicKey? = null, val came: Long = System.currentTimeMillis(),
        /** The key as the phone wrote it, kept with the room. */
        var spki: String = "",
        /** When they last skipped someone else's songs. */
        val skips: ArrayDeque<Long> = ArrayDeque()
    )
    /** A phone's key as it wrote it, and when its newest signed word was said, by its own clock ([MessageTime]). */
    private class Known(val spki: String, var word: Long = 0L, var told: Long = 0L)
    /** Every key met at this party by its phone's id: one who left, or gave up their place, is still only themselves. */
    private val known = object : LinkedHashMap<String, Known>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Known>?) = size > 300
    }
    private val guests = LinkedHashMap<String, Guest>()
    /** Neon Tokyo OS: those who said goodbye: come back, they have added and skipped what they had (out and in again set both back to none). */
    private val left = object : LinkedHashMap<String, Guest>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Guest>?) = size > 200
    }
    /**
     * Neon Tokyo OS: who queued each song, by the phone's own id (video id -> guest id). Names
     * are only shown: two guests called the same, or one who changed name, stay apart here.
     */
    private val owner = HashMap<String, String>()
    private val seenMessages = object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 400
    }
    // (in the order they came, so the oldest album goes first once there are many: function critic round 24)
    private val lists = LinkedHashMap<String, YtVideo>()
    private var lastSkipAt = 0L
    private var lastActivityAt = 0L
    /** The last time anyone was heard of: a guest's phone, or the host's remote ([YtNight]). Music playing is no one. */
    @Volatile private var someoneAt = 0L
    /** When someone last did something with the party, a phone's page left open not counted (it says hello by itself). */
    @Volatile private var actedAt = 0L
    /** How long since a guest's phone was last heard of (while there is a party). */
    fun quietFor(): Long = System.currentTimeMillis() - someoneAt
    /** The host is here: a key pressed ([YtNight.touched]). */
    fun hostHere() { someoneAt = System.currentTimeMillis(); actedAt = someoneAt }
    /**
     * Neon Tokyo OS: songs guests put in still wait: the room picked its evening, however long since a
     * phone was heard of ("Still listening?" stood over a full queue; party critic, 26 Dec). Going
     * round on Repeat they always wait: then it says nothing.
     */
    fun songsWait(): Boolean = _info.value != null && YtPlayback.state.value.let { s -> s.repeat == YtRepeat.Off && s.upNext.take(s.queued).any { owner.containsKey(it.id) } }
    private var watched: Player? = null

    /** Play, pause and jumps on the TV reach the phones at once, not with the next 15-second update. */
    private val playerWatch = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) lastActivityAt = System.currentTimeMillis()
            publishState(force = true)
        }
        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) publishState(force = true)
        }
    }

    /** Follows the player the YouTube mode has now (it is made again after being let go). */
    private fun watchPlayer() {
        val p = YtPlayback.playerOrNull
        if (p === watched) return
        watched?.removeListener(playerWatch)
        p?.addListener(playerWatch)
        watched = p
    }

    private val http by lazy {
        com.lumera.app.os.OsNet.builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).followRedirects(true).build()
    }

    fun start(context: Context): Info? {
        _info.value?.let { return it }
        if (NeonOs.active) YtPlayback.partyChanged()
        // (a sleep timer set before anyone came stopped the music and darkened the screen in the
        // middle of the party; function critic round 48)
        if (NeonOs.active && YtPlayback.sleep.value != null) { YtPlayback.setSleep(null); YtPlayback.say("Sleep timer off for the party") }
        val ctx = context.applicationContext
        app = ctx
        val code = roomCode(ctx)
        // (Neon Tokyo OS: the secret goes into the room's key and the QR's link; the Google TV
        // app keeps the code-only room its released party page knows)
        val sec = if (NeonOs.active) roomSecret(ctx) else null
        secret = sec
        val c = PartyCrypto(if (sec != null) "$code.$sec" else code)
        crypto = c
        base = "neontokyo/party/" + c.topic
        lobby = null
        lobbyBase = ""
        knocks.clear()
        val rules = ctx.getSharedPreferences("neon_party_rules", Context.MODE_PRIVATE)
        val info = Info(
            code, if (sec != null) "$PAGE#$code.$sec" else "$PAGE#$code", emptyList(), online = false,
            // (a "Vote" kept from before votes were taken out reads as Anyone)
            skip = runCatching { SkipRule.valueOf(rules.getString("skip", null) ?: "Anyone") }.getOrDefault(SkipRule.Anyone),
            turns = rules.getBoolean("turns", true),
            guestPause = rules.getBoolean("gpause", false),
            scanOnly = sec != null && rules.getBoolean("scan", false),
            library = rules.getBoolean("library", true)
        )
        _info.value = info
        lastActivityAt = System.currentTimeMillis()
        someoneAt = lastActivityAt
        actedAt = lastActivityAt
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        // A random client id: public brokers can list who is connected, and the room code must not show there
        clients = BROKERS.map { uri -> connect(uri, "nt-" + randomHex(8)) }
        // (Neon Tokyo OS: the first change at once, those close behind it together: every one waited 0.3 s
        // before it was even sent, and a line of them until it had ended; critic round 73)
        if (NeonOs.active) s.launch { YtPlayback.state.conflate().collect { watchPlayer(); publishState(); delay(300) } }
        else s.launch { YtPlayback.state.collectLatest { delay(300); watchPlayer(); publishState() } }
        // (Neon Tokyo OS: what the party hears, each song once it has played a while, so the night
        // can be kept as a playlist when it ends)
        overSeen()
        played.clear()
        playedMore = 0
        behind = null
        playedBy.clear()
        pickedBy.clear()
        playedAt.clear()
        aside.clear()
        deadSeen.clear()
        ready.clear()
        closing = 0
        takenLists.clear()
        if (NeonOs.active) { heardBefore(ctx, code); roomBefore(ctx, code) }
        begun = played.isNotEmpty() || YtPlayback.isPlaying()
        if (NeonOs.active) s.launch {
            YtPlayback.state.map { it.video?.id to it.songMode }.distinctUntilChanged().collectLatest { (id, song) ->
                if (id == null || !song) return@collectLatest
                delay(PLAYED_AFTER_MS)
                val now = YtPlayback.state.value
                val v = now.video?.takeIf { it.id == id } ?: return@collectLatest
                // (heard again, it stands where it was heard last: the night's list told the first time only)
                played.removeAll { it.id == id }
                played += v
                now.addedBy[id]?.takeIf { it.isNotBlank() }?.let { playedBy += it; pickedBy[id] = it }
                playedAt[id] = System.currentTimeMillis() - PLAYED_AFTER_MS
                keepHeard(ctx, code)
                publishPast()
            }
        }
        // (Neon Tokyo OS: a playlist of the TV's own changed: to the phones at once)
        if (NeonOs.active) s.launch { YtLocalLists.changes.collectLatest { delay(600); publishState() } }
        s.launch {
            while (isActive) {
                delay(15_000)
                watchPlayer()
                if (YtPlayback.isPlaying()) begun = true
                pruneGuests()
                if (NeonOs.active) { roundDue(); roundSilent() }
                // (a guest's song behind a stream that was paused as they added it, once it plays on)
                // (only the stream it waited behind: one the host puts on later is the host's own doing)
                if (NeonOs.active && behind != null && YtPlayback.state.value.let { q -> q.video?.id == behind && q.upNext.take(q.queued).any { v -> owner[v.id] != null } }) letIn(ctx)
                publishState()
                keepRoom(ctx)
                keepGuests()
            }
        }
        s.launch { publishLibrary() }
        // The lobby's key is stretched on purpose (slow to guess, a moment to make): made off the
        // main thread, then listened to on every broker already connected
        if (sec != null) s.launch {
            val l = withContext(Dispatchers.Default) { PartyCrypto.lobby(code) }
            if (crypto !== c) return@launch
            lobby = l
            lobbyBase = "neontokyo/lobby/" + l.topic
            clients.forEach { client -> runCatching { if (client.isConnected) client.subscribe("$lobbyBase/knock", 1) } }
            Log.i("NeonYouTube", "party lobby open")
        }
        Log.i("NeonYouTube", "party room ${info.pretty}${if (sec != null) " (QR carries the key)" else ""}")
        return info
    }

    /** Neon Tokyo OS: a party just ended: the songs it heard, in their order, and who added some of them. */
    data class Over(
        val songs: List<YtVideo>, val by: List<String>,
        /** Who picked which of them, by the songs' ids. */
        val who: Map<String, String> = emptyMap(),
        /** From its first song to the end of its last, in milliseconds (0: not known). */
        val long: Long = 0L,
        /** When it began (0: not known). */
        val at: Long = 0L
    )

    private const val PLAYED_AFTER_MS = 20_000L
    /** Fewer songs than this and there is no night to keep. */
    private const val WORTH_KEEPING = 3
    private val played = ArrayList<YtVideo>()
    /** Neon Tokyo OS: how many more played before those, on a night longer than what is kept through a restart. */
    private var playedMore = 0
    private val playedBy = LinkedHashSet<String>()
    /** Who picked each song heard, for the list the phones get when it is over. */
    private val pickedBy = HashMap<String, String>()
    /** And when it began. */
    private val playedAt = HashMap<String, Long>()

    /** Neon Tokyo OS: what has played tonight, for the phones: "what was that song?" had no answer until the party was over (party critic, 26 Dec, round 3). */
    private fun publishPast() {
        if (!NeonOs.active || _info.value == null || played.isEmpty() || clients.none { it.isConnected }) return
        send("past", JSONObject().put("v", 1).put("songs", nightOut()).put("n", played.size + playedMore), retained = true)
    }

    /** The night's songs for the phones, who picked each and when: the last two hundred; the covers of a long night come from YouTube's stills there (sixty of ninety were sent, and told as all there were). */
    private fun nightOut() = JSONArray().apply {
        val long = played.size > 60
        played.takeLast(NIGHT_MOST).forEach { v -> put(song(v, pickedBy[v.id]).put("at", playedAt[v.id] ?: 0L).apply { if (long) remove("th") }) }
    }
    private const val NIGHT_MOST = 200
    private val _over = MutableStateFlow<Over?>(null)
    val over: StateFlow<Over?> = _over.asStateFlow()
    fun overSeen() { _over.value = null; app?.getSharedPreferences(OVER, Context.MODE_PRIVATE)?.edit()?.clear()?.apply() }

    /** The songs this room heard before the app was started again: a night is one night (function critic round 44). */
    private fun heardBefore(ctx: Context, room: String) {
        val p = ctx.getSharedPreferences("neon_party", Context.MODE_PRIVATE)
        if (p.getString("heardIn", null) != room) return
        runCatching {
            JSONObject(p.getString("heard", null) ?: return).let { o ->
                o.getJSONArray("s").let { a -> for (i in 0 until a.length()) KeptPages.fromJson(a.getJSONObject(i))?.let { played += it } }
                o.getJSONArray("by").let { a -> for (i in 0 until a.length()) playedBy += a.getString(i) }
                playedMore = o.optInt("more")
                o.optJSONObject("p")?.let { q -> q.keys().forEach { k -> pickedBy[k] = q.getString(k) } }
                o.optJSONObject("w")?.let { q -> q.keys().forEach { k -> playedAt[k] = q.getLong(k) } }
            }
        }.onFailure { Log.w("NeonYouTube", "party: the songs heard before could not be read", it) }
    }

    private fun keepHeard(ctx: Context, room: String) {
        val o = JSONObject().put("s", org.json.JSONArray().apply { played.takeLast(200).forEach { put(KeptPages.toJson(it)) } }).put("by", org.json.JSONArray().apply { playedBy.forEach { put(it) } })
            .put("more", playedMore + (played.size - 200).coerceAtLeast(0))
            .put("p", JSONObject().apply { pickedBy.forEach { (k, v) -> put(k, v) } }).put("w", JSONObject().apply { playedAt.forEach { (k, v) -> put(k, v) } })
        ctx.getSharedPreferences("neon_party", Context.MODE_PRIVATE).edit().putString("heardIn", room).putString("heard", o.toString()).apply()
    }

    // ---- The room through a restart of the app ----
    // Its guests with their keys, whose songs wait, who runs it, who was taken out and the last round:
    // the TV came back with a queue of songs that were nobody's, and a guest who had been taken out
    // walked in again (party critic, 26 Dec)

    private var keepJob: Job? = null
    /** As it was last written: every fifteen seconds it is mostly the same. */
    private var keptRoom = ""

    private fun keepSoon() {
        if (!NeonOs.active || keepJob?.isActive == true) return
        keepJob = scope?.launch { delay(1_500); keepGuests() }
    }

    private fun keepGuests() {
        if (!NeonOs.active) return
        val i = _info.value ?: return
        val s = YtPlayback.state.value
        val near = (s.upNext.map { it.id } + listOfNotNull(s.video?.id)).toHashSet()
        val o = JSONObject().put("in", i.code)
            .put("g", JSONArray().apply { guests.forEach { (id, g) -> put(JSONObject().put("i", id).put("n", g.name).put("q", g.asked).put("s", g.seen / 60_000 * 60_000).put("c", g.came).put("k", g.spki)) } })
            .put("o", JSONObject().apply { owner.forEach { (v, g) -> if (v in near) put(v, g) } })
            .put("h", JSONArray(hosts.toList())).put("x", JSONArray(removed.toList())).put("l", JSONArray(lastGiven.toList())).put("pd", JSONArray(passed.toList()))
            .put("t", JSONObject().apply { taken.entries.toList().takeLast(80).forEach { (a, v) -> put(a, v) } })
            // (and whole lists, with what was said of each: asked again after a restart one went in twice)
            .put("tl", JSONObject().apply { takenLists.entries.toList().takeLast(20).forEach { (a, v) -> if (v.length() > 0) put(a, v) } })
            .put("p", i.paused).put("r", i.last).put("e", i.closing).put("at", i.lastAt).put("from", roundFrom.orEmpty()).put("called", roundAt)
            .put("aside", JSONArray().apply { aside.takeLast(80).forEach { a -> put(JSONObject().put("s", KeptPages.toJson(a.song)).put("g", a.g ?: "").put("n", a.name ?: "")) } })
            .put("w", JSONObject().apply { words.forEach { (id, l) -> put(id, JSONArray(l.toList())) } })
            .put("kk", JSONObject().apply { known.entries.toList().takeLast(120).forEach { (id, k) -> put(id, JSONObject().put("k", k.spki).put("w", k.word)) } })
        val text = o.toString()
        if (text == keptRoom) return
        keptRoom = text
        app?.getSharedPreferences("neon_party", Context.MODE_PRIVATE)?.edit()?.putString("room", text)?.apply()
    }

    private fun roomBefore(ctx: Context, code: String) {
        val o = runCatching { JSONObject(ctx.getSharedPreferences("neon_party", Context.MODE_PRIVATE).getString("room", null) ?: return) }.getOrNull() ?: return
        if (o.optString("in") != code) return
        runCatching {
            fun ids(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
            o.optJSONArray("g")?.let { a -> for (n in 0 until a.length()) a.getJSONObject(n).let { g ->
                val key = g.optString("k")
                guests[g.getString("i")] = Guest(g.getString("n"), g.optLong("s", 1L).coerceAtLeast(1L), asked = g.optString("q"), key = PartySign.key(key), came = g.optLong("c"), spki = key)
            } }
            o.optJSONObject("o")?.let { m -> m.keys().forEach { v -> owner[v] = m.getString(v) } }
            o.optJSONObject("t")?.let { m -> m.keys().forEach { a -> taken[a] = m.getString(a) } }
            o.optJSONObject("tl")?.let { m -> m.keys().forEach { a -> takenLists[a] = m.getJSONObject(a) } }
            o.optJSONObject("kk")?.let { m -> m.keys().forEach { id -> m.getJSONObject(id).let { k -> known[id] = Known(k.getString("k"), k.optLong("w")) } } }
            o.optJSONObject("w")?.let { m -> m.keys().forEach { id -> m.getJSONArray(id).let { a -> words[id] = ArrayDeque((0 until a.length()).map { a.getJSONObject(it) }) } } }
            hosts += ids("h"); removed += ids("x")
            // (last night's last round, or its hour, is not this day's: a TV off for two hours since opens as any other)
            val now = System.currentTimeMillis()
            val round = o.optBoolean("r") && now - ctx.getSharedPreferences("neon_party", Context.MODE_PRIVATE).getLong("made", 0L) < STALE_ROUND_MS
            if (round) {
                lastGiven += ids("l"); passed += ids("pd"); roundFrom = o.optString("from").ifEmpty { null }; roundAt = o.optLong("called")
                // (what the round set aside waits on, there if the party is opened again; code critic round 63)
                o.optJSONArray("aside")?.let { a -> for (n in 0 until a.length()) a.getJSONObject(n).let { q -> KeptPages.fromJson(q.getJSONObject("s"))?.let { aside += Aside(it, q.optString("g").ifEmpty { null }, q.optString("n").ifEmpty { null }) } } }
            }
            _info.value = _info.value?.copy(paused = o.optBoolean("p"), last = round, closing = round && o.optBoolean("e"), lastAt = o.optLong("at").takeIf { it > now - STALE_ROUND_MS } ?: 0L)
            updateGuests()
            Log.i("NeonYouTube", "party: the room as it was, ${guests.size} guests, ${owner.size} of their songs to come, ${removed.size} kept out")
        }.onFailure { Log.w("NeonYouTube", "party: the room before could not be read", it) }
    }

    private const val STALE_ROUND_MS = 2 * 3_600_000L

    /** For CI: the songs to come counted as played, so a walk of a minute has a night to keep. */
    fun heardForTest() { YtPlayback.state.value.let { s -> (listOfNotNull(s.video) + s.upNext.take(6)).forEach { v -> if (played.none { it.id == v.id }) played += v }; playedBy += s.addedBy.values.filter { it.isNotBlank() }
        // (an evening of a length, and somebody's songs in it, for the poster)
        played.forEachIndexed { i, v -> s.addedBy[v.id]?.takeIf { it.isNotBlank() }?.let { pickedBy[v.id] = it }; playedAt.putIfAbsent(v.id, System.currentTimeMillis() - (played.size - i) * 240_000L) } } }

    /** The party ended by the host from its sheet: what it heard is offered as a playlist there. */
    fun endByHost() {
        // (while the music fell away for a phone that ended it: it stops here, and doesn't come up again)
        if (ending?.isActive == true) YtPlayback.playerOrNull?.pause()
        finish()
    }

    private fun finish() {
        val (began, long) = partySpan(played.map { (playedAt[it.id] ?: 0L) to it.durationMs }, System.currentTimeMillis())
        val heard = if (NeonOs.active && played.size >= WORTH_KEEPING) Over(played.toList(), playedBy.toList(), HashMap(pickedBy), long, began) else null
        stop()
        _over.value = heard
        if (heard != null) app?.getSharedPreferences(OVER, Context.MODE_PRIVATE)?.edit()?.putLong("at", System.currentTimeMillis())
            ?.putString("s", org.json.JSONArray().apply { heard.songs.takeLast(200).forEach { put(KeptPages.toJson(it)) } }.toString())
            ?.putString("by", org.json.JSONArray(heard.by).toString())?.putString("who", JSONObject(heard.who).toString())?.putLong("long", heard.long)?.putLong("began", heard.at)?.apply()
        Log.i("NeonYouTube", "party over: ${heard?.songs?.size ?: 0} songs to keep")
    }

    /** A party's songs still to be offered, from before the app was started again. */
    private const val OVER = "neon_party_over"
    private const val OVER_KEPT_MS = 36 * 3_600_000L

    /**
     * Neon Tokyo OS: the night that ended with nobody there to see it (the host fell asleep, the box
     * went off): its songs are offered the next time YouTube is in front (party critic, 26 Dec, round 3).
     */
    fun overBefore(context: Context) {
        if (!NeonOs.active || _over.value != null || _info.value != null) return
        // (what puts the night away needs it: only a party begun since the start had one; code critic round 63)
        if (app == null) app = context.applicationContext
        val now = System.currentTimeMillis()
        val o = context.getSharedPreferences(OVER, Context.MODE_PRIVATE)
        runCatching {
            fun songs(a: org.json.JSONArray) = (0 until a.length()).mapNotNull { KeptPages.fromJson(a.getJSONObject(it)) }
            // (read off the main thread: a party begun meanwhile goes first)
            fun offer(o: Over) { if (o.songs.size >= WORTH_KEEPING && _info.value == null) _over.compareAndSet(null, o) }
            fun names(a: org.json.JSONArray) = (0 until a.length()).map { a.getString(it) }
            fun picks(q: JSONObject?) = HashMap<String, String>().apply { q?.keys()?.forEach { k -> put(k, q.getString(k)) } }
            if (now - o.getLong("at", 0L) < OVER_KEPT_MS) {
                offer(Over(songs(org.json.JSONArray(o.getString("s", "[]"))), names(org.json.JSONArray(o.getString("by", "[]"))), picks(JSONObject(o.getString("who", null) ?: "{}")), o.getLong("long", 0L), o.getLong("began", 0L)))
            } else {
                // (a room never closed: too old to be opened again, its night still there)
                val p = context.getSharedPreferences("neon_party", Context.MODE_PRIVATE)
                val made = p.getLong("made", 0L)
                val code = p.getString("code", null) ?: return
                if (stillOpen(context, code) || now - made > TimeUnit.HOURS.toMillis(ROOM_HOURS) + OVER_KEPT_MS || p.getString("heardIn", null) != code) return
                val h = JSONObject(p.getString("heard", null) ?: return)
                val all = songs(h.getJSONArray("s"))
                val times = h.optJSONObject("w")
                val (began, long) = partySpan(all.map { (times?.optLong(it.id) ?: 0L) to it.durationMs }, now)
                offer(Over(all, names(h.getJSONArray("by")), picks(h.optJSONObject("p")), long, began))
                p.edit().remove("heard").remove("heardIn").apply()
            }
        }.onFailure { Log.w("NeonYouTube", "party: the night before could not be read", it) }
        if (_over.value != null) Log.i("NeonYouTube", "party: the night before is still to be kept, ${_over.value?.songs?.size} songs")
    }

    private var ending: Job? = null

    /** The party ended from a phone, across the room from the TV: the music falls away first, it played on under "the party is over" (party critic, 26 Dec). */
    fun endSoftly() {
        if (ending?.isActive == true) return
        ending = scope?.launch {
            if (YtPlayback.state.value.songMode && YtPlayback.isPlaying()) YtPlayback.fadeToPause()
            if (_info.value != null) finish()
        }
    }

    /** Neon Tokyo OS: the last round is on: each guest one song more, then the queue plays out. */
    fun lastRound(): Boolean = _info.value?.last == true

    /**
     * The last round was called while [playing] played and nobody has put theirs in yet: they get that
     * song's time, and the next one's. And while someone with the page in front of them hasn't put
     * theirs in, the TV plays on for ten minutes: called over a line that was empty, the party was over
     * with the song that played (party critic, 26 Dec, round 4).
     */
    fun roundJustCalled(playing: String?): Boolean = (lastGiven.isEmpty() && playing != null && playing == roundFrom) || roundOpenUntil() > 0L

    /** Until when a last round waits for those here who haven't put their song in (0: it doesn't). */
    fun roundOpenUntil(): Long {
        val now = System.currentTimeMillis()
        if (_info.value?.last != true || _info.value?.closing == true || roundAt == 0L || now - roundAt >= ROUND_OPEN_MS) return 0L
        // (nor for one who has said they want no more, or for the host's own phone: they called it)
        return if (guests.any { (id, g) -> id !in lastGiven && id !in passed && id !in hosts && now - g.seen < 3 * 60_000L }) roundAt + ROUND_OPEN_MS else 0L
    }
    private const val ROUND_OPEN_MS = 10 * 60_000L

    /** Neon Tokyo OS: the last round's songs have all played: the party is over, its songs offered to keep. */
    fun playedOut() {
        if (_info.value == null) return
        Log.i("NeonYouTube", "party: the last round has played out")
        endByHost()
    }

    /** [moved]: the same party goes on under a new code, which the phones are told rather than that it is over. */
    fun stop(moved: Boolean = false) {
        ending?.cancel()
        ending = null
        if (NeonOs.active) YtPlayback.partyChanged()
        watched?.removeListener(playerWatch)
        watched = null
        val c = clients
        clients = emptyList()
        // Clears the room on the brokers so phones see it has ended
        // (Neon Tokyo OS: with the night's songs and who picked them, each opened from the phone in
        // YouTube Music: all a guest got was "thanks for the songs"; party critic, 26 Dec)
        val goodbye = runCatching { encrypt(JSONObject().put("v", 1).put("ended", true).apply {
            if (NeonOs.active && moved) put("moved", true)
            else if (NeonOs.active && played.isNotEmpty()) put("songs", nightOut()).put("n", played.size + playedMore)
        }) }.getOrDefault(ByteArray(0))
        c.forEach { client ->
            runCatching {
                if (client.isConnected) {
                    publishRaw(client, "$base/state", goodbye, retained = true)
                    publishRaw(client, "$base/lib", ByteArray(0), retained = true)
                    if (NeonOs.active) publishRaw(client, "$base/past", ByteArray(0), retained = true)
                    // (the TV says goodbye itself: its will only speaks when the line breaks, so a phone
                    // that came later found a TV still on)
                    if (NeonOs.active) publishRaw(client, "$base/tv", ByteArray(0), retained = true)
                }
            }
        }
        scope?.launch(Dispatchers.IO) { c.forEach { runCatching { it.disconnect(2_000).waitForCompletion(2_500) }; runCatching { it.close() } } }
            ?: c.forEach { runCatching { it.disconnectForcibly(500) } }
        val s = scope
        scope = null
        s?.launch { delay(4_000); s.coroutineContext[Job]?.cancel() }
        app?.getSharedPreferences("neon_party", Context.MODE_PRIVATE)?.edit()?.clear()?.apply()
        guests.clear()
        owner.clear()
        given.clear()
        lists.clear()
        againSent = -1
        listsSent = -1
        lastLib = null
        removed.clear()
        hosts.clear()
        lastGiven.clear()
        passed.clear()
        unsure.clear()
        words.clear()
        timerStopped = false
        taken.clear()
        said.clear()
        left.clear()
        known.clear()
        keptRoom = ""
        roundFrom = null
        silentSince = 0L
        arrivals.clear()
        lobby = null
        lobbyBase = ""
        secret = null
        knocks.clear()
        _info.value = null
    }

    // ---- The host's controls (Neon Tokyo OS) ----

    fun setSkipRule(rule: SkipRule) {
        _info.value = _info.value?.copy(skip = rule)
        app?.getSharedPreferences("neon_party_rules", Context.MODE_PRIVATE)?.edit()?.putString("skip", rule.name)?.apply()
        Log.i("NeonYouTube", "party skip rule $rule")
        publishState(force = true)
    }

    /** Guests can add songs, or for a while not (the queue is long enough, dinner is served). */
    fun setPaused(paused: Boolean) = setAdding(if (paused) Adding.Paused else Adding.Open)

    /** Neon Tokyo OS: whether guests add songs: as they like, one song more each (then the party plays out), no more at all (what waits plays out), or not now. */
    enum class Adding { Open, LastRound, PlayOut, Paused }

    /** How it stands now. */
    fun adding(i: Info?): Adding = when { i?.paused == true -> Adding.Paused; i?.last == true && i.closing -> Adding.PlayOut; i?.last == true -> Adding.LastRound; else -> Adding.Open }

    fun setAdding(how: Adding) {
        val ends = how == Adding.LastRound || how == Adding.PlayOut
        if (how != Adding.LastRound || adding(_info.value) != Adding.LastRound) {
            lastGiven.clear()
            passed.clear()
            roundFrom = if (how == Adding.LastRound) YtPlayback.state.value.video?.id else null
            roundAt = if (how == Adding.LastRound) System.currentTimeMillis() else 0L
        }
        // (one song on repeat would never let the round's songs come)
        if (ends) YtPlayback.repeatOneOff()
        // (called by its hour, the plan is done; called by hand before it, and opened again, it still stands)
        _info.value = _info.value?.let { it.copy(paused = how == Adding.Paused, last = ends, closing = how == Adding.PlayOut, lastAt = if (ends && it.lastAt <= System.currentTimeMillis()) 0L else it.lastAt) }
        silentSince = 0L
        if (NeonOs.active) { if (how == Adding.LastRound) setAside() else if (!ends) bringBack() }
        Log.i("NeonYouTube", "party adding ${when (how) { Adding.Open -> "open"; Adding.LastRound -> "last round"; Adding.PlayOut -> "closed, the queue plays out"; Adding.Paused -> "paused" }}")
        publishState(force = true)
        keepSoon()
        // (no more songs, and none left to hear: it is over now, it waited for an end that never came; not
        // a party that hasn't heard one yet, whose host only looks at what the line can say)
        if (how == Adding.PlayOut && played.isNotEmpty() && nothingLeft()) playedOut()
    }

    /** A song the last round has no room for, and whose it was. */
    private class Aside(val song: YtVideo, val g: String?, val name: String?)
    private val aside = ArrayList<Aside>()

    /**
     * Neon Tokyo OS: the last round is one song each, those already in the line too: everyone keeps their
     * next one, the rest wait outside in case the party is opened again. Twenty-five songs stood there
     * and everyone added one more: called at midnight it ended near two (party critic, 26 Dec, round 3).
     */
    private fun setAside() {
        val s = YtPlayback.state.value
        val has = HashSet<String?>()
        val out = YtPlayback.queuedByHand().filterNot { has.add(ownedBy(s, it.id)) }
        lastGiven += has.filterNotNull()
        if (out.isEmpty()) return
        val now = out.map { v -> Aside(v, owner[v.id], s.addedBy[v.id]) }
        aside += now
        now.forEach { a -> YtPlayback.removeFromQueue(a.song.id); owner.remove(a.song.id) }
        now.groupBy { it.g }.forEach { (g, theirs) ->
            if (g != null) note(g, "nottonight", "Sista rundan: ${theirs.size} av dina låtar hinns inte med", "Last round: ${theirs.size} of your songs won\u2019t fit in tonight",
                JSONObject().put("n", theirs.size).put("ids", JSONArray(theirs.map { it.song.id })))
        }
        Log.i("NeonYouTube", "party: one song each, ${out.size} set aside")
        updateGuests()
    }

    /** The end is called off: what was set aside goes back in the line, each where it falls now. */
    private fun bringBack() {
        val ctx = app ?: return
        if (aside.isEmpty()) return
        val back = aside.toList()
        aside.clear()
        val there = YtPlayback.state.value.let { s -> (s.upNext.take(s.queued).map { it.id } + listOfNotNull(s.video?.id)).toHashSet() }
        val came = back.filter { it.song.id !in there && it.g !in removed }
        val turns = _info.value?.turns == true
        came.forEach { a ->
            a.g?.let { owner[a.song.id] = it }
            val at = if (turns) turnSlot(a.g, a.name.orEmpty()) else null
            if (at != null) YtPlayback.enqueueAt(ctx, a.song, at, a.name) else YtPlayback.enqueue(ctx, a.song, next = false, by = a.name)
        }
        came.groupBy { it.g }.forEach { (g, theirs) ->
            if (g != null) note(g, "backin", "Dina låtar är tillbaka i kön", "Your songs are back in the queue", JSONObject().put("n", theirs.size).put("ids", JSONArray(theirs.map { it.song.id })))
        }
        Log.i("NeonYouTube", "party: ${came.size} songs back in the line")
        updateGuests()
    }

    /** Nothing plays, nor stands paused, and no one's song waits. */
    private fun nothingLeft(): Boolean = YtPlayback.roundQueue().isEmpty() && !YtPlayback.isPlaying() && !YtPlayback.pausedByHand()

    private var silentSince = 0L

    /** A last round no one puts a song into, and nothing playing: over after ten minutes (an hour, with a song paused by hand). */
    private fun roundSilent() {
        if (_info.value?.last != true || YtPlayback.isPlaying() || YtPlayback.roundQueue().isNotEmpty()) { silentSince = 0L; return }
        val now = System.currentTimeMillis()
        if (silentSince == 0L) { silentSince = now; return }
        if (now - silentSince < (if (YtPlayback.pausedByHand()) 60 else 10) * 60_000L) return
        silentSince = 0L
        playedOut()
    }

    /** Neon Tokyo OS: the last round called by itself at [at] (0: not planned), so the host needn't watch the clock. */
    fun planLast(at: Long) {
        if (_info.value == null || (at != 0L && at < System.currentTimeMillis())) return
        _info.value = _info.value?.copy(lastAt = at)
        Log.i("NeonYouTube", "party last round ${if (at == 0L) "not planned" else "planned in ${(at - System.currentTimeMillis()) / 60_000} min"}")
        publishState(force = true)
        keepSoon()
    }

    private fun roundDue() {
        val i = _info.value ?: return
        if (i.lastAt == 0L || System.currentTimeMillis() < i.lastAt) return
        if (i.last) { _info.value = i.copy(lastAt = 0L); return }
        Log.i("NeonYouTube", "party: the hour planned for the last round has come")
        // (adding was paused by the host: it stays so, and what waits plays out)
        if (i.paused) { setAdding(Adding.PlayOut); if (_info.value != null) event(osEn("Kön spelas ut, sen är det slut", "The queue plays out, then it\u2019s over")); return }
        setAdding(Adding.LastRound)
        event(osEn("Sista rundan: en låt var", "Last round: one song each"))
    }

    /** For CI: the hour planned is now. */
    fun roundDueForTest() { _info.value = _info.value?.copy(lastAt = 1L); roundDue() }

    /** Neon Tokyo OS: the host's liked songs, playlists and what the TV played lately, for the guests to pick from, or for no one. */
    fun setLibrary(shared: Boolean) {
        _info.value = _info.value?.copy(library = shared)
        app?.getSharedPreferences("neon_party_rules", Context.MODE_PRIVATE)?.edit()?.putBoolean("library", shared)?.apply()
        Log.i("NeonYouTube", "party library ${if (shared) "shared" else "hidden"}")
        scope?.launch { publishLibrary() }
    }

    /** Neon Tokyo OS: guest [id]'s phone runs the party beside the TV, or no longer. */
    fun setHost(id: String, on: Boolean) {
        val g = guests[id] ?: return
        if (on) hosts += id else hosts -= id
        // (the next party knows it by its key, and doesn't ask whose phone it is again)
        if (g.spki.isNotEmpty()) app?.getSharedPreferences("neon_party_rules", Context.MODE_PRIVATE)?.let { p ->
            if (on) p.edit().putString("hostKey", g.spki).apply() else if (p.getString("hostKey", null) == g.spki) p.edit().remove("hostKey").apply()
        }
        reply(id, JSONObject().put("op", "host").put("on", on))
        event(if (on) osEn("${g.name} styr partyt från mobilen", "${g.name} runs the party from their phone") else osEn("${g.name} styr inte längre partyt", "${g.name} no longer runs the party"))
        Log.i("NeonYouTube", "party host's phone: ${g.name} ${if (on) "on" else "off"}")
        updateGuests()
        publishState(force = true)
        keepSoon()
    }

    /**
     * Neon Tokyo OS: what became of a guest's song, told to the phone that added it: skipped (by
     * [by], or from the TV), one that can't play here, or one taken out of the queue by the host.
     * [by] null: the TV did it.
     */
    fun songGone(v: YtVideo, how: String, by: String?) {
        val g = owner[v.id] ?: return
        val title = v.title.take(60)
        val en = when (how) {
            "cantplay" -> "$title can\u2019t play on this TV"
            "takenout" -> "The host took $title out of the queue"
            else -> if (by != null) "$by skipped $title" else "The TV skipped $title"
        }
        val sv = when (how) {
            "cantplay" -> "$title går inte att spela på den här TV:n"
            "takenout" -> "Värden tog bort $title ur kön"
            else -> if (by != null) "$by hoppade över $title" else "TV:n hoppade över $title"
        }
        note(g, how, sv, en, JSONObject().put("id", v.id).put("t", v.title.take(120)).put("c", v.channel.take(80)).apply { if (by != null) put("n", by) })
        if (how == "takenout") owner.remove(v.id)
        // (their one song of the last round came to nothing: they may put another in its place)
        if (how == "takenout" || how == "cantplay") lastGiven -= g
        updateGuests()
    }

    private val deadSeen = HashSet<String>()

    /**
     * Neon Tokyo OS: a guest's song still to come, which YouTube says won't play here: another upload
     * of the same song takes its place, or it goes and they hear so now. They were told when its turn
     * came, after the silence (party critic, 26 Dec, round 3).
     */
    fun deadAhead(v: YtVideo) {
        val g = owner[v.id] ?: return
        if (!deadSeen.add(v.id)) return
        scope?.launch {
            val (artist, song) = CoverRules.query(v.title, v.channel) ?: (v.channel to v.title)
            val same = CoverRules.plainTitle(song)
            val other = withTimeoutOrNull(12_000) { runCatching { YtMusicApi.searchKind("$artist $song", -1) }.getOrNull() }.orEmpty().flatMap { it.items }
                .firstOrNull { it.playable && !it.isLive && it.id != v.id && it.id !in deadSeen && CoverRules.plainTitle(it.title) == same && CoverRules.namesLead(it.channel, artist) }
            val s = YtPlayback.state.value
            if (_info.value == null || s.upNext.take(s.queued).none { it.id == v.id }) return@launch
            if (other != null && other.id != s.video?.id && s.upNext.take(s.queued).none { it.id == other.id }) {
                owner[other.id] = g
                YtPlayback.replaceInQueue(v.id, other.copy(kind = YtVideo.Kind.Music))
                owner.remove(v.id)
                note(g, "other", "${v.title.take(60)} gick inte att spela, en annan version ligger i dess ställe", "${v.title.take(60)} can\u2019t play here, another version took its place", JSONObject().put("id", v.id).put("to", other.id).put("t", v.title.take(120)))
                Log.i("NeonYouTube", "party: ${v.id} won't play, ${other.id} takes its place")
            } else {
                YtPlayback.removeFromQueue(v.id)
                songGone(v, "cantplay", null)
                owner.remove(v.id)
                Log.i("NeonYouTube", "party: ${v.id} won't play, taken out before its turn")
            }
            publishState(force = true)
            keepSoon()
        }
    }

    /** Guests may pause and play the music from their phones, or only the TV (function critic round 14). */
    fun setGuestPause(on: Boolean) {
        _info.value = _info.value?.copy(guestPause = on)
        app?.getSharedPreferences("neon_party_rules", Context.MODE_PRIVATE)?.edit()?.putBoolean("gpause", on)?.apply()
        Log.i("NeonYouTube", "party guests pause $on")
        publishState(force = true)
    }

    /** Guests' songs take turns (one each in a round), or play in the order they came. */
    fun setTurns(on: Boolean) {
        _info.value = _info.value?.copy(turns = on)
        app?.getSharedPreferences("neon_party_rules", Context.MODE_PRIVATE)?.edit()?.putBoolean("turns", on)?.apply()
        Log.i("NeonYouTube", "party take turns $on")
        // (someone's thirty songs are why it is turned on: the line as it stands is dealt anew)
        if (on && NeonOs.active) inTurns()
        // (the phones hear it at once: their Play next and the turns line follow it)
        publishState(force = true)
    }

    private fun inTurns() {
        val s = YtPlayback.state.value
        val hand = YtPlayback.queuedByHand().mapTo(HashSet()) { it.id }
        val waiting = s.upNext.take(s.queued).let { l -> l.take(l.indexOfLast { it.id in hand } + 1) }
        if (waiting.size < 2) return
        val order = PartyTurns.deal(waiting.map { ownedBy(s, it.id) ?: if (it.id in hand) HOST else "tv" }, s.video?.let { ownedBy(s, it.id) }, waiting.map { PartyTurns.weight(it.durationMs) }, PartyTurns.weight(s.video?.durationMs ?: 0L))
        YtPlayback.reorderQueue(order.map { waiting[it].id })
        Log.i("NeonYouTube", "party: ${waiting.size} waiting songs dealt in turns")
        keepSoon()
    }

    /** Neon Tokyo OS: who gets in: anyone with the code (it knocks), or only phones that scan the QR. */
    fun setScanOnly(on: Boolean) {
        _info.value = _info.value?.copy(scanOnly = on)
        app?.getSharedPreferences("neon_party_rules", Context.MODE_PRIVATE)?.edit()?.putBoolean("scan", on)?.apply()
        Log.i("NeonYouTube", "party joining ${if (on) "QR only" else "code or QR"}")
    }

    /** A guest out of the party: their songs still to come go, and their phone is told. */
    fun removeGuest(id: String) {
        val g = guests[id] ?: return
        removed += id
        guests.remove(id)
        hosts -= id
        aside.removeAll { it.g == id }
        // (and runs no later party by itself)
        if (NeonOs.active && g.spki.isNotEmpty()) app?.getSharedPreferences("neon_party_rules", Context.MODE_PRIVATE)?.let { p -> if (p.getString("hostKey", null) == g.spki) p.edit().remove("hostKey").apply() }
        val theirs = YtPlayback.state.value.let { s -> s.upNext.take(s.queued).filter { ownedBy(s, it.id) == ownerKey(id, g.name) } }
        theirs.forEach { YtPlayback.removeFromQueue(it.id); owner.remove(it.id) }
        reply(id, JSONObject().put("op", "removed"))
        YtPlayback.partyForget(id, blendAgain = true)
        event(osEn("${g.name} är inte med längre", "${g.name} left the party"))
        Log.i("NeonYouTube", "party removed ${g.name} and ${theirs.size} songs")
        publishState(force = true)
        keepSoon()
    }

    /** A fresh room code: everyone on the old one is out, and the new one shows on the TV. */
    fun newCode(context: Context): Info? {
        Log.i("NeonYouTube", "party new code")
        if (!NeonOs.active) { stop(); return start(context) }
        // (the night goes on: whose songs wait, what has played and who runs it from their phone
        // came to nothing with the old code, and every phone read that the party was over; party
        // critic, 26 Dec)
        val was = _info.value
        val heard = played.toList(); val more = playedMore; val by = playedBy.toList(); val picks = HashMap(pickedBy)
        val whose = HashMap(owner); val had = HashMap(given); val running = HashSet(hosts); val lastIn = HashSet(lastGiven)
        val waiting = YtPlayback.state.value.let { s -> (s.upNext.map { it.id } + listOfNotNull(s.video?.id)).mapNotNull { whose[it] }.toHashSet() }
        val known = guests.filterKeys { it in waiting || it in running }.mapValues { (_, g) -> Guest(g.name, 1L, asked = g.asked, key = g.key, spki = g.spki) }
        val from = roundFrom; val called = roundAt; val keys = HashMap(this.known)
        val outside = aside.toList(); val when0 = HashMap(playedAt); val told = HashMap(words); val done = HashSet(passed)
        stop(moved = true)
        start(context) ?: return null
        owner.putAll(whose); given.putAll(had); hosts += running; lastGiven += lastIn; words.putAll(told); passed += done
        guests.putAll(known); this.known.putAll(keys)
        roundFrom = from; roundAt = called
        begun = begun || heard.isNotEmpty()
        heard.forEach { v -> if (played.none { it.id == v.id }) played += v }
        playedMore = more
        playedBy += by; pickedBy.putAll(picks); playedAt.putAll(when0); aside += outside
        if (was != null) _info.value = _info.value?.copy(paused = was.paused, last = was.last, closing = was.closing, lastAt = was.lastAt)
        app?.let { keepHeard(it, _info.value?.code ?: return@let) }
        updateGuests()
        return _info.value
    }

    /**
     * Neon Tokyo OS, for CI: a phone's message as if it came over the brokers ("op" plus a guest
     * id "g" and name "n"), so the TV's side of a party can be shot without phones.
     */
    fun asIfFromPhone(json: String) {
        val m = runCatching { JSONObject(json) }.getOrNull() ?: return
        if (!m.has("m")) m.put("m", randomHex(6))
        scope?.launch { if (m.optString("op") == "knock") knock(m) else handle(m, own = true) }
    }

    /**
     * Neon Tokyo OS: a phone that typed the code knocks in the lobby; it is handed the room's
     * secret (and from then on talks in the room itself), or told to scan the QR. A phone the host
     * took out hears so here too.
     */
    private fun knock(m: JSONObject) {
        val g = m.optString("g").take(40)
        val sec = secret ?: return
        if (g.isEmpty()) return
        // (Neon Tokyo OS: a knock before the lobby is ready is left for the phone's next one, not
        // counted as answered: run 591's Lea got "in" 0.7 s before the lobby opened and never came
        // in; function critic round 16)
        val l = lobby ?: run { Log.i("NeonYouTube", "party knock before the lobby opened: waits for the next"); return }
        val now = System.currentTimeMillis()
        // a phone knocks every few seconds until answered: once in 2 s is enough
        if (now - (knocks[g] ?: 0L) < 2_000) return
        knocks[g] = now
        if (knocks.size > 300) knocks.keys.take(100).forEach { knocks.remove(it) }
        val name = PartyWords.clean(m.optString("n"), 24).ifEmpty { "Guest" }
        val answer = when {
            g in removed -> JSONObject().put("op", "removed")
            _info.value?.scanOnly == true -> JSONObject().put("op", "scan")
            else -> JSONObject().put("op", "in").put("s", sec)
        }
        Log.i("NeonYouTube", "party knock from $name: ${answer.optString("op")}")
        val bytes = l.encrypt(answer.put("m", randomHex(6)).toString())
        clients.forEach { runCatching { publishRaw(it, "$lobbyBase/to/$g", bytes, retained = false) } }
    }

    /** Neon Tokyo OS: whether the room [code] can be opened again as it was (not ended, and within its hours). */
    fun stillOpen(context: Context, code: String): Boolean = context.getSharedPreferences("neon_party", Context.MODE_PRIVATE).let { p ->
        p.getString("code", null) == code && System.currentTimeMillis() - p.getLong("made", 0) < TimeUnit.HOURS.toMillis(ROOM_HOURS)
    }

    /** The same room for 12 hours, even if the app restarts in between; a new one after. */
    private fun roomCode(ctx: Context): String {
        val prefs = ctx.getSharedPreferences("neon_party", Context.MODE_PRIVATE)
        val old = prefs.getString("code", null)
        val made = prefs.getLong("made", 0)
        if (old != null && System.currentTimeMillis() - made < TimeUnit.HOURS.toMillis(ROOM_HOURS)) return old
        val rnd = SecureRandom()
        val code = (1..6).map { ALPHABET[rnd.nextInt(ALPHABET.length)] }.joinToString("")
        prefs.edit().putString("code", code).putLong("made", System.currentTimeMillis()).remove("secret").apply()
        return code
    }

    /** Neon Tokyo OS: the room's secret, 96 random bits in 16 URL-safe letters, kept with the code. */
    private fun roomSecret(ctx: Context): String {
        val prefs = ctx.getSharedPreferences("neon_party", Context.MODE_PRIVATE)
        prefs.getString("secret", null)?.takeIf { it.length == 16 }?.let { return it }
        val b = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val sec = android.util.Base64.encodeToString(b, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
        prefs.edit().putString("secret", sec).apply()
        return sec
    }

    /**
     * While the party runs the room code stays valid (guests who saved it can come back for 12 hours
     * after it last ran), and a party nobody uses any more closes by itself after three quiet hours.
     */
    private fun keepRoom(ctx: Context) {
        val now = System.currentTimeMillis()
        if (activeGuests().isNotEmpty()) someoneAt = now
        // (a radio never ends by itself: the music alone holds the room open for six hours with no
        // phone and no key, not for days with last night's code; function critic round 45)
        // (nor does a phone left on a shelf with its page open hold it for a week: twelve hours with
        // nobody adding, asking or pressing anything; resilience critic, 25 Dec)
        val left = NeonOs.active && (now - someoneAt > ALONE_END_MS || now - actedAt > 2 * ALONE_END_MS)
        val held = YtPlayback.playerOrNull?.isPlaying == true && !left
        if (held || activeGuests().isNotEmpty()) lastActivityAt = now
        if (now - lastActivityAt > IDLE_END_MS || left) {
            // (the box has just woken: no broker is back yet, and the goodbye would go to nobody; a
            // minute's wait, and it closes either way)
            if (NeonOs.active && clients.none { it.isConnected } && closing++ < 4) return
            Log.i("NeonYouTube", "party closed after ${(now - minOf(someoneAt, actedAt)) / 3_600_000L} quiet hours")
            // (the night is there to keep in the morning, as when the host ends it)
            if (NeonOs.active) finish() else stop()
            return
        }
        closing = 0
        ctx.getSharedPreferences("neon_party", Context.MODE_PRIVATE).edit().putLong("made", now).apply()
    }

    private var closing = 0

    private fun randomHex(bytes: Int): String {
        val b = ByteArray(bytes).also { SecureRandom().nextBytes(it) }
        return b.joinToString("") { "%02x".format(it) }
    }

    // ---- Broker connections ----

    private fun connect(uri: String, id: String): MqttAsyncClient {
        val client = MqttAsyncClient(uri, id, MemoryPersistence())
        val opts = MqttConnectOptions().apply {
            isAutomaticReconnect = true
            // Back within 15 s after a dropped network, not Paho's default of up to two minutes
            maxReconnectDelay = 15_000
            isCleanSession = true
            keepAliveInterval = 30
            connectionTimeout = 15
            maxInflight = 50
            setWill("$base/tv", ByteArray(0), 1, true)
        }
        client.setCallback(object : MqttCallbackExtended {
            override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                Log.i(TAG, "connected $serverURI reconnect=$reconnect")
                runCatching { client.subscribe("$base/in", 1) }
                if (lobbyBase.isNotEmpty()) runCatching { client.subscribe("$lobbyBase/knock", 1) }
                runCatching { publishRaw(client, "$base/tv", "1".toByteArray(), retained = true) }
                // (Neon Tokyo OS: the library made before any broker was up went nowhere: it goes
                // again on the first connect; function critic round 8 found the tab empty)
                scope?.launch { updateOnline(); publishState(); publishPast(); if (reconnect) publishLibrary() else if (NeonOs.active) lastLib?.let { send("lib", it, retained = true) } }
            }
            override fun connectionLost(cause: Throwable?) {
                Log.w(TAG, "lost $uri", cause)
                scope?.launch { updateOnline() }
            }
            override fun messageArrived(topic: String?, message: MqttMessage?) {
                val bytes = message?.payload ?: return
                val l = lobby
                if (l != null && topic != null && topic == "$lobbyBase/knock") {
                    val knocked = runCatching { l.decrypt(bytes)?.let { JSONObject(it) } }.getOrNull() ?: return
                    scope?.launch { knock(knocked) }
                    return
                }
                val json = runCatching { crypto?.decrypt(bytes)?.let { JSONObject(it) } }.getOrNull() ?: return
                scope?.launch { handle(json) }
            }
            override fun deliveryComplete(token: IMqttDeliveryToken?) = Unit
        })
        val listener = object : IMqttActionListener {
            override fun onSuccess(asyncActionToken: IMqttToken?) = Unit
            override fun onFailure(asyncActionToken: IMqttToken?, exception: Throwable?) {
                Log.w(TAG, "connect failed $uri", exception)
                // The first connect is not covered by automatic reconnect: try again a bit later
                val self = this
                scope?.launch { delay(5_000); if (clients.contains(client) && !client.isConnected) runCatching { client.connect(opts, null, self) } }
            }
        }
        try {
            client.connect(opts, null, listener)
        } catch (e: Exception) {
            Log.w(TAG, "connect $uri", e)
        }
        return client
    }

    private fun updateOnline() {
        val online = clients.any { it.isConnected }
        _info.value = _info.value?.copy(online = online)
    }

    private fun publishRaw(client: MqttAsyncClient, topic: String, payload: ByteArray, retained: Boolean) {
        if (!client.isConnected) return
        client.publish(topic, payload, 1, retained)
    }

    private fun send(topic: String, json: JSONObject, retained: Boolean = false) {
        // A message id: the same message comes from both brokers, and the phones keep only the first
        val bytes = encrypt(JSONObject(json.toString()).put("m", randomHex(6)))
        clients.forEach { runCatching { publishRaw(it, "$base/$topic", bytes, retained) } }
    }

    private fun encrypt(json: JSONObject): ByteArray = crypto!!.encrypt(json.toString())

    // ---- What the phones see ----

    private fun song(v: YtVideo, by: String? = null, title: String = v.title, channel: String = v.channel) = JSONObject().also { if (NeonOs.active && by == null && v.id !in unsure) offered[v.id] = title to channel }
        .put("id", v.id).put("t", title).put("c", channel)
        .apply {
            if (v.durationMs > 0) put("d", v.durationMs / 1000)
            if (!by.isNullOrBlank()) put("by", by)
            // Neon Tokyo OS: the song's own square cover when the TV knows it (the page falls back to the video's still)
            if (NeonOs.active) CoverArt.known(v)?.let { put("th", it) }
        }

    /** The songs the phones were shown, by what the TV itself was told they are: a phone's own words for one name nothing. */
    private val offered = object : LinkedHashMap<String, Pair<String, String>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, String>>?) = size > 1_500
    }
    /** Songs in the queue known only by what a phone called them: one of them was given another song's name, and nobody could add the real one (code critic, 27 Dec). */
    private val unsure = HashSet<String>()

    private var lastState = ""

    /** [MusicListens.version] when the phones last got the TV's songs played lately. */
    private var againSent = -1
    /** [YtLocalLists.changes] when the phones last got the TV's own playlists (function critic round 20). */
    private var listsSent = -1

    private fun publishState(force: Boolean = false) {
        if (_info.value == null || clients.none { it.isConnected }) return
        val shares = _info.value?.library != false
        // (Neon Tokyo OS: a song the box kept while the party plays goes to the phones' From the
        // TV tab too; with no account that list is all the tab has, and it is cheap to send)
        // (and a playlist of the TV's own changed while the party plays: sent again, signed out)
        val listsNow = YtLocalLists.changes.value
        if (NeonOs.active && shares && YtEngine.account.value == null && listsSent >= 0 && listsSent != listsNow) {
            listsSent = listsNow
            againSent = MusicListens.version
            scope?.launch { publishLibrary() }
        } else if (listsSent < 0) listsSent = listsNow
        // (signed in, the liked songs the music tab read on since: sent again, at most every 5 s)
        // (on any change, an unlike too, not only when more came: function critic round 28)
        if (NeonOs.active && shares && likedNarrowed && YtEngine.account.value != null && System.currentTimeMillis() - likedSentAt > 5_000) {
            val now = com.lumera.app.youtube.HomeRows.likedSongsFor(com.lumera.app.youtube.HomeRows.accountKey())
            val base = lastLib
            val key = now.take(LIKED_SENT_MAX).map { it.id }.hashCode()
            // (any change, shorter too, once what was sent was this same list; while what was sent was
            // the liked videos' own row narrowed, only a longer one replaces it; function critic round 29)
            if (base != null && key != likedSentKey && (likedFromList || now.size > likedSent)) {
                likedFromList = true
                likedSent = now.size
                likedSentKey = key
                likedSentAt = System.currentTimeMillis()
                likedOut = now.take(LIKED_SENT_MAX)
                val o = JSONObject(base.toString()).put("liked", JSONArray().apply { now.take(LIKED_SENT_MAX).forEach { put(song(it)) } })
                lastLib = o
                scope?.launch { send("lib", o, retained = true) }
                Log.i(TAG, "library: liked songs sent again, ${minOf(now.size, LIKED_SENT_MAX)}")
            }
        }
        // (an account with YouTube Music's own "Liked music": a like or unlike made here during the
        // party reads that list again, at most every 30 s, so the phones' Liked follows; function
        // critic round 30 found it never sent again)
        if (NeonOs.active && shares && !likedNarrowed && YtEngine.account.value != null) {
            // (by the likes made here, never by the thumb's state: a song's details coming with its
            // like turned it on and counted as one; function critic round 31)
            val made = YtPlayback.likesMadeHere
            if (likesSeen >= 0 && made != likesSeen) likeChangedAt = System.currentTimeMillis()
            likesSeen = made
            if (likeChangedAt > likedSentAt && System.currentTimeMillis() - likedSentAt > 30_000 && System.currentTimeMillis() - likeChangedAt > 3_000) {
                likedSentAt = System.currentTimeMillis()
                Log.i(TAG, "library: a like changed here, Liked music read again")
                scope?.launch { publishLibrary() }
            }
        }
        if (NeonOs.active && shares && againSent != MusicListens.version) {
            val first = againSent < 0
            againSent = MusicListens.version
            if (!first) scope?.launch {
                // (signed in, only the list of songs played changes: the playlists aren't asked again)
                val base = lastLib
                if (YtEngine.account.value == null || base == null) publishLibrary()
                else {
                    val o = JSONObject(base.toString()).put("again", JSONArray().apply { MusicListens.all().take(40).forEach { put(song(it)) } })
                    lastLib = o
                    send("lib", o, retained = true)
                }
            }
        }
        val s = YtPlayback.state.value
        val p = YtPlayback.playerOrNull
        val o = JSONObject().put("v", 1).put("host", YtEngine.account.value?.name ?: osEn("TV:n", "The TV"))
        s.video?.takeIf { s.music || s.showVideo }?.let { v ->
            o.put("np", song(v, s.addedBy[v.id], s.title.ifBlank { v.title }, s.channel.ifBlank { v.channel })
                .put("p", p?.currentPosition?.coerceAtLeast(0) ?: 0)
                .put("dur", p?.duration?.takeIf { it > 0 } ?: s.video.durationMs)
                // (on its way down to a pause it is paused: the phone that pressed was told it still played)
                .put("pl", p?.isPlaying == true && !YtPlayback.pausing.value)
                .put("at", System.currentTimeMillis()))
        }
        val q = JSONArray()
        // (Neon Tokyo OS: every song people put in, up to 120: past the fortieth a guest's own were on no
        // phone; their covers come from YouTube's stills there, and past that they are counted; party
        // critic, 26 Dec)
        val coming = if (lastRound()) YtPlayback.roundQueue() else s.upNext
        coming.take(if (NeonOs.active) s.queued.coerceIn(40, 120) else 40).forEachIndexed { i, v ->
            q.put(song(v, s.addedBy[v.id]).apply { if (i < s.queued) put("m", 1); if (i >= 40) remove("th"); if (v.id in unsure) put("u", 1) })
        }
        o.put("q", q)
        if (NeonOs.active) (if (lastRound()) coming.size else s.queued).let { n -> if (n > 120) o.put("qn", n) }
        // (Neon Tokyo OS: the songs on the phones' screen whose covers the TV doesn't know yet are
        // looked up, and the phones told again once they come: function critic round 22)
        askCovers(listOfNotNull(s.video?.takeIf { s.music || s.showVideo }) + s.upNext.take(40))
        o.put("g", JSONArray(if (NeonOs.active) guests.values.map { it.name }.distinct() else activeGuests()))
        if (NeonOs.active) _info.value?.let { i ->
            o.put("rule", when (i.skip) { SkipRule.Anyone -> "any"; SkipRule.TvOnly -> "tv" })
            if (i.paused) o.put("lock", true)
            // (the last round: one song more each, then it is over; those who have put theirs in)
            if (i.last) o.put("last", true)
            if (i.closing) o.put("cl", true)
            // (about when it has played out, and when the host has planned it for)
            if (i.last) YtPlayback.roundEnds()?.let { o.put("ends", it) }
            if (i.lastAt > 0L && !i.last) o.put("lastAt", i.lastAt)
            // (the host's sleep timer: guests were promised times past it, and then the music stood still
            // with no word why; party critic, 27 Dec)
            YtPlayback.sleep.value?.let { t ->
                val p = YtPlayback.playerOrNull
                val left = (p?.duration ?: 0L) - (p?.currentPosition ?: 0L)
                if (t.minutes > 0) { if (t.at > System.currentTimeMillis()) o.put("sl", t.at) }
                // (after this song: about when that is, on the minute, or every word to the phones was a new one;
                // after the album nobody can say, so no times are promised at all)
                else if (t.endOfSong) { if (left > 0L && p?.isPlaying == true) o.put("sl", (System.currentTimeMillis() + left) / 60_000L * 60_000L + 60_000L) }
                else o.put("sla", true)
            }
            if (YtPlayback.isPlaying()) timerStopped = false else if (timerStopped) o.put("slo", true)
            // (paused by someone: a guest's skip then would start it again)
            if (YtPlayback.pausedByHand()) o.put("hold", true)
            // (a match or a stream being watched: nobody's turn comes before it is let go of)
            if (s.video?.isLive == true && !s.songMode) o.put("live", true)
            // (nothing of anyone's waits: the TV picks, and the next song put in goes first)
            if (!i.last && s.songMode && s.video != null && s.repeat != YtRepeat.One && YtPlayback.queuedByHand().isEmpty()) o.put("tv", true)
            // (only a phone that scans the QR gets in: the page offers no link to pass on)
            if (i.scanOnly) o.put("so", true)
            // The page hides "Play next" while guests take turns, and offers to take back one's own songs
            if (i.turns) o.put("turns", true)
            if (i.guestPause) o.put("gp", true)
            // (the sound leaves at one level that nothing here can turn: the host's phone shows no volume)
            if ((app?.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager)?.isVolumeFixed == true) o.put("vf", true)
            o.put("unq", 1)
            // (and takes a whole list at once: "addall"; 2: its liked songs and those played lately too)
            o.put("all", 2)
            // (searches as one types, changes places between one's own songs, takes them all back; 2: the
            // host's phone has the guests, the queue, the sleep timer and the hour of the last round; 4: it
            // says what came of the host's words and of a whole list, and lets anyone skip their own song)
            // (5: it hears a guest who wants no more in the last round, and says again what a phone missed)
            o.put("v2", 5)
            // (when it was said: a phone that opens yesterday's kept word, the TV gone, has no party to wait for)
            o.put("ts", System.currentTimeMillis())
        }
        val text = o.toString()
        // The position moves every time; skip sending when nothing but that changed recently
        val key = text.replace(Regex("\"(p|at|ends|ts)\":\\d+"), "")
        if (!force && key == lastState && System.currentTimeMillis() - lastStateAt < 14_000) return
        lastState = key
        lastStateAt = System.currentTimeMillis()
        send("state", o, retained = true)
    }
    private var lastStateAt = 0L

    /** Songs whose covers were asked for the phones this party (each once). */
    private val coverAsked = java.util.Collections.synchronizedSet(HashSet<String>())

    private fun askCovers(songs: List<YtVideo>) {
        if (!NeonOs.active) return
        val want = songs.filter { CoverArt.wanted(it) && CoverArt.known(it) == null && coverAsked.add(it.id) }
        if (want.isEmpty()) return
        scope?.launch {
            var came = false
            // (one that found none is asked again on a later send: function critic round 23)
            want.forEach { if (runCatching { CoverArt.find(it) }.getOrNull() != null) came = true else coverAsked.remove(it.id) }
            if (came) publishState()
        }
    }

    /** The host's liked songs and playlists, for the phones' "Från TV:n" tab. */
    private suspend fun publishLibrary() {
        // (Neon Tokyo OS: the host keeps the library to themselves: an empty one goes out, and what
        // the phones had of it opens no longer)
        if (NeonOs.active && _info.value?.library == false) {
            libraryLists.forEach { lists.remove(it) }
            libraryLists.clear()
            likedOut = emptyList()
            val none = JSONObject().put("v", 1).put("hidden", true)
            lastLib = none
            send("lib", none, retained = true)
            return
        }
        // (Neon Tokyo OS: the songs this box has played lately, MusicListens, signed in or not: a
        // TV with no account still gives the phones something of its own to pick from)
        val again = if (NeonOs.active) MusicListens.all().take(40) else emptyList()
        if (YtEngine.account.value == null) {
            // (and the songs liked on this TV, as the phones' Liked songs: function critic round 17)
            val likedHere = if (NeonOs.active) MusicListens.liked().take(80) else emptyList()
            // (and the albums and playlists saved on this TV as its lists, their songs read from
            // YouTube Music when a phone opens one: function critic round 18 found none sent)
            val savedHere = if (NeonOs.active) MusicListens.saved().take(30) else emptyList()
            // (and the playlists made on this TV that hold songs, read from the TV itself: function
            // critic round 19)
            val ownHere = if (NeonOs.active) YtLocalLists.lists().mapNotNull { (k, n) ->
                val songs = YtLocalLists.items(k).filter { it.kind == YtVideo.Kind.Music }
                if (songs.isEmpty()) null else YtVideo(
                    id = "tv:$k", title = n, subtitle = osEn("På TV:n · ${songs.size} låtar", "On this TV · ${songs.size} songs"), channel = "",
                    channelId = null, thumb = songs.first().thumb, durationMs = 0, badge = null, watchedPercent = 0, isLive = false,
                    isUpcoming = false, isShorts = false, kind = YtVideo.Kind.Playlist, playlistId = null, playlistIndex = 0, raw = null
                )
            }.take(20) else emptyList()
            likedOut = likedHere
            if (again.isEmpty() && likedHere.isEmpty() && savedHere.isEmpty() && ownHere.isEmpty()) return
            val o = JSONObject().put("v", 1).put("again", JSONArray().apply { again.forEach { put(song(it)) } })
                .put("liked", JSONArray().apply { likedHere.forEach { put(song(it)) } })
                .put("lists", JSONArray().apply {
                    (ownHere + savedHere).forEach { pl ->
                        lists[pl.id] = pl
                        libraryLists += pl.id
                        put(JSONObject().put("id", pl.id).put("t", pl.title).put("th", pl.thumb ?: "").put("s", pl.subtitle.ifBlank { pl.channel }))
                    }
                })
            lastLib = o
            send("lib", o, retained = true)
            Log.i(TAG, "library: ${again.size} songs played lately, ${likedHere.size} liked here, ${savedHere.size} lists saved here, ${ownHere.size} made here, no account")
            return
        }
        // (Neon Tokyo OS: what this box has played is known now, the account's own takes YouTube a while:
        // a phone that came in first found nothing under From the TV; critic round 73)
        if (NeonOs.active && lastLib == null && again.isNotEmpty())
            send("lib", JSONObject().put("v", 1).put("again", JSONArray().apply { again.forEach { put(song(it)) } }), retained = true)
        val playlists = runCatching { withTimeoutOrNull(15_000) { YtEngine.playlists() } }.getOrNull()
        // The liked songs are a playlist of the account's own (YouTube Music's "Liked music", else
        // "Liked videos"); the music feed's first row is only a fallback, it is not always them
        val likedCard = likedPlaylist(playlists)
        // (Neon Tokyo OS: with no liked list found, none is sent: the music feed's first row went
        // to the phones as the liked songs; function critic round 26)
        val liked = likedCard?.let { c -> runCatching { withTimeoutOrNull(15_000) { YtEngine.open(c) } }.getOrNull() }
            ?: if (NeonOs.active) null else withTimeoutOrNull(15_000) { YtEngine.music().firstOrNull()?.firstOrNull() }
        val o = JSONObject().put("v", 1)
        if (again.isNotEmpty()) o.put("again", JSONArray().apply { again.forEach { put(song(it)) } })
        // (only music, as on the TV's music tab: an account with no "Liked music" has its liked videos
        // narrowed to the songs among them; Adrian, 24 Dec)
        // (the songs the music tab read from all the pages, where it has: function critic round 26)
        var fromList = false
        val likedSongs = liked?.items?.filter { it.playable }.orEmpty().let { all ->
            if (!NeonOs.active || (likedCard != null && com.lumera.app.youtube.HomeRows.isMusicLikes(likedCard))) all
            else com.lumera.app.youtube.HomeRows.likedSongsFor(com.lumera.app.youtube.HomeRows.accountKey()).takeIf { it.size >= all.count { v -> com.lumera.app.youtube.HomeRows.looksLikeMusic(v) } }?.also { fromList = true }
                ?: all.filter { com.lumera.app.youtube.HomeRows.looksLikeMusic(it) }
        }
        likedFromList = fromList
        likedOut = likedSongs.take(LIKED_SENT_MAX)
        // (Neon Tokyo OS: up to 200, and sent again as the music tab reads more: function critic round 27)
        likedNarrowed = NeonOs.active && !(likedCard != null && com.lumera.app.youtube.HomeRows.isMusicLikes(likedCard))
        likedSent = likedSongs.size
        likedSentKey = likedSongs.take(LIKED_SENT_MAX).map { it.id }.hashCode()
        likedSentAt = System.currentTimeMillis()
        o.put("liked", JSONArray().apply { likedSongs.take(if (NeonOs.active) LIKED_SENT_MAX else 80).forEach { put(song(it)) } })
        o.put("lists", JSONArray().apply {
            playlists?.items?.filterNot { it === likedCard }?.take(30)?.forEach { pl ->
                val id = pl.playlistId ?: pl.id
                lists[id] = pl
                libraryLists += id
                put(JSONObject().put("id", id).put("t", pl.title).put("th", pl.thumb ?: "").put("s", pl.subtitle))
            }
        })
        // (hidden while YouTube was asked for it: it stays home)
        if (NeonOs.active && _info.value?.library == false) return
        lastLib = o
        send("lib", o, retained = true)
    }

    /** Neon Tokyo OS: the lists in [lists] that are the host's own library, not found by a guest's search or link. */
    private val libraryLists = HashSet<String>()

    /** Neon Tokyo OS: the library last sent, for a broker that connects after it was made. */
    @Volatile private var lastLib: JSONObject? = null
    /** Neon Tokyo OS: the liked songs sent were narrowed from liked videos (the music tab reads more of them on). */
    @Volatile private var likedNarrowed = false
    @Volatile private var likedSent = 0
    @Volatile private var likedSentKey = 0
    /** Neon Tokyo OS: the liked songs sent were the music tab's own list (not the liked videos' row narrowed). */
    @Volatile private var likedFromList = false
    @Volatile private var likedSentAt = 0L
    /** Neon Tokyo OS: the playing item and whether it is liked, to see a like change here. */
    @Volatile private var likesSeen = -1
    @Volatile private var likeChangedAt = 0L
    private const val LIKED_SENT_MAX = 200
    /** The liked songs as the phones have them, for one of them to queue whole. */
    @Volatile private var likedOut: List<YtVideo> = emptyList()

    private val LIKED = Regex("liked music|gillad musik|gillade låtar|liked songs|liked videos|gillade videor|videor jag gillar", RegexOption.IGNORE_CASE)

    private fun likedPlaylist(playlists: YtRow?): YtVideo? {
        val list = playlists?.items.orEmpty()
        return list.firstOrNull { it.playlistId == "LM" || it.id == "LM" }
            ?: list.firstOrNull { (it.title.contains("music", true) || it.title.contains("musik", true)) && LIKED.containsMatchIn(it.title) }
            ?: list.firstOrNull { LIKED.containsMatchIn(it.title) }
            ?: list.firstOrNull { it.playlistId == "LL" || it.id == "LL" }
    }

    // ---- What the phones ask for ----

    /** [own]: a test's words, signed by nobody. */
    private suspend fun handle(m: JSONObject, own: Boolean = false) {
        val mid = m.optString("m")
        if (mid.isNotEmpty()) { if (seenMessages.containsKey(mid)) return; seenMessages[mid] = true }
        val g = m.optString("g").take(40)
        // (nor a name of the TV's own for the host: [HOST])
        if (g.isEmpty() || (NeonOs.active && g.any { it.isISOControl() })) return
        // Neon Tokyo OS: someone the host took out of the party is told so, and nothing more
        if (g in removed) { if (m.optString("op") == "hello") reply(g, JSONObject().put("op", "removed")); return }
        // (a goodbye from a phone not in is nobody leaving: it posted "X joined"; function critic round 43)
        if (NeonOs.active && m.optString("op") == "bye" && !guests.containsKey(g)) return
        // (the whole room heard two hundred and forty times in ten seconds and no more: made-up phones each
        // had thirty of their own, and a signature to look into; party critic, 27 Dec)
        // (only those not in: a guest's own thirty come after their signature, and nobody else can use up the room for them)
        if (NeonOs.active && !own && !guests.containsKey(g)) {
            val at = System.currentTimeMillis()
            while (room.isNotEmpty() && at - room.first() > 10_000) room.removeFirst()
            if (room.size >= ROOM_MOST) { if (room.size == ROOM_MOST) { room.addLast(at); Log.w("NeonYouTube", "party: too much is said at once, the room not heard for a moment") }; return }
            room.addLast(at)
        }
        val askedName = (if (NeonOs.active) PartyWords.clean(m.optString("n"), 24) else m.optString("n").trim().take(24)).ifEmpty { osEn("Gäst", "Guest") }
        // (a phone that signs is only itself: words in its name without its signature are someone
        // else's, and go no further; code critic round 57)
        if (NeonOs.active && !own) (guests[g]?.key ?: known[g]?.let { PartySign.key(it.spki) })?.let { key ->
            if (!PartySign.holds(key, PartySign.said { m.optString(it) }, m.optString("s"))) { Log.w("NeonYouTube", "party: ${m.optString("op").take(12)} in ${guests[g]?.name ?: "a guest"}'s name, not signed by their phone"); return }
            // (their own words, but said before: anyone in the room can keep them, and send them again once
            // the TV has started anew and forgotten which it has heard; code critic round 60)
            known[g]?.let { who ->
                val at = MessageTime.of(mid)
                if (MessageTime.stale(at, who.word)) {
                    Log.w("NeonYouTube", "party: ${m.optString("op").take(12)} from ${guests[g]?.name ?: "a guest"} is an old one, not heard again")
                    // (or an older page of the party still open on that phone: told what to do, once a minute)
                    val now = System.currentTimeMillis()
                    if (guests.containsKey(g) && now - who.told > 60_000L) { who.told = now; note(g, "oldpage", "Ladda om partysidan på mobilen", "Reload the party page on your phone") }
                    return
                }
                if (at > who.word) who.word = at
            }
        }
        // (a page gone wrong, or someone's script, that speaks without end is heard thirty times in ten
        // seconds and no more: counted once it is known to be that phone; party critic, 26 Dec)
        if (NeonOs.active && !own) {
            val at = System.currentTimeMillis()
            val q = said.getOrPut(g) { ArrayDeque() }
            while (q.isNotEmpty() && at - q.first() > 10_000) q.removeFirst()
            if (q.size >= SAID_MOST) { if (q.size == SAID_MOST) { q.addLast(at); Log.w("NeonYouTube", "party: ${guests[g]?.name ?: "a phone"} says too much at once, not heard for a moment") }; return }
            q.addLast(at)
            if (said.size > 200) said.keys.removeAll { it !in guests && it != g }
        }
        // (which ask this is about goes back with every answer to it)
        val which = JSONObject()
        if (NeonOs.active) {
            m.optString("a").take(16).takeIf { it.isNotEmpty() }?.let { which.put("a", it) }
            if (m.optString("op") == "add") m.optString("id").takeIf { ID.matches(it) }?.let { which.put("id", it) }
        }
        // (forty guests, and twelve new ones in ten seconds: anyone with the code could fill the list
        // with made-up phones; party critic, 26 Dec)
        if (NeonOs.active && !guests.containsKey(g)) {
            val nowMs = System.currentTimeMillis()
            while (arrivals.isNotEmpty() && nowMs - arrivals.first() > 10_000) arrivals.removeFirst()
            // (full: whoever came first of those who have put in nothing for five minutes gives up
            // their place; one who is really there has it back with their next word)
            if (guests.size >= GUESTS_MOST) {
                // (never one whose song waits: come back after the TV started anew, theirs were nobody's)
                val waiting = YtPlayback.state.value.let { s -> (s.upNext.take(s.queued).map { it.id } + listOfNotNull(s.video?.id)).mapNotNull { owner[it] }.toHashSet() }
                guests.entries.firstOrNull { (id, q) -> q.adds.isEmpty() && id !in hosts && id !in waiting && nowMs - q.came > 5 * 60_000L }?.let { guests.remove(it.key) }
            }
            if (guests.size >= GUESTS_MOST || arrivals.size >= NEW_AT_ONCE) {
                Log.i("NeonYouTube", "party: no room for $askedName, ${guests.size} guests and ${arrivals.size} new just now")
                // (told one of them every two seconds: a thousand answers to made-up phones drowned the real ones)
                if (nowMs - fullSaidAt < 2_000) return
                fullSaidAt = nowMs
                note(g, "full", "Det är fullt på partyt just nu", "The party is full right now", which)
                return
            }
            arrivals.addLast(nowMs)
        }
        val guest = guests.getOrPut(g) { val before = left.remove(g); Guest(askedName, 0, adds = before?.adds ?: ArrayDeque(), skips = before?.skips ?: ArrayDeque()).also { new -> if (NeonOs.active) known[g]?.let { new.spki = it.spki; new.key = PartySign.key(it.spki) } } }
        val isNew = guest.seen == 0L
        // (Neon Tokyo OS: two phones with one name, both "Guest" when left blank, told apart as
        // "Guest" and "Guest 2": their songs, turns and rows ran together; function critic round 41)
        val name = if (NeonOs.active) uniqueName(g, askedName, guest, isNew) else askedName
        if (NeonOs.active && name != askedName && name != guest.name) Log.i("NeonYouTube", "party: a second $askedName is $name here")
        // (Neon Tokyo OS: a guest whose name changed has it on the songs they queued too, and their
        // phone is told at once, whatever it asked: function critic round 43)
        val renamed = NeonOs.active && !isNew && guest.name.isNotBlank() && name != guest.name
        if (renamed) {
            YtPlayback.renameAdder(synchronized(owner) { owner.filterValues { it == g }.keys.toSet() }, name)
            if (m.optString("op") != "hello") reply(g, JSONObject().put("op", "welcome").put("n", name))
        }
        guest.name = name
        // (the first key a phone comes with is the one it is known by)
        if (NeonOs.active && guest.key == null && !own) m.optString("k").takeIf { it.isNotEmpty() }?.let { k ->
            PartySign.key(k)?.takeIf { PartySign.holds(it, PartySign.said { f -> m.optString(f) }, m.optString("s")) }?.let { guest.key = it; guest.spki = k; known[g] = Known(k, MessageTime.of(mid)); keepSoon() }
        }
        if (renamed) publishState(force = true)
        guest.seen = System.currentTimeMillis()
        lastActivityAt = guest.seen
        someoneAt = guest.seen
        // (the page's own hello, once a minute, says no language; one opened or come back to does)
        // (and anything asked for from a phone says someone is awake: "Still listening?" stood
        // unanswered over a party whose guests were adding songs; party critic, 26 Dec; a hello is
        // not: a page left open says one each time its line comes back)
        if (m.optString("op") != "hello" || m.has("l")) { actedAt = guest.seen; if (NeonOs.active && m.optString("op") != "bye" && m.optString("op") != "hello") YtNight.someone() }
        if (isNew) { event(osEn("$name är med", "$name joined")); publishState() }
        val ctx = app ?: return
        // (said just now: a guest who kept the host's words from another evening can't be them; code critic round 63)
        if (NeonOs.active && isNew && guest.spki.isNotEmpty() && g !in hosts && kotlin.math.abs(System.currentTimeMillis() - MessageTime.of(mid)) < 10 * 60_000L && ctx.getSharedPreferences("neon_party_rules", Context.MODE_PRIVATE).getString("hostKey", null) == guest.spki) {
            Log.i("NeonYouTube", "party: the host's phone from before")
            setHost(g, true)
        }
        when (m.optString("op")) {
            "hello" -> {
                // (the name the TV calls the phone by, so "Sara 2" is told it is: function critic round 42)
                reply(g, JSONObject().put("op", "welcome").apply { if (NeonOs.active) put("n", name).put("host", g in hosts)
                    // (opened, or come back to: what it missed, and which of the songs are this phone's)
                    if (NeonOs.active && m.has("l")) {
                        val s = YtPlayback.state.value
                        put("own", JSONArray((listOfNotNull(s.video) + s.upNext.take(s.queued)).map { it.id }.filter { owner[it] == g }.take(120)))
                        words[g]?.filter { System.currentTimeMillis() - it.optLong("wt") < WORDS_KEPT_MS }?.takeIf { it.isNotEmpty() }?.let { l -> put("w", JSONArray(l)) }
                    } })
                if (!isNew) publishState()
            }
            "bye" -> { guests.remove(g)?.let { if (NeonOs.active) left[g] = it }; hosts -= g; YtPlayback.partyForget(g, blendAgain = false); updateGuests(); publishState() }
            "add" -> {
                val id = m.optString("id")
                if (!ID.matches(id)) return
                if (!NeonOs.active) which.put("id", id)
                // (asked before and taken, only the answer was lost: it is told again, never put in twice)
                if (takenBefore(g, which)) return
                if (paused()) { note(g, "paused", "Värden har pausat nya låtar en stund", "The host paused adding songs for now", which); return }
                // (a song already there is told before the limit counts it: refused twice, a guest
                // used up their adds on songs that never went in; function critic round 7)
                val shown = if (NeonOs.active) offered[id] else null
                if (alreadyThere(g, id, which, shown?.first.orEmpty(), shown?.second.orEmpty())) return
                if (hadLast(g, which)) return
                if (!allow(guest)) { note(g, "slow", "Lugn, lugn! Vänta en stund innan du lägger till fler.", "Easy! Wait a little before adding more.", which); return }
                // (its length as the phone has it, so the turns can count a long one as two)
                val secs = if (NeonOs.active) m.optLong("d", 0L).takeIf { it in 1L..86_400L } ?: 0L else 0L
                val v = YtVideo.bare(id, if (NeonOs.active) PartyWords.clean(m.optString("t"), 200) else m.optString("t").take(200)).copy(channel = if (NeonOs.active) PartyWords.clean(m.optString("c"), 120) else m.optString("c").take(120), kind = YtVideo.Kind.Music, durationMs = secs * 1000L)
                // Neon Tokyo OS: the cover the phone was shown (YouTube Music's own, from the TV's
                // search answer) comes with the song, so the queue and the TV show the same square
                // (function critic round 6: the guest's song stood with no cover until a lookup)
                if (NeonOs.active) m.optString("th").takeIf { COVER.matches(it) }?.let { CoverArt.given(id, it) }
                if (NeonOs.active) { if (shown == null) unsure += id else unsure -= id }
                add(ctx, g, if (shown != null) v.copy(title = shown.first, channel = shown.second) else v, m.optBoolean("next"), name, which)
            }
            "link" -> {
                if (takenBefore(g, which)) return
                if (paused()) { note(g, "paused", "Värden har pausat nya låtar en stund", "The host paused adding songs for now", which); return }
                // (Neon Tokyo OS: a link to a song already there is told so before the limit counts it,
                // as a search's add is; function critic round 8)
                if (!NeonOs.active && !allow(guest)) { note(g, "slow", "Lugn, lugn! Vänta en stund innan du lägger till fler.", "Easy! Wait a little before adding more."); return }
                val url = m.optString("url").trim().take(500)
                // (Neon Tokyo OS: the TV looks a link up only so often for one phone, before any
                // network work: the add's own limit comes after the duplicate check; function critic
                // round 9 found a phone could make the TV fetch links without end)
                if (hadLast(g, which)) return
                if (NeonOs.active && !lookupAllowed(g)) { note(g, "slow", "Lugn, lugn! Vänta en stund innan du lägger till fler.", "Easy! Wait a little before adding more.", which); return }
                note(g, "looking", "Letar upp låten…", "Finding the song…", which.let { w -> JSONObject(w.toString()).put("busy", true) })
                val found = withContext(Dispatchers.IO) { runCatching { resolveLink(url) }.getOrElse { LinkResult.Missing } }
                // (the lookup takes its time: the party may be over by now, its guest gone, new songs
                // paused, or the guest's last song in by another link; code critic round 57)
                if (NeonOs.active) {
                    if (_info.value == null || !guests.containsKey(g) || takenBefore(g, which)) return
                    if (paused()) { note(g, "paused", "Värden har pausat nya låtar en stund", "The host paused adding songs for now", which); return }
                    if (hadLast(g, which)) return
                }
                when (found) {
                    is LinkResult.Song -> {
                        if (NeonOs.active) {
                            if (alreadyThere(g, found.video.id, which, found.video.title, found.video.channel)) return
                            // (an hour's mix is asked about on the phone first, as the same one found by a search is)
                            val v = found.video
                            if (v.durationMs > 600_000L && m.optBoolean("asks")) {
                                note(g, "long", "Den är ${v.durationMs / 60_000} minuter lång", "That one is ${v.durationMs / 60_000} minutes long",
                                    JSONObject(which.toString()).put("id", v.id).put("t", v.title.take(120)).put("c", v.channel.take(80)).put("d", v.durationMs / 1000))
                                return
                            }
                            if (!allow(guest)) { note(g, "slow", "Lugn, lugn! Vänta en stund innan du lägger till fler.", "Easy! Wait a little before adding more.", which); return }
                        }
                        add(ctx, g, found.video, m.optBoolean("next"), name, which)
                    }
                    // (a list of YouTube's opens on the phone as its songs, there to be added one by one
                    // or all: function critic round 46)
                    is LinkResult.AList -> {
                        val songs = songsIn(found.list)?.filter { it.playable }.orEmpty()
                        if (songs.isEmpty()) note(g, "missing", "Hittade ingen låt i länken", "No song found in that link", which)
                        else {
                            lists.remove(found.list.id); lists[found.list.id] = found.list
                            Log.i(TAG, "party: a list from $name's link, ${songs.size} songs")
                            reply(g, JSONObject(which.toString()).put("op", "list").put("id", found.list.id).put("t", found.list.title.ifBlank { osEn("Spellista", "Playlist") })
                                .put("items", JSONArray().apply { songs.take(100).forEach { put(song(it)) } }))
                        }
                    }
                    // (a list of Spotify's as YouTube Music's own songs, or the few a song's link may mean)
                    is LinkResult.Songs -> {
                        // (forty searches for one link: it counts as five of theirs)
                        if (!found.pick) synchronized(lookups) { lookups[g]?.let { q -> repeat(4) { q.addLast(System.currentTimeMillis()) } } }
                        ready.remove(found.id); ready[found.id] = found.songs
                        while (ready.size > 30) ready.remove(ready.keys.first())
                        lists.remove(found.id); lists[found.id] = YtVideo.bare(found.id, found.title).copy(kind = YtVideo.Kind.Playlist)
                        reply(g, JSONObject(which.toString()).put("op", "list").put("id", found.id).put("t", found.title).put("miss", found.missing).put("pick", found.pick).put("all", found.all).put("late", found.late)
                            .put("items", JSONArray().apply { found.songs.forEach { put(song(it)) } }))
                    }
                    LinkResult.NotASong -> note(g, "album", "Det är ett album eller en spellista. Dela en enskild låt.", "That's an album or a playlist. Share a single song.", which)
                    LinkResult.Live -> note(g, "live", "Det är en livesändning. Dela en låt.", "That\u2019s a live stream. Share a song.", which)
                    LinkResult.Busy -> note(g, "busylist", "TV:n letar redan upp en annan lista. Försök igen om en stund.", "The TV is looking up another list. Try again in a moment.", which)
                    LinkResult.Away -> note(g, "ytaway", "YouTube svarade inte, försök igen", "YouTube didn't answer, try again", which)
                    LinkResult.Missing -> note(g, "missing", "Hittade ingen låt i länken", "No song found in that link", which)
                }
            }
            "search" -> {
                val q = m.optString("q").trim().take(120)
                if (q.isEmpty()) return
                // (Neon Tokyo OS: words asked for lately, by any phone, are answered from here: the
                // room looks for the same songs, and one typing asks at every pause; party critic, 26 Dec)
                val typed = NeonOs.active && m.optBoolean("typed")
                if (NeonOs.active) searched[q.lowercase()]?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000L }?.let { (_, kept) ->
                    reply(g, JSONObject(kept.toString()).put("op", "results").put("r", m.optString("r")))
                    return
                }
                // (as one types: the songs alone, quick, on a count of its own)
                if (typed) {
                    // (and typed by anyone lately: critic round 73)
                    searched["~" + q.lowercase()]?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000L }?.let { (_, kept) ->
                        reply(g, JSONObject(kept.toString()).put("op", "results").put("r", m.optString("r")))
                        return
                    }
                    if (!typedAllowed(g)) { reply(g, JSONObject().put("op", "results").put("r", m.optString("r")).put("items", JSONArray()).put("slow", true)); return }
                    val hits = withTimeoutOrNull(5_000) { runCatching { YtMusicApi.searchKind(q, -1) }.getOrNull() }
                    val songs = hits.orEmpty().flatMap { it.items }.filter { it.playable && !it.isLive }.distinctBy { it.id }.take(12)
                    Log.i("NeonYouTube", "party typed \"$q\": ${songs.size} songs" + if (hits == null) ", no answer" else "")
                    val items = JSONArray().apply { songs.forEach { put(song(it)) } }
                    if (songs.isNotEmpty()) {
                        searched["~" + q.lowercase()] = System.currentTimeMillis() to JSONObject().put("items", items)
                        if (searched.size > 160) searched.keys.first().let { searched.remove(it) }
                    }
                    reply(g, JSONObject().put("op", "results").put("r", m.optString("r")).put("items", items).apply { if (hits == null) put("noanswer", true) })
                    return
                }
                // (Neon Tokyo OS: a phone searches only so often, as it looks links up: function
                // critic round 10 found a phone could keep the TV searching without end)
                if (NeonOs.active && !askAllowed(g)) { reply(g, JSONObject().put("op", "results").put("r", m.optString("r")).put("items", JSONArray()).put("slow", true)); return }
                // Neon Tokyo OS: songs first, as YouTube Music finds them (its own song names, singers and
                // covers), YouTube's videos only when it has too few
                // (both asked at once, the whole answer within about 10 s: one after the other they took up
                // to 20 s and the phone had given up; function critic round 12)
                // (neither answering is said as such, not as "no results": function critic round 13)
                var answered = !NeonOs.active
                // (Neon Tokyo OS: and YouTube Music's albums for the words, a few, each opened on the
                // phone as a list of its songs: function critic round 23 found songs alone)
                var albums = emptyList<YtVideo>()
                val (music, rows) = kotlinx.coroutines.coroutineScope {
                    // (signed in, YouTube's search runs as the host's account and lands in their search
                    // history: asked only when YouTube Music finds too few; function critic round 42)
                    val asHost = NeonOs.active && YtEngine.account.value != null
                    val yt = async(start = if (asHost) kotlinx.coroutines.CoroutineStart.LAZY else kotlinx.coroutines.CoroutineStart.DEFAULT) {
                        withTimeoutOrNull(if (asHost) 8_000 else 10_000) { runCatching { YtEngine.search(q).firstOrNull() }.getOrNull() }?.also { answered = true }.orEmpty()
                    }
                    // (and started anyway once YouTube Music has taken 4 s, so the two together stay well
                    // inside the phone's 20 s: function critic round 43)
                    val kick = if (asHost) launch { delay(4_000); yt.start() } else null
                    val muRows = if (NeonOs.active) withTimeoutOrNull(8_000) { runCatching { YtMusicApi.searchOrNull(q) }.getOrNull() }?.also { answered = true }.orEmpty() else emptyList()
                    kick?.cancel()
                    val mu = muRows.flatMap { it.items }.filter { it.kind == YtVideo.Kind.Music }.distinctBy { it.id }
                    albums = muRows.flatMap { it.items }.filter { it.kind == YtVideo.Kind.Playlist && YtMusicApi.pageOf(it) == YtMusicParse.Type.Album }.distinctBy { it.id }.take(4)
                    if (mu.size >= 6) { yt.cancel(); mu to emptyList<YtRow>() } else mu to yt.await()
                }
                val items = JSONArray()
                (music + rows.flatMap { it.items }.filter { it.playable && !it.isLive }).distinctBy { it.id }.take(24).forEach { items.put(song(it)) }
                val albumsOut = JSONArray()
                albums.forEach { a ->
                    // (kept for the phone's "list" ask, a few hundred at most over a party)
                    if (lists.size > 300) lists.keys.firstOrNull { it.startsWith("MPRE") }?.let { lists.remove(it) }
                    lists.remove(a.id); lists[a.id] = a
                    albumsOut.put(JSONObject().put("id", a.id).put("t", a.title).put("s", a.channel.ifBlank { a.subtitle }).apply { a.thumb?.let { put("th", it) } })
                }
                if (NeonOs.active) Log.i("NeonYouTube", "party search \"$q\": ${music.size} songs from YouTube Music, ${albums.size} albums${albums.firstOrNull()?.let { " (${it.id})" }.orEmpty()}" + if (!answered) ", YouTube didn't answer" else "")
                if (NeonOs.active && music.size >= 6) {
                    searched.remove(q.lowercase())
                    searched[q.lowercase()] = System.currentTimeMillis() to JSONObject().put("items", items).apply { if (albumsOut.length() > 0) put("albums", albumsOut) }
                    if (searched.size > 160) searched.keys.first().let { searched.remove(it) }
                }
                reply(g, JSONObject().put("op", "results").put("r", m.optString("r")).put("items", items).apply {
                    if (!answered && items.length() == 0) put("noanswer", true)
                    if (albumsOut.length() > 0) put("albums", albumsOut)
                })
            }
            "list" -> {
                // (a list the TV no longer knows, after a restart, is answered as no answer: the phone
                // waited out its own timeout before; function critic round 24)
                // ("gone", not "no answer": asking again can't bring it back; the phone says so and
                // reads the TV's library afresh; function critic round 25)
                val pl = lists[m.optString("id")] ?: run {
                    reply(g, JSONObject().put("op", "results").put("r", m.optString("r")).put("items", JSONArray()).put("gone", true))
                    if (NeonOs.active) lastLib?.let { send("lib", it, retained = true) }
                    return
                }
                if (NeonOs.active && !askAllowed(g)) { reply(g, JSONObject().put("op", "results").put("r", m.optString("r")).put("items", JSONArray()).put("slow", true)); return }
                // (10 s, inside the phone's 20: a list YouTube never sent is said as no answer, not as
                // an empty playlist; function critic round 12)
                // (a list saved on this TV has no card of YouTube's: its songs come from its YouTube Music page)
                val songs = songsIn(pl)
                val items = JSONArray()
                songs?.filter { it.playable }?.take(100)?.forEach { items.put(song(it)) }
                reply(g, JSONObject().put("op", "results").put("r", m.optString("r")).put("items", items).apply { if (songs == null) put("noanswer", true) })
            }
            "addall" -> {
                // Neon Tokyo OS: a whole album or playlist opened on the phone, its songs one after
                // another in the guest's own turns (function critic round 46: twelve presses)
                if (!NeonOs.active) return
                // (asked before: what came of it is told again, and nothing twice; still being read, it answers when it has been)
                val ask = which.optString("a").takeIf { it.isNotEmpty() }?.let { "$g $it" }
                ask?.let { takenLists[it] }?.let { told -> if (told.length() > 0) reply(g, told); return }
                if (paused()) { note(g, "paused", "Värden har pausat nya låtar en stund", "The host paused adding songs for now", which); return }
                // (the TV's own two, the liked songs and what was played lately, as the phones have them: "@liked", "@again")
                if (hadLast(g, which)) return
                // (the last round is one song each, never a list)
                if (lastRound()) { note(g, "lastone", "Sista rundan: en låt var", "Last round: one song each", which); return }
                val shared = _info.value?.library != false
                val ready = when (m.optString("id")) { "@liked" -> if (shared) likedOut else emptyList(); "@again" -> if (shared) MusicListens.all().take(40) else emptyList(); else -> null }
                if (ready != null && ready.isEmpty()) { note(g, "listgone", "Listan finns inte kvar på TV:n", "That list isn't on the TV any more", which); return }
                val pl = if (ready != null) null else lists[m.optString("id")] ?: run { note(g, "listgone", "Listan finns inte kvar på TV:n", "That list isn't on the TV any more", which); return }
                // (a list weighs as five songs of a guest's twenty-five in ten minutes)
                val nowMs = System.currentTimeMillis()
                while (guest.adds.isNotEmpty() && nowMs - guest.adds.first() > 600_000) guest.adds.removeFirst()
                if (guest.adds.size > 20) { note(g, "slow", "Lugn, lugn! Vänta en stund innan du lägger till fler.", "Easy! Wait a little before adding more.", which); return }
                repeat(5) { guest.adds.addLast(nowMs) }
                ask?.let { takenLists[it] = JSONObject() }
                val songs = (ready ?: songsIn(pl!!))?.filter { it.playable && !it.isLive && ID.matches(it.id) }?.distinctBy { it.id }
                // (YouTube's silence isn't the guest's doing)
                if (songs == null) { repeat(5) { guest.adds.remove(nowMs) }; ask?.let { takenLists.remove(it) }; note(g, "ytaway", "YouTube svarade inte, försök igen", "YouTube didn't answer, try again", which); return }
                if (_info.value == null || !guests.containsKey(g)) return
                if (paused()) { ask?.let { takenLists.remove(it) }; note(g, "paused", "Värden har pausat nya låtar en stund", "The host paused adding songs for now", which); return }
                // (called while the list was read: one song each is what there is now; code critics)
                if (lastRound()) { ask?.let { takenLists.remove(it) }; note(g, "lastone", "Sista rundan: en låt var", "Last round: one song each", which); return }
                val title = pl?.title ?: if (m.optString("id") == "@liked") osEn("Gillade låtar", "Liked songs") else osEn("Spelat på TV:n", "Played on the TV")
                addAll(ctx, g, songs.map { it.copy(kind = YtVideo.Kind.Music) }, name, title, which)
            }
            "unqueue" -> {
                // Neon Tokyo OS: a guest takes back a song of their own that hasn't played yet
                if (!NeonOs.active) return
                val id = m.optString("id")
                val s = YtPlayback.state.value
                val v = s.upNext.take(s.queued).firstOrNull { it.id == id }
                if (v == null || (owner[id] != g && g !in hosts)) { note(g, "notyours", "Bara den som lade till låten kan ta bort den", "Only whoever added a song can take it out"); return }
                YtPlayback.removeFromQueue(id)
                // (the host's phone takes out anyone's, and the one whose song it was hears so)
                if (owner[id] != g) songGone(v, "takenout", null)
                // (taken back in the last round, one may put another in its place)
                else lastGiven -= g
                owner.remove(id)
                reply(g, JSONObject().put("op", "note").put("k", "unqueued").put("text", osEn("Borttagen ur kön", "Taken out of the queue")).put("id", id))
                event(osEn("$name tog bort ${v.title.take(40)}", "$name removed ${v.title.take(40)}"))
                Log.i("NeonYouTube", "party unqueue by $name: $id")
                updateGuests()
                publishState(force = true)
            }
            "pause" -> {
                // Neon Tokyo OS: a guest pauses or plays the music, when the host lets guests; the
                // phone says which it wants, so two pressing at once don't undo each other
                if (!NeonOs.active || YtPlayback.state.value.video == null) return
                if (_info.value?.guestPause != true && g !in hosts) { note(g, "tvpause", "Bara TV:n pausar musiken på det här partyt", "Only the TV pauses the music at this party"); return }
                val forId = m.optString("id")
                if (forId.isNotEmpty() && forId != YtPlayback.state.value.video?.id) { note(g, "ended", "Den låten hade redan tagit slut", "That song had already ended"); return }
                // (once every few seconds for the whole party: a guest can't make the music stutter
                // by pressing on and off; function critic round 15)
                // (a press that changes nothing blocks no one: function critic round 16)
                val play = m.optBoolean("play")
                if (play == YtPlayback.isPlaying()) { publishState(force = true); return }
                val nowMs = System.currentTimeMillis()
                // (a video the host left behind Home stays there: a guest's Play brought it up over a film)
                if (NeonOs.active && play && (YtPlayback.behindHome() || YtPlayback.behindAnother(ctx))) { note(g, "behind", "TV:n visar något annat just nu", "The TV is showing something else right now"); publishState(force = true); return }
                if (nowMs - lastPauseAt < 3_000) { note(g, "slowpause", "Vänta ett ögonblick", "Wait a moment"); publishState(force = true); return }
                lastPauseAt = nowMs
                // (what the phone asked for, never a toggle: a press while the song was still
                // buffering after a seek flipped it the other way; function critic round 34)
                if (play) YtPlayback.resume("party") else YtPlayback.hold("party")
                event(if (play) osEn("$name startade musiken igen", "$name played the music") else osEn("$name pausade musiken", "$name paused the music"))
                Log.i("NeonYouTube", "party ${if (play) "play" else "pause"} by $name")
                publishState(force = true)
            }
            "skip" -> {
                if (YtPlayback.state.value.video == null) return
                // (Neon Tokyo OS: a skip for a song that has already ended skips nothing: sent as one
                // song ended, it skipped the next; function critic round 11)
                val forId = m.optString("id")
                // (and the guest hears so, not silence after the confirm: function critic round 12)
                if (NeonOs.active && forId.isNotEmpty() && forId != YtPlayback.state.value.video?.id) { Log.i(TAG, "party: a skip for $forId, which no longer plays"); note(g, "ended", "Den låten hade redan tagit slut", "That song had already ended"); return }
                // Neon Tokyo OS: with nothing after it, a skip has nowhere to go: said to the guest,
                // not told to every phone as done (critic round 5)
                if (NeonOs.active && YtPlayback.state.value.upNext.isEmpty()) { note(g, "nothingnext", "Inget i kön att hoppa till", "Nothing in the queue to skip to"); return }
                // Neon Tokyo OS: the host decides who skips: any guest at once, or only the TV
                val rule = if (NeonOs.active) _info.value?.skip ?: SkipRule.Anyone else SkipRule.Anyone
                // (one's own song may always be let go of)
                val own = NeonOs.active && YtPlayback.state.value.video?.let { owner[it.id] } == g
                if (rule == SkipRule.TvOnly && g !in hosts && !own) { note(g, "tvonly", "Bara TV:n hoppar över låtar på det här partyt", "Only the TV skips songs at this party"); return }
                // (paused by the host, a guest's skip started the music again: it waits as the pause does;
                // party critic, 26 Dec)
                if (NeonOs.active && g !in hosts && _info.value?.guestPause != true && YtPlayback.pausedByHand()) { note(g, "held", "Musiken är pausad från TV:n", "The music is paused at the TV"); return }
                // One skip per eight seconds for the whole party: two guests pressing at once skip one song, not two
                val now = System.currentTimeMillis()
                if (now - lastSkipAt < 8_000) { note(g, "skipped", "Någon hoppade precis över", "Someone just skipped"); return }
                // (three of the others' in ten minutes: one guest with a finger on Skip was the whole
                // party's taste; party critic, 26 Dec, round 4)
                // (somebody's song, that is: what the TV picked by itself is anyone's to pass over)
                if (NeonOs.active && g !in hosts && !own && YtPlayback.state.value.video?.let { owner[it.id] } != null) {
                    while (guest.skips.isNotEmpty() && now - guest.skips.first() > 600_000) guest.skips.removeFirst()
                    if (guest.skips.size >= SKIPS_MOST) { note(g, "skipsdone", "Du har hoppat över tre låtar, låt några spela klart", "You\u2019ve skipped three songs, let a few play"); return }
                    guest.skips.addLast(now)
                }
                lastSkipAt = now
                // (Neon Tokyo OS: which song, so the room knows what went: looks critic round 11)
                val gone = YtPlayback.state.value.let { st -> st.title.ifBlank { st.video?.title.orEmpty() } }.take(40)
                event(if (NeonOs.active && gone.isNotBlank()) osEn("$name hoppade över $gone", "$name skipped $gone") else osEn("$name hoppade över", "$name skipped"))
                Log.i("NeonYouTube", "party skip by $name")
                // (whoever's song it was hears who skipped it)
                if (NeonOs.active) YtPlayback.state.value.video?.let { v -> if (owner[v.id] != null && owner[v.id] != g) songGone(v, "skippedby", name) }
                // (skipped, so not put back round the queue with Repeat on: function critic round 12)
                YtPlayback.next(ctx, skipped = true)
                // (told at once: the next state waited for the new song to have opened; critic round 72)
                if (NeonOs.active) publishState(force = true)
            }
            "swap" -> {
                // Neon Tokyo OS: a guest's song goes before the one of theirs ahead of it: their own
                // two change places, nobody else's turn moves
                if (!NeonOs.active) return
                val s = YtPlayback.state.value
                val own = s.upNext.take(s.queued).filter { owner[it.id] == g }
                val at = own.indexOfFirst { it.id == m.optString("id") }
                if (at > 0 && YtPlayback.swapInQueue(own[at].id, own[at - 1].id)) Log.i("NeonYouTube", "party: $name put ${own[at].id} before ${own[at - 1].id}")
                publishState(force = true)
            }
            "done" -> {
                // Neon Tokyo OS: no more from this guest in the last round: the party needn't wait for them
                if (!NeonOs.active || !lastRound() || !passed.add(g)) return
                Log.i("NeonYouTube", "party: the last round, $name wants no more")
                keepSoon()
                // (the music had stopped, and only they were waited for)
                if (roundOpenUntil() == 0L && played.isNotEmpty() && nothingLeft()) { playedOut(); return }
                publishState(force = true)
            }
            "unqueueall" -> {
                // Neon Tokyo OS: all of a guest's own songs still to come, taken back at once
                if (!NeonOs.active) return
                val s = YtPlayback.state.value
                val own = s.upNext.take(s.queued).filter { owner[it.id] == g }
                // (those the last round set aside too, or they came back when it was called off)
                if (aside.removeAll { it.g == g }) keepSoon()
                if (own.isEmpty()) return
                own.forEach { YtPlayback.removeFromQueue(it.id); owner.remove(it.id) }
                lastGiven -= g
                note(g, "unqueuedall", "${own.size} låtar borttagna ur kön", "${own.size} songs taken out of the queue", JSONObject().put("n", own.size).put("ids", JSONArray(own.map { it.id })))
                event(osEn("$name tog bort sina låtar", "$name took their songs back"))
                Log.i("NeonYouTube", "party: $name took back ${own.size} songs")
                publishState(force = true)
            }
            "host" -> {
                // Neon Tokyo OS: the host's phone: the volume, adding songs open or not, the party's end
                if (!NeonOs.active) return
                if (g !in hosts) { note(g, "nothost", "Värden på TV:n styr det", "The host at the TV does that", which); reply(g, JSONObject().put("op", "host").put("on", false)); return }
                // (what it is about rides in `id`, one of the words the phone signs)
                val what = m.optString("id")
                when (m.optString("do")) {
                    "louder", "softer" -> {
                        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return
                        val music = android.media.AudioManager.STREAM_MUSIC
                        val up = m.optString("do") == "louder"
                        // (nothing here can turn it: the phone says whose remote does)
                        if (audio.isVolumeFixed) { reply(g, JSONObject().put("op", "vol").put("fixed", true)); return }
                        val was = audio.getStreamVolume(music)
                        audio.adjustStreamVolume(music, if (up) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER, android.media.AudioManager.FLAG_SHOW_UI)
                        val top = audio.getStreamMaxVolume(music).coerceAtLeast(1)
                        // (sound sent out at one level, the TV or the amplifier turning it: the box's own
                        // number stood at 100 however it was turned; party critic, 26 Dec)
                        if ((!up && was == top && audio.getStreamVolume(music) == was)) volumeElsewhere = true
                        else if (audio.getStreamVolume(music) != was) volumeElsewhere = false
                        reply(g, JSONObject().put("op", "vol").apply { if (volumeElsewhere) put("up", up) else put("v", audio.getStreamVolume(music) * 100 / top) })
                    }
                    "open" -> setAdding(Adding.Open)
                    "last" -> { setAdding(Adding.LastRound); event(osEn("Sista rundan: en låt var", "Last round: one song each")) }
                    "close" -> { setAdding(Adding.PlayOut); if (_info.value != null) event(osEn("Kön spelas ut, sen är det slut", "The queue plays out, then it\u2019s over")) }
                    "pause" -> setAdding(Adding.Paused)
                    // (the hour for the last round, one of those the TV's own sheet has)
                    "lastat" -> planLast(what.toLongOrNull()?.takeIf { it == 0L || it - System.currentTimeMillis() in 1L..9 * 3_600_000L } ?: return)
                    // (the timer the TV has: whoever runs the party may be the one who goes to bed)
                    "sleep" -> { YtPlayback.setSleep(what.toIntOrNull()?.takeIf { it in 5..180 }); tellRoom(g) }
                    "first" -> {
                        val s = YtPlayback.state.value
                        val at = s.upNext.take(s.queued).indexOfFirst { it.id == what }
                        // (started or taken out meanwhile: said, not told as done; code critic round 68)
                        if (at < 0) { note(g, "waitsnot", "Låten väntar inte i kön längre", "That song isn\u2019t waiting any more", which); return }
                        if (at > 0) {
                            YtPlayback.moveInQueue(what, -at)
                            event(osEn("$name satte ${s.upNext[at].title.take(40)} på tur", "$name put ${s.upNext[at].title.take(40)} next"))
                            Log.i("NeonYouTube", "party: $name put $what next, from place ${at + 1}")
                            publishState(force = true)
                        }
                    }
                    "remove" -> if (what in hosts) { note(g, "hosttoo", "Den gästen är också värd nu", "That guest runs the party too now", which); tellRoom(g); return } else if (what != g && guests.containsKey(what)) { Log.i("NeonYouTube", "party: ${guests[what]?.name} taken out from $name's phone"); removeGuest(what); tellRoom(g) }
                    "room" -> tellRoom(g)
                    "end" -> { Log.i("NeonYouTube", "party ended from $name's phone"); endSoftly() }
                }
                // (it is done, said so: a press lost on the way looked the same as one that landed)
                if (which.has("a")) reply(g, JSONObject(which.toString()).put("op", "did").put("do", m.optString("do")).put("id", what))
            }
        }
    }

    /** Neon Tokyo OS: the sound leaves the box at one level, the TV or the amplifier has the volume. */
    private var volumeElsewhere = false

    /** Neon Tokyo OS: the guests by their phones and the sleep timer, for a phone that runs the party. */
    private fun tellRoom(g: String) {
        updateGuests()
        reply(g, JSONObject().put("op", "room").put("sleep", YtPlayback.sleep.value?.let { if (it.at > 0L) it.at else if (it.endOfAlbum) -2L else -1L } ?: 0L).put("p", JSONArray().apply {
            _info.value?.people.orEmpty().forEach { p -> put(JSONObject().put("i", p.id).put("n", p.name).put("s", p.songs).apply { if (p.host) put("h", true); if (p.away) put("a", true) }) }
        }))
    }

    /** Neon Tokyo OS: the others' songs one guest skips in ten minutes. */
    private const val SKIPS_MOST = 3
    /** Neon Tokyo OS: words from one phone in ten seconds, at most. */
    private const val SAID_MOST = 30
    /** ... and from all of them together. */
    private const val ROOM_MOST = 240
    private val room = ArrayDeque<Long>()
    private var fullSaidAt = 0L
    /** Neon Tokyo OS: guests at one party, at most. */
    private const val GUESTS_MOST = 40
    /** And new ones within ten seconds: a whole room's phones say hello at once when the TV comes back. */
    private const val NEW_AT_ONCE = 24

    /** Neon Tokyo OS: an ask sent again whose first copy was taken: the phone is told what came of it (true). */
    private fun takenBefore(g: String, which: JSONObject): Boolean {
        val id = taken["$g ${which.optString("a").ifEmpty { return false }}"] ?: return false
        val s = YtPlayback.state.value
        val at = s.upNext.take(s.queued).indexOfFirst { it.id == id }
        val v = s.upNext.getOrNull(at) ?: s.video?.takeIf { it.id == id }
        // (pos: its place in the queue, 0 while it plays, -1 once it has)
        reply(g, JSONObject(which.toString()).put("op", "added").put("again", true).put("id", id).put("t", v?.title.orEmpty()).put("pos", if (at >= 0) at + 1 else if (v != null) 0 else -1))
        return true
    }

    /** Neon Tokyo OS: it is the last round and guest [g] has put their one song in: they are told so (true). */
    private fun hadLast(g: String, which: JSONObject? = null): Boolean {
        if (!lastRound()) return false
        if (_info.value?.closing == true) { note(g, "closing", "Inga fler låtar: kön spelas ut, sen är partyt slut", "No more songs: the queue plays out, then the party is over", which); return true }
        if (g !in lastGiven) return false
        Log.i("NeonYouTube", "party: the last round, ${guests[g]?.name} has had theirs")
        note(g, "lastdone", "Sista rundan: din låt ligger i kön", "Last round: your song is in the queue", which)
        return true
    }

    /** A note to one phone: [key] lets the page say it in its own language, the text is for older pages. */
    private fun note(g: String, key: String, sv: String, en: String, extra: JSONObject? = null) {
        val o = JSONObject().put("op", "note").put("k", key).put("text", osEn(sv, en))
        extra?.keys()?.forEach { o.put(it, extra.get(it)) }
        if (NeonOs.active && key in KEPT_WORDS && (o.has("id") || o.has("ids"))) {
            o.put("w", randomHex(6)).put("wt", System.currentTimeMillis())
            words.getOrPut(g) { ArrayDeque() }.let { l -> l.addLast(o); while (l.size > 10) l.removeFirst() }
            keepSoon()
        }
        reply(g, o)
    }

    /**
     * Neon Tokyo OS: what became of each guest's songs, by their phone, the last ten: a phone in a
     * pocket hears nothing, so it is told again as it is taken out (party critic, 27 Dec).
     */
    private val words = HashMap<String, ArrayDeque<JSONObject>>()
    private val KEPT_WORDS = setOf("skipped", "skippedby", "cantplay", "takenout", "other", "nottonight", "backin")
    private const val WORDS_KEPT_MS = 4 * 3_600_000L

    private fun paused() = NeonOs.active && _info.value?.paused == true

    /**
     * Neon Tokyo OS: the party's first song from a phone, behind a song that stood paused before
     * anyone came, or behind a radio stream that never ends: its turn never came, and the phone said
     * "next up" over a silent room (party critic, 26 Dec, round 4). A match on the screen is left alone.
     */
    private fun letIn(ctx: Context) {
        if (!NeonOs.active || YtPlayback.behindHome()) return
        val s = YtPlayback.state.value
        val on = s.video ?: return
        // (a film or a match that stood paused is left there too: it was thrown off by the first guest)
        if (s.queued == 0 || !s.songMode) return
        // (paused by hand while the party runs, a stream as well, it waits: for a speech, most often; code
        // critic round 68)
        val held = YtPlayback.pausedByHand()
        val endless = on.isLive
        if (endless && begun && held) { behind = on.id; return }
        if (!endless && (begun || !held)) return
        behind = null
        Log.i("NeonYouTube", "party: the first song is let in, ${if (endless) "past a stream" else "past what stood paused"}")
        begun = true
        YtPlayback.next(ctx, skipped = true)
    }

    private val ID = Regex("[A-Za-z0-9_-]{11}")

    private fun add(ctx: Context, g: String, v: YtVideo, next: Boolean, name: String, which: JSONObject = JSONObject()) {
        // Neon Tokyo OS: with "take turns" on, a guest's song waits behind one from each other
        // guest instead of after everything they queued before; "Play next" can't jump the turns
        // (the page hides it then, an older page may still ask)
        val turns = NeonOs.active && _info.value?.turns == true
        // (Neon Tokyo OS: a song already waiting, or playing, stays where it is and whose it is: a
        // second add moved it and named the second guest; function critic round 6)
        if (alreadyThere(g, v.id, which, if (v.id in unsure) "" else v.title, v.channel)) return
        // (a song already waiting stays its first guest's: a second phone adding it again can't take it over)
        if (NeonOs.active && YtPlayback.state.value.let { s -> s.upNext.take(s.queued).none { it.id == v.id } }) owner[v.id] = g
        if (turns && next) Log.i("NeonYouTube", "party: $name's play-next waits its turn")
        val at = if (turns) turnSlot(g, name) else null
        if (at != null) YtPlayback.enqueueAt(ctx, v, at, name) else YtPlayback.enqueue(ctx, v, next && !turns, name)
        if (lastRound()) { lastGiven += g; passed -= g }
        which.optString("a").takeIf { it.isNotEmpty() }?.let { taken["$g $it"] = v.id }
        letIn(ctx)
        val pos = YtPlayback.state.value.upNext.indexOfFirst { it.id == v.id } + 1
        reply(g, JSONObject(which.toString()).put("op", "added").put("id", v.id).put("t", v.title).put("pos", pos))
        event(osEn("$name la till ${v.title.take(40)}", "$name added ${v.title.take(40)}"))
        guests[g]?.let { updateGuests() }
        publishState()
        keepSoon()
    }

    /** Neon Tokyo OS: the lists a link of Spotify's became, by their id here. */
    private val ready = LinkedHashMap<String, List<YtVideo>>()

    /** Neon Tokyo OS: the lists' songs as last read, and one read under way shared by all who ask. */
    private val asking = java.util.concurrent.ConcurrentHashMap<String, YtVideo>()
    private val listsRead by lazy {
        com.lumera.app.os.OsAhead<String, List<YtVideo>>(CoroutineScope(SupervisorJob() + Dispatchers.Default), most = 30, forMs = 5 * 60_000L) { id ->
            val pl = asking.remove(id) ?: return@OsAhead null
            (if (pl.raw == null) runCatching { withTimeoutOrNull(10_000) { YtMusicApi.page(pl.id) } }.getOrNull()?.songs
            else runCatching { withTimeoutOrNull(10_000) { YtEngine.open(pl) } }.getOrNull()?.items)?.takeIf { it.isNotEmpty() }
        }
    }

    /** The songs in [pl], a list one of the phones was shown (null: YouTube sent no answer). */
    private suspend fun songsIn(pl: YtVideo): List<YtVideo>? =
        ready[pl.id] ?: if (pl.id.startsWith("tv:")) YtLocalLists.items(pl.id.removePrefix("tv:")).filter { it.kind == YtVideo.Kind.Music }
        // (one phone after another opens the same list, and then puts it in whole: read once in a while)
        else if (NeonOs.active) { asking[pl.id] = pl; listsRead.get(pl.id) }
        else if (pl.raw == null && NeonOs.active) runCatching { withTimeoutOrNull(10_000) { YtMusicApi.page(pl.id) } }.getOrNull()?.songs
        else runCatching { withTimeoutOrNull(10_000) { YtEngine.open(pl) } }.getOrNull()?.items

    /** Neon Tokyo OS: what each phone has put in from whole lists at this party: asked for more, the ones played since don't come round again. */
    private val given = HashMap<String, HashSet<String>>()

    /** How many songs of one list a guest puts in the queue at once. */
    private const val LIST_MOST = 25

    /** Neon Tokyo OS: guest [g]'s whole list in the queue, without those already there; each waits its turn when the guests take turns. */
    private fun addAll(ctx: Context, g: String, songs: List<YtVideo>, name: String, title: String, which: JSONObject = JSONObject()) {
        val ask = which.optString("a").takeIf { it.isNotEmpty() }?.let { "$g $it" }
        fun told(key: String, sv: String, en: String, extra: JSONObject) {
            note(g, key, sv, en, extra)
            ask?.let { takenLists[it] = JSONObject(extra.toString()).put("op", "note").put("k", key).put("text", osEn(sv, en)) }
        }
        val before = YtPlayback.state.value
        val there = (before.upNext.take(before.queued).map { it.id } + listOfNotNull(before.video?.id)).toHashSet()
        // (those already there first out, then the next twenty-five: asked again, a long list came to
        // nothing once its first ones were in; critics, round 47)
        // (nor what this phone put in before and has played: the list goes on where it was, and from
        // its top once all of it has been in)
        val had = given.getOrPut(g) { HashSet() }
        // (nor one that waits as another upload of itself; two of the list's own likewise)
        val names = (before.upNext.take(before.queued) + listOfNotNull(before.video)).filter { it.id !in unsure }.mapNotNull { CoverRules.songKey(it.title, it.channel) }.toHashSet()
        val out = songs.filter { it.id !in there && CoverRules.songKey(it.title, it.channel).let { k -> k == null || names.add(k) } }.let { l -> l.filter { it.id !in had }.ifEmpty { l } }
        val new = out.take(LIST_MOST)
        if (new.isEmpty()) { told("allthere", "Alla låtarna ligger redan i kön", "All of its songs are already in the queue", which); return }
        new.forEach { owner[it.id] = g; had += it.id }
        val turns = _info.value?.turns == true
        if (!YtPlayback.startAll(ctx, new, name)) new.forEach { v ->
            val at = if (turns) turnSlot(g, name) else null
            if (at != null) YtPlayback.enqueueAt(ctx, v, at, name) else YtPlayback.enqueue(ctx, v, next = false, by = name)
        }
        Log.i("NeonYouTube", "party: $name added ${new.size} songs from a list" + if (turns) ", in turns" else "")
        letIn(ctx)
        told("allin", "${new.size} låtar i kön", "${new.size} songs in the queue", JSONObject(which.toString()).put("n", new.size).put("left", out.size - new.size).put("ids", JSONArray(new.map { it.id })))
        event(osEn("$name la till ${new.size} låtar från ${title.take(32)}", "$name added ${if (new.size == 1) "1 song" else "${new.size} songs"} from ${title.take(32)}"))
        updateGuests()
        publishState(force = true)
        keepSoon()
    }

    /** Neon Tokyo OS: [id] already plays or waits in the queue: guest [g] is told so (true). */
    // (by its name too: found by a search and by its video's link it went in twice; party critic, 27 Dec)
    private fun alreadyThere(g: String, id: String, which: JSONObject = JSONObject(), title: String = "", channel: String = ""): Boolean {
        if (!NeonOs.active) return false
        val s = YtPlayback.state.value
        val key = if (title.isBlank()) null else CoverRules.songKey(title, channel)
        fun same(v: YtVideo): Boolean = v.id == id || (key != null && v.id !in unsure && CoverRules.songKey(v.title, v.channel)?.let { k -> k.first == key.first && (CoverRules.namesLead(k.second, key.second) || CoverRules.namesLead(key.second, k.second)) } == true)
        if (s.video?.let { same(it) } == true) { note(g, "playing", "Den spelas redan nu", "That one is playing now", JSONObject(which.toString()).put("id", id)); return true }
        val at = s.upNext.take(s.queued).indexOfFirst { same(it) }
        if (at >= 0) { note(g, "already", "Den ligger redan i kön, som nr ${at + 1}", "It's already in the queue, at #${at + 1}", JSONObject(which.toString()).put("pos", at + 1).put("id", id)); return true }
        return false
    }

    /** The host with the remote, as one of those who take turns. */
    private const val HOST = "\u0000host"

    /** Neon Tokyo OS: where the host's own song [id], put in with the remote, goes while the guests take turns (null: they don't, or nothing waits). */
    fun hostSlot(id: String): Int? {
        // (with nobody in there are no turns: it goes after the rest of what the host put on)
        if (_info.value?.turns != true || guests.isEmpty()) return null
        // (a guest's once, long since played: put in anew it is the host's own)
        if (YtPlayback.state.value.video?.id != id) owner.remove(id)
        return turnSlot(null, "", but = id)
    }

    /** Where guest [g]'s next song goes so the guests take turns (null: the host's own, with the remote): see [PartyTurns]. [but]: a song that waits already and is put in anew. */
    private fun turnSlot(g: String?, name: String, but: String? = null): Int? {
        val s = YtPlayback.state.value.let { s ->
            val at = if (but == null) -1 else s.upNext.take(s.queued).indexOfFirst { it.id == but }
            if (at < 0) s else s.copy(upNext = s.upNext.filterIndexed { i, _ -> i != at }, queued = s.queued - 1)
        }
        if (s.video == null) return null
        if (!NeonOs.active) return PartyTurns.slot(s.upNext.take(s.queued).map { ownedBy(s, it.id) }, ownerKey(g ?: return null, name))
        // (up to the last song someone put in: the rest of an album the TV plays is no one's turn, and the
        // phones had been told that their song goes first; code critic round 60)
        val hand = YtPlayback.queuedByHand().mapTo(HashSet()) { it.id }
        val waiting = s.upNext.take(s.queued).let { l -> l.take(l.indexOfLast { it.id in hand } + 1) }
        val queued = waiting.map { ownedBy(s, it.id) ?: HOST.takeIf { _ -> it.id in hand } }
        // (the guest whose song plays has had their first turn: they came before a guest who had
        // heard none of theirs; a long one counts as two; party critic, 26 Dec)
        return PartyTurns.slot(queued, g?.let { ownerKey(it, name) } ?: HOST, playing = ownedBy(s, s.video.id), weights = waiting.map { PartyTurns.weight(it.durationMs) }, playingWeight = PartyTurns.weight(s.video.durationMs))
    }

    /**
     * Who queued [videoId], as a key: the phone's id on the OS (see [owner]), the name otherwise
     * (and for a song queued before the OS kept ids). Null: the TV's own.
     */
    private fun ownedBy(s: YtNowPlaying, videoId: String): String? =
        if (NeonOs.active) owner[videoId] ?: s.addedBy[videoId]?.let { "n:$it" } else s.addedBy[videoId]

    private fun ownerKey(g: String, name: String): String = if (NeonOs.active) g else name

    /** Neon Tokyo OS: the name [asked] by phone [g], numbered when another guest in already has it; kept while it asks the same. */
    private fun uniqueName(g: String, asked: String, guest: Guest, isNew: Boolean): String {
        // (only guests seen in the last half hour or with a song still to come: a phone gone quiet
        // without a goodbye kept its name, so a newcomer was numbered for nobody; function critic
        // round 42; but five minutes freed the name of a phone in a pocket, and it came back
        // renamed with its songs under the old name; round 43)
        val cutoff = System.currentTimeMillis() - 30 * 60_000
        val withSongs = YtPlayback.state.value.let { st -> (st.upNext.map { it.id } + listOfNotNull(st.video?.id)).toHashSet() }
            .let { ids -> synchronized(owner) { owner.filterKeys { it in ids }.values.toHashSet() } }
        val taken = guests.filter { it.key != g && (it.value.seen >= cutoff || it.key in withSongs) }.values.map { it.name.lowercase() }.toHashSet()
        if (!isNew && guest.asked == asked && guest.name.isNotBlank() && guest.name.lowercase() !in taken) return guest.name
        guest.asked = asked
        if (asked.lowercase() !in taken) return asked
        var n = 2
        while ("$asked $n".lowercase() in taken) n++
        return "$asked $n"
    }

    /** Neon Tokyo OS: which phone queued [videoId] (its id), null for the TV's own or before the OS kept ids. */
    fun guestKeyOf(videoId: String): String? = if (NeonOs.active) owner[videoId] else null

    /** At most 25 songs per guest per ten minutes, so nobody floods the queue. */
    /** Neon Tokyo OS: links looked up for one phone: 30 in ten minutes, never two at once within 3 s. */
    private val lookups = HashMap<String, ArrayDeque<Long>>()

    private fun lookupAllowed(g: String): Boolean = synchronized(lookups) {
        val now = System.currentTimeMillis()
        val seen = lookups.getOrPut(g) { ArrayDeque() }
        while (seen.isNotEmpty() && now - seen.first() > 600_000) seen.removeFirst()
        if (seen.size >= 30 || (seen.isNotEmpty() && now - seen.last() < 3_000)) return@synchronized false
        seen.addLast(now)
        true
    }

    private val asks = HashMap<String, ArrayDeque<Long>>()

    /** A phone's searches and lists: 40 in ten minutes, a second and a half apart at the least. */
    /** When a guest last paused or played the music (Neon Tokyo OS). */
    private var lastPauseAt = 0L

    /** Neon Tokyo OS: what a phone's search found, by its words, for the next phone that asks the same (the oldest first). */
    private val searched = LinkedHashMap<String, Pair<Long, JSONObject>>()

    /** Neon Tokyo OS: a phone's searches as its owner types: 150 in ten minutes, 0.3 s apart at the least. */
    private val typing = HashMap<String, ArrayDeque<Long>>()
    private fun typedAllowed(g: String): Boolean {
        val now = System.currentTimeMillis()
        val seen = typing.getOrPut(g) { ArrayDeque() }
        while (seen.isNotEmpty() && now - seen.first() > 600_000) seen.removeFirst()
        if (seen.size >= 150 || (seen.isNotEmpty() && now - seen.last() < 200)) return false
        seen.addLast(now)
        return true
    }

    private fun askAllowed(g: String): Boolean = synchronized(asks) {
        val now = System.currentTimeMillis()
        val seen = asks.getOrPut(g) { ArrayDeque() }
        while (seen.isNotEmpty() && now - seen.first() > 600_000) seen.removeFirst()
        if (seen.size >= 40 || (seen.isNotEmpty() && now - seen.last() < 1_500)) return@synchronized false
        seen.addLast(now)
        true
    }

    private fun allow(g: Guest): Boolean {
        val now = System.currentTimeMillis()
        while (g.adds.isNotEmpty() && now - g.adds.first() > 600_000) g.adds.removeFirst()
        if (g.adds.size >= 25) return false
        g.adds.addLast(now)
        return true
    }

    private fun reply(g: String, o: JSONObject) = send("out/$g", o)

    private fun event(text: String) {
        _info.value = _info.value?.let { it.copy(lastEvent = text, recent = (listOf(text) + it.recent).take(4), lastEventAt = android.os.SystemClock.uptimeMillis()) }
        updateGuests()
    }

    private fun activeGuests(): List<String> {
        val cutoff = System.currentTimeMillis() - 5 * 60_000
        return guests.values.filter { it.seen > cutoff }.map { it.name }.distinct()
    }

    private fun updateGuests() {
        val s = YtPlayback.state.value
        // Songs that have played are forgotten here once the list grows
        if (owner.size > 120) owner.keys.retainAll(s.upNext.map { it.id }.toSet() + listOfNotNull(s.video?.id))
        val own = s.upNext.take(s.queued).mapNotNull { ownedBy(s, it.id) }.groupingBy { it }.eachCount()
        val cutoff = System.currentTimeMillis() - 5 * 60_000
        // (Neon Tokyo OS: a phone in a pocket says nothing for hours while its owner dances: they are
        // at the party until they say goodbye or an hour has gone with nothing of theirs to come;
        // they left the list after five minutes, their songs with nobody's name; party critic, 26 Dec)
        val here = guests.entries.filter { NeonOs.active || it.value.seen > cutoff }
        val people = here.map { (id, g) -> Person(id, g.name, own[ownerKey(id, g.name)] ?: 0, away = NeonOs.active && g.seen <= cutoff, host = id in hosts) }
        _info.value = _info.value?.copy(guests = if (NeonOs.active) people.map { it.name }.distinct() else activeGuests(), people = people)
    }

    private fun pruneGuests() {
        val cutoff = System.currentTimeMillis() - 60 * 60_000
        val waiting = if (NeonOs.active) YtPlayback.state.value.let { s -> (s.upNext.take(s.queued).map { it.id } + listOfNotNull(s.video?.id)).mapNotNull { owner[it] }.toHashSet() } else emptySet()
        guests.entries.removeAll { it.value.seen < cutoff && it.key !in waiting && it.key !in hosts }
        updateGuests()
    }

    // ---- Links from other apps ----

    private sealed interface LinkResult {
        data class Song(val video: YtVideo) : LinkResult
        /** A playlist or an album of YouTube's. */
        data class AList(val list: YtVideo) : LinkResult
        /**
         * A list of Spotify's by YouTube Music's own songs ([missing] of them not found, [late] not
         * answered in time, [all] in the whole list, of which the first forty are looked for);
         * [pick]: not a list, the songs a link may mean.
         */
        data class Songs(val id: String, val title: String, val songs: List<YtVideo>, val missing: Int, val pick: Boolean = false, val all: Int = 0, val late: Int = 0) : LinkResult
        data object NotASong : LinkResult
        /** A stream still going: it never ends, and nobody's turn would come after it. */
        data object Live : LinkResult
        data object Missing : LinkResult
        /** The TV looks another list up just now. */
        data object Busy : LinkResult
        /** YouTube Music answered none of it. */
        data object Away : LinkResult
    }

    /** A YouTube, YouTube Music or Spotify link to a song on YouTube. Runs off the main thread. */
    private suspend fun resolveLink(input: String): LinkResult {
        Regex("(?:v=|youtu\\.be/|shorts/|embed/|live/)([A-Za-z0-9_-]{11})").find(input)?.groupValues?.get(1)?.let { id ->
            val meta = runCatching { getJson("https://www.youtube.com/oembed?format=json&url=" + enc("https://www.youtube.com/watch?v=$id")) }.getOrNull()
            if (NeonOs.active) {
                // (one that YouTube names neither here nor there is gone, private or not a video: it went
                // into the queue with no name and failed when its turn came; and a stream still going
                // never ends; party critic, 26 Dec)
                val bare = YtVideo.bare(id)
                val told = withTimeoutOrNull(8_000) { YtEngine.metadata(bare) }
                val name = meta?.optString("title")?.takeIf { it.isNotBlank() } ?: told?.title?.takeIf { it.isNotBlank() } ?: return LinkResult.Missing
                if (told?.isLive == true) return LinkResult.Live
                val by = meta?.optString("author_name")?.takeIf { it.isNotBlank() } ?: told?.author.orEmpty()
                val long = withTimeoutOrNull(5_000) { runCatching { YtMusicApi.lengths(listOf(id))[id] }.getOrNull() } ?: 0L
                return LinkResult.Song(bare.copy(title = name, channel = by, kind = YtVideo.Kind.Music, durationMs = long))
            }
            return LinkResult.Song(YtVideo.bare(id, meta?.optString("title").orEmpty()).copy(channel = meta?.optString("author_name").orEmpty(), kind = YtVideo.Kind.Music))
        }
        // (only the lists anyone can open: never the host's own liked or watch later)
        if (NeonOs.active && Regex("^https?://(?:[a-z]+\\.)?youtube\\.com/", RegexOption.IGNORE_CASE).containsMatchIn(input))
            Regex("[?&]list=((?:PL|OLAK5uy_|RDCLAK5uy_)[A-Za-z0-9_-]{10,60})").find(input)?.groupValues?.get(1)?.let { id ->
                val page = withTimeoutOrNull(10_000) { runCatching { YtMusicApi.page("VL$id") }.getOrNull() } ?: return LinkResult.Missing
                return LinkResult.AList(YtVideo.bare("VL$id", page.title).copy(kind = YtVideo.Kind.Playlist))
            }
        // Short share links (spotify.link, spoti.fi) lead to the track page; its address names the track
        val link = PartyLinks.spotify(input) ?: return LinkResult.Missing
        val named = PartyLinks.named(link)
        if (named != null && named.first != "track") return spotifyList(named)
        val (at, html) = runCatching { PartyLinks.page(http, link) }.getOrNull() ?: return LinkResult.Missing
        // (a short link's page may only name the track's address: that page is read then)
        val page = if (PartyLinks.named(at) != null) at to html else {
            val told = Regex("https://open\\.spotify\\.com/(?:intl-[a-z]+/)?(?:track|album|playlist|artist|show|episode)/[A-Za-z0-9]+").find(html)?.value?.let { PartyLinks.spotify(it) } ?: return LinkResult.Missing
            PartyLinks.named(told)?.takeIf { it.first != "track" }?.let { return spotifyList(it) }
            runCatching { PartyLinks.page(http, told) }.getOrNull() ?: return LinkResult.Missing
        }
        PartyLinks.named(page.first).let { if (it?.first != "track") return if (it != null) spotifyList(it) else LinkResult.NotASong }
        val (song, artist) = spotifySong(page.second) ?: return LinkResult.Missing
        Log.i(TAG, "spotify -> $artist - $song")
        // (Neon Tokyo OS: YouTube Music's songs first, the record itself rather than a video of it:
        // function critic round 9 found Spotify links landing on live versions and covers)
        if (com.lumera.app.os.NeonOs.active) {
            val songs = withTimeoutOrNull(10_000) { runCatching { YtMusicApi.searchKind("$artist $song", -1) }.getOrNull() }.orEmpty()
                .flatMap { it.items }.filter { it.playable && !it.isLive }
            // (the one whose name holds the song's, else YouTube Music's first)
            val key = song.lowercase().substringBefore(" (").substringBefore(" - ").trim()
            // (and whose artist is the one asked for: a cover band's version went straight into the
            // queue; party critic, 26 Dec, round 4)
            val lead = CoverRules.lead(artist)
            val named4 = songs.filter { key.isNotEmpty() && it.title.lowercase().contains(key) }
            val pick = named4.firstOrNull { lead.isBlank() || CoverRules.namesLead(it.channel, lead) }
            // (none by that name: the phone is shown what came, rather than the first of them put in)
            if (pick == null && songs.isNotEmpty()) return LinkResult.Songs("sp:${PartyLinks.named(page.first)?.second}", "$artist · $song", (named4 + songs).distinctBy { it.id }.take(5), 0, pick = true)
            if (pick != null) {
                Log.i(TAG, "spotify: YouTube Music's song ${pick.id}")
                return LinkResult.Song(pick.copy(kind = YtVideo.Kind.Music))
            }
        }
        val rows = withTimeoutOrNull(12_000) { YtEngine.search("$artist $song").firstOrNull() }.orEmpty()
        val hits = rows.flatMap { it.items }.filter { it.playable && !it.isLive && !it.isShorts }
        val best = hits.firstOrNull { it.kind == YtVideo.Kind.Music } ?: hits.firstOrNull() ?: return LinkResult.Missing
        return LinkResult.Song(best.copy(kind = YtVideo.Kind.Music))
    }

    /**
     * Neon Tokyo OS: an album or a playlist of Spotify's: its songs' names and artists from the page
     * Spotify lets other sites show, each looked for on YouTube Music, the first forty of them. Most
     * guests have a playlist, not a song (party critic, 26 Dec, round 3).
     */
    private suspend fun spotifyList(named: Pair<String, String>): LinkResult {
        if (!NeonOs.active || named.first !in setOf("album", "playlist")) return LinkResult.NotASong
        // (the same playlist from another phone, or shared again, is answered from here; and one at a time)
        spotifyLists[named.second]?.let { return it }
        // (two guests with a playlist each, the first thing that happens at a party: the second waits
        // for the first, and was told to slow down; party critic, 26 Dec, round 4)
        var mine = false
        withTimeoutOrNull(18_000) { spotifyOne.lock(); mine = true }
        if (!mine) return LinkResult.Busy
        try { return spotifyLists[named.second] ?: spotifySongs(named) } finally { spotifyOne.unlock() }
    }
    private val spotifyOne = kotlinx.coroutines.sync.Mutex()
    private val spotifyLists = java.util.Collections.synchronizedMap(LinkedHashMap<String, LinkResult.Songs>())

    private suspend fun spotifySongs(named: Pair<String, String>): LinkResult {
        val list = PartyLinks.embed(named)?.let { url -> runCatching { PartyLinks.page(http, url, "Mozilla/5.0") }.getOrNull() }?.let { PartyLinks.songs(it.second) }
        if (list == null || list.second.isEmpty()) { Log.i("NeonYouTube", "spotify ${named.first}: no songs on its page"); return LinkResult.NotASong }
        val asked = list.second.take(SPOTIFY_MOST)
        val gate = kotlinx.coroutines.sync.Semaphore(4)
        // (what has come in twenty seconds is what there is: thirty were thrown away whole, and the phone
        // waits forty for the page and all; code critic round 63)
        val found = java.util.concurrent.atomic.AtomicReferenceArray<YtVideo?>(asked.size)
        // (which of them got an answer: one that got none isn't missing from YouTube Music)
        val heard = java.util.concurrent.atomic.AtomicIntegerArray(asked.size)
        withTimeoutOrNull(20_000) {
            kotlinx.coroutines.coroutineScope {
                asked.forEachIndexed { at, t ->
                    launch {
                        gate.acquire()
                        try {
                            val same = CoverRules.plainTitle(t.title)
                            val lead = CoverRules.lead(t.artist)
                            withTimeoutOrNull(8_000) { runCatching { YtMusicApi.searchKind("${t.artist} ${t.title}", -1) }.getOrNull() }?.also { heard.set(at, 1) }.orEmpty().flatMap { it.items }
                                .filter { it.playable && !it.isLive }.let { hits ->
                                    hits.firstOrNull { CoverRules.plainTitle(it.title) == same && CoverRules.namesLead(it.channel, lead) }
                                        ?: hits.firstOrNull { CoverRules.namesLead(it.channel, lead) && CoverRules.plainTitle(it.title).let { h -> h.isNotEmpty() && (h.startsWith(same) || same.startsWith(h)) } }
                                }?.let { found.set(at, it.copy(kind = YtVideo.Kind.Music)) }
                        } finally { gate.release() }
                    }
                }
            }
        }
        val late = asked.indices.count { heard.get(it) == 0 }
        val songs = asked.indices.mapNotNull { found.get(it) }.distinctBy { it.id }
        Log.i("NeonYouTube", "spotify ${named.first}: ${songs.size} of ${asked.size} songs on YouTube Music, ${list.second.size} in all, $late without an answer")
        if (songs.isEmpty()) return if (late == asked.size) LinkResult.Away else LinkResult.Missing
        val out = LinkResult.Songs("sp:${named.second}", list.first.ifBlank { osEn("Spellista", "Playlist") }, songs, asked.indices.count { heard.get(it) == 1 && found.get(it) == null }, all = list.second.size.let { if (it >= SPOTIFY_PAGE) -1 else it }, late = late)
        if (late == 0) synchronized(spotifyLists) { spotifyLists[named.second] = out; while (spotifyLists.size > 12) spotifyLists.remove(spotifyLists.keys.first()) }
        return out
    }
    private const val SPOTIFY_MOST = 40
    /** How many songs of a list Spotify's own player page names: a longer list's number isn't known (-1). */
    private const val SPOTIFY_PAGE = 100

    /** Song and artist from a Spotify track page, the way link previews read it. */
    private fun spotifySong(html: String): Pair<String, String>? {
        fun meta(name: String) = Regex("<meta[^>]+(?:property|name)=\"$name\"[^>]+content=\"([^\"]*)\"").find(html)?.groupValues?.get(1)?.let(::unescape)
        val title = Regex("<title>([^<]*)</title>").find(html)?.groupValues?.get(1)?.let(::unescape)
        // "Song - song and lyrics by Artist | Spotify"
        title?.let { Regex("^(.*?) - song(?: and lyrics)? by (.*?) \\| Spotify").find(it) }?.let { return it.groupValues[1] to it.groupValues[2] }
        val og = meta("og:title") ?: return null
        val desc = meta("og:description").orEmpty()
        // "Artist · Album · Song · 2021" or "Listen to Song on Spotify. Artist · Song · 2021."
        val artist = desc.substringAfter("Spotify. ", desc).split(" · ").firstOrNull().orEmpty()
        return og to artist
    }

    private fun getJson(url: String): JSONObject? =
        http.newCall(Request.Builder().url(url).build()).execute().use { r -> r.body?.string()?.let { JSONObject(it) } }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&#x27;", "'").replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
}

/**
 * AES-GCM with a key made from the room code, the same as the party page does with WebCrypto:
 * key = SHA-256("neon-party|" + code), message = 12-byte IV + ciphertext with its 16-byte tag.
 * The topic is the first 24 hex digits of SHA-256("neon-topic|" + code).
 */
internal class PartyCrypto private constructor(keyBytes: ByteArray, val topic: String) {
    constructor(code: String) : this(sha256("neon-party|$code"), hex(sha256("neon-topic|$code")).take(24))

    private val key = SecretKeySpec(keyBytes, "AES")
    private val rnd = SecureRandom()

    companion object {
        /** PBKDF2 rounds for the lobby: the phones use the same (web/party/party.js LOBBY_ROUNDS). */
        const val LOBBY_ROUNDS = 150_000

        /**
         * Neon Tokyo OS: the lobby a typed code knocks in. PBKDF2-SHA256 of the code (salt
         * "neon-lobby") gives 44 bytes: the first 32 are the key, the next 12 the topic.
         */
        fun lobby(code: String): PartyCrypto {
            val spec = javax.crypto.spec.PBEKeySpec(code.toCharArray(), "neon-lobby".toByteArray(Charsets.UTF_8), LOBBY_ROUNDS, 44 * 8)
            val bits = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return PartyCrypto(bits.copyOfRange(0, 32), hex(bits.copyOfRange(32, 44)))
        }

        private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
        private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    }

    fun encrypt(text: String): ByteArray {
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        return iv + c.doFinal(text.toByteArray(Charsets.UTF_8))
    }

    fun decrypt(bytes: ByteArray): String? {
        if (bytes.size < 29) return null
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        return String(c.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }
}

/**
 * Neon Tokyo OS: a party's songs take turns. Given who queued each song still to come (null: the
 * host, from the TV), a new song from [name] joins the first round in which [name] has no song
 * yet, at that round's end: ten songs from one guest wait behind one each from the others.
 */
internal object PartyTurns {
    /** A turn for each ten minutes begun: an hour's mix is six songs' worth of the room's evening (party critic, 26 Dec: it was two). */
    fun weight(durationMs: Long): Int = ((durationMs + TURN_MS - 1) / TURN_MS).toInt().coerceIn(1, 12)
    private const val TURN_MS = 10 * 60_000L

    /** [playing]: whose song plays now (null: the TV's own, which is nobody's turn): their first round is that one. */
    fun slot(queuedBy: List<String?>, name: String?, playing: String? = null, weights: List<Int> = emptyList(), playingWeight: Int = 1): Int {
        // The round each queued song is in: a guest's 1st song is round 0, their 2nd round 1...
        val seen = HashMap<String?, Int>()
        if (playing != null) seen[playing] = playingWeight
        val rounds = queuedBy.mapIndexed { i, by -> (seen[by] ?: 0).also { seen[by] = it + (weights.getOrNull(i) ?: 1) } }
        val mine = seen[name] ?: 0
        // Before the first song of a later round, or the second of someone who has had one since [name]'s
        // own last: adding as one's own song played had a guest wait for two of the one with thirty, all
        // night, and waiting until it had ended for none (party critic, 26 Dec, round 3)
        val since = HashSet<String?>()
        for (i in queuedBy.indexOfLast { it == name && name != null } + 1 until queuedBy.size) {
            if (rounds[i] > mine || (rounds[i] == mine && queuedBy[i] in since)) return i
            since += queuedBy[i]
        }
        return queuedBy.size
    }

    /** The songs queued by [queuedBy] dealt in turns, as if each were put in now in the order they stand: which goes first, second ... */
    fun deal(queuedBy: List<String?>, playing: String? = null, weights: List<Int> = emptyList(), playingWeight: Int = 1): List<Int> {
        val out = ArrayList<Int>()
        queuedBy.forEachIndexed { i, by -> out.add(slot(out.map { queuedBy[it] }, by, playing, out.map { weights.getOrNull(it) ?: 1 }, playingWeight), i) }
        return out
    }
}

/**
 * Neon Tokyo OS: when a phone said something, by its own clock, at the front of the message's id
 * ("m8x2k1p.a83hf"), which its signature covers. A word older than their newest one by more than ten
 * seconds is one said before (the two brokers may bring neighbours in another order).
 */
internal object MessageTime {
    fun of(id: String): Long = id.substringBefore('.', "").takeIf { it.length in 6..11 }?.toLongOrNull(36) ?: 0L
    fun stale(at: Long, newest: Long): Boolean = newest > 0L && at < newest - 10_000L
}

/**
 * Neon Tokyo OS: a name or a title as a phone sent it, fit for the wall: nothing that can't be seen
 * or that turns the line round, no towers of marks, one space at a time, and never cut in the
 * middle of a sign (party critic, 26 Dec, round 3).
 */
internal object PartyWords {
    fun clean(text: String, most: Int): String {
        val out = StringBuilder()
        var n = 0
        var i = 0
        var gap = false
        var marks = 0
        var sign = false
        while (i < text.length && n < most) {
            val c = text.codePointAt(i)
            i += Character.charCount(c)
            val type = Character.getType(c)
            if (c in BLANK || Character.isWhitespace(c) || Character.isSpaceChar(c)) { gap = out.isNotEmpty(); marks = 0; sign = false; continue }
            // (the joiner that makes one picture of two, a family or a flag, is kept inside one)
            // (one of them: two hundred thousand went by uncounted; code critic round 63)
            if (c == JOINER) { if (sign && i < text.length) { out.appendCodePoint(c); sign = false }; continue }
            if (type == Character.CONTROL.toInt() || type == Character.FORMAT.toInt() || type == Character.SURROGATE.toInt() || type == Character.PRIVATE_USE.toInt()) continue
            val mark = type == Character.NON_SPACING_MARK.toInt() || type == Character.ENCLOSING_MARK.toInt()
            if (mark && (out.isEmpty() || gap || ++marks > 2)) continue
            if (gap) { out.append(' '); n++; gap = false; if (n >= most) break }
            if (!mark) { marks = 0; n++; sign = type == Character.OTHER_SYMBOL.toInt() || type == Character.MODIFIER_SYMBOL.toInt() }
            out.appendCodePoint(c)
        }
        // (a picture cut before its other half)
        while (out.isNotEmpty() && (out.last().code == JOINER || out.last() == ' ')) out.setLength(out.length - 1)
        return out.toString()
    }
    private const val JOINER = 0x200D
    /** Letters by their kind, and nothing to see: they made a name that was nobody's. */
    private val BLANK = setOf(0x115F, 0x1160, 0x2800, 0x3164, 0xFFA0)
}

/** Neon Tokyo OS: the whole hours a party's last round can be planned for. */
internal object PartyPlan {
    /** The next eight, the first at least twenty minutes off: at seven the latest was one o'clock. Every half hour for the first three: half past one was not to be had. */
    fun hours(now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): List<Long> {
        val at = java.time.Instant.ofEpochMilli(now + 20 * 60_000L).atZone(zone)
        val hour = at.truncatedTo(java.time.temporal.ChronoUnit.HOURS)
        val first = if (at.minute < 30) hour.plusMinutes(30) else hour.plusHours(1)
        val half = (0L until 6L).map { first.plusMinutes(it * 30) }
        // (then the whole hours, to the eighth from now)
        val whole = generateSequence(half.last().truncatedTo(java.time.temporal.ChronoUnit.HOURS).plusHours(1)) { it.plusHours(1) }.takeWhile { it < at.plusHours(8) }.toList()
        return (half + whole).map { it.toInstant().toEpochMilli() }
    }

    /** The one after [at] (0: none yet), then none again. */
    fun next(at: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Long = hours(now, zone).firstOrNull { it > at } ?: 0L
}

/** Neon Tokyo OS: how many of a night's [songs] each guest picked ([who], by the songs' ids), the most first, those with as many by their names. */
internal fun partyTally(songs: List<String>, who: Map<String, String>): List<Pair<String, Int>> =
    songs.mapNotNull { who[it]?.ifBlank { null } }.groupingBy { it }.eachCount().toList().sortedWith(compareBy({ -it.second }, { it.first.lowercase() }))

/**
 * Neon Tokyo OS: when a night began and how long it was, from when each song came on and its length. Not
 * to when the room was closed, hours after the last of them; and of a room left open from one evening to
 * the next, the last evening's beginning, with no length said (its songs are both evenings').
 */
internal fun partySpan(songs: List<Pair<Long, Long>>, now: Long): Pair<Long, Long> {
    val known = songs.filter { it.first in 1..now }.sortedBy { it.first }
    val last = known.lastOrNull() ?: return 0L to 0L
    var i = known.lastIndex
    while (i > 0 && known[i].first - known[i - 1].first < 4 * 3_600_000L) i--
    val began = known[i].first
    val end = minOf(now, last.first + last.second.coerceIn(0L, 20 * 60_000L))
    return began to (if (i == 0 && known.size == songs.size) end - began else 0L)
}

/** Neon Tokyo OS: "14 songs in 58 min", "31 songs in 2 h 10 min" (to the nearest ten from an hour on); its songs alone when its length isn't known. */
internal fun partyLength(songs: Int, long: Long): String {
    val min = (long + 30_000L) / 60_000L
    if (min < 5) return "$songs songs"
    if (min < 60) return "$songs songs in $min min"
    val tens = (min + 5) / 10
    return "$songs songs in ${tens / 6} h" + if (tens % 6 > 0) " ${tens % 6 * 10} min" else ""
}

/** Neon Tokyo OS: "14 songs played. Moa, Erik and 2 more added theirs." */
internal fun partyOverLine(songs: Int, by: List<String>): String = "$songs songs played." + when (by.size) {
    0 -> ""
    1 -> " ${by[0]} added some of them."
    2 -> " ${by[0]} and ${by[1]} added theirs."
    3 -> " ${by[0]}, ${by[1]} and ${by[2]} added theirs."
    else -> " ${by[0]}, ${by[1]} and ${by.size - 2} more added theirs."
}
