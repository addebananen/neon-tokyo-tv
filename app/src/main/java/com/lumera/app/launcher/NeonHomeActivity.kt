package com.lumera.app.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import com.lumera.app.intro.NeonIntroView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The Neon Tokyo home screen. The TV opens it for the Home button through the NeonHome alias,
 * which is off until the TV setup script turns it on, so installing the app never makes the TV
 * ask which home screen to use. Settings can open it straight away as a preview.
 */
class NeonHomeActivity : ComponentActivity() {
    private val homePresses = mutableIntStateOf(0)

    /** Home pressed twice in a row opens the app switcher; counted here, as the presses come. */
    private val switcherOpens = mutableIntStateOf(0)
    private var previewSwitcher by mutableStateOf<String?>(null)
    private var lastHomeAt = 0L

    // Opened from Settings to have a look, Back leaves it again; as the home screen it stays
    private var preview by mutableStateOf(false)

    // A preview can be opened in a given style to see it, without changing the profile's own
    private var previewStyle by mutableStateOf<HomeStyle?>(null)

    // And with another pack of app icons
    private var previewIcons by mutableStateOf<IconPack?>(null)

    // And in a remix of their colours
    private var previewTint by mutableStateOf<IconTint?>(null)

    // And in another glass, and laid out otherwise
    private var previewGlass by mutableStateOf<HomeGlass?>(null)
    private var previewFocus by mutableStateOf<GlassFocus?>(null)
    private var previewLayout by mutableStateOf<Set<String>?>(null)

    // And with other apps on the Home row, without changing the ones Adrian put there
    private var previewTiles by mutableStateOf<List<String>?>(null)

    // A console's card shown as if it had just been switched on, to see how it looks
    private var previewWake by mutableStateOf<String?>(null)

    // A Bluetooth device's card shown as if it had just been switched on, by a made-up name
    private var previewBluetooth by mutableStateOf<String?>(null)

    // The Bluetooth corner, as Home pressed twice opens it, listing made-up devices by name
    private var previewBluetoothList by mutableStateOf<String?>(null)

    // The night the screen goes to as the TV is switched off, so it comes on to the intro rather
    // than to the home screen for a moment first
    private var sleepCover: View? = null
    private var intro: NeonIntroView? = null
    // Neon Tokyo OS: the film start's own neon as the TV comes on, and a key to bring its tear forward
    private var osIntro: View? = null
    /** Ends the intro now; and the key that asked for it, which goes no further. */
    private var osIntroEnd: (() -> Unit)? = null
    private var osIntroKey = 0
    private var osIntroSkip by mutableStateOf(false)

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> { com.lumera.app.overlay.OpeningHold.lift("the screen went off"); coverForSleep() }
                Intent.ACTION_SCREEN_ON -> playWakeIntro()
            }
        }
    }

    private var stoppedAt = 0L

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // (its picture is kept with this version on the box, for the list of earlier ones)
        com.lumera.app.os.OsVersions.homeClear = hasFocus && !preview
        // Neon Tokyo OS: the system's bars kept away whenever Home has the screen again (round 28:
        // the first shot still had the emulator's status bar over the clock)
        // Only when a bar actually shows: asked again each time a panel or sheet closed, it laid the
        // whole of Home out again each time, and the software-drawn 4K emulator stalled ("isn't
        // responding") at every panel from the run after
        if (hasFocus && com.lumera.app.os.NeonOs.active) {
            val insets = androidx.core.view.ViewCompat.getRootWindowInsets(window.decorView)
            val status = androidx.core.view.WindowInsetsCompat.Type.statusBars()
            val nav = androidx.core.view.WindowInsetsCompat.Type.navigationBars()
            if (insets == null || insets.isVisible(status) || insets.isVisible(nav)) com.lumera.app.os.NeonOs.fullScreen(this)
        }
    }

    /**
     * Neon Tokyo OS: [block] on main once Home's main thread has answered the watchdog quickly for
     * 2 s, [after] ms at the soonest and 15 s at the latest: the box's services (AirPlay, Cast,
     * instant replay) started by the clock alone landed inside the first draws' freeze on a slow
     * chip (the speed critic, round 12).
     */
    private fun afterCalm(after: Long, block: () -> Unit) {
        val start = SystemClock.uptimeMillis()
        val view = window.decorView
        val check = object : Runnable {
            override fun run() {
                if (isDestroyed) return
                if (SystemClock.uptimeMillis() - start >= AFTER_CALM_LATEST_MS || com.lumera.app.os.OsHealth.mainCalmMs() >= AFTER_CALM_MS) block()
                else view.postDelayed(this, 500L)
            }
        }
        view.postDelayed(check, after)
    }

    override fun onResume() {
        super.onResume()
        // Neon Tokyo OS: back on Home means back to the UI's 4K60, whatever a film or app left behind
        if (com.lumera.app.os.NeonOs.active) {
            // (and the scene on the tile in focus plays again, if it had come to rest)
            HomeAmbient.stir()
            // Day & night: the look for the time of day, put on as Home comes up
            OsDayNight.follow(this)
        }
        // The SK3 box alone: its HDMI mode, its picture settings, Instant replay, its own
        // screen-sharing and Cast receivers (the TCL is the screen itself, and Google TV's own
        // Chromecast takes the phone's Cast)
        if (com.lumera.app.os.NeonOs.box) {
            // Another picture of the album on Home for a new day, where that was asked for
            com.lumera.app.album.AlbumWallpaper.daily(this)
            // (the bass mode's chord card stays off Home: the Today card says the chord there)
            com.lumera.app.jam.JamSongHud.homeInFront = true
            com.lumera.app.os.HdmiModeOwner.home(this)
            // A mode picked in the Control Center's Picture page shows at once behind it
            com.lumera.app.os.DisplayPrefs.onChange = { runOnUiThread { com.lumera.app.os.HdmiModeOwner.home(this) } }
            // Once per start: what the box's own picture settings hold, for box day (no root)
            if (!PictureReport.done) {
                PictureReport.done = true
                val app = applicationContext
                Thread { com.lumera.app.os.BestPicture.report(app) }.apply { isDaemon = true }.start()
            }
            // Instant replay back after a restart, where the box says yes to recording for good
            // (a moment after Home is up, once per start; never a dialog from here)
            afterCalm(4_000L) {
                if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) com.lumera.app.overlay.GameClips.resume(this)
            }
            // Screen sharing on offer: phones list the box from the moment Home is up (started
            // while Home is in front, as Android lets a service start)
            afterCalm(2_500L) {
                if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) com.lumera.app.os.share.ScreenShare.ensure(this)
                // ...and under Cast in their YouTube app (cheap when already started)
                com.lumera.app.youtube.YtCast.start(this)
            }
        }
        com.lumera.app.os.NeonOs.fullScreen(this)
        // New on this TV: the Control Center asks once, with the remote, for what it still needs
        if (!preview && com.lumera.app.control.ControlSetupActivity.dueOnHome(this)) {
            window.decorView.postDelayed({
                if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
                    com.lumera.app.control.ControlSetupActivity.dueOnHome(this)
                ) {
                    com.lumera.app.control.ControlSetupActivity.open(this)
                }
            }, SETUP_DELAY_MS)
        }
    }

    override fun onPause() {
        super.onPause()
        com.lumera.app.os.DisplayPrefs.onChange = null
        if (com.lumera.app.os.NeonOs.box) com.lumera.app.jam.JamSongHud.homeInFront = false
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = android.os.SystemClock.uptimeMillis()
    }

    private fun coverForSleep() {
        if (sleepCover != null || preview) return
        // Only when the home screen is what was showing: the TV may stop it just before it says it went off
        val showing = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) ||
            android.os.SystemClock.uptimeMillis() - stoppedAt < 1500
        if (!showing) return
        HomeMotion.load(this)
        if (!HomeMotion.wakeIntro || !NeonIntroView.animationsOn(this)) return
        val cover = View(this).apply { setBackgroundColor(android.graphics.Color.rgb(13, 7, 33)) }
        addContentView(cover, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        sleepCover = cover
    }

    /** The TV has come on: the intro the app opens with plays, then fades into the home screen. */
    private fun playWakeIntro() {
        val cover = sleepCover ?: return
        sleepCover = null
        // (the box's own wakes, the neon sign, the tide and the old TV, are drawn frame by frame on
        // the CPU: on the TCL they stuttered, so the Google TV app wakes on its classic intro)
        if (com.lumera.app.os.NeonOs.box) {
            // (late at night it may come straight to Home: Settings › Look & feel › Late at night)
            if (!HomeMotion.wakesNow()) { (cover.parent as? ViewGroup)?.removeView(cover); return }
            playOsIntro(shown = { (cover.parent as? ViewGroup)?.removeView(cover) })
            return
        }
        if (intro == null) {
            val view = NeonIntroView(this) {
                intro?.let { (it.parent as? ViewGroup)?.removeView(it) }
                intro = null
            }
            addContentView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            intro = view
            // The home screen is all there under it, so it goes as soon as it has played
            view.appReady()
        }
        // Under the intro now, which has the same night until its first picture
        (cover.parent as? ViewGroup)?.removeView(cover)
    }

    /**
     * Neon Tokyo OS: the TV wakes the way a film starts. The tube sparks at the horizon, its light
     * brings up the rainy city, "Neon Tokyo" lights in neon glass letters with a greeting for the
     * hour under it, and the city tears open along the tube onto Home. [shown] runs once its first
     * picture is up (the night cover can go then without Home showing for a frame).
     */
    private fun playOsIntro(style: String? = null, held: Float? = null, shown: () -> Unit = {}) {
        if (osIntro != null) { shown(); return }
        HomeMotion.load(this)
        // ("Follows the day": the neon sign by day, the rising tide after sunset)
        // (late at night, the calm tide where Settings asks for it; the CI's own asks stand as asked)
        val wakeStyle = if (style == null && HomeMotion.wakeLate == "tide" && HomeMotion.lateNow()) "tide" else wakeForNow(style ?: HomeMotion.wakeStyle)
        val tide = wakeStyle == "tide"
        // (the old set warming up: the theme picker's "Old TV")
        val crt = wakeStyle == "crt"
        osIntroSkip = false
        HomeAmbient.woken()
        val view = androidx.compose.ui.platform.ComposeView(this)
        // A few days of the year the TV greets the day itself, not the hour (one greeting for the
        // wake and the welcome after it: com.lumera.app.os.OsGreeting)
        // (to the profile it wakes on, by name, where it has one: Settings › Profiles)
        val greeting = com.lumera.app.os.OsGreeting.say(com.lumera.app.os.OsProfilesWake.nameFor(this)).uppercase()
        // The tide's quieter second line: the weather outside, when the Today card knows it from the last few hours
        // (a day waited for on Home's board goes first, the last week of it)
        val outside = if (!tide) null else OwnDays.next(this, 7)
            // (a day the greeting itself is for is not said twice: "Happy New Year", "New Year is today")
            ?.takeUnless { it.days == 0 && greeting.contains(it.name, ignoreCase = true) }
            ?.let { OwnDays.says(it).uppercase().replace(" ", "  ") } ?: wakeWeatherLine(this)
        view.setContent {
            androidx.compose.runtime.LaunchedEffect(Unit) {
                androidx.compose.runtime.withFrameNanos { }
                androidx.compose.runtime.withFrameNanos { }
                shown()
                // (for the CI: the emulator can take longer to draw the wake's first frame than to say it has begun)
                repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                android.util.Log.i("NeonHome", "os intro drawn")
            }
            val done = {
                if (osIntro === view) { osIntro = null; osIntroEnd = null
                HomeAmbient.woken()
                android.util.Log.i("NeonHome", "os intro done")
                // off the screen once this frame is through, not from inside its own composition
                view.post {
                    (view.parent as? ViewGroup)?.removeView(view)
                    // The first time the box comes up, the welcome follows the intro
                    // (asked for once the intro's own view has gone: round t5's Who's watching?
                    // opened while it was still there, and its window was drawn without ever
                    // having the remote's keys, Home's profile button had them; the sheet opened
                    // from that button has them)
                    if (OsWelcome.afterIntro) { OsWelcome.afterIntro = false; OsWelcome.beginFirst(this) }
                    // ...or, where the box asks as it wakes, who's watching (Settings › Profiles)
                    else if (com.lumera.app.os.OsProfilesWake.askNow(this)) HomePanelAsk.want = "profiles"
                }
                }
                Unit
            }
            osIntroEnd = done
            if (crt) CrtWake(
                tag = greeting,
                skip = osIntroSkip,
                night = androidx.compose.ui.graphics.Color(0xFF030B1F),
                onDone = done,
                held = held
            ) else if (tide) TideWake(
                tag = greeting,
                skip = osIntroSkip,
                // (the deep sea's own night the tide rises out of: the neon sign's violet-black
                // read as another look's in round 33)
                night = androidx.compose.ui.graphics.Color(0xFF030B1F),
                onRing = { x, y -> com.lumera.app.launcher.glass.NeonGlass.ripple(x, y) },
                onDone = done,
                held = held,
                line = outside
            ) else com.lumera.app.ui.player.os.NeonFilmStart(
                title = "Neon Tokyo",
                lifted = true,
                skip = osIntroSkip,
                tag = greeting,
                onDone = done,
                // (neon@1.5: the scene at a second and a half, held; tide@0.5 is a share of the tide's)
                held = held
            )
        }
        addContentView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        osIntro = view
        android.util.Log.i("NeonHome", "os intro: ${if (crt) "crt" else if (tide) "tide" else "neon"} $greeting")
    }

    // A held arrow moves at a steady pace instead of 20 cards a second (see KeyPace)
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (com.lumera.app.os.NeonOs.active) HomeSheets.key(event)
        return keyed(event)
    }

    private fun keyed(event: android.view.KeyEvent): Boolean =
        // The first key while the TV's intro plays ends it, and goes no further; the ones after it
        // are Home's, which stands ready under it (the sign played its tear out for a second and
        // every press meanwhile was lost; the speed critic, round 27)
        (osIntro != null && event.keyCode != android.view.KeyEvent.KEYCODE_HOME && introKey(event)) ||
        (com.lumera.app.os.NeonOs.active && HomeDoorKeys.key(this, event)) ||
        (com.lumera.app.os.NeonOs.active && HomeAmbient.key(event)) ||
            com.lumera.app.os.OneBack.begins(this, event) || com.lumera.app.ui.motion.KeyPace.drop(event) || com.lumera.app.os.OsFocus.key { super.dispatchKeyEvent(event) }.also { handled ->
                // Neon Tokyo OS: an arrow that found nowhere to go bumps the tile in focus that way
                if (!handled && com.lumera.app.os.NeonOs.active) HomeEdge.missed(event)
            }

    private fun introKey(event: android.view.KeyEvent): Boolean {
        val down = event.action == android.view.KeyEvent.ACTION_DOWN
        if (!osIntroSkip) {
            if (!down) return true
            osIntroSkip = true
            osIntroKey = event.keyCode
            osIntro?.let { v -> v.animate().alpha(0f).setDuration(240L).withEndAction { if (osIntro === v) osIntroEnd?.invoke() } }
            return true
        }
        // (that key's own repeats and its way up; with the welcome to come nothing is Home's yet)
        return event.keyCode == osIntroKey && (!down || event.repeatCount > 0) || OsWelcome.afterIntro
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Neon Tokyo OS: the whole screen before the first frame (not only from onResume)
        com.lumera.app.os.NeonOs.fullScreen(this)
        // The glass's GL setup first, on its own thread, while the rest of Home is built
        if (com.lumera.app.os.NeonOs.active && com.lumera.app.launcher.glass.NeonGlass.wanted(this)) {
            com.lumera.app.launcher.glass.NeonGlassRenderer.warm()
        }
        if (com.lumera.app.os.NeonOs.active) HomeWeather.placeSun(this)
        if (com.lumera.app.os.NeonOs.active) warmHomeBackdrop(this)
        if (com.lumera.app.os.NeonOs.box) com.lumera.app.os.DecoderManager.report(this)
        // Neon Tokyo OS: how the box rests (Home's quiet, the screensaver, sleep), and its own
        // screensaver as the system's
        // (the screensaver's claim reads and writes Android's settings and looks a package up:
        // binder calls, on a thread of their own rather than before Home's first frame, the speed
        // critic, round 12)
        if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.OsRest.load(this)
        if (com.lumera.app.os.NeonOs.box) {
            val app = applicationContext
            kotlin.concurrent.thread(name = "neon-rest-claim", isDaemon = true) { runCatching { com.lumera.app.os.OsRest.ensure(app) } }
        }
        ContextCompat.registerReceiver(
            this,
            screen,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        intent.getStringExtra(EXTRA_PANEL)?.let { HomePanelAsk.want = OsThemeStart.route(it) }
        shareAsk(intent)
        tideTest(intent)
        if (com.lumera.app.os.NeonOs.active && intent.hasExtra("ambient")) HomeAmbient.soon()
        preview = !intent.hasCategory(Intent.CATEGORY_HOME) && !intent.hasExtra(EXTRA_PANEL)
        // Started by the first of two Home presses: the second one opens the app switcher
        if (!preview) {
            lastHomeAt = SystemClock.uptimeMillis()
            // (the press that brought it, as the overlay saw it go down, is this one)
            if (com.lumera.app.os.NeonOs.active) HomePress.take(lastHomeAt)
        }
        // Neon Tokyo OS: started by Home over an app, it shows that app first and zooms out of it
        if (!preview && com.lumera.app.os.NeonOs.active && AppLeave.arrive()) AppLeave.stillWindow(this)
        if (intent.hasExtra(EXTRA_SWITCHER)) {
            previewSwitcher = intent.getStringExtra(EXTRA_SWITCHER)
            SwitcherNow.ask(intent)
            switcherOpens.intValue++
        }
        // on a real Home launch (e.g. just after the TV booted), bring the Siri Remote bridge back
        // if self-start is on and Shizuku is up; a no-op otherwise
        if (!preview) com.lumera.app.siri.SiriBootReceiver.tryStart(this, "home")
        if (!preview) {
            val app = applicationContext
            val starts = {
                // The overlays (gear, number keys, the hand that presses Connect) back on if the TV dropped them
                if (com.lumera.app.overlay.OverlayPrefs.keepOn(app)) android.util.Log.i("NeonHome", "overlay service switched back on")
                // Just updated: the TV compiles the new version now rather than overnight, where it can
                com.lumera.app.siri.SpeedCompile.maybeRun(app)
                // Neon Tokyo OS on the box: this version kept, for the way back to it from the next
                com.lumera.app.os.OsVersions.start(app)
            }
            // (Neon Tokyo OS: Android's settings and the package manager asked off main, not
            // before Home's first frame: the speed critic, round 12)
            if (com.lumera.app.os.NeonOs.active) kotlin.concurrent.thread(name = "neon-home-starts", isDaemon = true) { runCatching { starts() } } else starts()
        }
        if (preview) previewStyle = intent.getStringExtra(EXTRA_STYLE)?.let(HomeStyle::of)
        if (preview) previewIcons = intent.getStringExtra(EXTRA_ICONS)?.let(IconPack::of)
        if (preview) previewTint = intent.getStringExtra(EXTRA_TINT)?.let(IconTint::of)
        if (preview) previewTiles = tilesOf(intent)
        if (preview) previewGlass = HomeGlass.of(intent.getStringExtra(EXTRA_GLASS))
        // The test forces NeonGlass on or off for this preview only
        if (preview) com.lumera.app.launcher.glass.NeonGlass.previewOverride = intent.getStringExtra(EXTRA_NEON_GLASS)?.let { it == "on" }
        if (preview) previewFocus = GlassFocus.of(intent.getStringExtra(EXTRA_FOCUS))
        if (preview) previewLayout = layoutOf(intent)
        if (preview) previewWake = intent.getStringExtra(EXTRA_WAKE)
        HomeWidgets.preview(if (preview) widgetsOf(intent) else null)
        HomeToday.demo = preview && intent.getStringExtra(EXTRA_TODAY) == "demo"
        // The CI's Top Shelf preview (Neon Tokyo OS): a few well-known films instead of the history
        TopShelfDemo.on = preview && com.lumera.app.os.NeonOs.active && intent.getStringExtra("shelf") == "demo"
        MusicShelfDemo.on = preview && com.lumera.app.os.NeonOs.active && intent.getStringExtra("shelf") == "music"
        YtShelf.demo = preview && com.lumera.app.os.NeonOs.active && intent.getStringExtra("shelf") == "youtube"
        // The CI's stand-in app inside Neon Tokyo (the bass thread's Dojo registers the real one)
        if (preview && com.lumera.app.os.NeonOs.active && intent.getStringExtra("extra") == "demo") HomeExtraApps.demo()
        // The CI's Games tab (Neon Tokyo OS): opened on it, with two made-up controllers (the emulator has none)
        // (also without the preview, as onNewIntent takes it: a Home made anew for that intent read no games at all)
        com.lumera.app.os.OsGames.demo = com.lumera.app.os.NeonOs.active && intent.getStringExtra("games") == "demo"
        if (com.lumera.app.os.NeonOs.active && intent.getStringExtra("tab") == "games" && !intent.hasCategory(Intent.CATEGORY_HOME)) HomeGamesHook.open = true
        if (preview) previewBluetooth = intent.getStringExtra(EXTRA_BLUETOOTH)
        if (preview) previewBluetoothList = intent.getStringExtra(EXTRA_BLUETOOTH_LIST)
        setContent { com.lumera.app.ui.motion.GlideScroll {
            NeonHome(
                homePresses = homePresses.intValue,
                switcherOpens = switcherOpens.intValue,
                onLeave = if (preview) ({ finish() }) else null,
                previewStyle = previewStyle,
                previewIcons = previewIcons,
                previewTint = previewTint,
                previewTiles = previewTiles,
                previewGlass = previewGlass,
                previewLayout = previewLayout,
                previewFocus = previewFocus,
                previewWake = previewWake,
                previewBluetooth = previewBluetooth,
                previewBluetoothList = previewBluetoothList,
                previewSwitcher = previewSwitcher
            )
        }}
        // Neon Tokyo OS: the box has just booted to Home, which opens the way the TV wakes
        if (com.lumera.app.os.NeonOs.box && !preview && savedInstanceState == null &&
            SystemClock.elapsedRealtime() < BOOT_INTRO_MS && HomeMotion.let { it.load(this); it.wakesNow() } &&
            NeonIntroView.animationsOn(this)
        ) playOsIntro()
        // Neon Tokyo OS: the first time the box comes up to Home, the welcome (after the intro, if one plays)
        // (whatever state was kept: Android can have ended Home while its Wi-Fi page was up, mid-way)
        if (com.lumera.app.os.NeonOs.active && !preview && OsWelcome.step == null && OsWelcome.due(this)) {
            if (osIntro != null) OsWelcome.afterIntro = true else { OsWelcome.afterIntro = false; OsWelcome.beginFirst(this) }
        } else if (!preview) OsWelcome.resume(this, asked = intent.getStringExtra("guide") == "resume")
        // The CI asks for one of the welcome's steps ("off" closes it)
        if (com.lumera.app.os.NeonOs.active && intent.hasExtra("welcome")) OsWelcome.step = OsWelcome.stepOf(intent.getStringExtra("welcome"))
    }

    /** Deep Blue's light held at one look or hour, for the CI's pictures (Neon Tokyo OS). */
    /**
     * Neon Tokyo OS: the screen sharing page, which isn't open to other apps, asked for through
     * Home (`--es share ready|music|mirror|video|connecting`: the CI's demo states, "ready" the
     * real one; "switch-off" and "switch-on" are its switch in Settings, so the time the
     * receiver's stop holds Home can be read).
     */
    private fun shareAsk(intent: Intent): Boolean {
        if (!com.lumera.app.os.NeonOs.active || !intent.hasExtra("share")) return false
        when (intent.getStringExtra("share")) {
            "switch-off" -> { com.lumera.app.os.share.ScreenShare.setOn(this, false); return true }
            "switch-on" -> { com.lumera.app.os.share.ScreenShare.setOn(this, true); return true }
        }
        val demo = intent.getStringExtra("share")?.takeIf { it.isNotEmpty() && it != "ready" }
        runCatching {
            startActivity(Intent(this, ScreenShareActivity::class.java).apply { if (demo != null) putExtra("demo", demo) }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { android.util.Log.w("ScreenShare", "could not open", it) }
        return true
    }

    private fun tideTest(intent: Intent): Boolean {
        // ("rain", "snow", or "off" for the weather there is)
        intent.getStringExtra("glassweather")?.let { if (com.lumera.app.os.NeonOs.active) com.lumera.app.launcher.glass.GlassWeather.test(this, it) }
        val v = intent.getStringExtra("tide") ?: return false
        if (!com.lumera.app.os.NeonOs.active) return false
        val tide = com.lumera.app.launcher.glass.DeepBlueTide
        tide.test = if (v == "clock") "" else v
        // Worked out (and logged) at once: the renderer only asks on a new film frame, and a
        // decoder that can't play the film (the CI emulator) never brings one
        tide.load(this)
        tide.now(FloatArray(tide.FLOATS))
        return true
    }

    override fun onRestart() {
        super.onRestart()
        // Back from an app: the painting may have left the small picture cache meanwhile (the
        // theme picker's pictures take its places), and Home's first frames would melt into black
        if (com.lumera.app.os.NeonOs.active) warmHomeBackdrop(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The CI sets Deep Blue's light to one look (no other change)
        if (tideTest(intent)) return
        // The CI asks Home to go quiet (no other change), with one of the clock's faces for a moment
        if (com.lumera.app.os.NeonOs.active && intent.hasExtra("clock")) QuietClock.trying = intent.getStringExtra("clock")?.takeIf { it != "chosen" }
        // (and the fish to gather into the hour's figure, as at a full hour)
        if (com.lumera.app.os.NeonOs.active && intent.hasExtra("hourshow")) { HourShow.ask = intent.getStringExtra("hourshow"); return }
        if (com.lumera.app.os.NeonOs.active && intent.hasExtra("ambient")) { HomeAmbient.soon(); return }
        // The CI plays the TV's wake intro over Home (no other change)
        if (com.lumera.app.os.NeonOs.active && intent.hasExtra("intro")) {
            // "now", "neon", "tide", or "tide@0.5" (the CI: that moment of it, held)
            val ask = intent.getStringExtra("intro").orEmpty()
            playOsIntro(
                style = ask.substringBefore('@').takeIf { it == "tide" || it == "neon" || it == "crt" },
                held = ask.substringAfter('@', "").toFloatOrNull()
            )
            return
        }
        // The CI asks for one of the welcome's steps, "off" closes it (no other change)
        if (com.lumera.app.os.NeonOs.active && intent.hasExtra("welcome")) { OsWelcome.step = OsWelcome.stepOf(intent.getStringExtra("welcome")); return }
        // The CI makes a new profile as Settings does ("new"), or presses for the guide's practice (no other change)
        if (com.lumera.app.os.NeonOs.active && intent.hasExtra("guide")) {
            when (val g = intent.getStringExtra("guide")) {
                "new" -> OsWelcome.someoneNew(this)
                else -> GuidePress.entries.firstOrNull { it.name.equals(g, ignoreCase = true) }?.let { OsPractice.tell(it) }
            }
            return
        }
        // The CI sets the OS's accessibility: "still", "contrast", "both" or "off" (no other change)
        if (com.lumera.app.os.NeonOs.active && intent.hasExtra("access")) {
            val a = intent.getStringExtra("access")
            com.lumera.app.os.OsAccess.set(this, reduceMotion = a == "still" || a == "both", moreContrast = a == "contrast" || a == "both")
            return
        }
        // The CI has the OS say a word in passing (no other change)
        if (com.lumera.app.os.NeonOs.active && intent.hasExtra("say")) { com.lumera.app.os.OsNote.held = 12_000L; com.lumera.app.os.OsNote.say(this, intent.getStringExtra("say").orEmpty(), long = true); return }
        // The CI's hooks for Bold text, the profiles and how the box wakes (Neon Tokyo OS; no other change)
        if (com.lumera.app.os.OsCiHooks.take(this, intent)) return
        if (shareAsk(intent)) return
        // Neon Tokyo OS: the Control Center asks for one of Home's panels (no other change)
        intent.getStringExtra(EXTRA_PANEL)?.let { HomePanelAsk.want = OsThemeStart.route(it); return }
        // The CI's Games tab over a Home already running (no other change: run 157 started Home
        // first, so only onCreate's reading of it was never reached)
        if (com.lumera.app.os.NeonOs.active && intent.getStringExtra("tab") == "games" && !intent.hasCategory(Intent.CATEGORY_HOME)) {
            com.lumera.app.os.OsGames.demo = intent.getStringExtra("games") == "demo"
            HomeGamesHook.open = true
            HomeGamesHook.padTest = intent.hasExtra("padtest")
            HomeGamesHook.padPair = intent.hasExtra("padpair")
            HomeGamesHook.gameOptions = intent.hasExtra("gameopts")
            HomeGamesHook.pcOptions = intent.hasExtra("pcopts")
            HomeGamesHook.viewCapture = intent.hasExtra("viewcapture")
            HomeGamesHook.developAt = intent.getFloatExtra("developat", -1f).takeIf { it > 0f }
            HomeGamesHook.demoCaptures = intent.getIntExtra("democaptures", 0)
            HomeGamesHook.captureWall = intent.hasExtra("capturewall")
            HomeGamesHook.gamePictures = intent.getStringExtra("gamepictures")
            HomeGamesHook.classic = intent.hasExtra("classic")
            HomeGamesHook.allGames = intent.getStringExtra("allgames")
            HomeGamesHook.gameDrop = intent.hasExtra("gamedrop")
            HomeGamesHook.savesAway = intent.hasExtra("savesaway")
            HomeGamesHook.channelAt = intent.getFloatExtra("channelat", -1f).takeIf { it > 0f }
            HomeGamesHook.channelFails = intent.getBooleanExtra("channelfails", false)
            HomeGamesHook.channelLift = intent.getFloatExtra("channellift", -1f).takeIf { it > 0f }
            HomeGamesHook.filmAt = intent.getFloatExtra("filmat", -1f).takeIf { it > 0f }
            HomeGamesHook.leftBy = intent.getStringExtra("leftby")
            HomeGamesHook.padLevel = intent.getIntExtra("padlevel", 0).takeIf { it != 0 }
            HomeGamesHook.holdFor = intent.getFloatExtra("holdfor", 0f)
            HomeGamesHook.reelAfter = intent.getFloatExtra("reelafter", -1f).takeIf { it > 0f }
            HomeGamesHook.pcSleeps = intent.getFloatExtra("pcsleeps", 0f)
            HomeGamesHook.channel = intent.getStringExtra("channel")
            // (which theme is found for each of these games, said in the log)
            intent.getStringExtra("themes")?.let { GameThemes.probe(this, it) }
            // (a USB stick stand-in for Add games: the emulator has no USB)
            com.lumera.app.os.GameUsb.demo = com.lumera.app.os.OsGames.demo
            HomeGamesHook.pcSetup = intent.hasExtra("pcsetup")
            return
        }
        // Home pressed again while the home screen shows, or a preview that became the home screen
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            preview = false
            previewStyle = null
            previewIcons = null
            previewTint = null
            previewTiles = null
            previewGlass = null
            previewFocus = null
            previewLayout = null
            HomeWidgets.preview(null)
            HomeToday.demo = false
            // Timed as each press comes, not when the screen gets to it: back from an app the
            // TV is busy, and two presses could otherwise reach the screen as one
            val now = SystemClock.uptimeMillis()
            // Neon Tokyo OS: by the presses as the remote made them, when the overlay saw them
            val pressed = if (com.lumera.app.os.NeonOs.active) HomePress.take(now) else null
            val twice = pressed ?: (now - lastHomeAt < BtRules.DOUBLE_HOME_MS)
            if (com.lumera.app.os.NeonOs.active) android.util.Log.i("AppLeave", "Home press ${if (twice) "two" else "one"} (${if (pressed != null) "as pressed" else "${now - lastHomeAt} ms after the last"})")
            // A third press starts over rather than closing what the second opened
            lastHomeAt = if (twice) 0L else now
            // (the guide's practice has the press: nothing but its picture answers)
            if (OsPractice.home(twice)) return
            // (someone at the door, set aside while one went on with something: Home shows them again)
            if (com.lumera.app.os.NeonOs.active && !twice) HomeDoorKeys.back()
            // Neon Tokyo OS: back from an app, Home's first frame is that app as it was left, which
            // then zooms out of the screen (into its card, if this press is the first of two).
            // Set before Home draws again, so not one frame of Home shows ahead of it
            // (and the system's own animation left out, which played over the zoom: the second of
            // two presses, run 50456553880, began a second transition that showed a black screen)
            if (com.lumera.app.os.NeonOs.active && ((!twice && AppLeave.arrive()) || twice)) AppLeave.stillWindow(this)
            HomeBackTo.pressed()
            homePresses.intValue++
            previewSwitcher = null
            if (twice) switcherOpens.intValue++
        } else {
            // Asked to show a style while already open, as from Settings again: show it
            intent.getStringExtra(EXTRA_STYLE)?.let { previewStyle = HomeStyle.of(it) }
            intent.getStringExtra(EXTRA_ICONS)?.let { previewIcons = IconPack.of(it) }
            intent.getStringExtra(EXTRA_TINT)?.let { previewTint = IconTint.of(it) }
            tilesOf(intent)?.let { previewTiles = it }
            HomeGlass.of(intent.getStringExtra(EXTRA_GLASS))?.let { previewGlass = it }
            GlassFocus.of(intent.getStringExtra(EXTRA_FOCUS))?.let { previewFocus = it }
            layoutOf(intent)?.let { previewLayout = it }
            previewWake = intent.getStringExtra(EXTRA_WAKE)
            widgetsOf(intent)?.let { HomeWidgets.preview(it) }
            intent.getStringExtra(EXTRA_TODAY)?.let { HomeToday.demo = it == "demo" }
            previewBluetooth = intent.getStringExtra(EXTRA_BLUETOOTH)
            previewBluetoothList = intent.getStringExtra(EXTRA_BLUETOOTH_LIST)
            if (intent.hasExtra(EXTRA_SWITCHER)) {
            previewSwitcher = intent.getStringExtra(EXTRA_SWITCHER)
            SwitcherNow.ask(intent)
            switcherOpens.intValue++
        }
        }
    }

    /** "Weather,Calendar,Network" shows those widgets, as the emulator test asks. */
    private fun widgetsOf(intent: Intent): WidgetSetup? =
        intent.getStringExtra(EXTRA_WIDGETS)?.split(',')
            ?.mapNotNull { name -> WidgetKind.values().firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } }
            ?.let { WidgetSetup(kinds = it.toSet()) }

    private fun tilesOf(intent: Intent): List<String>? =
        intent.getStringExtra(EXTRA_TILES)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }

    private fun layoutOf(intent: Intent): Set<String>? =
        intent.getStringExtra(EXTRA_LAYOUT)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()

    companion object {
        /** The intro has played and the home screen settled before the setup card comes. */
        private const val SETUP_DELAY_MS = 4_000L

        /** Home started this soon after the box came up is its first start since booting. */
        private const val BOOT_INTRO_MS = 3 * 60_000L

        /** How long Home's main must have answered quickly before the box's services start ([afterCalm]). */
        private const val AFTER_CALM_MS = 2_000L
        private const val AFTER_CALM_LATEST_MS = 15_000L

        /** Neon Tokyo OS: a panel of Home's to open, asked by the Control Center: inputs, bluetooth or motion. */
        const val EXTRA_PANEL = "panel"

        /** The key of a [HomeStyle] to show a preview in. */
        const val EXTRA_STYLE = "style"

        /** The key of an [IconPack] to show a preview with. */
        const val EXTRA_ICONS = "icons"

        /** The key of an [IconTint] to show the icons of a preview in. */
        const val EXTRA_TINT = "tint"

        /** The key of a [HomeGlass] to show a preview in. */
        const val EXTRA_GLASS = "glass"

        /** "on" or "off": NeonGlass (the film on the graphics chip under real glass) for a preview. */
        const val EXTRA_NEON_GLASS = "neonglass"

        /** The key of a [GlassFocus] the liquid glass tiles of a preview play. */
        const val EXTRA_FOCUS = "focus"

        /**
         * How to lay a preview out, separated by commas: down (Watch & listen at the foot),
         * consoles (on Home too), square (icons) and names (all the time); a word left out is off.
         */
        const val EXTRA_LAYOUT = "layout"

        /** The packages of the apps to show on the Home row of a preview, separated by commas. */
        const val EXTRA_TILES = "tiles"

        /** The id of a console whose card to show, as if it had just been switched on. */
        const val EXTRA_WAKE = "wake"

        /** Widgets to show in a preview, by name, separated by commas. */
        const val EXTRA_WIDGETS = "widgets"
        /** The name of a Bluetooth device whose card to show, as if it had just been switched on. */
        const val EXTRA_BLUETOOTH = "bluetooth"

        /** Names of made-up Bluetooth devices, separated by commas, for the Bluetooth corner. */
        const val EXTRA_BLUETOOTH_LIST = "bluetoothlist"
        /** "demo" fills the Today row with made-up weather, a game, a song and lights. */
        const val EXTRA_TODAY = "today"

        /** Opens the app switcher at once, as Home pressed twice does. */
        const val EXTRA_SWITCHER = "switcher"
    }
}

/** Neon Tokyo OS: the box's picture settings are written down once per app start. */
private object PictureReport { @Volatile var done = false }

/** Neon Tokyo OS: the Home panel the Control Center asked for, taken by the home screen. */
internal object HomePanelAsk {
    var want by androidx.compose.runtime.mutableStateOf<String?>(null)
}
