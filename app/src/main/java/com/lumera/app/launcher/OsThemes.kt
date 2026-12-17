package com.lumera.app.launcher

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.R
import com.lumera.app.launcher.glass.DeepBlueTide
import com.lumera.app.ui.components.NeonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * Neon Tokyo OS: themes, in a picker of their own. A row of cards at the foot of the screen, by
 * kind: Deep Blue's living light (following the sun and the seasons, or one mood held all day),
 * the films, the paintings, the neon skyline and the quiet black. The card in focus is tried on
 * the home screen behind the picker a moment after it lands, as it would really look; OK keeps
 * it, Back leaves everything as it was.
 */

/** The theme being tried behind the picker, or null; Home reads it in place of the profile's style. */
internal object OsThemePreview {
    var style by mutableStateOf<HomeStyle?>(null)
}

/** One card in the picker: a style, and for Deep Blue the light it holds (empty = follow the sun). */
internal class OsTheme(
    val key: String,
    val style: HomeStyle,
    val light: String?,
    val name: String,
    val blurb: String,
    val tags: List<String>,
    val group: String
)

private const val DEEP = "Deep Blue · living light"

private fun deep(light: String, name: String, blurb: String, tag: String) =
    OsTheme("deepblue:$light", HomeStyle.DeepBlue, light, name, blurb, listOf("Living film", tag, "Liquid glass"), DEEP)

/** The themes, in the order the picker shows them. */
internal val OsThemes: List<OsTheme> by lazy {
    listOf(
        OsTheme(
            "deepblue", HomeStyle.DeepBlue, "", "Deep Blue",
            "The girl adrift under the sea, relit through the day by the real sun: dawn, golden hour, dusk and a neon night, with snow in winter and petals in spring.",
            listOf("Living film", "Follows the sun", "Seasons"), DEEP
        ),
        deep("night", "Deep Blue Night", "The sea after dark, lit in neon from far away, all day long.", "Always night"),
        deep("dawn", "Deep Blue Dawn", "The first cold light reaching down through the water.", "Always dawn"),
        deep("golden", "Deep Blue Golden Hour", "Warm low sun through the surface, the shafts turned to gold.", "Always golden"),
        deep("dusk", "Deep Blue Dusk", "The last violet light of the day, the rim of every shape glowing.", "Always dusk"),
        deep("winter", "Deep Blue Winter", "Ice-blue water and marine snow drifting through the light.", "Snow"),
        deep("sakura", "Deep Blue Sakura", "Spring light with cherry petals sinking slowly past.", "Petals"),
        deep("day", "Deep Blue As Filmed", "The film just as it was made, untouched by the clock.", "As filmed"),
        OsTheme(
            "icelake", HomeStyle.IceLake, null, "Ice Lake",
            HomeStyle.IceLake.blurb + ".", listOf("Living film", "Liquid glass"), "Films"
        ),
        OsTheme("aurora", HomeStyle.Aurora, null, "Aurora", HomeStyle.Aurora.blurb + ".", listOf("Painting", "Moving light", "Liquid glass"), "Paintings"),
        OsTheme("dusk", HomeStyle.Dusk, null, "Golden Dusk", HomeStyle.Dusk.blurb + ".", listOf("Painting", "Moving light"), "Paintings"),
        OsTheme("nature", HomeStyle.Nature, null, "Nature", HomeStyle.Nature.blurb + ".", listOf("Photo", "Slow drift", "Frosted glass"), "Paintings"),
        OsTheme("neon", HomeStyle.Neon, null, "Neon", HomeStyle.Neon.blurb + ".", listOf("Drawn live", "Follows the focus"), "Neon & quiet"),
        OsTheme("clean", HomeStyle.Clean, null, "Clean", HomeStyle.Clean.blurb + ".", listOf("Still", "Frosted glass"), "Neon & quiet")
    )
}

/** The name a profile's theme goes by in the OS, with Deep Blue's held light. */
internal fun osThemeName(style: HomeStyle): String = OsThemes.firstOrNull {
    it.style == style && (it.light == null || it.light == DeepBlueTide.hold)
}?.name ?: style.title

/**
 * The picker, over Home with nothing dimmed: the card in focus is tried on Home itself (its
 * film or painting, its glass and its light) after 350 ms at rest, so a fast run along the row
 * doesn't swap films under it at every card.
 */
@Composable
internal fun OsThemeSheet(profiles: HomeProfiles, profile: HomeProfile, onDismiss: () -> Unit) {
    val context = LocalContext.current
    remember { DeepBlueTide.load(context.applicationContext) }
    val inUse = remember(profile.style) {
        OsThemes.firstOrNull { it.style == profile.style && (it.light == null || it.light == DeepBlueTide.hold) }
            ?: OsThemes.first { it.style == profile.style || it.style == HomeStyle.DeepBlue }
    }
    var focused by remember { mutableStateOf(inUse) }
    fun leave() {
        OsThemePreview.style = null
        DeepBlueTide.trying = null
        onDismiss()
    }
    LaunchedEffect(focused) {
        delay(350)
        OsThemePreview.style = focused.style
        DeepBlueTide.trying = focused.light?.takeIf { focused.style == HomeStyle.DeepBlue }
        android.util.Log.i("OsThemes", "trying ${focused.key}")
    }
    // Whatever closes the picker (Home pressed, the app left), nothing tried stays on Home
    DisposableEffect(Unit) {
        onDispose {
            OsThemePreview.style = null
            DeepBlueTide.trying = null
        }
    }
    Dialog(onDismissRequest = { leave() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Home behind stays as bright as it is: it is the preview
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
            onDispose { }
        }
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            repeat(10) {
                withFrameNanos { }
                if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(420)) }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    // Night under the foot of the screen, where the picker lies, so the rows behind never read through
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.36f to Color.Transparent,
                            0.62f to Color(0xC7040914),
                            1f to Color(0xF2040914)
                        )
                    )
                }
        ) {
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = rise.value
                        translationY = (1f - rise.value) * 36.dp.toPx()
                    }
                    .padding(bottom = 26.dp)
            ) {
                Column(Modifier.padding(start = 56.dp)) {
                    BasicText(
                        "THEMES",
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 2.4.sp, color = NeonPalette.Cyan.copy(alpha = 0.95f))
                    )
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        focused.name,
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 30.sp, color = Color.White),
                        maxLines = 1
                    )
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        focused.blurb,
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.72f)),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 520.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        focused.tags.forEach { tag ->
                            BasicText(
                                tag,
                                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, color = Color.White.copy(alpha = 0.86f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.11f))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                val groups = remember { OsThemes.groupBy { it.group }.toList() }
                LazyRow(
                    contentPadding = PaddingValues(start = 56.dp, end = 56.dp, top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(30.dp)
                ) {
                    items(groups, key = { it.first }) { (group, themes) ->
                        Column {
                            BasicText(
                                group.uppercase(),
                                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 10.sp, letterSpacing = 1.6.sp, color = Color.White.copy(alpha = 0.5f)),
                                modifier = Modifier.padding(bottom = 10.dp)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                themes.forEach { theme ->
                                    ThemeCard(
                                        theme,
                                        inUse = theme === inUse,
                                        modifier = if (theme === inUse) Modifier.focusRequester(first) else Modifier,
                                        onFocus = { focused = theme },
                                        onPick = {
                                            profiles.edit(profile.id) { it.wearing(theme.style) }
                                            if (theme.style == HomeStyle.DeepBlue) DeepBlueTide.choose(context.applicationContext, theme.light.orEmpty())
                                            android.util.Log.i("OsThemes", "chose ${theme.key}")
                                            leave()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.padding(start = 56.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    SheetHint("OK", "Use this theme")
                    SheetHint("Back", "Keep ${inUse.name}")
                }
            }
        }
    }
}

@Composable
private fun SheetHint(key: String, what: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText(
            key,
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 9.5.sp, color = Color.White.copy(alpha = 0.8f)),
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(Color.White.copy(alpha = 0.12f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
        Spacer(Modifier.width(7.dp))
        BasicText(what, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, color = Color.White.copy(alpha = 0.58f)))
    }
}

/** A theme's card: its picture at 16:9, lifted, ringed in white and lit in focus, its name under it. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ThemeCard(theme: OsTheme, inUse: Boolean, modifier: Modifier, onFocus: () -> Unit, onPick: () -> Unit) {
    var lit by remember { mutableStateOf(false) }
    val k by animateFloatAsState(if (lit) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 420f), label = "themeCard")
    val shape = RoundedCornerShape(13.dp)
    Column(horizontalAlignment = Alignment.Start) {
        Surface(
            onClick = onPick,
            modifier = modifier
                .size(width = 164.dp, height = 92.dp)
                .onFocusChanged {
                    lit = it.isFocused
                    if (it.isFocused) onFocus()
                }
                .graphicsLayer {
                    val s = 1f + 0.1f * k
                    scaleX = s
                    scaleY = s
                    shadowElevation = 18.dp.toPx() * k
                    this.shape = shape
                    clip = false
                },
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF0A1424), focusedContainerColor = Color(0xFF0A1424)),
            border = ClickableSurfaceDefaults.border(),
            glow = ClickableSurfaceDefaults.glow()
        ) {
            Box(Modifier.fillMaxSize()) {
                ThemePicture(theme)
                // Cards not in focus step back a little, so the one in focus reads at once
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.32f * (1f - k) }.background(Color(0xFF040914)))
                // A soft gloss from the top, and the white rim of every OS focus
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        if (k > 0.01f) {
                            drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.16f * k), 0.45f to Color.Transparent))
                            val w = 2.dp.toPx()
                            drawRoundRect(
                                Color.White.copy(alpha = 0.95f * k),
                                topLeft = Offset(w / 2, w / 2),
                                size = Size(size.width - w, size.height - w),
                                cornerRadius = CornerRadius(13.dp.toPx() - w / 2),
                                style = Stroke(w)
                            )
                        }
                    }
                )
                if (inUse) {
                    // In use: a small white disc with a dark tick
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp)
                            .size(18.dp)
                            .shadow(4.dp, CircleShape)
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(Modifier.size(10.dp)) {
                            val p = androidx.compose.ui.graphics.Path().apply {
                                moveTo(size.width * 0.12f, size.height * 0.55f)
                                lineTo(size.width * 0.4f, size.height * 0.82f)
                                lineTo(size.width * 0.9f, size.height * 0.2f)
                            }
                            drawPath(p, Color(0xFF0A1530), style = Stroke(1.8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        BasicText(
            theme.name.removePrefix("Deep Blue ").ifBlank { theme.name },
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.55f + 0.45f * k)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(164.dp)
        )
    }
}

/** The card's picture: Deep Blue's relit still for its light, a style's own painting, or the neon skyline drawn small. */
@Composable
private fun ThemePicture(theme: OsTheme) {
    val context = LocalContext.current
    if (theme.style == HomeStyle.Neon) {
        NeonThumb()
        return
    }
    // Follow the sun shows the light of the hour now
    val look = when {
        theme.style != HomeStyle.DeepBlue -> null
        theme.light.isNullOrEmpty() -> DeepBlueTide.turn().from
        else -> theme.light
    }
    val picture by produceState(ThemeThumbs.cached(theme.key), theme.key) {
        if (value == null) value = withContext(Dispatchers.IO) { ThemeThumbs.load(context, theme.key, theme.style, look) }
    }
    picture?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
}

/** The Neon style draws its skyline live; its card draws a small one in the same colours. */
@Composable
private fun NeonThumb() {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0D0721), Color(0xFF2A0F4F), Color(0xFF4A1050))))
        val horizon = size.height * 0.74f
        drawRect(
            Brush.radialGradient(listOf(NeonPalette.Magenta.copy(alpha = 0.55f), Color.Transparent), center = Offset(size.width * 0.5f, horizon), radius = size.width * 0.55f)
        )
        // Towers of a few heights, a lit window here and there
        val rnd = java.util.Random(7)
        var x = 0f
        while (x < size.width) {
            val w = size.width * (0.045f + rnd.nextFloat() * 0.07f)
            val h = size.height * (0.16f + rnd.nextFloat() * 0.42f)
            drawRect(Color(0xFF0B0518), topLeft = Offset(x, horizon - h), size = Size(w, h + size.height - horizon))
            repeat(3) {
                if (rnd.nextFloat() < 0.7f) {
                    val c = if (rnd.nextBoolean()) NeonPalette.Cyan else NeonPalette.Magenta
                    drawRect(c.copy(alpha = 0.85f), topLeft = Offset(x + w * (0.2f + rnd.nextFloat() * 0.5f), horizon - h * (0.2f + rnd.nextFloat() * 0.7f)), size = Size(w * 0.14f, size.height * 0.012f))
                }
            }
            x += w + size.width * 0.006f
        }
        // The street's wet floor under it
        drawRect(Brush.verticalGradient(listOf(NeonPalette.Magenta.copy(alpha = 0.25f), Color(0xFF07030F)), startY = horizon, endY = size.height), topLeft = Offset(0f, horizon), size = Size(size.width, size.height - horizon))
        drawRect(NeonPalette.Cyan.copy(alpha = 0.8f), topLeft = Offset(0f, horizon - 0.5f), size = Size(size.width, 1.2f))
    }
}

/** Small copies of the themes' pictures, read once and kept while the app runs (about 30 KB each). */
private object ThemeThumbs {
    private val pictures = HashMap<String, ImageBitmap>()

    @Synchronized
    fun cached(key: String): ImageBitmap? = pictures[key]

    fun load(context: Context, key: String, style: HomeStyle, look: String?): ImageBitmap? {
        cached(key)?.let { return it }
        val bitmap = runCatching {
            if (look != null && look != "day") {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.assets.open("tide/still_$look.webp").use { BitmapFactory.decodeStream(it, null, bounds) }
                val options = BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth) }
                context.assets.open("tide/still_$look.webp").use { BitmapFactory.decodeStream(it, null, options) }
            } else {
                val id = style.backdrop ?: return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeResource(context.resources, id, bounds)
                BitmapFactory.decodeResource(context.resources, id, BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth) })
            }
        }.getOrNull() ?: return null
        val image = bitmap.asImageBitmap().also { it.prepareToDraw() }
        synchronized(this) { pictures[key] = image }
        return image
    }

    /** A power of two that brings a picture to about 400 px across (the card is 164 dp, lifted 1.1). */
    private fun sample(width: Int): Int {
        var s = 1
        while (width / (s * 2) >= 400) s *= 2
        return s
    }
}
