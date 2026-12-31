package com.lumera.app.jam

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsSounds

/**
 * Android's own question, once: may the bass mode hear the cable input (to Android a sound card's
 * input is a microphone). The OS says first, in its own look, what Android is about to ask and why
 * (a bare white "record audio?" over the panel looked like something had gone wrong); then the
 * question itself, which is Android's and the player's alone. On yes the bass starts.
 */
class JamAllowActivity : ComponentActivity() {
    private var onYes by mutableStateOf(true)
    private val give = JamPress()
    private var asking = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val look = intent?.getBooleanExtra(LOOK, false) == true
        if (!look && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            done(true)
            return
        }
        // (no status bar over it: Android's clock and battery stood on the OS's own sheet, round 17)
        NeonOs.fullScreen(this)
        setContent { Sheet() }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val ok = e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || e.keyCode == KeyEvent.KEYCODE_ENTER || e.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
        val mine = ok || e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT
        if (!mine) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_UP) { if (ok) give.release(); return true }
        if (e.repeatCount > 0 || asking) return true
        when {
            ok -> {
                give.press()
                OsSounds.play(OsSounds.Kind.Select)
                if (onYes) ask() else done(false)
            }
            e.keyCode == KeyEvent.KEYCODE_BACK -> { OsSounds.play(OsSounds.Kind.Back); done(false) }
            e.keyCode == KeyEvent.KEYCODE_DPAD_LEFT && !onYes -> { onYes = true; OsSounds.play(OsSounds.Kind.Move) }
            e.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && onYes -> { onYes = false; OsSounds.play(OsSounds.Kind.Move) }
            else -> OsSounds.play(OsSounds.Kind.Edge)
        }
        return true
    }

    private fun ask() {
        // (opened for its picture alone: nothing to ask)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { finish(); return }
        asking = true
        askedAt = SystemClock.uptimeMillis()
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    @Composable
    private fun Sheet() {
        val accent = accentOf(Jam.guitar)
        val name = if (Jam.guitar) "guitar" else "bass"
        val come = remember { Animatable(0f) }
        LaunchedEffect(Unit) { come.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF03060F).copy(alpha = 0.72f * come.value)) }, contentAlignment = Alignment.Center) {
            Column(
                Modifier.width(470.dp)
                    .graphicsLayer { alpha = come.value; val k = 0.96f + 0.04f * come.value; scaleX = k; scaleY = k }
                    .drawBehind {
                        val r = CornerRadius(28.dp.toPx())
                        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF18223F), Color(0xFF0B1226))), cornerRadius = r)
                        drawRoundRect(Color.White.copy(alpha = 0.16f), cornerRadius = r, style = Stroke(1.dp.toPx()))
                    }.padding(horizontal = 30.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.size(72.dp).drawBehind { drawCircle(accent.copy(alpha = 0.16f)); drawCircle(accent, style = Stroke(2.dp.toPx())) }, contentAlignment = Alignment.Center) {
                    BassMark(accent, Modifier.size(46.dp), guitar = Jam.guitar)
                }
                Spacer(Modifier.height(16.dp))
                T("Let your $name in", 26, Color.White)
                Spacer(Modifier.height(8.dp))
                T("To Android a sound card is a microphone, so it asks first.\nPick “While using the app”. You are heard, never recorded.", 14, Color.White.copy(alpha = 0.78f))
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (yes in listOf(true, false)) {
                        val on = onYes == yes
                        Box(
                            Modifier.width(150.dp).height(44.dp).gives(give, on).drawBehind {
                                val r = CornerRadius(size.height / 2f)
                                drawRoundRect(if (on) Color.White else Color.White.copy(alpha = 0.1f), cornerRadius = r)
                            }, contentAlignment = Alignment.Center
                        ) { T(if (yes) "Continue" else "Not now", 15, if (on) Color(0xFF0A1020) else Color.White) }
                    }
                }
            }
        }
    }

    @Composable
    private fun T(text: String, sp: Int, color: Color) {
        BasicText(text, style = TextStyle(color = color, fontSize = sp.sp, lineHeight = (sp * 1.35f).sp, fontFamily = Body, textAlign = androidx.compose.ui.text.style.TextAlign.Center))
    }

    private var askedAt = 0L

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val yes = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        // Android said no by itself, with no question on the screen ("don't ask again" earlier):
        // the app's own page in Settings, where the cable input can still be allowed
        val unasked = SystemClock.uptimeMillis() - askedAt < 350L
        if (!yes && grantResults.isNotEmpty() && unasked && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            JamWidgets.banner("Allow the cable input", "Permissions › Microphone, then play again", holdMs = 6_000L)
            back = false
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        done(yes)
    }

    private fun done(yes: Boolean) {
        if (yes) Jam.start(applicationContext, "allowed")
        finish()
        overridePendingTransition(0, 0)
        // the panel it was asked from comes back with the answer
        if (back) { back = false; JamPanel.open(applicationContext) }
    }

    companion object {
        private const val LOOK = "look"

        /** For the CI's pictures: the sheet alone, whatever is allowed. */
        fun look(context: Context) {
            context.startActivity(Intent(context, JamAllowActivity::class.java).putExtra(LOOK, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }

        /** The panel was open: it covers every window and takes every key, so it steps aside for the question. */
        private var back = false

        fun ask(context: Context) {
            back = JamPanel.isOpen
            if (back) JamPanel.close()
            runCatching {
                context.startActivity(Intent(context, JamAllowActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            }
        }
    }
}
