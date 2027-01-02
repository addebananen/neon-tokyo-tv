package com.lumera.app.remote_input.phone

import android.accessibilityservice.AccessibilityService
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.lumera.app.MainActivity
import com.lumera.app.launcher.HomeApps
import com.lumera.app.overlay.NeonOverlayService
import com.lumera.app.siri.SearchIntents
import com.lumera.app.siri.VoiceCommand
import com.lumera.app.siri.VoiceCommands
import java.io.ByteArrayOutputStream

/**
 * What the phone's buttons do on the TV. Each answers how it went: "ok", "service" when it needs
 * the "Neon Tokyo overlays" accessibility service (the one way Android lets an app press keys in
 * other apps) and that is off, or "none" when there was nothing for it to do.
 *
 * Runs on [PhoneRemote.worker], never the main thread.
 */
object RemoteActions {
    private const val TAG = "PhoneRemote"
    private val main = Handler(Looper.getMainLooper())
    private val instrumentation by lazy { Instrumentation() }

    /**
     * Arrows work in every app: Android 13 and later with the overlay service on, or on a Neon
     * Tokyo OS box whose Siri Remote bridge answers (it presses them into any app, Android 12 too).
     */
    fun canSteerEverywhere(): Boolean = (Build.VERSION.SDK_INT >= 33 && NeonOverlayService.running) || bridgeUp()

    @Volatile private var bridgeAskedAt = 0L
    @Volatile private var bridgeAnswers = false

    private val asker = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "bridge-asker").apply { isDaemon = true } }

    /**
     * Whether the bridge answered last, asked again at most every 30 s on a thread of its own: the
     * remote's thread waited up to 0.4 s for it, with the phone's presses behind it (speed critic,
     * round 29). The phone hears when the answer is another.
     */
    private fun bridgeUp(): Boolean {
        if (!com.lumera.app.os.NeonOs.active) return false
        val now = SystemClock.elapsedRealtime()
        if (bridgeAskedAt == 0L || now - bridgeAskedAt > 30_000) {
            bridgeAskedAt = now
            asker.execute {
                val up = runCatching { com.lumera.app.siri.StatusLink.ask("status", 400)?.startsWith("{") == true }.getOrDefault(false)
                if (up != bridgeAnswers) { bridgeAnswers = up; PhoneRemote.fieldChanged() }
            }
        }
        return bridgeAnswers
    }

    fun key(context: Context, name: String): String {
        // Neon Tokyo OS: a press on a sleeping box wakes it first, as any remote's does; the power
        // button turns it on then (the phone's power button only ever slept it, function critic)
        if (com.lumera.app.os.WakeTv.fromPhone(context, "the phone's $name") && name == "sleep") return "ok"
        return press(context, name)
    }

    private fun press(context: Context, name: String): String = when (name) {
        "up" -> arrow(KeyEvent.KEYCODE_DPAD_UP)
        "down" -> arrow(KeyEvent.KEYCODE_DPAD_DOWN)
        "left" -> arrow(KeyEvent.KEYCODE_DPAD_LEFT)
        "right" -> arrow(KeyEvent.KEYCODE_DPAD_RIGHT)
        "ok" -> arrow(KeyEvent.KEYCODE_DPAD_CENTER)
        // Neon Tokyo OS: OK held on the phone's pad, for what opens on a held OK (a game's
        // options, an episode's menu, the source picker)
        "okhold" -> holdOk()
        "back" -> back()
        "home" -> home(context)
        "recents" -> global(AccessibilityService.GLOBAL_ACTION_RECENTS)
        "playpause" -> media(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        // (a lock screen's own Play and Pause, which mean one thing each however old the card is: OS)
        // (straight to what plays, never the one button that turns it over: a film that was loading took
        // Pause for done, and with the card's line just closed it would have started a paused one)
        "play" -> mean(context, true)
        "pause" -> mean(context, false)
        "next" -> media(context, KeyEvent.KEYCODE_MEDIA_NEXT)
        "previous" -> media(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        "rewind" -> media(context, KeyEvent.KEYCODE_MEDIA_REWIND)
        "forward" -> media(context, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
        // The phone's Now Playing strip (OS): ten seconds back or on in what plays
        "back10" -> if (PhoneRemote.seekBy(-10_000)) "ok" else media(context, KeyEvent.KEYCODE_MEDIA_REWIND)
        "fwd10" -> if (PhoneRemote.seekBy(10_000)) "ok" else media(context, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
        "volup" -> volume(context, AudioManager.ADJUST_RAISE)
        "voldown" -> volume(context, AudioManager.ADJUST_LOWER)
        "mute" -> volume(context, AudioManager.ADJUST_TOGGLE_MUTE)
        "control" -> if (NeonOverlayService.openControlCenter()) "ok" else "service"
        "sleep" -> {
            com.lumera.app.os.SleepQuiet.now(context)
            if (Build.VERSION.SDK_INT >= 28) global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) else "none"
        }
        else -> "none"
    }

    /** An arrow or OK: the Control Center's when it is up, else the TV's, else Neon's own screens. */
    private fun arrow(code: Int): String {
        val service = NeonOverlayService.current
        if (service != null && service.panelPress(code)) return "ok"
        if (service != null && Build.VERSION.SDK_INT >= 33) {
            val action = when (code) {
                KeyEvent.KEYCODE_DPAD_UP -> AccessibilityService.GLOBAL_ACTION_DPAD_UP
                KeyEvent.KEYCODE_DPAD_DOWN -> AccessibilityService.GLOBAL_ACTION_DPAD_DOWN
                KeyEvent.KEYCODE_DPAD_LEFT -> AccessibilityService.GLOBAL_ACTION_DPAD_LEFT
                KeyEvent.KEYCODE_DPAD_RIGHT -> AccessibilityService.GLOBAL_ACTION_DPAD_RIGHT
                else -> AccessibilityService.GLOBAL_ACTION_DPAD_CENTER
            }
            if (service.performGlobalAction(action)) return "ok"
        }
        if (PhoneRemote.neonInFront && inject(code)) return "ok"
        // Neon Tokyo OS: the Siri Remote's bridge (the shell user, started at boot by the box's
        // module) presses it into whatever app is in front, as a real remote does: Netflix, Kodi
        // and the rest, where moving the focus by hand reaches nothing (function critic)
        if (com.lumera.app.os.NeonOs.active && com.lumera.app.siri.StatusLink.ask("key $code", 600) == "ok") return "ok"
        // Android 11 and 12: move the focus by hand, as far as the app lets anything see it
        if (service != null && byFocus(service, code)) return "ok"
        return if (service == null) "service" else "none"
    }

    private fun back(): String {
        val service = NeonOverlayService.current
        if (service != null && service.panelPress(KeyEvent.KEYCODE_BACK)) return "ok"
        if (service != null && service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)) return "ok"
        if (PhoneRemote.neonInFront && inject(KeyEvent.KEYCODE_BACK)) return "ok"
        // Neon Tokyo OS: the bridge presses Back in any app too, as it does the arrows (without the
        // overlay service the phone could walk into an app but not out of it, function critic)
        if (com.lumera.app.os.NeonOs.active && com.lumera.app.siri.StatusLink.ask("key ${KeyEvent.KEYCODE_BACK}", 600) == "ok") return "ok"
        return "service"
    }

    private fun home(context: Context): String {
        val service = NeonOverlayService.current
        if (service != null && service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)) return "ok"
        // Neon Tokyo OS: the bridge's Home key, from any app (Android only lets an app in front start
        // the home screen itself)
        if (com.lumera.app.os.NeonOs.active && com.lumera.app.siri.StatusLink.ask("key ${KeyEvent.KEYCODE_HOME}", 600) == "ok") return "ok"
        // Anyone may ask for the home screen, but Android only lets an app in front start it
        if (!PhoneRemote.neonInFront) return "service"
        return if (startOnMain(context, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))) "ok" else "none"
    }

    private fun global(action: Int): String {
        val service = NeonOverlayService.current ?: return "service"
        return if (service.performGlobalAction(action)) "ok" else "none"
    }

    /** Play, pause, skip: to whatever plays (the film in Neon, YouTube, Spotify). */
    private fun media(context: Context, code: Int): String {
        if (PhoneRemote.neonInFront && inject(code)) return "ok"
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "none"
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
        return "ok"
    }

    /** Play or Pause, said outright: to the one the card shows, else to whatever Android counts as playing. */
    private fun mean(context: Context, on: Boolean): String {
        if (PhoneRemote.play(on)) return "ok"
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "none"
        val code = if (on) KeyEvent.KEYCODE_MEDIA_PLAY else KeyEvent.KEYCODE_MEDIA_PAUSE
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
        return "ok"
    }

    private fun volume(context: Context, direction: Int): String {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "none"
        if (direction == AudioManager.ADJUST_RAISE) PhoneSound.loud()
        // (Neon Tokyo OS: over Home the phone raises the same water as the remote)
        if (com.lumera.app.launcher.WaterLine.turn(context, direction)) { PhoneRemote.fieldChanged(); return "ok" }
        audio.adjustSuggestedStreamVolume(direction, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI)
        PhoneRemote.fieldChanged()
        return "ok"
    }

    /** The TV's loudness for the phone's slider, or null when the TV doesn't say (a soundbar decides). */
    fun volume(context: Context): JsonObject? {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        val max = runCatching { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0)
        if (max <= 0) return null
        return JsonObject().apply {
            addProperty("level", audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            addProperty("max", max)
            addProperty("muted", runCatching { audio.isStreamMute(AudioManager.STREAM_MUSIC) }.getOrDefault(false))
        }
    }

    /** A key into Neon's own window; Android allows that much without any permission. */
    /** OK held: down, a long press after 0.65 s, then up, in Neon's screens or through the bridge. */
    private fun holdOk(): String {
        if (!com.lumera.app.os.NeonOs.active) return "none"
        val code = KeyEvent.KEYCODE_DPAD_CENTER
        if (PhoneRemote.neonInFront && injectHold(code)) return "ok"
        if (com.lumera.app.siri.StatusLink.ask("hold $code", 1_500) == "ok") return "ok"
        return if (NeonOverlayService.current == null) "service" else "none"
    }

    private fun injectHold(code: Int): Boolean = runCatching {
        val t = SystemClock.uptimeMillis()
        instrumentation.sendKeySync(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        Thread.sleep(650)
        instrumentation.sendKeySync(
            KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, code, 1, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_LONG_PRESS)
        )
        Thread.sleep(80)
        instrumentation.sendKeySync(KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
        true
    }.getOrElse {
        Log.d(TAG, "hold $code: ${it.message}")
        false
    }

    private fun inject(code: Int): Boolean = runCatching {
        instrumentation.sendKeyDownUpSync(code)
        true
    }.getOrElse {
        Log.d(TAG, "inject $code: ${it.message}")
        false
    }

    private fun byFocus(service: NeonOverlayService, code: Int): Boolean {
        val focused = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (code == KeyEvent.KEYCODE_DPAD_CENTER) return focused.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val direction = when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT
            else -> View.FOCUS_RIGHT
        }
        val next = focused.focusSearch(direction) ?: return false
        return next.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    }

    // ── Typing ──

    /**
     * The phone's text into what is up on the TV: Neon's search page, or the text field in front.
     * Answers where it went: "neon", "field", or "none" when nothing on the TV takes text.
     */
    fun text(text: String, submit: Boolean, fresh: Boolean = false): String {
        if (RemoteSearch.visible && PhoneRemote.neonInFront) {
            RemoteSearch.type(text)
            return "neon"
        }
        // (the OS's own keys on the TV: a profile's name, YouTube's search)
        if (PhoneRemote.neonInFront && PhoneTyping.type(text, submit)) return "neon"
        val service = NeonOverlayService.current
        if (service != null && service.typeInto(text, submit)) return "field"
        // Neon Tokyo OS: an app with no text field (Netflix's letter grid): its keys, pressed by
        // the bridge as a keyboard on the box would
        if (com.lumera.app.os.NeonOs.active && !PhoneRemote.neonInFront && com.lumera.app.os.BridgeTyping.type(text, submit, fresh)) return "keys"
        return if (service == null) "service" else "none"
    }

    // ── Searching and apps ──

    /**
     * A search from the phone. [where] is "neon" (films and series in Neon Tokyo), "youtube",
     * "spotify", "youtube music", "tv" (Google TV's own search), or "smart": the words decide, as
     * with the Siri Remote's voice ("open YouTube", "play city pop on Spotify", or a title).
     */
    fun search(context: Context, query: String, where: String, handed: com.lumera.app.overlay.Handed? = null): JsonObject {
        val q = query.trim()
        val out = JsonObject()
        if (q.isEmpty()) return out.apply { addProperty("result", "none") }
        // Neon Tokyo OS: whatever the phone sends, the box wakes for it first (the screens of ours
        // that open turn the screen on themselves; a Spotify song, another app's page or a search
        // opened nothing that did, function critic)
        com.lumera.app.os.WakeTv.fromPhone(context, "something sent from a phone")
        if (!PhoneRemote.neonInFront && !NeonOverlayService.running) {
            // Android only lets an app start screens from the background with the service on
            return out.apply { addProperty("result", "service") }
        }
        // Neon Tokyo OS: a link pasted or shared from the phone opens where it belongs, whatever
        // search was chosen: a YouTube video in the OS's own player, a YouTube Music song in its
        // Now Playing, a Spotify link in Spotify
        // (a calendar's own link is linked, never opened or searched for; what it is stays off the log)
        if (com.lumera.app.os.NeonOs.box && com.lumera.app.assist.Calendars.looksLike(q)) {
            val profile = com.lumera.app.launcher.HomeProfiles.get(context).active()
            val did = when (com.lumera.app.assist.Calendars.add(context, profile.id, q)) {
                com.lumera.app.assist.Calendars.Added.Ok -> "${profile.name}\u2019s calendar is linked"
                com.lumera.app.assist.Calendars.Added.NoCalendar -> "That link has no calendar in it. Copy the ICS one"
                else -> "The calendar didn\u2019t answer. Is the link whole?"
            }
            NeonOverlayService.sentFromPhone(did)
            return out.apply { addProperty("result", "ok"); addProperty("did", did) }
        }
        if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.SentLink.of(q)?.let { link ->
            // (said at once: the web is asked for a name first, a second or three)
            // (one picked on the phone is known already: its name and picture stand at the press)
            if (handed != null) NeonOverlayService.handed(handed)
            else if (com.lumera.app.os.NeonOs.box && link.asksTheWeb) NeonOverlayService.sentFromPhone(link.coming, notice = false)
            val did = openLink(context, link, handed?.title)
            if (did == null) {
                // (the TV has said it is coming: it says that it isn't, too)
                if (handed != null) NeonOverlayService.sentFromPhone("“${handed.title}” couldn’t be opened")
                return out.apply { addProperty("result", "none") }
            }
            Log.i("PhoneRemote", "link opened: $did")
            // (the TV says where it came from, as the box says of every other thing that arrives)
            if (handed == null) NeonOverlayService.sentFromPhone(did)
            return out.apply { addProperty("result", "ok"); addProperty("did", did) }
        }
        when (where) {
            "smart" -> {
                val apps = HomeApps.load(context).map { it.packageName to it.label }
                when (val command = VoiceCommands.parse(q, apps)) {
                    is VoiceCommand.OpenApp -> {
                        onMain { HomeApps.open(context, command.packageName) }
                        out.addProperty("did", "Opening ${command.label}")
                    }
                    is VoiceCommand.PlayIn -> {
                        onMain { SearchIntents.playIn(context, command.app, command.query) }
                        out.addProperty("did", "Searching ${command.app.replaceFirstChar { it.uppercase() }} for “${command.query}”")
                    }
                    is VoiceCommand.Search -> {
                        neon(context, command.query)
                        out.addProperty("did", "Searching Neon Tokyo for “${command.query}”")
                    }
                }
            }
            "neon" -> {
                neon(context, q)
                out.addProperty("did", "Searching Neon Tokyo")
            }
            "tv" -> {
                onMain { SearchIntents.global(context, q) }
                out.addProperty("did", "Searching Google TV")
            }
            else -> {
                onMain { SearchIntents.playIn(context, where, q) }
                out.addProperty("did", "Searching ${where.split(' ').joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }}")
            }
        }
        return out.apply { addProperty("result", "ok") }
    }

    /** Opens [link] on the box; what the phone is told was done, or null when nothing could open it. */
    private fun openLink(context: Context, link: com.lumera.app.os.SentLink, title: String? = null): String? = when (link) {
        is com.lumera.app.os.SentLink.YouTube -> {
            // The video's name and channel from YouTube's oEmbed (a second at most), so the player
            // names it from the first frame, even where the streams are refused
            // (the box's player doesn't wait for it: it opens on the id, and the video's own page
            // brings its name; the speed critic, round 27)
            val named = if (com.lumera.app.os.NeonOs.box) null else videoName(link.id)
            // (where the link starts it, "?t=1m35s", and the playlist it plays on in, "&list=")
            if (link.startS > 0) com.lumera.app.youtube.YtPlayback.startAt(link.id, link.startS * 1000L)
            onMain {
                context.startActivity(
                    Intent(context, com.lumera.app.youtube.YouTubeActivity::class.java)
                        .putExtra(com.lumera.app.youtube.YouTubeActivity.EXTRA_VIDEO, link.id)
                        .putExtra("fromPhone", true)
                        .apply { link.list?.let { putExtra("list", it); putExtra("index", link.index) } }
                        .apply { named?.let { (title, channel) -> putExtra("title", title); putExtra("channel", channel) } ?: title?.let { putExtra("title", it) } }
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
            // (the player is up on its way; a video whose streams are refused is named all the same)
            if (com.lumera.app.os.NeonOs.box) videoName(link.id)?.let { (title, channel) -> onMain { com.lumera.app.youtube.YtPlayback.sentName(link.id, title, channel) } }
            if (link.startS > 0) "Playing it on the TV from ${link.startS / 60}:${"%02d".format(link.startS % 60)}" else "Playing it on the TV"
        }
        is com.lumera.app.os.SentLink.YouTubePlaylist -> {
            // (played from its first video, on in the list as a phone's YouTube app plays it)
            val page = youTubePage("https://www.youtube.com/playlist?list=${link.list}")
            val first = page?.let { Regex(""""videoId":"([A-Za-z0-9_-]{11})"""").find(it)?.groupValues?.get(1) }
            if (first == null) null
            else {
                val name = page.let(::ogTitle)
                openLink(context, com.lumera.app.os.SentLink.YouTube(first, list = link.list, index = 0))
                if (name != null) "Playing “$name” on the TV" else "Playing the playlist on the TV"
            }
        }
        is com.lumera.app.os.SentLink.YouTubeChannel -> {
            // By its id, or its handle looked up on its own page (the page's canonical link has the id)
            val page = if (link.channelId == null) youTubePage("https://www.youtube.com/${link.handle}") else null
            val id = link.channelId ?: page?.let { Regex("""youtube\.com/channel/(UC[A-Za-z0-9_-]{22})""").find(it)?.groupValues?.get(1) }
            if (id == null) null
            else {
                val name = page?.let(::ogTitle) ?: link.handle?.removePrefix("@") ?: "the channel"
                onMain {
                    context.startActivity(
                        Intent(context, com.lumera.app.youtube.YouTubeActivity::class.java)
                            .putExtra("open_channel", "$id|$name")
                            .putExtra("fromPhone", true)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                }
                "Opening $name on YouTube"
            }
        }
        is com.lumera.app.os.SentLink.YouTubeMusic -> {
            onMain {
                context.startActivity(
                    Intent(context, com.lumera.app.youtube.YouTubeActivity::class.java)
                        .putExtra("music", link.id)
                        .putExtra("fromPhone", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
            "Playing it on the TV"
        }
        is com.lumera.app.os.SentLink.Film -> {
            // Its kind from the link, else from Cinemeta (an IMDb page doesn't say film or series)
            val type = link.type ?: filmKind(link.id) ?: "movie"
            // (Neon Tokyo OS: the page stands with its name and its picture from the first frame,
            // whole-OS critic round 68: a known film opened on an empty page)
            val art = link.id.takeIf { com.lumera.app.os.NeonOs.active && it.startsWith("tt") }
            fun of(kind: String) = art?.let { "https://images.metahub.space/$kind/medium/$it/img" }.orEmpty()
            val opened = kotlinx.coroutines.runBlocking {
                com.lumera.app.handoff.HandoffOpen.showPage(context, link.id, type, name = title.orEmpty(), poster = of("poster"), background = of("background"), logo = of("logo"))
            }
            if (opened) (if (type == "series") "Opening the series in Neon Tokyo" else "Opening the film in Neon Tokyo") else null
        }
        is com.lumera.app.os.SentLink.Spotify -> {
            val uri = android.net.Uri.parse(link.url)
            val tries = listOf(
                Intent(Intent.ACTION_VIEW, uri).setPackage("com.spotify.tv.android"),
                Intent(Intent.ACTION_VIEW, uri).setPackage("com.spotify.music")
            )
            val pm = context.packageManager
            val intent = tries.firstOrNull { it.resolveActivity(pm) != null }
            if (intent == null) null
            else {
                onMain { runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                "Opening it in Spotify"
            }
        }
        is com.lumera.app.os.SentLink.Media -> {
            // A file or stream of its own: Neon Tokyo's player, named by the file (or the site for a stream)
            val file = android.net.Uri.decode(link.url.substringBefore('?').substringAfterLast('/')).substringBeforeLast('.')
            val title = file.takeUnless { it.isBlank() || it.lowercase() in setOf("index", "master", "playlist", "manifest", "stream", "video") }
                ?: android.net.Uri.parse(link.url).host.orEmpty().removePrefix("www.")
            startOnMain(context, Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                .putExtra(MainActivity.EXTRA_PLAY_URL, link.url)
                .putExtra(MainActivity.EXTRA_PLAY_TITLE, title))
            "Playing it on the TV"
        }
        is com.lumera.app.os.SentLink.Web -> openPage(context, link)
    }

    /**
     * Another site's page: the TV app that takes its links (Netflix for a netflix.com title, SVT
     * Play for svtplay.se), never a browser; with none, the page's own title is looked up in Neon
     * Tokyo's search (a film's page on any site finds the film). Null when neither works.
     */
    private fun openPage(context: Context, link: com.lumera.app.os.SentLink.Web): String? {
        val pm = context.packageManager
        val view = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link.url)).addCategory(Intent.CATEGORY_BROWSABLE)
        // (what takes any address at all is a browser: an app of the site's own takes this one only)
        val browsers = pm.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://neontokyo.invalid/")).addCategory(Intent.CATEGORY_BROWSABLE), 0
        ).map { it.activityInfo.packageName }.toSet()
        val app = pm.queryIntentActivities(view, 0)
            .map { it.activityInfo }
            .firstOrNull { it.packageName !in browsers && it.packageName != context.packageName }
        if (app != null) {
            val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(app.packageName, 0)).toString() }.getOrDefault(link.host)
            Log.i("PhoneRemote", "page of ${link.host} to ${app.packageName}")
            onMain { context.startActivity(Intent(view).setClassName(app.packageName, app.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return "Opening it in $label"
        }
        val title = pageTitle(link.url) ?: return null
        Log.i("PhoneRemote", "page of ${link.host} has no app here: searching for \u201C$title\u201D")
        neon(context, title)
        return "Looking for \u201C$title\u201D in Neon Tokyo"
    }

    /**
     * A page's own name for itself (og:title, else <title>), without the site's name after it
     * ("Dune: Part Two | Netflix" -> "Dune: Part Two"); null when the page can't be read in 3 s.
     */
    private fun pageTitle(url: String): String? = runCatching {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 1500; c.readTimeout = 1500
        c.instanceFollowRedirects = true
        try {
            if (c.responseCode !in 200..299) return@runCatching null
            // (the head is enough: the first 64 KB)
            val head = c.inputStream.bufferedReader().use { r ->
                val buf = CharArray(65_536); var n = 0
                while (n < buf.size) { val got = r.read(buf, n, buf.size - n); if (got < 0) break; n += got; if ("</head>" in String(buf, maxOf(0, n - got - 7), got + minOf(7, n - got))) break }
                String(buf, 0, n)
            }
            val og = Regex("""<meta[^>]+property=["']og:title["'][^>]*content=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)
                ?: Regex("""<meta[^>]+content=["']([^"']+)["'][^>]*property=["']og:title["']""", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)
            val raw = og ?: Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)
            raw?.let { androidx.core.text.HtmlCompat.fromHtml(it, androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY).toString() }
                ?.split(" | ", " - ", " \u2013 ", " \u2014 ")?.first()?.trim()
                ?.removePrefix("Watch ")?.trim()
                ?.takeIf { it.length in 2..120 }
        } finally { c.disconnect() }
    }.getOrNull()

    /**
     * Whether IMDb's [id] is a film or a series, by asking Cinemeta for it as a film first; null
     * when Cinemeta can't be reached. On the remote's own thread, so a slow answer only waits here.
     */
    /** A YouTube video's title and channel from oEmbed, or null (no answer in 2.5 s). */
    private fun videoName(id: String): Pair<String, String>? = runCatching {
        val c = java.net.URL("https://www.youtube.com/oembed?format=json&url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3D$id").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 1500; c.readTimeout = 1500
        try {
            if (c.responseCode != 200) return@runCatching null
            val json = org.json.JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            json.optString("title").takeIf { it.isNotBlank() }?.let { it to json.optString("author_name") }
        } finally { c.disconnect() }
    }.getOrNull()

    /**
     * A youtube.com page's HTML (a channel's, a playlist's), in four seconds at most, or null.
     * (Cookie SOCS=CAI is the consent page's "reject all": in the EU the page is otherwise that page.)
     */
    private fun youTubePage(url: String): String? = runCatching {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 2000; c.readTimeout = 2500
        c.setRequestProperty("Cookie", "SOCS=CAI")
        c.setRequestProperty("Accept-Language", "en")
        try {
            if (c.responseCode != 200) return@runCatching null
            c.inputStream.bufferedReader().use { r ->
                // (what's needed is near the top: 600 kB at most)
                val buf = CharArray(600_000); var n = 0
                while (n < buf.size) { val k = r.read(buf, n, buf.size - n); if (k < 0) break; n += k }
                String(buf, 0, n)
            }
        } finally { c.disconnect() }
    }.getOrNull()

    private fun ogTitle(html: String): String? =
        Regex("""<meta property="og:title" content="([^"]{1,200})"""").find(html)?.groupValues?.get(1)
            ?.let { androidx.core.text.HtmlCompat.fromHtml(it, androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim() }
            ?.takeIf { it.length in 1..120 }

    private fun filmKind(id: String): String? {
        fun has(type: String): Boolean? = runCatching {
            val c = java.net.URL("https://v3-cinemeta.strem.io/meta/$type/$id.json").openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 1800; c.readTimeout = 1800
            try {
                if (c.responseCode != 200) return@runCatching false
                val body = c.inputStream.bufferedReader().use { it.readText() }
                body.contains("\"meta\":{")
            } finally { c.disconnect() }
        }.getOrNull()
        return when {
            has("movie") == true -> "movie"
            has("series") == true -> "series"
            else -> null
        }
    }

    /** Neon Tokyo's Search tab with [query] in it. */
    private fun neon(context: Context, query: String) {
        // (Neon Tokyo OS: the OS's own search page, as Home's search opens it, not the film app's
        // Search tab with its side menu)
        if (com.lumera.app.os.NeonOs.active && !(RemoteSearch.visible && PhoneRemote.neonInFront)) RemoteSearch.standAlone()
        RemoteSearch.want(query)
        if (!(RemoteSearch.visible && PhoneRemote.neonInFront)) {
            startOnMain(context, Intent(context, MainActivity::class.java))
        }
    }

    fun apps(context: Context): JsonArray = JsonArray().apply {
        HomeApps.load(context).forEach { app ->
            add(JsonObject().apply {
                addProperty("pkg", app.packageName)
                addProperty("label", app.label)
            })
        }
    }

    /**
     * Neon Tokyo OS: the phone asks to share its screen. An Android phone: the firmware's receiver
     * opens, so Smart View (or the phone's Cast) lists the box at once; an iPhone, or a box with
     * no such receiver: the TV's sharing page, which says to pick the box. Answers what to tap
     * next on the phone, in the box's own name.
     */
    fun share(context: Context, android: Boolean, turnOn: Boolean = false, stop: Boolean = false): JsonObject {
        val out = JsonObject()
        // Stop from the phone's Share tab: the phone that shares is let go, the box stays on offer
        if (stop) {
            com.lumera.app.os.share.ScreenShare.engine?.letGo()
            com.lumera.app.os.share.ScreenShare.demo.value?.let { com.lumera.app.os.share.ScreenShare.demo.value = null }
            Log.i(TAG, "screen sharing stopped from a phone")
            return out.apply { addProperty("result", "ok"); addProperty("how", "Stopped. The TV is back to what it showed") }
        }
        com.lumera.app.os.WakeTv.fromPhone(context, "screen sharing from a phone")
        val share = com.lumera.app.os.share.ScreenShare
        val name = share.name(context)
        out.addProperty("name", name)
        // Off on the TV: the phone says so, and a second tap (turnOn) turns it on, the same
        // switch as Settings › Phone & sharing, so nobody walks to the TV for it
        if (!share.isOn(context) && turnOn) {
            share.setOn(context, true)
            Log.i(TAG, "screen sharing turned on from a phone")
        }
        if (!share.isOn(context)) {
            return out.apply {
                addProperty("result", "off")
                addProperty("how", "Screen sharing is off on the TV. Tap again to turn it on")
            }
        }
        if (android && com.lumera.app.os.share.RockchipWfd.open(context)) {
            // (the phone lists the box under its Wi-Fi Direct name, which may not be the box's)
            val listed = com.lumera.app.os.share.RockchipWfd.listedAs(context) ?: name
            return out.apply {
                addProperty("result", "ok")
                addProperty("listed", listed)
                // (a Pixel lists only Cast devices, and the page can't tell a Pixel from the rest:
                // its browser hides the model on plain http, fc4; so the words say it)
                addProperty("how", "Open Smart View or Screen cast on your phone and pick $listed. A Pixel can't share its screen here: in YouTube tap Cast")
            }
        }
        if (android) {
            // No receiver for an Android phone's screen on this box (the firmware's Miracast sink
            // didn't open): say what does work instead of "pick the box" in a list it isn't in
            Log.i(TAG, "share my screen: no receiver for an Android phone")
            return out.apply {
                addProperty("result", "none")
                addProperty("how", "This TV can't show an Android phone's screen yet. In YouTube tap Cast and pick $name, or send a link here")
            }
        }
        val page = Intent(context, com.lumera.app.launcher.NeonHomeActivity::class.java)
            .putExtra("share", "ready")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = startOnMain(context, page)
        Log.i(TAG, "share my screen: ${if (opened) "the TV's page is up" else "the TV's page did not open"}")
        return out.apply {
            addProperty("result", if (opened) "ok" else "none")
            addProperty("how", "Open Control Center, tap Screen Mirroring and pick $name")
        }
    }

    /** Neon Tokyo OS: plays the game the phone's search found ([PhoneFind]) by its key. */
    fun playGame(context: Context, key: String): String {
        val game = PhoneFind.allGames(context).firstOrNull { it.key == key } ?: return "none"
        com.lumera.app.os.WakeTv.fromPhone(context, "a game started from a phone")
        val pc = game.pc
        if (pc == null) onMain { com.lumera.app.launcher.playGame(context, game) }
        else com.lumera.app.os.PcWake.first(context, pc, waits = { NeonOverlayService.sentFromPhone("Waking ${pc.pcName}") }) { onMain { com.lumera.app.launcher.playGame(context, game) } }
        Log.i("PhoneRemote", "game from the phone: ${game.title} (${game.group})")
        NeonOverlayService.sentFromPhone("Starting ${game.title}")
        return "ok"
    }

    /**
     * Neon Tokyo OS: plays the live channel the phone's search found ([PhoneFind]), as the TV's
     * own search does: Live TV opens on it (after Who's watching?, when the box asks first).
     */
    fun live(context: Context, id: String): String {
        val channels = when (val s = com.lumera.app.livetv.LiveTv.state.value) {
            is com.lumera.app.livetv.LiveTv.State.Ready -> s.channels
            is com.lumera.app.livetv.LiveTv.State.Failed -> s.channels
            else -> emptyList()
        }
        val channel = channels.firstOrNull { it.id == id } ?: return "none"
        com.lumera.app.os.WakeTv.fromPhone(context, "a live channel from a phone")
        com.lumera.app.livetv.LiveTv.want(channel.id)
        onMain { HomeApps.start(context, Intent(context, com.lumera.app.MainActivity::class.java)) }
        Log.i("PhoneRemote", "live channel from the phone: ${channel.name}")
        NeonOverlayService.sentFromPhone("Tuning in ${channel.name}")
        return "ok"
    }

    /**
     * A reminder for a programme still to come, set (or taken off) from the phone's search: the
     * TV's notice comes up a minute before it starts, as one set in the guide. "on", "off", or
     * "none" when the guide no longer has it.
     */
    fun remind(context: Context, id: String, start: Long): String {
        val channels = when (val s = com.lumera.app.livetv.LiveTv.state.value) {
            is com.lumera.app.livetv.LiveTv.State.Ready -> s.channels
            is com.lumera.app.livetv.LiveTv.State.Failed -> s.channels
            else -> emptyList()
        }
        val channel = channels.firstOrNull { it.id == id } ?: return "none"
        val show = com.lumera.app.livetv.LiveTv.guide.value[channel.epgId]?.firstOrNull { it.start == start } ?: return "none"
        if (show.start <= System.currentTimeMillis()) return "none"
        val r = com.lumera.app.livetv.LiveReminders.Reminder(channel.id, channel.name, show.title, show.start)
        // (the list is Compose state the guide draws from: changed on the main thread)
        val on = java.util.concurrent.FutureTask(java.util.concurrent.Callable {
            com.lumera.app.livetv.LiveReminders.attach(context)
            com.lumera.app.livetv.LiveReminders.toggle(r)
        })
        onMain { on.run() }
        val set = runCatching { on.get(3, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(false)
        Log.i("PhoneRemote", "reminder from the phone ${if (set) "on" else "off"}: ${show.title} on ${channel.name}")
        if (set) NeonOverlayService.sentFromPhone("Reminder: ${show.title} at ${com.lumera.app.livetv.hhmm(show.start)}")
        return if (set) "on" else "off"
    }

    fun open(context: Context, pkg: String): String {
        com.lumera.app.os.WakeTv.fromPhone(context, "an app opened from a phone")
        if (!PhoneRemote.neonInFront && !NeonOverlayService.running) return "service"
        onMain { HomeApps.open(context, pkg) }
        return "ok"
    }

    private val icons = object : LruCache<String, ByteArray>(3 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray) = value.size
    }

    /** The app's TV banner (16:9) as a PNG, or its icon when it has none. */
    fun icon(context: Context, pkg: String): ByteArray? {
        icons.get(pkg)?.let { return it }
        val pm = context.packageManager
        val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return null
        val launch = pm.getLeanbackLaunchIntentForPackage(pkg)
        val banner = runCatching {
            launch?.let { pm.getActivityBanner(it) } ?: pm.getApplicationBanner(info)
        }.getOrNull()
        val drawable = banner ?: runCatching { pm.getApplicationIcon(info) }.getOrNull() ?: return null
        val (w, h) = if (banner != null) 320 to 180 else 192 to 192
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(Canvas(bitmap))
        val bytes = ByteArrayOutputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            it.toByteArray()
        }
        bitmap.recycle()
        icons.put(pkg, bytes)
        return bytes
    }

    private fun onMain(block: () -> Unit) {
        main.post { runCatching(block).onFailure { Log.w(TAG, "phone remote action", it) } }
    }

    private fun startOnMain(context: Context, intent: Intent): Boolean {
        onMain { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        return true
    }
}
