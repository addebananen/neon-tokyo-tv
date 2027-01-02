package com.lumera.app.remote_input.phone

import android.content.Context
import android.util.Log
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.lumera.app.BuildConfig
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * The phone remote's page and its few calls, on the home network. See [PhoneRemote].
 *
 *  GET  /                the remote itself (from the app's assets, phone-remote/)
 *  GET  /api/hello       the TV's name, and whether the phone's key is right
 *  POST /api/pair        {pin} → {k}: the code from the pairing screen, for a phone without the QR
 *  GET  /api/events?k=   what the TV is doing, as server-sent events
 *  POST /api/key         {key}: up, down, left, right, ok, back, home, playpause, volup, …
 *  POST /api/text        {text, submit}: into the text field or search page in front
 *  POST /api/search      {q, where} (Neon Tokyo OS: a YouTube or Spotify link in q opens it)
 *  GET  /api/apps        the TV's apps;  GET /api/icon?pkg=&k= one app's banner
 *  POST /api/open        {pkg}
 *  POST /api/photo         Neon Tokyo OS: a picture for the album, the file itself, its name in X-Name
 *                          (X-Table: 1, laid on the TV's table too; X-Who, the phone's own word: its colour; X-Owner, a name for the print)
 *  POST /api/wall          {"id": …} that picture on Home, or {"off": true}, Home as it was
 *  GET  /api/sound?who=    Neon Tokyo OS: what the box plays, as a sound stream (see [PhoneSound])
 *  GET  /api/card          Neon Tokyo OS: what a lock screen shows of what plays, as events (see [PhoneCard])
 *  GET  /api/art?id=       ...its picture, a JPEG;  POST /api/seek {to}: there, in ms
 *  GET  /api/find?q=     Neon Tokyo OS: apps, films and series, YouTube videos for the words
 *
 * Everything under /api but hello and pair wants the key, in the X-Neon-Key header or as k=.
 */
class PhoneRemoteServer(port: Int, private val context: Context) : NanoHTTPD(port) {

    private val streams = CopyOnWriteArrayList<EventStream>()

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        return try {
            when {
                uri.startsWith("/api/") -> api(session, uri.removePrefix("/api/"))
                session.method == Method.GET -> asset(uri)
                else -> notFound()
            }
        } catch (e: Exception) {
            Log.w(TAG, "phone remote $uri", e)
            json(Response.Status.INTERNAL_ERROR, JsonObject().apply { addProperty("error", "TV error") })
        }
    }

    // Server-sent events must reach the phone as they happen, never held back to be zipped
    override fun useGzipWhenAccepted(r: Response): Boolean =
        r.mimeType?.startsWith("text/event-stream") != true && super.useGzipWhenAccepted(r)

    private fun api(session: IHTTPSession, call: String): Response {
        val guest = if (com.lumera.app.os.NeonOs.active) PhoneGuests.of(context, key(session)) else null
        when (call) {
            "hello" -> return json(Response.Status.OK, JsonObject().apply {
                addProperty("name", PhoneRemote.name(context))
                addProperty("paired", PhoneRemote.tokenMatches(context, key(session)) || guest != null)
                // Neon Tokyo OS: someone who was let in for tonight: no codes for others, and not the house's wall
                if (guest != null) addProperty("guest", true)
                addProperty("pairing", PhoneRemote.pin != null)
                addProperty("version", BuildConfig.VERSION_NAME)
                // Neon Tokyo OS: a link pasted into the search plays on the box (the page says so)
                addProperty("links", com.lumera.app.os.NeonOs.active)
                // Neon Tokyo OS: "What should we watch?" starts from the phone too
                addProperty("watch", com.lumera.app.os.NeonOs.active)
                addProperty("share", com.lumera.app.os.NeonOs.active)
                // Neon Tokyo OS: the page wears the box's own night (its TV sheets' look), not the app's dusk
                addProperty("os", com.lumera.app.os.NeonOs.active)
                addProperty("find", com.lumera.app.os.NeonOs.active)
                addProperty("invite", com.lumera.app.os.NeonOs.active && guest == null)
                // Neon Tokyo OS: a picture off the phone, for the TV's wall or its album
                addProperty("photos", com.lumera.app.os.NeonOs.active)
                // Neon Tokyo OS: the sleep timer can stand among the phone's own buttons
                addProperty("timer", com.lumera.app.os.NeonOs.active)
                // Neon Tokyo OS: what the box plays can be heard on this phone (PhoneSound)
                if (com.lumera.app.os.NeonOs.box) addProperty("sound", true)
                // Neon Tokyo OS: what plays can stand on the phone's lock screen (PhoneCard), and the
                // box shows it is the one the phone knows before the phone says its key
                if (com.lumera.app.os.NeonOs.active) {
                    addProperty("card", true)
                    if (hasApp) addProperty("app", APP)
                    session.parameters["ask"]?.firstOrNull()?.takeIf { it.length in 16..64 }?.let { addProperty("proof", PhoneCard.proof(PhoneRemote.token(context), it)) }
                }
                // Neon Tokyo OS: this phone's own colour, on what it sends and where that lands
                if (com.lumera.app.os.NeonOs.active && (guest != null || PhoneRemote.tokenMatches(context, key(session))))
                    com.lumera.app.launcher.PhoneSeats.of(context, session.headers["x-who"])?.let { addProperty("me", com.lumera.app.launcher.PhoneSeats.css(it)) }
                // Neon Tokyo OS: the box's name on the network (neontokyo.local:8765), so the page
                // moves there from the IP and a Home Screen remote outlives the router's next IP
                PhoneRemote.nameAddress()?.let { addProperty("local", it) }
            })
            "pair" -> {
                if (session.method != Method.POST) return notFound()
                val pin = body(session)?.get("pin")?.asStringOrNull()
                val token = PhoneRemote.pairWith(pin)
                    ?: return json(Response.Status.FORBIDDEN, JsonObject().apply {
                        addProperty("error", if (PhoneRemote.pin == null) "closed" else "wrong")
                    })
                return json(Response.Status.OK, JsonObject().apply { addProperty("k", token) })
            }
        }
        // Neon Tokyo OS: a phone that scanned a guest's code rings ({"g": …, "name": …}), and asks
        // how it goes ({"id": …}); all it can do before someone lets it in
        if (call == "knock" && com.lumera.app.os.NeonOs.active && session.method == Method.POST) {
            val b = body(session) ?: return bad()
            val id = b.get("id")?.asStringOrNull()
            return json(Response.Status.OK, if (id != null) PhoneGuests.asked(id) else PhoneGuests.knock(context, b.get("g")?.asStringOrNull(), b.get("who")?.asStringOrNull(), b.get("name")?.asStringOrNull(), b.get("pic")?.asStringOrNull()))
        }
        if (guest != null && call in HOUSE) return json(Response.Status.FORBIDDEN, JsonObject().apply { addProperty("error", "guest") })
        if (guest == null && !PhoneRemote.tokenMatches(context, key(session))) {
            return json(Response.Status.UNAUTHORIZED, JsonObject().apply { addProperty("error", "pair") })
        }
        return when (call) {
            "events" -> events(guest?.key)
            "card" -> if (com.lumera.app.os.NeonOs.active) events(guest?.key, card = true) else notFound()
            "art" -> {
                if (!com.lumera.app.os.NeonOs.active) return notFound()
                val bytes = PhoneCard.art(context, PhoneRemote.nowPlaying, session.parameters["id"]?.firstOrNull()) ?: return notFound()
                newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(bytes), bytes.size.toLong()).apply {
                    addHeader("Cache-Control", "private, max-age=86400")
                }
            }
            "seek" -> {
                if (!com.lumera.app.os.NeonOs.active || session.method != Method.POST) return notFound()
                val to = runCatching { body(session)?.get("to")?.asLong }.getOrNull()?.takeIf { it >= 0 } ?: return bad()
                result(if (PhoneRemote.seekTo(to)) "ok" else "none")
            }
            // Neon Tokyo OS: a guest says goodbye
            "bye" -> {
                if (guest == null || session.method != Method.POST) return notFound()
                result(if (PhoneGuests.leave(context, guest.id)) "ok" else "none")
            }
            // Neon Tokyo OS: the door, from a phone of the house: let in ({"id": …, "yes": true}),
            // not now, or shown out ({"bye": …})
            "door" -> {
                if (!com.lumera.app.os.NeonOs.active || session.method != Method.POST) return notFound()
                val b = body(session) ?: return bad()
                val out = b.get("bye")?.asStringOrNull()
                val id = b.get("id")?.asStringOrNull()
                if (out == null && id == null) return bad()
                result(if (if (out != null) PhoneGuests.leave(context, out) else PhoneGuests.answer(context, id!!, b.get("yes")?.asBooleanOrNull() == true)) "ok" else "none")
            }
            // Neon Tokyo OS: what the box plays, as a sound stream without an end (AAC): the sound
            // goes along to the kitchen. quiet=1, and the TV is silent meanwhile (a guest may not)
            "sound" -> {
                if (!com.lumera.app.os.NeonOs.box || session.method != Method.GET || !PhoneSound.can) return notFound()
                val who = session.parameters["who"]?.firstOrNull()
                val stream = PhoneSound.take(context, who, session.parameters["name"]?.firstOrNull(), com.lumera.app.launcher.PhoneSeats.of(context, who),
                    guest == null && session.parameters["quiet"]?.firstOrNull() == "1")
                newChunkedResponse(Response.Status.OK, "audio/aac", stream).apply {
                    addHeader("Cache-Control", "no-store")
                    addHeader("Accept-Ranges", "none")
                }
            }
            "quiet" -> {
                if (!com.lumera.app.os.NeonOs.box || session.method != Method.POST) return notFound()
                val b = body(session) ?: return bad()
                result(if (PhoneSound.still(b.get("who")?.asStringOrNull(), b.get("on")?.asBooleanOrNull() == true)) "ok" else "none")
            }
            // Neon Tokyo OS: the box's sleep timer from a phone's own button; 0 minutes leaves it on
            "timer" -> {
                if (!com.lumera.app.os.NeonOs.active || session.method != Method.POST) return notFound()
                val min = runCatching { body(session)?.get("min")?.asInt }.getOrNull()?.takeIf { it in 0..240 } ?: return bad()
                result(if (com.lumera.app.overlay.NeonOverlayService.sleepFromPhone(min)) "ok" else "service")
            }
            "state" -> json(Response.Status.OK, if (session.parameters["card"] != null) PhoneRemote.card() else PhoneRemote.state())
            "key" -> {
                val name = body(session)?.get("key")?.asStringOrNull() ?: return bad()
                result(onWorker("none") { RemoteActions.key(context, name) })
            }
            "text" -> {
                val b = body(session) ?: return bad()
                val text = b.get("text")?.asStringOrNull() ?: ""
                val submit = b.get("submit")?.asBooleanOrNull() ?: false
                // (the first line after the phone's keyboard opened: the bridge starts a new one)
                val fresh = b.get("fresh")?.asBooleanOrNull() ?: false
                result(onWorker("none") { RemoteActions.text(text.take(500), submit, fresh) })
            }
            "search" -> {
                val b = body(session) ?: return bad()
                val q = b.get("q")?.asStringOrNull()?.take(200) ?: return bad()
                val where = b.get("where")?.asStringOrNull() ?: "smart"
                // (a film link may ask Cinemeta whether it is a film or a series first)
                json(Response.Status.OK, onWorker(JsonObject().apply { addProperty("result", "none") }, waitS = 8, slow = true) {
                    RemoteActions.search(context, q, where, if (com.lumera.app.os.NeonOs.active) handed(b, q) else null)
                })
            }
            // Neon Tokyo OS: a link shared from the phone's share menu (an iPhone Shortcut gets
            // this address, the link at its end as it is: /api/send?k=KEY&url=https://youtu.be/…),
            // or posted as {"url": …}; what isn't a link the box opens is searched for
            "send" -> {
                if (!com.lumera.app.os.NeonOs.active) return notFound()
                val sent = sentText(session)?.take(500) ?: return bad()
                Log.i(TAG, "sent from the share menu")
                json(Response.Status.OK, onWorker(JsonObject().apply { addProperty("result", "none") }, waitS = 8, slow = true) {
                    RemoteActions.search(context, sent, "smart")
                })
            }
            // Neon Tokyo OS: "What should we watch?" from the phone: the TV opens the room, and
            // the phone goes straight to its page (the code on the TV is for the others)
            "watch" -> {
                if (!com.lumera.app.os.NeonOs.active || session.method != Method.POST) return notFound()
                Log.i(TAG, "what should we watch, from the phone")
                val url = watchRoom()
                json(Response.Status.OK, JsonObject().apply {
                    addProperty("result", if (url != null) "ok" else "none")
                    if (url != null) addProperty("url", url)
                })
            }
            // Neon Tokyo OS: "Share my screen" on the phone: the TV gets ready for this kind of
            // phone (an Android phone's receiver opens, an iPhone's page says what to tap), so
            // sharing needs no TV remote (function critic)
            "share" -> {
                if (!com.lumera.app.os.NeonOs.active || session.method != Method.POST) return notFound()
                val asked = body(session)
                val android = asked?.get("phone")?.asStringOrNull() == "android"
                val turnOn = runCatching { asked?.get("turnOn")?.asBoolean }.getOrNull() == true
                val stop = runCatching { asked?.get("stop")?.asBoolean }.getOrNull() == true
                Log.i(TAG, "share my screen, from ${if (android) "an Android phone" else "an iPhone"}${if (turnOn) ", turning it on" else ""}")
                json(Response.Status.OK, onWorker(JsonObject().apply { addProperty("result", "none") }, waitS = 6, slow = true) {
                    RemoteActions.share(context, android, turnOn, stop)
                })
            }
            // Neon Tokyo OS: "Add another phone": this phone shows the TV's code, so the next one
            // joins from it without the TV (the key rides after the #, as in the TV's own code)
            "invite" -> {
                if (!com.lumera.app.os.NeonOs.active) return notFound()
                // (?guest=1: a code for tonight, which rings instead of opening)
                val url = (if (session.parameters["guest"]?.firstOrNull() == "1") PhoneGuests.url(context) else PhoneRemote.pairUrl(context)) ?: return json(Response.Status.OK, JsonObject().apply { addProperty("error", "no network") })
                json(Response.Status.OK, JsonObject().apply {
                    addProperty("url", url)
                    QrSvg.of(url)?.let { addProperty("qr", it) }
                })
            }
            // Neon Tokyo OS: a picture off the phone into the album, the file itself as the body
            "photo" -> {
                if (!com.lumera.app.os.NeonOs.active || session.method != Method.POST) return notFound()
                photo(session)
            }
            // Neon Tokyo OS: one of them on Home ({"id": …}), or Home as it was before ({"off": true})
            "wall" -> {
                if (!com.lumera.app.os.NeonOs.active || session.method != Method.POST) return notFound()
                val b = body(session) ?: return bad()
                val off = b.get("off")?.asBooleanOrNull() == true
                val id = b.get("id")?.asStringOrNull()?.takeIf { it.length == 32 }
                if (!off && id == null) return bad()
                result(if (com.lumera.app.launcher.PhotoArrival.hang(context, if (off) null else id,
                    com.lumera.app.overlay.Handed.name(b.get("name")?.asStringOrNull()), com.lumera.app.launcher.PhoneSeats.of(context, b.get("who")?.asStringOrNull()))) "ok" else "none")
            }
            "apps" -> json(Response.Status.OK, JsonObject().apply {
                add("apps", RemoteActions.apps(context))
            })
            // Neon Tokyo OS: the Search tab's results as the phone types (apps, films and
            // series, YouTube); a pick goes back through search or open
            "find" -> {
                if (!com.lumera.app.os.NeonOs.active) return notFound()
                val q = session.parameters["q"]?.firstOrNull()?.take(120) ?: return bad()
                json(Response.Status.OK, PhoneFind.find(context, q, local = session.parameters["local"]?.firstOrNull() == "1"))
            }
            "icon" -> {
                val pkg = session.parameters["pkg"]?.firstOrNull()?.takeIf { PKG.matches(it) } ?: return bad()
                val bytes = RemoteActions.icon(context, pkg) ?: return notFound()
                newFixedLengthResponse(Response.Status.OK, "image/png", ByteArrayInputStream(bytes), bytes.size.toLong()).apply {
                    addHeader("Cache-Control", "private, max-age=86400")
                }
            }
            "open" -> {
                val pkg = body(session)?.get("pkg")?.asStringOrNull()?.takeIf { PKG.matches(it) } ?: return bad()
                result(onWorker("none") { RemoteActions.open(context, pkg) })
            }
            // Neon Tokyo OS: a live channel picked in the phone's search plays in Live TV
            "live" -> {
                if (!com.lumera.app.os.NeonOs.active || session.method != Method.POST) return notFound()
                val id = body(session)?.get("id")?.asStringOrNull()?.take(300) ?: return bad()
                result(onWorker("none", waitS = 6, slow = true) { RemoteActions.live(context, id) })
            }
            // Neon Tokyo OS: a programme still to come, from the phone's search: a reminder on the TV
            "remind" -> {
                if (!com.lumera.app.os.NeonOs.active || session.method != Method.POST) return notFound()
                val b = body(session) ?: return bad()
                val id = b.get("id")?.asStringOrNull()?.take(300) ?: return bad()
                val start = runCatching { b.get("start")?.asLong }.getOrNull() ?: return bad()
                result(onWorker("none", waitS = 5, slow = true) { RemoteActions.remind(context, id, start) })
            }
            // Neon Tokyo OS: a game picked in the phone's search plays where it plays (its PC
            // through Moonlight, RetroArch), as from the TV's own search
            "play" -> {
                if (!com.lumera.app.os.NeonOs.active || session.method != Method.POST) return notFound()
                val game = body(session)?.get("key")?.asStringOrNull()?.take(300) ?: return bad()
                result(onWorker("none", waitS = 8, slow = true) { RemoteActions.playGame(context, game) })
            }
            else -> notFound()
        }
    }

    /** A film or a video picked in the phone's search: what the page knows of it and of who sends it. */
    private fun handed(b: JsonObject, link: String): com.lumera.app.overlay.Handed? {
        val title = b.get("title")?.asStringOrNull()?.trim()?.take(160)?.takeIf { it.isNotEmpty() } ?: return null
        return com.lumera.app.overlay.Handed(
            com.lumera.app.launcher.PhoneSeats.of(context, b.get("who")?.asStringOrNull()),
            com.lumera.app.overlay.Handed.name(b.get("name")?.asStringOrNull()), title,
            com.lumera.app.overlay.Handed.art(b.get("art")?.asStringOrNull(), link)
        ).also { com.lumera.app.overlay.Handed.last = it }
    }

    private fun photo(session: IHTTPSession): Response = when (val r = com.lumera.app.remote_input.PhotoIntake.take(context, session)) {
        is com.lumera.app.remote_input.PhotoIntake.Got.In -> json(Response.Status.OK, JsonObject().apply {
            addProperty("result", "ok")
            addProperty("id", r.photo.id)
            if (r.twice) addProperty("twice", true)
            // Among everyone's on the TV, from this phone's own side of it (not over somebody's film)
            if (session.headers["x-table"] == "1") addProperty("table",
                com.lumera.app.launcher.PhotoTable.lay(context, r.photo, com.lumera.app.launcher.PhoneSeats.of(context, session.headers["x-who"]) ?: 0,
                    runCatching { java.net.URLDecoder.decode(session.headers["x-owner"].orEmpty(), "UTF-8") }.getOrDefault("").trim().take(18)))
        })
        // (a body that wasn't read to its end leaves the rest on the connection, so it is closed)
        is com.lumera.app.remote_input.PhotoIntake.Got.No -> json(if (r.again) Response.Status.INTERNAL_ERROR else Response.Status.OK, JsonObject().apply {
            addProperty("result", "none")
            addProperty("why", r.why)
        }).apply { addHeader("Connection", "close") }
    }

    /** Home opens "What should we watch?" (or has it open): the room's address, once it has one. */
    private fun watchRoom(): String? {
        com.lumera.app.os.WatchMatchServer.address?.let { return it }
        // The room starts here, so the phone goes to it at once; the TV's sheet takes it as it
        // comes up (waiting on the sheet, the 4K test emulator's 20 s draws told the phone none)
        val url = com.lumera.app.os.WatchMatchServer.startAhead(context) ?: return null
        val open = android.content.Intent(context, com.lumera.app.launcher.NeonHomeActivity::class.java)
            .putExtra(com.lumera.app.launcher.NeonHomeActivity.EXTRA_PANEL, "watch")
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(open) }
            .onFailure { Log.w(TAG, "what should we watch: the TV's sheet did not open (${it.message})") }
        return url
    }

    /**
     * What the share menu sent: the rest of the address after url= exactly as it came (a link's
     * own ?…&… kept whole, decoded only if it came encoded), else a body's "url" or its text.
     */
    private fun sentText(session: IHTTPSession): String? {
        val query = session.queryParameterString.orEmpty()
        val at = query.indexOf("url=")
        if (at >= 0 && (at == 0 || query[at - 1] == '&')) {
            val raw = query.substring(at + 4)
            val text = if (raw.startsWith("http%3A", true) || raw.startsWith("https%3A", true) || raw.contains('%') && !raw.contains("://")) {
                runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
            } else raw
            return text.trim().takeIf { it.isNotEmpty() }
        }
        if (session.method != Method.POST) return null
        val posted = rawBody(session)?.trim().orEmpty()
        if (posted.startsWith("{")) {
            return runCatching { com.google.gson.JsonParser.parseString(posted).asJsonObject.get("url")?.asString }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        }
        return posted.takeIf { it.isNotEmpty() }
    }

    /**
     * Runs [block] on the remote's own thread, so presses happen in the order they were made;
     * a [slow] ask (OS) on a thread of its own, so presses don't wait for it.
     */
    private fun <T> onWorker(fallback: T, waitS: Long = 3, slow: Boolean = false, block: () -> T): T {
        val out = AtomicReference(fallback)
        val done = CountDownLatch(1)
        val lane = if (slow && com.lumera.app.os.NeonOs.active) PhoneRemote.slowWorker else PhoneRemote.worker
        lane.post {
            try {
                out.set(block())
            } catch (e: Exception) {
                Log.w(TAG, "phone remote action", e)
            } finally {
                done.countDown()
            }
        }
        done.await(waitS, TimeUnit.SECONDS)
        return out.get()
    }

    // ── Events ──

    private fun events(guest: String?, card: Boolean = false): Response {
        // A phone that comes and goes leaves streams behind; only the newest few stay
        while (streams.count { it.card == card } >= (if (com.lumera.app.os.NeonOs.active) MAX_STREAMS_OS else MAX_STREAMS)) streams.firstOrNull { it.card == card }?.close()
        val stream = EventStream(guest, card)
        streams.add(stream)
        counted()
        if (guest != null && !card) PhoneGuests.opened(context, guest, 1)
        if (!card) stream.send("state", PhoneRemote.state().toString())
        else {
            // (with no phone here a moment ago nobody listened to the players: they are asked first,
            // or the phone would hear "nothing plays" and put its card away)
            toldCard = null
            PhoneRemote.worker.postDelayed({ stream.begun = true; stream.send("card", PhoneRemote.card().toString()) }, if (PhoneRemote.nowPlaying != null) 0L else 600L)
        }
        if (!card && guest == null && com.lumera.app.os.NeonOs.active) stream.send("door", PhoneGuests.told(context).toString())
        return newChunkedResponse(Response.Status.OK, "text/event-stream", stream).apply {
            addHeader("Cache-Control", "no-cache")
            addHeader("X-Accel-Buffering", "no")
        }
    }

    fun broadcast(event: String, data: JsonObject) {
        if (streams.isEmpty()) return
        val text = data.toString()
        streams.forEach { if (!it.card) it.send(event, text) }
    }

    private fun counted() {
        PhoneRemote.phonesChanged(streams.count { !it.card })
        PhoneRemote.cardsChanged(streams.count { it.card })
    }

    @Volatile private var toldCard: Pair<Long, JsonObject>? = null

    /** The lock screens hear of what plays, when it is news to them. */
    fun tellCard(data: JsonObject) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (PhoneCard.same(toldCard?.second, data, now - (toldCard?.first ?: now))) return
        toldCard = now to data
        val text = data.toString()
        // (one that has not had its first line yet waits for that one: this may be from before the players were asked)
        streams.forEach { if (it.card && it.begun) it.send("card", text) }
    }

    /** Who rings and who is in, to the house's own phones. */
    fun tellDoor() {
        if (streams.none { it.guest == null && !it.card }) return
        val text = PhoneGuests.told(context).toString()
        streams.forEach { if (it.guest == null && !it.card) it.send("door", text) }
    }

    fun drop(guest: String) {
        streams.forEach { if (it.guest == guest) it.close() }
    }

    fun dropAll() {
        streams.forEach { it.close() }
    }

    override fun stop() {
        dropAll()
        super.stop()
    }

    /**
     * What NanoHTTPD reads the event stream from: blocks until there is something to send, and
     * sends a comment every 15 s so a phone that went away is noticed (the write fails) and dropped.
     */
    private inner class EventStream(/** The guest's key it was opened with, null for a phone of the house. */ val guest: String?, /** A lock screen's thin line ([PhoneCard]), not a remote that is open. */ val card: Boolean = false) : InputStream() {
        private val queue = LinkedBlockingQueue<ByteArray>()
        /** A lock screen's line has had its first card. */
        @Volatile var begun = false
        private var current: ByteArray = "retry: 1500\n\n".toByteArray()
        private var at = 0
        @Volatile
        private var closed = false

        fun send(event: String, data: String) {
            if (closed) return
            // (a phone that sleeps with the page open reads nothing: it comes back by itself and is told all anew)
            if (queue.size > 400) { close(); return }
            queue.offer("event: $event\ndata: $data\n\n".toByteArray())
        }

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xff
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            while (at >= current.size) {
                if (closed) return -1
                val next = try {
                    // (a phone on the table is woken by each of these: a card's line says so seldom)
                    queue.poll(if (card) 50 else 15, TimeUnit.SECONDS)
                } catch (e: InterruptedException) {
                    return -1
                }
                current = next ?: PING
                at = 0
            }
            val n = minOf(len, current.size - at)
            System.arraycopy(current, at, b, off, n)
            at += n
            return n
        }

        override fun available(): Int = current.size - at

        override fun close() {
            if (closed) return
            closed = true
            queue.offer(ByteArray(0))
            streams.remove(this)
            counted()
            if (guest != null && !card) PhoneGuests.opened(context, guest, -1)
        }
    }

    // ── The page ──

    private fun asset(uri: String): Response {
        val path = when (uri) {
            "/", "", "/index.html" -> "index.html"
            else -> uri.removePrefix("/")
        }
        if (!SAFE_PATH.matches(path) || path.contains("..")) return notFound()
        val bytes = try {
            context.assets.open("$ASSETS/$path").use { it.readBytes() }
        } catch (e: IOException) {
            return notFound()
        }.let { raw ->
            // (the script and its look are kept an hour: their addresses carry the app's version,
            // so an updated box's page never runs last version's script, fc4)
            if (path != "index.html") raw
            else String(raw, Charsets.UTF_8).replace("?v=1\"", "?v=${java.net.URLEncoder.encode(BuildConfig.VERSION_NAME, "UTF-8")}\"").toByteArray(Charsets.UTF_8)
        }
        val type = when (path.substringAfterLast('.', "")) {
            "html" -> "text/html; charset=utf-8"
            "js" -> "text/javascript; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "png" -> "image/png"
            "svg" -> "image/svg+xml"
            "woff2" -> "font/woff2"
            "apk" -> "application/vnd.android.package-archive"
            "webmanifest", "json" -> "application/manifest+json"
            else -> "application/octet-stream"
        }
        return newFixedLengthResponse(Response.Status.OK, type, ByteArrayInputStream(bytes), bytes.size.toLong()).apply {
            // The page itself is always asked for again, so an updated TV hands out its new remote
            addHeader("Cache-Control", if (path == "index.html") "no-cache" else "public, max-age=3600")
            addHeader("X-Content-Type-Options", "nosniff")
            if (path == "index.html") addHeader("Referrer-Policy", "no-referrer")
        }
    }

    /** The box carries the Android phone's app with it (phone/android), to hand out to phones at home. */
    private val hasApp by lazy { runCatching { context.assets.list("$ASSETS/app")?.contains(APP.substringAfter('/')) == true }.getOrDefault(false) }

    // ── Helpers ──

    private fun key(session: IHTTPSession): String? =
        session.headers["x-neon-key"] ?: session.parameters["k"]?.firstOrNull()

    private fun body(session: IHTTPSession): JsonObject? {
        val text = rawBody(session) ?: return null
        return runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
    }

    /** The request's body as text (at most 16 kB), or null when it has none. */
    private fun rawBody(session: IHTTPSession): String? {
        val length = session.headers["content-length"]?.toIntOrNull() ?: return null
        if (length <= 0 || length > 16_384) return null
        val bytes = ByteArray(length)
        var read = 0
        val input = session.inputStream
        while (read < length) {
            val n = input.read(bytes, read, length - read)
            if (n <= 0) break
            read += n
        }
        return String(bytes, 0, read, Charsets.UTF_8)
    }

    private fun com.google.gson.JsonElement.asStringOrNull(): String? = runCatching { if (isJsonNull) null else asString }.getOrNull()
    private fun com.google.gson.JsonElement.asBooleanOrNull(): Boolean? = runCatching { asBoolean }.getOrNull()

    private fun result(outcome: String) = json(Response.Status.OK, JsonObject().apply { addProperty("result", outcome) })

    private fun json(status: Response.Status, body: JsonObject): Response =
        newFixedLengthResponse(status, "application/json", body.toString()).apply {
            addHeader("Cache-Control", "no-store")
        }

    private fun bad() = json(Response.Status.BAD_REQUEST, JsonObject().apply { addProperty("error", "bad request") })

    private fun notFound(): Response = newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")

    companion object {
        private const val TAG = "PhoneRemote"
        private const val ASSETS = "phone-remote"
        private const val MAX_STREAMS = 6
        /** (the house's phones and its guests' at once) */
        private const val MAX_STREAMS_OS = 12
        /** What only the house's own phones may ask. */
        private val HOUSE = setOf("invite", "door", "wall", "quiet", "timer")
        private const val APP = "app/neon-remote.apk"
        private val PING = ": ping\n\n".toByteArray()
        private val SAFE_PATH = Regex("[A-Za-z0-9._/-]{1,80}")
        private val PKG = Regex("[A-Za-z0-9._]{1,120}")
    }
}
