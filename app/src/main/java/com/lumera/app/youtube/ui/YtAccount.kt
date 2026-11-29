package com.lumera.app.youtube.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.lumera.app.ui.components.NeonType
import com.lumera.app.youtube.YtAccount
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtModel
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtScreen
import com.lumera.app.youtube.YtSettings
import com.lumera.app.youtube.SignInStep
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The account tab: who is signed in, and the YouTube mode's settings. */
@Composable
fun YtAccountScreen(model: YtModel, account: YtAccount?) {
    val context = LocalContext.current
    val settings = remember { YtSettings.get(context) }
    val scope = rememberCoroutineScope()
    // Settings are plain preferences; bumping this re-reads them on screen
    var rev by remember { mutableIntStateOf(0) }
    val accounts = remember(account, rev) { YtEngine.allAccounts() }

    LazyColumn(contentPadding = PaddingValues(start = 56.dp, end = 160.dp, top = 48.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("KONTO", style = NeonType.eyebrow(12.sp))
            Row(Modifier.padding(top = 10.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (account?.avatar != null) {
                    AsyncImage(account.avatar, null, Modifier.size(72.dp).clip(CircleShape).border(2.dp, Brush.linearGradient(listOf(Yt.Magenta, Yt.Cyan)), CircleShape))
                    Spacer(Modifier.width(20.dp))
                }
                Column {
                    Text(account?.name?.ifBlank { null } ?: "Inte inloggad", style = NeonType.headline(30.sp))
                    Text(account?.email?.ifBlank { null } ?: "Logga in för dina rekommendationer, prenumerationer och din musik", style = Yt.body(15.sp, Yt.Muted))
                }
            }
        }
        item {
            SettingRow(if (account == null) "Logga in med Google" else "Lägg till ett konto", "Med en kod på youtube.com/activate", accent = account == null) {
                model.push(YtScreen.SignIn)
            }
        }
        accounts.filter { !it.selected }.forEach { other ->
            item(key = "acc-${other.email}") {
                SettingRow("Byt till ${other.name}", other.email) {
                    scope.launch { YtEngine.switchAccount(other.email); model.resetAll(); rev++ }
                }
            }
        }
        if (account != null) item {
            SettingRow("Logga ut", account.email) { scope.launch { YtEngine.signOut(); model.resetAll(); rev++ } }
        }

        item { Group("SPONSORBLOCK") }
        item {
            ToggleRow("Hoppa över segment", "Sponsorer och liknande hoppas över automatiskt", settings.sponsorBlock.also { rev }) {
                settings.sponsorBlock = !settings.sponsorBlock; rev++
            }
        }
        YtSettings.CATEGORIES.forEach { (key, label) ->
            item(key = "sb-$key") {
                val on = key in settings.skipCategories.also { rev }
                ToggleRow(label, null, on, enabled = settings.sponsorBlock) {
                    settings.skipCategories = if (on) settings.skipCategories - key else settings.skipCategories + key
                    rev++
                }
            }
        }

        item { Group("UPPSPELNING") }
        item {
            val current = YtSettings.QUALITIES.firstOrNull { it.first == settings.maxHeight.also { rev } } ?: YtSettings.QUALITIES.first()
            SettingRow("Högsta kvalitet", current.second) {
                val i = YtSettings.QUALITIES.indexOf(current)
                settings.maxHeight = YtSettings.QUALITIES[(i + 1) % YtSettings.QUALITIES.size].first
                YtPlayback.applySettings(context)
                rev++
            }
        }
        item { ToggleRow("Spela nästa automatiskt", null, settings.autoplay.also { rev }) { settings.autoplay = !settings.autoplay; rev++ } }
        item { ToggleRow("Musik fortsätter i bakgrunden", "Även på Neon Home och i andra appar", settings.musicInBackground.also { rev }) { settings.musicInBackground = !settings.musicInBackground; rev++ } }
        item { ToggleRow("YouTube-rutorna på Neon Home öppnar Neon-läget", "Av: Googles egna YouTube- och YT Music-appar", settings.homeTilesOpenNeon.also { rev }) { settings.homeTilesOpenNeon = !settings.homeTilesOpenNeon; rev++ } }
        item {
            Text(
                "Motorn kommer från SmartTube (GPL-3.0) och uppdateras automatiskt. Premium gäller som vanligt: ingen reklam blockeras här.",
                style = Yt.body(12.sp, Yt.Muted), modifier = Modifier.padding(top = 24.dp)
            )
        }
    }
}

@Composable
private fun Group(text: String) {
    Text(text, style = NeonType.eyebrow(11.sp, Yt.Muted), modifier = Modifier.padding(top = 22.dp, bottom = 2.dp))
}

@Composable
fun SettingRow(title: String, subtitle: String?, accent: Boolean = false, enabled: Boolean = true, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "row")
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { val s = 1f + 0.015f * f; scaleX = s; scaleY = s; alpha = if (enabled) 1f else 0.45f }
            .clip(RoundedCornerShape(16.dp))
            .background(
                when {
                    focused -> Brush.horizontalGradient(listOf(Yt.Magenta.copy(alpha = 0.32f), Yt.Cyan.copy(alpha = 0.14f)))
                    accent -> Brush.horizontalGradient(listOf(Yt.Magenta.copy(alpha = 0.16f), Color.Transparent))
                    else -> Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.03f)))
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Yt.body(17.sp, Yt.Text, FontWeight.Medium))
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = Yt.body(13.sp, Yt.Muted), maxLines = 2)
        }
        trailing?.invoke()
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String?, on: Boolean, enabled: Boolean = true, onToggle: () -> Unit) {
    SettingRow(title, subtitle, enabled = enabled, trailing = { NeonSwitch(on) }, onClick = onToggle)
}

@Composable
private fun NeonSwitch(on: Boolean) {
    val t by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "sw")
    Box(
        Modifier
            .width(54.dp)
            .height(30.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(Brush.horizontalGradient(listOf(Yt.Magenta.copy(alpha = 0.25f + 0.75f * t), Yt.Cyan.copy(alpha = 0.15f + 0.6f * t))))
    ) {
        Box(
            Modifier
                .padding(4.dp)
                .size(22.dp)
                .graphicsLayer { translationX = 24.dp.toPx() * t }
                .background(Color.White, CircleShape)
        )
    }
}

/**
 * Signing in, the TV way: a code to type on youtube.com/activate from a phone or computer that is
 * already signed in. A fresh code comes by itself if the old one runs out.
 */
@Composable
fun YtSignInScreen(onDone: () -> Unit) {
    var code by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val url = "https://www.youtube.com/activate"
    val qr = remember { com.lumera.app.ui.profiles.qrCode(url, 420) }

    LaunchedEffect(attempt) {
        code = null; problem = null
        try {
            YtEngine.signInSteps().collect { step -> if (step is SignInStep.Code) code = step.code }
            YtEngine.refreshAccount()
            onDone()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = "Koden gick ut eller YouTube svarade inte. Hämtar en ny…"
            delay(2500)
            attempt++
        }
    }

    Box(Modifier.fillMaxSize()) {
        YtBackground()
        Row(Modifier.fillMaxSize().padding(horizontal = 96.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("LOGGA IN", style = NeonType.eyebrow(13.sp))
                Text("Ditt YouTube,\npå Neon Tokyo", style = NeonType.display(46.sp))
                Spacer(Modifier.height(24.dp))
                Step(1, "Öppna youtube.com/activate på mobilen eller datorn (eller skanna koden)")
                Step(2, "Skriv in koden här nedanför")
                Step(3, "Välj ditt Google-konto och tryck Tillåt")
                Spacer(Modifier.height(28.dp))
                AnimatedContent(code, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, label = "code") { c ->
                    if (c == null) NeonSpinner() else CodeTiles(c)
                }
                problem?.let { Text(it, style = Yt.body(14.sp, Yt.Sun), modifier = Modifier.padding(top = 16.dp)) }
            }
            if (qr != null) {
                Box(contentAlignment = Alignment.Center) {
                    Image(qr.asImageBitmap(), "youtube.com/activate", Modifier.size(260.dp).clip(RoundedCornerShape(22.dp)).border(3.dp, Brush.linearGradient(listOf(Yt.Magenta, Yt.Cyan)), RoundedCornerShape(22.dp)))
                    ScanLine(Modifier.size(260.dp))
                }
            }
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).background(Brush.linearGradient(listOf(Yt.Magenta, Yt.Red)), CircleShape), contentAlignment = Alignment.Center) {
            Text("$n", style = Yt.body(14.sp, Color.White, FontWeight.Bold))
        }
        Spacer(Modifier.width(14.dp))
        Text(text, style = Yt.body(17.sp, Yt.Text))
    }
}

/** The code, one neon tile per letter, dropping in one after the other. */
@Composable
private fun CodeTiles(code: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        // Google's codes are up to 11 characters (ABC-DEF-GHI): sized so all fit beside the QR
        code.forEachIndexed { i, ch ->
            val drop = remember(code) { Animatable(0f) }
            LaunchedEffect(code) { delay(i * 70L); drop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 300f)) }
            if (ch == '-' || ch == ' ') {
                Text("–", style = NeonType.display(30.sp, Yt.Cyan), modifier = Modifier.padding(horizontal = 2.dp).graphicsLayer { alpha = drop.value })
            } else {
                Box(
                    Modifier
                        .size(width = 38.dp, height = 54.dp)
                        .graphicsLayer { alpha = drop.value.coerceIn(0f, 1f); translationY = -30.dp.toPx() * (1 - drop.value) }
                        .clip(RoundedCornerShape(10.dp))
                        .background(Yt.Panel)
                        .border(1.5.dp, Brush.verticalGradient(listOf(Yt.Magenta, Yt.Cyan)), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(ch.toString(), style = NeonType.display(28.sp))
                }
            }
        }
    }
}

@Composable
private fun ScanLine(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "scan")
    val y by t.animateFloat(0.05f, 0.95f, infiniteRepeatable(tween(2200, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "y")
    Canvas(modifier.graphicsLayer()) {
        val yy = size.height * y
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Yt.Cyan.copy(alpha = 0.35f), Color.Transparent), yy - 24f, yy + 24f), Offset(0f, yy - 24f), androidx.compose.ui.geometry.Size(size.width, 48f))
    }
}

/**
 * A small now-playing pill over the tabs while music plays, so the music is one press away.
 */
@Composable
fun MiniPlayer(modifier: Modifier = Modifier, onOpen: (YtScreen) -> Unit) {
    val now by YtPlayback.state.collectAsState()
    val context = LocalContext.current
    val player = YtPlayback.playerOrNull
    var playing by remember(player) { mutableStateOf(player?.isPlaying == true) }
    DisposableEffect(player) {
        val l = object : Player.Listener { override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying } }
        player?.addListener(l)
        onDispose { player?.removeListener(l) }
    }
    val v = now.video
    AnimatedVisibility(v != null && now.music, modifier = modifier, enter = fadeIn() + slideInHorizontally { it / 2 }, exit = fadeOut()) {
        var focused by remember { mutableStateOf(false) }
        val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "mini")
        Row(
            Modifier
                .graphicsLayer { val s = 1f + 0.05f * f; scaleX = s; scaleY = s }
                .clip(RoundedCornerShape(36.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xF0160A2E), Color(0xF02A0F4F))))
                .border(1.5.dp, Brush.horizontalGradient(listOf(Yt.Magenta.copy(alpha = 0.4f + 0.6f * f), Yt.Cyan.copy(alpha = 0.3f + 0.6f * f))), RoundedCornerShape(36.dp))
                .onFocusChanged { focused = it.isFocused }
                .clickable(remember { MutableInteractionSource() }, indication = null) { onOpen(YtScreen.NowPlaying) }
                .padding(8.dp)
                .width(320.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage("https://i.ytimg.com/vi/${v?.id}/mqdefault.jpg", null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.size(48.dp).clip(CircleShape))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(now.title, style = Yt.body(14.sp, Yt.Text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(now.channel, style = Yt.body(12.sp, Yt.Muted), maxLines = 1)
            }
            QueueBadge(now.queued, Modifier.padding(end = 8.dp))
            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Yt.Text, modifier = Modifier.padding(end = 10.dp).size(26.dp))
        }
    }
}
