package com.lumera.app.dojo

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.jam.AxePlan
import com.lumera.app.jam.AxeRows
import com.lumera.app.jam.LiveAxe
import com.lumera.app.jam.MyAxe
import com.lumera.app.jam.accentOf
import com.lumera.app.jam.gives
import com.lumera.app.jam.ownerOf

/**
 * The player's bass, whole across the wall, and what it can wear. It hangs in its own light over
 * the Dojo's floor, and answers as it is played: the string plucked swings from the fret held.
 */
@Composable
internal fun AxeScreen() {
    val axe = MyAxe.bass
    Box(Modifier.fillMaxSize()) {
        DojoBackdrop(accentOf(false))
        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 26.dp)) {
            // (the words up in the corner the head leaves free, so the bass has the room under them)
            Box(Modifier.fillMaxWidth()) {
                Column {
                    Say(ownerOf(false), 28.sp, font = Display)
                    Spacer(Modifier.height(2.dp))
                    Say(MyAxe.wornMost(false) ?: "Left and right try one on · every page wears it", 13.sp, color = Soft)
                    MyAxe.setLine(false)?.let { Spacer(Modifier.height(3.dp)); Say(it, 13.sp, color = Soft) }
                    DojoProgress.beltMark()?.let { c -> Spacer(Modifier.height(4.dp)); Say("${DojoProgress.belt().name} at the 12th fret", 13.sp, color = c, font = Heavy) }
                }
                Column(Modifier.align(Alignment.TopEnd).padding(top = 10.dp), horizontalAlignment = Alignment.End) {
                    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(9.dp)) { for (n in MyAxe.names(false)) NoteName(n, 15.sp, color = Soft, font = Heavy) }
                    MyAxe.story(false)?.let { Spacer(Modifier.height(5.dp)); Say(it, 13.sp, color = Soft) }
                }
                // (its head under the first letter of its name, the choices under its head: one line down the page)
                LiveAxe(false, Modifier.padding(top = 38.dp).offset(x = (-6).dp).width(776.dp).aspectRatio(AxePlan.WIDE / AxePlan.HIGH), DojoNav.axe.moved, tell = true, editor = DojoNav.axe)
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                AxeRows(DojoNav.axe, false, big = true, modifier = Modifier.weight(1f))
                DojoKeys("Hold OK" to if (MyAxe.changedSet) "Old strings" else "New strings", "OK" to "Done")
            }
        }
    }
}

/** The bass at the head of the Dojo's home: the player's own, and with OK the page where it is made. */
@Composable
internal fun OwnBass(focused: Boolean, modifier: Modifier = Modifier) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "DojoOwn")
    val glow = accentOf(false)
    Box(
        modifier.gives(DojoNav.give, focused).graphicsLayer { val s = 1f + 0.05f * lit; scaleX = s; scaleY = s }.drawBehind {
            if (lit < 0.01f) return@drawBehind
            drawRoundRect(glow.copy(alpha = 0.12f * lit), cornerRadius = CornerRadius(18.dp.toPx()))
            focusRim(lit, 18.dp.toPx())
        }.padding(horizontal = 8.dp, vertical = 3.dp)
    ) { LiveAxe(false, Modifier.width(150.dp).aspectRatio(AxePlan.WIDE / AxePlan.HIGH), glow = 0.5f) }
}

/** Under the skills while the bass is in focus. */
@Composable
internal fun OwnBassLine() {
    val a = MyAxe.bass
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(34.dp).drawBehind { drawRoundRect(accentOf(false), cornerRadius = CornerRadius(2.dp.toPx())) })
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Say(ownerOf(false), 16.sp, font = Heavy)
            Say(MyAxe.story(false) ?: "${a.finish.label} · ${MyAxe.shapes(false)[a.shape].lowercase()} body · ${a.board.label.lowercase()} neck · ${a.strings} strings", 13.sp, color = Soft)
        }
        DojoKeys("OK" to "Change it", soundKeys())
    }
}
