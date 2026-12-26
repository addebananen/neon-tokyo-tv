package com.lumera.app.youtube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.youtube.YtMoveIn
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: just signed in, with things saved on this TV before: what they are, and the choice
 * to have them in the account ([YtMoveIn]). Laid out as the sign-in it follows, words at the left,
 * its card at the right.
 */
@Composable
internal fun YtMoveInPage(onMove: () -> Unit, onKeep: () -> Unit) {
    val saved = remember { YtMoveIn.now() }
    val covers = remember(saved) { saved.covers(4).let { if (it.size == 3) it.take(2) else it } }
    val first = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        android.util.Log.i("NeonYouTube", "move in: asked, ${saved.lines().joinToString { (n, what) -> "$n $what" }}")
        repeat(20) { if (!has) runCatching { first.requestFocus() }; delay(40) }
    }
    Box(Modifier.fillMaxSize()) {
        YtBackground()
        Row(
            Modifier.fillMaxSize().padding(start = com.lumera.app.launcher.Side, end = com.lumera.app.launcher.Side, top = 40.dp, bottom = 30.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(Modifier.weight(1f)) {
                com.lumera.app.launcher.OsSheetTitle("Move what you saved here?")
                Spacer(Modifier.height(20.dp))
                Text(
                    "Until now this was kept on this TV only. In your account it is on your phone too, and everywhere else you use YouTube.",
                    style = Yt.body(17.sp, Yt.Text).copy(lineHeight = 24.sp)
                )
                Text(
                    "It takes ${saved.takes} and goes on while you watch. What YouTube doesn\u2019t take stays on this TV.",
                    style = Yt.body(15.sp, Yt.Muted).copy(lineHeight = 21.sp), modifier = Modifier.padding(top = 12.dp)
                )
                Spacer(Modifier.height(28.dp))
                Column(Modifier.onFocusChanged { has = it.hasFocus }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextChip("Move it to my account", lit = true, modifier = Modifier.focusRequester(first), onClick = onMove)
                    TextChip("Keep it on this TV", onClick = onKeep)
                }
            }
            Spacer(Modifier.width(40.dp))
            Column(
                Modifier
                    .padding(top = 56.dp)
                    .width(440.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .border(1.dp, Yt.Line, RoundedCornerShape(26.dp))
                    .padding(horizontal = 28.dp, vertical = 26.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    covers.chunked(2).forEach { two ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            two.forEach { v ->
                                AsyncImage(
                                    v.thumb, null, contentScale = ContentScale.Crop,
                                    modifier = Modifier.weight(1f).height(if (covers.size > 2) 98.dp else if (covers.size == 2) 108.dp else 168.dp).clip(RoundedCornerShape(12.dp)).background(Yt.Raised)
                                        .graphicsLayer { val z = barsZoom(v.thumb.orEmpty()); scaleX = z; scaleY = z }
                                )
                            }
                        }
                    }
                }
                if (covers.isNotEmpty()) Spacer(Modifier.height(18.dp))
                saved.lines().forEach { (n, what) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("$n", style = Yt.body(16.sp, Yt.Text, FontWeight.SemiBold), modifier = Modifier.width(48.dp))
                        Text(what, style = Yt.body(15.sp, Yt.Muted), maxLines = 1)
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(start = com.lumera.app.launcher.Side, bottom = 24.dp)) {
            com.lumera.app.launcher.SheetHint("Back", "Not now")
        }
    }
}
