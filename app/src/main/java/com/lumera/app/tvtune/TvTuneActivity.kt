package com.lumera.app.tvtune

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lumera.app.R
import com.lumera.app.launcher.GlassInk
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.NeonGlyph
import com.lumera.app.launcher.NowPlayingListener
import com.lumera.app.overlay.NeonOverlayService
import com.lumera.app.overlay.OverlayPrefs
import com.lumera.app.siri.ShizukuBridge
import com.lumera.app.ui.components.NeonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Optimize TV: the best settings for this TV and the access Neon's features need, on the TV with
 * the remote, no computer. The left column is the setup script's steps, run through Shizuku; the
 * right one asks Android for each permission on its own page or dialog. Every row says what it
 * does, and every step can be turned off again (or all of them, with Undo all).
 */
class TvTuneActivity : ComponentActivity() {
    private var engine by mutableStateOf(TvTune.Engine.Missing)
    private var state by mutableStateOf(TvTune.State())
    private var access by mutableStateOf(Access())
    private var busy by mutableStateOf<String?>(null)
    private var note by mutableStateOf<String?>(null)
    private var demo = false
    private var reading = false
    private var asked: Array<String> = emptyArray()

    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // A permission refused twice is never asked again: Android's app page is where it is turned on then
        if (result.values.any { !it } && asked.none { shouldShowRequestPermissionRationale(it) }) openAppPage()
        refresh()
    }

    /** What Neon's features may do. */
    data class Access(
        val installs: Boolean = false,
        val overlays: Boolean = false,
        val music: Boolean = false,
        val dnd: Boolean = false,
        val bluetooth: Boolean = false,
        val wifiNames: Boolean = false,
        val voice: Boolean = false
    ) {
        val all get() = installs && overlays && music && dnd && bluetooth && wifiNames && voice
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The TV test shows the page as it looks with Shizuku running, which the emulator has not
        demo = TvTune.isEmulator && intent.getBooleanExtra(EXTRA_DEMO, false)
        setContent { Page() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Shizuku started or Neon allowed in another app, a permission page left: all show up here
                var tick = 0
                while (true) {
                    // the shell questions (package lists) only every 8 s: they cost the TV a little each time
                    refresh(full = tick++ % 4 == 0)
                    delay(2_000L)
                }
            }
        }
    }

    private fun refresh(full: Boolean = true) {
        if (demo) {
            engine = TvTune.Engine.Ready
            state = TvTune.State(bloatFound = 7, bloatOff = 7, neonHome = true, fastMenus = true, neonDream = false)
            access = Access(installs = true, overlays = true, music = true, dnd = false, bluetooth = true, wifiNames = true, voice = false)
            return
        }
        access = readAccess(this)
        if (reading) return
        reading = true
        lifecycleScope.launch {
            try {
                val e = withContext(Dispatchers.IO) { TvTune.engine(this@TvTuneActivity) }
                val changed = e != engine
                engine = e
                if (full || changed) state = withContext(Dispatchers.IO) { TvTune.read(this@TvTuneActivity) }
            } finally {
                reading = false
            }
        }
    }

    /** Runs one step off the main thread, one at a time, and says how it went. */
    private fun work(label: String, job: (progress: (String) -> Unit) -> String) {
        if (busy != null) return
        if (demo) { note = "$label (preview: nothing changed on this TV)"; return }
        busy = label
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { job { p -> lifecycleScope.launch { busy = p } } }.getOrElse { it.message ?: it.toString() }
            }
            busy = null
            note = result
            refresh()
        }
    }

    // --- permissions ---------------------------------------------------------------------------

    private fun request(vararg perms: String) {
        asked = arrayOf(*perms)
        ask.launch(asked)
    }

    private fun openAppPage() = runCatching {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** The TV's own page for a switch if it has one, else the shell through Shizuku, else a note. */
    private fun pageOrShell(page: Intent?, shell: () -> Boolean, what: String) {
        if (page != null && page.resolveActivity(packageManager) != null &&
            runCatching { startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        ) return
        if (engine == TvTune.Engine.Ready) {
            work("Allowing $what…") { if (shell()) "Allowed: $what" else "The TV did not allow $what" }
        } else {
            note = "This TV has no settings page for $what. Set up Shizuku on the left and press Allow again"
        }
    }

    private fun allowInstalls() = pageOrShell(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")),
        { TvTune.allowInstalls(this@TvTuneActivity) }, "updates"
    )

    private fun allowOverlays() {
        if (OverlayPrefs.canSwitch(this) && OverlayPrefs.switchService(this, true)) { refresh(); return }
        note = "Pick \"Neon Tokyo overlays\" and switch it on, then press Back"
        if (!OverlayPrefs.openAccessibility(this)) note = "Open the TV's Settings › Accessibility and switch on Neon Tokyo overlays"
    }

    private fun allowMusic() {
        if (com.lumera.app.launcher.NowPlaying.openSettings(this)) return
        pageOrShell(null, { TvTune.allowListener(this@TvTuneActivity, android.content.ComponentName(this, NowPlayingListener::class.java)) }, "the music widget")
    }

    private fun allowDnd() = pageOrShell(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), { TvTune.allowDnd(this@TvTuneActivity) }, "Do Not Disturb")

    // --- the page -------------------------------------------------------------------------------

    @Composable
    private fun Page() {
        val firstFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
        val ready = engine == TvTune.Engine.Ready
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF07060D))
                .background(
                    Brush.radialGradient(
                        listOf(NeonPalette.Magenta.copy(alpha = 0.16f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(0f, 0f), radius = 1400f
                    )
                )
                .background(
                    Brush.radialGradient(
                        listOf(NeonPalette.Cyan.copy(alpha = 0.10f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(3000f, 2000f), radius = 1800f
                    )
                )
                .padding(horizontal = 48.dp, vertical = 30.dp)
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        BasicText("Optimize TV", style = TextStyle(fontFamily = Title, fontSize = 30.sp, color = Color.White))
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            "The best settings for this TV, set here with the remote. Each one says what it does and can be turned off again.",
                            style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f))
                        )
                    }
                    Spacer(Modifier.width(20.dp))
                    EngineBadge()
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(
                        if (ready) "Optimize everything" else "Set up Shizuku first",
                        primary = true,
                        enabled = ready,
                        modifier = Modifier.focusRequester(firstFocus),
                        onClick = { work("Optimizing…") { p -> TvTune.optimizeAll(this@TvTuneActivity, p).joinToString(". ") } }
                    )
                    Spacer(Modifier.width(12.dp))
                    Pill("Undo all", enabled = ready, onClick = { work("Putting everything back…") { TvTune.undoAll(this@TvTuneActivity).joinToString(". ") } })
                    Spacer(Modifier.width(20.dp))
                    val line = busy ?: note
                    if (line != null) {
                        if (busy != null) Spinner()
                        Spacer(Modifier.width(8.dp))
                        BasicText(
                            line,
                            maxLines = 2,
                            style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = if (busy != null) NeonPalette.Cyan else Color.White.copy(alpha = 0.75f), lineHeight = 17.sp)
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Panel("Speed and ads", Modifier.weight(1.05f)) { Tuning(ready) }
                    Panel("Access for Neon", Modifier.weight(1f)) { AccessRows() }
                }
            }
        }
    }

    @Composable
    private fun ColumnScope.Tuning(ready: Boolean) {
        if (!ready) {
            SetupSteps()
            Spacer(Modifier.height(10.dp))
        }
        val s = state
        Toggle(
            Glyph.NeonTokyo, "No ads on Home",
            "Neon Home answers the Home button. The Google TV home screen, its shop and its ads are turned off.",
            s.neonHome, ready
        ) { on -> work(if (on) "Making Neon Home the home screen…" else "Bringing the TV's home screen back…") { TvTune.neonHome(this@TvTuneActivity, on) } }
        Toggle(
            Glyph.Layers, "Bloat off",
            "TCL Safety Guard, TCL Channel, browser, smart home, dashboard, Google feedback and Play Games stop running in the background." +
                if (s.bloatFound > 0) " ${s.bloatOff} of ${s.bloatFound} off." else "",
            s.debloated, ready
        ) { on -> work(if (on) "Turning off bloat…" else "Turning the bloat back on…") { TvTune.debloat(this@TvTuneActivity, on) } }
        Toggle(
            Glyph.Sparkle, "Quicker menus",
            "Window and screen changes at 0.5×, so the TV feels snappier. Animations inside apps stay as they are.",
            s.fastMenus, ready
        ) { on -> work("Changing the menu speed…") { TvTune.fastMenus(this@TvTuneActivity, on) } }
        Toggle(
            Glyph.Moon, "Neon screensaver",
            "Neon Tokyo night instead of Google's Ambient mode, which keeps loading photos over the network.",
            s.neonDream, ready
        ) { on -> work("Setting the screensaver…") { TvTune.neonDream(this@TvTuneActivity, on) } }
        Once(
            Glyph.Gear, "Compile apps",
            "Builds the apps ahead of time, as the TV only does when idle overnight. They start quicker and stutter less. Takes a few minutes.",
            "Run", ready
        ) { work("Compiling apps, a few minutes…") { TvTune.compileApps() } }
        Once(
            Glyph.Server, "Clear app caches",
            "Frees the space apps keep as cache. They fill it again as they need it.",
            "Clear", ready
        ) { work("Clearing app caches…") { TvTune.trimCaches() } }
    }

    @Composable
    private fun SetupSteps() {
        val e = engine
        Box(
            Modifier
                .fillMaxWidth()
                .background(NeonPalette.Magenta.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                .border(1.dp, NeonPalette.Magenta.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column {
                BasicText(
                    "One-time setup: Shizuku runs these steps on the TV, the way a computer would over ADB.",
                    style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = NeonPalette.Magenta)
                )
                Spacer(Modifier.height(8.dp))
                Row1(
                    Glyph.Download, "1  Install Shizuku",
                    "A free helper. Neon fetches its TV version from GitHub.",
                    done = e != TvTune.Engine.Missing,
                    actions = listOf("Install" to { work("Installing Shizuku…") { p -> TvTune.installShizuku(this@TvTuneActivity, p) ?: "Confirm the install on the TV's screen" } })
                )
                Row1(
                    Glyph.Key, "2  Start Shizuku",
                    "Turn on Developer options (Settings › System › About › press Android TV OS build 7 times). In Shizuku pick Wireless debugging, pair with the code the TV shows, press Start, and turn on Start on boot.",
                    done = e == TvTune.Engine.NotAllowed || e == TvTune.Engine.Ready,
                    actions = listOf(
                        "Open Shizuku" to { if (!TvTune.openShizuku(this@TvTuneActivity)) note = "Install Shizuku first"; Unit },
                        "About" to { runCatching { startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; Unit }
                    )
                )
                Row1(
                    Glyph.Shield, "3  Allow Neon",
                    "Shizuku asks once whether Neon Tokyo may use it.",
                    done = e == TvTune.Engine.Ready,
                    actions = listOf("Allow" to {
                        if (e == TvTune.Engine.NotAllowed) ShizukuBridge.requestPermission() else note = "Start Shizuku first"
                        Unit
                    })
                )
            }
        }
    }

    @Composable
    private fun ColumnScope.AccessRows() {
        val a = access
        Row1(Glyph.Update, "Updates by themselves", "Neon Tokyo installs its own updates from the version pill.", a.installs, listOf("Allow" to ::allowInstalls))
        Row1(Glyph.Picture, "Settings button and overlays", "The Control Center, picture diagnostics and the gaming HUD. Only watches the remote's buttons.", a.overlays, listOf("Allow" to ::allowOverlays))
        Row1(Glyph.Speaker, "Music widget", "Shows what Spotify or YouTube Music plays on Neon Home.", a.music, listOf("Allow" to ::allowMusic))
        Row1(Glyph.Lock, "Do Not Disturb", "The Control Center's switch for the TV's own Do Not Disturb.", a.dnd, listOf("Allow" to ::allowDnd))
        Row1(Glyph.Bluetooth, "Bluetooth corner", "Which headphones and speakers are on, and connecting them.", a.bluetooth,
            listOf("Allow" to { if (Build.VERSION.SDK_INT >= 31) request(Manifest.permission.BLUETOOTH_CONNECT); Unit }))
        Row1(Glyph.Wifi, "Wi-Fi names", "Android only names networks to apps it lets see the location. Nothing is located.", a.wifiNames,
            listOf("Allow" to { request(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) }))
        Row1(Glyph.Mic, "Voice with the Siri Remote", "The TV's speech recognizer asks for this. The sound comes from the remote, never the TV.", a.voice,
            listOf("Allow" to { request(Manifest.permission.RECORD_AUDIO) }))
        Spacer(Modifier.height(6.dp))
        BasicText(
            "Each is allowed on Android's own page or dialog, and can be taken back there under Apps › Neon Tokyo.",
            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Color.White.copy(alpha = 0.4f), lineHeight = 16.sp)
        )
    }

    // --- pieces ---------------------------------------------------------------------------------

    @Composable
    private fun EngineBadge() {
        val (text, color) = when (engine) {
            TvTune.Engine.Ready -> "Shizuku ready" to NeonPalette.Cyan
            TvTune.Engine.NotAllowed -> "Shizuku running, allow Neon" to NeonPalette.Sun
            TvTune.Engine.Stopped -> "Shizuku not started" to NeonPalette.Sun
            TvTune.Engine.Missing -> "Shizuku not installed" to NeonPalette.Magenta
        }
        Row(
            Modifier
                .background(color.copy(alpha = 0.12f), RoundedCornerShape(50))
                .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(8.dp).background(color, CircleShape))
            Spacer(Modifier.width(8.dp))
            BasicText(text, style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Color.White))
        }
    }

    @Composable
    private fun Panel(title: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
        Column(modifier.fillMaxHeight()) {
            BasicText(title.uppercase(), style = TextStyle(fontFamily = Body, fontSize = 12.sp, letterSpacing = 2.sp, color = Color.White.copy(alpha = 0.45f)))
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), content = content)
        }
    }

    @Composable
    private fun Toggle(glyph: Glyph, title: String, detail: String, on: Boolean, ready: Boolean, onSet: (Boolean) -> Unit) =
        Row1(glyph, title, if (ready) detail else "$detail Needs Shizuku.", on, if (ready) listOf((if (on) "Turn off" else "Turn on") to { onSet(!on) }) else emptyList(), showWhenDone = true)

    @Composable
    private fun Once(glyph: Glyph, title: String, detail: String, action: String, ready: Boolean, onRun: () -> Unit) =
        Row1(glyph, title, if (ready) detail else "$detail Needs Shizuku.", false, if (ready) listOf(action to onRun) else emptyList())

    /** One row: a round mark (a check once done), what it is, what it does, and its buttons. */
    @Composable
    private fun Row1(
        glyph: Glyph,
        title: String,
        detail: String,
        done: Boolean,
        actions: List<Pair<String, () -> Unit>>,
        showWhenDone: Boolean = false
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).background(if (done) NeonPalette.Cyan else Color.White.copy(alpha = 0.08f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                NeonGlyph(if (done) Glyph.Check else glyph, if (done) GlassInk else Color.White, Modifier.size(21.dp), plain = true)
            }
            Spacer(Modifier.width(12.dp))
            // Two or more buttons sit under the text, so a long explanation keeps the full width.
            val below = actions.size > 1
            Column(Modifier.weight(1f)) {
                BasicText(title, style = TextStyle(fontFamily = Body, fontSize = 16.sp, color = Color.White))
                BasicText(detail, style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f), lineHeight = 16.sp))
                if (below && (!done || showWhenDone)) {
                    Row(Modifier.padding(top = 8.dp)) {
                        actions.forEachIndexed { i, (label, onClick) ->
                            if (i > 0) Spacer(Modifier.width(10.dp))
                            Pill(label, small = true, onClick = onClick)
                        }
                    }
                }
            }
            if (!below && (!done || showWhenDone)) {
                actions.forEach { (label, onClick) ->
                    Spacer(Modifier.width(10.dp))
                    Pill(label, small = true, onClick = onClick)
                }
            }
        }
    }

    @Composable
    private fun Pill(
        text: String,
        modifier: Modifier = Modifier,
        primary: Boolean = false,
        small: Boolean = false,
        enabled: Boolean = true,
        onClick: () -> Unit
    ) {
        var focused by remember { mutableStateOf(false) }
        val lit by animateFloatAsState(if (focused) 1f else 0f, tween(150), label = "TunePill")
        val shape = RoundedCornerShape(50)
        val rest = if (primary && enabled) NeonPalette.Magenta.copy(alpha = 0.85f) else Color.White.copy(alpha = if (enabled) 0.12f else 0.06f)
        Box(
            modifier
                .onFocusChanged { focused = it.isFocused }
                .graphicsLayer { val s = 1f + 0.06f * lit; scaleX = s; scaleY = s }
                .background(lerp(rest, Color.White, lit), shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (enabled && busy == null) onClick() }
                .padding(horizontal = if (small) 14.dp else 22.dp, vertical = if (small) 7.dp else 10.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicText(
                text,
                maxLines = 1,
                style = TextStyle(
                    fontFamily = Body,
                    fontSize = if (small) 13.sp else 15.sp,
                    color = lerp(Color.White.copy(alpha = if (enabled) 1f else 0.45f), GlassInk, lit)
                )
            )
        }
    }

    @Composable
    private fun Spinner() {
        val t by androidx.compose.animation.core.rememberInfiniteTransition(label = "TuneSpin").animateFloat(
            0f, 360f, androidx.compose.animation.core.infiniteRepeatable(tween(900, easing = androidx.compose.animation.core.LinearEasing)), label = "TuneSpinA"
        )
        Box(
            Modifier
                .size(14.dp)
                .graphicsLayer { rotationZ = t }
                .border(2.dp, Brush.sweepGradient(listOf(Color.Transparent, NeonPalette.Cyan)), CircleShape)
        )
    }

    companion object {
        private val Body = FontFamily(Font(R.font.outfit_medium, FontWeight.Medium))
        private val Title = Body
        const val EXTRA_DEMO = "demo"

        fun open(context: Context) = runCatching {
            context.startActivity(Intent(context, TvTuneActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess

        fun readAccess(context: Context): Access {
            fun has(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
            val nm = context.getSystemService(NotificationManager::class.java)
            return Access(
                installs = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls(),
                overlays = OverlayPrefs.serviceOn(context) || NeonOverlayService.running,
                music = com.lumera.app.launcher.NowPlaying.allowed(context),
                dnd = runCatching { nm?.isNotificationPolicyAccessGranted == true }.getOrDefault(false),
                bluetooth = Build.VERSION.SDK_INT < 31 || has(Manifest.permission.BLUETOOTH_CONNECT),
                wifiNames = has(Manifest.permission.ACCESS_FINE_LOCATION),
                voice = has(Manifest.permission.RECORD_AUDIO)
            )
        }
    }
}
