package com.lumera.app.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsGames

/**
 * Neon Tokyo OS: one game's own options, as OK held on its card opens them (a console's "game
 * options"): its game mode apart from the box's, whether the Guide (PS) button opens the game
 * bar over it or is left to the game, the time played, and Android's page for it. Laid out as
 * Settings is: the game's mark large on the left, the rows on the right.
 */
@Composable
internal fun GameOptions(app: InstalledApp, onDone: () -> Unit) {
    val context = LocalContext.current
    val pkg = app.packageName
    val glyph = OsGames.serviceOf(pkg)?.glyph ?: Glyph.Gamepad
    var tick by remember { mutableIntStateOf(0) }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    var focusedNote by remember { mutableStateOf<Pair<Glyph, String>?>(null) }
    LaunchedEffect(Unit) { Log.i("GameOptions", "open $pkg") }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { Log.i("GameOptions", "closed") } }
    // Home blurs into light under it, as under Settings
    VeilsHome()

    Dialog(
        onDismissRequest = onDone,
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
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            rise.animateTo(1f, tween(if (OsAccess.still) 260 else 480, easing = FastOutSlowInEasing))
            Log.i("GameOptions", "risen")
        }
        // (said once its rows are first drawn in full, for the CI to wait on: run 50422304731's
        // shot had the sheet in focus but not yet drawn over Home)
        val told = remember { booleanArrayOf(false) }
        Box(Modifier.fillMaxSize().drawBehind {
            sheetNight(rise.value)
            if (!told[0] && rise.value >= 1f) { told[0] = true; Log.i("GameOptions", "drawn") }
        }) {
            Row(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = rise.value
                        if (!OsAccess.still) translationY = (1f - rise.value) * 18.dp.toPx()
                    }
                    .padding(start = Side, end = Side, top = 44.dp, bottom = 24.dp)
            ) {
                Box(Modifier.weight(0.4f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Showcase(focusedNote ?: (glyph to app.name))
                    // The keys at the foot on the left, as on every sheet
                    Row(Modifier.align(Alignment.BottomStart), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                        SheetHint("OK", "Choose")
                        SheetHint("Back", "Close")
                    }
                }
                Spacer(Modifier.width(40.dp))
                Column(Modifier.weight(0.6f).fillMaxHeight()) {
                    BasicText(
                        app.name,
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 30.sp, color = Color.White),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // (on the rows' keyline, as Settings' title)
                        modifier = Modifier.padding(start = 18.dp)
                    )
                    Spacer(Modifier.height(18.dp))
                    val rows = gameRows(context, app, tick) { tick++ }
                    val first = remember { FocusRequester() }
                    FocusOnceShown(first) { rows.any { it.key == focusedKey } }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEachIndexed { i, r ->
                            SetRowView(
                                r,
                                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                                waiting = i == 0 && rows.none { it.key == focusedKey },
                                onFocus = {
                                    focusedKey = r.key
                                    focusedNote = (r.glyph ?: glyph) to (r.note ?: app.name)
                                    Log.i("GameOptions", "in focus ${r.key}")
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The game's rows, each read as it is now ([tick] changes after each choice). */
private fun gameRows(context: Context, app: InstalledApp, tick: Int, changed: () -> Unit): List<OsSetRow> {
    @Suppress("UNUSED_VARIABLE") val t = tick
    val pkg = app.packageName
    val mode = OsGames.modeFor(context, pkg)
    val bar = OsGames.barFor(context, pkg)
    // The row is already called Played: its value is the time alone ("3 h 20 min this week", "Yesterday")
    val played = OsGames.playLine(context, pkg)?.removePrefix("Played ")?.replaceFirstChar { it.uppercase() }
    fun openAndroid(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Log.w("GameOptions", "no page for ${intent.action}") }
    }
    return listOf(
        OsSetRow(
            "game:mode", "Game mode", if (mode == OsGames.Mode.Auto) "On" else "Off",
            kind = RowKind.Toggle, on = mode == OsGames.Mode.Auto, glyph = Glyph.Pulse,
            note = "The TV’s low-latency mode while ${app.name} is in front, for this game alone"
        ) {
            OsGames.setModeFor(context, pkg, if (mode == OsGames.Mode.Auto) OsGames.Mode.Off else OsGames.Mode.Auto)
            changed()
        },
        OsSetRow(
            "game:guide", "PS or Guide button", if (bar) "Game bar" else "The game’s own",
            kind = RowKind.Toggle, on = bar, glyph = Glyph.Gamepad,
            note = if (bar) "A short press brings the game bar down over the game; held, it goes Home"
            else "Left to the game for its own menu; held, it still goes Home"
        ) {
            OsGames.setBarFor(context, pkg, !bar)
            changed()
        },
        OsSetRow(
            "game:played", "Played", played ?: "Not yet this week", kind = RowKind.Info, glyph = Glyph.Timer,
            note = "Time in the game this week"
        ),
        OsSetRow("game:info", "App info", null, glyph = Glyph.Gear, note = "Android’s page for it: storage, permissions, force stop") {
            openAndroid(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        },
        OsSetRow("game:uninstall", "Uninstall", null, kind = RowKind.Act, glyph = Glyph.Bin, note = "Android asks first") {
            openAndroid(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
        }
    )
}
