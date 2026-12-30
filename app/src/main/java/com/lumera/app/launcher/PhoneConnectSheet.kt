package com.lumera.app.launcher

import com.lumera.app.os.osTv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.graphics.lerp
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
import com.lumera.app.remote_input.phone.PhoneRemote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Soft = Color.White.copy(alpha = 0.7f)
private val Faint = Color.White.copy(alpha = 0.5f)
// (the OS's cyan for "done" and "connected": a green stood outside the cyan and pink, round 53)
private val Good = Color(0xFF39C4FF)
private val Cyan = Color(0xFF39C4FF)

/**
 * Neon Tokyo OS: "Connect your phone". One code for everything the phone does with the box: the
 * remote with its touchpad, typing and talking, links from the share menu, "What should we
 * watch?". Scanned once, the page goes on the phone's Home Screen and the phone keeps the box:
 * nothing to install. Beside it, the two things a phone does without the code: screen sharing and
 * YouTube's Cast, both built into the box. The four-digit code works while this is open.
 */
@Composable
internal fun PhoneConnectSheet(onClose: () -> Unit, onWatch: () -> Unit = {}) {
    val context = LocalContext.current
    var url by remember { mutableStateOf<String?>(null) }
    var offline by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    val phones by PhoneRemote.phones.collectAsState()
    val startPhones = remember { PhoneRemote.phones.value }
    val joined = phones > startPhones
    val name = remember { com.lumera.app.os.share.ScreenShare.name(context) }
    var sharing by remember { mutableStateOf(com.lumera.app.os.share.ScreenShare.isOn(context)) }
    var ytCast by remember { mutableStateOf(com.lumera.app.youtube.YtCast.isOn(context)) }
    // (live: the hub says what a phone is doing with the box right now, not only what it could do)
    val ytPhone by com.lumera.app.youtube.YtCast.phone.collectAsState()
    val shareFlow = remember { com.lumera.app.os.share.ScreenShare.engine?.state ?: kotlinx.coroutines.flow.MutableStateFlow<com.lumera.app.os.share.ScreenShare.State>(com.lumera.app.os.share.ScreenShare.State.Off) }
    val shareNow by shareFlow.collectAsState()

    DisposableEffect(Unit) {
        // (asked for, so on: the code is no use with the remote off)
        if (!PhoneRemote.isOn(context)) PhoneRemote.setOn(context, true)
        pin = PhoneRemote.openPairing()
        android.util.Log.i("PhoneConnect", "open")
        onDispose { PhoneRemote.closePairing(); android.util.Log.i("PhoneConnect", "closed") }
    }
    LaunchedEffect(Unit) {
        PhoneRemote.ensureRunning()
        // (the page's server may still be finding its port)
        repeat(24) {
            val address = withContext(Dispatchers.IO) { PhoneRemote.pairUrl(context) }
            if (address != null && PhoneRemote.port > 0) { url = address; return@LaunchedEffect }
            delay(250)
        }
        offline = true
    }
    val qr = remember(url) { url?.let { com.lumera.app.ui.profiles.qrCode(it, 420) } }
    LaunchedEffect(qr != null, joined) {
        if (qr != null) { withFrameNanos { }; android.util.Log.i("PhoneConnect", "drawn" + if (joined) ", a phone joined" else "") }
    }

    VeilsHome()
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        // (the focus starts on the first thing the sheet offers; Back closes it, as every OS sheet
        // with something to choose)
        val first = remember { FocusRequester() }
        var inFocus by remember { mutableStateOf(false) }
        FocusOnceShown(first) { inFocus }
        val view = androidx.compose.ui.platform.LocalView.current
        val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
        DisposableEffect(view) {
            val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            blurBehind(window, blur)
            onDispose { }
        }
        Box(
            Modifier.fillMaxSize().drawBehind {
                val more = if (com.lumera.app.os.OsAccess.contrast) 0.2f else 0f
                val night = Color(0xFF050A1A)
                drawRect(
                    Brush.horizontalGradient(
                        0f to night.copy(alpha = 0.52f + more),
                        0.06f to night.copy(alpha = 0.64f + more),
                        0.5f to night.copy(alpha = 0.66f + more),
                        0.94f to night.copy(alpha = 0.6f + more),
                        1f to night.copy(alpha = 0.46f + more)
                    )
                )
            }
        ) {
            Column(Modifier.fillMaxSize().padding(start = Side, end = Side, top = 40.dp, bottom = 24.dp)) {
                OsSheetTitle("Connect your phone")
                Spacer(Modifier.height(6.dp))
                BasicText(
                    osTv("One code, once. Then the phone is the remote and the keyboard, and keeps this box on its Home Screen. Nothing to install."),
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft)
                )
                Spacer(Modifier.height(24.dp))
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    // (the same column, code and gap as "What should we watch?", its sibling, round 52)
                    Column(Modifier.width(400.dp).fillMaxHeight()) {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                Modifier.size(148.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (qr != null) Image(qr.asImageBitmap(), "Code for the phone", modifier = Modifier.fillMaxSize())
                                else if (!offline) LookingDot()
                            }
                            Spacer(Modifier.width(20.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                ConnectStep(1, "Scan the code with\u00A0your\u00A0camera", done = joined)
                                ConnectStep(2, "On an iPhone: Share\u00A0› Add\u00A0to\u00A0Home\u00A0Screen")
                                ConnectStep(3, "Swipe, tap, type or talk")
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        BasicText("OR TYPE ON THE PHONE", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Faint))
                        Spacer(Modifier.height(4.dp))
                        // (the box's name when it answers to one, neontokyo.local: nothing to read off the TV)
                        val byName = if (url != null) PhoneRemote.nameAddress() else null
                        Row(verticalAlignment = Alignment.Bottom) {
                            BasicText(
                                when {
                                    offline -> osTv("Connect the box to your network first")
                                    byName != null -> byName
                                    url != null -> url!!.substringBefore("/#").removePrefix("http://")
                                    else -> "Starting…"
                                },
                                style = TextStyle(fontFamily = OutfitFamily, fontSize = 20.sp, color = Color.White)
                            )
                            if (url != null && pin.isNotEmpty()) {
                                Spacer(Modifier.width(14.dp))
                                BasicText("code", style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Faint))
                                Spacer(Modifier.width(6.dp))
                                BasicText(pin, style = TextStyle(fontFamily = OutfitFamily, fontSize = 20.sp, letterSpacing = 3.sp, color = Cyan))
                            }
                        }
                        if (byName != null) {
                            Spacer(Modifier.height(2.dp))
                            BasicText("or " + url!!.substringBefore("/#").removePrefix("http://"), style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Faint))
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(if (phones > 0) Good else Color.White.copy(alpha = 0.25f), CircleShape))
                            Spacer(Modifier.width(10.dp))
                            BasicText(
                                when {
                                    joined -> "Connected. Your phone is the remote now"
                                    phones == 1 -> "A phone has the remote open"
                                    phones > 1 -> "$phones phones have the remote open"
                                    else -> "No phone connected yet"
                                },
                                style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = if (joined) Good else Soft)
                            )
                        }
                        // (the way out at the foot of this column: run 285's right column ran past
                        // the screen's foot with a Done under it, and YouTube's row was never seen)
                        Spacer(Modifier.weight(1f))
                        SheetHint("Back", "Close")
                    }
                    Spacer(Modifier.width(44.dp))
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BasicText("WITH THE CODE", style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, letterSpacing = 1.6.sp, color = Faint))
                        Can(Glyph.Phone, "Remote, keyboard and voice", "The keyboard opens by itself when the TV asks for text")
                        Can(Glyph.Search, "Search and links", "Or share or paste any link: it opens here")
                        Can(Glyph.Match, "What should we watch?", "Swipe films together until you all match", act = "Start", focus = first, onFocus = { inFocus = it }) {
                            android.util.Log.i("PhoneConnect", "what should we watch")
                            onWatch()
                        }
                        Spacer(Modifier.height(6.dp))
                        BasicText("NO CODE NEEDED", style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, letterSpacing = 1.6.sp, color = Faint))
                        // The TCL edition: Google TV's own Chromecast takes the phone's Cast, so the
                        // box's own receivers (screen sharing, YouTube's DIAL) are the SK3's alone
                        if (com.lumera.app.os.NeonOs.lite) {
                            Can(Glyph.YouTube, "Cast from your phone", "YouTube, Spotify and more: Cast in the app, then this TV")
                        } else {
                        Can(
                            Glyph.AirPlay, "Share your screen",
                            when {
                                !sharing -> "Built in: nothing to install on the phone"
                                shareNow is com.lumera.app.os.share.ScreenShare.State.Mirroring -> "A phone\u2019s screen is on the TV now"
                                shareNow is com.lumera.app.os.share.ScreenShare.State.Music || shareNow is com.lumera.app.os.share.ScreenShare.State.Video -> "A phone is playing on the TV now"
                                // (the box's name left out: after it the line ran past its row, round 53)
                                else -> "Screen Mirroring or Smart View"
                            },
                            dim = !sharing, act = if (sharing) "Show how" else "Turn on"
                        ) {
                            if (!sharing) {
                                com.lumera.app.os.share.ScreenShare.setOn(context, true); sharing = true
                                android.util.Log.i("PhoneConnect", "screen sharing on")
                            } else {
                                android.util.Log.i("PhoneConnect", "screen sharing page")
                                runCatching { context.startActivity(android.content.Intent(context, ScreenShareActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }
                        }
                        Can(
                            Glyph.YouTube, "YouTube from the phone",
                            when {
                                !ytCast -> osTv("The YouTube app finds the box under Cast")
                                ytPhone != null -> "$ytPhone"
                                else -> "Cast in the YouTube app, then $name"
                            },
                            dim = !ytCast, act = if (ytCast) "TV code" else "Turn on"
                        ) {
                            if (!ytCast) {
                                com.lumera.app.youtube.YtCast.setOn(context, true); ytCast = true
                                android.util.Log.i("PhoneConnect", "YouTube from phones on")
                            } else {
                                // (the code once per phone finds the box away from this Wi-Fi too)
                                android.util.Log.i("PhoneConnect", "YouTube TV code")
                                runCatching {
                                    context.startActivity(
                                        android.content.Intent(context, com.lumera.app.youtube.YouTubeActivity::class.java).putExtra("linkphone", true)
                                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                    )
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectStep(n: Int, text: String, done: Boolean = false) {
    if (!done) {
        OsStep(n, text)
        return
    }
    // Done: the same step, its badge a tick in the green of a phone that joined
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(24.dp).background(Good.copy(alpha = 0.3f), CircleShape).border(1.dp, Good.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
            BasicText("✓", style = TextStyle(fontFamily = OutfitFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, fontSize = 12.sp, color = Color.White))
        }
        Spacer(Modifier.width(12.dp))
        BasicText(text, style = OsType.stepText, modifier = Modifier.padding(top = 2.dp))
    }
}

/**
 * One thing the phone does: its glyph, its name, how. With [act] the row is a button (its word at
 * the end, lit as the focus comes), else a plain card.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Can(
    glyph: Glyph, title: String, how: String, dim: Boolean = false, act: String? = null,
    focus: FocusRequester? = null, onFocus: (Boolean) -> Unit = {}, onClick: () -> Unit = {}
) {
    val shape = RoundedCornerShape(14.dp)
    if (act == null) {
        // (what the phone can do, said, not offered: no pane, so it never reads as a button, round 52)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) { CanFace(glyph, title, how, dim, null, 0f) }
        return
    }
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "CanLit")
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        Row(
            Modifier.fillMaxWidth().btPane(shape, { lit }, rest = 0.07f).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) { CanFace(glyph, title, how, dim, act, lit) }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.CanFace(glyph: Glyph, title: String, how: String, dim: Boolean, act: String?, lit: Float) {
    val ink = lerp(Color.White, Color(0xFF0A1222), lit)
    NeonGlyph(glyph, { lerp(Color.White.copy(alpha = if (dim) 0.45f else 0.92f), Color(0xFF0A1222), lit) }, Modifier.size(26.dp), plain = true)
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
        BasicText(title, style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = ink.copy(alpha = if (dim && lit < 0.5f) 0.6f else 1f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        BasicText(how, style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = ink.copy(alpha = 0.6f), lineHeight = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (act != null) {
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.background(lerp(Color.White.copy(alpha = 0.12f), Color(0xFF0A1222), lit), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp)
        ) { BasicText(act, style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White)) }
    }
}
