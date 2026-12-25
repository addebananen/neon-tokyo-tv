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
        val lastEventAt: Long = 0L
    ) {
        /** KX742M as KX7-42M, easier to read out loud. */
        val pretty: String get() = code.take(3) + "-" + code.drop(3)
        val shortUrl: String get() = PAGE.removePrefix("https://").trimEnd('/')
    }

    private val _info = MutableStateFlow<Info?>(null)
    val info: StateFlow<Info?> = _info.asStateFlow()

    /** Neon Tokyo OS: who may skip a song from a phone: any guest at once, or only the TV. (No votes: Adrian 2026-12-22.) */
    enum class SkipRule { Anyone, TvOnly }

    /** A guest seen in the last five minutes, with the songs of theirs still to come. */
    data class Person(val id: String, val name: String, val songs: Int)

    private val removed = HashSet<String>()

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

    private class Guest(var name: String, var seen: Long, val adds: ArrayDeque<Long> = ArrayDeque(), var asked: String = "")
    private val guests = LinkedHashMap<String, Guest>()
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
        OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).followRedirects(true).build()
    }

    fun start(context: Context): Info? {
        _info.value?.let { return it }
        if (NeonOs.active) YtPlayback.partyChanged()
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
            scanOnly = sec != null && rules.getBoolean("scan", false)
        )
        _info.value = info
        lastActivityAt = System.currentTimeMillis()
        someoneAt = lastActivityAt
        actedAt = lastActivityAt
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        // A random client id: public brokers can list who is connected, and the room code must not show there
        clients = BROKERS.map { uri -> connect(uri, "nt-" + randomHex(8)) }
        s.launch { YtPlayback.state.collectLatest { delay(300); watchPlayer(); publishState() } }
        // (Neon Tokyo OS: what the party hears, each song once it has played a while, so the night
        // can be kept as a playlist when it ends)
        _over.value = null
        played.clear()
        playedBy.clear()
        if (NeonOs.active) heardBefore(ctx, code)
        if (NeonOs.active) s.launch {
            YtPlayback.state.map { it.video?.id to it.songMode }.distinctUntilChanged().collectLatest { (id, song) ->
                if (id == null || !song) return@collectLatest
                delay(PLAYED_AFTER_MS)
                val now = YtPlayback.state.value
                val v = now.video?.takeIf { it.id == id } ?: return@collectLatest
                if (played.none { it.id == id }) played += v
                now.addedBy[id]?.takeIf { it.isNotBlank() }?.let { playedBy += it }
                keepHeard(ctx, code)
            }
        }
        // (Neon Tokyo OS: a playlist of the TV's own changed: to the phones at once)
        if (NeonOs.active) s.launch { YtLocalLists.changes.collectLatest { delay(600); publishState() } }
        s.launch {
            while (isActive) {
                delay(15_000)
                watchPlayer()
                pruneGuests()
                publishState()
                keepRoom(ctx)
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
    data class Over(val songs: List<YtVideo>, val by: List<String>)

    private const val PLAYED_AFTER_MS = 20_000L
    /** Fewer songs than this and there is no night to keep. */
    private const val WORTH_KEEPING = 3
    private val played = ArrayList<YtVideo>()
    private val playedBy = LinkedHashSet<String>()
    private val _over = MutableStateFlow<Over?>(null)
    val over: StateFlow<Over?> = _over.asStateFlow()
    fun overSeen() { _over.value = null }

    /** The songs this room heard before the app was started again: a night is one night (function critic round 44). */
    private fun heardBefore(ctx: Context, room: String) {
        val p = ctx.getSharedPreferences("neon_party", Context.MODE_PRIVATE)
        if (p.getString("heardIn", null) != room) return
        runCatching {
            JSONObject(p.getString("heard", null) ?: return).let { o ->
                o.getJSONArray("s").let { a -> for (i in 0 until a.length()) KeptPages.fromJson(a.getJSONObject(i))?.let { played += it } }
                o.getJSONArray("by").let { a -> for (i in 0 until a.length()) playedBy += a.getString(i) }
            }
        }.onFailure { Log.w("NeonYouTube", "party: the songs heard before could not be read", it) }
    }

    private fun keepHeard(ctx: Context, room: String) {
        val o = JSONObject().put("s", org.json.JSONArray().apply { played.takeLast(200).forEach { put(KeptPages.toJson(it)) } }).put("by", org.json.JSONArray().apply { playedBy.forEach { put(it) } })
        ctx.getSharedPreferences("neon_party", Context.MODE_PRIVATE).edit().putString("heardIn", room).putString("heard", o.toString()).apply()
    }

    /** For CI: the songs to come counted as played, so a walk of a minute has a night to keep. */
    fun heardForTest() { YtPlayback.state.value.let { s -> (listOfNotNull(s.video) + s.upNext.take(6)).forEach { v -> if (played.none { it.id == v.id }) played += v }; playedBy += s.addedBy.values.filter { it.isNotBlank() } } }

    /** The party ended by the host from its sheet: what it heard is offered as a playlist there. */
    fun endByHost() {
        val heard = if (NeonOs.active && played.size >= WORTH_KEEPING) Over(played.toList(), playedBy.toList()) else null
        stop()
        _over.value = heard
        Log.i("NeonYouTube", "party over: ${heard?.songs?.size ?: 0} songs to keep")
    }

    fun stop() {
        if (NeonOs.active) YtPlayback.partyChanged()
        watched?.removeListener(playerWatch)
        watched = null
        val c = clients
        clients = emptyList()
        // Clears the room on the brokers so phones see it has ended
        c.forEach { client ->
            runCatching {
                if (client.isConnected) {
                    publishRaw(client, "$base/state", encrypt(JSONObject().put("v", 1).put("ended", true)), retained = true)
                    publishRaw(client, "$base/lib", ByteArray(0), retained = true)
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
    fun setPaused(paused: Boolean) {
        _info.value = _info.value?.copy(paused = paused)
        Log.i("NeonYouTube", "party adding ${if (paused) "paused" else "open"}")
        publishState(force = true)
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
        // (the phones hear it at once: their Play next and the turns line follow it)
        publishState(force = true)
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
        val theirs = YtPlayback.state.value.let { s -> s.upNext.take(s.queued).filter { ownedBy(s, it.id) == ownerKey(id, g.name) } }
        theirs.forEach { YtPlayback.removeFromQueue(it.id); owner.remove(it.id) }
        reply(id, JSONObject().put("op", "removed"))
        YtPlayback.partyForget(id, blendAgain = true)
        event(osEn("${g.name} är inte med längre", "${g.name} left the party"))
        Log.i("NeonYouTube", "party removed ${g.name} and ${theirs.size} songs")
        publishState(force = true)
    }

    /** A fresh room code: everyone on the old one is out, and the new one shows on the TV. */
    fun newCode(context: Context): Info? {
        Log.i("NeonYouTube", "party new code")
        stop()
        return start(context)
    }

    /**
     * Neon Tokyo OS, for CI: a phone's message as if it came over the brokers ("op" plus a guest
     * id "g" and name "n"), so the TV's side of a party can be shot without phones.
     */
    fun asIfFromPhone(json: String) {
        val m = runCatching { JSONObject(json) }.getOrNull() ?: return
        if (!m.has("m")) m.put("m", randomHex(6))
        scope?.launch { if (m.optString("op") == "knock") knock(m) else handle(m) }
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
        val name = m.optString("n").trim().take(24).ifEmpty { "Guest" }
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
            Log.i("NeonYouTube", "party closed after ${(now - minOf(someoneAt, actedAt)) / 3_600_000L} quiet hours")
            stop()
            return
        }
        ctx.getSharedPreferences("neon_party", Context.MODE_PRIVATE).edit().putLong("made", now).apply()
    }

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
                scope?.launch { updateOnline(); publishState(); if (reconnect) publishLibrary() else if (NeonOs.active) lastLib?.let { send("lib", it, retained = true) } }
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

    private fun song(v: YtVideo, by: String? = null, title: String = v.title, channel: String = v.channel) = JSONObject()
        .put("id", v.id).put("t", title).put("c", channel)
        .apply {
            if (v.durationMs > 0) put("d", v.durationMs / 1000)
            if (!by.isNullOrBlank()) put("by", by)
            // Neon Tokyo OS: the song's own square cover when the TV knows it (the page falls back to the video's still)
            if (NeonOs.active) CoverArt.known(v)?.let { put("th", it) }
        }

    private var lastState = ""

    /** [MusicListens.version] when the phones last got the TV's songs played lately. */
    private var againSent = -1
    /** [YtLocalLists.changes] when the phones last got the TV's own playlists (function critic round 20). */
    private var listsSent = -1

    private fun publishState(force: Boolean = false) {
        if (_info.value == null || clients.none { it.isConnected }) return
        // (Neon Tokyo OS: a song the box kept while the party plays goes to the phones' From the
        // TV tab too; with no account that list is all the tab has, and it is cheap to send)
        // (and a playlist of the TV's own changed while the party plays: sent again, signed out)
        val listsNow = YtLocalLists.changes.value
        if (NeonOs.active && YtEngine.account.value == null && listsSent >= 0 && listsSent != listsNow) {
            listsSent = listsNow
            againSent = MusicListens.version
            scope?.launch { publishLibrary() }
        } else if (listsSent < 0) listsSent = listsNow
        // (signed in, the liked songs the music tab read on since: sent again, at most every 5 s)
        // (on any change, an unlike too, not only when more came: function critic round 28)
        if (NeonOs.active && likedNarrowed && YtEngine.account.value != null && System.currentTimeMillis() - likedSentAt > 5_000) {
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
        if (NeonOs.active && !likedNarrowed && YtEngine.account.value != null) {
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
        if (NeonOs.active && againSent != MusicListens.version) {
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
                .put("pl", p?.isPlaying == true)
                .put("at", System.currentTimeMillis()))
        }
        val q = JSONArray()
        s.upNext.take(40).forEachIndexed { i, v -> q.put(song(v, s.addedBy[v.id]).apply { if (i < s.queued) put("m", 1) }) }
        o.put("q", q)
        // (Neon Tokyo OS: the songs on the phones' screen whose covers the TV doesn't know yet are
        // looked up, and the phones told again once they come: function critic round 22)
        askCovers(listOfNotNull(s.video?.takeIf { s.music || s.showVideo }) + s.upNext.take(40))
        o.put("g", JSONArray(activeGuests()))
        if (NeonOs.active) _info.value?.let { i ->
            o.put("rule", when (i.skip) { SkipRule.Anyone -> "any"; SkipRule.TvOnly -> "tv" })
            if (i.paused) o.put("lock", true)
            // The page hides "Play next" while guests take turns, and offers to take back one's own songs
            if (i.turns) o.put("turns", true)
            if (i.guestPause) o.put("gp", true)
            o.put("unq", 1)
            // (and takes a whole list at once: "addall"; 2: its liked songs and those played lately too)
            o.put("all", 2)
        }
        val text = o.toString()
        // The position moves every time; skip sending when nothing but that changed recently
        val key = text.replace(Regex("\"(p|at)\":\\d+"), "")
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
                        put(JSONObject().put("id", pl.id).put("t", pl.title).put("th", pl.thumb ?: "").put("s", pl.subtitle.ifBlank { pl.channel }))
                    }
                })
            lastLib = o
            send("lib", o, retained = true)
            Log.i(TAG, "library: ${again.size} songs played lately, ${likedHere.size} liked here, ${savedHere.size} lists saved here, ${ownHere.size} made here, no account")
            return
        }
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
                put(JSONObject().put("id", id).put("t", pl.title).put("th", pl.thumb ?: "").put("s", pl.subtitle))
            }
        })
        lastLib = o
        send("lib", o, retained = true)
    }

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

    private suspend fun handle(m: JSONObject) {
        val mid = m.optString("m")
        if (mid.isNotEmpty()) { if (seenMessages.containsKey(mid)) return; seenMessages[mid] = true }
        val g = m.optString("g").take(40)
        if (g.isEmpty()) return
        // Neon Tokyo OS: someone the host took out of the party is told so, and nothing more
        if (g in removed) { if (m.optString("op") == "hello") reply(g, JSONObject().put("op", "removed")); return }
        // (a goodbye from a phone not in is nobody leaving: it posted "X joined"; function critic round 43)
        if (NeonOs.active && m.optString("op") == "bye" && !guests.containsKey(g)) return
        val askedName = m.optString("n").trim().take(24).ifEmpty { osEn("Gäst", "Guest") }
        val guest = guests.getOrPut(g) { Guest(askedName, 0) }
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
        if (renamed) publishState(force = true)
        guest.seen = System.currentTimeMillis()
        lastActivityAt = guest.seen
        someoneAt = guest.seen
        // (the page's own hello, once a minute, says no language; one opened or come back to does)
        if (m.optString("op") != "hello" || m.has("l")) actedAt = guest.seen
        if (isNew) { event(osEn("$name är med", "$name joined")); publishState() }
        val ctx = app ?: return
        when (m.optString("op")) {
            "hello" -> {
                // (the name the TV calls the phone by, so "Sara 2" is told it is: function critic round 42)
                reply(g, JSONObject().put("op", "welcome").apply { if (NeonOs.active) put("n", name) })
                if (!isNew) publishState()
            }
            "bye" -> { guests.remove(g); YtPlayback.partyForget(g, blendAgain = false); updateGuests(); publishState() }
            "add" -> {
                val id = m.optString("id")
                if (!ID.matches(id)) return
                if (paused()) { note(g, "paused", "Värden har pausat nya låtar en stund", "The host paused adding songs for now"); return }
                // (a song already there is told before the limit counts it: refused twice, a guest
                // used up their adds on songs that never went in; function critic round 7)
                if (alreadyThere(g, id)) return
                if (!allow(guest)) { note(g, "slow", "Lugn, lugn! Vänta en stund innan du lägger till fler.", "Easy! Wait a little before adding more."); return }
                val v = YtVideo.bare(id, m.optString("t").take(200)).copy(channel = m.optString("c").take(120), kind = YtVideo.Kind.Music)
                // Neon Tokyo OS: the cover the phone was shown (YouTube Music's own, from the TV's
                // search answer) comes with the song, so the queue and the TV show the same square
                // (function critic round 6: the guest's song stood with no cover until a lookup)
                if (NeonOs.active) m.optString("th").takeIf { COVER.matches(it) }?.let { CoverArt.given(id, it) }
                add(ctx, g, v, m.optBoolean("next"), name)
            }
            "link" -> {
                if (paused()) { note(g, "paused", "Värden har pausat nya låtar en stund", "The host paused adding songs for now"); return }
                // (Neon Tokyo OS: a link to a song already there is told so before the limit counts it,
                // as a search's add is; function critic round 8)
                if (!NeonOs.active && !allow(guest)) { note(g, "slow", "Lugn, lugn! Vänta en stund innan du lägger till fler.", "Easy! Wait a little before adding more."); return }
                val url = m.optString("url").trim().take(500)
                // (Neon Tokyo OS: the TV looks a link up only so often for one phone, before any
                // network work: the add's own limit comes after the duplicate check; function critic
                // round 9 found a phone could make the TV fetch links without end)
                if (NeonOs.active && !lookupAllowed(g)) { note(g, "slow", "Lugn, lugn! Vänta en stund innan du lägger till fler.", "Easy! Wait a little before adding more."); return }
                reply(g, JSONObject().put("op", "note").put("k", "looking").put("text", osEn("Letar upp låten…", "Finding the song…")).put("busy", true))
                when (val found = withContext(Dispatchers.IO) { runCatching { resolveLink(url) }.getOrElse { LinkResult.Missing } }) {
                    is LinkResult.Song -> {
                        if (NeonOs.active) {
                            if (alreadyThere(g, found.video.id)) return
                            if (!allow(guest)) { note(g, "slow", "Lugn, lugn! Vänta en stund innan du lägger till fler.", "Easy! Wait a little before adding more."); return }
                        }
                        add(ctx, g, found.video, m.optBoolean("next"), name)
                    }
                    // (a list of YouTube's opens on the phone as its songs, there to be added one by one
                    // or all: function critic round 46)
                    is LinkResult.AList -> {
                        val songs = songsIn(found.list)?.filter { it.playable }.orEmpty()
                        if (songs.isEmpty()) note(g, "missing", "Hittade ingen låt i länken", "No song found in that link")
                        else {
                            lists.remove(found.list.id); lists[found.list.id] = found.list
                            Log.i(TAG, "party: a list from $name's link, ${songs.size} songs")
                            reply(g, JSONObject().put("op", "list").put("id", found.list.id).put("t", found.list.title.ifBlank { osEn("Spellista", "Playlist") })
                                .put("items", JSONArray().apply { songs.take(100).forEach { put(song(it)) } }))
                        }
                    }
                    LinkResult.NotASong -> note(g, "album", "Det är ett album eller en spellista. Dela en enskild låt.", "That's an album or a playlist. Share a single song.")
                    LinkResult.Missing -> note(g, "missing", "Hittade ingen låt i länken", "No song found in that link")
                }
            }
            "search" -> {
                val q = m.optString("q").trim().take(120)
                if (q.isEmpty()) return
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
                if (paused()) { note(g, "paused", "Värden har pausat nya låtar en stund", "The host paused adding songs for now"); return }
                // (the TV's own two, the liked songs and what was played lately, as the phones have them: "@liked", "@again")
                val ready = when (m.optString("id")) { "@liked" -> likedOut; "@again" -> MusicListens.all().take(40); else -> null }
                val pl = if (ready != null) null else lists[m.optString("id")] ?: run { note(g, "listgone", "Listan finns inte kvar på TV:n", "That list isn't on the TV any more"); return }
                // (a list weighs as five songs of a guest's twenty-five in ten minutes)
                val nowMs = System.currentTimeMillis()
                while (guest.adds.isNotEmpty() && nowMs - guest.adds.first() > 600_000) guest.adds.removeFirst()
                if (guest.adds.size > 20) { note(g, "slow", "Lugn, lugn! Vänta en stund innan du lägger till fler.", "Easy! Wait a little before adding more."); return }
                repeat(5) { guest.adds.addLast(nowMs) }
                val songs = (ready ?: songsIn(pl!!))?.filter { it.playable && !it.isLive && ID.matches(it.id) }?.distinctBy { it.id }
                // (YouTube's silence isn't the guest's doing)
                if (songs == null) { repeat(5) { guest.adds.remove(nowMs) }; note(g, "ytaway", "YouTube svarade inte, försök igen", "YouTube didn't answer, try again"); return }
                if (_info.value == null || !guests.containsKey(g)) return
                if (paused()) { note(g, "paused", "Värden har pausat nya låtar en stund", "The host paused adding songs for now"); return }
                val title = pl?.title ?: if (m.optString("id") == "@liked") osEn("Gillade låtar", "Liked songs") else osEn("Spelat på TV:n", "Played on the TV")
                addAll(ctx, g, songs.map { it.copy(kind = YtVideo.Kind.Music) }, name, title)
            }
            "unqueue" -> {
                // Neon Tokyo OS: a guest takes back a song of their own that hasn't played yet
                if (!NeonOs.active) return
                val id = m.optString("id")
                val s = YtPlayback.state.value
                val v = s.upNext.take(s.queued).firstOrNull { it.id == id }
                if (v == null || owner[id] != g) { note(g, "notyours", "Bara den som lade till låten kan ta bort den", "Only whoever added a song can take it out"); return }
                YtPlayback.removeFromQueue(id)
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
                if (_info.value?.guestPause != true) { note(g, "tvpause", "Bara TV:n pausar musiken på det här partyt", "Only the TV pauses the music at this party"); return }
                val forId = m.optString("id")
                if (forId.isNotEmpty() && forId != YtPlayback.state.value.video?.id) { note(g, "ended", "Den låten hade redan tagit slut", "That song had already ended"); return }
                // (once every few seconds for the whole party: a guest can't make the music stutter
                // by pressing on and off; function critic round 15)
                // (a press that changes nothing blocks no one: function critic round 16)
                val play = m.optBoolean("play")
                if (play == YtPlayback.isPlaying()) { publishState(force = true); return }
                val nowMs = System.currentTimeMillis()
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
                if (rule == SkipRule.TvOnly) { note(g, "tvonly", "Bara TV:n hoppar över låtar på det här partyt", "Only the TV skips songs at this party"); return }
                // One skip per eight seconds for the whole party: two guests pressing at once skip one song, not two
                val now = System.currentTimeMillis()
                if (now - lastSkipAt < 8_000) { note(g, "skipped", "Någon hoppade precis över", "Someone just skipped"); return }
                lastSkipAt = now
                // (Neon Tokyo OS: which song, so the room knows what went: looks critic round 11)
                val gone = YtPlayback.state.value.let { st -> st.title.ifBlank { st.video?.title.orEmpty() } }.take(40)
                event(if (NeonOs.active && gone.isNotBlank()) osEn("$name hoppade över $gone", "$name skipped $gone") else osEn("$name hoppade över", "$name skipped"))
                Log.i("NeonYouTube", "party skip by $name")
                // (skipped, so not put back round the queue with Repeat on: function critic round 12)
                YtPlayback.next(ctx, skipped = true)
            }
        }
    }

    /** A note to one phone: [key] lets the page say it in its own language, the text is for older pages. */
    private fun note(g: String, key: String, sv: String, en: String, extra: JSONObject? = null) {
        val o = JSONObject().put("op", "note").put("k", key).put("text", osEn(sv, en))
        extra?.keys()?.forEach { o.put(it, extra.get(it)) }
        reply(g, o)
    }

    private fun paused() = NeonOs.active && _info.value?.paused == true

    private val ID = Regex("[A-Za-z0-9_-]{11}")

    private fun add(ctx: Context, g: String, v: YtVideo, next: Boolean, name: String) {
        // Neon Tokyo OS: with "take turns" on, a guest's song waits behind one from each other
        // guest instead of after everything they queued before; "Play next" can't jump the turns
        // (the page hides it then, an older page may still ask)
        val turns = NeonOs.active && _info.value?.turns == true
        // (Neon Tokyo OS: a song already waiting, or playing, stays where it is and whose it is: a
        // second add moved it and named the second guest; function critic round 6)
        if (alreadyThere(g, v.id)) return
        // (a song already waiting stays its first guest's: a second phone adding it again can't take it over)
        if (NeonOs.active && YtPlayback.state.value.let { s -> s.upNext.take(s.queued).none { it.id == v.id } }) owner[v.id] = g
        if (turns && next) Log.i("NeonYouTube", "party: $name's play-next waits its turn")
        val at = if (turns) turnSlot(g, name) else null
        if (at != null) YtPlayback.enqueueAt(ctx, v, at, name) else YtPlayback.enqueue(ctx, v, next && !turns, name)
        val pos = YtPlayback.state.value.upNext.indexOfFirst { it.id == v.id } + 1
        reply(g, JSONObject().put("op", "added").put("id", v.id).put("t", v.title).put("pos", pos))
        event(osEn("$name la till ${v.title.take(40)}", "$name added ${v.title.take(40)}"))
        guests[g]?.let { updateGuests() }
        publishState()
    }

    /** The songs in [pl], a list one of the phones was shown (null: YouTube sent no answer). */
    private suspend fun songsIn(pl: YtVideo): List<YtVideo>? =
        if (pl.id.startsWith("tv:")) YtLocalLists.items(pl.id.removePrefix("tv:")).filter { it.kind == YtVideo.Kind.Music }
        else if (pl.raw == null && NeonOs.active) runCatching { withTimeoutOrNull(10_000) { YtMusicApi.page(pl.id) } }.getOrNull()?.songs
        else runCatching { withTimeoutOrNull(10_000) { YtEngine.open(pl) } }.getOrNull()?.items

    /** Neon Tokyo OS: what each phone has put in from whole lists at this party: asked for more, the ones played since don't come round again. */
    private val given = HashMap<String, HashSet<String>>()

    /** How many songs of one list a guest puts in the queue at once. */
    private const val LIST_MOST = 25

    /** Neon Tokyo OS: guest [g]'s whole list in the queue, without those already there; each waits its turn when the guests take turns. */
    private fun addAll(ctx: Context, g: String, songs: List<YtVideo>, name: String, title: String) {
        val before = YtPlayback.state.value
        val there = (before.upNext.take(before.queued).map { it.id } + listOfNotNull(before.video?.id)).toHashSet()
        // (those already there first out, then the next twenty-five: asked again, a long list came to
        // nothing once its first ones were in; critics, round 47)
        // (nor what this phone put in before and has played: the list goes on where it was, and from
        // its top once all of it has been in)
        val had = given.getOrPut(g) { HashSet() }
        val out = songs.filter { it.id !in there }.let { l -> l.filter { it.id !in had }.ifEmpty { l } }
        val new = out.take(LIST_MOST)
        if (new.isEmpty()) { note(g, "allthere", "Alla låtarna ligger redan i kön", "All of its songs are already in the queue"); return }
        new.forEach { owner[it.id] = g; had += it.id }
        val turns = _info.value?.turns == true
        if (!YtPlayback.startAll(ctx, new, name)) new.forEach { v ->
            val at = if (turns) turnSlot(g, name) else null
            if (at != null) YtPlayback.enqueueAt(ctx, v, at, name) else YtPlayback.enqueue(ctx, v, next = false, by = name)
        }
        Log.i("NeonYouTube", "party: $name added ${new.size} songs from a list" + if (turns) ", in turns" else "")
        note(g, "allin", "${new.size} låtar i kön", "${new.size} songs in the queue", JSONObject().put("n", new.size).put("left", out.size - new.size).put("ids", JSONArray(new.map { it.id })))
        event(osEn("$name la till ${new.size} låtar från ${title.take(32)}", "$name added ${if (new.size == 1) "1 song" else "${new.size} songs"} from ${title.take(32)}"))
        updateGuests()
        publishState(force = true)
    }

    /** Neon Tokyo OS: [id] already plays or waits in the queue: guest [g] is told so (true). */
    private fun alreadyThere(g: String, id: String): Boolean {
        if (!NeonOs.active) return false
        val s = YtPlayback.state.value
        if (s.video?.id == id) { note(g, "playing", "Den spelas redan nu", "That one is playing now", JSONObject().put("id", id)); return true }
        val at = s.upNext.take(s.queued).indexOfFirst { it.id == id }
        if (at >= 0) { note(g, "already", "Den ligger redan i kön, som nr ${at + 1}", "It's already in the queue, at #${at + 1}", JSONObject().put("pos", at + 1).put("id", id)); return true }
        return false
    }

    /** Where guest [g]'s next song goes so the guests take turns: see [PartyTurns]. */
    private fun turnSlot(g: String, name: String): Int? {
        val s = YtPlayback.state.value
        if (s.video == null) return null
        val queued = s.upNext.take(s.queued).map { ownedBy(s, it.id) }
        return PartyTurns.slot(queued, ownerKey(g, name))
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
        val people = guests.entries.filter { it.value.seen > cutoff }.map { (id, g) -> Person(id, g.name, own[ownerKey(id, g.name)] ?: 0) }
        _info.value = _info.value?.copy(guests = activeGuests(), people = people)
    }

    private fun pruneGuests() {
        val cutoff = System.currentTimeMillis() - 60 * 60_000
        guests.entries.removeAll { it.value.seen < cutoff }
        updateGuests()
    }

    // ---- Links from other apps ----

    private sealed interface LinkResult {
        data class Song(val video: YtVideo) : LinkResult
        /** A playlist or an album of YouTube's. */
        data class AList(val list: YtVideo) : LinkResult
        data object NotASong : LinkResult
        data object Missing : LinkResult
    }

    /** A YouTube, YouTube Music or Spotify link to a song on YouTube. Runs off the main thread. */
    private suspend fun resolveLink(input: String): LinkResult {
        Regex("(?:v=|youtu\\.be/|shorts/|embed/|live/)([A-Za-z0-9_-]{11})").find(input)?.groupValues?.get(1)?.let { id ->
            val meta = runCatching { getJson("https://www.youtube.com/oembed?format=json&url=" + enc("https://www.youtube.com/watch?v=$id")) }.getOrNull()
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
        if (named != null && named.first != "track") return LinkResult.NotASong
        val (at, html) = runCatching { PartyLinks.page(http, link) }.getOrNull() ?: return LinkResult.Missing
        // (a short link's page may only name the track's address: that page is read then)
        val page = if (PartyLinks.named(at) != null) at to html else {
            val told = Regex("https://open\\.spotify\\.com/(?:intl-[a-z]+/)?(?:track|album|playlist|artist|show|episode)/[A-Za-z0-9]+").find(html)?.value?.let { PartyLinks.spotify(it) } ?: return LinkResult.Missing
            if (PartyLinks.named(told)?.first != "track") return LinkResult.NotASong
            runCatching { PartyLinks.page(http, told) }.getOrNull() ?: return LinkResult.Missing
        }
        if (PartyLinks.named(page.first)?.first != "track") return LinkResult.NotASong
        val (song, artist) = spotifySong(page.second) ?: return LinkResult.Missing
        Log.i(TAG, "spotify -> $artist - $song")
        // (Neon Tokyo OS: YouTube Music's songs first, the record itself rather than a video of it:
        // function critic round 9 found Spotify links landing on live versions and covers)
        if (com.lumera.app.os.NeonOs.active) {
            val songs = withTimeoutOrNull(10_000) { runCatching { YtMusicApi.searchKind("$artist $song", -1) }.getOrNull() }.orEmpty()
                .flatMap { it.items }.filter { it.playable && !it.isLive }
            // (the one whose name holds the song's, else YouTube Music's first)
            val key = song.lowercase().substringBefore(" (").substringBefore(" - ").trim()
            val pick = songs.firstOrNull { key.isNotEmpty() && it.title.lowercase().contains(key) } ?: songs.firstOrNull()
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
    fun slot(queuedBy: List<String?>, name: String): Int {
        // The round each queued song is in: a guest's 1st song is round 0, their 2nd round 1...
        val seen = HashMap<String?, Int>()
        val rounds = queuedBy.map { by -> (seen[by] ?: 0).also { seen[by] = it + 1 } }
        val mine = seen[name] ?: 0
        // Before the first song of a later round
        val later = rounds.indexOfFirst { it > mine }
        return if (later < 0) queuedBy.size else later
    }
}

/** Neon Tokyo OS: "14 songs played. Moa, Erik and 2 more added theirs." */
internal fun partyOverLine(songs: Int, by: List<String>): String = "$songs songs played." + when (by.size) {
    0 -> ""
    1 -> " ${by[0]} added some of them."
    2 -> " ${by[0]} and ${by[1]} added theirs."
    3 -> " ${by[0]}, ${by[1]} and ${by[2]} added theirs."
    else -> " ${by[0]}, ${by[1]} and ${by.size - 2} more added theirs."
}
