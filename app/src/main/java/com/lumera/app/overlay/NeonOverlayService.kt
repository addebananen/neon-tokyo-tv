package com.lumera.app.overlay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.tv.TvInputManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.asImageBitmap
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.lumera.app.control.CcPage
import com.lumera.app.control.ControlCenter
import com.lumera.app.control.Shortcuts
import com.lumera.app.launcher.BluetoothHelper
import com.lumera.app.launcher.SettingsHand
import com.lumera.app.remote_input.phone.PhoneRemote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Picture diagnostics and the gaming HUD, over whatever the TV shows.
 *
 * It is an accessibility service because that is the one way Android lets an app see the
 * remote's buttons while another app (a film, a console's input) is in front, and draw over it
 * without asking for the "draw over other apps" switch Google TV hides. It reads no screens:
 * it only watches the buttons for its two chords and which app is in front.
 *
 * Hold Up and Down together for 2 s: picture diagnostics. Hold Left and Right: the gaming HUD.
 * The same chord again, or Back for diagnostics, puts them away. Settings (or a held Home): the Control Center
 * ([ControlCenter]), which also holds the sleep timer.
 */
class NeonOverlayService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val chords = ChordDetector(ChordDetector.DEFAULT)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + com.lumera.app.os.OsHealth.guard("overlay"))
    private lateinit var probe: SignalProbe
    @Volatile
    private var control: ControlCenter? = null
    /** The hand that presses on the TV's settings pages for the Control Center, lent while this runs. */
    private val hand = SettingsHand(this) { handOff() }

    @Volatile
    private var foreground: String? = null
    /** The class of what is in front (Home among the app's own screens). */
    private var foregroundClass: String? = null
    /** Neon Tokyo OS: a USB stick with games noticed wherever the player is. */
    private var usbGames: UsbGames? = null
    @Volatile
    private var keyLagMs: Int? = null
    @Volatile
    private var gestures = true

    /*
     * The remote's buttons on a thread of their own. A service that filters keys holds up every
     * press on the TV until it answers, and Android hands it each press on the app's main thread,
     * the same one Neon Home and the Neon Tokyo app draw on. While those were busy, as just after
     * coming back from an app, every press anywhere on the TV waited for them, up to half a
     * second each. So the presses come here instead and are answered at once; only the few that
     * are the Control Center's or diagnostics' go over to the main thread, ahead of anything
     * queued there.
     */
    private var keyThread: HandlerThread? = null
    @Volatile
    private var keysOwnThread = false
    private var bindFound = false

    private fun keyLooper(): Looper =
        keyThread?.looper ?: com.lumera.app.os.OsLane("NeonKeys", Process.THREAD_PRIORITY_URGENT_DISPLAY).also {
            it.start()
            keyThread = it
        }.looper

    /** True only for the call AccessibilityService.onBind makes for the looper its callbacks run on. */
    private fun forOnBind(): Boolean {
        if (bindFound) return false
        val bind = Throwable().stackTrace.any {
            it.methodName == "onBind" && it.className == AccessibilityService::class.java.name
        }
        if (bind) {
            bindFound = true
            keysOwnThread = true
        }
        return bind
    }

    // Android 14 asks for an executor, Android 11 to 13 for a looper; anything else asking still gets the main one
    @androidx.annotation.RequiresApi(28)
    override fun getMainExecutor(): Executor {
        if (!forOnBind()) return super.getMainExecutor()
        val keys = Handler(keyLooper())
        return Executor { keys.post(it) }
    }

    override fun getMainLooper(): Looper = if (forOnBind()) keyLooper() else super.getMainLooper()

    /** Where the chord timer runs: wherever the presses come. */
    private val keyHandler: Handler by lazy { if (keysOwnThread) Handler(keyLooper()) else handler }

    /** Runs [block] on the main thread now and waits for it, for no longer than [timeoutMs]. */
    private fun <T> onMainNow(timeoutMs: Long, fallback: T, takenMs: Long = TAKEN_WAIT_MS, block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val state = AtomicInteger(0) // 0 waiting, 1 taken by the main thread, 2 given up
        val done = CountDownLatch(1)
        val result = arrayOfNulls<Any?>(1)
        result[0] = fallback
        handler.postAtFrontOfQueue {
            if (!state.compareAndSet(0, 1)) return@postAtFrontOfQueue
            try {
                result[0] = block()
            } finally {
                done.countDown()
            }
        }
        if (!done.await(timeoutMs, TimeUnit.MILLISECONDS)) {
            // Too busy: the press goes on to the TV as if nothing here wanted it
            if (state.compareAndSet(0, 2)) return fallback
            // The main thread took it just now: its answer is waited for, but not for ever (Neon
            // Tokyo OS: a main thread held up in the middle of it, as by hwui's RenderThread on
            // the emulator, froze every key after it: the speed critic, round 5)
            if (com.lumera.app.os.NeonOs.active) {
                if (!done.await(takenMs, TimeUnit.MILLISECONDS)) {
                    Log.w(TAG, "key filter: the main thread took a press and has not answered in ${timeoutMs + takenMs} ms; it goes on")
                    return fallback
                }
            } else {
                done.await()
            }
        }
        @Suppress("UNCHECKED_CAST")
        return result[0] as T
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else handler.post(block)
    }

    /** Diagnostics are up, or Back went down on them: Back is theirs. Read on the key thread. */
    @Volatile
    private var backIsOurs = false

    private fun publishBack() {
        backIsOurs = diagnostics != null || backHeld
    }

    private val report = mutableStateOf<SignalReport?>(null)
    private val hudLeft = mutableStateOf(1f)
    private var diagnostics: OverlayWindow? = null
    private var hud: OverlayWindow? = null
    private var live: Job? = null
    private var hudTimer: Job? = null
    /** Back went down while diagnostics showed: its release is ours too. */
    private var backHeld = false
    /** A console was just started from Neon Home: the HUD comes when its input shows. */
    private var hudWhenConsole = 0L

    /**
     * From a PC: `adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show diagnostics|hud|off|report`.
     * `--es show control` opens the Control Center (the Siri Remote's held TV button sends it), and
     * `control:audio|wifi|profiles|sleep` opens it on that page; `--es devices "AirPods,JBL"`
     * fills its sound list for a preview.
     */
    private val fromAdb = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getStringExtra("show")) {
                "diagnostics" -> showDiagnostics()
                "hud" -> showHud()
                "off" -> { hideDiagnostics(); hideHud(); control?.close() }
                "control" -> control?.toggle()
                // What diagnostics read now, printed by am broadcast
                "control:audio", "control:wifi", "control:profiles", "control:sleep", "control:eq", "control:picture", "control:modes", "control:notices", "control:main", "control:playing" -> {
                    val page = when (intent.getStringExtra("show")) {
                        "control:audio" -> CcPage.Audio
                        "control:wifi" -> CcPage.Wifi
                        "control:profiles" -> CcPage.Profiles
                        "control:sleep" -> CcPage.Sleep
                        "control:eq" -> CcPage.Eq
                        "control:picture" -> CcPage.Picture
                        "control:modes" -> CcPage.Modes
                        "control:notices" -> CcPage.Notices
                        "control:playing" -> CcPage.Playing
                        else -> CcPage.Main
                    }
                    val devices = intent.getStringExtra("devices")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
                    // (Neon Tokyo OS, for the CI: a stand-in for what plays, a button in focus)
                    val focus = intent.getStringExtra("focus")?.let { f -> com.lumera.app.control.CcItem.entries.firstOrNull { it.name.equals(f, ignoreCase = true) } }
                    control?.open(page, devices, intent.getStringExtra("nowplaying"), focus)
                }
                // Neon Tokyo OS: a sentence to the assistant as text, and its faces, for the CI
                "assist:say" -> com.lumera.app.assist.Assist.told(intent.getStringExtra("text").orEmpty())
                "assist:meet" -> com.lumera.app.assist.Assist.meet(com.lumera.app.assist.AssistVoice.of(intent.getStringExtra("text")), swedish = true)
                "assist:press" -> com.lumera.app.assist.Assist.begin()
                // (the button held for two and a half seconds, and let go)
                "assist:hold" -> { com.lumera.app.assist.Assist.press(); android.os.Handler(mainLooper).postDelayed({ com.lumera.app.assist.Assist.release() }, 2_500L) }
                "assist:close" -> com.lumera.app.assist.Assist.close()
                "assist:face" -> com.lumera.app.assist.AssistDemo.show(this@NeonOverlayService, intent.getStringExtra("text").orEmpty())
                "report" -> resultData = Dumps.readings(build(layer = null, audioMs = AudioLatency.recent()))
                // Neon Tokyo OS, the CI's Home press (keys from adb never reach this filter): as the
                // remote's does, the app's screen is asked for first, then the system goes Home;
                // "home:twice" presses it again a moment later, as a double press does
                // The presses are counted at the moments a remote's would go down, not when this
                // thread gets round to them: Home shares it, and while Home zooms the second
                // can run a second late, which would read as two single presses
                "home", "home:twice" -> if (com.lumera.app.os.NeonOs.active) {
                    switcherShots.leaving()
                    val at = SystemClock.uptimeMillis()
                    handler.postDelayed({ com.lumera.app.launcher.HomePress.pressed(at + 40L); performGlobalAction(GLOBAL_ACTION_HOME) }, 40L)
                    if (intent.getStringExtra("show") == "home:twice") handler.postDelayed({ com.lumera.app.launcher.HomePress.pressed(at + 300L); performGlobalAction(GLOBAL_ACTION_HOME) }, 300L)
                }
                // Neon Tokyo OS: the game mode and controller banners, for the CI's screenshots
                "banner:game" -> showBanner(BannerNote(com.lumera.app.launcher.Glyph.Pulse, "Game mode", "On · low latency"), holdMs = 25_000L)
                "banner:pad" -> showBanner(BannerNote(com.lumera.app.launcher.Glyph.Gamepad, "DualSense", "Connected", 80), holdMs = 25_000L)
                // Neon Tokyo OS: the game bar over a game, for the CI's screenshots (no game there:
                // RetroArch by name, 42 minutes in, a DualSense's marks)
                "gamebar" -> {
                    // (the emulator may have been up less than that: then as long as it has)
                    com.lumera.app.os.OsGames.since = (SystemClock.elapsedRealtime() - 42 * 60_000L).coerceAtLeast(1L)
                    // (and the stand-in pads, so the bar shows its controllers and their batteries,
                    // as the Games tab does: round 23 saw a bar with none)
                    com.lumera.app.os.OsGames.demo = true
                    openGameBar(intent.getStringExtra("pkg") ?: "com.retroarch", -1, idleMs = 25_000L)
                }
                // The game bar's Create, for the CI: the screen kept as a picture (of whatever shows)
                "capture" -> if (com.lumera.app.os.NeonOs.active) captureGame(intent.getStringExtra("game") ?: DEMO_GAME, holdMs = 25_000L)
                // Instant replay for the CI: Android's yes (the emulator's app-op says it without a
                // dialog), recorded at once whatever is in front; then the last seconds kept as a clip
                "replay:test" -> if (com.lumera.app.os.NeonOs.active) GameClips.turnOn(this@NeonOverlayService, quiet = true, test = true)
                "clip" -> if (com.lumera.app.os.NeonOs.active) clipGame(intent.getStringExtra("game") ?: DEMO_GAME, holdMs = 25_000L)
                "replay:off" -> if (com.lumera.app.os.NeonOs.active) GameClips.setSeconds(this@NeonOverlayService, 0)
                "gamebar:off" -> gameBar?.close()
                // (the CI: other apps' banners held this long, `--es ms 25000`, for its slow emulator)
                "banner:hold" -> OsBanners.testHoldMs = intent.getStringExtra("ms")?.toLongOrNull() ?: 0L
                // Neon Tokyo OS, for the CI: a button of the remote inside the open Control Center
                // (`--es key DPAD_DOWN`; keys from adb never reach this filter)
                // (`--es key HOLD`: OK held, as long as it takes to pick a round button up)
                "control:key" -> if (com.lumera.app.os.NeonOs.active && intent.getStringExtra("key") == "HOLD") {
                    val t = SystemClock.uptimeMillis()
                    control?.onKey(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
                    handler.postDelayed({ control?.onKey(KeyEvent(t, t + 900, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0)) }, 900L)
                } else if (com.lumera.app.os.NeonOs.active) {
                    val code = KeyEvent.keyCodeFromString("KEYCODE_" + (intent.getStringExtra("key") ?: ""))
                    if (code != KeyEvent.KEYCODE_UNKNOWN) {
                        val t = SystemClock.uptimeMillis()
                        control?.onKey(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
                        control?.onKey(KeyEvent(t, t + 60, KeyEvent.ACTION_UP, code, 0))
                    }
                }
                // The remote's volume over Home, for the CI (its keys skip this filter)
                "volume:up", "volume:down", "volume:mute" -> if (com.lumera.app.os.NeonOs.box) {
                    val code = when (intent.getStringExtra("show")) { "volume:up" -> KeyEvent.KEYCODE_VOLUME_UP; "volume:down" -> KeyEvent.KEYCODE_VOLUME_DOWN; else -> KeyEvent.KEYCODE_VOLUME_MUTE }
                    val took = com.lumera.app.launcher.WaterLine.key(this@NeonOverlayService, KeyEvent(KeyEvent.ACTION_DOWN, code))
                    com.lumera.app.launcher.WaterLine.key(this@NeonOverlayService, KeyEvent(KeyEvent.ACTION_UP, code))
                    Log.i(TAG, "volume key: ${if (took) "Home's" else "the system's"}")
                }
                // And whose a number key is over what is in front (`--es key 5`), for the CI: its keys
                // skip this filter, so the film's and Live TV's own were dead on the box only
                "digit" -> if (com.lumera.app.os.NeonOs.active) {
                    val n = intent.getStringExtra("key")?.toIntOrNull()?.coerceIn(0, 9) ?: 5
                    keyHandler.post {
                        val ours = digitIsOursNow(KeyEvent.KEYCODE_0 + n)
                        Log.i(TAG, "number key $n: ${if (ours) "the box's shortcut" else if (OwnDigits.wanted) "the screen's own" else "typed"}")
                    }
                }
                // The bar's R1, for the CI: the volume a step up, said in the bar
                "gamebar:vol" -> gameBar?.takeIf { it.isOpen }?.key(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_R1))
                // The bar's R2 over a classic game, for the CI: the game saved where it is
                "gamebar:save" -> gameBar?.takeIf { it.isOpen }?.key(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_R2))
                // Neon Tokyo OS: the banner a sound device shows as it connects (`--es devices "AirPods Pro"`)
                "banner" -> {
                    val name = intent.getStringExtra("devices")?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: "AirPods Pro"
                    // held longer for the slow test emulator, which takes seconds to draw a 4K window
                    showBanner(BannerNote(OsBanners.glyphOf(com.lumera.app.launcher.BtRules.previewKind(name)), name, "Connected", 98), holdMs = 25_000L)
                }
            }
        }
    }

    private val checkChord = Runnable {
        chords.due(SystemClock.uptimeMillis())?.let { onMain { fire(it.action) } }
    }

    override fun onServiceConnected() = onMain { connected() }

    /** Reminders the banner has said, so each comes up once. */
    private val remindersSaid = HashSet<String>()

    /**
     * Neon Tokyo OS: a reminder's programme about to start, said by the banner over whatever is on
     * (a reminder set from a phone, or in the guide before leaving Live TV); while a Live TV screen
     * shows, its own notice stands there instead. It also stays in the Control Center's notices.
     */
    private val reminderTick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val live = com.lumera.app.livetv.LiveReminders
            live.sweep(now)
            val r = live.dueQuietly(now)
            if (r != null && now - live.askedAt > 8_000) {
                val key = "${r.channelId}@${r.start}"
                if (remindersSaid.add(key)) {
                    val mins = ((r.start - now + 59_999) / 60_000).toInt()
                    val title = if (r.start <= now) "Starting now" else if (mins <= 1) "Starting in a minute" else "Starting in $mins min"
                    Log.i(TAG, "reminder banner: ${r.title} on ${r.channelName}")
                    showBanner(BannerNote(com.lumera.app.launcher.Glyph.LiveTv, title, "${r.title} · ${r.channelName} · in Live TV"), REMINDER_BANNER_MS)
                }
            }
            // (none left: the tick rests until one is set, rather than wake the box every 15 s
            // all day and all night for nothing: the speed critic, round 11)
            if (live.all.isNotEmpty()) handler.postDelayed(this, REMINDER_TICK_MS)
        }
    }

    /**
     * Neon Tokyo OS: the hour to call somebody in another city, asked for on their widget
     * ([com.lumera.app.launcher.HomeCalls]), said over whatever is on. One the box slept through is
     * only kept among the notices. Looked at again every ten minutes at the most, for a clock that
     * was set or a box that rested.
     */
    private val callTick = object : Runnable {
        override fun run() {
            handler.removeCallbacks(this)
            val calls = com.lumera.app.launcher.HomeCalls
            val now = System.currentTimeMillis()
            calls.due(this@NeonOverlayService, now).forEach { c ->
                Log.i(TAG, "call reminder: ${c.words}")
                if (now - c.at < calls.LATE_MS) showBanner(BannerNote(com.lumera.app.launcher.Glyph.Phone, c.title, c.words), REMINDER_BANNER_MS)
                else com.lumera.app.os.OsNotices.add(this@NeonOverlayService, com.lumera.app.launcher.Glyph.Phone, c.title, c.words)
            }
            val next = calls.all(this@NeonOverlayService).firstOrNull() ?: return
            handler.postDelayed(this, (next.at - now).coerceIn(1_000L, 10 * 60_000L))
        }
    }

    private fun connected() {
        probe = SignalProbe(this)
        gestures = OverlayPrefs.gestures(this)
        instance = this
        control?.detach()
        control = ControlCenter(this, object : ControlCenter.Actions {
            override fun diagnostics() = showDiagnostics()
            override fun hud() = showHud()
        }).also { it.attach() }
        BluetoothHelper.lent = hand
        // The equalizer's saved sound comes back with the service, and follows the output from here on
        com.lumera.app.control.NeonEq.start(this)
        // Only the shell and the system hold DUMP, so no app can open the overlays this way
        runCatching { unregisterReceiver(fromAdb) }
        ContextCompat.registerReceiver(this, fromAdb, IntentFilter(ACTION_ADB), "android.permission.DUMP", handler, ContextCompat.RECEIVER_EXPORTED)
        listenBluetooth()
        // (games and their controllers: the SK3 box only; the TCL's Google TV app has no Games)
        if (com.lumera.app.os.NeonOs.box) {
            gameMode?.release()
            gameMode = GameMode(this) { showBanner(it) }
            com.lumera.app.os.OsGames.modeNow = com.lumera.app.os.OsGames.mode(this)
            listenControllers()
            usbGames?.stop()
            usbGames = UsbGames(this, { foreground == packageName && foregroundClass?.endsWith("NeonHomeActivity") == true }) { showBanner(it) }
                .also { it.start() }
        }
        // Neon Tokyo OS: started again behind a game (the box short of memory), it heard of no window
        // and took the game for Home: no low latency, no replay, no play time, and a pad's Guide
        // button left the game (the speed critic, round 17). Asked off the main thread: the app in
        // front answers, in its own time
        if (com.lumera.app.os.NeonOs.active && foreground == null) handler.postDelayed({
            if (foreground == null) Thread({
                val pkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull() ?: return@Thread
                handler.post {
                    if (foreground == null) {
                        Log.i(TAG, "in front as the service came up: $pkg")
                        windowChanged(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, pkg, null)
                    }
                }
            }, "neon-front").start()
        }, 1_000L)
        // Neon Tokyo OS: reminders for programmes kept across restarts, and said over any app
        if (com.lumera.app.os.NeonOs.active) {
            com.lumera.app.livetv.LiveReminders.attach(this)
            com.lumera.app.livetv.LiveReminders.onSet = {
                handler.post {
                    handler.removeCallbacks(reminderTick)
                    handler.postDelayed(reminderTick, REMINDER_TICK_MS)
                }
            }
            handler.removeCallbacks(reminderTick)
            handler.postDelayed(reminderTick, REMINDER_TICK_MS)
        }
        // The calls asked for on a city's widget
        if (com.lumera.app.os.NeonOs.box) {
            com.lumera.app.launcher.HomeCalls.onChange = { handler.post(callTick) }
            handler.removeCallbacks(callTick)
            handler.postDelayed(callTick, 4_000L)
        }
        // The assistant and its island: timers, what the calendar has next, and the voice
        if (com.lumera.app.assist.Assist.can) { island?.stop(); island = com.lumera.app.assist.IslandKeeper(this, handler, scope).also { it.start() } }
        // The phone remote's page runs as long as this does, and steers the TV through it
        PhoneRemote.ensureRunning()
        if (PhoneRemote.phones.value > 0) watchFieldsNow(true)
        Log.i(TAG, "Connected, chords ${if (gestures) "on" else "off"}, keys on ${if (keysOwnThread) "their own thread" else "the main thread"}")
    }

    /**
     * Neon Tokyo OS: a controller whose Guide button comes as Home (8BitDo pads in their X-input
     * or Switch modes) is read as the Guide button while a game is in front, so it brings the game
     * bar down as a DualSense's PS button does (held, it still goes Home); function critic 6.
     */
    private fun padGuide(e: KeyEvent): KeyEvent {
        if (e.keyCode != KeyEvent.KEYCODE_HOME || !com.lumera.app.os.NeonOs.active) return e
        // (by the device it came from, not the event's source: many pads, 8BitDo's among them,
        // send Home from their consumer-control part as a keyboard's key; function critic 7)
        val fromPad = (e.source and android.view.InputDevice.SOURCE_GAMEPAD) == android.view.InputDevice.SOURCE_GAMEPAD ||
            com.lumera.app.os.OsGames.isPadsOwn(android.view.InputDevice.getDevice(e.deviceId))
        if (!fromPad) return e
        if (com.lumera.app.os.OsGames.inFront == null && gameBar?.isOpen != true) return e
        return KeyEvent(e.downTime, e.eventTime, e.action, KeyEvent.KEYCODE_BUTTON_MODE, e.repeatCount, e.metaState, e.deviceId, e.scanCode, e.flags, e.source)
    }

    @Volatile private var island: com.lumera.app.assist.IslandKeeper? = null

    override fun onKeyEvent(raw: KeyEvent): Boolean {
        val event = padGuide(raw)
        val began = SystemClock.uptimeMillis()
        // Neon Tokyo OS: somebody tries the buttons in the guided start, and Home is theirs to press
        if (com.lumera.app.launcher.OsPractice.key(event)) return true
        GameMode.key(event, began)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            keyLagMs = (SystemClock.uptimeMillis() - event.eventTime).toInt().takeIf { it in 0..2_000 }
        }
        val code = event.keyCode
        // Neon Tokyo OS: someone is here (music left playing asks no one asleep: YtNight)
        if (event.action == KeyEvent.ACTION_DOWN && com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.YtNight.boxKey()
        // (and what opens under a held picture is seen as soon as they press on: Home, Back, an arrow)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && OpeningHold.up) OpeningHold.key(code)
        if (OpeningHold.takes(event)) return true
        // Neon Tokyo OS: Home going down over an app has the app's screen taken at once, for Home
        // to zoom out of (before the system acts on the key, while the app still shows)
        if (code == KeyEvent.KEYCODE_HOME && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            com.lumera.app.os.NeonOs.active
        ) {
            switcherShots.leaving()
            if (GameHold.up) onMain { GameHold.lift("Home pressed") }
            // One press or two, counted as the remote's own presses go down: a remote of its own, or
            // the TV's remote over HDMI-CEC; not the Home presses this service makes for the TV,
            // which come back through here as a keyboard of no device
            val cec = (event.source and android.view.InputDevice.SOURCE_HDMI) == android.view.InputDevice.SOURCE_HDMI
            if (event.deviceId != android.view.KeyCharacterMap.VIRTUAL_KEYBOARD || cec) com.lumera.app.launcher.HomePress.pressed(event.eventTime)
        }
        // Neon Tokyo OS (games): the remote's Home over a classic game with no menu up keeps the
        // game where it is first (its auto slot written while RetroArch still has the focus), then
        // goes Home, as the menu's Home does; a second press while it is kept is owed and made
        // after, so twice still opens the app switcher (function critic 10: the usual way out
        // skipped the save). Never the Home presses this service makes itself (a keyboard of no device).
        if (code == KeyEvent.KEYCODE_HOME && com.lumera.app.os.NeonOs.box && gameBar?.isOpen != true && control?.engaged != true && !fromPad(event) &&
            (event.deviceId != android.view.KeyCharacterMap.VIRTUAL_KEYBOARD || (event.source and android.view.InputDevice.SOURCE_HDMI) == android.view.InputDevice.SOURCE_HDMI)
        ) {
            val game = com.lumera.app.os.OsGames.inFront
            if (homesOwed.get() > 0 || (game != null && com.lumera.app.os.OsGames.serviceOf(game)?.name == "RetroArch")) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && homesOwed.getAndIncrement() == 0) {
                    // (Home either way within 4 s, kept or not: a keep that never answered must
                    // never leave the remote's Home swallowed)
                    // (once: the 4 s of one press ran out over the next one's keep)
                    val gone = java.util.concurrent.atomic.AtomicBoolean(false)
                    val go = go@{
                        if (!gone.compareAndSet(false, true)) return@go
                        val n = homesOwed.getAndSet(0)
                        repeat(n.coerceAtMost(2)) { i -> handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 40L + i * 260L) }
                    }
                    onMain { homeVeil.down() }
                    GameBar.keepThen(game) { go() }
                    handler.postDelayed({ go() }, 4_000L)
                }
                return true
            }
        }
        // Neon Tokyo OS: the button one talks with, and a timer that rings
        if (island?.key(event) == true) return true
        // Neon Tokyo OS: an open panel of another part of the OS takes the remote first (the bass &
        // guitar mode's, see keyFirst)
        if (com.lumera.app.os.NeonOs.active) keyFirst?.invoke(event)?.let { return it }
        // Neon Tokyo OS: the living room was quiet while its sound was out with a phone: volume up, and it is back
        if (code == KeyEvent.KEYCODE_VOLUME_UP && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) com.lumera.app.remote_input.phone.PhoneSound.loud()
        // Neon Tokyo OS: on Home the volume is the water's level, not the system's bar over the picture
        if (com.lumera.app.os.NeonOs.box && gameBar?.isOpen != true && control?.engaged != true && com.lumera.app.launcher.WaterLine.key(this, event)) return true
        // Neon Tokyo OS: a controller's Guide button (the Xbox button, the PS button) is the remote's
        // Home: once goes Home, twice opens the app switcher, as on the remote
        // In a game the button is the game's (Steam Link's Steam button, a menu in RetroArch): there
        // holding it a moment leaves for Home instead
        // Neon Tokyo OS: while the game bar is up every press is its own (the remote's Home goes
        // Home as ever, and takes the bar with it)
        val bar = gameBar
        if (bar != null && bar.isOpen && com.lumera.app.os.NeonOs.active) {
            // (the volume stays the TV's own, as in the Control Center: the remote's volume and mute
            // did nothing for as long as the menu was up; the speed critic, round 18)
            if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE) return false
            // (over a classic game, the remote's Home keeps the game where it is first, as the
            // menu's own Home does: function critic 9)
            if (code == KeyEvent.KEYCODE_HOME && bar.overClassic) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    barKeyUp = code
                    handler.post { bar.homeAsked() }
                }
                return true
            }
            if (code == KeyEvent.KEYCODE_HOME) handler.post { bar.close() }
            else {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    barKeyUp = code
                    val copy = KeyEvent(event)
                    handler.post { bar.key(copy) }
                } else if (event.action == KeyEvent.ACTION_UP) {
                    // (the let-go too: Create pressed and let go is a screenshot, held a clip, and
                    // the menu tells them apart only by the let-go; function critic 9 found every
                    // short press from a pad taken as held, the CI's keys reaching the window instead)
                    if (code == barKeyUp) barKeyUp = -1
                    val copy = KeyEvent(event)
                    handler.post { bar.key(copy) }
                }
                return true
            }
        }
        if (event.action == KeyEvent.ACTION_UP && code == barKeyUp) {
            barKeyUp = -1
            return true
        }
        // (Home's controller test has the button while it is up, to be tried like the rest: a press
        // lights it, held it still goes Home; an 8BitDo's comes as Home; function critic 13)
        if (com.lumera.app.launcher.PadTestGuide.open && com.lumera.app.os.NeonOs.box && com.lumera.app.os.OsGames.inFront == null &&
            foreground == packageName && (code == KeyEvent.KEYCODE_BUTTON_MODE ||
                (code == KeyEvent.KEYCODE_HOME && com.lumera.app.os.OsGames.isPadsOwn(android.view.InputDevice.getDevice(event.deviceId))))
        ) {
            val isDown = event.action == KeyEvent.ACTION_DOWN
            if (isDown && event.repeatCount > 0) return true
            keyHandler.removeCallbacks(guideHeld)
            if (isDown) { guideFired = false; keyHandler.postDelayed(guideHeld, GUIDE_HOLD_MS) } else guideFired = false
            handler.post { com.lumera.app.launcher.PadTestGuide.key(isDown) }
            return true
        }
        if (code == KeyEvent.KEYCODE_BUTTON_MODE && com.lumera.app.os.NeonOs.box) {
            val game = com.lumera.app.os.OsGames.inFront
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                guideFired = false
                if (game != null) {
                    keyHandler.removeCallbacks(guideHeld)
                    keyHandler.postDelayed(guideHeld, GUIDE_HOLD_MS)
                    // A game streamed from elsewhere has its own guide on this button (Steam's),
                    // as has any game whose options give the button back to it
                    if (!com.lumera.app.os.OsGames.barFor(this, game)) {
                        // (a Guide that is Android's Home underneath, an 8BitDo's, never reaches
                        // the game: let through, it went Home and ended the PC's stream. It
                        // brings the menu down instead, held it still goes Home; function critic 13)
                        if (raw.keyCode == KeyEvent.KEYCODE_HOME) { guideBar = true; return true }
                        guideToGame = true
                        return false
                    }
                    // Any other game: a short press brings the game bar down as it is let go
                    guideBar = true
                    return true
                }
                guideDown = true
                goHomeFromPad(event.eventTime)
                return true
            }
            if (event.action == KeyEvent.ACTION_UP) {
                keyHandler.removeCallbacks(guideHeld)
                // (its press went to the game, a PC's stream: so does its let-go, held or not, or
                // the PC saw Guide held down for good; function critic 12)
                if (guideToGame) { guideToGame = false; guideFired = false; return false }
                if (guideBar) {
                    guideBar = false
                    val fired = guideFired
                    guideFired = false
                    val pad = event.deviceId
                    if (!fired && game != null) handler.post { openGameBar(game, pad) }
                    return true
                }
            }
            if (guideBar) return true
            if (guideDown || guideFired) {
                if (event.action == KeyEvent.ACTION_UP) { guideDown = false; guideFired = false }
                return true
            }
            return false
        }
        // Neon Tokyo OS (games): the remote's Back over a classic game in RetroArch brings the game
        // menu down (paused, to save, load or quit), as Back does in any TV app, never RetroArch's
        // own menu (function critic round 2). A controller's buttons stay the game's.
        if (code == KeyEvent.KEYCODE_BACK && com.lumera.app.os.NeonOs.active && !fromPad(event)) {
            val game = com.lumera.app.os.OsGames.inFront
            // (and over Dolphin's game itself, function critic 12, only there: on Dolphin's own
            // lists, settings and dialogs Back stays Dolphin's, and once the menu's "Dolphin's menu"
            // card asks for it, the Back it sends goes through to the game; function critic 13)
            val dolphinGame = game == com.lumera.app.os.RetroLibrary.DOLPHIN && foregroundClass?.contains("EmulationActivity") == true
            if (game == com.lumera.app.os.RetroLibrary.DOLPHIN && passBackUntil > SystemClock.uptimeMillis()) {
                if (event.action == KeyEvent.ACTION_UP) passBackUntil = 0L
                return false
            }
            if (game != null && (com.lumera.app.os.OsGames.serviceOf(game)?.name == "RetroArch" || dolphinGame) && (control?.engaged != true)) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    backToMenu = true
                    return true
                }
                if (event.action == KeyEvent.ACTION_UP && backToMenu) {
                    backToMenu = false
                    val device = event.deviceId
                    handler.post { openGameBar(game, device) }
                    return true
                }
                if (backToMenu) return true
            }
        }
        // Only a press the Control Center or diagnostics may want waits for the main thread
        // A number key is weighed on every press, so its release always follows the press
        val digit = digitIsOurs(event)
        val theirs = code == KeyEvent.KEYCODE_HOME || code == KeyEvent.KEYCODE_SETTINGS ||
            control?.engaged == true || (code == KeyEvent.KEYCODE_BACK && backIsOurs) || digit
        // Neon Tokyo OS: one deadline for the whole press, inside the 500 ms Android gives this
        // service before it sends the press on by itself; a digit's field ask (up to 250 ms)
        // comes out of it (the speed critic, round 7: 250 + 300 + 150 ms let a digit open a
        // panel and reach the app as well)
        if (theirs) {
            val wait: Long
            val taken: Long
            var late = false
            if (com.lumera.app.os.NeonOs.active) {
                // (counted from the press itself, not from when this thread got to it: a repeat
                // queued behind a slow press had its 500 ms running already, the speed critic,
                // round 8; a clock that makes no sense falls back to the arrival here)
                val now = SystemClock.uptimeMillis()
                val since = (now - event.eventTime).takeIf { it in 0..2_000 } ?: (now - began)
                val left = KEY_BUDGET_MS - since
                late = left < KEY_LATE_MS
                wait = minOf(MAIN_WAIT_MS, left - KEY_MIN_WAIT_MS).coerceAtLeast(KEY_MIN_WAIT_MS)
                taken = (left - wait).coerceIn(KEY_MIN_WAIT_MS, TAKEN_WAIT_MS)
            } else {
                wait = MAIN_WAIT_MS
                taken = TAKEN_WAIT_MS
            }
            // (too late to weigh: Android sends it on by itself in a moment, so it is not also
            // acted on here)
            if (late) Log.i(TAG, "key filter: ${KeyEvent.keyCodeToString(code)} came too late to weigh, it goes on")
            else onMainNow<Boolean?>(wait, null, taken) { panelKey(event) }?.let { return it }
        }
        if (!gestures) return false
        val consume = chords.onKey(code, event.action, event.repeatCount, event.eventTime)
        val armed = chords.armed
        keyHandler.removeCallbacks(checkChord)
        if (armed != null) {
            val wait = (chords.armedAt + armed.holdMs - SystemClock.uptimeMillis()).coerceAtLeast(0L)
            keyHandler.postDelayed(checkChord, wait)
        }
        return consume
    }

    /**
     * The number keys are shortcuts over any app (1 sound, 2 equalizer...), except where they pick
     * a channel (the TV's tuner and IPTV apps, unless a console Neon Home started is what shows
     * there), in our own screens that use them ([OwnDigits]) and while a text field has the focus.
     */
    private fun digitIsOurs(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code !in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) return false
        // Decided once as the key goes down: the release and repeats follow without asking the
        // app again, and a press and its release never end up in different places
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return code == digitOwned
        digitOwned = if (digitIsOursNow(code)) code else -1
        return code == digitOwned
    }

    @Volatile private var digitOwned = -1

    private fun digitIsOursNow(code: Int): Boolean {
        if (!OverlayPrefs.numberKeys(this)) return false
        val front = foreground
        if (front != null && front in Shortcuts.CHANNEL_APPS) return ConsoleSession.last?.tvApp == front
        // (the box's own Live TV, films and Bass Dojo use them: OwnDigits)
        if (com.lumera.app.os.NeonOs.active && front == packageName && control?.engaged != true && OwnDigits.wanted) return false
        // Typing digits (a PIN, a Wi-Fi password, a number in a search) keeps them: a field has the focus
        if (if (com.lumera.app.os.NeonOs.active) fieldFocusedWithin(FIELD_ASK_MS) != false else focusedField() != null) return false
        return true
    }

    /**
     * Whether a text field has the focus, asked of the app in front on a thread of its own and
     * waited for [ms] at most: the question goes into that app, and an app that is busy or hung
     * kept it (and every key on the TV behind it) for up to 5 s. No answer in time: null, and the
     * digit goes on to the app, as if a field had it.
     */
    private fun fieldFocusedWithin(ms: Long): Boolean? {
        // An ask still out (the app in front is hung): no new one queued behind it, the answer is
        // "don't know" at once, so a row of digit presses doesn't wait 250 ms each
        fieldPending?.let { if (!it.isDone) return null }
        return runCatching {
            fieldAsk.submit<Boolean> { focusedField() != null }.also { fieldPending = it }.get(ms, TimeUnit.MILLISECONDS)
        }.getOrNull()
    }
    @Volatile private var fieldPending: java.util.concurrent.Future<Boolean>? = null

    private val fieldAsk by lazy {
        java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "field-ask").apply { isDaemon = true } }
    }

    /** On the main thread: the Control Center's and diagnostics' share of the remote, null when neither wants [event]. */
    private fun panelKey(event: KeyEvent): Boolean? {
        // The Control Center first: while it shows, the remote is its own
        control?.onKey(event)?.let { return it }
        // Back puts diagnostics away and goes no further
        if (event.keyCode == KeyEvent.KEYCODE_BACK && (diagnostics?.isShowing == true || backHeld)) {
            if (event.action == KeyEvent.ACTION_DOWN) backHeld = true
            if (event.action == KeyEvent.ACTION_UP) {
                backHeld = false
                hideDiagnostics()
            }
            publishBack()
            return true
        }
        return null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Read now: the event is recycled once this returns
        val type = event?.eventType
        if (watchingFields && type != null) fieldEvent(type)
        // Only the phone remote asks for these, and only it needs them
        if (type == AccessibilityEvent.TYPE_VIEW_FOCUSED || type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) return
        val pkg = event?.packageName?.toString()
        val className = event?.className?.toString()
        onMain { windowChanged(type, pkg, className) }
    }

    private fun windowChanged(type: Int?, pkg: String?, className: String?) {
        if (SettingsHand.pending != null) {
            handOn()
            hand.step()
        }
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        pkg ?: return
        GameHold.front(pkg, className, packageName)
        // The TV's volume bar and other system panels sit over the app, which stays in front
        if (pkg == "com.android.systemui" || pkg == "android") return
        // The overlays' own windows and toasts don't change what is in front
        if (pkg == packageName && (diagnostics != null || hud != null || className?.contains("Toast") == true)) return
        foreground = pkg
        foregroundClass = className
        // (only Home standing there is Home: a dialog or an app's own window on the way let the veil go
        // over the game, and its own longest wait ends it if Home never comes; speed critic, round 31)
        if (pkg == packageName && className?.endsWith("HomeActivity") == true) homeVeil.lift()
        OpeningHold.front(pkg, className, packageName)
        com.lumera.app.assist.Trips.front(pkg, className)
        inFront = pkg
        if (pkg != packageName) com.lumera.app.os.OsWay.window(pkg)
        if (pkg != packageName) screenInFront = null
        else if (className?.endsWith("Activity") == true) screenInFront = className
        PhoneRemote.appChanged(pkg)
        island?.moved()
        // Game mode follows what is in front: a game takes it, Home or any other app lets it go
        // (our own screens count only as whole screens, not the overlay's panels over a game)
        if (pkg != packageName) gameMode?.front(pkg)
        else if (className?.endsWith("Activity") == true) {
            gameMode?.release()
            // (not in the moment the bar comes down: the windows moving for it echo back as the
            // screen behind coming to the front, which ran 162's bar out over Home)
            val bar = gameBar
            if (bar != null && bar.isOpen && SystemClock.uptimeMillis() - bar.openedAt > 1_500L) {
                Log.i("GameBar", "$className came to the front")
                bar.close()
            }
        }
        val console = ConsoleSession.last
        if (hudWhenConsole > 0 && console?.tvApp == pkg) {
            if (SystemClock.uptimeMillis() - hudWhenConsole < CONSOLE_WAIT_MS) {
                // The input has a moment to lock onto the signal first
                handler.postDelayed({ showHud() }, 1_200L)
            }
            hudWhenConsole = 0L
        }
        // The app switcher learns what was opened, and keeps a picture of it now and then
        switcherShots.foreground(pkg, className)
    }

    override fun onInterrupt() = Unit

    // ── The phone remote ──

    /** A phone has the remote open: the TV tells it when a text field comes up, to type in from the phone. */
    @Volatile
    private var watchingFields = false

    private val checkField = Runnable { PhoneRemote.fieldSeen(readField()) }

    private fun watchFieldsNow(on: Boolean) {
        if (watchingFields == on) return
        watchingFields = on
        serviceInfo?.let { info ->
            val bits = AccessibilityEvent.TYPE_VIEW_FOCUSED or AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
            info.eventTypes = if (on) info.eventTypes or bits else info.eventTypes and bits.inv()
            serviceInfo = info
        }
        PhoneRemote.worker.removeCallbacks(checkField)
        if (on) PhoneRemote.worker.post(checkField) else PhoneRemote.fieldSeen(null)
    }

    /** Focus or text moved: a moment later the remote's thread looks at what has focus now. */
    private fun fieldEvent(type: Int) {
        if (type != AccessibilityEvent.TYPE_VIEW_FOCUSED && type != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        PhoneRemote.worker.removeCallbacks(checkField)
        PhoneRemote.worker.postDelayed(checkField, 120L)
    }

    /**
     * The text field that has focus in the app in front, if any. The app's own window, not the
     * keyboard's: the field keeps its focus while the TV's keyboard is up.
     */
    private fun focusedField(): AccessibilityNodeInfo? = runCatching {
        rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            ?: findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
    }.getOrNull()

    private fun readField(): PhoneRemote.Field? {
        val node = focusedField() ?: return null
        val hint = if (Build.VERSION.SDK_INT >= 26) node.hintText?.toString().orEmpty() else ""
        val showingHint = Build.VERSION.SDK_INT >= 26 && node.isShowingHintText
        return PhoneRemote.Field(
            text = if (showingHint) "" else node.text?.toString().orEmpty(),
            hint = hint.ifEmpty { node.contentDescription?.toString().orEmpty() },
            password = node.isPassword,
            app = node.packageName?.toString()
        )
    }

    /** The phone's text into the focused field, the cursor at its end; [submit] presses the keyboard's Search/Go. */
    fun typeInto(text: String, submit: Boolean): Boolean {
        val node = focusedField() ?: return false
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, text.length)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, text.length)
        })
        if (submit && Build.VERSION.SDK_INT >= 30) {
            node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return true
    }

    /**
     * A press from the phone for the Control Center or diagnostics, while either has the remote.
     * Presses Android makes for an app skip [onKeyEvent], so they are handed over here instead.
     */
    fun panelPress(code: Int): Boolean {
        if (control?.engaged != true && !(code == KeyEvent.KEYCODE_BACK && backIsOurs)) return false
        return onMainNow(MAIN_WAIT_MS, false) {
            val now = SystemClock.uptimeMillis()
            val down = panelKey(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
            panelKey(KeyEvent(now, now + 1, KeyEvent.ACTION_UP, code, 0))
            down == true
        }
    }

    private var handWatching = false

    /** While the hand works it follows the page as it changes; the rest of the time it doesn't look. */
    private fun handOn() {
        if (handWatching) return
        handWatching = true
        serviceInfo?.let { info ->
            info.eventTypes = info.eventTypes or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            info.flags = info.flags or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            serviceInfo = info
        }
    }

    private fun handOff() {
        if (!handWatching) return
        handWatching = false
        serviceInfo?.let { info ->
            info.eventTypes = info.eventTypes and AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED.inv()
            info.flags = info.flags and AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS.inv()
            serviceInfo = info
        }
    }

    override fun onDestroy() {
        // (the reminders' object would keep this service, gone, through its tick)
        com.lumera.app.livetv.LiveReminders.onSet = null
        com.lumera.app.launcher.HomeCalls.onChange = null
        handler.removeCallbacks(callTick)
        island?.stop()
        island = null
        if (instance === this) {
            instance = null
            // (nobody hears what comes to the front any more)
            inFront = null
            screenInFront = null
        }
        OsBanners.over = false
        PhoneRemote.worker.removeCallbacks(checkField)
        runCatching { unregisterReceiver(fromAdb) }
        handler.removeCallbacksAndMessages(null)
        diagnostics?.close()
        hud?.close()
        banner?.close()
        btReceiver?.let { runCatching { unregisterReceiver(it) } }
        btReceiver = null
        usbGames?.stop()
        usbGames = null
        gameMode?.release()
        gameMode = null
        homeVeil.gone()
        OpeningHold.lift("the service went")
        gameBar?.close()
        gameBar = null
        padListener?.let { l -> runCatching { getSystemService(android.hardware.input.InputManager::class.java)?.unregisterInputDeviceListener(l) } }
        padListener = null
        control?.detach()
        control = null
        if (BluetoothHelper.lent === hand) BluetoothHelper.lent = null
        hand.stop()
        // (its periodic picture and its two threads went on after the service had gone)
        if (com.lumera.app.os.NeonOs.active) switcherShots.stop()
        scope.cancel()
        keyThread?.quitSafely()
        super.onDestroy()
    }

    private fun fire(action: ChordAction) {
        Log.i(TAG, "Chord: $action")
        when (action) {
            ChordAction.Diagnostics -> if (diagnostics?.isShowing == true) hideDiagnostics() else showDiagnostics()
            ChordAction.GamingHud -> if (hud?.isShowing == true) hideHud() else showHud()
        }
    }

    fun showDiagnostics() {
        if (diagnostics?.isShowing == true) return
        hideHud()
        val window = OverlayWindow(this, OverlayWindow.RIGHT, exitMs = 200L) { shown ->
            DiagnosticsPanel(report.value, shown)
        }
        diagnostics = window
        startLive()
        if (!window.show()) diagnostics = null
        publishBack()
        // A copy for later, once the readings have settled
        scope.launch {
            delay(3_500L)
            val now = report.value ?: return@launch
            if (diagnostics === window) withContext(Dispatchers.IO) { Dumps.save(this@NeonOverlayService, now, probe.hasDump()) }
        }
        // Not left up for ever if forgotten
        scope.launch {
            delay(DIAGNOSTICS_MAX_MS)
            if (diagnostics === window) hideDiagnostics()
        }
    }

    fun hideDiagnostics() {
        val window = diagnostics ?: return
        window.hide {
            if (diagnostics === window) diagnostics = null
            publishBack()
            stopLiveIfIdle()
        }
    }

    // ---- Neon Tokyo OS: banners at the top right over whatever plays ----

    private var banner: OverlayWindow? = null
    private val bannerNote = mutableStateOf<BannerNote?>(null)
    private var bannerJob: Job? = null
    /** Banners that came while another was still being read: each gets its turn (at most [BANNER_QUEUE] wait). */
    private val bannerQueue = ArrayDeque<Pair<BannerNote, Long>>()
    /** The banner showing has been up long enough to be read once: a new one may take its place. */
    @Volatile private var bannerRead = true
    private var btReceiver: BroadcastReceiver? = null
    /** Neon Tokyo OS: the TV's low-latency mode while a game is in front. */
    private var gameMode: GameMode? = null
    private val homeVeil by lazy { HomeVeil(this) }
    private var padListener: android.hardware.input.InputManager.InputDeviceListener? = null
    /** The remote's Home presses over a classic game, waiting for it to be kept first. */
    private val homesOwed = java.util.concurrent.atomic.AtomicInteger(0)
    /** The Guide button (Xbox, PS, Home on a pad) went down here: its release is ours too. */
    @Volatile private var guideDown = false
    /** Held in a game long enough to leave it: the rest of the press is ours. */
    @Volatile private var guideFired = false
    /** The Guide's press went on to the game (a stream with a guide of its own): its let-go goes too. */
    @Volatile private var guideToGame = false
    /** Until when a Back over Dolphin is Dolphin's (the menu's "Save states" card sent it for Dolphin's own menu). */
    @Volatile private var passBackUntil = 0L
    private val guideHeld = Runnable {
        guideFired = true
        if ((com.lumera.app.os.OsGames.inFront ?: foreground)?.let { com.lumera.app.os.OsGames.serviceOf(it)?.name } == "RetroArch") onMain { homeVeil.down() }
        // (a classic game kept where it is first, its own save written: function critic 9)
        GameBar.keepThen(com.lumera.app.os.OsGames.inFront ?: foreground) { goHomeFromPad(SystemClock.uptimeMillis()) }
    }
    /** A short press of the Guide button in a game is under way: let go, it opens the game bar. */
    @Volatile private var guideBar = false
    /** Neon Tokyo OS: the game bar, over a game (see [GameBar]). */
    private var gameBar: GameBar? = null
    /** A press the game bar took: its release is the bar's too. */
    @Volatile private var barKeyUp = -1

    /** The remote's Back went down over a classic game: its release brings the game menu. */
    @Volatile private var backToMenu = false

    /** Whether [event] came from a controller (its B is the game's own, never a TV's Back). */
    private fun fromPad(event: KeyEvent): Boolean {
        val s = event.source
        return (s and android.view.InputDevice.SOURCE_GAMEPAD) == android.view.InputDevice.SOURCE_GAMEPAD ||
            (s and android.view.InputDevice.SOURCE_JOYSTICK) == android.view.InputDevice.SOURCE_JOYSTICK
    }

    /**
     * Neon Tokyo OS (games): a controller dropping mid-game (its battery flat, out of reach) brings
     * the game menu down, the game paused under it, as a console does, rather than the game playing
     * on with nobody at the pad (function critic 9's flagship ask). A pad that only blinked off and
     * is back within a moment changes nothing; a game streamed from the PC, whose guide is the
     * PC's own, is left to it.
     */
    private fun padDropped(before: Int, padsNow: () -> Int) {
        if (!com.lumera.app.os.NeonOs.box) return
        val game = com.lumera.app.os.OsGames.inFront ?: return
        if (!com.lumera.app.os.OsGames.barFor(this, game) || gameBar?.isOpen == true) return
        handler.postDelayed({
            if (com.lumera.app.os.OsGames.inFront != game || gameBar?.isOpen == true || padsNow() >= before) return@postDelayed
            android.util.Log.i(TAG, "a controller dropped over $game: the game menu, paused")
            // (held open long only over a game that stands still under it, RetroArch's or Dolphin's:
            // over an app game that plays on, the menu goes by itself as ever; function critic 12)
            // (Dolphin stands still only where root holds it: without, it plays on under the menu;
            // function critic 13)
            val stands = com.lumera.app.os.OsGames.serviceOf(game)?.name == "RetroArch" ||
                (game == com.lumera.app.os.RetroLibrary.DOLPHIN && com.lumera.app.os.RootShell.granted)
            openGameBar(game, -1, idleMs = if (stands) GameBar.HELD_MAX_MS else GameBar.IDLE_MS, why = "Controller disconnected")
        }, 1_500L)
    }

    /** Brings the game bar down over [pkg], in the marks of the controller [deviceId] pressed with. */
    private fun openGameBar(pkg: String, deviceId: Int, idleMs: Long = GameBar.IDLE_MS, why: String? = null) {
        val bar = gameBar ?: GameBar(this, object : GameBar.Actions {
            override fun home() = goHomeFromPad(SystemClock.uptimeMillis())
            // The app switcher, as two presses of the remote's Home make it
            override fun switcher() {
                switcherShots.leaving()
                val at = SystemClock.uptimeMillis()
                handler.postDelayed({ com.lumera.app.launcher.HomePress.pressed(at + 40L); performGlobalAction(GLOBAL_ACTION_HOME) }, 40L)
                handler.postDelayed({ com.lumera.app.launcher.HomePress.pressed(at + 300L); performGlobalAction(GLOBAL_ACTION_HOME) }, 300L)
            }
            override fun modeChanged() { gameMode?.modeChanged() }
            // Dolphin's own menu over its game: Back once the menu has gone and Dolphin plays again,
            // let through to it (its save states and discs are Dolphin's; function critic 13)
            override fun dolphinMenu() {
                passBackUntil = SystemClock.uptimeMillis() + 2_500L
                handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 450L)
            }
            // (once the bar is out of the way: it leaves in 240 ms)
            override fun capture(game: String, taken: () -> Unit) { handler.postDelayed({ captureGame(game, taken = taken) }, 420L) }
            // (up to the moment the bar came down, so it is never in the clip)
            override fun clip(game: String) = clipGame(game, (gameBar?.openedAt ?: SystemClock.uptimeMillis()) * 1_000L)
            override fun note(title: String, detail: String) {
                // (a word of what didn't happen wears the cross: "Couldn't save", "No quick save yet")
                val no = detail == "Couldn't save" || detail.startsWith("No ") || detail.startsWith("Nothing ")
                val n = BannerNote(if (no) com.lumera.app.launcher.Glyph.Cross else com.lumera.app.launcher.Glyph.Download, title, detail)
                // (a word on its way, "Saving…", leaves no notice behind)
                val passing = detail.endsWith("…")
                // (the word that follows it takes its place at once, never waits its turn behind
                // it: function critic 9 read "Saved" seconds after the save)
                if (com.lumera.app.os.NeonOs.active && banner?.isShowing == true && bannerNote.value?.title == title) {
                    if (!passing) com.lumera.app.os.OsNotices.add(this@NeonOverlayService, n.glyph, n.title, n.detail.takeIf { it.isNotEmpty() })
                    present(n, 3_000L)
                    return
                }
                showBanner(n, holdMs = 3_000L, notice = !passing)
            }
        }).also { gameBar = it }
        // (a controller's own marks; not the virtual keyboard's, whose id is -1 like "none")
        val kind = android.view.InputDevice.getDevice(deviceId)?.takeIf { com.lumera.app.os.OsGames.isPad(it) }
            ?.let { com.lumera.app.os.OsGames.kindOf(it.name ?: "", it.vendorId) }
        // (a banner up there would show through it: it goes as the bar comes, round 20)
        bannerJob?.cancel()
        bannerQueue.clear()
        hideBanner()
        bar.open(pkg, kind, idleMs, why)
    }

    /** The screen kept as a picture of [game], and a banner that says where it went (or that it couldn't be). */
    private fun captureGame(game: String, holdMs: Long = OsBanners.SHOW_MS, waited: Long = 0L, taken: () -> Unit = {}) {
        // Never with the bar itself in the picture: taken once its window has gone and a frame
        // without it is on the screen (round 30: the CI's capture showed the bar over Home)
        if (gameBar?.gone == false && waited < 2_000L) {
            gameBar?.close()
            handler.postDelayed({ captureGame(game, holdMs, waited + 100L, taken) }, 100L)
            return
        }
        if (waited > 0L && waited < 10_000L) {
            // (a frame or two more on a slow chip: the menu's key hints, last to fade, were kept in
            // the picture; games visual critic 7. The CI's 4K emulator draws seconds late, so
            // longer there)
            handler.postDelayed({ captureGame(game, holdMs, 10_000L, taken) }, if (com.lumera.app.os.OsGames.demo) 1_500L else 260L)
            return
        }
        GameCapture.take(this, game) { uri ->
            // (the game held still for the picture is let go now: GameBar)
            taken()
            if (uri == null) showBanner(BannerNote(com.lumera.app.launcher.Glyph.Picture, "No screenshot", "This app keeps its picture to itself"), holdMs = holdMs)
            else withThumb(uri) { thumb ->
                showBanner(BannerNote(com.lumera.app.launcher.Glyph.Picture, "Screenshot kept", "Games › Captures", thumb = thumb), holdMs = holdMs)
            }
        }
    }

    /**
     * The last half minute of [game] kept as a clip (Instant replay), up to [endUs] (the monotonic
     * clock, as the pictures are timed), and a banner that says so or why not.
     */
    private fun clipGame(game: String, endUs: Long = SystemClock.uptimeMillis() * 1_000L, holdMs: Long = OsBanners.SHOW_MS) {
        val why = GameClips.whyNot(this)
        if (why != null) {
            android.util.Log.i("GameClips", "no clip: $why")
            showBanner(BannerNote(com.lumera.app.launcher.Glyph.Replay, "No clip", why), holdMs = holdMs)
            return
        }
        GameClips.save(this, game, endUs) { uri, secs ->
            if (uri == null) showBanner(BannerNote(com.lumera.app.launcher.Glyph.Replay, "No clip", "Couldn\u2019t keep this one"), holdMs = holdMs)
            else withThumb(uri, length = true) { thumb, ms ->
                // (the kept file's own length, as the Captures card and the viewer say it: games
                // visual critic 9 read 0:13 here and 0:14 there)
                showBanner(
                    BannerNote(com.lumera.app.launcher.Glyph.Replay, "Clip kept", "${com.lumera.app.launcher.clipLength(ms ?: (secs * 1000f).toLong())} long · Games › Captures", thumb = thumb),
                    holdMs = holdMs
                )
            }
        }
    }

    /**
     * What was just kept at [uri], small, for its banner: read off the main thread (Android's own
     * thumbnail of a picture or a video), then [then] on it; null where it can't be read.
     */
    private fun withThumb(uri: android.net.Uri, then: (androidx.compose.ui.graphics.ImageBitmap?) -> Unit) = withThumb(uri, false) { image, _ -> then(image) }

    /** [then] with the capture's thumbnail and, with [length], a video's own length in ms (null if unread). */
    private fun withThumb(uri: android.net.Uri, length: Boolean, then: (androidx.compose.ui.graphics.ImageBitmap?, Long?) -> Unit) {
        Thread {
            val thumb = if (Build.VERSION.SDK_INT >= 29) runCatching {
                contentResolver.loadThumbnail(uri, android.util.Size(320, 180), null)
            }.onFailure { Log.w("OsBanner", "no thumbnail: ${it.javaClass.simpleName}") }.getOrNull() else null
            val image = thumb?.asImageBitmap()
            val ms = if (!length) null else runCatching {
                val r = android.media.MediaMetadataRetriever()
                try {
                    r.setDataSource(this, uri)
                    r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                } finally { r.release() }
            }.getOrNull()
            handler.post { then(image, ms) }
        }.start()
    }

    /** Home, as the remote's Home goes: the app's picture taken first, the press counted for a double. */
    private fun goHomeFromPad(at: Long) {
        switcherShots.leaving()
        com.lumera.app.launcher.HomePress.pressed(at)
        handler.post { performGlobalAction(GLOBAL_ACTION_HOME) }
    }

    /**
     * Shows [note] for a few seconds; a second note takes its place once the first has been read
     * (before that, it waits its turn). [notice]: it
     * leaves a notice in the Control Center (another app's notification has left its own).
     */
    internal fun showBanner(note: BannerNote, holdMs: Long = OsBanners.SHOW_MS, notice: Boolean = true) {
        if (!com.lumera.app.os.NeonOs.active) return
        // Every banner leaves a notice in the Control Center, in case it was missed
        if (notice) com.lumera.app.os.OsNotices.add(this, note.glyph, note.title, note.detail.takeIf { it.isNotEmpty() })
        if (diagnostics?.isShowing == true) return
        // A burst (two apps at once, headphones and a controller together): the banner showing
        // keeps its place until it has been read once, the next waits its turn, never a flash
        if (banner?.isShowing == true && !bannerRead) {
            if (bannerQueue.size < BANNER_QUEUE) bannerQueue.addLast(note to holdMs)
            Log.i("OsBanner", "waits ${note.title}")
            return
        }
        present(note, holdMs)
    }

    private fun present(note: BannerNote, holdMs: Long) {
        OsBanners.drawn.value = null
        bannerRead = false
        bannerNote.value = note
        if (banner?.isShowing != true) {
            val window = OverlayWindow(this, OverlayWindow.TOP_RIGHT, exitMs = 240L) { shown ->
                bannerNote.value?.let { OsBannerUi(it, shown) }
            }
            banner = window
            if (!window.show()) {
                banner = null
                return
            }
        }
        OsBanners.over = true
        bannerJob?.cancel()
        bannerJob = scope.launch {
            // The hold counts from the first frame drawn all the way in, not from the ask: a busy
            // box (the 4K emulator: 3 s) took most of a short banner's time just drawing it
            kotlinx.coroutines.withTimeoutOrNull(4_000L) { OsBanners.drawn.first { it == note } }
            val read = minOf(holdMs, BANNER_READ_MS)
            delay(read)
            bannerRead = true
            delay(holdMs - read)
            // (the next that waited comes in its place; the last one goes)
            val next = bannerQueue.removeFirstOrNull()
            if (next != null) present(next.first, next.second) else hideBanner()
        }
        Log.i("OsBanner", "shown ${note.title} · ${note.detail}")
    }

    private fun hideBanner() {
        OsBanners.over = false
        val window = banner ?: return
        window.hide { if (banner === window) banner = null }
    }

    /** Headphones and speakers coming and going, told as banners (not while Do Not Disturb is on). */
    private fun listenBluetooth() {
        if (!com.lumera.app.os.NeonOs.active || btReceiver != null) return
        com.lumera.app.control.BtBattery.listen(this)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                intent ?: return
                val device: android.bluetooth.BluetoothDevice =
                    (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE, android.bluetooth.BluetoothDevice::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE)) ?: return
                val connected = when (intent.getIntExtra(android.bluetooth.BluetoothProfile.EXTRA_STATE, -1)) {
                    android.bluetooth.BluetoothProfile.STATE_CONNECTED -> true
                    android.bluetooth.BluetoothProfile.STATE_DISCONNECTED -> false
                    else -> return
                }
                if (com.lumera.app.control.Quiet.on(this@NeonOverlayService)) return
                // A moment for the headphones to tell their battery before the banner says it
                scope.launch {
                    if (connected) delay(900L)
                    showBanner(OsBanners.bluetooth(this@NeonOverlayService, device, connected))
                }
            }
        }
        btReceiver = receiver
        runCatching {
            ContextCompat.registerReceiver(this, receiver, IntentFilter(android.bluetooth.BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        }.onFailure { btReceiver = null }
    }

    /** Neon Tokyo OS: a controller connecting says so in a banner, with its battery where it tells it. */
    private fun listenControllers() {
        if (padListener != null) return
        val input = getSystemService(android.hardware.input.InputManager::class.java) ?: return
        val known = HashSet<String>()
        input.inputDeviceIds.forEach { id -> input.getInputDevice(id)?.takeIf { com.lumera.app.os.OsGames.isPad(it) }?.let { known += it.descriptor } }
        val listener = object : android.hardware.input.InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) {
                val device = input.getInputDevice(deviceId) ?: return
                if (!com.lumera.app.os.OsGames.isPad(device) || !known.add(device.descriptor)) return
                // Its light bar in the OS's colour (a DualSense), whatever the banner does, and a
                // short rumble in the hands, as a console says hello to a controller
                com.lumera.app.os.OsGames.lightAll(this@NeonOverlayService)
                if (com.lumera.app.control.Quiet.on(this@NeonOverlayService)) return
                com.lumera.app.os.OsGames.rumble(device)
                // A moment for the pad to tell its battery before the banner says it
                scope.launch {
                    delay(700L)
                    val pad = com.lumera.app.os.OsGames.pad(device)
                    showBanner(BannerNote(com.lumera.app.os.OsGames.glyphOf(pad.kind), com.lumera.app.os.OsGames.shortName(pad), if (pad.charging) "Connected · charging" else "Connected", pad.battery))
                }
            }

            override fun onInputDeviceRemoved(deviceId: Int) {
                com.lumera.app.os.OsGames.unlight(deviceId)
                // (the descriptor is gone with the device: the set is rebuilt from what is left)
                val before = known.size
                known.clear()
                input.inputDeviceIds.forEach { id -> input.getInputDevice(id)?.takeIf { com.lumera.app.os.OsGames.isPad(it) }?.let { known += it.descriptor } }
                if (known.size < before) padDropped(before) { known.size }
            }

            override fun onInputDeviceChanged(deviceId: Int) = Unit
        }
        padListener = listener
        input.registerInputDeviceListener(listener, handler)
        com.lumera.app.os.OsGames.lightAll(this)
        // A pad running low says so once, as AirPods do (looked at every few minutes). A round that
        // fails (a pad going away as it is asked) is that round alone, not the end of them all
        scope.launch {
            val warned = HashSet<String>()
            while (true) {
                delay(4 * 60_000L)
                try {
                    // The light bars follow the hour's light as it turns
                    com.lumera.app.os.OsGames.lightAll(this@NeonOverlayService)
                    val pads = withContext(Dispatchers.Default) {
                        input.inputDeviceIds.toList().mapNotNull { input.getInputDevice(it)?.takeIf { d -> com.lumera.app.os.OsGames.isPad(d) } }
                            .distinctBy { it.descriptor }
                            .map { d -> d.descriptor to com.lumera.app.os.OsGames.pad(d) }
                    }
                    pads.forEach { (id, pad) ->
                        val low = pad.battery != null && pad.battery < 20 && !pad.charging
                        if (low && warned.add(id) && !com.lumera.app.control.Quiet.on(this@NeonOverlayService)) {
                            showBanner(BannerNote(com.lumera.app.os.OsGames.glyphOf(pad.kind), com.lumera.app.os.OsGames.shortName(pad), "Battery low", pad.battery))
                        }
                        if (!low) warned.remove(id)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w("NeonOverlay", "pads could not be looked at: ${e.message}")
                }
            }
        }
    }

    fun showHud() {
        if (diagnostics?.isShowing == true) return
        hud?.takeIf { it.isShowing }?.let { restartHudTimer(); return }
        val window = OverlayWindow(this, OverlayWindow.TOP_RIGHT, exitMs = 180L) { shown ->
            GamingHud(report.value, shown, consoleColor(), left = { hudLeft.value })
        }
        hud = window
        startLive()
        if (!window.show()) hud = null else restartHudTimer()
    }

    fun hideHud() {
        hudTimer?.cancel()
        val window = hud ?: return
        window.hide {
            if (hud === window) hud = null
            stopLiveIfIdle()
        }
    }

    private fun restartHudTimer() {
        hudTimer?.cancel()
        val seconds = OverlayPrefs.hudSeconds(this)
        hudLeft.value = 1f
        if (seconds <= 0) return
        hudTimer = scope.launch {
            val total = seconds * 1000L
            val start = SystemClock.uptimeMillis()
            while (isActive) {
                val gone = SystemClock.uptimeMillis() - start
                hudLeft.value = (1f - gone.toFloat() / total).coerceIn(0f, 1f)
                if (gone >= total) break
                delay(100L)
            }
            hideHud()
        }
    }

    /** The readings, fresh every second while anything shows. */
    private fun startLive() {
        if (live?.isActive == true) return
        report.value = build(layer = null, audioMs = AudioLatency.recent())
        live = scope.launch {
            var layer: VideoLayer? = null
            var audioMs = AudioLatency.recent()
            launch { audioMs = AudioLatency.measure() ?: audioMs }
            var tick = 0
            while (isActive) {
                probe.sampleFrames()
                // Only for diagnostics: asking the compositor costs it a little, and a game deserves every frame
                if (diagnostics != null && probe.hasDump() && tick % 3 == 0 && PlaybackSignal.current == null) {
                    val skip = packageName
                    layer = withContext(Dispatchers.IO) { Dumps.videoLayer(skip) }
                }
                report.value = buildOffMain(layer, audioMs)
                tick++
                delay(1_000L)
            }
        }
    }

    private fun stopLiveIfIdle() {
        if (diagnostics == null && hud == null) {
            live?.cancel()
            live = null
        }
    }

    private fun build(layer: VideoLayer?, audioMs: Int?): SignalReport =
        probe.report(consoleNow(foreground), foreground, layer, audioMs, keyLagMs)

    /**
     * The same, with the calls to the TV's input, sound and display services off the main thread:
     * a second of them each tick would otherwise land between a game's frames.
     */
    private suspend fun buildOffMain(layer: VideoLayer?, audioMs: Int?): SignalReport {
        val front = foreground
        val lag = keyLagMs
        return withContext(Dispatchers.IO) { probe.report(consoleNow(front), front, layer, audioMs, lag) }
    }

    /** The console in front, when the TV's input app is. */
    private fun consoleNow(front: String?): ConsoleNow? {
        val session = ConsoleSession.last ?: return null
        if (session.tvApp == null || front != session.tvApp) return null
        val tv = getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
        val inputs = runCatching { tv?.tvInputList }.getOrNull().orEmpty()
        // A device the TV found on that port over HDMI-CEC, by the name it gives itself
        val device = inputs.firstOrNull { it.parentId == session.inputId }
            ?.let { runCatching { it.loadLabel(this)?.toString() }.getOrNull() }
            ?.takeIf { it.isNotBlank() && !it.equals(session.inputLabel, ignoreCase = true) }
        val state = runCatching { tv?.getInputState(session.inputId) }.getOrNull()
        return ConsoleNow(
            title = "${session.name} · ${session.inputLabel}",
            input = session.inputLabel,
            device = device,
            connected = state == TvInputManager.INPUT_STATE_CONNECTED,
            color = session.color
        )
    }

    private fun consoleColor(): Long? = ConsoleSession.last?.takeIf { foreground == it.tvApp }?.color

    private val switcherShots by lazy { SwitcherShots(this) }

    companion object {
        /** How long a banner stands before a new one may take its place: long enough to read it once. */
        private const val BANNER_READ_MS = 1_800L
        /** How many banners wait their turn in a burst; more only leave their notices. */
        private const val BANNER_QUEUE = 3
        /**
         * Neon Tokyo OS: while a panel of another part of the OS is open (the bass & guitar mode's,
         * com.lumera.app.jam), every key goes to it first: true keeps the press, false lets it go on
         * to the app, null when it isn't the panel's. Called on the key filter's thread; set it as
         * the panel opens and clear it as it closes.
         */
        @Volatile var keyFirst: ((KeyEvent) -> Boolean?)? = null

        /** The app in front, as the service last heard; null until it has, or with the service off. */
        @Volatile var inFront: String? = null
            private set
        /** Which of our own screens is in front (its class), null with another app there. */
        @Volatile var screenInFront: String? = null
            private set

        private const val TAG = "NeonOverlay"
        /**
         * How long a press the main thread has taken may still take to answer (OS): with
         * [MAIN_WAIT_MS] under the 500 ms Android gives an accessibility service before it sends
         * the press on by itself (KeyEventDispatcher), past which an answer changes nothing and
         * only holds the presses after it (the speed critic, round 6: 1.5 s was past it).
         */
        private const val TAKEN_WAIT_MS = 150L
        /** All a press may wait here, from its arrival (OS): under Android's own 500 ms. */
        private const val KEY_BUDGET_MS = 450L
        /** The least a press the Control Center wants still waits for the main thread (OS). */
        private const val KEY_MIN_WAIT_MS = 30L
        /** Less left of the press's 450 ms than this and it is not weighed at all. */
        private const val KEY_LATE_MS = 70L
        /** How long a digit waits to hear whether the app in front has a text field in focus. */
        private const val FIELD_ASK_MS = 250L
        /** The CI's stand-in game, by the name the game menu gives it, for a capture or clip it asks for. */
        private const val DEMO_GAME = "Super Mario World"
        private const val ACTION_ADB = "com.neontokyo.tv.OVERLAY"
        private const val CONSOLE_WAIT_MS = 8_000L
        private const val DIAGNOSTICS_MAX_MS = 5 * 60_000L
        /** How long a controller's Guide button is held in a game to leave it for Home. */
        private const val GUIDE_HOLD_MS = 700L

        /** How long a press waits for a busy main thread; Android itself waits half a second. */
        private const val MAIN_WAIT_MS = 300L

        @Volatile
        private var instance: NeonOverlayService? = null

        val running: Boolean get() = instance != null

        /** The picture diagnostics over whatever plays (Settings › Video & audio › Signal check). */
        fun diagnosticsNow() {
            val service = instance ?: return
            service.handler.post { service.showDiagnostics() }
        }

        /** For the phone remote: the service, while it runs. */
        val current: NeonOverlayService? get() = instance

        /**
         * Neon Tokyo OS: a link sent from the phone is opening ([what] says how): a banner says it
         * came from the phone, so a TV that changes by itself is never a mystery.
         */
        private const val PHONE_BANNER_MS = 5_000L
        private const val REMINDER_BANNER_MS = 8_000L
        private const val REMINDER_TICK_MS = 15_000L

        private var opening: BannerNote? = null

        /** ([notice] false: it is only on its way, [what] came of it is said after) */
        fun sentFromPhone(what: String, notice: Boolean = true) {
            if (!com.lumera.app.os.NeonOs.active) return
            val service = instance ?: return
            // (a little longer than a device's banner: the TV changed by itself, and this says why)
            service.handler.post {
                // (what came of it takes the place of "Opening…", it doesn't wait behind it)
                if (notice && service.bannerNote.value === opening) service.bannerRead = true
                val note = BannerNote(com.lumera.app.launcher.Glyph.Phone, "From your phone", what)
                opening = note.takeIf { !notice }
                service.showBanner(note, PHONE_BANNER_MS, notice)
            }
        }

        /** A film or a video handed over from a phone: said at the press, its picture after ([Handed]). */
        fun handed(what: Handed) {
            if (!com.lumera.app.os.NeonOs.active) return
            val service = instance ?: return
            service.handler.post { service.showBanner(BannerNote(com.lumera.app.launcher.Glyph.Phone, what.from, what.title, handed = what), PHONE_BANNER_MS) }
            if (what.art != null) Thread {
                what.read()?.let { pic -> service.handler.post { what.pic = pic } }
            }.apply { isDaemon = true }.start()
        }

        /**
         * Neon Tokyo OS: another app's notification, as the box's own banner with that app's icon
         * ([com.lumera.app.os.OsAppNotices] has kept it for the Control Center already).
         */
        fun appNotice(pkg: String, title: String, detail: String, app: String? = null) {
            if (!com.lumera.app.os.NeonOs.active) return
            val service = instance ?: return
            Thread {
                val icon = com.lumera.app.overlay.OsBanners.appIcon(service, pkg)
                service.handler.post { service.showBanner(BannerNote(com.lumera.app.launcher.Glyph.Bell, title, detail, icon = icon, app = app), maxOf(OsBanners.APP_MS, OsBanners.testHoldMs), notice = false) }
            }.apply { isDaemon = true }.start()
        }

        /** Neon Tokyo OS: a phone's YouTube app joined the box (Cast or "Link with TV code"). */
        fun phoneYouTube(what: String) {
            if (!com.lumera.app.os.NeonOs.active) return
            val service = instance ?: return
            service.handler.post { service.showBanner(BannerNote(com.lumera.app.launcher.Glyph.YouTube, "YouTube on your phone", what), PHONE_BANNER_MS) }
        }

        /** Neon Tokyo OS: the box's sound went along with a phone, or is back. */
        fun soundSays(glyph: com.lumera.app.launcher.Glyph, title: String, detail: String) {
            if (!com.lumera.app.os.NeonOs.active) return
            val service = instance ?: return
            service.handler.post { service.showBanner(BannerNote(glyph, title, detail), PHONE_BANNER_MS, notice = false) }
        }

        /** The phone remote opened or closed on a phone. */
        fun watchFields(on: Boolean) {
            val service = instance ?: return
            service.handler.post { service.watchFieldsNow(on) }
        }

        /** For Settings' button: opens the Control Center now, false when the service is off. */
        fun openControlCenter(): Boolean {
            val service = instance ?: return false
            service.handler.post { service.control?.open() }
            return true
        }

        /** Neon Tokyo OS: the sleep timer from Home's evening, in [minutes] from now (0 leaves the box on); false when the service is off. Main thread. */
        fun sleepIn(minutes: Int): Boolean {
            val control = instance?.control ?: return false
            control.setSleep(minutes, quiet = true)
            return true
        }

        /** The same from a phone, on any thread: the TV says when it turns off, as from its own panel. */
        fun sleepFromPhone(minutes: Int): Boolean {
            val service = instance ?: return false
            if (service.control == null) return false
            service.handler.post {
                service.control?.setSleep(minutes, quiet = minutes <= 0)
                android.util.Log.i("PhoneRemote", "sleep timer from a phone: $minutes min")
            }
            return true
        }

        /** How long is left of the sleep timer (ms), or null while none is set. */
        fun sleepsIn(): Long? = instance?.control?.sleepLeftNow()

        /** Neon Tokyo OS's Settings: the Control Center open at one of its pages; false when the service is off. */
        fun openControlPage(page: CcPage): Boolean {
            val service = instance ?: return false
            service.handler.post { service.control?.open(page) }
            return true
        }

        /** Neon Tokyo OS: the box came back to an earlier version (its notice is kept already); false when the service is off. */
        fun versionBanner(title: String, words: String, mark: com.lumera.app.launcher.Glyph = com.lumera.app.launcher.Glyph.Restart, holdMs: Long = 7_000L): Boolean {
            val service = instance ?: return false
            service.handler.post { service.showBanner(BannerNote(mark, title, words), holdMs = holdMs, notice = false) }
            return true
        }

        /** For Settings' buttons: shows it now, false when the service is off. */
        fun show(action: ChordAction): Boolean {
            val service = instance ?: return false
            service.handler.post {
                when (action) {
                    ChordAction.Diagnostics -> service.showDiagnostics()
                    ChordAction.GamingHud -> service.showHud()
                }
            }
            return true
        }

        /** Settings changed: the service reads them again. */
        fun reload() {
            val service = instance ?: return
            service.handler.post { service.gestures = OverlayPrefs.gestures(service) }
        }

        internal fun consoleStarted() {
            val service = instance ?: return
            service.handler.post {
                if (OverlayPrefs.hudOnConsole(service)) service.hudWhenConsole = SystemClock.uptimeMillis()
            }
        }
    }
}
