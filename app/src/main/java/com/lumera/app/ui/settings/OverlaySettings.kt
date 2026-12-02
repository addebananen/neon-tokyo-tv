package com.lumera.app.ui.settings

import android.widget.Toast
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.overlay.ChordAction
import com.lumera.app.overlay.NeonOverlayService
import com.lumera.app.overlay.OverlayPrefs
import kotlinx.coroutines.delay

/** Picture diagnostics and the gaming HUD: switching them on, and how they behave. */
@Composable
fun OverlaySettings(onGoBack: () -> Unit) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(NeonOverlayService.running) }
    var gestures by remember { mutableStateOf(OverlayPrefs.gestures(context)) }
    var hudSeconds by remember { mutableStateOf(OverlayPrefs.hudSeconds(context)) }
    var hudOnConsole by remember { mutableStateOf(OverlayPrefs.hudOnConsole(context)) }
    var controlCenter by remember { mutableStateOf(OverlayPrefs.controlCenter(context)) }
    var numberKeys by remember { mutableStateOf(OverlayPrefs.numberKeys(context)) }
    // Comes back from the TV's Accessibility page switched on, or not
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        // only while the page is on screen
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                on = NeonOverlayService.running
                delay(1_000L)
            }
        }
    }

    SettingRow("Picture diagnostics and gaming HUD") {
        Column {
            Text(
                if (on) {
                    "Hold Up and Down together for 2 seconds over any app, film or console to see what the TV gets and what the panel does. Hold Left and Right for the gaming HUD. The same buttons again, or Back, put them away."
                } else {
                    "Over any app, film or console: hold Up and Down for picture diagnostics, Left and Right for the gaming HUD. Turn on \"Neon Tokyo overlays\" in the TV's Accessibility settings first; it only watches the remote's buttons."
                },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                color = Color.White.copy(0.6f),
                modifier = Modifier.padding(bottom = 12.dp)
            )
            VoidSegmentedControl(
                options = if (on) {
                    listOf("Show diagnostics" to 0, "Show gaming HUD" to 1, "Turn off" to 3)
                } else {
                    listOf("Turn on" to 2)
                },
                selectedOption = -1,
                onOptionSelected = {
                    when (it) {
                        0 -> NeonOverlayService.show(ChordAction.Diagnostics)
                        1 -> NeonOverlayService.show(ChordAction.GamingHud)
                        2 -> if (OverlayPrefs.canSwitch(context)) {
                            OverlayPrefs.switchService(context, true)
                        } else if (!OverlayPrefs.openAccessibility(context)) {
                            Toast.makeText(context, "Open the TV's Settings › Accessibility and turn on Neon Tokyo overlays", Toast.LENGTH_LONG).show()
                        }
                        3 -> if (OverlayPrefs.canSwitch(context)) {
                            OverlayPrefs.switchService(context, false)
                        } else {
                            OverlayPrefs.openAccessibility(context)
                        }
                    }
                },
                onBack = onGoBack
            )
        }
    }
    if (on) {
        Spacer(Modifier.height(15.dp))
        SettingRow("Control Center") {
            Column {
                Text(
                    "Press the Settings button (or hold Home) over any app for the sound (headphones, speakers, TV), Wi-Fi, profiles, Do Not Disturb, a sleep timer and Power Off. The TV's own settings are a button on the panel.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = Color.White.copy(0.6f),
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                VoidSegmentedControl(
                    options = listOf("On" to 1, "Off" to 0, "Open now" to 2, "Set up" to 3),
                    selectedOption = if (controlCenter) 1 else 0,
                    onOptionSelected = {
                        when (it) {
                            2 -> NeonOverlayService.openControlCenter()
                            3 -> com.lumera.app.control.ControlSetupActivity.open(context)
                            else -> {
                                controlCenter = it == 1
                                OverlayPrefs.setControlCenter(context, it == 1)
                            }
                        }
                    },
                    onBack = onGoBack
                )
            }
        }
        Spacer(Modifier.height(15.dp))
        SettingRow("Number keys") {
            Column {
                Text(
                    com.lumera.app.control.Shortcuts.KEYS.entries.joinToString("  ·  ") { (k, v) -> "$k ${v.label}" } +
                        ". Over any app; the TV's own channels keep their numbers.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = Color.White.copy(0.6f),
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                VoidSegmentedControl(
                    options = listOf("On" to true, "Off" to false),
                    selectedOption = numberKeys,
                    onOptionSelected = {
                        numberKeys = it
                        OverlayPrefs.setNumberKeys(context, it)
                    },
                    onBack = onGoBack
                )
            }
        }
        Spacer(Modifier.height(15.dp))
        SettingRow("Button chords") {
            VoidSegmentedControl(
                options = listOf("On" to true, "Off" to false),
                selectedOption = gestures,
                onOptionSelected = {
                    gestures = it
                    OverlayPrefs.setGestures(context, it)
                    NeonOverlayService.reload()
                },
                onBack = onGoBack
            )
        }
        Spacer(Modifier.height(15.dp))
        SettingRow("Gaming HUD hides after") {
            VoidSegmentedControl(
                options = OverlayPrefs.HUD_CHOICES.map { (if (it == 0) "Stays" else "$it s") to it },
                selectedOption = hudSeconds,
                onOptionSelected = {
                    hudSeconds = it
                    OverlayPrefs.setHudSeconds(context, it)
                },
                onBack = onGoBack
            )
        }
        Spacer(Modifier.height(15.dp))
        SettingRow("Gaming HUD when a console starts") {
            Column {
                Text(
                    "Shows the HUD for a moment when Neon Home switches the TV to a console.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = Color.White.copy(0.6f),
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                VoidSegmentedControl(
                    options = listOf("On" to true, "Off" to false),
                    selectedOption = hudOnConsole,
                    onOptionSelected = {
                        hudOnConsole = it
                        OverlayPrefs.setHudOnConsole(context, it)
                    },
                    onBack = onGoBack
                )
            }
        }
    }
}
