package com.lumera.app.ui.profiles

import com.lumera.app.os.osLabelSpaced
import com.lumera.app.ui.theme.themed

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import com.lumera.app.ui.settings.ThemeEditorScreen
import com.lumera.app.R
import com.lumera.app.data.model.ProfileEntity
import com.lumera.app.data.model.ThemeEntity
import com.lumera.app.ui.addons.VoidButton
import com.lumera.app.ui.addons.VoidInput
import com.lumera.app.ui.components.CenterCarouselRow
import com.lumera.app.ui.components.NeonPalette
import com.lumera.app.ui.components.NeonSkylineBackdrop
import com.lumera.app.ui.components.NeonText
import com.lumera.app.ui.components.NeonType
import com.lumera.app.ui.components.neonPanel
import com.lumera.app.ui.home.DpadRepeatGate
import com.lumera.app.ui.theme.DefaultThemes
import com.lumera.app.ui.theme.Glass
import com.lumera.app.ui.theme.isGlass
import com.lumera.app.ui.components.DeepBlueBackdrop
import com.lumera.app.ui.theme.LumeraTheme
import com.lumera.app.ui.theme.ThemeManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext

private const val PROFILE_HORIZONTAL_REPEAT_INTERVAL_MS = 150L

@Composable
fun ProfileScreen(
    profiles: List<ProfileEntity>,
    onProfileSelected: (ProfileEntity) -> Unit,
    viewModel: ProfileViewModel = hiltViewModel()
) {
    val wizardStep by viewModel.wizardStep.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    val isWelcome = wizardStep == 0 && profiles.isEmpty()
    val glass = isGlass
    Box(modifier = Modifier.fillMaxSize()) {
        // The skyline stays put while the steps fade over it; it dims on screens with more to read.
        // Who last watched in a glass theme comes back to the deep blue instead.
        if (glass) DeepBlueBackdrop() else NeonSkylineBackdrop(
            dim = when {
                isLoading -> 0.75f
                isWelcome -> 0.05f
                wizardStep == 0 -> 0.45f
                else -> 0.62f
            },
            leftScrim = !isLoading && isWelcome
        )

        // While loading only the backdrop shows, so the WelcomeView never flashes
        if (!isLoading) {
            AnimatedContent(
                targetState = wizardStep,
                transitionSpec = { fadeIn(tween(500)) togetherWith fadeOut(tween(300)) },
                label = "ProfileFlow"
            ) { step ->
                when (step) {
                    0 -> {
                        // ZERO STATE or SELECTOR
                        if (profiles.isEmpty()) {
                            WelcomeView(
                                onStart = { viewModel.startWizard() },
                                onTrakt = if (com.lumera.app.os.NeonOs.active && viewModel.traktAvailable) ({ viewModel.startWizard(withTrakt = true) }) else null
                            )
                        } else {
                            ProfileSelectorView(
                                profiles = profiles,
                                onSelect = onProfileSelected,
                                onAdd = { viewModel.startWizard() },
                                onEdit = { viewModel.startEditWizard(it) },
                                onDelete = { viewModel.deleteProfile(it.id) },
                                viewModel = viewModel
                            )
                        }
                    }
                    1 -> WizardNameStep(
                        initialName = viewModel.tempName,
                        onNext = { viewModel.setWizardName(it) },
                        onCancel = { viewModel.cancelWizard() }
                    )
                    2 -> WizardAvatarStep(
                        profileName = viewModel.tempName,
                        selectedAvatarRef = viewModel.chosenAvatarRef,
                        onNext = { viewModel.setWizardAvatar(it) },
                        onBack = { viewModel.goBackStep() }
                    )
                    3 -> WizardThemeStep(
                        onFinish = { viewModel.setWizardTheme(it) },
                        onBack = { viewModel.goBackStep() }
                    )
                    4 -> {
                        val trakt by viewModel.traktState.collectAsState()
                        OsTraktLinkStep(
                            state = trakt,
                            onRetry = { viewModel.startTraktLink() },
                            onDone = { viewModel.finishTraktLink() }
                        )
                    }
                }
            }
        }

    }
}


// --- 1. WELCOME VIEW ---
@Composable
fun WelcomeView(onStart: () -> Unit, onTrakt: (() -> Unit)? = null) {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); requester.requestFocus() }

    Box(modifier = Modifier.fillMaxSize()) {
        if (com.lumera.app.os.NeonOs.active) {
            // Neon Tokyo OS: the first thing seen is Home's own Deep Blue, the girl in the light
            // standing off to the right, deep night under the words on the left
            Image(
                painter = painterResource(com.lumera.app.R.drawable.home_style_deepblue),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = 1.4f
                    scaleY = 1.4f
                    translationX = size.width * 0.18f
                }
            )
            Box(
                Modifier.fillMaxSize().drawBehind {
                    drawRect(Brush.horizontalGradient(0f to Color(0xF2040A1C), 0.38f to Color(0xB3040A1C), 0.62f to Color(0x1A040A1C), 1f to Color.Transparent))
                    drawRect(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color(0x99040A1C)))
                }
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 96.dp)
                .widthIn(max = 520.dp)
        ) {
            NeonText("WELCOME TO", style = NeonType.eyebrow(15.sp).themed().osLabelSpaced(3.5f))
            Spacer(Modifier.height(6.dp))
            if (com.lumera.app.os.NeonOs.active) OsNeonWordmark()
            else NeonText("NEON TOKYO", style = NeonType.display(64.sp).themed())
            Spacer(Modifier.height(14.dp))
            Text(
                "Films, series and anime, after dark.",
                style = MaterialTheme.typography.titleMedium,
                color = if (com.lumera.app.os.NeonOs.active) Color.White.copy(alpha = 0.7f) else NeonPalette.Lilac
            )
            Spacer(Modifier.height(40.dp))

            if (com.lumera.app.os.NeonOs.active) {
                // (and a second way in for who already keeps a history: Trakt, linked once the
                // profile is made, so its rows are theirs from the first Home, critic film round 20:
                // "Create profile" was the only way in)
                var traktFocused by remember { mutableStateOf(false) }
                // (the first pill grows from its left edge, so in focus it keeps the text column's
                // line; from its centre it stood 7 px out of it, critic film round 24)
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                    OsPill(
                        "Create profile", onClick = onStart, modifier = Modifier.focusRequester(requester),
                        growFrom = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    )
                    if (onTrakt != null) OsPill("I use Trakt", onClick = onTrakt, modifier = Modifier.onFocusChanged { traktFocused = it.isFocused })
                }
                // (what the way in focus leads to, so it reads as a short start and not a gate,
                // critic film round 19: the welcome offered a single path and said nothing of it;
                // round 22: the line spoke of Create profile also with I use Trakt in focus)
                Spacer(Modifier.height(16.dp))
                androidx.compose.animation.Crossfade(targetState = traktFocused, animationSpec = tween(160), label = "welcomeLine") { trakt ->
                    Text(
                        if (trakt) "The same three steps, then your history from Trakt" else "Three short steps: your name, a picture and a look",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                        // (.66: at .5 over the film's light it was still faint, critic film round 25)
                        color = Color.White.copy(alpha = 0.66f)
                    )
                }
            } else {
                VoidButton(
                    text = "Create First Profile",
                    onClick = onStart,
                    isPrimary = true,
                    modifier = Modifier.width(260.dp),
                    focusRequester = requester
                )
            }
        }
    }
}

/**
 * Neon Tokyo OS: after the welcome's "I use Trakt" and the profile's three steps, its Trakt link:
 * the code to scan (or trakt.tv/activate) and the short code to type there, then on.
 */
@Composable
private fun OsTraktLinkStep(state: com.lumera.app.data.trakt.DeviceAuthState, onRetry: () -> Unit, onDone: () -> Unit) {
    val first = remember { FocusRequester() }
    BackHandler { onDone() }
    val waiting = state as? com.lumera.app.data.trakt.DeviceAuthState.WaitingForUser
    val linked = state is com.lumera.app.data.trakt.DeviceAuthState.Success
    val failed = state is com.lumera.app.data.trakt.DeviceAuthState.Error || state is com.lumera.app.data.trakt.DeviceAuthState.Expired
    // (the lead key takes the focus again when the keys change: "Try again" comes in front)
    LaunchedEffect(failed, linked) { delay(120); runCatching { first.requestFocus() } }
    // linked: a moment to read it, then on to the profiles
    LaunchedEffect(linked) { if (linked) { android.util.Log.i("NeonProfiles", "trakt linked"); delay(1_800); onDone() } }
    val qr = remember(waiting?.verificationUrl) {
        waiting?.verificationUrl?.let { qrCode(it, 360) }?.asImageBitmap()
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // (after "Step 1 of 3" and on, a "Step 4 of 4" counted the steps two ways: whole-OS round 55)
        Text("One last step", fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 15.sp, color = Color.White.copy(alpha = 0.6f))
        Spacer(Modifier.height(8.dp))
        Text(
            "Bring your history from Trakt",
            fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 30.sp, fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "What you have watched, rated and saved, in your rows from the first Home",
            fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 15.sp,
            color = Color.White.copy(alpha = 0.6f)
        )
        Spacer(Modifier.height(30.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(180.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(180.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (qr != null) Color.White else Color(0x330B1A33))
            ) {
                if (qr != null) androidx.compose.foundation.Image(qr, contentDescription = "Code for trakt.tv/activate", modifier = Modifier.fillMaxSize().padding(10.dp))
                else if (!failed && !linked) androidx.compose.material3.CircularProgressIndicator(color = Color.White.copy(alpha = 0.8f), strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.width(36.dp))
            Column(Modifier.width(380.dp)) {
                Text(
                    "Scan it, or go to " + (waiting?.verificationUrl?.removePrefix("https://")?.removePrefix("http://") ?: "trakt.tv/activate"),
                    fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 16.sp,
                    color = Color.White.copy(alpha = 0.78f)
                )
                Spacer(Modifier.height(10.dp))
                Text("and type this code there", fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 16.sp, color = Color.White.copy(alpha = 0.78f))
                Spacer(Modifier.height(14.dp))
                Text(
                    waiting?.userCode ?: "········",
                    fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 44.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = 6.sp, color = if (waiting != null) Color.White else Color.White.copy(alpha = 0.25f),
                    maxLines = 1
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    when {
                        linked -> "Linked. Your history comes over as you start"
                        state is com.lumera.app.data.trakt.DeviceAuthState.Expired -> "The code ran out. Get a new one"
                        failed -> "Trakt didn't answer. Try again"
                        waiting != null -> "Waiting for Trakt…"
                        else -> "Getting a code…"
                    },
                    fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 15.sp,
                    color = if (linked) NeonPalette.Cyan else if (failed) Color(0xFFFF9A9A) else Color.White.copy(alpha = 0.55f)
                )
            }
        }
        Spacer(Modifier.height(34.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (failed) OsPill("Try again", onClick = onRetry, modifier = Modifier.focusRequester(first))
            OsPill(if (linked) "Continue" else "Skip for now", onClick = onDone, modifier = if (failed) Modifier else Modifier.focusRequester(first))
        }
    }
}

/** Neon Tokyo OS: the OS's own button, a white pill in focus and quiet glass out of it. */
@Composable
private fun OsPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    growFrom: androidx.compose.ui.graphics.TransformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
) {
    var focused by remember { mutableStateOf(false) }
    val lift by animateFloatAsState(if (focused) 1.06f else 1f, tween(160), label = "pill")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer { scaleX = lift; scaleY = lift; transformOrigin = growFrom }
            // (the size of the OS's other lead pills, a title page's Play and the player's
            // Continue watching: at 56 dp and 220 wide it stood a size above them, critic film round 3)
            .height(50.dp)
            .widthIn(min = 180.dp)
            .clip(RoundedCornerShape(25.dp))
            // (a firmer glass at rest, so the second key reads as a key over the bright sea:
            // its rim all but went, critic film round 26)
            .background(if (focused) Color(0xFFF4FBFF) else Color(0x590B1A33))
            .border(1.5.dp, Color.White.copy(alpha = if (focused) 0f else 0.42f), RoundedCornerShape(25.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 30.dp)
    ) {
        Text(
            text,
            fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
            color = if (focused) Color(0xFF0B1220) else Color.White
        )
    }
}

// --- 2. SELECTOR VIEW ---
@Composable
fun ProfileSelectorView(
    profiles: List<ProfileEntity>,
    onSelect: (ProfileEntity) -> Unit,
    onAdd: () -> Unit,
    onEdit: (ProfileEntity) -> Unit,
    onDelete: (ProfileEntity) -> Unit,
    viewModel: ProfileViewModel
) {
    var activeProfileForOptions by remember { mutableStateOf<ProfileEntity?>(null) }
    var photoTargetProfile by remember { mutableStateOf<ProfileEntity?>(null) }
    val preparingProfileId by viewModel.preparingProfileId.collectAsState()
    val themeColors by viewModel.themeColors.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // (OS: the welcome's own spaced capitals, in its cyan, small: a plain grey "Neon Tokyo" read
        // as another app's, critic film round 28)
        if (com.lumera.app.os.NeonOs.active) NeonText("NEON TOKYO", style = NeonType.eyebrow(color = NeonPalette.Cyan.copy(alpha = 0.9f)).themed().copy(letterSpacing = 4.sp))
        else NeonText(if (isGlass) "Neon Tokyo" else "NEON TOKYO", style = NeonType.eyebrow(color = if (isGlass) Glass.Dim else NeonPalette.Cyan).themed())
        Spacer(Modifier.height(8.dp))
        NeonText(if (com.lumera.app.os.NeonOs.active) "Who\u2019s watching?" else "Who's watching?", style = NeonType.headline(36.sp).themed())

        Spacer(Modifier.height(50.dp))

        // Static centered row (no scrolling)
        val focusRequesters = remember(profiles.size) {
            List(profiles.size) { FocusRequester() }
        }

        // Request focus on first profile
        LaunchedEffect(profiles.size, activeProfileForOptions, photoTargetProfile) {
            if (profiles.isNotEmpty() && activeProfileForOptions == null && photoTargetProfile == null) {
                delay(100)
                focusRequesters[0].requestFocus()
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(32.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            profiles.forEachIndexed { index, profile ->
                ProfileCard(
                    profile = profile,
                    ringColor = themeColors[profile.themeId]?.let { Color(it.toInt()) } ?: NeonPalette.Magenta,
                    isPreparing = preparingProfileId == profile.id,
                    onClick = {
                        if (preparingProfileId != null) return@ProfileCard
                        if (viewModel.needsInitialSetup(profile.id)) {
                            // Addons are shared, so a new profile only needs its own empty history
                            viewModel.prepareProfile(profile.id) { onSelect(profile) }
                        } else {
                            onSelect(profile)
                        }
                    },
                    onEdit = { activeProfileForOptions = profile },
                    focusRequester = focusRequesters[index]
                )
            }

            // Only show Add button if under 6 profiles
            if (profiles.size < 6) {
                AddProfileCard(onClick = onAdd)
            }
        }

        // The first profile on a new TV brings in the starter catalog, which takes a moment
        Box(modifier = Modifier.height(48.dp), contentAlignment = Alignment.BottomCenter) {
            androidx.compose.animation.AnimatedVisibility(
                visible = preparingProfileId != null,
                enter = fadeIn(tween(300)),
                exit = fadeOut(tween(300))
            ) {
                Text(
                    "Tuning in the city lights…",
                    style = MaterialTheme.typography.bodyLarge,
                    color = NeonPalette.Lilac
                )
            }
        }
    }

    if (activeProfileForOptions != null) {
        ProfileOptionsDialog(
            profile = activeProfileForOptions!!,
            onDismiss = { activeProfileForOptions = null },
            onEdit = {
                // (gone already at the second of two quick presses in a busy moment: nothing to do)
                activeProfileForOptions?.let(onEdit)
                activeProfileForOptions = null
            },
            onChangePhoto = {
                photoTargetProfile = activeProfileForOptions
                activeProfileForOptions = null
            },
            onDelete = {
                activeProfileForOptions?.let(onDelete)
                activeProfileForOptions = null
            }
        )
    }

    photoTargetProfile?.let { target ->
        ProfilePhotoDialog(
            profileName = target.name,
            onDismissRequest = { photoTargetProfile = null },
            onPhotoChosen = { avatarRef ->
                viewModel.setProfilePhoto(target, avatarRef)
                photoTargetProfile = null
            }
        )
    }
}

@Composable
fun ProfileOptionsDialog(
    profile: ProfileEntity,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onChangePhoto: () -> Unit,
    onDelete: () -> Unit
) {
    val editRequester = remember { FocusRequester() }

    // SAFETY LOCK: Delay input to prevent accidental clicks
    var areButtonsReady by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(100)
        editRequester.requestFocus()
        delay(400)
        areButtonsReady = true
    }

    if (!showDeleteConfirmation) {
        Dialog(onDismissRequest = onDismiss) {
            Box(
                modifier = Modifier
                    .width(400.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .neonPanel()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // 1. RESOLVE AVATAR STRING TO INT ID
                    val avatarSource = ProfileAssets.getAvatarSource(profile.avatarRef)

                    // 2. DISPLAY IMAGE
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(avatarSource)
                            .size(300, 300)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    )

                    Spacer(Modifier.height(16.dp))

                    NeonText(
                        text = profile.name.uppercase(),
                        style = NeonType.headline(24.sp).themed()
                    )
                    Spacer(Modifier.height(32.dp))

                    // Action Buttons
                    VoidButton(
                        text = "Edit Profile",
                        onClick = {
                            if (areButtonsReady) onEdit()
                        },
                        isPrimary = false,
                        modifier = Modifier.fillMaxWidth(),
                        focusRequester = editRequester
                    )
                    Spacer(Modifier.height(16.dp))
                    VoidButton(
                        text = if (ProfileAssets.isCustomAvatar(profile.avatarRef)) "Change Photo" else "Add Your Photo",
                        onClick = {
                            if (areButtonsReady) onChangePhoto()
                        },
                        isPrimary = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(16.dp))
                    VoidButton(
                        text = "Delete Profile",
                        onClick = {
                            if (areButtonsReady) showDeleteConfirmation = true
                        },
                        isPrimary = false,
                        isDestructive = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    // Delete Confirmation Dialog
    if (showDeleteConfirmation) {
        DeleteConfirmationDialog(
            profileName = profile.name,
            onConfirm = {
                showDeleteConfirmation = false
                onDelete()
            },
            onDismiss = { showDeleteConfirmation = false }
        )
    }
}

@Composable
fun DeleteConfirmationDialog(
    profileName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val noRequester = remember { FocusRequester() }
    var isReady by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(50)
        noRequester.requestFocus()
        isReady = true
    }

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .width(400.dp)
                .clip(RoundedCornerShape(24.dp))
                .neonPanel()
                .padding(32.dp)
                .alpha(if (isReady) 1f else 0f),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                NeonText(
                    text = "Delete Profile?",
                    style = NeonType.headline(24.sp).themed()
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Are you sure you want to delete \"${profileName}\"?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NeonPalette.Lilac
                )
                Spacer(Modifier.height(32.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    VoidButton(
                        text = "Yes",
                        onClick = onConfirm,
                        isPrimary = false,
                        isDestructive = true,
                        modifier = Modifier.weight(1f)
                    )
                    VoidButton(
                        text = "No",
                        onClick = onDismiss,
                        isPrimary = false,
                        modifier = Modifier.weight(1f),
                        focusRequester = noRequester
                    )
                }
            }
        }
    }
}

// --- 3. WIZARD STEPS ---

@Composable
fun WizardNameStep(initialName: String, onNext: (String) -> Unit, onCancel: () -> Unit) {
    if (com.lumera.app.os.NeonOs.active) { OsWizardNameStep(initialName, onNext, onCancel); return }
    var name by remember { mutableStateOf(initialName) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { delay(100); focusRequester.requestFocus() }
    BackHandler { onCancel() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .offset(y = (-80).dp), // Move up to avoid virtual keyboard cropping
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        NeonText(
            if(initialName.isEmpty()) "What should we call you?" else "Update your name",
            style = NeonType.headline(32.sp).themed()
        )
        Spacer(Modifier.height(32.dp))

        Box(modifier = Modifier.width(400.dp)) {
            VoidInput(
                value = name,
                onValueChange = { name = it },
                placeholder = "Enter Name",
                modifier = Modifier.focusRequester(focusRequester),
                onDone = { if(name.isNotEmpty()) onNext(name) }
            )
        }
    }
}

/** Neon Tokyo OS: the name over the OS's own grid of keys, the whole step on one calm page. */
@Composable
private fun OsWizardNameStep(initialName: String, onNext: (String) -> Unit, onCancel: () -> Unit) {
    val nameState = remember { mutableStateOf(initialName) }
    val name by nameState
    val keys = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { keys.requestFocus() } }
    BackHandler { onCancel() }
    // (the welcome's own Deep Blue behind the first step, dimmed under the keys: the step after
    // the neon start stood on a plain blur, a page of another app, critic film round 53)
    Box(Modifier.fillMaxSize()) {
    if (initialName.isEmpty()) {
        // (the girl in the light further right, clear of the keys: 5 px off their edge she read as
        // part of the block, critic film round 54)
        Image(
            painter = painterResource(com.lumera.app.R.drawable.home_style_deepblue),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = 1.7f
                scaleY = 1.7f
                translationX = size.width * 0.31f
            }
        )
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(Color(0xB3040A1C))
                drawRect(Brush.radialGradient(listOf(Color(0x8C040A1C), Color.Transparent), center = center, radius = size.minDimension * 0.75f))
            }
        )
        // (and the name the welcome lit, small at the top left: the step stood on its own, a page
        // of no app, critic film round 54)
        // (on the welcome's own line, 96 dp, where the big NEON TOKYO stood a step before, so it
        // reads as the same mark gone to the corner: at 64 it lined up with nothing, critic film
        // round 55)
        OsNeonWordmarkSmall(Modifier.align(Alignment.TopStart).padding(start = 96.dp, top = 40.dp))
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (initialName.isEmpty()) {
            // (with three dots for the three steps, the first lit, on the line's own height so the
            // keys keep their place inside the title-safe line, critic film round 53)
            Row(verticalAlignment = Alignment.CenterVertically) {
                repeat(3) { i ->
                    Box(
                        Modifier
                            .padding(end = 6.dp)
                            .size(width = if (i == 0) 18.dp else 6.dp, height = 6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (i == 0) NeonPalette.Cyan.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.28f))
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text("Step 1 of 3", fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 15.sp, color = Color.White.copy(alpha = 0.6f))
            }
            Spacer(Modifier.height(4.dp))
        }
        Text(
            if (initialName.isEmpty()) "What should we call you?" else "Update your name",
            fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 30.sp, fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
        // (what the name is for, in one quiet line: the step stood as a bare question over keys,
        // critic film round 19)
        Spacer(Modifier.height(6.dp))
        Text(
            "It names your profile, your rows and your corner of Home",
            fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 15.sp,
            color = Color.White.copy(alpha = 0.6f)
        )
        // (closer, so the keys' last row ends inside the title-safe line: Next stood 37 px from
        // the screen's foot)
        Spacer(Modifier.height(14.dp))
        // The name as it is typed, on a quiet line with a cyan caret, after the disc that will
        // stand for the profile until a picture is chosen (its first letter, as it is typed)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .width(360.dp)
                .height(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x990B1A33))
                .padding(start = 10.dp, end = 18.dp)
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(
                        androidx.compose.ui.graphics.Brush.linearGradient(
                            listOf(NeonPalette.Cyan.copy(alpha = if (name.isBlank()) 0.18f else 0.55f), Color(0xFF3D5BFF).copy(alpha = if (name.isBlank()) 0.18f else 0.6f))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    name.trim().take(1).uppercase().ifEmpty { "?" },
                    fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = if (name.isBlank()) 0.45f else 1f),
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                name.ifEmpty { "Name" },
                fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 24.sp, fontWeight = FontWeight.Medium,
                color = if (name.isEmpty()) Color.White.copy(alpha = 0.3f) else Color.White,
                maxLines = 1
            )
            Box(Modifier.padding(start = 2.dp).width(2.dp).height(26.dp).background(NeonPalette.Cyan.copy(alpha = 0.9f)))
        }
        Spacer(Modifier.height(12.dp))
        com.lumera.app.ui.search.OsNameKeys(
            nameState = nameState,
            onDone = { onNext(nameState.value.trim()) },
            entryRequester = keys
        )
    }
    }
}

@Composable
fun WizardAvatarStep(
    profileName: String,
    selectedAvatarRef: String?,
    onNext: (String) -> Unit,
    onBack: () -> Unit
) {
    // A photo already chosen comes first, so OK keeps it
    val avatars = remember(selectedAvatarRef) {
        val photo = selectedAvatarRef?.takeIf { ProfileAssets.isCustomAvatar(it) }
        listOfNotNull(photo) + ProfileAssets.AVATAR_MAP.keys
    }
    val initialIndex = avatars.indexOf(selectedAvatarRef).takeIf { it >= 0 } ?: (avatars.size / 2)
    val listState = rememberLazyListState()
    val horizontalRepeatGate = remember {
        DpadRepeatGate(horizontalRepeatIntervalMs = PROFILE_HORIZONTAL_REPEAT_INTERVAL_MS)
    }
    val focusRequesters = remember(avatars.size) { List(avatars.size) { FocusRequester() } }
    val uploadButtonRequester = remember { FocusRequester() }

    var showPhotoDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        listState.scrollToItem(initialIndex)
        delay(100)
        focusRequesters[initialIndex].requestFocus()
    }
    BackHandler { onBack() }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        NeonText("Choose your picture", style = NeonType.headline(32.sp).themed())
        Spacer(Modifier.height(16.dp))
        Text("A photo of you makes it feel like yours. Or pick an avatar.", color = NeonPalette.Lilac)

        Spacer(Modifier.height(40.dp))

        CenterCarouselRow(
            itemWidth = 120.dp,
            itemSpacing = 24.dp,
            state = listState,
            modifier = Modifier.onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.DirectionLeft || event.key == Key.DirectionRight)
                ) {
                    horizontalRepeatGate.shouldConsume(event)
                } else {
                    false
                }
            }
        ) {
            items(avatars.size) { index ->
                val key = avatars[index]
                AvatarGridItem(
                    source = ProfileAssets.getAvatarSource(key),
                    onClick = { onNext(key) },
                    focusRequester = focusRequesters[index],
                    modifier = Modifier.size(120.dp)
                )
            }
        }

        Spacer(Modifier.height(32.dp))

        Text(
            "Or",
            style = MaterialTheme.typography.bodyLarge,
            color = NeonPalette.Lilac
        )

        Spacer(Modifier.height(16.dp))

        UploadAvatarButton(
            onClick = { showPhotoDialog = true },
            focusRequester = uploadButtonRequester
        )
    }

    if (showPhotoDialog) {
        ProfilePhotoDialog(
            profileName = profileName,
            onDismissRequest = { showPhotoDialog = false },
            onPhotoChosen = { avatarRef ->
                showPhotoDialog = false
                onNext(avatarRef)
            }
        )
    }
}

@Composable
private fun UploadAvatarButton(
    onClick: () -> Unit,
    focusRequester: FocusRequester
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (isFocused) 1.05f else 1f)

    Row(
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(28.dp))
            .background(
                if (isFocused) Brush.horizontalGradient(listOf(NeonPalette.Magenta, NeonPalette.Sun))
                else Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.08f)))
            )
            .border(
                width = 1.5.dp,
                color = if (isFocused) Color.Transparent else NeonPalette.Cyan.copy(alpha = 0.55f),
                shape = RoundedCornerShape(28.dp)
            )
            .focusRequester(focusRequester)
            .clickable(interactionSource = interactionSource, indication = null) { onClick() }
            .focusable(interactionSource = interactionSource)
            .padding(horizontal = 26.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val tint = if (isFocused) NeonPalette.Night else NeonPalette.Text
        Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            "Use a Photo From Your Phone",
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            color = tint
        )
    }
}

@Composable
fun WizardThemeStep(onFinish: (String) -> Unit, onBack: () -> Unit) {
    val themeManager: ThemeManager = hiltViewModel()
    val themes = DefaultThemes.ALL
    // Start on Neon Tokyo so a single press of OK picks the house theme
    val initialIndex = themes.indexOfFirst { it.id == com.lumera.app.os.NeonOs.baseThemeId }.coerceAtLeast(0)
    var previewTheme by remember { mutableStateOf(themes[initialIndex]) }
    val listState = rememberLazyListState()
    val horizontalRepeatGate = remember {
        DpadRepeatGate(horizontalRepeatIntervalMs = PROFILE_HORIZONTAL_REPEAT_INTERVAL_MS)
    }
    val focusRequesters = remember(themes.size) { List(themes.size) { FocusRequester() } }
    val createButtonRequester = remember { FocusRequester() }
    
    var showThemeEditor by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        listState.scrollToItem(initialIndex)
        delay(100)
        focusRequesters[initialIndex].requestFocus()
    }
    BackHandler { onBack() }

    LumeraTheme(theme = previewTheme) {
        // A glass theme shows its own deep blue behind the choice, fading in over the skyline
        val glassPreview by animateFloatAsState(if (isGlass) 1f else 0f, tween(400), label = "theme_glass")
        if (glassPreview > 0f) DeepBlueBackdrop(Modifier.graphicsLayer { alpha = glassPreview })
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.78f)),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Offset for theme name labels below circles (not present in avatar selector)
            Spacer(Modifier.height(32.dp))
            
            NeonText("Choose a theme", style = NeonType.headline(32.sp).themed())
            Spacer(Modifier.height(16.dp))
            Text("Select a color scheme for your experience.", color = NeonPalette.Lilac)

            CenterCarouselRow(
                itemWidth = 120.dp,
                itemSpacing = 24.dp,
                // Takes the place of the gaps above and below, so the glow has room
                verticalPadding = 40.dp,
                state = listState,
                modifier = Modifier.onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.DirectionLeft || event.key == Key.DirectionRight)
                    ) {
                        horizontalRepeatGate.shouldConsume(event)
                    } else {
                        false
                    }
                }
            ) {
                items(themes.size) { index ->
                    val theme = themes[index]
                    ThemePickItem(
                        theme = theme,
                        onClick = { onFinish(theme.id) },
                        focusRequester = focusRequesters[index],
                        onFocused = { previewTheme = theme }
                    )
                }
            }
            
            Text(
                "Or",
                style = MaterialTheme.typography.bodyLarge,
                color = NeonPalette.Lilac
            )
            
            Spacer(Modifier.height(16.dp))
            
            CreateThemeButton(
                onClick = { showThemeEditor = true },
                focusRequester = createButtonRequester
            )
        }
    }
    
    // Theme Editor Dialog
    if (showThemeEditor) {
        Dialog(
            onDismissRequest = { showThemeEditor = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NeonPalette.Night)
                    .padding(32.dp)
            ) {
                ThemeEditorScreen(
                    editingTheme = null,
                    onSave = { name, primary, background ->
                        val newThemeId = themeManager.createCustomTheme(
                            name = name,
                            primaryColor = primary,
                            backgroundColor = background
                        )
                        showThemeEditor = false
                        onFinish(newThemeId)
                    },
                    onCancel = { showThemeEditor = false }
                )
            }
        }
    }
}

@Composable
private fun CreateThemeButton(
    onClick: () -> Unit,
    focusRequester: FocusRequester
) {
    // The same neon button as the rest of the profile screens
    VoidButton(
        text = "Create Your Own",
        onClick = onClick,
        modifier = Modifier.width(280.dp),
        focusRequester = focusRequester
    )
}

@Composable
fun ThemePickItem(
    theme: ThemeEntity,
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
    onFocused: (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (isFocused) 1.1f else 1f)
    val lit by animateFloatAsState(if (isFocused) 1f else 0f)
    val accent = Color(theme.primaryColor.toInt())

    LaunchedEffect(isFocused) {
        if (isFocused) onFocused?.invoke()
    }

    val focusModifier = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
    ) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .then(focusModifier)
                .clickable(interactionSource = interactionSource, indication = null) { onClick() }
                .focusable(interactionSource = interactionSource),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    // The focused theme glows in its own colour, the way a profile's ring does
                    .drawBehind {
                        if (lit > 0f) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0.55f to accent.copy(alpha = 0.5f * lit),
                                    1f to Color.Transparent,
                                    radius = size.minDimension * 0.75f
                                ),
                                radius = size.minDimension * 0.75f
                            )
                        }
                    }
                    .clip(CircleShape)
                    .background(Color(theme.backgroundColor.toInt()))
                    .border(3.dp, accent.copy(alpha = lit), CircleShape)
                    .padding(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(theme.primaryColor.toInt()))
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = theme.name,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (isFocused) Color.White else NeonPalette.Lilac
        )
    }
}

@Composable
fun ProfileCard(
    profile: ProfileEntity,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    focusRequester: FocusRequester? = null,
    ringColor: Color = MaterialTheme.colorScheme.primary,
    isPreparing: Boolean = false
) {
    val cardInteractionSource = remember { MutableInteractionSource() }
    val isCardFocused by cardInteractionSource.collectIsFocusedAsState()
    
    val editInteractionSource = remember { MutableInteractionSource() }
    val isEditFocused by editInteractionSource.collectIsFocusedAsState()
    
    // Pencil is visible when either card or pencil is focused
    val isPencilVisible = isCardFocused || isEditFocused
    
    val context = LocalContext.current

    // Glass: the photo lifts towards you on a shadow, with no ring or halo round it
    val glass = isGlass
    val scale by animateFloatAsState(if (isCardFocused) (if (glass) 1.14f else 1.1f) else 1f, if (glass) Glass.Motion else spring<Float>())
    val borderAlpha by animateFloatAsState(if (isCardFocused || isEditFocused) 1f else 0f)

    // CONVERT STRING ("avatar_5") -> Source (Int or File)
    val avatarSource = ProfileAssets.getAvatarSource(profile.avatarRef)

    val focusModifier = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    // Only the circle grows with focus, so every name and pencil stays on one line
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val bloomColor = ringColor
        val preparingPulse = if (isPreparing) {
            val transition = rememberInfiniteTransition(label = "profile_preparing")
            transition.animateFloat(
                initialValue = 0.45f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
                label = "profile_preparing_pulse"
            )
        } else {
            null
        }
        Box(
            modifier = Modifier
                .size(120.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    if (glass) {
                        shape = CircleShape
                        shadowElevation = 20.dp.toPx() * ((scale - 1f) / 0.14f).coerceIn(0f, 1f)
                    }
                }
                // Neon halo that fades in with the focus ring (drawn before the clip so it can spill out)
                .drawBehind {
                    val lit = preparingPulse?.value ?: borderAlpha
                    if (lit > 0f && (!glass || preparingPulse != null)) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                0.55f to bloomColor.copy(alpha = 0.5f * lit),
                                1f to Color.Transparent,
                                radius = size.minDimension * 0.85f
                            ),
                            radius = size.minDimension * 0.85f
                        )
                    }
                }
                .clip(CircleShape)
                .background(if (glass) Color(0xFF16344F) else NeonPalette.Violet)
                // (OS: glass lifts the photo and rims it white as every OS focus does, the cards'
                // and posters' own; by lift and pencil alone it was the one focus without a rim,
                // critic film round 28)
                .border(3.dp, if (glass && com.lumera.app.os.NeonOs.active) Color.White.copy(alpha = 0.92f * borderAlpha) else ringColor.copy(alpha = if (glass) 0f else borderAlpha), CircleShape)
                .then(focusModifier)
                .onPreviewKeyEvent { event ->
                    val isConfirm = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                    if (isConfirm && event.type == KeyEventType.KeyUp) {
                        onClick()
                        true
                    } else {
                        false
                    }
                }
                .focusable(interactionSource = cardInteractionSource)
                .clickable(
                    interactionSource = cardInteractionSource,
                    indication = null,
                    onClick = onClick
                )
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(avatarSource)
                    .size(300, 300)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (glass) profile.name else profile.name.uppercase(),
            style = if (glass) MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, fontSize = 20.sp)
            else MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
            color = if(isCardFocused || isEditFocused) Color.White else if (glass) Glass.Dim else NeonPalette.Lilac
        )
        
        Spacer(Modifier.height(8.dp))
        
        // Pencil Edit Icon - always in composition but visibility controlled by alpha
        val editScale by animateFloatAsState(if (isEditFocused) 1.2f else 1f)
        val pencilAlpha by animateFloatAsState(if (isPencilVisible) 1f else 0f)
        
        Box(
            modifier = Modifier
                .size(32.dp)
                .graphicsLayer { scaleX = editScale; scaleY = editScale }
                .graphicsLayer { alpha = pencilAlpha }
                .clip(CircleShape)
                .background(if (isEditFocused) Color.White else Color.Transparent)
                .clickable(
                    interactionSource = editInteractionSource,
                    indication = null,
                    onClick = onEdit
                )
                .focusable(interactionSource = editInteractionSource),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = "Edit Profile",
                tint = if (isEditFocused) Color.Black else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun AddProfileCard(onClick: () -> Unit, focusRequester: FocusRequester? = null) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val glass = isGlass
    val scale by animateFloatAsState(if (isFocused) (if (glass) 1.14f else 1.1f) else 1f, if (glass) Glass.Motion else spring<Float>())

    val focusModifier = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    if (glass) {
                        shape = CircleShape
                        shadowElevation = 20.dp.toPx() * ((scale - 1f) / 0.14f).coerceIn(0f, 1f)
                    }
                }
                .clip(CircleShape)
                .background(
                    when {
                        glass && isFocused -> Glass.PaneFocused
                        glass -> Glass.Pane
                        else -> NeonPalette.Violet.copy(alpha = 0.6f)
                    }
                )
                .border(
                    if (glass) 1.dp else 2.dp,
                    when {
                        glass -> if (isFocused) Color.Transparent else Glass.Hairline
                        isFocused -> MaterialTheme.colorScheme.primary
                        else -> NeonPalette.Lilac.copy(alpha = 0.35f)
                    },
                    CircleShape
                )
                .then(focusModifier)
                .clickable(interactionSource = interactionSource, indication = null) { onClick() }
                .focusable(interactionSource = interactionSource),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Add, null, tint = if (glass && isFocused) Glass.OnFocused else Color.White, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            if (glass) "Add profile" else "ADD PROFILE",
            style = if (glass) MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, fontSize = 20.sp)
            else MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
            color = if(isFocused) Color.White else if (glass) Glass.Dim else NeonPalette.Lilac
        )
        Spacer(Modifier.height(8.dp))
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
fun AvatarGridItem(
    source: Any,
    onClick: () -> Unit, 
    focusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (isFocused) 1.15f else 1f)

    LaunchedEffect(isFocused) {
        if (isFocused) onFocused?.invoke()
    }

    val focusModifier = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
    val context = LocalContext.current

    Box(
        modifier = modifier
            .then(focusModifier)
            .clickable(interactionSource = interactionSource, indication = null) { onClick() }
            .focusable(interactionSource = interactionSource),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .border(3.dp, if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
        ) {
            AsyncImage(
            model = ImageRequest.Builder(context)
                .data(source)
                .size(300, 300)
                .crossfade(true)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}
}

/** The wordmark small, for a corner: the same glass tube and halo, caps about 18 px. */
@Composable
private fun OsNeonWordmarkSmall(modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val tube = remember {
        runCatching {
            androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Typeface(android.graphics.Typeface.createFromAsset(context.assets, "fonts/tiltneon.ttf")))
        }.getOrNull()
    }
    val base = androidx.compose.ui.text.TextStyle(
        fontFamily = tube ?: com.lumera.app.ui.theme.KanitFamily,
        fontSize = 17.sp,
        letterSpacing = 3.sp,
        color = Color(0xFFF4FBFF).copy(alpha = 0.92f),
        shadow = androidx.compose.ui.graphics.Shadow(Color(0xFF39C6FF).copy(alpha = 0.8f), blurRadius = 12f)
    )
    Text("NEON TOKYO", style = base, maxLines = 1, softWrap = false, modifier = modifier)
}

/**
 * Neon Tokyo OS: the name as the film start lights it, spaced capitals of glass tube (Tilt Neon)
 * with a cyan halo, not the plain bold of the app's pages (critic round 2).
 */
@Composable
private fun OsNeonWordmark() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val tube = remember {
        runCatching {
            androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Typeface(android.graphics.Typeface.createFromAsset(context.assets, "fonts/tiltneon.ttf")))
        }.getOrNull()
    }
    val base = androidx.compose.ui.text.TextStyle(
        fontFamily = tube ?: com.lumera.app.ui.theme.KanitFamily,
        fontSize = 66.sp,
        letterSpacing = 9.sp,
        color = Color(0xFFF4FBFF)
    )
    // (moved left by the half letter-space before the N and the N's own side bearing, so its stem
    // stands on the column's line with "WELCOME TO" and the words under it, critic film round 21)
    Box(Modifier.padding(vertical = 6.dp).offset(x = (-7).dp)) {
        // a wide soft halo, then the tube's own tight glow over it
        Text("NEON TOKYO", style = base.copy(color = Color(0xFF39C6FF).copy(alpha = 0.5f), shadow = androidx.compose.ui.graphics.Shadow(Color(0xFF39C6FF), blurRadius = 70f)), maxLines = 1, softWrap = false)
        Text("NEON TOKYO", style = base.copy(shadow = androidx.compose.ui.graphics.Shadow(Color(0xFF39C6FF).copy(alpha = 0.95f), blurRadius = 22f)), maxLines = 1, softWrap = false)
    }
    Spacer(Modifier.height(2.dp))
    Text(
        "ネオン東京",
        style = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, letterSpacing = 6.sp, color = Color(0xFF39C6FF).copy(alpha = 0.8f)),
        maxLines = 1,
        // (its half letter-space before the first sign, as the wordmark's)
        modifier = Modifier.offset(x = (-3).dp)
    )
}
