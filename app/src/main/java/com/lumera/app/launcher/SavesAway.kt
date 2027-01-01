package com.lumera.app.launcher

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumera.app.os.GameDropServer
import com.lumera.app.os.RetroBags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Soft = Color.White.copy(alpha = 0.72f)
private val Faint = Color.White.copy(alpha = 0.56f)

/**
 * Neon Tokyo OS: every classic save on a phone as well ([RetroBags]). The code opens the page where
 * they are taken as one file and put back from one; here stands what there is, when it was last
 * taken, and what the phone is doing with it now. From a game's Options.
 */
@Composable
internal fun SavesSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    var address by remember { mutableStateOf<String?>(null) }
    var noNetwork by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<RetroBags.State?>(null) }
    var read by remember { mutableStateOf(false) }
    val listener = remember {
        object : GameDropServer.Listener {
            override fun onOpened() { opened = true }
            override fun onChanged(files: List<GameDropServer.Arrival>) {}
            override fun onSaves(words: String) { said = words; if (words.isNotEmpty()) { tick++; android.util.Log.i("RetroBags", "sheet: $words") } }
        }
    }
    LaunchedEffect(Unit) {
        val started = withContext(Dispatchers.IO) { com.lumera.app.os.GameDropPage.open(context, listener) }
        if (started == null) noNetwork = true else { address = "$started#saves"; android.util.Log.i("RetroBags", "open $started") }
    }
    LaunchedEffect(tick) {
        state = withContext(Dispatchers.IO) { runCatching { RetroBags.state(context) }.getOrNull() }
        read = true
        android.util.Log.i("RetroBags", "here: ${state?.sum}")
    }
    DisposableEffect(Unit) { onDispose { com.lumera.app.os.GameDropPage.closed() } }
    val qr = remember(address) { address?.let { com.lumera.app.ui.profiles.qrCode(it, 360) } }
    val busy = said == ""
    val waits = com.lumera.app.os.rememberOsWait(!read || busy)

    VeilsHome()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)) {
        val doneButton = remember { FocusRequester() }
        var inFocus by remember { mutableStateOf(false) }
        FocusOnceShown(doneButton) { inFocus }
        val view = androidx.compose.ui.platform.LocalView.current
        val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
        DisposableEffect(view) {
            val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            blurBehind(window, blur)
            onDispose { }
        }
        // (the box stays awake while the phone has them)
        DisposableEffect(busy) { view.keepScreenOn = busy; onDispose { view.keepScreenOn = false } }
        val rise = rememberSheetRise()
        Box(Modifier.fillMaxSize().drawBehind { sheetNight(rise.value) }) {
            Column(Modifier.fillMaxSize().sheetWords(rise).padding(start = Side, end = Side, top = 40.dp, bottom = 32.dp)) {
                BasicText("Your saves, on your phone too", style = TextStyle(fontFamily = OutfitFamily, fontSize = 28.sp, color = Color.White))
                Spacer(Modifier.height(6.dp))
                BasicText("Every classic game\u2019s saves as one file, GameCube and Wii too. Should the box break or start over, they come back from it.", style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft))
                Spacer(Modifier.height(34.dp))
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Row(Modifier.width(440.dp), verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(176.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(12.dp), contentAlignment = Alignment.Center) {
                            if (qr != null) Image(qr.asImageBitmap(), "Code for the page", modifier = Modifier.fillMaxSize()) else if (!noNetwork) LookingDot()
                        }
                        Spacer(Modifier.width(24.dp))
                        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            OsStep(1, "Scan the code with your phone")
                            OsStep(2, "Keep a copy there")
                            OsStep(3, "Put it back the same way, any day. Nothing here is written over")
                        }
                    }
                    Spacer(Modifier.width(52.dp))
                    Column(Modifier.weight(1f).padding(top = 4.dp)) {
                        BasicText("ON THE BOX NOW", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Faint))
                        Spacer(Modifier.height(8.dp))
                        val s = state
                        BasicText(
                            when {
                                !read -> " "
                                s == null -> "The saves can\u2019t be read"
                                s.sum.games == 0 && s.sum.bytes == 0L -> "No saves yet"
                                else -> if (s.sum.games == 1) "1 game" else "${s.sum.games} games"
                            },
                            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 34.sp, color = Color.White)
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            when {
                                noNetwork -> "Connect the box to your network first"
                                s == null -> if (read) "The box needs its root access for them" else " "
                                else -> sizeSaid(s.sum.bytes) + " of saves \u00B7 " + when {
                                    s.taken == 0L -> "no copy on a phone yet"
                                    s.newer -> "copied ${momentSaid(s.taken)}, newer since"
                                    else -> "copied ${momentSaid(s.taken)}, nothing newer"
                                }
                            },
                            style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft)
                        )
                        Spacer(Modifier.height(26.dp))
                        // (three lines' room kept for it, as long as what came of a file can be: nothing moves as the phone begins)
                        Box(Modifier.height(64.dp), contentAlignment = Alignment.TopStart) {
                            Crossfade(if (busy && waits) "At it with your phone" else said.orEmpty().ifEmpty { if (opened && !busy) "The page is open on your phone" else "" }, animationSpec = tween(220), label = "SavesSaid") { w ->
                                if (w.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (busy) { LookingDot(); Spacer(Modifier.width(10.dp)) }
                                    BasicText(w, style = TextStyle(fontFamily = OutfitFamily, fontSize = 16.sp, lineHeight = 21.sp, color = if (busy) Soft else OsChosen), maxLines = 3)
                                }
                            }
                        }
                        if (address != null) {
                            Spacer(Modifier.height(14.dp))
                            BasicText("ON A COMPUTER", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Faint))
                            Spacer(Modifier.height(4.dp))
                            BasicText(address!!.removePrefix("http://"), style = TextStyle(fontFamily = OutfitFamily, fontSize = 18.sp, color = Color.White))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.focusRequester(doneButton).onFocusChanged { inFocus = it.hasFocus }) { SheetButton("Done", primary = true) { onClose() } }
            }
        }
    }
}

private fun sizeSaid(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(java.util.Locale.ENGLISH, "%.1f GB", bytes / 1e9)
    bytes >= 1_000_000L -> "${bytes / 1_000_000L} MB"
    else -> "${maxOf(1L, bytes / 1000L)} KB"
}
