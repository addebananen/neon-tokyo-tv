package com.lumera.app.launcher

import com.lumera.app.os.osTv

import com.lumera.app.os.noWidow
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.Crossfade
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.os.OsGames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first

/**
 * Neon Tokyo OS: the welcome the box opens with the first time Home comes up (after the wake
 * intro, if it plays), until it has been gone through or skipped once. Never on the test emulator
 * on its own, whose Home has to stay as it is for every other picture: there the CI asks for a
 * step (`--es welcome N`, `--es welcome off` to close it).
 */
internal object OsWelcome {
    private const val PREFS = "neon_os_welcome"

    /** The step Home shows the welcome at, or null while it isn't showing. */
    var step by mutableStateOf<Int?>(null)

    /**
     * What is gone through: the box's first start, one person's own half of it (every new profile,
     * and again from Settings), or only the page of all the box can do.
     */
    enum class Run { Box, Person, More }

    /** Its last page is on its way into Home, which comes up under it meanwhile. */
    var leaving by mutableStateOf(false)
        internal set

    var run by mutableStateOf(Run.Box)
        private set

    /** The profile this run was made for, and who was here before: Back on its first page thinks better of it. */
    class Made(val id: String, val before: String?)

    var made: Made? = null
        private set

    /** The box's very first start: whoever it is for starts on a clean Home. */
    var first = false
        private set

    fun begin(what: Run, made: Made? = null, first: Boolean = false, at: String? = null) {
        run = what
        // (an earlier one may have been on its way out as its Home went)
        leaving = false
        this.made = made
        this.first = first
        val steps = stepsOf(what)
        step = (steps.firstOrNull { it.name == at } ?: steps.first()).ordinal
        Log.i("OsWelcome", "begins: $what" + if (at != null) ", at $at again" else "")
    }

    /**
     * Where a set-up somebody has begun stands, kept as it goes: a box that loses its power in the
     * middle of it goes on there, and no profile is left half made with an empty Home (speed critic,
     * round 33). Only a set-up that isn't made yet: one looked at again from Settings is just left.
     */
    fun keep(context: Context, at: String) {
        val m = made
        if (m == null && !first) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("at", at).putString("for", m?.id).putString("before", m?.before).apply()
    }

    private fun forget(context: Context) {
        val kept = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (kept.contains("at")) kept.edit().remove("at").remove("for").remove("before").apply()
    }

    /**
     * Home comes up in a new process: a set-up that was under way goes on where it stood. (The test
     * emulator, which stops the app between its pictures, asks for it: [asked].)
     */
    fun resume(context: Context, asked: Boolean = false): Boolean {
        if (step != null || !com.lumera.app.os.NeonOs.active) return false
        val kept = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val at = kept.getString("at", null) ?: return false
        if (emulator && !asked) return false
        val id = kept.getString("for", null)
        if (id == null) return false.also { if (!due(context)) forget(context) }
        // (gone, or somebody else is here now: theirs is done as it is)
        val profiles = HomeProfiles.get(context)
        if (profiles.active().id != id) return false.also {
            // (with the look a skipped set-up gives, never an empty Home that waits for them)
            runCatching { val style = profiles.styleForNew(); profiles.edit(id) { if (it.style == HomeStyle.BASE) it.copy(style = style) else it } }
            forget(context)
        }
        begin(Run.Person, Made(id, kept.getString("before", null)), at = at)
        return true
    }

    /** The box's first start, from the step it had come to. */
    fun beginFirst(context: Context) =
        begin(Run.Box, first = true, at = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).takeIf { it.getString("for", null) == null }?.getString("at", null))

    /**
     * Home pressed while this is up: what is only looked at goes, and Home is there (true); a set-up
     * that isn't finished stays, and says so.
     */
    fun home(context: Context): Boolean {
        if (step == null) return true
        if (made == null && !first) { step = null; return true }
        Log.i("OsWelcome", "Home pressed: it stays: not finished")
        com.lumera.app.os.OsNote.say(context, "Home opens when the set-up is finished")
        return false
    }

    /**
     * Somebody new: a profile of their own, on a Home with nothing on it but the apps, and the guide
     * that makes it theirs.
     */
    fun someoneNew(context: Context) {
        val profiles = HomeProfiles.get(context)
        val before = profiles.active().id
        // (on Neon Tokyo's own look, the one the guide says it starts from; who skips gets one of their own, [skipped])
        val made = profiles.add("Profile ${profiles.profiles.value.size + 1}", HomeStyle.BASE)
        HomeBoard.set(context, made.id, BoardSetup(emptyList()))
        begin(Run.Person, Made(made.id, before))
        keep(context, WelcomeStep.Hello.name)
    }

    /** The set-up skipped on its first page: a look nobody else here has, so the profiles can be told apart. */
    fun skipped(context: Context) {
        val m = made ?: return
        val profiles = HomeProfiles.get(context)
        val style = profiles.styleForNew()
        profiles.edit(m.id) { if (it.style == HomeStyle.BASE) it.copy(style = style) else it }
    }

    /** Not after all: the new profile goes, and who was here before is back. */
    fun never(context: Context) {
        val m = made ?: return
        val profiles = HomeProfiles.get(context)
        m.before?.let { profiles.select(it) }
        profiles.remove(m.id)
        HomeBoard.reset(context, m.id)
        forget(context)
        made = null
        step = null
        Log.i("OsWelcome", "never mind")
    }

    /** Due while the wake intro still plays: shown as it ends. */
    var afterIntro = false

    private val emulator: Boolean get() = Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish"

    /** Not yet gone through on this box. */
    fun due(context: Context): Boolean =
        com.lumera.app.os.NeonOs.active && !emulator &&
            !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("done", false)

    fun done(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("done", true).remove("at").remove("for").remove("before").apply()
        afterIntro = false
        made = null
        first = false
        step = null
        leaving = false
    }

    /**
     * The step the CI asks for: by its name ("you", "look"), or by its number as the steps were
     * before the You step came (0 hello, 1 network, 2 controllers, 3 look, 4 ready), so the
     * other parts' shots still land on theirs. "person:look" is the same step in a new profile's
     * own guide, "more" the page of all there is. Null ("off") closes the welcome.
     */
    fun stepOf(asked: String?): Int? {
        val arg = asked?.substringAfter(':') ?: return null
        run = if (arg.equals("more", ignoreCase = true)) Run.More else if (asked.startsWith("person:")) Run.Person else Run.Box
        WelcomeStep.entries.indexOfFirst { it.name.equals(arg, ignoreCase = true) }.takeIf { it >= 0 }?.let { return it }
        val name = arg.toIntOrNull()?.let { listOf("hello", "network", "controllers", "look", "ready").getOrNull(it) } ?: return null
        return WelcomeStep.entries.indexOfFirst { it.name.equals(name, ignoreCase = true) }.takeIf { it >= 0 }
    }
}

/** The welcome's steps, in order, by the name the line over each says. */
private enum class WelcomeStep(val caption: String) {
    Hello("Welcome"), Network("Network"), Controllers("Controllers"), Phone("Phone"), You("You"), Look("Look"),
    Motion("Motion"), Rest("At rest"), Widgets("Widgets"), Cat("The cat"), Voice("Voice"), Tour("Your Home"), Practice("The remote"), Ready("Ready"), More("What it can do")
}

/** The steps of [run], in order: the box's own (network, controllers, phone, the cat) only at its first start. */
private fun stepsOf(run: OsWelcome.Run): List<WelcomeStep> = when (run) {
    OsWelcome.Run.More -> listOf(WelcomeStep.More)
    OsWelcome.Run.Person -> WelcomeStep.entries - setOf(WelcomeStep.Network, WelcomeStep.Controllers, WelcomeStep.Phone, WelcomeStep.Cat, WelcomeStep.More)
    OsWelcome.Run.Box -> WelcomeStep.entries - WelcomeStep.More
}.filter {
    // (the TCL edition has no controllers to set up, and its Home has no widgets; the assistant's step is there once the assistant is)
    !(com.lumera.app.os.NeonOs.lite && it == WelcomeStep.Controllers) && !(!com.lumera.app.os.NeonOs.box && it == WelcomeStep.Widgets) && !(it == WelcomeStep.Voice && !OsGuide.voice)
}

/** The night behind the words: deep sea, so warm light under it turns to dusk and never to brown. */
private val Sea = Color(0xFF040E30)
private val Night = Color(0xFF040914)
private val Cyan = Color(0xFF39C6FF)
private val Soft = Color.White.copy(alpha = 0.7f)
private val Faint = Color.White.copy(alpha = 0.5f)
// (what says connected is the OS's one cyan, as in Settings and the Control Center: round 54
// found the network step's Wi-Fi disc green)
private val Good = OsChosen
private val Warm = Color(0xFFFFB86B)

// (getters: Bold text changes the typeface while the welcome is up)
private val TitleStyle get() = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 38.sp, color = Color.White)
private val SubStyle get() = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 23.sp, color = Soft)
/** The same for the guide's steps (OsGuideSteps.kt) and whoever adds one. */
internal val WelcomeTitle get() = TitleStyle
internal val WelcomeWords get() = SubStyle

/**
 * The welcome, over Home: hello, the network, controllers and the remote, a look to start with
 * (tried on Home itself, the night over it thinning so it shows), and the few presses worth
 * knowing. A step slides in from the side it is gone to; Back goes a step back. The night is
 * deepest at the left, where the words are, so Home stays there behind it, already the TV's.
 */
@Composable
internal fun OsWelcomeSheet(profiles: HomeProfiles, profile: HomeProfile, start: Int, onDone: () -> Unit) {
    val context = LocalContext.current
    val run = OsWelcome.run
    val steps = remember(run) { stepsOf(run) }
    val last = steps.lastIndex
    var at by remember(start, run) { mutableIntStateOf(steps.indexOfFirst { it.ordinal >= start }.coerceAtLeast(0)) }
    // (what else there is, looked at from the last page: Back goes there again)
    var more by remember(start, run) { mutableStateOf(false) }
    fun go(to: Int) { at = to.coerceIn(0, last) }
    val hands = remember { GuideHands() }
    // (what the look was called on its card, for the last page)
    var named by remember(start, run) { mutableStateOf<String?>(null) }
    fun finish() {
        Log.i("OsWelcome", "done")
        OsWelcome.done(context)
        onDone()
    }
    // (a clean Home to begin with, whatever of this is gone through: widgets are for who wants them)
    LaunchedEffect(Unit) { if (OsWelcome.first && com.lumera.app.os.NeonOs.box && HomeBoard.untouched(context, profile.id)) HomeBoard.set(context, profile.id, BoardSetup(emptyList())) }
    val step = if (more) WelcomeStep.More else steps[at.coerceIn(0, last)]
    LaunchedEffect(step) { Log.i("OsWelcome", "step ${step.name.lowercase()}"); if (!more) OsWelcome.keep(context, step.name) }
    // Into the Home that was made: the TV comes up to one until it is the screen
    val into = remember { Animatable(0f) }
    var going by remember { mutableStateOf(false) }
    LaunchedEffect(going) {
        if (!going) return@LaunchedEffect
        // (Home comes up under the night as it thins, not after it: 820 ms in all before, speed critic, round 33)
        OsWelcome.leaving = true
        if (!com.lumera.app.os.OsAccess.still) into.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
        finish()
    }

    Dialog(
        onDismissRequest = {
            when {
                hands.back != null -> hands.back?.invoke()
                more -> more = false
                going -> Unit
                at > 0 -> go(at - 1)
                run == OsWelcome.Run.More -> finish()
                OsWelcome.made != null -> { OsWelcome.never(context); onDone() }
                run == OsWelcome.Run.Person -> finish()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        // Home behind keeps its own light: the night over it is drawn here
        val view = LocalView.current
        val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            // (the film under Home blurred too, where the box can)
            blurBehind(window, blur)
            onDispose { }
        }
        val clear by animateFloatAsState(if (step == WelcomeStep.Look) 1f else 0f, tween(700, easing = FastOutSlowInEasing), label = "WelcomeClear")
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(240, easing = FastOutSlowInEasing)) }
        // (the pairing sheet over a step: the step's words step away under it)
        val under by animateFloatAsState(if (SubSheet.on) 0f else 1f, tween(240), label = "WelcomeUnder")
        Box(Modifier.fillMaxSize()) {
        // On the look step, the look in focus as soft light behind it, from its own picture: Home
        // behind puts a look on seconds later (and the emulator's never showed it: rounds 33-35
        // found the same light behind every look)
        val tried = WelcomeLookShown.theme
        // (and on every other step of one's own the Home it is for, from its picture as the TV here shows
        // it: Home itself, a moment ago somebody else's, can be seconds from having put it on)
        if (run == OsWelcome.Run.Person || at > steps.indexOf(WelcomeStep.Look) && steps.contains(WelcomeStep.Look)) {
            val lit = remember(roomWallpaper(profile), com.lumera.app.launcher.glass.DeepBlueTide.changes.intValue) { profile }
            Crossfade(targetState = lit, animationSpec = tween(if (com.lumera.app.os.OsAccess.still) 200 else 520), label = "WelcomeHomeLight") { p ->
                LookLight({ rise.value * (1f - clear) * (1f - into.value) }) { HomePictureOf(p) }
            }
        }
        if (clear > 0f && tried != null) {
            Crossfade(targetState = tried, animationSpec = tween(if (com.lumera.app.os.OsAccess.still) 200 else 520), label = "WelcomeLookLight") { t ->
                LookLight(t) { clear * rise.value }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val a = rise.value * (1f - into.value)
                    // Settings' night turned round: deepest under the words (here on the left), open
                    // at both sides so Home shines through as blurred light, never black
                    val more = if (com.lumera.app.os.OsAccess.contrast) 0.2f else 0f
                    drawRect(
                        Brush.horizontalGradient(
                            // (deep under the look step's words too, clear at the right alone: critic t10
                            // measured 1.9:1 for them on the golden light)
                            0f to Sea.copy(alpha = a * (0.5f + 0.14f * clear + more)),
                            0.06f to Sea.copy(alpha = a * (0.62f + 0.12f * clear + more)),
                            0.46f to Sea.copy(alpha = a * (0.62f + 0.06f * clear + more)),
                            0.74f to Sea.copy(alpha = a * (0.44f - 0.24f * clear + more)),
                            1f to Night.copy(alpha = a * (0.3f - 0.26f * clear + more))
                        )
                    )
                    // On the look step, night again under the foot, where its cards lie
                    if (clear > 0f) {
                        drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.5f to Color.Transparent, 1f to Night.copy(alpha = 0.86f * clear * a)))
                    }
                }
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = rise.value * under
                        translationY = (1f - rise.value) * 22.dp.toPx()
                        clip = false
                    }
                    .padding(start = Side, end = Side, top = 52.dp, bottom = 24.dp)
            ) {
                StepPills(steps, if (more) -1 else at)
                Spacer(Modifier.height(28.dp))
                AnimatedContent(
                    targetState = step,
                    transitionSpec = {
                        val d = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        // (Reduce motion: the steps only cross-fade)
                        if (com.lumera.app.os.OsAccess.still) fadeIn(tween(320, delayMillis = 90)) togetherWith fadeOut(tween(170))
                        else ((fadeIn(tween(360, delayMillis = 90)) + slideInHorizontally(tween(440, easing = FastOutSlowInEasing)) { d * it / 14 }) togetherWith
                            (fadeOut(tween(170)) + slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { -d * it / 22 }))
                            // (the last step's TV grows past it, into Home)
                            .using(androidx.compose.animation.SizeTransform(clip = false))
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    label = "WelcomeStep"
                ) { s ->
                    val next = { go(steps.indexOf(s) + 1) }
                    when (s) {
                        WelcomeStep.Hello -> if (run == OsWelcome.Run.Person) PersonHello(profile, onBegin = next, onSkip = { OsWelcome.skipped(context); finish() }) else HelloStep(onBegin = next, onSkip = { finish() })
                        WelcomeStep.Network -> NetworkStep(onNext = next)
                        WelcomeStep.Controllers -> ControllersStep(onNext = next)
                        WelcomeStep.Phone -> PhoneStep(onNext = next)
                        WelcomeStep.You -> YouStep(profiles, profile, hands, onNext = next)
                        WelcomeStep.Look -> LookStep(profiles, profile, onNext = { name -> named = name; next() })
                        WelcomeStep.Motion -> MotionStep(profiles, profile, hands, onNext = next)
                        WelcomeStep.Rest -> RestStep(profile, onNext = next)
                        WelcomeStep.Widgets -> WidgetsStep(profile, hands, onNext = next)
                        WelcomeStep.Cat -> CatStep(onNext = next)
                        WelcomeStep.Voice -> VoiceStep(profile, hands, onNext = next)
                        WelcomeStep.Practice -> PracticeStep(profile, hands, onNext = next)
                        WelcomeStep.Tour -> TourStep(profile, hands, onNext = next)
                        WelcomeStep.Ready -> GuideReady(
                            profile, Modifier.graphicsLayer {
                                // (the TV stands at the right, its screen's middle a little above the room's)
                                val k = into.value
                                val s = 1f + (960f / (300f * 1.08f) - 1f) * k
                                scaleX = s; scaleY = s
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, (30f + 84.4f) / ROOM_HEIGHT.value)
                                translationX = -(960f / 2f - Side.value - 162f * 1.08f) * k * density
                                translationY = 60f * k * density
                                alpha = 1f - ((k - 0.72f) / 0.28f).coerceIn(0f, 1f)
                            },
                            named = named, onMore = { more = true }, onDone = { going = true }
                        )
                        WelcomeStep.More -> MoreStep(profile)
                    }
                }
                Row(Modifier.graphicsLayer { alpha = 1f - into.value }, horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    val own = hands.ok
                    if (own != null) SheetHint("OK", own)
                    else when (step) {
                        WelcomeStep.Practice -> SheetHint("\u25B6", "Skip this one")
                        WelcomeStep.More -> { SheetHint("\u25B2 \u25BC", "Look around"); SheetHint("OK", "Play it again") }
                        else -> SheetHint("OK", when (step) {
                            WelcomeStep.Look -> if (WelcomeLookShown.key != null && WelcomeLookShown.theme == null) "Send a photo" else "Use this look"
                            WelcomeStep.Motion, WelcomeStep.Rest -> "Use this"; WelcomeStep.Widgets -> "Add or take away"
                            WelcomeStep.You -> "Type"; else -> "Choose"
                        })
                    }
                    if (step == WelcomeStep.You) { if (own == null) SheetHint("Hold OK", "Capital") }
                    if (step == WelcomeStep.More) SheetHint("Back", if (more) "Back to the last step" else "Home")
                    else if (at > 0) SheetHint("Back", "Previous step")
                    else if (OsWelcome.made != null) SheetHint("Back", "Cancel this profile")
                    else if (run == OsWelcome.Run.Person) SheetHint("Back", "Home")
                }
            }
            // The step's own sign at the right, the side the words leave free (round 42: the
            // welcome used the left half of the screen and no more). On the look step it is the
            // look in focus, on the room's TV.
            if (clear > 0f) WelcomeLookRoom(profile, Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = Side).graphicsLayer { alpha = clear * rise.value * under })
            WelcomeRoom(
                step, profile,
                Modifier.align(Alignment.CenterEnd).padding(end = Side - 22.dp, bottom = 14.dp).wideLayer(80.dp) { alpha = rise.value * under }
            )
        }
        }
    }
}

/**
 * The living room at the right, lit a little more for every step gone through (round 62: two steps
 * stood two thirds empty beside a lone sign): night and the cat asleep as the box says hello, the
 * network coming in on the TV, the cat awake as a controller is picked up, and the whole room lit
 * with Home on the TV at the end. Where a step has something to show (the phone's code, the name
 * typed, a look, the cat) one stands up at its TV and it is on that ([AtTheTv]): round 63 found the
 * room there small as a toy, squeezed in under the code and the keys.
 */
@Composable
private fun WelcomeRoom(step: WelcomeStep, profile: HomeProfile, modifier: Modifier = Modifier) {
    val link = rememberLink()
    val pads = rememberPads()
    val scene = when (step) {
        WelcomeStep.Hello -> if (OsWelcome.run == OsWelcome.Run.Person) null else RoomScene(RoomAct.Greet, on = false, dim = 0.82f, nap = true)
        WelcomeStep.Network -> RoomScene(RoomAct.Net, value = if (link.link == BoxLink.None) "none" else null, dim = 0.52f, nap = true)
        WelcomeStep.Controllers -> RoomScene(RoomAct.Pads, value = pads.size.toString(), dim = 0.24f, nap = false)
        // (up at the TV itself: each of these has something on it)
        else -> null
    }
    // (the last one stays while it fades, and the room is not drawn at all once it has gone)
    val last = remember { arrayOf<RoomScene?>(null) }
    if (scene != null) last[0] = scene
    val there by animateFloatAsState(if (scene != null) 1f else 0f, tween(if (scene != null) 420 else 200), label = "WelcomeRoom")
    // (and it comes up out of the dark itself, a step at a time: the lamps alone were hard to tell apart)
    val up by animateFloatAsState(
        when (step) { WelcomeStep.Hello -> 0.5f; WelcomeStep.Network -> 0.7f; WelcomeStep.Controllers -> 0.88f; else -> 1f },
        tween(if (com.lumera.app.os.OsAccess.still) 160 else 900, easing = FastOutSlowInEasing), label = "WelcomeRoomUp"
    )
    val shown = last[0]
    if (shown != null && (scene != null || there > 0f)) Box(modifier) {
        Box(
            Modifier.wideLayer(80.dp) { alpha = there * up }
        ) { OsRoom(shown, profile, scale = 1.24f) }
    }
}

/** A layer [by] wider than what it holds, all round: a faded layer is cut at its edges, and the room's shadow ran past them (a straight line across it, critic t13). */
private fun Modifier.wideLayer(by: androidx.compose.ui.unit.Dp, block: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit): Modifier = layout { it, limits ->
    val p = by.roundToPx()
    val held = it.measure(androidx.compose.ui.unit.Constraints(maxWidth = if (limits.hasBoundedWidth) limits.maxWidth + 2 * p else androidx.compose.ui.unit.Constraints.Infinity, maxHeight = if (limits.hasBoundedHeight) limits.maxHeight + 2 * p else androidx.compose.ui.unit.Constraints.Infinity))
    layout(held.width - 2 * p, held.height - 2 * p) { held.place(-p, -p) }
}.graphicsLayer(block).padding(by)

/** Up at the room's TV in the welcome, [k] times the size it has in Settings. */
@Composable
internal fun AtTheTv(k: Float, glow: Color, key: Any?, modifier: Modifier = Modifier, dark: Float = 0f, aside: Boolean = false, content: @Composable () -> Unit) {
    Box(modifier.size(324.dp * k, ROOM_HEIGHT * k).graphicsLayer { transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f); scaleX = k; scaleY = k }) {
        Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)) { RoomFront(glow, key, dark, aside, content) }
    }
}

/** The look in focus on the welcome's look step, up at the room's TV: all it dresses, one after the other, its light on the room. */
@Composable
private fun WelcomeLookRoom(profile: HomeProfile, modifier: Modifier = Modifier) {
    val key = WelcomeLookShown.key
    val theme = WelcomeLookShown.theme
    if (key == null) return
    // (the card that asks for a photo has no look of its own yet: its prints stand on the TV, never an empty room)
    AtTheTv(0.86f, rememberPictureGlow(theme?.key ?: "deepblue"), key, modifier) {
        Crossfade(key, animationSpec = tween(if (com.lumera.app.os.OsAccess.still) 120 else 260), label = "WelcomeLookTv") { LookOnTv(it, profile) }
    }
}

/** How wide a step's words and cards run beside the room. */
internal val WelcomeWide = 430.dp

/** The look in focus on the welcome's look step, for its light behind the step. */
internal object WelcomeLookShown {
    var theme by mutableStateOf<OsTheme?>(null)
    /** Its key among the looks, for the room's TV. */
    var key by mutableStateOf<String?>(null)
}

/**
 * A look's own picture as soft light over the whole screen: drawn at an eighth of the screen's
 * size, blurred there and drawn back up (one small blur, not the whole 4K screen's), under the
 * welcome's night. [alpha] fades it with the look step.
 */
@Composable
internal fun LookLight(theme: OsTheme, alpha: () -> Float) = LookLight(alpha) { ThemePicture(theme) }

/** The same light of any [picture]: a photo of one's own behind Home, too. */
@Composable
internal fun LookLight(alpha: () -> Float, picture: @Composable () -> Unit) {
    val small = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val soft = androidx.compose.ui.graphics.rememberGraphicsLayer()
    Box(
        Modifier
            .fillMaxSize()
            .drawWithContent {
                val a = alpha().coerceIn(0f, 1f)
                if (a <= 0f) return@drawWithContent
                val w = size.width
                val h = size.height
                val sw = (w / 8f).toInt().coerceAtLeast(1)
                val sh = (h / 8f).toInt().coerceAtLeast(1)
                small.record(androidx.compose.ui.unit.IntSize(sw, sh)) {
                    scale(sw / w, sh / h, pivot = androidx.compose.ui.geometry.Offset.Zero) { this@drawWithContent.drawContent() }
                }
                if (android.os.Build.VERSION.SDK_INT >= 31 && soft.renderEffect == null) {
                    soft.renderEffect = androidx.compose.ui.graphics.BlurEffect(5f, 5f, androidx.compose.ui.graphics.TileMode.Clamp)
                }
                soft.record(androidx.compose.ui.unit.IntSize(sw, sh)) { drawLayer(small) }
                // (a little under full strength, so the night drawn over it keeps the words clear)
                soft.alpha = a * 0.92f
                scale(w / sw, h / sh, pivot = androidx.compose.ui.geometry.Offset.Zero) { drawLayer(soft) }
            }
    ) { picture() }
}

/** Where the welcome is: a pill for each step, the one shown drawn out in cyan, and its name. */
@Composable
private fun StepPills(steps: List<WelcomeStep>, at: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // (a page by itself has no way to be along)
        if (at >= 0 && steps.size > 1) steps.forEachIndexed { i, _ ->
            val w by animateDpAsState(if (i == at) 24.dp else 6.dp, tween(420, easing = FastOutSlowInEasing), label = "WelcomePill")
            val c = when {
                i == at -> Cyan
                i < at -> Color.White.copy(alpha = 0.62f)
                else -> Color.White.copy(alpha = 0.22f)
            }
            Box(Modifier.padding(end = 6.dp).size(w, 4.dp).clip(RoundedCornerShape(50)).background(c))
        }
        if (at >= 0 && steps.size > 1) Spacer(Modifier.width(10.dp))
        // The step's name goes and comes with the step itself, on the same beat (round 39: the
        // new name stood there before the old step had left)
        AnimatedContent(
            targetState = if (at < 0) WelcomeStep.More else steps[at.coerceIn(0, steps.lastIndex)],
            transitionSpec = { fadeIn(tween(360, delayMillis = 90)) togetherWith fadeOut(tween(170)) },
            label = "WelcomeCaption"
        ) { s ->
            BasicText(
                s.caption.uppercase(),
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 1.8.sp, color = Faint)
            )
        }
    }
}

/** The step's first button takes the focus once the window has it, and says so for the CI. */
@Composable
internal fun WelcomeFocus(requester: FocusRequester, name: String, has: () -> Boolean) = TakeFocus(requester, name, has)

@Composable
private fun TakeFocus(requester: FocusRequester, name: String, has: () -> Boolean) {
    FocusOnceShown(requester, has)
    val now = has()
    LaunchedEffect(now) { if (now) Log.i("OsWelcome", "in focus $name") }
}

@Composable
private fun HelloStep(onBegin: () -> Unit, onSkip: () -> Unit) {
    val begin = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    TakeFocus(begin, "hello") { has }
    // (the wake's own words when it has just said them: one greeting, round 30; said in the line
    // under the name, round 54: it stood as a second eyebrow under the step's own)
    val greeting = remember { com.lumera.app.os.OsGreeting.again().trim().let { g -> if (g.endsWith("!") || g.endsWith(".")) g else "$g." } }
    // (every step's buttons on one line at the foot, round t1: they stood at five heights)
    Column(Modifier.fillMaxSize()) {
        // (the words sit low, near their buttons, the sign's height beside them: round 54 found a
        // dead band between the two)
        Spacer(Modifier.weight(1.5f))
        Column {
            BasicText(
                "Neon Tokyo",
                style = TextStyle(
                    fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 68.sp, color = Color.White,
                    shadow = Shadow(Cyan.copy(alpha = 0.5f), blurRadius = 36f)
                )
            )
            Spacer(Modifier.height(12.dp))
            BasicText(
                // (wider, and never one word alone on the last line: round 44 read "with." so)
                (if (com.lumera.app.os.NeonOs.lite) "A new look for this TV. A minute to make it yours: the network, your phone, your name and a look to begin with." else "$greeting A few minutes to make it yours: the network and your phone first, then how your Home looks, moves and rests. You see every choice on the TV before you make it.").noWidow(),
                style = SubStyle,
                modifier = Modifier.widthIn(max = WelcomeWide)
            )
        }
        Spacer(Modifier.weight(0.6f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WelcomeButton("Begin", Modifier.focusRequester(begin), primary = true, first = true, onFocus = { has = it }, onClick = onBegin)
            WelcomeButton("Skip for now", onClick = onSkip)
        }
        Spacer(Modifier.height(WelcomeFoot))
    }
}

/** Where every step's buttons stand: this far above the keys at the foot. */
internal val WelcomeFoot = 22.dp

@Composable
private fun NetworkStep(onNext: () -> Unit) {
    val context = LocalContext.current
    val next = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    TakeFocus(next, "network") { has }
    val link = rememberLink()
    // The town chosen, else the one the weather last came from, else the time zone's own city
    // ("Etc/UTC" names no place: round 25 read "follow UTC")
    val place = remember {
        HomeWeather.place(context)?.name
            ?: HomeWeather.last(context)?.place?.takeIf { it.isNotBlank() }
            ?: HomeWeather.zoneCity()?.takeUnless { java.util.TimeZone.getDefault().id.startsWith("Etc/") }
    }
    Column(Modifier.fillMaxSize()) {
        BasicText("Get connected", style = TitleStyle)
        Spacer(Modifier.height(8.dp))
        BasicText("Films, YouTube and the weather all come in over the network.", style = SubStyle, modifier = Modifier.widthIn(max = WelcomeWide))
        Spacer(Modifier.height(26.dp))
        val (glyph, headline) = when (link.link) {
            BoxLink.Cable -> Glyph.Ethernet to "Connected by cable"
            BoxLink.Wifi -> Glyph.Wifi to "Connected to Wi-Fi"
            BoxLink.Other -> Glyph.Globe to "Connected"
            BoxLink.None -> Glyph.Offline to "Not connected yet"
        }
        val detail = when {
            link.link == BoxLink.None -> "Choose a Wi-Fi network, or plug in a network cable"
            link.online -> "Online and ready to stream"
            else -> "Connected, but the internet isn\u2019t answering yet"
        }
        val tone = if (link.online) Good else Warm
        val card = RoundedCornerShape(16.dp)
        Row(
            Modifier
                .width(WelcomeWide)
                .clip(card)
                .background(Color(0x4D0E2A55))
                .border(1.dp, Color.White.copy(alpha = 0.08f), card)
                .height(62.dp)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // (one card for a status across the welcome: this and the controllers' lines alike, round t1)
            Box(Modifier.size(38.dp).background(tone.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                NeonGlyph(glyph, tone, Modifier.size(22.dp), plain = true)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                BasicText(headline, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = Color.White))
                Spacer(Modifier.height(3.dp))
                BasicText(detail, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Soft))
            }
        }
        place?.let {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                NeonGlyph(Glyph.Sun, Faint, Modifier.size(16.dp), plain = true)
                Spacer(Modifier.width(8.dp))
                BasicText(
                    if (com.lumera.app.os.NeonOs.lite) "The weather and the sun\u2019s times follow $it. Change town in Settings \u203a General." else "The weather and Deep Blue\u2019s sunlight follow $it. Change town in Settings \u203a General.",
                    style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Faint),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = WelcomeWide - 24.dp)
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WelcomeButton(if (link.link == BoxLink.None) "Skip for now" else "Continue", Modifier.focusRequester(next), primary = true, first = true, onFocus = { has = it }, onClick = onNext)
            WelcomeButton("Network settings") {
                val wifi = Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(wifi) }.onFailure {
                    runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
        }
        Spacer(Modifier.height(WelcomeFoot))
    }
}

@Composable
private fun ControllersStep(onNext: () -> Unit) {
    val next = remember { FocusRequester() }
    val pair = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    var pairHas by remember { mutableStateOf(false) }
    TakeFocus(next, "controllers") { has || pairHas }
    var pairing by remember { mutableStateOf(false) }
    var paired by remember { mutableStateOf(false) }
    if (pairing) PadPair(over = true, onClose = { pairing = false; paired = true })
    // Back from the pairing sheet: the focus where it was, once this window has it again
    val window = LocalWindowInfo.current
    LaunchedEffect(pairing, paired) {
        if (pairing || !paired) return@LaunchedEffect
        snapshotFlow { window.isWindowFocused }.first { it }
        repeat(25) {
            if (pairHas || has) return@LaunchedEffect
            runCatching { pair.requestFocus() }
            delay(80)
        }
    }
    val pads = rememberPads()
    Column(Modifier.fillMaxSize()) {
        BasicText("Controllers and remote", style = TitleStyle)
        Spacer(Modifier.height(8.dp))
        BasicText(
            "The remote works everywhere, and so does a controller: A\u00A0or\u00A0Cross chooses, B\u00A0or\u00A0Circle goes back. In a game, the PS\u00A0or\u00A0Guide button opens the game bar.",
            style = SubStyle,
            modifier = Modifier.widthIn(max = WelcomeWide)
        )
        Spacer(Modifier.height(24.dp))
        Column(Modifier.width(WelcomeWide), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (pads.isEmpty()) {
                PadLine(Glyph.Gamepad, Color.White.copy(alpha = 0.4f), "No controller connected yet", "DualSense, 8BitDo, Xbox or Switch Pro, in a few seconds", null)
            } else {
                pads.take(4).forEach { p ->
                    PadLine(OsGames.glyphOf(p.kind), brandOf(p.kind), OsGames.shortName(p), "Connected", p)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WelcomeButton("Continue", Modifier.focusRequester(next), primary = true, first = true, onFocus = { has = it }, onClick = onNext)
            WelcomeButton("Pair a controller", Modifier.focusRequester(pair), onFocus = { pairHas = it }) { pairing = true }
        }
        Spacer(Modifier.height(WelcomeFoot))
    }
}

/** A controller connected (or the line saying none is yet): its mark, name and battery. */
@Composable
private fun PadLine(glyph: Glyph, brand: Color, name: String, what: String, pad: OsGames.Pad?, tall: androidx.compose.ui.unit.Dp = 62.dp, plain: Boolean = false) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(tall)
            // ([plain]: a line of a list, no card, for what is told and not chosen: round t4 read the
            // phone step's three cards as buttons that never took the focus)
            .then(
                if (plain) Modifier
                else Modifier.clip(shape).background(Color(0x4D0E2A55)).border(1.dp, Color.White.copy(alpha = 0.08f), shape).padding(horizontal = 18.dp)
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(38.dp).background(brand.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
            NeonGlyph(glyph, brand, Modifier.size(22.dp), plain = true)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            BasicText(name, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            BasicText(what, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val level = pad?.battery
        if (level != null) {
            BatteryMark(level, pad?.charging == true)
            Spacer(Modifier.width(8.dp))
            // (said as the Games tab and the game bar say it)
            BasicText("$level%" + if (pad?.charging == true) " \u00b7 charging" else "", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Soft))
        }
    }
}

@Composable
private fun LookStep(profiles: HomeProfiles, profile: HomeProfile, onNext: (name: String) -> Unit) {
    // Home behind blurred live while the looks are tried, so each one shows as it is put on
    KeepsHomeLive()
    val first = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    TakeFocus(first, "look") { has }
    var name by remember { mutableStateOf("") }
    var blurb by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        BasicText("Pick a look", style = TitleStyle)
        Spacer(Modifier.height(8.dp))
        BasicText(
            "It changes the picture, the colours, the icons and the sounds.",
            style = SubStyle,
            modifier = Modifier.widthIn(max = WelcomeWide)
        )
        Spacer(Modifier.weight(1f))
        // The look in focus, in a block of one height so the cards under it never move
        Column(Modifier.height(78.dp)) {
            BasicText(name, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 24.sp, color = Color.White), maxLines = 1)
            Spacer(Modifier.height(4.dp))
            BasicText(
                blurb,
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.72f)),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 500.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.onFocusChanged { has = it.hasFocus }) {
            WelcomeLooks(
                profiles, profile, first,
                onFocused = { n, b -> name = n; blurb = b },
                onChosen = { onNext(it) },
                onTried = { theme, key -> WelcomeLookShown.theme = theme; WelcomeLookShown.key = key }
            )
        }
        Spacer(Modifier.height(20.dp))
        BasicText(
            "Find many more in Settings \u203a Look & feel.",
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Faint)
        )
        // (the looks a little higher, clear of the keys at the foot: round 31 found an empty band
        // under the words above them and the line here crowding the keys)
        Spacer(Modifier.height(30.dp))
    }
}

/**
 * Who the box is for: the name the first profile goes by (Who's watching? and the wake's greeting
 * say it), typed with the remote on the keys at the right, its face beside it taking the first
 * letter (round t1: the welcome made no profile of its own). Others are added in Settings ›
 * Profiles; Skip leaves the profile as it is.
 */
/**
 * The phone as the remote (as Apple TV's setup leans on the iPhone): the connect sheet's code to
 * scan, what the phone then is, and what finds the box with no code at all. OK moves on: it never
 * holds the welcome up.
 */
@Composable
private fun PhoneStep(onNext: () -> Unit) {
    val context = LocalContext.current
    val next = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    TakeFocus(next, "phone") { has }
    var url by remember { mutableStateOf<String?>(null) }
    var offline by remember { mutableStateOf(false) }
    val phones by com.lumera.app.remote_input.phone.PhoneRemote.phones.collectAsState()
    val startPhones = remember { com.lumera.app.remote_input.phone.PhoneRemote.phones.value }
    val joined = phones > startPhones
    LaunchedEffect(Unit) {
        val remote = com.lumera.app.remote_input.phone.PhoneRemote
        if (!remote.isOn(context)) remote.setOn(context, true)
        remote.ensureRunning()
        // (the page's server may still be finding its port)
        // (and the box its network: it is looked for as long as the page is up, more slowly once it
        // has said there is none; it gave up after six seconds, the speed critic, round 19)
        var tries = 0
        while (true) {
            val address = withContext(Dispatchers.IO) { remote.pairUrl(context) }
            if (address != null && remote.port > 0) { url = address; offline = false; return@LaunchedEffect }
            if (++tries >= 24) offline = true
            delay(if (offline) 2_000L else 250L)
        }
    }
    val qr = remember(url) { url?.let { com.lumera.app.ui.profiles.qrCode(it, 420) } }
    LaunchedEffect(qr != null, joined) { if (qr != null) Log.i("OsWelcome", "phone code drawn" + if (joined) ", a phone joined" else "") }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText("Your phone as the remote", style = TitleStyle)
            Spacer(Modifier.height(8.dp))
            BasicText(
                // (two lines, round t3: the last two words stood alone on a third, and the list
                // under it pushed Continue down onto its last card)
                (if (com.lumera.app.os.NeonOs.lite) "Scan with your phone\u2019s camera to make it a remote, a keyboard and a microphone." else "Scan with your phone\u2019s camera to make it a remote, a keyboard and a microphone. iPhones and YouTube find the box by themselves.").noWidow(),
                style = SubStyle,
                modifier = Modifier.widthIn(max = WelcomeWide)
            )
            // (a list closer together than the cards it was: round 55 found Continue pushed 15 px
            // below the other steps' and touching the last line, the column taller than its room)
            Spacer(Modifier.height(16.dp))
            Column(Modifier.width(WelcomeWide), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                PadLine(
                    Glyph.Phone, if (joined) Good else Cyan,
                    if (joined) "Your phone is the remote now" else "Remote, keyboard and voice",
                    if (joined) osTv("Its keyboard opens by itself when the box asks for words") else "Nothing to install: the camera opens it in the browser", null, tall = 48.dp, plain = true
                )
                PadLine(Glyph.AirPlay, Color.White.copy(alpha = 0.8f), "Share a screen", "Screen Mirroring on an iPhone, Smart View on Android", null, tall = 48.dp, plain = true)
                PadLine(Glyph.YouTube, Color(0xFFFF4E45), "YouTube from the phone", osTv("Cast in the YouTube app, then choose this box"), null, tall = 48.dp, plain = true)
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WelcomeButton("Continue", Modifier.focusRequester(next), primary = true, first = true, onFocus = { has = it }, onClick = onNext)
            }
            Spacer(Modifier.height(WelcomeFoot))
        }
        // The code on the room's own TV, one standing right before it: as large as it can be on a real one
        AtTheTv(1.08f, if (joined) Good else Color(0xFFBFD6FF), qr != null to joined, Modifier.padding(top = 0.dp)) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF14307F), Color(0xFF081240)))), contentAlignment = Alignment.Center) {
                if (qr != null) {
                    Box(Modifier.size(158.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(9.dp)) {
                        androidx.compose.foundation.Image(
                            bitmap = qr.asImageBitmap(), contentDescription = "Code to scan with your phone",
                            modifier = Modifier.fillMaxSize(),
                            filterQuality = androidx.compose.ui.graphics.FilterQuality.None
                        )
                    }
                } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    NeonGlyph(Glyph.Phone, Color.White.copy(alpha = 0.92f), Modifier.size(46.dp), plain = true, lines = true)
                    Spacer(Modifier.height(10.dp))
                    BasicText(
                        osTv(if (offline) "Once the box is on a network, its code shows here" else "Finding the box\u2019s address\u2026"),
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Color.White.copy(alpha = 0.82f), textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                        modifier = Modifier.width(210.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun YouStep(profiles: HomeProfiles, profile: HomeProfile, hands: GuideHands, onNext: () -> Unit) {
    val context = LocalContext.current
    var photo by remember { mutableStateOf(false) }
    if (photo) com.lumera.app.ui.profiles.ProfilePhotoDialog(
        profileName = profile.name,
        onDismissRequest = { photo = false },
        onPhotoChosen = { ref ->
            photo = false
            keepProfilePhoto(context, profiles, ref)?.let { kept -> profiles.edit(profile.id) { it.copy(photo = kept) } }
            Log.i("OsWelcome", "a photo of their own")
        }
    )
    var does by remember { mutableStateOf<String?>(null) }
    hands.Says(does)
    val first = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    TakeFocus(first, "you") { has }
    val onward = remember { FocusRequester() }
    // (a name of its own already given is kept to change; the box's own word for a profile isn't)
    var name by remember { mutableStateOf(profile.name.takeUnless { it.startsWith("Profile") || it.equals("Home", true) || it.equals("Me", true) }.orEmpty()) }
    fun save() {
        val clean = name.trim().replace(Regex(" +"), " ")
        if (clean.isNotEmpty()) profiles.edit(profile.id) { it.copy(name = clean.take(20)) }
        Log.i("OsWelcome", "named ${clean.ifEmpty { "(skipped)" }}")
        onNext()
    }
    Row(
        Modifier.fillMaxSize().typesNames(Digits, onKey = { name = typed(name, it, 20) }, onSpace = { name = spaced(name, 20) }, onDelete = { name = name.dropLast(1) }, onDone = { save() })
    ) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText("What should we call you?", style = TitleStyle)
            Spacer(Modifier.height(8.dp))
            BasicText(
                "The TV says hello to you by name.",
                style = SubStyle,
                modifier = Modifier.widthIn(max = WelcomeWide)
            )
            Spacer(Modifier.weight(1f))
            // (the greeting itself, lit as it is typed: what the box will say. A small room here was half
            // a screen of show beside the keys, round 64)
            NeonGreeting(name, faceLight(profile)) { ProfileFace(if (name.isBlank()) profile else profile.copy(name = name), Modifier.size(38.dp), letterSize = 17.sp) }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // (one way on: Skip while there is no name, Continue once there is; whole-OS critic round 70 found Done, Continue and Skip side by side)
                val nameless = name.isBlank() && profile.photo == null
                WelcomeButton(if (nameless) "Skip" else "Continue", Modifier.focusRequester(onward), primary = !nameless, onFocus = { does = if (it) "Continue" else null }, onClick = { save() })
                // (sent from the phone, by the code every photo comes in by)
                WelcomeButton(if (profile.photo == null) "Add a photo" else "Another photo", onFocus = { does = if (it) "From your phone" else null }) { photo = true }
            }
            Spacer(Modifier.height(WelcomeFoot))
        }
        Keys(
            // (the digits too, as on every other sheet: one keyboard all through the box)
            keys = Letters + Digits.toList(),
            first = first,
            onLanded = { has = true },
            onKey = { name = typed(name, it, 20) },
            onSpace = { name = spaced(name, 20) },
            onDelete = { name = name.dropLast(1) },
            capital = name.isEmpty() || name.last() == ' ' || name.last() == '-',
            // (Done hands over to Continue rather than finishing the step itself: round t3 found
            // two ways to finish it, Continue a long way from the keys)
            onDone = { runCatching { onward.requestFocus() }.onFailure { save() } },
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

/**
 * What the box says as it wakes, as the name in it is typed: the hour's greeting in small letters and
 * the name under it as a neon tube in [light], every new letter stuttering alight; before there is
 * one, the tube hangs there unlit.
 */
@Composable
private fun NeonGreeting(name: String, light: Color, face: @Composable () -> Unit = {}) {
    val tube = tiltNeon()
    val hello = remember { com.lumera.app.os.OsGreeting.now().uppercase() }
    val px = androidx.compose.ui.platform.LocalDensity.current.density
    val shown = name.trim()
    val spark = remember { Animatable(1f) }
    var before by remember { mutableStateOf(shown.length) }
    LaunchedEffect(shown) {
        val more = shown.length > before
        before = shown.length
        if (!more || com.lumera.app.os.OsAccess.still) { spark.snapTo(1f); return@LaunchedEffect }
        spark.snapTo(0.2f)
        spark.animateTo(1f, androidx.compose.animation.core.keyframes { durationMillis = 380; 0.2f at 0; 0.95f at 60; 0.35f at 120; 1f at 200; 0.7f at 250; 1f at 330 })
    }
    val words = shown.ifEmpty { "Your name" }
    // (a long name smaller, so it stays on its line)
    val tall = (62f * (7.5f / words.length.coerceAtLeast(1))).coerceIn(26f, 62f).sp
    val lit by animateFloatAsState(if (shown.isEmpty()) 0f else 1f, tween(260), label = "tube")
    Column(
        Modifier.width(WelcomeWide).drawBehind {
            // its light on the wall behind it, and the fine line it stands over
            val c = androidx.compose.ui.geometry.Offset(size.width * 0.34f, size.height * 0.6f)
            drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.34f * lit), Color.Transparent), c, size.width * 0.62f), size.width * 0.62f, c)
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            face()
            BasicText(
                if (shown.isEmpty()) hello else "$hello,",
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, letterSpacing = 3.sp, color = Color.White.copy(alpha = 0.82f))
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.height(84.dp), contentAlignment = Alignment.CenterStart) {
            val base = TextStyle(fontFamily = tube, fontSize = tall, letterSpacing = 1.sp)
            fun last(c: Color) = androidx.compose.ui.text.buildAnnotatedString {
                append(words)
                if (shown.isNotEmpty()) addStyle(androidx.compose.ui.text.SpanStyle(color = c.copy(alpha = c.alpha * spark.value)), words.length - 1, words.length)
            }
            // (unlit glass: the tube itself, a breath of the room on it)
            if (lit < 1f) BasicText(words, style = base.copy(color = Color(0xFFB9C9EE).copy(alpha = 0.6f * (1f - lit))), maxLines = 1)
            if (lit > 0f) {
                val halo = androidx.compose.ui.graphics.lerp(light, Color.White, 0.12f)
                BasicText(last(halo.copy(alpha = 0.4f * lit)), style = base.copy(color = halo.copy(alpha = 0.4f * lit), shadow = androidx.compose.ui.graphics.Shadow(halo.copy(alpha = lit), blurRadius = 44f * px)), maxLines = 1)
                BasicText(last(halo.copy(alpha = 0.7f * lit)), style = base.copy(color = halo.copy(alpha = 0.7f * lit), shadow = androidx.compose.ui.graphics.Shadow(halo.copy(alpha = lit), blurRadius = 14f * px)), maxLines = 1)
                val core = androidx.compose.ui.graphics.lerp(light, Color.White, 0.86f).copy(alpha = lit)
                BasicText(last(core), style = base.copy(color = core), maxLines = 1)
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(2.dp).drawBehind {
            drawRect(Brush.horizontalGradient(listOf(androidx.compose.ui.graphics.lerp(light, Color.White, 0.5f), Color.Transparent)), alpha = 0.25f + 0.65f * lit)
        })
    }
}

/**
 * The one who was there before the box: the cat on its cushion gets its coat and its name (round
 * 63: "a cat that never becomes yours"). Continue goes on with it as it is.
 */
@Composable
private fun CatStep(onNext: () -> Unit) {
    val context = LocalContext.current
    remember { OsCat.load(context) }
    val first = remember { FocusRequester() }
    val call = remember { FocusRequester() }
    val onward = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    TakeFocus(first, "cat") { has }
    var naming by remember { mutableStateOf(false) }
    var named by remember { mutableStateOf(false) }
    if (naming) CatNameSheet { naming = false; named = true }
    // Back from the keys: on to Continue once it has a name, else where one was
    val window = LocalWindowInfo.current
    LaunchedEffect(naming, named) {
        if (naming || !named) return@LaunchedEffect
        snapshotFlow { window.isWindowFocused }.first { it }
        repeat(6) { runCatching { (if (OsCat.name.isEmpty()) call else onward).requestFocus() }; delay(80) }
        named = false
    }
    DisposableEffect(Unit) { onDispose { OsCat.trying = null } }
    val coat = CatCoat.now
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText(if (OsCat.name.isEmpty()) "And who is this?" else "This is ${OsCat.name}", style = TitleStyle, maxLines = 1)
            Spacer(Modifier.height(8.dp))
            BasicText(
                "The cat before the TV is yours as well: you meet it in Settings. Give it its coat, and a name.".noWidow(),
                style = SubStyle, modifier = Modifier.widthIn(max = WelcomeWide)
            )
            Spacer(Modifier.height(30.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CatCoat.entries.forEach { k ->
                    CoatCard(k, chosen = k == OsCat.coat, waiting = k == OsCat.coat && !has,
                        modifier = if (k == OsCat.coat) Modifier.focusRequester(first) else Modifier,
                        onFocus = { on -> if (on) { has = true; OsCat.trying = k } },
                        onPick = { OsCat.dress(context, k); runCatching { onward.requestFocus() } })
                }
            }
            Spacer(Modifier.height(14.dp))
            BasicText(coat.title, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 20.sp, color = Color.White))
            Spacer(Modifier.height(3.dp))
            BasicText(coat.blurb, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Soft), maxLines = 1)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WelcomeButton("Continue", Modifier.focusRequester(onward), primary = true, onFocus = { if (it) OsCat.trying = null }, onClick = onNext)
                WelcomeButton(if (OsCat.name.isEmpty()) "Give it a name" else "Another name", Modifier.focusRequester(call), onFocus = { if (it) OsCat.trying = null }) { naming = true }
            }
            Spacer(Modifier.height(WelcomeFoot))
        }
        AtTheTv(1.08f, CatLight, coat) {
            Crossfade(coat, animationSpec = tween(if (com.lumera.app.os.OsAccess.still) 100 else 180), label = "WelcomeCat") { CatOnTv(it, OsCat.name) }
        }
    }
}

/** One of the cat's coats: its face in it, ringed in white in focus, ticked where it is the cat's. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CoatCard(coat: CatCoat, chosen: Boolean, waiting: Boolean, modifier: Modifier, onFocus: (Boolean) -> Unit, onPick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused || waiting) 1f else 0f, tween(150), label = "CoatLit")
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onPick,
        modifier = modifier.size(74.dp).onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }.graphicsLayer { val k = 1f + 0.08f * lit; scaleX = k; scaleY = k },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.96f),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF0A1530), focusedContainerColor = Color(0xFF0A1530), pressedContainerColor = Color(0xFF0A1530))
    ) {
        Box(Modifier.fillMaxSize()) {
            // (its face alone, the middle of its portrait)
            Box(Modifier.fillMaxSize().wrapContentSize(Alignment.TopCenter, unbounded = true)) { CatOnTv(coat, "", Modifier.size(178.dp, 100.dp), alive = false) }
            Box(Modifier.fillMaxSize().border(androidx.compose.ui.unit.lerp(1.dp, 2.dp, lit), Color.White.copy(alpha = 0.16f + 0.79f * lit), shape))
            if (chosen) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(16.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                NeonGlyph(Glyph.Check, Color(0xFF0A1530), Modifier.size(11.dp), plain = true)
            }
        }
    }
}

/** The welcome's button: a capsule of liquid glass, the white plate in focus; the first is a touch brighter. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun WelcomeButton(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    first: Boolean = false,
    /** One of several side by side: less air round its word. */
    tight: Boolean = false,
    /** The one that is on now: a tick before its word. */
    chosen: Boolean = false,
    /** One of a grid, all of them as wide as this. */
    wide: androidx.compose.ui.unit.Dp? = null,
    onFocus: (Boolean) -> Unit = {},
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    // [first]: the button the focus is on its way to is the white pill from the step's first frame
    // (critic round 31: on a slow box Begin stood grey beside Skip until the window had the focus)
    var reached by remember { mutableStateOf(!first) }
    val lit by animateFloatAsState(if (focused || !reached) 1f else 0f, tween(150), label = "WelcomeButtonLit")
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = onClick,
        modifier = modifier.height(44.dp).onFocusChanged { focused = it.isFocused; if (it.isFocused) reached = true; onFocus(it.isFocused) },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f, pressedScale = 0.97f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        Box(
            Modifier.fillMaxHeight().then(if (wide != null) Modifier.width(wide) else Modifier).btPane(shape, { lit }, rest = if (primary) 0.14f else 0f).padding(horizontal = if (tight) 20.dp else 26.dp),
            contentAlignment = Alignment.Center
        ) {
            val ink = lerp(Color.White, Color(0xFF0A1222), lit)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (chosen) { NeonGlyph(Glyph.Check, ink, Modifier.size(14.dp), plain = true); Spacer(Modifier.width(7.dp)) }
                BasicText(label, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = ink), maxLines = 1)
            }
        }
    }
}
