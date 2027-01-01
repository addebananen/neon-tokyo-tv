package com.lumera.app.launcher

import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSounds
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Another app on one of Home's tiles: Home's own row on a page of its own, and every app on the
 * box in a line under it. Left and Right put the next app on the tile as it will stand.
 */

/** [keys] with [key] on the tile [index]; an app that has a tile already changes places with it. */
internal fun placed(keys: List<String>, key: String, index: Int): List<String> {
    if (index !in keys.indices) return keys
    val out = keys.toMutableList()
    val already = out.indexOf(key)
    if (already >= 0) out[already] = out[index]
    out[index] = key
    return out
}

@Composable
internal fun HomeTilePage(slots: List<HomeSlot>, index: Int, apps: List<InstalledApp>, onPick: (String) -> Unit, onMove: () -> Unit, onReset: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val slot = slots.getOrNull(index) ?: run { LaunchedEffect(Unit) { onClose() }; return }
    // (the one that is there first, so nothing has changed until a press changes it)
    val choices = remember { listOf(slot) + apps.filter { it.packageName != slot.key }.map { HomeSlot(it.packageName, it.known, it.label) } }
    var at by remember { mutableIntStateOf(0) }
    // (-1: among the apps; then the buttons)
    var foot by remember { mutableIntStateOf(-1) }
    var sure by remember { mutableStateOf(false) }
    // (the box's own page for the app on the tile: its storage, taking it off)
    val page = remember(slot) { runCatching { context.packageManager.getApplicationInfo(slot.key, 0) }.isSuccess }
    val buttons = remember(page, sure) { listOfNotNull("Move it", if (page) "App info" else null, if (sure) "Put them back?" else "Reset the row") }
    val armed = remember { booleanArrayOf(false) }
    LaunchedEffect(Unit) { Log.i("HomeBoard", "tile page, ${slot.name}, ${choices.size} to choose from") }
    BoardPage("Another app here", onClose, onKey = { e, down ->
        val code = e.keyCode
        when {
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (down) {
                    val step = if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                    val ok = if (foot < 0) (at + step in choices.indices).also { if (it) at += step } else (foot + step in buttons.indices).also { if (it) { foot += step; sure = false } }
                    OsSounds.play(if (ok) OsSounds.Kind.Move else OsSounds.Kind.Edge)
                }
                true
            }
            code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_UP -> {
                if (down) {
                    val to = if (code == KeyEvent.KEYCODE_DPAD_DOWN) 0 else -1
                    if ((foot < 0) != (to < 0)) { foot = to; sure = false; OsSounds.play(OsSounds.Kind.Move) } else OsSounds.play(OsSounds.Kind.Edge)
                }
                true
            }
            code in GalleryOk -> {
                // (held since the tile on Home was: that press is not this page's)
                if (down && e.repeatCount == 0) armed[0] = true
                else if (!down && armed[0]) {
                    armed[0] = false
                    OsSounds.play(OsSounds.Kind.Select)
                    when {
                        foot < 0 -> if (at == 0) onClose() else { Log.i("HomeBoard", "tile $index is ${choices[at].name}"); onPick(choices[at].key) }
                        foot == 0 -> onMove()
                        page && foot == 1 -> { HomeApps.appInfo(context, slot.key); onClose() }
                        !sure -> sure = true
                        else -> onReset()
                    }
                }
                true
            }
            else -> false
        }
    }) { HomeTileView(slots, index, choices, at, foot, buttons, sure) }
}

@Composable
internal fun BoxScope.HomeTileView(slots: List<HomeSlot>, index: Int, choices: List<HomeSlot>, at: Int, foot: Int, buttons: List<String>, sure: Boolean) {
    BoardTitle("Another app here")
    val pick = choices[at]
    val known = remember(slots, choices) { (slots + choices).associateBy { it.key } }
    val row = remember(slots, pick, index) { placed(slots.map { it.key }, pick.key, index).mapNotNull { known[it] } }
    val gap = 12.dp
    val wide = ((848.dp - gap * (row.size - 1)) / row.size).coerceAtMost(168.dp)
    val shape = RoundedCornerShape(LocalHomeLook.current.corner)
    // Home's row, with the app on its tile already
    Row(Modifier.align(Alignment.TopCenter).padding(top = 104.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
        row.forEachIndexed { i, s ->
            val here = i == index
            Box(
                Modifier.size(wide, 104.dp)
                    .graphicsLayer { if (here) { scaleX = 1.08f; scaleY = 1.08f } else alpha = 0.6f }
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(Color(0xB84A6AA6), Color(0xB82A4378))))
                    .border(if (here) 2.dp else 0.8.dp, Color.White.copy(alpha = if (here) 0.95f else 0.22f), shape),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(s, transitionSpec = { fadeIn(tween(110)) togetherWith fadeOut(tween(70)) using null }, contentAlignment = Alignment.Center, label = "TileApp") { SlotSign(it, 58.dp) }
            }
        }
    }
    // Every app there is, the one on the tile in the middle of the line
    val shownAt by animateFloatAsState(at.toFloat(), if (OsAccess.still) tween(1) else spring(dampingRatio = 0.9f, stiffness = 420f), label = "TileAt")
    // (which signs there are changes as the line passes one, not with every frame of its way)
    val mid by remember { androidx.compose.runtime.derivedStateOf { shownAt.roundToInt() } }
    val cell = 76.dp
    Box(Modifier.align(Alignment.TopCenter).padding(top = 250.dp).fillMaxWidth().height(74.dp).clipToBounds(), contentAlignment = Alignment.Center) {
        val on by animateFloatAsState(if (foot < 0) 1f else 0.16f, tween(120), label = "TilePlate")
        Box(Modifier.size(70.dp).graphicsLayer { alpha = on }.background(Color.White.copy(alpha = 0.94f), RoundedCornerShape(18.dp)))
        choices.forEachIndexed { i, s ->
            if (abs(i - mid) > 7) return@forEachIndexed
            key(s.key) {
                SlotSign(s, 46.dp, Modifier.graphicsLayer {
                    val d = i - shownAt
                    translationX = d * cell.toPx()
                    val near = (1f - abs(d)).coerceIn(0f, 1f)
                    scaleX = 0.9f + 0.18f * near
                    scaleY = scaleX
                    // (out towards the screen's edges rather than cut by them)
                    alpha = ((6.4f - abs(d)) / 1.6f).coerceIn(0f, 1f) * (0.78f + 0.22f * near)
                })
            }
        }
    }
    val already = at != 0 && slots.any { it.key == pick.key }
    AnimatedContent(pick.name, Modifier.align(Alignment.TopCenter).padding(top = 334.dp), transitionSpec = { fadeIn(tween(110, delayMillis = 20)) togetherWith fadeOut(tween(60)) using null }, contentAlignment = Alignment.Center, label = "TileName") { BoardWords(it, 22f, bold = true) }
    BoardWords(
        when {
            foot == 0 -> "Pick the tile up and carry it along the row"
            foot >= 0 && buttons[foot] == "App info" -> "Its storage, its permissions, and taking it off the box"
            foot >= 0 && sure -> "OK once more, and the row is as it came"
            foot >= 0 -> "The row as it was when the box was new"
            at == 0 -> "Stands here now"
            already -> "Has a tile already. The two change places"
            else -> "In place of ${slots.getOrNull(index)?.name}"
        }, 16f, Modifier.align(Alignment.TopCenter).padding(top = 366.dp), alpha = 0.8f
    )
    Row(Modifier.align(Alignment.TopCenter).padding(top = 408.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        buttons.forEachIndexed { i, b -> PageDial(null, b, foot == i, tight = true) }
    }
    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
        SheetHint("\u25C0 \u25B6", "Choose")
        if (foot < 0) SheetHint("\u25BC", "More")
        SheetHint("OK", if (foot < 0) (if (at == 0) "Keep it" else "Put it here") else if (sure) "Put back" else "Do it")
        SheetHint("Back", "Close")
    }
}
