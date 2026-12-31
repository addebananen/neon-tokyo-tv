package com.lumera.app.launcher


import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * How much Neon Home moves, as the Motion panel sets it for the whole TV: how far the picture
 * behind the tiles leans as the focus moves, how a tile pops when the focus lands on it, how
 * lively the apps' icons are, and whether the intro plays when the TV is switched on. Read as
 * state, so a change shows at once behind the panel.
 */
internal object HomeMotion {
    private const val PREFS = "neon_home"

    /** How far the picture leans, in dp across and down. */
    enum class Lean(val key: String, val title: String, val across: Float, val down: Float) {
        Off("off", "Off", 0f, 0f),
        Subtle("subtle", "Subtle", 4f, 1.5f),
        Normal("normal", "Normal", 8f, 3f),
        Strong("strong", "Strong", 14f, 5f)
    }

    /** How a tile grows when the focus lands on it, and whether it overshoots a little. */
    enum class Pop(val key: String, val title: String, val scale: Float, val damping: Float) {
        Still("still", "Still", 1.03f, 1f),
        Soft("soft", "Soft", 1.06f, 0.85f),
        Bouncy("bouncy", "Bouncy", 1.07f, 0.55f)
    }

    /** How much the apps' own icons do in focus: from nothing to all of it. */
    enum class Icons(val key: String, val title: String, val amount: Float) {
        Off("off", "Off", 0f),
        Calm("calm", "Calm", 0.5f),
        Full("full", "Full", 1f)
    }

    var lean by mutableStateOf(Lean.Subtle)
        private set
    var pop by mutableStateOf(Pop.Bouncy)
        private set
    var icons by mutableStateOf(Icons.Full)
        private set
    var wakeIntro by mutableStateOf(true)
        private set

    /** Neon Tokyo OS: how the TV wakes when [wakeIntro] is on: "neon" (the film start) or "tide". */
    var wakeStyle by mutableStateOf("neon")
        private set

    /** What Home does now: as chosen, unless Neon Tokyo OS's Reduce motion holds it still. */
    val leanNow: Lean get() = if (com.lumera.app.os.OsAccess.still) Lean.Off else lean
    val popNow: Pop get() = if (com.lumera.app.os.OsAccess.still) Pop.Still else pop
    val iconsNow: Icons get() = if (com.lumera.app.os.OsAccess.still) Icons.Off else icons

    private var loaded = false

    fun load(context: Context) {
        com.lumera.app.os.OsAccess.load(context)
        if (loaded) return
        loaded = true
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        lean = Lean.values().firstOrNull { it.key == prefs.getString("motion.lean", null) } ?: Lean.Subtle
        pop = Pop.values().firstOrNull { it.key == prefs.getString("motion.pop", null) } ?: Pop.Bouncy
        icons = Icons.values().firstOrNull { it.key == prefs.getString("motion.icons", null) } ?: Icons.Full
        wakeIntro = prefs.getBoolean("motion.wakeIntro", true)
        wakeStyle = prefs.getString("motion.wakeStyle", null) ?: "neon"
        wakeLate = prefs.getString("motion.wakeLate", null) ?: "same"
    }

    /**
     * How the box comes on late at night, from 10 in the evening to 6 in the morning: "same" (the
     * wake as by day), "tide" (the calmest one) or "off" (straight to Home). Settings › Look &
     * feel › Late at night.
     */
    var wakeLate by mutableStateOf("same")
        private set

    internal val lateWakes = listOf(
        // (round t6: "As by day" read short, and on its own page nothing stands "above" it)
        SetChoice("same", "As your look wakes", "The wake your look or your own choice brings, at any hour"),
        // (named as its card in the theme picker's Wake tab, in its title case: round t5 read "The
        // rising tide" here and "Rising tide" there as two things, round t7 "Rising tide" against "Rising Tide")
        SetChoice("tide", "Rising Tide", "The calmest wake: the sea rising slowly out of the night, no sign to light"),
        SetChoice("off", "Straight to Home", "No wake at all from 10 at night to 6 in the morning")
    )

    fun setWakeLate(context: Context, key: String) {
        load(context)
        wakeLate = key
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("motion.wakeLate", key).apply()
        android.util.Log.i("HomeMotion", "late wake $key")
    }

    /** From 10 at night to 6 in the morning. */
    fun lateNow(): Boolean {
        val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        return h >= 22 || h < 6
    }

    /** A wake plays as the box comes on now (late at night it may go straight to Home). */
    fun wakesNow(): Boolean = wakeIntro && !(wakeLate == "off" && lateNow())

    /** The theme picker's Wake tab: "neon", "tide" or "off" (straight to Home). */
    fun setWake(context: Context, style: String) {
        load(context)
        if (style != "off") {
            wakeStyle = style
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("motion.wakeStyle", style).apply()
        }
        set(context, wakeIntro = style != "off")
    }

    /** The Wake tab's card in use. */
    val wake: String get() = if (wakeIntro) wakeStyle else "off"

    fun set(context: Context, lean: Lean = this.lean, pop: Pop = this.pop, icons: Icons = this.icons, wakeIntro: Boolean = this.wakeIntro) {
        this.lean = lean
        this.pop = pop
        this.icons = icons
        this.wakeIntro = wakeIntro
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("motion.lean", lean.key)
            .putString("motion.pop", pop.key)
            .putString("motion.icons", icons.key)
            .putBoolean("motion.wakeIntro", wakeIntro)
            .apply()
    }
}

/**
 * The Motion panel: one row of choices for each of [HomeMotion]'s settings. Neon Tokyo OS adds
 * its accessibility beside them (Reduce motion, Increase contrast).
 */
@Composable
internal fun HomeMotionDialog(context: Context, onDismiss: () -> Unit) {
    val look = LocalHomeLook.current
    val first = remember { FocusRequester() }
    val os = com.lumera.app.os.NeonOs.active
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!os) runCatching { first.requestFocus() }
        android.util.Log.i("HomeMotion", "panel open")
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { android.util.Log.i("HomeMotion", "panel closed") } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Neon Tokyo OS: the focus once the panel's own window has it (critic round 32: on a slow box
        // the panel opened with nothing lit, the request made before its window could take it)
        var has by remember { mutableStateOf(false) }
        // (until the choice itself has had the focus: the window first gives it to the first
        // button there is, and round 34's panel stood with "Off" lit instead of the choice)
        var landed by remember { mutableStateOf(false) }
        if (os) FocusOnceShown(first) { landed }
        // Until then no other button can take the focus at all, so the window's own first choice
        // never lights one on the way (round 35: "Off" and the choice both lit in one frame); after
        // a few seconds the rest open up whatever happened
        if (os) LaunchedEffect(Unit) { kotlinx.coroutines.delay(3_000); landed = true }
        val waitOut = Modifier.focusProperties { canFocus = !os || landed }
        androidx.compose.runtime.CompositionLocalProvider(LocalPanelLarge provides os) {
        Box(Modifier.fillMaxSize().onFocusChanged { has = it.hasFocus }, contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    // (OS: inside the title-safe keylines, 75 to 1205 of a 1280 frame: round 37)
                    .width(if (os) 800.dp else 640.dp)
                    .panelIn().homePanel(look, RoundedCornerShape(16.dp))
                    .padding(horizontal = 26.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(if (os) 16.dp else 12.dp)
            ) {
                // (OS: it holds Reduce motion and Increase contrast too: round 41 read "Motion" over
                // the accessibility rows as the wrong name)
                // (why Home's rows are paused is said beside their own heading below, round 60; the
                // title row stands alone, so turning Reduce motion on never grows the panel)
                if (!os) PanelTitle("Motion", look)
                // (what a row does is said on the row itself while the focus is on it: up here at the
                // right it stood a screen's width from it, round 63)
                else PanelTitle("Motion & accessibility", look)
                if (!os) MotionRows(context, first, still = false, waiting = false)
                else Row(Modifier.height(IntrinsicSize.Min)) {
                    Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        // Each column under a heading of the same kind, so their rows start level
                        // (round 37: "Accessibility" stood alone, its rows a line below the left's)
                        // (and, with Reduce motion on, why its rows are paused, beside the heading over
                        // them: round 60 asked the rows to say it, not only the line at the top)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText("Home", style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 13.sp, color = if (com.lumera.app.os.OsAccess.contrast) look.text else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.6f)))
                            val held by androidx.compose.animation.core.animateFloatAsState(
                                if (com.lumera.app.os.OsAccess.still) 1f else 0f, androidx.compose.animation.core.tween(220), label = "HomeHeld"
                            )
                            Row(Modifier.padding(start = 12.dp).graphicsLayer { alpha = held }, verticalAlignment = Alignment.CenterVertically) {
                                NeonGlyph(Glyph.Pause, { androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f) }, Modifier.size(11.dp), plain = true)
                                Spacer(Modifier.width(6.dp))
                                BasicText("Held still by Reduce motion", style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 12.sp, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f)))
                            }
                        }
                        // With Reduce motion on, Home holds still whatever these say, so they step aside
                        // (three rows a side: round 42's panel had four here and two on the right,
                        // then a void; the TV's intro is the box's own, so it stands with those)
                        // (four a side from round t1: the box's wake joins Home's rows, Bold text and
                        // Text size the box-wide ones)
                        MotionRows(context, first, still = com.lumera.app.os.OsAccess.still, waiting = !landed, onLanded = { landed = true }, wake = true)
                    }
                    Box(Modifier.padding(horizontal = 24.dp).width(1.dp).fillMaxHeight().background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.12f)))
                    var rightHas by remember { mutableStateOf(false) }
                    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
                    Column(Modifier.weight(1f).onFocusChanged { rightHas = it.hasFocus }, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        val access = com.lumera.app.os.OsAccess
                        // Reduce motion turned on pauses the rows on the left: a focus left on one of
                        // them would sit on a faint, unchoosable chip (round 26), so it comes here
                        val reduceOn = remember { FocusRequester() }
                        var reduceOnIn by remember { mutableStateOf(false) }
                        val wasStill = remember { booleanArrayOf(access.still) }
                        LaunchedEffect(access.still) {
                            if (access.still && !wasStill[0]) {
                                // (the paused chip lets go of the focus at once, whatever comes
                                // next: round t5's panel still stood with the grey "Subtle" lit)
                                if (!rightHas) runCatching { focusManager.clearFocus(force = true) }
                                // (asked again until it lands: turned on from outside, as the box's
                                // accessibility shortcut or the CI does, the panel's window may not
                                // have the focus at that moment, and round 38's panel stood with the
                                // paused "Subtle" still holding it, grey, and nothing else lit)
                                // (up to about twelve seconds: round t4's slow emulator still
                                // stood with nothing lit after the two seconds this used to try)
                                for (i in 0 until 80) {
                                    withFrameNanos { }
                                    if (reduceOnIn) break
                                    runCatching { reduceOn.requestFocus() }
                                    kotlinx.coroutines.delay(150)
                                }
                            }
                            wasStill[0] = access.still
                        }
                        // (what holds for the whole box, beside what is Home's own)
                        BasicText("Everywhere", style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 13.sp, color = if (com.lumera.app.os.OsAccess.contrast) look.text else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.6f)))
                        // (On and Off is the OS's one switch here too, as in Settings: critic t10 read four
                        // pairs of Off/On pills as a wall)
                        // (with Reduce motion on, the rows on the left are paused and the panel opens on this,
                        // the switch that holds them; lit as where the focus goes while it is on its way
                        // there, also when it was turned on from outside: round t5)
                        PanelSwitch(
                            "REDUCE MOTION", "Fades for zooms, and Home holds still", access.reduceMotion,
                            modifier = Modifier.focusRequester(reduceOn).onFocusChanged { reduceOnIn = it.isFocused }
                                .then(if (access.still) Modifier.focusRequester(first).onFocusChanged { if (it.isFocused) landed = true } else waitOut),
                            waiting = access.still && ((!landed) || (!reduceOnIn && !rightHas))
                        ) { access.set(context, reduceMotion = !access.reduceMotion) }
                        PanelSwitch("INCREASE CONTRAST", "Solid menus, small writing brighter", access.moreContrast, waitOut) { access.set(context, moreContrast = !access.moreContrast) }
                        // Bold text and the text size, here as in Settings › Accessibility (round t1)
                        PanelSwitch("BOLD TEXT", "Heavier words on every screen", access.bold, waitOut) { access.setBold(context, !access.bold) }
                        var sizeNow by remember { mutableStateOf(access.textScaleName(context)) }
                        MotionRow("TEXT SIZE", "On every screen, and in the apps") {
                            access.textScales.forEach { (scale, name) ->
                                PanelButton(name, look, primary = name == sizeNow, modifier = waitOut) {
                                    if (access.setTextScale(context, scale)) sizeNow = name
                                }
                            }
                        }
                    }
                }
                PanelButton("Done", look, primary = true, modifier = waitOut, onClick = onDismiss)
            }
        }
        }
    }
}

/**
 * The rows for how Home moves. With [still] (Reduce motion) Home holds still whatever they say,
 * so they stay where they are but paused, faint and out of the focus' way, and only the TV's
 * intro is left to choose (round 25: rows that vanished made the panel jump and lost the focus).
 */
@Composable
private fun MotionRows(context: Context, first: FocusRequester, still: Boolean, waiting: Boolean, onLanded: () -> Unit = {}, wake: Boolean = true) {
    val look = LocalHomeLook.current
    // (a paused row's buttons can't take the focus)
    val held = Modifier.focusProperties { canFocus = !still }
    // (the rest wait until the choice has had the focus)
    val after = Modifier.focusProperties { canFocus = !still && !waiting }
    val lands = Modifier.onFocusChanged { if (it.isFocused) onLanded() }
    MotionRow("BACKGROUND", if (com.lumera.app.os.NeonOs.active) "How far the picture leans with you" else "How far the picture moves as you go from app to app", paused = still) {
        HomeMotion.Lean.values().forEachIndexed { i, lean ->
            // (the focus starts on the choice made, Neon Tokyo OS; the first of the row elsewhere)
            val starts = if (com.lumera.app.os.NeonOs.active) lean == HomeMotion.lean else i == 0
            PanelButton(
                lean.title,
                look,
                primary = lean == HomeMotion.lean,
                modifier = if (starts && !still) held.focusRequester(first).then(lands) else after,
                // (lit before the panel's window has the focus to give it: round 33)
                waiting = waiting && starts && !still
            ) { HomeMotion.set(context, lean = lean) }
        }
    }
    MotionRow("TILES", "How a tile grows when you land on it", paused = still) {
        HomeMotion.Pop.values().forEach { pop ->
            PanelButton(pop.title, look, primary = pop == HomeMotion.pop, modifier = after) { HomeMotion.set(context, pop = pop) }
        }
    }
    MotionRow("APP ICONS", "The little animation each app\u2019s own icon does", paused = still) {
        HomeMotion.Icons.values().forEach { icons ->
            PanelButton(icons.title, look, primary = icons == HomeMotion.icons, modifier = after) { HomeMotion.set(context, icons = icons) }
        }
    }
    if (wake && com.lumera.app.os.NeonOs.active) PanelSwitch(
        WakeTitle, WakeNote, HomeMotion.wakeIntro, Modifier.focusProperties { canFocus = !waiting }
    ) { HomeMotion.set(context, wakeIntro = !HomeMotion.wakeIntro) }
    else if (wake) MotionRow(WakeTitle, WakeNote) {
        PanelButton(
            "Off", look, primary = !HomeMotion.wakeIntro,
            modifier = if (still) Modifier.focusRequester(first).then(lands) else Modifier.focusProperties { canFocus = !waiting },
            waiting = waiting && still
        ) { HomeMotion.set(context, wakeIntro = false) }
        PanelButton("On", look, primary = HomeMotion.wakeIntro, modifier = Modifier.focusProperties { canFocus = !waiting }) { HomeMotion.set(context, wakeIntro = true) }
    }
}

/** What a row does, said beside its name while the focus is on it (Neon Tokyo OS). */
@Composable
private fun RowSays(note: String, there: () -> Float, modifier: Modifier = Modifier) {
    val look = LocalHomeLook.current
    BasicText(
        note, style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 12.5.sp, color = androidx.compose.ui.graphics.Color.White.copy(alpha = if (com.lumera.app.os.OsAccess.contrast) 0.92f else 0.74f)),
        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = modifier.graphicsLayer { alpha = there() }
    )
}

/** A row's name in the OS's panel: as Settings writes it, no capitals. */
@Composable
private fun RowName(title: String, modifier: Modifier = Modifier) {
    val look = LocalHomeLook.current
    BasicText(
        title.lowercase().replaceFirstChar { it.uppercase() },
        style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 15.sp, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.92f)),
        maxLines = 1, modifier = modifier
    )
}

/** A row's height in the OS's panel, a switch's and a choice's alike. */
private val RowTall = 40.dp

/** One thing of the panel that is on or off: its name, and the OS's switch at the right on a white plate in focus. */
@Composable
private fun PanelSwitch(title: String, note: String, on: Boolean, modifier: Modifier = Modifier, waiting: Boolean = false, act: () -> Unit) {
    val turn = com.lumera.app.os.rememberOsTurn(title, on, act)
    var focused by remember { mutableStateOf(false) }
    val lit by androidx.compose.animation.core.animateFloatAsState(if (focused || waiting) 1f else 0f, androidx.compose.animation.core.tween(if (focused) 150 else 220), label = "PanelSwitchLit")
    Row(Modifier.height(RowTall), verticalAlignment = Alignment.CenterVertically) {
        // (its name steps up a little as what it does comes in under it: nothing else on the panel moves)
        Box(Modifier.weight(1f).padding(end = 10.dp), contentAlignment = Alignment.CenterStart) {
            RowName(title, Modifier.graphicsLayer { translationY = -8.5.dp.toPx() * lit })
            RowSays(note, { lit }, Modifier.graphicsLayer { translationY = 9.5.dp.toPx() })
        }
        androidx.tv.material3.Surface(
            onClick = { turn.press() },
            modifier = modifier.onFocusChanged { focused = it.isFocused },
            shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
            scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.04f, pressedScale = 0.97f),
            colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
                containerColor = androidx.compose.ui.graphics.Color.Transparent, focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                pressedContainerColor = androidx.compose.ui.graphics.Color.Transparent
            )
        ) {
            Box(
                Modifier
                    .drawBehind { if (lit > 0f) drawRoundRect(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.95f * lit), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)) }
                    .padding(horizontal = 9.dp, vertical = 6.dp)
            ) { com.lumera.app.os.OsSwitch(turn.shown, { lit }) }
        }
    }
}

/**
 * A row of choices. Neon Tokyo OS: its name over its own chips, and what it does said on its
 * row while the focus is on it (round 62 read capitals, a sentence and chips stacked
 * eight times over). Elsewhere the note stands beside the name.
 */
@Composable
private fun MotionRow(title: String, note: String, paused: Boolean = false, buttons: @Composable () -> Unit) {
    val look = LocalHomeLook.current
    // (a held row's name stays above 4.5:1, its chips go well back so it never reads as live: rounds
    // 60 and t8; the heading over them says why they are held)
    val words = if (paused) (if (com.lumera.app.os.OsAccess.contrast) 0.8f else 0.72f) else 1f
    val os = com.lumera.app.os.NeonOs.active
    var here by remember { mutableStateOf(false) }
    val there by androidx.compose.animation.core.animateFloatAsState(if (here) 1f else 0f, androidx.compose.animation.core.tween(if (here) 150 else 220), label = "MotionRowSays")
    Column(Modifier.onFocusChanged { here = it.hasFocus }, verticalArrangement = Arrangement.spacedBy(if (os) 8.dp else 6.dp)) {
        if (os) Row(Modifier.graphicsLayer { alpha = words }, verticalAlignment = Alignment.Bottom) {
            RowName(title)
            RowSays(note, { there }, Modifier.padding(start = 12.dp, bottom = 1.dp))
        }
        else Row(Modifier.graphicsLayer { alpha = words }, verticalAlignment = Alignment.CenterVertically) {
            PanelNote(title, look)
            BasicText(
                "   $note",
                style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 11.sp, color = look.dim)
            )
        }
        // (held: an outline and the tick, no light of their own, their words still read; critic t11
        // measured 4:1 here with Increase contrast on)
        val back = if (!paused) 1f else if (com.lumera.app.os.OsAccess.contrast) 0.86f else 0.56f
        androidx.compose.runtime.CompositionLocalProvider(LocalPanelHeld provides paused) {
            Row(Modifier.graphicsLayer { alpha = back }, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { buttons() }
        }
    }
}

// (the OS calls the device the box everywhere: round 43 read "TV switched on" beside "the box")
private val WakeTitle get() = if (com.lumera.app.os.NeonOs.box) "BOX WAKES" else "TV SWITCHED ON"
private val WakeNote get() = if (com.lumera.app.os.NeonOs.active) "With its intro, from Look & feel \u203a Wake" else "Its intro as the TV comes on, chosen in Themes › Wake"
