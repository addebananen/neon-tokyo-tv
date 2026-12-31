package com.lumera.app.launcher

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.os.PcFinder

private val Soft = Color.White.copy(alpha = 0.7f)
private val Faint = Color.White.copy(alpha = 0.5f)
// (the OS's one done colour, cyan, as "Connected" in pairing; games critic 4)
private val Good = OsChosen
private val Warm = Color(0xFFFFB86B)
private val Moon = Color(0xFF8AB4FF)

/**
 * Neon Tokyo OS: "Play from your PC". The PC runs the game and the TV shows it, through Moonlight
 * on the box and Apollo (or Sunshine) on the PC. On the left the once-only setup in four plain
 * steps and the settings that suit this box; on the right the PCs found on the network, each
 * started straight from here once Moonlight knows it ([known]: the PCs Moonlight keeps a launcher
 * shortcut for), else Moonlight opened to pair it with the PIN it shows.
 */
@Composable
internal fun PcSheet(known: Set<String>, onClose: () -> Unit) {
    val context = LocalContext.current
    val finder = remember { PcFinder(context.applicationContext) }
    DisposableEffect(Unit) {
        finder.start()
        android.util.Log.i("PcSheet", "open")
        onDispose { finder.stop(); android.util.Log.i("PcSheet", "closed") }
    }
    // The guide the phone and the PC open, at the box's own address while this is up
    var guide by remember { mutableStateOf<String?>(null) }
    var guideOpened by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        var page: com.lumera.app.os.PcGuidePage? = null
        try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.lumera.app.os.PcGuidePage.open { guideOpened = true }?.let { page = it.first; guide = it.second }
            }
            kotlinx.coroutines.awaitCancellation()
        } finally { page?.stop() }
    }
    val moonlight = remember { com.lumera.app.os.OsGames.demo || PcFinder.moonlight(context) != null }
    // The box on a cable or on Wi-Fi: what the box sets in Moonlight follows it
    val cable = remember { PcFinder.boxOnCable(context) }
    val tune = remember { com.lumera.app.os.MoonlightTune.wantedNow(context) }
    // Moonlight set up for the box as the sheet opens (behind; the first time, or after the box
    // changed between a cable and Wi-Fi), so the first game plays at the box's best
    var tuned by remember { mutableStateOf(com.lumera.app.os.OsGames.demo) }
    // Whether the box can set Moonlight up itself at all (as root)
    var reach by remember { mutableStateOf(com.lumera.app.os.OsGames.demo || com.lumera.app.os.RootShell.possible) }
    LaunchedEffect(moonlight) {
        val pkg = PcFinder.moonlight(context) ?: return@LaunchedEffect
        tuned = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.lumera.app.os.MoonlightTune.ensure(context.applicationContext, pkg) }
        // (root turned down just now: the words follow at once)
        reach = tuned || com.lumera.app.os.RootShell.possible
    }

    VeilsHome()
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        val first = remember { FocusRequester() }
        var inFocus by remember { mutableStateOf(false) }
        FocusOnceShown(first) { inFocus }
        LaunchedEffect(inFocus) { if (inFocus) android.util.Log.i("PcSheet", "in focus") }
        val view = androidx.compose.ui.platform.LocalView.current
        val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
        DisposableEffect(view) {
            val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            blurBehind(window, blur)
            onDispose { }
        }
        val rise = rememberSheetRise()
        Box(
            Modifier.fillMaxSize().drawBehind {
                sheetNight(rise.value)
            }
        ) {
            Column(Modifier.fillMaxSize().sheetWords(rise).padding(start = Side, end = Side, top = 40.dp, bottom = 24.dp)) {
                BasicText("Play from your PC", style = TextStyle(fontFamily = OutfitFamily, fontSize = 28.sp, color = Color.White))
                Spacer(Modifier.height(6.dp))
                BasicText(
                    // (two balanced lines, no word left alone on the second; games critic 4)
                    "Your PC runs the game and the TV shows it.\nWith a cable to both and the TV in game mode, about 40 to 60 ms from button to screen.",
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, lineHeight = 21.sp, color = Soft)
                )
                Spacer(Modifier.height(24.dp))
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.width(400.dp)) {
                        // (one paired already: what is done isn't told again, only what is left to know)
                        val ready = finder.found.firstOrNull { it.name in known }?.name
                        BasicText(if (ready == null) "SET UP ONCE" else "SET UP WITH ${ready.uppercase()}", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Faint))
                        Spacer(Modifier.height(10.dp))
                        if (ready != null) BasicText(
                            "Another PC: install Apollo on it and choose it here. The TV shows a PIN to type on that PC.\n\n" +
                                "Playnite with its Apollo add-on on the PC brings every Steam game here by itself.",
                            style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.86f))
                        ) else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            // (Apollo's own screen for the stream, so the PC draws at the TV's 4K 60 and
                            // HDR, not its monitor's; function critic 7)
                            // (three steps, each a thing to do, and what a browser and an address are for on
                            // the page the phone opens, not on the TV; whole-OS round 65)
                            Step(1, "On the PC, install Apollo. It is free")
                            Step(2, "Choose the PC here. The TV shows a PIN")
                            Step(3, "Type the PIN in Apollo on the PC")
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val at = guide
                                val qr = remember(at) { at?.let { com.lumera.app.ui.profiles.qrCode("http://$it", 296)?.asImageBitmap() } }
                                // (its place stands from the first frame: nothing moves as the page comes up)
                                Box(Modifier.size(104.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = if (qr == null) 0.07f else 1f)).padding(4.dp)) {
                                    if (qr != null) androidx.compose.foundation.Image(qr, "The steps on your phone", filterQuality = androidx.compose.ui.graphics.FilterQuality.None, modifier = Modifier.fillMaxSize())
                                }
                                Spacer(Modifier.width(16.dp))
                                Column {
                                    BasicText(if (guideOpened) "The guide is open" else "Every step, on your phone", style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Color.White.copy(alpha = 0.92f)))
                                    Spacer(Modifier.height(4.dp))
                                    // (opened on the PC, that page's buttons do the steps, the PIN's own page among them:
                                    // nobody finds it alone; function critic 14)
                                    BasicText(
                                        if (at != null) "Or open $at on the PC. Its buttons take you there." else "The PIN goes on localhost:47990/pin on the PC.",
                                        style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, lineHeight = 16.sp, color = Color.White.copy(alpha = 0.7f))
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        BasicText(if (reach) "SET UP BY THE BOX" else "SET THIS IN MOONLIGHT", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Faint))
                        Spacer(Modifier.height(8.dp))
                        // (what the box itself sets in Moonlight, for the network it is on now)
                        // (a plain line: as chips they read as five buttons nothing could reach; visual critic 9)
                        if (reach) {
                            BasicText(
                                com.lumera.app.os.MoonlightTune.tags(tune).filter { "HEVC" !in it && "Mbps" !in it }.joinToString("  \u00B7  "),
                                style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Color.White.copy(alpha = 0.92f)),
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        BasicText(
                            when {
                                // (Moonlight can't be reached to set: said, with what to choose there, rather
                                // than a promise the first game breaks at 720p; function critic 13)
                                !reach -> "The box needs root for this, so Moonlight starts at 720p. In Moonlight's settings, choose " +
                                    com.lumera.app.os.MoonlightTune.tags(tune).first() + (if (com.lumera.app.os.MoonlightTune.tags(tune).contains("HDR")) " and turn on HDR." else ".")
                                cable == false && com.lumera.app.os.MoonlightSettings.words(tune).startsWith("1440p") -> "On fast Wi-Fi now, so 1440p keeps it smooth. A cable gives 4K 60."
                                cable == false -> "On Wi-Fi now, so 1080p keeps it smooth. A cable gives 4K 60."
                                tuned -> "Moonlight is set up for this box. Nothing to change there."
                                else -> "Moonlight is set up for this box as its first game starts."
                            },
                            style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, lineHeight = 18.sp, color = if (cable == false || !reach) Warm else Soft)
                        )
                    }
                    Spacer(Modifier.width(44.dp))
                    Column(Modifier.weight(1f).focusGroup().onFocusChanged { inFocus = it.hasFocus }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText("ON YOUR NETWORK", style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, letterSpacing = 1.6.sp, color = Faint))
                            Spacer(Modifier.width(10.dp))
                            if (finder.looking) LookingDot()
                        }
                        Spacer(Modifier.height(10.dp))
                        if (finder.found.isEmpty()) {
                            BasicText(
                                "Looking for PCs with Apollo or Sunshine on",
                                style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft)
                            )
                            Spacer(Modifier.height(14.dp))
                            Box(Modifier.focusRequester(first)) {
                                SheetButton(if (moonlight) "Open Moonlight" else "Get Moonlight", primary = true) { openMoonlight(context, moonlight) }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                finder.found.forEachIndexed { i, pc ->
                                    androidx.compose.runtime.key(pc.address) {
                                        PcRow(pc, paired = pc.name in known, focus = if (i == 0) first else null) {
                                            if (!moonlight) openMoonlight(context, false)
                                            else PcFinder.play(context, pc.name, "Desktop", known = pc.name in known)
                                        }
                                    }
                                }
                            }
                            if (!moonlight) {
                                Spacer(Modifier.height(14.dp))
                                BasicText("Moonlight plays them: OK gets it from the store", style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = Warm))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                // (OK's own word beside Back, as every sheet with a choice says it: games critic round 3)
                Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    SheetHint("OK", "Choose")
                    SheetHint("Back", "Close")
                }
            }
        }
    }
}

private fun openMoonlight(context: android.content.Context, installed: Boolean) {
    val pkg = PcFinder.moonlight(context)
    val intent = if (installed && pkg != null) context.packageManager.getLaunchIntentForPackage(pkg)
    else android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=com.limelight"))
    android.util.Log.i("PcSheet", if (installed) "open Moonlight" else "get Moonlight")
    intent?.let { runCatching { context.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

/** A numbered step: the one quiet glass disc every sheet uses ([OsStep]). */
@Composable
private fun Step(n: Int, text: String) = OsStep(n, text)

/** One PC: its name, what it runs, whether it is free, and what OK does (play, or pair once). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PcRow(pc: PcFinder.Pc, paired: Boolean, focus: FocusRequester?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "PcRowLit")
    val shape = RoundedCornerShape(16.dp)
    Surface(
        onClick = onClick,
        modifier = (if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (com.lumera.app.os.OsAccess.still) 1f else 1.02f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.07f), contentColor = Color.White,
            focusedContainerColor = Color.White.copy(alpha = 0.95f), focusedContentColor = Color(0xFF0A1222),
            pressedContainerColor = Color.White.copy(alpha = 0.85f), pressedContentColor = Color(0xFF0A1222)
        )
    ) {
        // (the ink follows the plate the Surface itself draws, in the same frame: round 39's shot
        // caught the plate lit white with the words still white on it, an animation behind)
        val onPlate = androidx.tv.material3.LocalContentColor.current.luminance() < 0.5f || lit > 0.99f
        val ink = if (onPlate) Color(0xFF0A1222) else Color.White
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            NeonGlyph(Glyph.Pc, if (onPlate) ink else Moon, Modifier.size(26.dp), plain = true)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                BasicText(
                    pc.name,
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 16.sp, color = ink),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                val about = listOfNotNull(
                    pc.host,
                    when (pc.state) {
                        PcFinder.Pc.State.Ready -> "Ready"
                        PcFinder.Pc.State.Playing -> "In ${pc.game ?: "a game"}"
                        PcFinder.Pc.State.Seen -> null
                    },
                    // how far it is answers more than its address does (a PC 10 ms away is on Wi-Fi);
                    // a PC already streaming says only what (round 40: its line ran out at the address)
                    if (pc.state == PcFinder.Pc.State.Playing) null else pc.ms?.let { "$it ms away" } ?: pc.address
                ).filter { it.isNotBlank() }.joinToString(" · ")
                BasicText(about, style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = if (onPlate) ink.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.7f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(12.dp))
            // (a pill as the controllers' own rows say it; amber read as a warning; visual critic 10)
            Box(Modifier.background(if (onPlate) ink else Color.White.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 5.dp)) {
                BasicText(if (paired) "Play" else "Pair", style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White))
            }
        }
    }
}
