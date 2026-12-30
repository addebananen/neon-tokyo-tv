package com.lumera.app.ui.details

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsGhostLine
import com.lumera.app.os.OsSteady
import com.lumera.app.os.rememberOsBreath
import com.lumera.app.ui.components.NeonText
import com.lumera.app.ui.components.NeonType
import com.lumera.app.ui.theme.themed
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: a title's page on its way: its name, the places of its facts and story, and a
 * dimmed Play with a ring, each where the page itself puts them, over the picture (whole-OS critic
 * round 58 found an opened title as a backdrop alone after 6 s; the speed critic, round 25, the
 * name in one place, gone, and back in another). Not shown for a page that is ready at once, and
 * it leaves only as the page's own light comes up over it ([page], 0 to 1).
 */
@Composable
internal fun OsPageLoading(title: String, page: () -> Float) {
    var shown by remember { mutableStateOf(false) }
    val light = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(OsSteady.AFTER)
        shown = true
        light.animateTo(1f, tween(OsSteady.SWAP))
    }
    if (!shown) return
    val breath = rememberOsBreath()
    // (the hero's own box: DetailsScreen's "hero" item, the best source's line kept free at its foot)
    Column(
        Modifier
            .fillMaxWidth()
            .height(422.dp)
            .padding(start = 48.dp, end = 48.dp, top = 60.dp, bottom = 54.dp)
            .graphicsLayer { alpha = light.value * (1f - page()) },
        verticalArrangement = Arrangement.Bottom
    ) {
        NeonText(
            text = title,
            style = NeonType.headline(36.sp, glow = MaterialTheme.colorScheme.primary).themed(),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            softWrap = true,
            modifier = Modifier.widthIn(max = 620.dp)
        )
        Spacer(Modifier.height(20.dp))
        OsGhostLine(breath, 330.dp)
        Spacer(Modifier.height(28.dp))
        OsGhostLine(breath, 500.dp)
        Spacer(Modifier.height(12.dp))
        OsGhostLine(breath, 480.dp)
        Spacer(Modifier.height(12.dp))
        OsGhostLine(breath, 300.dp)
        Spacer(Modifier.height(32.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .height(50.dp)
                .clip(RoundedCornerShape(25.dp))
                .background(Color.White.copy(alpha = 0.14f))
                .padding(start = 22.dp, end = 28.dp)
        ) {
            // (a full ring under the turning arc, so a still frame shows a ring, not a speck:
            // round 59 saw a 4 px dot)
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                color = Color.White.copy(alpha = 0.9f),
                strokeWidth = 3.dp,
                trackColor = Color.White.copy(alpha = 0.22f)
            )
            Text(
                text = "Play",
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold).themed(),
                color = Color.White.copy(alpha = 0.55f)
            )
        }
    }
}
