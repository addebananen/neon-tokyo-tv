package com.lumera.app.launcher

import androidx.compose.foundation.interaction.collectIsFocusedAsState

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import com.lumera.app.ui.settings.DreamVideoDialog
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Surface
import com.lumera.app.R
import com.lumera.app.ui.profiles.ProfileAssets
import com.lumera.app.ui.profiles.ProfilePhotoDialog
import com.lumera.app.ui.profiles.ProfilePhotos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The home profiles: OK on one switches to it, holding OK opens it to change its name, photo,
 * style and background. A style chosen there shows behind the panel at once.
 *
 * Neon Tokyo OS's Settings › Profiles opens it straight on one profile ([startOn]), or on a new
 * one ([adding]): Done and Back there close it, back to Settings, instead of going to the list.
 */
@Composable
fun HomeProfilesDialog(
    profiles: HomeProfiles,
    onDismiss: () -> Unit,
    onThemes: (() -> Unit)? = null,
    startOn: String? = null,
    adding: Boolean = false
) {
    val list by profiles.profiles.collectAsState()
    val activeId by profiles.activeId.collectAsState()
    // (a profile added from Settings is made as the editor opens on it, as the list's Add card does)
    val direct = startOn != null || adding
    var editing by remember { mutableStateOf(if (adding) profiles.add("Profile ${profiles.profiles.value.size + 1}", HomeStyle.BASE).id else startOn) }
    fun doneEditing() { if (direct) onDismiss() else editing = null }
    val context = LocalContext.current
    val look = LocalHomeLook.current
    // Neon Tokyo OS: Home blurs into light behind the picker, as behind Settings (round 27: Home
    // dimmed to near black here read as the grey-black wash every other sheet has left behind)
    if (OsPicker) VeilsHome()
    // (whose face has the focus: the light behind is their own Home's)
    var facing by remember { mutableStateOf<HomeProfile?>(null) }
    // (for the CI, which waits for the sheet to go before it shoots Home again)
    if (OsPicker) DisposableEffect(Unit) {
        android.util.Log.i("HomeProfiles", "open${if (direct) " editing" else ""}")
        onDispose { android.util.Log.i("HomeProfiles", "closed") }
    }
    Dialog(onDismissRequest = { if (editing != null) doneEditing() else onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        if (OsPicker) PickerBlur()
        // Neon Tokyo OS: the room takes the light of the Home of whoever's face is in focus, their
        // wallpaper gone soft behind the faces (critic t11: nothing here told whose Home was whose)
        if (OsPicker && editing == null) facing?.let { who ->
            androidx.compose.animation.Crossfade(
                roomWallpaper(who), animationSpec = tween(if (com.lumera.app.os.OsAccess.still) 200 else 480), label = "WhoLight"
            ) { key ->
                WhoWorld(key)
            }
        }
        // Neon Tokyo OS: the picker takes the whole screen over that light, a night deepest under
        // the faces in the middle and open at the edges
        Box(
            Modifier.fillMaxSize().then(
                if (OsPicker) Modifier.drawBehind {
                    val more = if (com.lumera.app.os.OsAccess.contrast) 0.2f else 0f
                    val night = Color(0xFF050B1E)
                    drawRect(
                        // (their world open above, the night rising from the foot where the faces stand: round 70
                        // read a flat brown with no sea in it)
                        if (editing == null) androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to night.copy(alpha = 0.14f + more),
                            0.3f to night.copy(alpha = 0.2f + more),
                            0.5f to night.copy(alpha = 0.66f + more),
                            0.74f to night.copy(alpha = 0.78f + more / 2f),
                            1f to night.copy(alpha = 0.86f + more / 2f)
                        ) else androidx.compose.ui.graphics.Brush.radialGradient(
                            0f to night.copy(alpha = 0.62f + more),
                            0.55f to night.copy(alpha = 0.5f + more),
                            1f to night.copy(alpha = 0.34f + more),
                            center = center, radius = size.maxDimension * 0.62f
                        )
                    )
                } else Modifier
            ),
            contentAlignment = if (OsPicker && editing == null) Alignment.BottomCenter else Alignment.Center
        ) {
            AnimatedContent(
                targetState = editing,
                transitionSpec = { (fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.97f)).togetherWith(fadeOut(tween(140))) },
                label = "HomeProfilesStep"
            ) { id ->
                val profile = id?.let { key -> list.firstOrNull { it.id == key } }
                if (profile == null) {
                    ProfileList(
                        list = list,
                        activeId = profiles.active(list, activeId).id,
                        look = look,
                        onFace = { facing = it },
                        onPick = {
                            profiles.select(it.id)
                            OsDayNight.follow(context)
                            onDismiss()
                        },
                        // Neon Tokyo OS: a profile is changed on its own page in Settings (round t1)
                        onEdit = { if (OsPicker) { onDismiss(); openProfileSettings(it.id) } else editing = it.id },
                        onAdd = { if (OsPicker) { onDismiss(); OsWelcome.someoneNew(context) } else editing = profiles.add("Profile ${list.size + 1}", HomeStyle.BASE).id }
                    )
                } else {
                    ProfileEditor(
                        profile = profile,
                        canDelete = list.size > 1,
                        profiles = profiles,
                        look = look,
                        onDone = { doneEditing() },
                        onDelete = {
                            profiles.remove(profile.id)
                            doneEditing()
                        },
                        onThemes = onThemes?.let { open -> {
                            // The picker dresses the profile on show, so this one is made the one on show first
                            profiles.select(profile.id)
                            open()
                        } }
                    )
                }
            }
        }
    }
}

/**
 * The Home of whoever's face is in focus, behind them: their own picture, soft at first and then clear
 * as it has been read, standing a little high so what is in it is seen over the faces. It drifts by a
 * hair while one chooses, as Home's own film does.
 */
@Composable
private fun WhoWorld(key: String) {
    val context = LocalContext.current
    val theme = OsThemes.firstOrNull { it.key == key }
    if (theme != null) LookLight(theme) { 1f } else LookLight({ 1f }) { OwnPictureOf(key) }
    val wide by produceState<ImageBitmap?>(null, key) { value = withContext(Dispatchers.IO) { wideRoomPicture(context.applicationContext, key) } }
    val here by animateFloatAsState(if (wide != null) 1f else 0f, tween(if (com.lumera.app.os.OsAccess.still) 160 else 520), label = "WhoWorld")
    val drift = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(key) { if (!com.lumera.app.os.OsAccess.still) drift.animateTo(1f, tween(14_000, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) }
    wide?.let {
        Image(
            it, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                alpha = here
                val k = 1.24f + 0.025f * drift.value
                scaleX = k; scaleY = k
                translationY = -0.112f * size.height
            }
        )
    }
}

@Composable
private fun ProfileList(
    list: List<HomeProfile>,
    activeId: String,
    look: HomeLook,
    onFace: (HomeProfile) -> Unit,
    onPick: (HomeProfile) -> Unit,
    onEdit: (HomeProfile) -> Unit,
    onAdd: () -> Unit
) {
    val first = remember { FocusRequester() }
    // The face of the profile that is home takes the focus once the sheet's window has it (asked
    // sooner, a slow box opened the sheet with nothing in focus: round 37's face never lifted)
    var landed by remember { mutableStateOf(false) }
    FocusOnceShown(first) { landed }
    // (as the box wakes the sheet can come while the wake still has the screen: round t1 found no
    // face in focus, so the OS keeps asking for a few seconds more until one has it)
    // (round t4: on the slow 4K emulator the sheet's window had the focus only after those few
    // seconds, and the faces then stood with none in focus; so the OS asks whenever the window
    // has the focus and no face does yet, for as long as the sheet is up, at most half a minute)
    val window = androidx.compose.ui.platform.LocalWindowInfo.current
    var onFaceNow by remember { mutableStateOf(activeId) }
    // (for the CI, which shoots the sheet once a face has the focus)
    if (OsPicker) LaunchedEffect(landed) { if (landed) android.util.Log.i("HomeProfiles", "face in focus") }
    if (OsPicker) LaunchedEffect(Unit) {
        repeat(200) { n ->
            kotlinx.coroutines.delay(150)
            if (landed) return@LaunchedEffect
            if (window.isWindowFocused) runCatching { first.requestFocus() }
            // (for the CI: whether the sheet's window has the remote's keys while no face has the focus)
            else if (n % 10 == 0) android.util.Log.i("HomeProfiles", "waiting: the sheet's window has no focus")
        }
    }
    Column(
        modifier = Modifier
            .panelIn().then(if (OsPicker) Modifier else Modifier.homePanel(look, RoundedCornerShape(18.dp)))
            // (low enough that the question stands under the picture's girl, never across her legs, critic t17)
            .padding(start = 30.dp, end = 30.dp, top = 24.dp, bottom = if (OsPicker) 14.dp else 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (OsPicker) 15.dp else 18.dp)
    ) {
        if (OsPicker) BasicText("Who\u2019s watching?", style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = Color.White))
        else PanelTitle("Who's home?", look)
        Row(
            // (six across fit only closer together: at 40 dp the last one was squeezed to nothing)
            horizontalArrangement = Arrangement.spacedBy(if (!OsPicker) 18.dp else if (list.size >= 5) 16.dp else 40.dp),
            modifier = Modifier.onFocusChanged { if (it.hasFocus) landed = true }
        ) {
            list.forEach { profile ->
                ProfileCard(
                    profile = profile,
                    active = profile.id == activeId,
                    look = look,
                    onClick = { onPick(profile) },
                    onLongClick = { onEdit(profile) },
                    onFace = { onFaceNow = profile.id; onFace(profile) },
                    modifier = if (profile.id == activeId) Modifier.focusRequester(first).onFocusChanged { if (it.isFocused) landed = true } else Modifier
                )
            }
            if (list.size < MaxProfiles) AddCard(look, onAdd)
        }
        // (and what they were in the middle of, for the one in focus: whose evening it is, in a line)
        if (OsPicker) {
            val seen = rememberLastSeen(list)
            val minute = rememberMinute()
            val last = seen.firstOrNull { it.who.id == onFaceNow }
            AnimatedContent(
                last?.let { "${it.title}${it.part?.let { p -> ", $p" }.orEmpty()} \u00b7 ${if (it.now) "now" else boardAgo(it.at, minute)}" }.orEmpty(),
                transitionSpec = { fadeIn(tween(200, delayMillis = 60)).togetherWith(fadeOut(tween(90))) using null },
                contentAlignment = Alignment.Center, label = "WhoSaw", modifier = Modifier.height(18.dp)
            ) { BasicText(it, style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Color.White.copy(alpha = 0.78f)), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            // The look and layout of the profile that is home: style, glass, rows and icons
            // (Neon Tokyo OS: of the face the focus was on last, so Down from anyone's face is theirs)
            list.firstOrNull { it.id == (if (OsPicker) onFaceNow else activeId) }?.let { active ->
                if (OsPicker) OsPlateButton("Customise ${active.name}", look) { onEdit(active) } else PanelButton("Customize", look) { onEdit(active) }
            }
            if (!OsPicker) PanelNote("OK switches  ·  hold OK to change a profile", look)
        }
    }
}

internal const val MaxProfiles = 6

/** Neon Tokyo OS draws the picker as tvOS does: full screen, big faces, no rings or hints. */
private val OsPicker get() = com.lumera.app.os.NeonOs.active

/** Neon Tokyo OS: whether the TV blurs across windows (Android 12+, when the maker left it on). */
@Composable
private fun pickerBlurs(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember {
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            runCatching { context.getSystemService(android.view.WindowManager::class.java).isCrossWindowBlurEnabled }.getOrDefault(false)
    }
}

/** Neon Tokyo OS: Home goes soft behind "Who's watching?" where the TV can blur behind a window, as tvOS does. */
@Composable
private fun PickerBlur() {
    val view = androidx.compose.ui.platform.LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val blurs = pickerBlurs()
    DisposableEffect(view, blurs) {
        // (no dim of the window's own: the night over the blurred Home is drawn by the picker)
        (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setDimAmount(0f)
        if (blurs && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { window ->
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply { blurBehindRadius = with(density) { 30.dp.roundToPx() } }
            }
        }
        onDispose { }
    }
}

/** Neon Tokyo OS: a quiet glass capsule that turns into a white plate with dark words in focus. */
@Composable
private fun OsPlateButton(text: String, look: HomeLook, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.12f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF111111)
        ),
        border = ClickableSurfaceDefaults.border(),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = Color.Black.copy(alpha = 0.4f), elevation = 14.dp))
    ) {
        BasicText(
            text,
            style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = androidx.tv.material3.LocalContentColor.current),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 9.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ProfileCard(
    profile: HomeProfile,
    active: Boolean,
    look: HomeLook,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFace: () -> Unit = {}
) {
    var focusedHere by remember { mutableStateOf(false) }
    // (the Surface's own word on its focus as well: round t3's shot had the face focused in the
    // window's tree and still drawn as the others, so either one lifts it)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focusedSurface by interaction.collectIsFocusedAsState()
    val focused = focusedHere || focusedSurface
    LaunchedEffect(focused) { if (focused) onFace() }
    // (for the CI: which face is lifted, and when it lets go)
    if (OsPicker) LaunchedEffect(focused) { android.util.Log.i("HomeProfiles", "face ${profile.name}: ${if (focused) "lifted" else "not lifted"}") }
    val osLift by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 220 else 150), label = "FaceLift")
    val osFace = 1f + 0.12f * osLift
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(if (OsPicker) 132.dp else 104.dp)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            // Neon Tokyo OS: the faces not in focus step back (tvOS)
            // (hasFocus: the Surface's own focus sits a node below this one, so isFocused never
            // said so here; round t2 found the face in focus drawn as the others, unlifted)
            interactionSource = interaction,
            modifier = modifier.size(if (OsPicker) 108.dp else 84.dp).onFocusChanged { focusedHere = it.hasFocus }
                .then(
                    // The face itself comes forward (scaled here, so the round clip never cuts it) on a
                    // soft round shadow drawn under it; the Surface's own glow drew an octagon
                    if (OsPicker) Modifier
                        .drawBehind {
                            val r = size.minDimension / 2f * osFace
                            if (osLift > 0.01f) drawCircle(
                                androidx.compose.ui.graphics.Brush.radialGradient(
                                    0f to Color.Black.copy(alpha = 0.5f * osLift), 0.62f to Color.Black.copy(alpha = 0.3f * osLift), 1f to Color.Transparent,
                                    center = center.copy(y = center.y + r * 0.16f), radius = r * 1.28f
                                ),
                                radius = r * 1.28f, center = center.copy(y = center.y + r * 0.16f)
                            )
                            // and a fine white line just off its edge, as round buttons in focus have across the OS
                            if (osLift > 0.01f) drawCircle(
                                Color.White.copy(alpha = 0.9f * osLift),
                                radius = r + 4.dp.toPx(),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())
                            )
                        }
                        // (the faces not in focus step back to 0.92, not 0.7: round t4 read their initials as
                        // grey, under 3:1 on Sara's red; round t8 still read Sara as dimmed)
                        .graphicsLayer { alpha = 0.92f + 0.08f * osLift; scaleX = osFace; scaleY = osFace; shape = CircleShape; clip = true }
                    else Modifier
                ),
            shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = if (OsPicker) 1f else 1.1f),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
            border = if (OsPicker) ClickableSurfaceDefaults.border() else ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(if (active) 2.dp else 1.dp, if (active) profile.style.look.accent else look.text.copy(alpha = 0.2f)), shape = CircleShape),
                focusedBorder = Border(BorderStroke(2.5.dp, look.accent), shape = CircleShape)
            ),
            // A face that comes forward with a soft shadow under it, never a coloured ring
            glow = if (OsPicker) ClickableSurfaceDefaults.glow()
            else ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = look.accent.copy(alpha = 0.5f), elevation = look.glow))
        ) {
            ProfileFace(profile, Modifier.fillMaxSize())
        }
        // (Neon Tokyo OS: room for the lifted face and its ring above the name: h10 found ~6 px)
        Spacer(Modifier.height(if (OsPicker) 20.dp else 10.dp))
        BasicText(
            profile.name,
            style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = if (OsPicker) 15.sp else 13.sp, color = if (OsPicker) Color.White.copy(alpha = 0.85f + 0.15f * osLift) else if (focused || active) look.text else look.dim),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        // Neon Tokyo OS: the profile that is home now says so, in the Control Center's words, so
        // the picker never shows faces with nothing to tell which one you are (round 47)
        if (OsPicker && active) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            androidx.compose.foundation.Canvas(Modifier.size(9.dp)) {
                val k = size.minDimension / 100f
                val p = androidx.compose.ui.graphics.Path().apply { moveTo(16f * k, 54f * k); lineTo(40f * k, 76f * k); lineTo(86f * k, 26f * k) }
                drawPath(p, Color.White.copy(alpha = 0.7f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 13f * k, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
            Spacer(Modifier.width(5.dp))
            BasicText("In use", style = TextStyle(fontFamily = look.font, fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f)), maxLines = 1)
        }
        if (!OsPicker) BasicText(
            profile.style.title,
            style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 10.sp, color = profile.style.look.accent.copy(alpha = 0.9f)),
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AddCard(look: HomeLook, onClick: () -> Unit) {
    var focusedHere by remember { mutableStateOf(false) }
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focusedSurface by interaction.collectIsFocusedAsState()
    val focused = focusedHere || focusedSurface
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(if (OsPicker) 132.dp else 104.dp)) {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            modifier = Modifier.size(if (OsPicker) 108.dp else 84.dp).onFocusChanged { focusedHere = it.hasFocus },
            shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = if (OsPicker) 1.14f else 1.1f),
            colors = if (OsPicker) ClickableSurfaceDefaults.colors(containerColor = Color.White.copy(alpha = 0.1f), contentColor = Color.White.copy(alpha = 0.88f), focusedContainerColor = Color.White.copy(alpha = 0.92f), focusedContentColor = Color(0xFF14161C))
            else ClickableSurfaceDefaults.colors(containerColor = look.text.copy(alpha = 0.06f), focusedContainerColor = look.accent.copy(alpha = 0.18f)),
            // (a fine glass rim at rest, so it reads as a place to press, not a greyed one: round t7)
            border = if (OsPicker) ClickableSurfaceDefaults.border(border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)), shape = CircleShape)) else ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, look.text.copy(alpha = 0.25f)), shape = CircleShape),
                focusedBorder = Border(BorderStroke(2.5.dp, look.accent), shape = CircleShape)
            )
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                BasicText("+", style = TextStyle(fontFamily = look.font, fontSize = 34.sp, color = if (OsPicker) androidx.tv.material3.LocalContentColor.current else look.text))
            }
        }
        Spacer(Modifier.height(if (OsPicker) 20.dp else 10.dp))
        BasicText(if (OsPicker) "Add a profile" else "New", style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = if (OsPicker) 15.sp else 13.sp, color = if (OsPicker) Color.White.copy(alpha = if (focused) 1f else 0.7f) else look.dim))
    }
}

/**
 * A profile's photo, or the first letter of its name on its style's colours. Neon Tokyo OS gives
 * each profile a colour of its own instead, by its place on the box (round t1: Adrian and Sara,
 * both in Deep Blue, were the same teal).
 */
@Composable
fun ProfileFace(profile: HomeProfile, modifier: Modifier = Modifier, letterSize: TextUnit = 30.sp) {
    val photo = rememberPicture(profile.photo, 192)
    val look = profile.style.look
    val os = com.lumera.app.os.NeonOs.active
    val context = LocalContext.current
    val list by HomeProfiles.get(context).profiles.collectAsState()
    val fill = if (os) faceColours(list.indexOfFirst { it.id == profile.id }.coerceAtLeast(0)).let { listOf(it.first, it.second) }
    else listOf(look.tileTop.copy(alpha = 1f), look.accent.copy(alpha = 0.55f))
    Box(modifier.clip(CircleShape).background(androidx.compose.ui.graphics.Brush.linearGradient(fill)), contentAlignment = Alignment.Center) {
        if (photo != null) {
            Image(photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (os && (profile.name.isBlank() || UnnamedProfile.matches(profile.name))) {
            // (nobody's name yet: the sign of a person, not the P of "Profile 2", critic t17)
            NeonGlyph(Glyph.Person, Color.White, Modifier.size(with(androidx.compose.ui.platform.LocalDensity.current) { (letterSize * 1.15f).toDp() }), plain = true)
        } else {
            BasicText(
                profile.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "\u2022",
                style = if (os) TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.SemiBold, fontSize = letterSize, color = Color.White)
                else TextStyle(fontFamily = look.font, fontWeight = look.weight, fontStyle = look.fontStyle, fontSize = letterSize, color = look.text)
            )
        }
    }
}

private val UnnamedProfile = Regex("Profile \\d+")

/** Neon Tokyo OS: the colours of the [i]th profile's face (light top left, deep bottom right). */
internal fun faceColours(i: Int): Pair<Color, Color> = when (i % 6) {
    0 -> Color(0xFF3C8FD6) to Color(0xFF16346A)
    1 -> Color(0xFFE57B6E) to Color(0xFF7E2643)
    2 -> Color(0xFF9479E6) to Color(0xFF35237A)
    3 -> Color(0xFFE4A957) to Color(0xFF7D4418)
    4 -> Color(0xFF52BC90) to Color(0xFF175446)
    else -> Color(0xFFDB72AE) to Color(0xFF6E2259)
}

/** A picture file decoded small enough for [size] pixels, off the main thread. */
@Composable
private fun rememberPicture(path: String?, size: Int): ImageBitmap? {
    // Kept from the last time, so the profile menu opens with its faces instead of letters first
    val key = path?.let { "$it@$size" }
    val image by produceState(key?.let { ProfilePictures.cache.get(it) }, key) {
        if (path == null || key == null) { value = null; return@produceState }
        ProfilePictures.cache.get(key)?.let { value = it; return@produceState }
        value = withContext(Dispatchers.IO) {
            decodeSampled(File(path), size)?.also { it.prepareToDraw(); ProfilePictures.cache.put(key, it) }
        }
    }
    return image
}

/** Profile photos decoded at their small size, a few of them. A new photo is a new file, so a new key. */
private object ProfilePictures {
    val cache = android.util.LruCache<String, ImageBitmap>(8)
}

/** [file] decoded at a power of two smaller, while its short side stays at least [size] pixels. */
internal fun decodeSampled(file: File, size: Int): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size) sample *= 2
    BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

/**
 * A picture that is to fill [w] by [h] of the screen, no larger than that takes: halving alone left one
 * of nearly twice the size in memory (99 MB for a photo behind Home, 256 for a panorama, more than a
 * canvas draws at all; speed critic, round 33). [crop] reads only the middle that shows, of a very wide
 * or very tall one. Never made larger than it is.
 */
internal fun decodeCover(file: File, w: Int, h: Int, crop: Boolean = false): android.graphics.Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val (bw, bh) = bounds.outWidth to bounds.outHeight
    if (bw <= 0 || bh <= 0) return@runCatching null
    val scale = maxOf(w.toFloat() / bw, h.toFloat() / bh).coerceAtMost(1f)
    val options = BitmapFactory.Options().apply {
        while (inSampleSize * 2 * scale <= 1f || inSampleSize == 0) inSampleSize = if (inSampleSize == 0) 1 else inSampleSize * 2
    }
    val left = scale * options.inSampleSize
    if (crop && bw.toFloat() * bh * scale * scale > w.toFloat() * h * 1.7f) {
        val across = w.toFloat() / h
        val (cw, ch) = if (bw > bh * across) (bh * across).toInt() to bh else bw to (bw / across).toInt()
        val middle = android.graphics.Rect((bw - cw) / 2, (bh - ch) / 2, (bw + cw) / 2, (bh + ch) / 2)
        @Suppress("DEPRECATION")
        val part = runCatching {
            val reader = android.graphics.BitmapRegionDecoder.newInstance(file.path, false)
            try { reader?.decodeRegion(middle, options) } finally { reader?.recycle() }
        }.getOrNull()
        if (part != null) return@runCatching part
    }
    if (left < 0.95f) options.apply { inScaled = true; inDensity = 10_000; inTargetDensity = (10_000 * left).toInt() + 1 }
    BitmapFactory.decodeFile(file.path, options)?.also { it.density = android.graphics.Bitmap.DENSITY_NONE }
}.getOrNull()

@Composable
private fun ProfileEditor(
    profile: HomeProfile,
    canDelete: Boolean,
    profiles: HomeProfiles,
    look: HomeLook,
    onDone: () -> Unit,
    onDelete: () -> Unit,
    onThemes: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var name by remember(profile.id) { mutableStateOf(profile.name) }
    var takingPhoto by remember { mutableStateOf(false) }
    var takingBackground by remember { mutableStateOf(false) }
    var takingDreamVideo by remember { mutableStateOf(false) }
    var takingVideo by remember { mutableStateOf(false) }
    var choosingWidgets by remember { mutableStateOf(false) }
    var choosingToday by remember { mutableStateOf(false) }
    val styleList = remember { FocusRequester() }
    LaunchedEffect(profile.id) {
        withFrameNanos { }
        runCatching { styleList.requestFocus() }
    }
    fun saveName() {
        val clean = name.trim()
        if (clean.isNotEmpty() && clean != profile.name) profiles.edit(profile.id) { it.copy(name = clean) }
    }
    fun change(edit: (HomeProfile) -> HomeProfile) {
        saveName()
        profiles.edit(profile.id, edit)
    }
    Column(
        modifier = Modifier
            .width(600.dp)
            .panelIn().homePanel(look, RoundedCornerShape(22.dp))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 26.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 6.dp)) {
            ProfileFace(profile.copy(name = name.ifBlank { profile.name }), Modifier.size(38.dp), letterSize = 17.sp)
            Column(Modifier.width(220.dp)) {
                NameField(name, look, onChange = { name = it.take(20) }, onDone = { saveName() })
            }
            Spacer(Modifier.weight(1f))
            PanelNote(profile.style.blurb, look, modifier = Modifier.width(200.dp))
        }
        // A style brings its own glass and layout, or the ones this profile chose for it before; the rows under it then change them
        // Neon Tokyo OS: the themes have a picker of their own that tries each one on Home
        if (onThemes != null) OptionRow("Theme", look) {
            PanelButton(osThemeShort(profile.style, ProfileOwn.light(profile)), look, primary = true, modifier = Modifier.focusRequester(styleList)) { saveName(); onThemes() }
            PanelButton("Browse themes", look) { saveName(); onThemes() }
        } else OptionRow("Style", look) {
            HomeStyle.choices.forEach { style ->
                PanelButton(
                    style.title,
                    look,
                    primary = style == profile.style,
                    modifier = if (style == profile.style) Modifier.focusRequester(styleList) else Modifier
                ) {
                    change { it.wearing(style) }
                }
            }
        }
        OptionRow("Glass", look) {
            HomeGlass.entries.forEach { glass ->
                PanelButton(glass.title, look, primary = glass == profile.glassLook) { change { it.copy(glass = glass) } }
            }
        }
        OptionRow("Watch & listen", look) {
            PanelButton("At the top", look, primary = !profile.watchDown) { change { it.copy(rowsDown = false) } }
            PanelButton("At the bottom", look, primary = profile.watchDown) { change { it.copy(rowsDown = true) } }
        }
        OptionRow("Consoles on Home", look) {
            PanelButton("Show", look, primary = profile.showConsoles) { change { it.copy(consolesOnHome = true) } }
            PanelButton("Hide", look, primary = !profile.showConsoles) { change { it.copy(consolesOnHome = false) } }
        }
        OptionRow("Names", look) {
            PanelButton("Always", look, primary = profile.namesAlways) { change { it.copy(names = true) } }
            PanelButton("In focus", look, primary = !profile.namesAlways) { change { it.copy(names = false) } }
        }
        OptionRow("Tiles", look) {
            PanelButton("Wide", look, primary = !profile.square) { change { it.copy(squareIcons = false) } }
            PanelButton("Square icons", look, primary = profile.square) { change { it.copy(squareIcons = true) } }
        }
        // How liquid glass tiles come forward in focus; the other glass keeps its own
        if (profile.glassLook == HomeGlass.Liquid) {
            OptionRow("Focus", look) {
                GlassFocus.choices.forEach { motion ->
                    PanelButton(motion.title, look, primary = motion == profile.focusMotion) { change { it.copy(focus = motion) } }
                }
            }
        }
        OptionRow("App icons", look) {
            IconPack.values().forEach { pack ->
                PanelButton(pack.title, look, primary = pack == profile.icons) { change { it.copy(icons = pack) } }
            }
        }
        // The remixes are of the apps' own icons, which the neon line icons are not, unless the
        // liquid glass shows the apps' own icons anyway
        if (profile.icons != IconPack.Neon || profile.glassLook == HomeGlass.Liquid) {
            OptionRow("Colours", look) {
                IconTint.values().filter { !it.osOnly || com.lumera.app.os.NeonOs.active }.forEach { tint ->
                    PanelButton(tint.title, look, primary = tint == profile.tint) { change { it.copy(tint = tint) } }
                }
            }
        }
        OptionRow("Widgets", look) {
            PanelButton("Under the clock", look) { choosingWidgets = true }
            PanelButton("Today cards", look) { choosingToday = true }
        }
        OptionRow("From your phone", look) {
            PanelButton("Photo", look) { takingPhoto = true }
            PanelButton("Background", look) { takingBackground = true }
            PanelButton("Background video", look) { takingVideo = true }
            PanelButton(if (profile.dreamVideo == null) "Screensaver video" else "New screensaver video", look) { takingDreamVideo = true }
        }
        // Removing a background deletes the file from the TV as well (HomeProfiles.update)
        if (profile.background != null || profile.dreamVideo != null) {
            OptionRow("", look) {
                if (profile.background != null) PanelButton("Remove background", look) { change { it.copy(background = null) } }
                if (profile.dreamVideo != null) PanelButton("Remove screensaver video", look) { change { it.copy(dreamVideo = null) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            PanelButton("Done", look, primary = true) {
                saveName()
                onDone()
            }
            if (canDelete) PanelButton("Remove profile", look, onClick = onDelete)
            Spacer(Modifier.weight(1f))
            PanelNote("Back closes", look)
        }
    }
    if (choosingWidgets) {
        HomeWidgetsDialog(profile, onDismiss = { choosingWidgets = false })
    }
    if (choosingToday) {
        HomeTodayDialog(profile, onDismiss = { choosingToday = false })
    }
    if (takingPhoto) {
        ProfilePhotoDialog(
            profileName = name,
            onDismissRequest = { takingPhoto = false },
            onPhotoChosen = { ref ->
                takingPhoto = false
                val saved = keepFile(context, profiles, ref)
                if (saved != null) profiles.edit(profile.id) { it.copy(photo = saved) }
            }
        )
    }
    if (takingVideo) {
        val target = remember { profiles.newFile("background", "mp4") }
        DreamVideoDialog(
            onDismissRequest = { takingVideo = false },
            onVideoSet = { profiles.edit(profile.id) { it.copy(background = target.absolutePath) } },
            target = target,
            background = true
        )
    }
    if (takingDreamVideo) {
        val target = remember { profiles.newFile("dream", "mp4") }
        DreamVideoDialog(
            onDismissRequest = { takingDreamVideo = false },
            onVideoSet = { profiles.edit(profile.id) { it.copy(dreamVideo = target.absolutePath) } },
            target = target
        )
    }
    if (takingBackground) {
        HomeBackgroundDialog(
            profileName = name,
            profiles = profiles,
            onDismiss = { takingBackground = false },
            onChosen = { path ->
                takingBackground = false
                profiles.edit(profile.id) { it.copy(background = path) }
            }
        )
    }
}

/**
 * Neon Tokyo OS: a sheet over a profile's own page in Settings ([which]: "name", "photo",
 * "background", "video", "dream", "widgets", "today"), each doing what the old editor's chips did.
 */
@Composable
internal fun ProfileSheet(which: String, profile: HomeProfile, profiles: HomeProfiles, onClose: () -> Unit) {
    val context = LocalContext.current
    when (which) {
        "name" -> OsNameSheet(
            title = "Name this profile",
            initial = profile.name,
            face = profile,
            onDone = { n -> profiles.edit(profile.id) { it.copy(name = n.take(20)) }; onClose() },
            onClose = onClose
        )
        "photo" -> ProfilePhotoDialog(
            profileName = profile.name,
            onDismissRequest = onClose,
            onPhotoChosen = { ref ->
                val saved = keepFile(context, profiles, ref)
                if (saved != null) profiles.edit(profile.id) { it.copy(photo = saved) }
                onClose()
            }
        )
        "background" -> HomeBackgroundDialog(
            profileName = profile.name,
            profiles = profiles,
            onDismiss = onClose,
            onChosen = { path ->
                profiles.edit(profile.id) { it.copy(background = path) }
                onClose()
            }
        )
        "video" -> {
            val target = remember { profiles.newFile("background", "mp4") }
            DreamVideoDialog(
                onDismissRequest = onClose,
                onVideoSet = { profiles.edit(profile.id) { it.copy(background = target.absolutePath) } },
                target = target,
                background = true
            )
        }
        "dream" -> {
            val target = remember { profiles.newFile("dream", "mp4") }
            DreamVideoDialog(
                onDismissRequest = onClose,
                onVideoSet = { profiles.edit(profile.id) { it.copy(dreamVideo = target.absolutePath) } },
                target = target
            )
        }
        "widgets" -> HomeWidgetsDialog(profile, onDismiss = onClose)
        "today" -> HomeTodayDialog(profile, onDismiss = onClose)
        else -> LaunchedEffect(Unit) { onClose() }
    }
}

/** Moves a photo the phone sent into the home profiles' own folder, so the app's profiles never tidy it away. */
/** A photo just sent for a profile, kept as its own; for the guided start. */
internal fun keepProfilePhoto(context: Context, profiles: HomeProfiles, ref: String): String? = keepFile(context, profiles, ref)

private fun keepFile(context: Context, profiles: HomeProfiles, avatarRef: String): String? {
    val source = ProfileAssets.customFile(avatarRef) ?: return null
    val target = profiles.newFile("photo")
    return runCatching {
        source.copyTo(target, overwrite = true)
        ProfilePhotos.delete(avatarRef)
        target.absolutePath
    }.getOrNull()
}

@Composable
private fun NameField(value: String, look: HomeLook, onChange: (String) -> Unit, onDone: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 20.sp, color = look.text),
        cursorBrush = SolidColor(look.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier
            .padding(top = 4.dp)
            .fillMaxWidth()
            .onFocusChanged {
                if (focused && !it.isFocused) onDone()
                focused = it.isFocused
            }
            .border(if (focused) 1.5.dp else 1.dp, if (focused) look.accent else look.text.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

/** A row of the profile editor: what it sets on the left, and its choices beside it. */
@Composable
private fun OptionRow(label: String, look: HomeLook, choices: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText(
            label,
            style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 10.5.sp, color = look.text.copy(alpha = 0.7f)),
            maxLines = 1,
            modifier = Modifier.width(122.dp)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) { choices() }
    }
}

@Composable
internal fun PanelTitle(text: String, look: HomeLook) {
    BasicText(
        text,
        style = TextStyle(
            fontFamily = look.font,
            fontWeight = look.weight,
            fontStyle = look.fontStyle,
            fontSize = 24.sp,
            letterSpacing = look.letterSpacing * 0.5f,
            color = look.text,
            shadow = if (look.glowingText) androidx.compose.ui.graphics.Shadow(look.accent.copy(alpha = 0.6f), blurRadius = 16f) else null
        )
    )
}

@Composable
internal fun PanelNote(text: String, look: HomeLook, modifier: Modifier = Modifier) {
    BasicText(
        osDots(text),
        // Neon Tokyo OS: secondary words are white at 60 %, no colour from the chrome (tvOS)
        style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 11.sp, letterSpacing = if (look.glassy) 0.2.sp else 0.8.sp, color = if (com.lumera.app.os.NeonOs.active) Color.White.copy(alpha = if (com.lumera.app.os.OsAccess.contrast) 0.85f else 0.6f) else look.dim),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/** Neon Tokyo OS: the cyan of a choice in use, as the OS's own accent (Games, the welcome's steps). */
internal val OsChosen = Color(0xFF39C4FF)

/** Neon Tokyo OS: one way to set a dot between words, a single space either side (critic round 17). */
internal fun osDots(text: String): String = if (com.lumera.app.os.NeonOs.active) text.replace(OsDotRun, " \u00B7 ") else text
private val OsDotRun = Regex(" {2,}\u00B7 {2,}")

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PanelButton(text: String, look: HomeLook, primary: Boolean = false, modifier: Modifier = Modifier, waiting: Boolean = false, /** A sheet's own button, as tall as its Done. */ sheet: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    if (look.glassy) {
        GlassButton(text, look, primary, modifier, waiting, sheet, onClick)
        return
    }
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) look.accent.copy(alpha = 0.22f) else look.text.copy(alpha = 0.07f),
            contentColor = look.text,
            focusedContainerColor = look.accent.copy(alpha = 0.32f),
            focusedContentColor = look.text
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(0.5.dp, look.text.copy(alpha = 0.2f)), shape = shape),
            focusedBorder = Border(BorderStroke(1.5.dp, look.accent), shape = shape)
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = look.accent.copy(alpha = 0.45f), elevation = 10.dp))
    ) {
        BasicText(
            text,
            style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 12.sp, color = look.text),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

/**
 * A menu's button in the look's glass: a quiet pane at rest, white with dark writing in focus (or
 * brighter glass for liquid glass), and a dot in the accent before the choice that is made.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GlassButton(text: String, look: HomeLook, primary: Boolean, modifier: Modifier, waiting: Boolean, sheet: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    var focused by remember { mutableStateOf(false) }
    // ([waiting]: the button the focus is on its way to, drawn lit before the panel's window has
    // the focus to give it: round 33's Motion panel stood with nothing lit on a slow box)
    val lit by animateFloatAsState(if (focused || waiting) 1f else 0f, tween(if (focused) 180 else 260), label = "ButtonLit")
    // Neon Tokyo OS: the choice in use is a clear white pill with its tick, at rest (round 33:
    // a tick in an unfilled pill read as less chosen than the pill beside it)
    val chosenOs = primary && com.lumera.app.os.NeonOs.active && text != "Done"
    // Neon Tokyo OS: a panel's Done is the one size every sheet's Done is (36 dp, 13 sp), never a
    // choice chip's (round 47: Done 32, 35 and 50 px tall across the panels and sheets)
    val sheetDone = com.lumera.app.os.NeonOs.active && (sheet || text == "Done")
    // Neon Tokyo OS: every button turns into a white plate in focus, liquid glass too (tvOS 26)
    val turnsWhite = look.glassMode != HomeGlass.Liquid || com.lumera.app.os.NeonOs.active
    Surface(
        onClick = onClick,
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f, pressedScale = 0.97f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = look.text,
            focusedContainerColor = Color.Transparent,
            focusedContentColor = look.text,
            pressedContainerColor = Color.Transparent,
            pressedContentColor = look.text
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .glassPane(look.glassMode, shape, lit = { lit }, white = turnsWhite)
                .then(
                    if (!chosenOs) Modifier
                    else Modifier.drawBehind {
                        val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                        val rest = 1f - lit
                        if (rest > 0f) {
                            // (what is chosen fills with the blue every switch has when on; white is
                            // the focus's alone, so the two never read as one: round t9 couldn't
                            // find the focus among the panel's white pills. "Off" chosen says what is
                            // off, not on: it keeps the clear pill, round 43)
                            // (held by something else, it is still the choice made: the same blue, further back; two
                            // looks of "chosen" stood in one panel, round 64)
                            val off = text == "Off"
                            if (off) drawRoundRect(Color.White.copy(alpha = 0.16f * rest), cornerRadius = r)
                            else drawRoundRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(com.lumera.app.os.OsOn.from, com.lumera.app.os.OsOn.to)), cornerRadius = r, alpha = 0.92f * rest)
                            val w = 1.dp.toPx()
                            drawRoundRect(
                                Color.White.copy(alpha = (if (off) 0.5f else 0.3f) * rest), topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                                size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w), cornerRadius = r,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(w)
                            )
                        }
                    }
                )
                .then(if (sheetDone) Modifier.height(36.dp).padding(horizontal = 20.dp) else Modifier.padding(horizontal = 11.dp, vertical = 6.dp))
        ) {
            // (Neon Tokyo OS: a lone Done closes, it chooses nothing, so it has no dot: round 21
            // found one panel's Done with it and the next one's without)
            if (primary && !(com.lumera.app.os.NeonOs.active && text == "Done")) {
                if (com.lumera.app.os.NeonOs.active) {
                    // Neon Tokyo OS: the choice in use carries the same plain tick as the Control
                    // Center's lists (round 25: a cyan dot here, a tick there, cyan "On" in Settings)
                    androidx.compose.foundation.Canvas(Modifier.size(10.dp)) {
                        val k = size.minDimension / 100f
                        val p = androidx.compose.ui.graphics.Path().apply { moveTo(16f * k, 54f * k); lineTo(40f * k, 76f * k); lineTo(86f * k, 26f * k) }
                        drawPath(
                            p, lerp(look.text, GlassInk, lit),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 13f * k, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                } else {
                    Box(Modifier.size(5.dp).background(if (turnsWhite && focused) GlassInk else look.accent, CircleShape))
                    Spacer(Modifier.width(6.dp))
                }
            }
            BasicText(
                text,
                // (a sheet's Done says itself by a firmer word, not by a frame of its own: round t6)
                style = TextStyle(fontFamily = look.font, fontWeight = if (sheetDone) FontWeight.SemiBold else look.weight, fontSize = if (sheetDone) 13.sp else 11.sp),
                color = { if (turnsWhite) lerp(look.text, GlassInk, lit) else look.text },
                maxLines = 1
            )
        }
    }
}
