package com.lumera.app.overlay

import com.lumera.app.os.osTv

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.control.BtBattery
import com.lumera.app.launcher.BtKind
import com.lumera.app.launcher.BtRules
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.NeonGlyph
import com.lumera.app.launcher.OutfitFamily

/** Neon Tokyo OS: what a banner says, as Apple TV says it when AirPods connect. */
internal data class BannerNote(
    val glyph: Glyph,
    val title: String,
    val detail: String,
    val battery: Int? = null,
    /** What was kept, small (a capture or a clip): shown in place of the sign's disc. */
    val thumb: androidx.compose.ui.graphics.ImageBitmap? = null,
    /** Another app's notification: that app's icon, in the disc in place of the sign. */
    val icon: androidx.compose.ui.graphics.ImageBitmap? = null,
    /** ...and that app's name, small over the title (critic h1: the icon alone did not say whose). */
    val app: String? = null,
    /** A film or a video a phone handed over: its picture and its own layout ([title] whose it is, [detail] what). */
    val handed: Handed? = null
)

internal object OsBanners {
    /** How long a banner stays before it goes by itself. */
    const val SHOW_MS = 3_400L

    /** Another app's notification has words to read: it stays a little longer. */
    const val APP_MS = 5_000L

    /** The CI's slow emulator takes seconds to draw a 4K window: it asks for app banners to stay (0: as on the box). */
    @Volatile var testHoldMs = 0L

    /** The banner last drawn all the way in: its hold starts then. */
    val drawn = kotlinx.coroutines.flow.MutableStateFlow<BannerNote?>(null)

    /** A banner is in the top right corner: Home's buttons there step back for it (as for the Control Center). */
    var over by mutableStateOf(false)

    fun glyphOf(kind: BtKind): Glyph = when (kind) {
        BtKind.Earbuds -> Glyph.Earbuds
        BtKind.Headphones -> Glyph.Headphones
        BtKind.Speaker -> Glyph.Speaker
        BtKind.Other -> Glyph.Bluetooth
    }

    /** [pkg]'s own icon, small, for its notifications' banners and rows; null when it has none. */
    // (kept once drawn: a notice brought back by Undo is a new row, and showed a bell until the
    // icon was read again on the slow emulator: critic h7)
    private val icons = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(32)

    /** [pkg]'s icon if it has been drawn already, at once (no question to the system). */
    fun knownIcon(pkg: String): androidx.compose.ui.graphics.ImageBitmap? = icons.get(pkg)

    fun appIcon(context: Context, pkg: String): androidx.compose.ui.graphics.ImageBitmap? = icons.get(pkg) ?: drawIcon(context, pkg)?.also { icons.put(pkg, it) }

    private fun drawIcon(context: Context, pkg: String): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
        val d = context.packageManager.getApplicationIcon(pkg)
        val px = (40 * context.resources.displayMetrics.density).toInt().coerceIn(48, 192)
        val b = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        d.setBounds(0, 0, px, px)
        d.draw(c)
        b.asImageBitmap()
    }.getOrNull()

    /** The note for a sound device that just came or went; its battery where it says. */
    @SuppressLint("MissingPermission")
    fun bluetooth(context: Context, device: BluetoothDevice, connected: Boolean): BannerNote {
        val name = runCatching { (if (android.os.Build.VERSION.SDK_INT >= 30) device.alias else null) ?: device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Bluetooth device"
        val kind = runCatching {
            val c = device.bluetoothClass
            BtRules.kindOf(name, c?.deviceClass ?: 0, c?.majorDeviceClass ?: 0)
        }.getOrDefault(BtRules.previewKind(name))
        val battery = if (connected) BtBattery.of(context, device.address) else null
        return BannerNote(glyphOf(kind), name, if (connected) "Connected" else "Disconnected", battery)
    }
}

/**
 * The banner: a capsule of dark glass at the top right, the device's sign in a disc ringed by its
 * battery (where it is known), its name and what happened. It drops in on a spring and lifts away.
 */
@Composable
internal fun OsBannerUi(note: BannerNote, shown: Boolean) {
    val enter by animateFloatAsState(
        if (shown) 1f else 0f,
        if (shown) spring(dampingRatio = 0.78f, stiffness = 360f) else tween(220),
        label = "banner"
    )
    // (another app's notice: the rounded card its row in the notices is, not the box's capsule:
    // critic h4 saw one notice in two shapes)
    val appCard = note.app?.takeIf { it.isNotBlank() && it != note.title } != null
    // (h5: the card's corner and icon as its row's in the notices: 24 dp corners, a smaller disc;
    // its fill stays the dark glass, as it floats over any picture, bright or not)
    val card = appCard || note.handed != null
    val shape = RoundedCornerShape(if (card) 24.dp else 30.dp)
    // Says once per showing when it has really been drawn all the way in (the CI waits for it:
    // run 50379615568 shot three banners before the slow emulator had drawn them)
    val told = androidx.compose.runtime.remember(shown, note) { booleanArrayOf(false) }
    // Room round it for its shadow (the window is only as tall as what it holds)
    Box(Modifier.padding(top = 26.dp, end = 55.dp, bottom = 26.dp, start = 26.dp)) {
        Row(
            Modifier
                .drawBehind {
                    if (shown && !told[0] && enter > 0.98f) {
                        told[0] = true
                        OsBanners.drawn.value = note
                        android.util.Log.i("OsBanner", "drawn ${note.title}")
                    }
                }
                .graphicsLayer {
                    alpha = enter.coerceIn(0f, 1f)
                    translationY = (1f - enter) * -22.dp.toPx()
                    val s = 0.94f + 0.06f * enter
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(1f, 0f)
                }
                .shadow(20.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xE0233452), Color(0xE0121D33))))
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.05f))), shape)
                .padding(start = if (card) 10.dp else 7.dp, end = 24.dp, top = if (card) 10.dp else 7.dp, bottom = if (card) 10.dp else 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (note.handed != null) { HandedUi(note.handed); return@Row }
            // The device's sign in a disc; its battery is drawn by the words, as a cell, the one way
            // the box draws a battery (round 22: a ring here, a cell on the Games cards)
            // (a capture or a clip: the picture itself, small, in a rounded frame that follows the
            // capsule's curve, a clip's play mark on it: round 49 read a plain picture sign)
            if (note.thumb != null) Box(
                Modifier
                    .height(46.dp)
                    .width(82.dp)
                    .clip(RoundedCornerShape(topStart = 23.dp, bottomStart = 23.dp, topEnd = 9.dp, bottomEnd = 9.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(topStart = 23.dp, bottomStart = 23.dp, topEnd = 9.dp, bottomEnd = 9.dp)),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.Image(
                    note.thumb, null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                if (note.glyph == Glyph.Replay) Box(
                    Modifier.size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    NeonGlyph(Glyph.Play, Color.White, Modifier.size(11.dp), plain = true)
                }
            } else Box(Modifier.size(if (appCard) 38.dp else 46.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(if (appCard) 34.dp else 38.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.2f), Color.White.copy(alpha = 0.08f)))),
                    contentAlignment = Alignment.Center
                ) {
                    // (another app's notification: its own icon fills the disc)
                    if (note.icon != null) androidx.compose.foundation.Image(
                        note.icon, null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    ) else NeonGlyph(note.glyph, Color.White, Modifier.size(19.dp), plain = true)
                }
            }
            Spacer(Modifier.width(if (appCard) 12.dp else 13.dp))
            // (an app's words may run long: the banner stops growing at a width and its body takes
            // a second line, as tvOS's do)
            Column(Modifier.widthIn(max = 330.dp)) {
                note.app?.takeIf { it.isNotBlank() && it != note.title }?.let {
                    BasicText(
                        // ("Shell · now", as its row in the notices writes "Shell · 2 min ago")
                        "$it \u00b7 now",
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.58f)),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                BasicText(
                    if (note.app == null) osTv(note.title) else note.title,
                    style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.5.sp, color = Color.White),
                    maxLines = 1
                )
                // (the cell before its number, as on the Games cards and in the game bar: round 23)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val detail = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 12.5.sp, color = Color.White.copy(alpha = 0.66f))
                    BasicText(
                        (if (note.app == null) osTv(note.detail) else note.detail) + (if (note.battery != null) "  ·  " else ""), style = detail,
                        maxLines = if (note.app != null) 2 else 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    note.battery?.let { level ->
                        com.lumera.app.launcher.BatteryMark(level, charging = false)
                        Spacer(Modifier.width(6.dp))
                        BasicText("$level%", style = detail, maxLines = 1)
                    }
                }
            }
        }
    }
}
