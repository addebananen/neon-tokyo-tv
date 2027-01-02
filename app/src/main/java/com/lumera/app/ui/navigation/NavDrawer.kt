package com.lumera.app.ui.navigation

import androidx.activity.compose.BackHandler
import com.lumera.app.ui.theme.LocalTextMuted
import com.lumera.app.ui.theme.Glass
import com.lumera.app.ui.theme.isGlass
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.R
import com.lumera.app.data.model.ProfileEntity
import com.lumera.app.ui.profiles.ProfileAssets
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import com.lumera.app.ui.motion.animatedWidth
import coil.request.ImageRequest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState

enum class NavDestination(
    @DrawableRes val iconRes: Int,
    val label: String,
    val iconSize: Dp = 20.dp
) {
    Home(R.drawable.home_icon, "Home", iconSize = 21.dp),
    Movies(R.drawable.movies_icon, "Movies"),
    Series(R.drawable.series_icon, "Series"),
    LiveTv(R.drawable.livetv_icon, "Live TV"),
    Watchlist(R.drawable.watchlist_icon, "Watchlist"),
    Search(R.drawable.search_icon, "Search"),
    Profile(R.drawable.profile_icon, "Profile", iconSize = 18.dp),
    Settings(R.drawable.settings_icon, "Settings"),
    Exit(R.drawable.exit_icon, "Exit", iconSize = 21.dp)
}

@Composable
fun NavDrawer(
    currentDestination: NavDestination,
    currentProfile: ProfileEntity?,
    drawerRequesters: Map<NavDestination, FocusRequester>,
    onNavigate: (NavDestination) -> Unit,
    onClose: () -> Unit,
    hidden: Boolean = false,
    content: @Composable () -> Unit
) {
    var isMenuFocused by remember { mutableStateOf(false) }

    // Read while measuring, so the menu sliding open never recomposes it on every frame
    val width = animateDpAsState(
        targetValue = if (isMenuFocused) 200.dp else 80.dp,
        label = "NavWidth",
        animationSpec = tween(300)
    )

    // VISIBILITY ANIMATION:
    val extraItemsAlpha by animateFloatAsState(
        targetValue = if (isMenuFocused) 1f else 0f,
        label = "ExtraItemsAlpha",
        animationSpec = tween(300)
    )

    // Standard BackHandler for when the drawer container is focused
    BackHandler(enabled = isMenuFocused) {
        onClose()
    }

    val showStaticMask = currentDestination in listOf(
        NavDestination.Home,
        NavDestination.Movies,
        NavDestination.Series,
        NavDestination.Watchlist
    )

    Box(modifier = Modifier.fillMaxSize()) {

        // LAYER 1: Content
        // (OS: the page steps aside for the open menu, whole: a shade over it let its words read
        // through "Home" and "Change Profile" (whole-OS critic round 62), and faded where it stood
        // it left cut words beside the menu, "URDER OF" (critic film round 67). Only its own dark
        // margin goes under the menu, and melts there. A layer of its own only while it is open)
        val away = animateFloatAsState(
            targetValue = if (com.lumera.app.os.NeonOs.active && isMenuFocused && !hidden) 1f else 0f,
            animationSpec = tween(if (isMenuFocused) 240 else 200, easing = FastOutSlowInEasing), label = "PageAway"
        )
        val awayAtAll by remember { derivedStateOf { away.value > 0f } }
        // (one box either way: a page is never moved to another as the menu opens)
        Box(
            modifier = Modifier.fillMaxSize()
                .graphicsLayer {
                    translationX = PAGE_ASIDE.toPx() * away.value
                    compositingStrategy = if (awayAtAll) androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                        else androidx.compose.ui.graphics.CompositingStrategy.Auto
                }
                .drawWithContent {
                    drawContent()
                    if (!awayAtAll) return@drawWithContent
                    val gone = Color.Black.copy(alpha = 1f - away.value)
                    drawRect(
                        Brush.horizontalGradient(0f to gone, 0.5f to gone, 1f to Color.Black, startX = 0f, endX = 112.dp.toPx()),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                    )
                }
        ) {
            content()
        }

        // LAYER 2: Static Hero Mask
        val backgroundColor = MaterialTheme.colorScheme.background
        if (showStaticMask) {
            Box(
                modifier = Modifier
                    .width(400.dp)
                    .fillMaxHeight()
                    .zIndex(1f)
                    .background(
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.0f to backgroundColor.copy(alpha = 0.8f),
                                0.12f to backgroundColor.copy(alpha = 0.72f),
                                0.25f to backgroundColor.copy(alpha = 0.62f),
                                0.38f to backgroundColor.copy(alpha = 0.50f),
                                0.50f to backgroundColor.copy(alpha = 0.38f),
                                0.65f to backgroundColor.copy(alpha = 0.24f),
                                0.78f to backgroundColor.copy(alpha = 0.13f),
                                0.90f to backgroundColor.copy(alpha = 0.05f),
                                1.0f to Color.Transparent
                            ),
                            startX = 0f,
                            // (OS: gone before the rows' first card, 150 of 1280: past it, it greyed
                            // the focused card's first half and the row heads' first letters,
                            // critic film round 65)
                            endX = if (com.lumera.app.os.NeonOs.active) with(androidx.compose.ui.platform.LocalDensity.current) { 112.dp.toPx() } else 350f
                        )
                    )
            )
        }

        // LAYER 3: Dynamic Expansion Shadow
        androidx.compose.animation.AnimatedVisibility(
            visible = isMenuFocused && !hidden,
            enter = androidx.compose.animation.fadeIn(animationSpec = tween(300)),
            exit = androidx.compose.animation.fadeOut(animationSpec = tween(300)),
            modifier = Modifier.zIndex(1.5f).fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        // (OS: behind the menu's own width alone, gone where the page that stepped
                        // aside begins, so its words stand as clear as before)
                        if (com.lumera.app.os.NeonOs.active) Brush.horizontalGradient(
                            0.0f to backgroundColor.copy(alpha = 0.97f),
                            0.56f to backgroundColor.copy(alpha = 0.93f),
                            0.8f to backgroundColor.copy(alpha = 0.55f),
                            1.0f to backgroundColor.copy(alpha = 0f),
                            startX = 0f,
                            endX = with(androidx.compose.ui.platform.LocalDensity.current) { 248.dp.toPx() }
                        ) else Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.0f to backgroundColor.copy(alpha = 0.95f),
                                0.12f to backgroundColor.copy(alpha = 0.90f),
                                0.25f to backgroundColor.copy(alpha = 0.82f),
                                0.38f to backgroundColor.copy(alpha = 0.70f),
                                0.50f to backgroundColor.copy(alpha = 0.55f),
                                0.65f to backgroundColor.copy(alpha = 0.38f),
                                0.78f to backgroundColor.copy(alpha = 0.20f),
                                0.90f to backgroundColor.copy(alpha = 0.08f),
                                1.0f to Color.Transparent
                            ),
                            startX = 0f,
                            endX = if (com.lumera.app.os.NeonOs.active) with(androidx.compose.ui.platform.LocalDensity.current) { 520.dp.toPx() } else 900f
                        )
                    )
            )
        }

        // Noise overlay to reduce gradient banding on budget panels
        com.lumera.app.ui.components.NoiseOverlay(modifier = Modifier.zIndex(1.6f))

        // LAYER 4: Interactive Drawer
        // (Neon Tokyo OS: under a menu over the page the rail goes back with the page, so the menu
        // is the one lit thing: it stood at full white beside the dimmed page, whole-OS round 55)
        val railBack by animateFloatAsState(
            targetValue = if (com.lumera.app.os.NeonOs.active && OsRailDim.depth.intValue > 0) 0.28f else 1f,
            label = "RailBack",
            animationSpec = tween(220)
        )
        Box(
            modifier = Modifier
                .animatedWidth(width)
                .fillMaxHeight()
                .zIndex(2f)
                // (hidden: the page stands alone; the menu stays composed, so its requesters
                // never throw, but isn't drawn, and the page doesn't send the focus to it)
                .graphicsLayer { alpha = if (hidden) 0f else railBack }
                .onFocusChanged { isMenuFocused = it.hasFocus }
                .padding(top = 30.dp, bottom = 30.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .focusGroup(),
                horizontalAlignment = Alignment.Start
            ) {

                // Helper to apply focus logic cleanly
                @Composable
                fun DrawerItem(dest: NavDestination, label: String? = null) {
                    val isSelected = currentDestination == dest

                    SidebarItem(
                        screen = dest,
                        customLabel = label,
                        isSelected = isSelected,
                        isMenuExpanded = isMenuFocused,
                        isDrawerActive = isMenuFocused,
                        onNavigate = onNavigate,
                        modifier = Modifier
                            .focusRequester(drawerRequesters[dest]!!)
                            .onPreviewKeyEvent {
                                if (it.type == KeyEventType.KeyDown) {
                                    if (it.key == Key.DirectionRight || it.key == Key.Back) {
                                        onClose()
                                        true
                                    } else {
                                        // (nothing lies left of the menu: handed on, Android looked for
                                        // something itself and put the focus on Search's last filter,
                                        // below the screen's edge. The OS plays its edge sound by it)
                                        it.key == Key.DirectionLeft && !com.lumera.app.os.NeonOs.active
                                    }
                                } else {
                                    false
                                }
                            }
                    )
                }

                // 1. Profile Avatar (Custom component)
                Column(
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    // The photo of who is watching stays in the corner with the menu closed too
                    Box {
                        ProfileAvatarItem(
                            profile = currentProfile,
                            isMenuExpanded = isMenuFocused,
                            onNavigate = { onNavigate(NavDestination.Profile) },
                            modifier = Modifier
                                .focusRequester(drawerRequesters[NavDestination.Profile]!!)
                                .onPreviewKeyEvent {
                                    if (it.type == KeyEventType.KeyDown) {
                                        if (it.key == Key.DirectionRight || it.key == Key.Back) {
                                            onClose()
                                            true
                                        } else {
                                            it.key == Key.DirectionLeft && !com.lumera.app.os.NeonOs.active
                                        }
                                    } else {
                                        false
                                    }
                                }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // 2. Search
                DrawerItem(NavDestination.Search)

                Spacer(modifier = Modifier.weight(1f))

                // Middle Items
                DrawerItem(NavDestination.Home)
                Spacer(modifier = Modifier.height(4.dp))
                DrawerItem(NavDestination.Movies)
                Spacer(modifier = Modifier.height(4.dp))
                DrawerItem(NavDestination.Series)
                Spacer(modifier = Modifier.height(4.dp))
                DrawerItem(NavDestination.LiveTv)
                Spacer(modifier = Modifier.height(4.dp))
                DrawerItem(NavDestination.Watchlist)

                Spacer(modifier = Modifier.weight(1f))

                // Bottom Section: Settings & Exit
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.Center
                ) {
                    // Settings (Invisible when collapsed)
                    Box(modifier = Modifier.graphicsLayer { alpha = extraItemsAlpha }) {
                        DrawerItem(NavDestination.Settings)
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Exit (Invisible when collapsed)
                    Box(modifier = Modifier.graphicsLayer { alpha = extraItemsAlpha }) {
                        DrawerItem(NavDestination.Exit)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SidebarItem(
    screen: NavDestination,
    customLabel: String? = null,
    isSelected: Boolean,
    isMenuExpanded: Boolean,
    isDrawerActive: Boolean,
    onNavigate: (NavDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val accentColor = MaterialTheme.colorScheme.primary
    val glass = isGlass
    // (Neon Tokyo OS: a tab rested on is read before OK)
    if (isFocused && com.lumera.app.os.NeonOs.active) LaunchedEffect(screen) { kotlinx.coroutines.delay(250); com.lumera.app.OsTabAhead.rested?.invoke(screen) }

    val showIndicator = if (isDrawerActive) isFocused else isSelected

    // On glass the focused row is a white capsule, so its writing turns dark
    val contentColor by animateColorAsState(
        targetValue = when {
            glass && isFocused -> Glass.OnFocused
            // (Neon Tokyo OS: the page you are on in the look's own light, its disc alone was
            // barely lighter than the rail on Ice, Ember and Sakura, critic film round 19)
            glass && showIndicator && !isDrawerActive && com.lumera.app.os.NeonOs.active -> androidx.compose.ui.graphics.lerp(Color.White, accentColor, 0.45f)
            showIndicator -> Color.White
            // (OS: a third of the way to white from the look's muted ink: on Midnight and Ice the
            // grey icons sank into the rail, critic film round 29)
            com.lumera.app.os.NeonOs.active -> androidx.compose.ui.graphics.lerp(LocalTextMuted.current, Color.White, 0.35f)
            else -> LocalTextMuted.current
        },
        label = "contentColor"
    )

    val iconStartPadding = 20.dp

    val indicatorWidth = animateDpAsState(
        targetValue = if (showIndicator) 4.dp else 0.dp,
        label = "IndicatorWidth"
    )

    val textScale by animateFloatAsState(
        targetValue = if (isFocused && !glass) 1.15f else 1.0f,
        label = "TextScale"
    )

    val textAlpha by animateFloatAsState(
        targetValue = if (isMenuExpanded) 1f else 0f,
        animationSpec = tween(300),
        label = "TextAlpha"
    )
    val textOffset by animateFloatAsState(
        targetValue = if (isMenuExpanded) 0f else -20f,
        animationSpec = tween(300),
        label = "TextOffset"
    )

    // (Neon Tokyo OS: "Films", the one word the OS has for them, critic round 1)
    val displayText = customLabel ?: if (com.lumera.app.os.NeonOs.active && screen == NavDestination.Movies) "Films" else screen.label

    // The glass capsule sits in from the edges, the icon staying where the narrow menu has it
    val inset = if (glass) 10.dp else 0.dp
    Box(
        modifier = modifier
            .height(50.dp)
            .fillMaxWidth()
    ) {
        // Neon Tokyo OS: in the narrow menu the capsule is a round mark centred on the icon (it
        // reached past it to the menu's edge, the icon sitting 13 px left of its middle), and it
        // widens with the menu
        val osNarrow = glass && com.lumera.app.os.NeonOs.active
        val wide by animateFloatAsState(if (isMenuExpanded || !osNarrow) 1f else 0f, tween(300), label = "capsuleWide")
        // (4 dp in when open: at 10 the icon stood 2 px from its pill's edge, critic film round 66)
        val railIn = if (osNarrow) 4.dp else 0.dp
        Surface(
            onClick = { onNavigate(screen) },
            modifier = Modifier
                .fillMaxHeight()
                .then(
                    if (osNarrow) Modifier.layout { m, c ->
                        val full = c.maxWidth
                        val narrow = ((iconStartPadding + screen.iconSize / 2) * 2).roundToPx().coerceAtMost(full)
                        val w = (narrow + (full - narrow) * wide).toInt()
                        val placeable = m.measure(c.copy(minWidth = w, maxWidth = w))
                        layout(w, placeable.height) { placeable.place(0, 0) }
                    } else Modifier.fillMaxWidth()
                )
                // (the open menu's capsule further in, inside title-safe: lifted on focus it began
                // 6 px from the screen's edge; the icon keeps its place, critic film round 29)
                .padding(start = inset + railIn * wide, end = inset, top = if (glass) 3.dp else 0.dp, bottom = if (glass) 3.dp else 0.dp)
                .onFocusChanged { isFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(if (glass) CircleShape else RoundedCornerShape(12.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = if (glass) Glass.LIFT_SMALL else 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                // Neon Tokyo OS: the page you are on keeps a faint capsule of its own, so the menu
                // always says where you are, focus or not
                // (22 % white, a breath of the look's colour: on the light looks the look-tinted
                // capsule vanished into the page, critic film round 5)
                containerColor = if (glass && isSelected && com.lumera.app.os.NeonOs.active) androidx.compose.ui.graphics.lerp(Color.White, accentColor, 0.4f).copy(alpha = 0.3f) else Color.Transparent,
                focusedContainerColor = if (glass) Glass.PaneFocused else Color.Transparent,
                pressedContainerColor = if (glass) Glass.PaneFocused else Color.Transparent,
                contentColor = contentColor,
                focusedContentColor = if (glass) Glass.OnFocused else Color.White
            )
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                Icon(
                    painter = painterResource(id = screen.iconRes),
                    contentDescription = displayText,
                    tint = contentColor,
                    modifier = Modifier
                        .padding(start = (iconStartPadding - inset - railIn * wide).coerceAtLeast(0.dp))
                        .size(screen.iconSize)
                )

                Text(
                    text = displayText,
                    fontSize = if (glass) 15.sp else 13.sp,
                    fontWeight = if (glass) androidx.compose.ui.text.font.FontWeight.Medium else null,
                    color = contentColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    modifier = Modifier
                        .padding(start = 16.dp)
                        .graphicsLayer {
                            scaleX = textScale
                            scaleY = textScale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            alpha = textAlpha
                            translationX = textOffset
                        }
                )
            }
        }

        // Soft neon bloom behind the indicator bar; glass marks the page with its capsule alone
        if (!glass) Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .height(40.dp)
                .animatedWidth(indicatorWidth, times = 7f)
                .zIndex(9f)
                .background(
                    Brush.horizontalGradient(listOf(accentColor.copy(alpha = 0.32f), Color.Transparent))
                )
        )
        if (!glass) Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .height(22.dp)
                .animatedWidth(indicatorWidth)
                .zIndex(10f)
                .background(
                    color = accentColor,
                    shape = RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp)
                )
        )
    }
}

/**
 * The photo of the profile watching, on its own in the top left corner where the side menu has
 * it, for the screens that show no menu: details and grids. It can't be focused.
 */
@Composable
fun ProfileBadge(profile: ProfileEntity?, modifier: Modifier = Modifier) {
    val avatarSource = profile?.let { ProfileAssets.getAvatarSource(it.avatarRef) } ?: return
    val context = LocalContext.current
    // (Neon Tokyo OS: nothing until the face is there, where a grey disc stood alone on a page just opening)
    var drawn by remember(avatarSource) { mutableStateOf(!com.lumera.app.os.NeonOs.active) }
    Box(
        modifier = modifier
            .padding(start = 15.dp, top = 40.dp)
            .size(30.dp)
            .clip(CircleShape)
            .background(if (drawn) Color(0xFF1A1A1A) else Color.Transparent)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context).data(avatarSource).size(100, 100).crossfade(true).build(),
            contentDescription = profile.name,
            contentScale = ContentScale.Crop,
            onSuccess = { drawn = true },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun ProfileAvatarItem(
    profile: ProfileEntity?,
    isMenuExpanded: Boolean,
    isDrawerActive: Boolean = true,
    onNavigate: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val accentColor = MaterialTheme.colorScheme.primary
    val context = LocalContext.current
    
    val showIndicator = if (isDrawerActive) isFocused else false
    
    val contentColor by animateColorAsState(
        targetValue = if (showIndicator) Color.White else LocalTextMuted.current,
        label = "contentColor"
    )
    
    val borderColor by animateColorAsState(
        targetValue = if (showIndicator) (if (isGlass) Color.White else accentColor) else Color.Transparent,
        animationSpec = tween(200),
        label = "borderColor"
    )
    
    val avatarScale by animateFloatAsState(
        targetValue = if (isFocused) 1.15f else 1.0f,
        animationSpec = tween(200),
        label = "avatarScale"
    )
    
    val textScale by animateFloatAsState(
        targetValue = if (isFocused) 1.15f else 1.0f,
        label = "TextScale"
    )
    
    // Text only appears when profile item is focused
    val textAlpha by animateFloatAsState(
        targetValue = if (isFocused) 1f else 0f,
        animationSpec = tween(200),
        label = "TextAlpha"
    )
    
    val textOffset by animateFloatAsState(
        targetValue = if (isFocused) 0f else -20f,
        animationSpec = tween(200),
        label = "TextOffset"
    )
    
    val avatarSource = profile?.let { ProfileAssets.getAvatarSource(it.avatarRef) }
    val displayName = profile?.name ?: "Profile"
    
    Box(
        modifier = modifier
            .height(50.dp)
            .fillMaxWidth()
    ) {
        Surface(
            onClick = onNavigate,
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { isFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                pressedContainerColor = Color.Transparent,
                contentColor = contentColor,
                focusedContentColor = Color.White
            )
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                // Avatar circle with border on focus
                Box(
                    modifier = Modifier
                        .padding(start = 15.dp)
                        .size(30.dp)
                        .graphicsLayer {
                            scaleX = avatarScale
                            scaleY = avatarScale
                        }
                        .clip(CircleShape)
                        .border(2.dp, borderColor, CircleShape)
                        .background(Color(0xFF1A1A1A))
                ) {
                    if (avatarSource != null) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(avatarSource)
                                .size(100, 100)
                                .crossfade(true)
                                .build(),
                            contentDescription = "Profile Avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                
                // Profile name and Change Profile text
                Column(
                    verticalArrangement = Arrangement.spacedBy((-12).dp),
                    modifier = Modifier
                        .padding(start = 16.dp)
                        .graphicsLayer {
                            scaleX = textScale
                            scaleY = textScale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            alpha = textAlpha
                            translationX = textOffset
                        }
                ) {
                    Text(
                        text = displayName,
                        fontSize = 13.sp,
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Visible
                    )
                    Text(
                        text = "Change Profile",
                        fontSize = 10.sp,
                        color = contentColor.copy(alpha = 0.7f),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Visible
                    )
                }
            }
        }
    }
}

/**
 * Neon Tokyo OS: how many menus stand over the page now (the title menu, a choice sheet); while
 * any does, the rail dims with the page under it.
 */
object OsRailDim {
    val depth = androidx.compose.runtime.mutableIntStateOf(0)

    /** Holds the rail dimmed while the calling menu is on screen. */
    @Composable
    fun While() {
        androidx.compose.runtime.DisposableEffect(Unit) {
            depth.intValue++
            onDispose { depth.intValue = (depth.intValue - 1).coerceAtLeast(0) }
        }
    }
}

/** How far a page steps to the right for the open menu: its text line clear of the menu's pills. */
private val PAGE_ASIDE = 116.dp
