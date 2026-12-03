package com.lumera.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.lumera.app.tvtune.TvTune
import com.lumera.app.tvtune.TvTuneActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Settings › Optimize TV: what the page does, how far this TV is, and the way in. */
@Composable
fun TvTuneSettings(onGoBack: () -> Unit) {
    val context = LocalContext.current
    var engine by remember { mutableStateOf(TvTune.Engine.Missing) }
    var access by remember { mutableStateOf(TvTuneActivity.Access()) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                engine = withContext(Dispatchers.IO) { TvTune.engine(context) }
                access = TvTuneActivity.readAccess(context)
                delay(3_000L)
            }
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text(
            "Optimize TV",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
            color = Color.White
        )
        Text(
            "The best settings for this TV, set on the TV with the remote: no ads on Home, bloat off, quicker menus, the Neon screensaver, compiled apps, and the access Neon's features need. No computer, and each one can be turned off again.",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            color = Color.White.copy(0.6f),
            modifier = Modifier.padding(top = 4.dp, bottom = 20.dp)
        )
        SettingRow("This TV") {
            Column {
                Text(
                    when (engine) {
                        TvTune.Engine.Ready -> "Shizuku is ready: every step can run from here."
                        TvTune.Engine.NotAllowed -> "Shizuku is running. Open the page and allow Neon once."
                        TvTune.Engine.Stopped -> "Shizuku is installed but not started. The page shows how, once."
                        TvTune.Engine.Missing -> "The speed and ad steps run through Shizuku, a free helper the page installs and starts with you once."
                    } + if (access.all) " All access for Neon's features is on." else " Some of Neon's features still need your OK.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = Color.White.copy(0.6f),
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                VoidSegmentedControl(
                    options = listOf("Open Optimize TV" to 0),
                    selectedOption = -1,
                    onOptionSelected = { TvTuneActivity.open(context) },
                    onBack = onGoBack
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
