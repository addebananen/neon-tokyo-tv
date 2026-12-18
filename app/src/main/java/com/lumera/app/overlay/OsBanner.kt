package com.lumera.app.overlay

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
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
internal data class BannerNote(val glyph: Glyph, val title: String, val detail: String, val battery: Int? = null)

internal object OsBanners {
    /** How long a banner stays before it goes by itself. */
    const val SHOW_MS = 3_400L

    /** A banner is in the top right corner: Home's buttons there step back for it (as for the Control Center). */
    var over by mutableStateOf(false)

    fun glyphOf(kind: BtKind): Glyph = when (kind) {
        BtKind.Earbuds -> Glyph.Earbuds
        BtKind.Headphones -> Glyph.Headphones
        BtKind.Speaker -> Glyph.Speaker
        BtKind.Other -> Glyph.Bluetooth
    }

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
 * The banner: a capsule of dark glass at the top right, the device's sign in a disc, its name and
 * what happened, the battery where it is known. It drops in on a spring and lifts away.
 */
@Composable
internal fun OsBannerUi(note: BannerNote, shown: Boolean) {
    val enter by animateFloatAsState(
        if (shown) 1f else 0f,
        if (shown) spring(dampingRatio = 0.78f, stiffness = 360f) else tween(220),
        label = "banner"
    )
    val shape = RoundedCornerShape(30.dp)
    // Room round it for its shadow (the window is only as tall as what it holds)
    Box(Modifier.padding(top = 26.dp, end = 55.dp, bottom = 26.dp, start = 26.dp)) {
        Row(
            Modifier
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
                .background(Brush.verticalGradient(listOf(Color(0xF51C2A44), Color(0xF50D1526))))
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.05f))), shape)
                .padding(start = 9.dp, end = 24.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.2f), Color.White.copy(alpha = 0.08f)))),
                contentAlignment = Alignment.Center
            ) {
                NeonGlyph(note.glyph, Color.White, Modifier.size(21.dp), plain = true)
            }
            Spacer(Modifier.width(13.dp))
            Column {
                BasicText(
                    note.title,
                    style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.5.sp, color = Color.White),
                    maxLines = 1
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        note.detail,
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 12.5.sp, color = Color.White.copy(alpha = 0.62f))
                    )
                    note.battery?.let { level ->
                        Spacer(Modifier.width(10.dp))
                        Battery(level)
                        Spacer(Modifier.width(5.dp))
                        BasicText(
                            "$level%",
                            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 12.5.sp, color = Color.White.copy(alpha = 0.62f))
                        )
                    }
                }
            }
        }
    }
}

/** A small battery: an outline, a nub, and how full it is (amber at 20% and under). */
@Composable
private fun Battery(level: Int) {
    Canvas(Modifier.size(width = 20.dp, height = 10.dp)) {
        val stroke = 1.2.dp.toPx()
        val body = Size(size.width - 2.5.dp.toPx(), size.height)
        drawRoundRect(Color.White.copy(alpha = 0.55f), topLeft = Offset(stroke / 2, stroke / 2), size = Size(body.width - stroke, body.height - stroke), cornerRadius = CornerRadius(2.5.dp.toPx()), style = Stroke(stroke))
        drawRoundRect(Color.White.copy(alpha = 0.55f), topLeft = Offset(body.width + 0.6.dp.toPx(), size.height * 0.3f), size = Size(1.6.dp.toPx(), size.height * 0.4f), cornerRadius = CornerRadius(1.dp.toPx()))
        val inset = 2.2.dp.toPx()
        val w = (body.width - inset * 2) * (level.coerceIn(0, 100) / 100f)
        drawRoundRect(
            if (level <= 20) Color(0xFFFFB547) else Color(0xFF5CF29A),
            topLeft = Offset(inset, inset),
            size = Size(w, body.height - inset * 2),
            cornerRadius = CornerRadius(1.5.dp.toPx())
        )
    }
}
