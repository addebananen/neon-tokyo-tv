package com.lumera.app.launcher

import com.lumera.app.os.osTv

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsBackupServer

/** When the settings last went to a phone, for System's row. */
internal const val BACKUP_PREFS = "neon_os_backup"

/**
 * Neon Tokyo OS: Settings › System › Back up & restore. A QR code for the phone, whose page
 * downloads the box's settings as one file or sends one back ([OsBackupServer]); what the phone did
 * is said here. After a restore the box starts again, so every part of it reads the settings back.
 * Laid over Settings, which steps its list away while this shows.
 */
@Composable
internal fun OsBackupSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { OsBackupServer.Manager() }
    var url by remember { mutableStateOf<String?>(null) }
    var qr by remember { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    var restored by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        Log.i("OsBackup", "open")
        val info = manager.start(context.applicationContext) { e ->
            when (e) {
                is OsBackupServer.Event.Saved -> {
                    said = "Backup sent to your phone"
                    context.getSharedPreferences(BACKUP_PREFS, android.content.Context.MODE_PRIVATE).edit().putLong("at", System.currentTimeMillis()).apply()
                }
                is OsBackupServer.Event.Restored -> { said = "Restored ${e.count} settings. Starting again…"; restored = true }
            }
        }
        if (info == null) failed = true
        else {
            url = info.url
            qr = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.ui.profiles.qrCode(info.url) }?.asImageBitmap()
            Log.i("OsBackup", "ready")
        }
    }
    DisposableEffect(Unit) { onDispose { manager.stop() } }
    LaunchedEffect(restored) {
        if (!restored) return@LaunchedEffect
        // (whether the sheet is still open then or not: Back in those seconds left the box running
        // on the old settings, writing them over the ones just put back)
        val app = context.applicationContext
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ startAgain(app) }, 2_500)
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
            onDispose { }
        }
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(if (OsAccess.still) 220 else 420, easing = FastOutSlowInEasing)) }
        Row(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = rise.value
                    if (!OsAccess.still) translationY = (1f - rise.value) * 14.dp.toPx()
                }
                .padding(start = Side, end = Side, top = 44.dp, bottom = 24.dp)
        ) {
            // The code, large where Settings draws the row in focus
            Box(Modifier.weight(0.4f).fillMaxHeight()) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(
                    Modifier.size(232.dp).background(Color.White, RoundedCornerShape(28.dp)).padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    qr?.let { Image(it, contentDescription = "QR code", modifier = Modifier.fillMaxSize()) }
                        ?: BasicText(
                            if (failed) "No network" else "Making the code",
                            style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Color(0xFF0A1222).copy(alpha = 0.6f))
                        )
                }
                Spacer(Modifier.height(18.dp))
                BasicText(
                    if (qr != null) "Scan with your phone, on the same Wi-Fi" else " ",
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = if (OsAccess.contrast) 0.85f else 0.6f)),
                    maxLines = 1
                )
            }
            // The keys at the foot on the left, as on every sheet (round 28)
            Row(Modifier.align(Alignment.BottomStart), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                SheetHint("OK", "Done")
                SheetHint("Back", "System")
            }
            }
            Spacer(Modifier.width(40.dp))
            // (on the keyline of the Settings page it was opened from, its title where Settings'
            // title stood: round 33 found it 18 dp left of it)
            Column(Modifier.weight(0.6f).fillMaxHeight().padding(start = 18.dp)) {
                BasicText(
                    "Back up & restore",
                    style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 30.sp, color = Color.White)
                )
                Spacer(Modifier.height(18.dp))
                val line = TextStyle(fontFamily = OutfitFamily, fontSize = 16.sp, color = Color.White.copy(alpha = if (OsAccess.contrast) 0.92f else 0.78f), lineHeight = 23.sp)
                BasicText((if (com.lumera.app.os.NeonOs.lite) "Download keeps this TV’s settings on the phone as one file: the looks, Home, clock faces, sounds and accessibility." else "Download keeps this box’s settings on the phone as one file: the looks, Home, clock faces, sounds, games and accessibility."), style = line)
                Spacer(Modifier.height(10.dp))
                BasicText(if (com.lumera.app.os.NeonOs.lite) "Restore sends a file back. Neon Tokyo starts again after it." else "Restore sends a file back. The box starts again after it.", style = line)
                Spacer(Modifier.height(10.dp))
                BasicText(
                    "Passwords and links to services are never in the file.",
                    style = line.copy(color = Color.White.copy(alpha = if (OsAccess.contrast) 0.8f else 0.55f), fontSize = 14.sp)
                )
                Spacer(Modifier.height(22.dp))
                // Where the phone is: the address for a phone without a camera, and what it has done
                BackupStatus(
                    said = said,
                    waiting = url != null && said == null,
                    text = said ?: when {
                        failed -> osTv("The box has no network: connect it first")
                        url == null -> "Starting"
                        else -> "Waiting for your phone"
                    }
                )
                if (url != null && said == null) {
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        "Or open ${url!!.removePrefix("http://")} in your phone’s browser",
                        style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Color.White.copy(alpha = if (OsAccess.contrast) 0.8f else 0.55f)),
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(26.dp))
                val done = remember { FocusRequester() }
                var landed by remember { mutableStateOf(false) }
                FocusOnceShown(done) { landed }
                // A button, not a row: a row with a tick read as a choice made (round 27)
                DonePill(Modifier.focusRequester(done), onFocus = { landed = true; Log.i("OsBackup", "in focus done") }, onClick = onClose)
            }
        }
    }
}

/** The sheet's one button: a capsule of glass at rest, the white plate with dark words in focus. */
@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@Composable
private fun DonePill(modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by androidx.compose.animation.core.animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "BackupDone")
    androidx.tv.material3.Surface(
        onClick = onClick,
        modifier = modifier
            // (a panel's Done in size: round 35 found three Done buttons of three sizes)
            .height(36.dp)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() },
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = if (OsAccess.contrast) 0.22f else 0.12f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF0A1222)
        )
    ) {
        // (the one Done size, the panels' and sheets': 36 dp, 20 dp in, 13 sp; round 48 measured it larger)
        Box(Modifier.fillMaxHeight().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
            BasicText(
                "Done",
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = androidx.compose.ui.graphics.lerp(Color.White, Color(0xFF0A1222), lit))
            )
        }
    }
}

/** The sheet's state line: a dot that breathes while the box waits for the phone, a tick once it has acted. */
@Composable
private fun BackupStatus(said: String?, waiting: Boolean, text: String) {
    val breath = if (waiting && !OsAccess.still) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "BackupWait")
        t.animateFloat(
            0.35f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse),
            label = "BackupDot"
        )
    } else null
    val lit = Color(0xFF9FE3FF)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (said != null) {
            NeonGlyph(Glyph.Check, lit, Modifier.size(18.dp), plain = true)
            Spacer(Modifier.width(10.dp))
        } else if (waiting) {
            Box(
                Modifier
                    .size(9.dp)
                    .graphicsLayer { alpha = breath?.value ?: 1f }
                    .background(lit, androidx.compose.foundation.shape.CircleShape)
            )
            Spacer(Modifier.width(12.dp))
        }
        BasicText(
            text,
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 17.sp, color = if (said != null) lit else Color.White.copy(alpha = 0.72f))
        )
    }
}

/** The box's app starts again (after a restore), so everything reads the settings put back. */
private fun startAgain(context: Context) {
    Log.i("OsBackup", "starting again")
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    runCatching {
        val pending = PendingIntent.getActivity(context, 0x0B4C, home, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT)
        context.getSystemService(AlarmManager::class.java)?.set(AlarmManager.RTC, System.currentTimeMillis() + 700, pending)
    }
    android.os.Process.killProcess(android.os.Process.myPid())
}
