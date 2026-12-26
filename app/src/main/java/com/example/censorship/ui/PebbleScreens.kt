package com.example.censorship.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.censorship.*
import com.example.censorship.ui.theme.*
import kotlinx.coroutines.launch

data class PebbleUiSnapshot(
    val profileName: String,
    val isShieldEnabled: Boolean,
    val isVisualCensorOn: Boolean,
    val isAudioBleeperOn: Boolean,
    val isImageCensorOn: Boolean,
    val isInterceptOn: Boolean,
    val censorStyle: CensorStyle,
    val badWords: List<String>,
    val wordsToday: Int,
    val bleepsToday: Int,
    val imagesToday: Int,
    val interceptsToday: Int,
    val isPinConfigured: Boolean,
    val isBatteryUnrestricted: Boolean
)

// ==========================================
// 1. ONBOARDING & ONE-TIME SETUP SCREEN
// ==========================================
@Composable
fun PebbleOnboardingScreen(
    initialName: String,
    permissionSnapshot: PermissionSnapshot,
    onSaveName: (String) -> Unit,
    onApplyPreset: (BlacklistPresetPack) -> Unit,
    onOpenPermissionSetup: () -> Unit,
    onCompleteOnboarding: () -> Unit
) {
    var step by remember { mutableIntStateOf(1) }
    var nameInput by remember { mutableStateOf(initialName) }
    val selectedPackIds = remember { mutableStateListOf("kindness", "privacy") }

    BackHandler(enabled = step == 2) {
        step = 1
    }

    AnimatedContent(targetState = step, label = "onboardingStep") { currentStep ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PebbleBg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            PebbleBrandHeader()

            Spacer(modifier = Modifier.height(18.dp))

            if (currentStep == 1) {
                PebbleMascotIllustration()

                Spacer(modifier = Modifier.height(22.dp))

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Gentle Censorship.",
                        style = MaterialTheme.typography.headlineLarge,
                        color = PebbleText,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Real-Time Protection.",
                        style = MaterialTheme.typography.headlineLarge,
                        color = PebbleForest,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Pebble automatically blurs bad words, bleeps spoken profanity, and pixelates sensitive photos across all your apps.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PebbleMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PillarBadge(Icons.Rounded.BlurOn, "Text Blur", PebbleForest)
                        PillarBadge(Icons.AutoMirrored.Rounded.VolumeOff, "Audio Bleep", PebbleViolet)
                        PillarBadge(Icons.Rounded.HideImage, "Image Shield", PebbleAmber)
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        color = PebbleMint,
                        shape = RoundedCornerShape(100),
                        border = BorderStroke(1.dp, PebbleMintBorder),
                        modifier = Modifier.padding(bottom = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = PebbleForest,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "100% On-Device AI. Zero data leaves your phone.",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = PebbleForest
                            )
                        }
                    }

                    Button(
                        onClick = { step = 2 },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PebbleForest),
                        shape = RoundedCornerShape(100)
                    ) {
                        Text(
                            text = "Set Up Pebble",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null
                        )
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Quick One-Time Setup",
                        style = MaterialTheme.typography.headlineMedium,
                        color = PebbleText
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Personalize your safe space and grant permissions once so Pebble never nags you later.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PebbleMuted
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    PebbleSectionLabel("YOUR NAME")
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        singleLine = true,
                        placeholder = { Text("Enter name (e.g. Alex)", color = PebbleMutedLight) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PebbleForest,
                            unfocusedBorderColor = PebbleBorder,
                            focusedContainerColor = PebbleCard,
                            unfocusedContainerColor = PebbleCard
                        )
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    PebbleSectionLabel("STARTER FILTER PACKS")
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsManager.PRESET_PACKS.forEach { pack ->
                            val selected = pack.id in selectedPackIds
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (selected) PebbleMint else PebbleCard,
                                border = BorderStroke(1.dp, if (selected) PebbleForest else PebbleBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (selected) selectedPackIds.remove(pack.id)
                                        else selectedPackIds.add(pack.id)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = pack.title,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PebbleText
                                        )
                                        Text(
                                            text = pack.description,
                                            fontSize = 11.sp,
                                            color = PebbleMuted
                                        )
                                    }
                                    Checkbox(
                                        checked = selected,
                                        onCheckedChange = {
                                            if (selected) selectedPackIds.remove(pack.id)
                                            else selectedPackIds.add(pack.id)
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = PebbleForest)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    PebbleSurfaceCard(
                        containerColor = if (permissionSnapshot.allOneTimePermissionsGranted) PebbleMint else PebblePeach,
                        borderColor = if (permissionSnapshot.allOneTimePermissionsGranted) PebbleMintBorder else PebblePeachBorder,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = if (permissionSnapshot.allOneTimePermissionsGranted) {
                                        "Permissions Ready ✓"
                                    } else {
                                        "Grant Permissions (${permissionSnapshot.missingCount} left)"
                                    },
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    color = PebbleText
                                )
                                Text(
                                    text = if (permissionSnapshot.allOneTimePermissionsGranted) {
                                        "Already granted — Pebble won't ask again."
                                    } else {
                                        "Tap once to walk through Overlay, Accessibility & Audio."
                                    },
                                    fontSize = 11.sp,
                                    color = PebbleMuted
                                )
                            }
                            if (!permissionSnapshot.allOneTimePermissionsGranted) {
                                Button(
                                    onClick = onOpenPermissionSetup,
                                    shape = RoundedCornerShape(100),
                                    colors = ButtonDefaults.buttonColors(containerColor = PebbleForest),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text("Allow", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = {
                        onSaveName(nameInput)
                        SettingsManager.PRESET_PACKS
                            .filter { it.id in selectedPackIds }
                            .forEach { onApplyPreset(it) }
                        onCompleteOnboarding()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PebbleForest),
                    shape = RoundedCornerShape(100)
                ) {
                    Text(
                        text = "Enable Pebble Protection",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null
                    )
                }
            }
        }
    }
}

@Composable
private fun PillarBadge(icon: ImageVector, label: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = tint
        )
    }
}

// ==========================================
// 2. LIVE PROTECTION SHIELD DASHBOARD
// ==========================================
@Composable
fun PebbleShieldDashboard(
    uiState: PebbleUiSnapshot,
    permissions: PermissionSnapshot,
    isAccessibilityLive: Boolean,
    isScreenCaptureLive: Boolean,
    audioModelStatus: AudioModelStatus,
    isSessionUnlocked: Boolean,
    onToggleMasterShield: (Boolean) -> Unit,
    onToggleVisualCensor: (Boolean) -> Unit,
    onToggleAudioBleeper: (Boolean) -> Unit,
    onToggleImageCensor: (Boolean) -> Unit,
    onToggleIntercept: (Boolean) -> Unit,
    onOpenPermissionSetup: () -> Unit,
    onRequestMediaCapture: () -> Unit,
    onOpenSandbox: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val needsMediaProjection = uiState.isAudioBleeperOn || uiState.isImageCensorOn
    val isAnyProtectionRunning = uiState.isShieldEnabled &&
        ((uiState.isVisualCensorOn && isAccessibilityLive) || isScreenCaptureLive)

    val animatedWordsToday by animateIntAsState(targetValue = uiState.wordsToday, label = "wordsStat")
    val animatedBleepsToday by animateIntAsState(targetValue = uiState.bleepsToday, label = "bleepsStat")
    val animatedImagesToday by animateIntAsState(targetValue = uiState.imagesToday, label = "imagesStat")
    val animatedInterceptsToday by animateIntAsState(targetValue = uiState.interceptsToday, label = "interceptsStat")

    val haloTransition = rememberInfiniteTransition(label = "shieldHalo")
    val haloScale by haloTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "haloScale"
    )
    val haloAlpha by haloTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "haloAlpha"
    )

    val heroTitle = when {
        !uiState.isShieldEnabled -> "Protection Paused"
        !permissions.allOneTimePermissionsGranted && !isAnyProtectionRunning -> "Finish One-Time Setup"
        needsMediaProjection && !isScreenCaptureLive && isAccessibilityLive -> "Text Shield Active"
        isAnyProtectionRunning -> "Protection Active"
        else -> "Tap to Activate Shield"
    }

    val heroSubtitle = when {
        !uiState.isShieldEnabled -> "Flip switch to resume protection"
        !permissions.allOneTimePermissionsGranted && !isAnyProtectionRunning ->
            "${permissions.missingCount} one-time permission(s) missing"
        needsMediaProjection && !isScreenCaptureLive && isAccessibilityLive ->
            "Text blur live • Tap here to start audio & image shield"
        isScreenCaptureLive -> "Shielding text, audio & visuals in background"
        isAccessibilityLive -> "Zero-lag text & safe browser shield running"
        else -> "Grant Accessibility once to activate zero-lag text filter"
    }

    val initialLetter = uiState.profileName.firstOrNull()?.uppercaseChar()?.toString() ?: "P"

    Scaffold(
        containerColor = PebbleBg,
        bottomBar = {
            PebbleBottomNavigation(
                activeTab = "SHIELD",
                isPinConfigured = uiState.isPinConfigured,
                isSessionUnlocked = isSessionUnlocked,
                onNavigate = onNavigate
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            // Top Greeting & Parent Lock Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "YOUR SAFE SPACE",
                        style = MaterialTheme.typography.labelSmall,
                        color = PebbleMuted
                    )
                    Text(
                        text = "Hey, ${uiState.profileName}!",
                        style = MaterialTheme.typography.headlineLarge,
                        color = PebbleText
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(PebbleMint)
                            .clickable { onNavigate("PARENT") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Parent Controls",
                            tint = PebbleForest,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(PebbleLilac)
                            .clickable { onNavigate("PARENT") },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = initialLetter,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = PebbleViolet
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Only show missing permissions banner when one-time permissions haven't all been granted yet
            if (!permissions.allOneTimePermissionsGranted) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                        .clickable { onOpenPermissionSetup() },
                    shape = RoundedCornerShape(20.dp),
                    color = PebblePeach,
                    border = BorderStroke(1.dp, PebblePeachBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = PebbleAmber,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "${permissions.missingCount} one-time permission(s) needed",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PebbleText
                                )
                                Text(
                                    text = "Tap once to review — Pebble never re-asks granted ones",
                                    fontSize = 11.sp,
                                    color = PebbleMuted
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = PebbleAmber
                        )
                    }
                }
            }

            // Master Protection Hero Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (!permissions.allOneTimePermissionsGranted) {
                            onOpenPermissionSetup()
                        } else if (uiState.isShieldEnabled && needsMediaProjection && !isScreenCaptureLive) {
                            onRequestMediaCapture()
                        }
                    },
                shape = RoundedCornerShape(26.dp),
                color = if (isAnyProtectionRunning) PebbleMint else PebbleCard,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isAnyProtectionRunning) PebbleMintBorder else PebbleBorder
                ),
                shadowElevation = 2.dp
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isAnyProtectionRunning) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .scale(haloScale)
                                            .alpha(haloAlpha)
                                            .clip(CircleShape)
                                            .background(PebbleForest)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(if (isAnyProtectionRunning) PebbleForest else PebbleMutedLight),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VerifiedUser,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = heroTitle,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isAnyProtectionRunning) PebbleForest else PebbleText
                                )
                                Text(
                                    text = heroSubtitle,
                                    fontSize = 12.sp,
                                    color = PebbleMuted,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                        Switch(
                            checked = uiState.isShieldEnabled,
                            onCheckedChange = onToggleMasterShield,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = PebbleForest,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = PebbleBorder,
                                uncheckedBorderColor = Color.Transparent
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = if (isAnyProtectionRunning) PebbleMintBorder else PebbleBorder)
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Guarded Apps:",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PebbleForest
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "YouTube • TikTok • Chrome • Instagram",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = PebbleMuted,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            PebbleSectionLabel("Active AI Engines")
            Spacer(modifier = Modifier.height(8.dp))

            PebbleSurfaceCard(contentPadding = PaddingValues(16.dp)) {
                PebbleCensorEngineRow(
                    title = "Zero-Lag Text Blur",
                    subtitle = "Exact word bounds in ${if (uiState.censorStyle == CensorStyle.FROSTED) "frosted glass" else "solid blackout"}",
                    icon = Icons.Rounded.BlurOn,
                    iconTint = PebbleForest,
                    iconBg = PebbleMint,
                    checked = uiState.isVisualCensorOn,
                    statusBadge = if (isAccessibilityLive && uiState.isVisualCensorOn) "Live" else null,
                    onCheckedChange = onToggleVisualCensor
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = PebbleBorder)
                Spacer(modifier = Modifier.height(12.dp))

                PebbleCensorEngineRow(
                    title = "Audio Bleeper Interceptor",
                    subtitle = "Vosk offline speech AI ducks & bleeps profanity",
                    icon = Icons.AutoMirrored.Rounded.VolumeOff,
                    iconTint = PebbleViolet,
                    iconBg = PebbleLilac,
                    checked = uiState.isAudioBleeperOn,
                    statusBadge = AudioModelStatusBadge(audioModelStatus),
                    onCheckedChange = onToggleAudioBleeper
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = PebbleBorder)
                Spacer(modifier = Modifier.height(12.dp))

                PebbleCensorEngineRow(
                    title = "Targeted Image Blocker",
                    subtitle = "Anti-blink pixelation on flagged objects & swimwear",
                    icon = Icons.Rounded.HideImage,
                    iconTint = PebbleAmber,
                    iconBg = PebblePeach,
                    checked = uiState.isImageCensorOn,
                    onCheckedChange = onToggleImageCensor
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = PebbleBorder)
                Spacer(modifier = Modifier.height(12.dp))

                PebbleCensorEngineRow(
                    title = "Safe Browser Intercept",
                    subtitle = "Gently redirects restricted & blocked domain URLs",
                    icon = Icons.Rounded.PublicOff,
                    iconTint = PebbleForest,
                    iconBg = PebbleMint,
                    checked = uiState.isInterceptOn,
                    onCheckedChange = onToggleIntercept
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            PebbleSectionLabel("Today's Protection")
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PebbleQuickStatCard(
                    value = animatedWordsToday.toString(),
                    label = "Words softened",
                    icon = Icons.Rounded.BlurOn,
                    tint = PebbleForest,
                    iconBg = PebbleMint,
                    modifier = Modifier.weight(1f)
                )
                PebbleQuickStatCard(
                    value = animatedBleepsToday.toString(),
                    label = "Audio bleeps",
                    icon = Icons.Rounded.Hearing,
                    tint = PebbleViolet,
                    iconBg = PebbleLilac,
                    modifier = Modifier.weight(1f)
                )
            }

            if (uiState.imagesToday > 0 || uiState.interceptsToday > 0) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PebbleQuickStatCard(
                        value = animatedImagesToday.toString(),
                        label = "Images blurred",
                        icon = Icons.Rounded.HideImage,
                        tint = PebbleAmber,
                        iconBg = PebblePeach,
                        modifier = Modifier.weight(1f)
                    )
                    PebbleQuickStatCard(
                        value = animatedInterceptsToday.toString(),
                        label = "Pages guarded",
                        icon = Icons.Rounded.PublicOff,
                        tint = PebbleForest,
                        iconBg = PebbleMint,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenSandbox() },
                    color = PebbleMint,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, PebbleMintBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 13.dp, horizontal = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Science,
                            contentDescription = null,
                            tint = PebbleForest,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Test Sandbox",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PebbleForest
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onNavigate("INTERCEPT") },
                    color = PebbleCard,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, PebbleBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 13.dp, horizontal = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = PebbleForest,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Preview Intercept",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = PebbleMuted
                        )
                    }
                }
            }
        }
    }
}

// ==========================================
// 3. BLACKLIST & WORD MANAGER SCREEN
// ==========================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PebbleBlacklistScreen(
    uiState: PebbleUiSnapshot,
    isSessionUnlocked: Boolean,
    onAddWord: (String) -> Unit,
    onRemoveWord: (String) -> Unit,
    onAddPresetPack: (BlacklistPresetPack) -> Unit,
    onSelectStyle: (CensorStyle) -> Unit,
    onNavigate: (String) -> Unit
) {
    var newWordText by remember { mutableStateOf("") }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    fun submitNewWord() {
        if (newWordText.isNotBlank()) {
            onAddWord(newWordText.trim().lowercase())
            newWordText = ""
        }
    }

    Scaffold(
        containerColor = PebbleBg,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            PebbleBottomNavigation(
                activeTab = "BLACKLIST",
                isPinConfigured = uiState.isPinConfigured,
                isSessionUnlocked = isSessionUnlocked,
                onNavigate = onNavigate
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "FILTER CONTROLS",
                        style = MaterialTheme.typography.labelSmall,
                        color = PebbleMuted
                    )
                    Text(
                        text = "Blacklist Manager",
                        style = MaterialTheme.typography.headlineLarge,
                        color = PebbleText
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(PebbleMint)
                        .clickable { onNavigate("SHIELD") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = PebbleForest,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Add words, multi-word phrases, or website domains (like reddit.com) to blur or guard in real time.",
                style = MaterialTheme.typography.bodyMedium,
                color = PebbleMuted
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newWordText,
                    onValueChange = { newWordText = it },
                    singleLine = true,
                    placeholder = { Text("Add word, phrase, or domain...", color = PebbleMutedLight) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitNewWord() }),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PebbleForest,
                        unfocusedBorderColor = PebbleBorder,
                        focusedContainerColor = PebbleCard,
                        unfocusedContainerColor = PebbleCard
                    )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { submitNewWord() },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PebbleForest),
                    modifier = Modifier.height(54.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            PebbleSectionLabel("Active Filtered Terms (${uiState.badWords.size})")
            Spacer(modifier = Modifier.height(8.dp))

            PebbleSurfaceCard(contentPadding = PaddingValues(16.dp)) {
                if (uiState.badWords.isEmpty()) {
                    Text(
                        text = "No filtered terms added yet. Add a word above or tap a starter pack below.",
                        fontSize = 12.sp,
                        color = PebbleMuted
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        uiState.badWords.forEach { word ->
                            Surface(
                                color = PebbleMint,
                                shape = RoundedCornerShape(100),
                                border = BorderStroke(1.dp, PebbleMintBorder),
                                modifier = Modifier.clickable {
                                    onRemoveWord(word)
                                    coroutineScope.launch {
                                        val res = snackbarHostState.showSnackbar(
                                            message = "Removed \"$word\"",
                                            actionLabel = "Undo",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            onAddWord(word)
                                        }
                                    }
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = word,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = PebbleForest
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove $word",
                                        tint = PebbleMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            PebbleSectionLabel("One-Tap Preset Packs")
            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SettingsManager.PRESET_PACKS.forEach { pack ->
                    val allAlreadyAdded = pack.words.all { it.lowercase() in uiState.badWords }
                    Surface(
                        color = if (allAlreadyAdded) PebbleMint else PebbleCard,
                        shape = RoundedCornerShape(100),
                        border = BorderStroke(1.dp, if (allAlreadyAdded) PebbleMintBorder else PebbleBorder),
                        modifier = Modifier.clickable { onAddPresetPack(pack) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (allAlreadyAdded) Icons.Rounded.CheckCircle else Icons.Rounded.Add,
                                contentDescription = null,
                                tint = PebbleForest,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = pack.title,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (allAlreadyAdded) PebbleForest else PebbleText
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            PebbleSectionLabel("Censor Visual Style")
            Spacer(modifier = Modifier.height(8.dp))

            PebbleSurfaceCard(contentPadding = PaddingValues(16.dp)) {
                CensorStyleOptionRow(
                    title = "Frosted Glass Blur (Recommended)",
                    subtitle = "Gentle sage frosted veil over exact word bounds",
                    selected = uiState.censorStyle == CensorStyle.FROSTED,
                    onClick = { onSelectStyle(CensorStyle.FROSTED) }
                )
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = PebbleBorder)
                Spacer(modifier = Modifier.height(10.dp))
                CensorStyleOptionRow(
                    title = "Solid Blackout Censor [████]",
                    subtitle = "Classic high-contrast block over filtered content",
                    selected = uiState.censorStyle == CensorStyle.BLACKOUT,
                    onClick = { onSelectStyle(CensorStyle.BLACKOUT) }
                )
            }
        }
    }
}

@Composable
private fun CensorStyleOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = PebbleText
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = PebbleMutedLight
            )
        }
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(selectedColor = PebbleForest)
        )
    }
}

// ==========================================
// 4. FRIENDLY INTERCEPT SCREEN
// ==========================================
@Composable
fun PebbleInterceptScreen(
    interceptTarget: String?,
    isLiveIntercept: Boolean,
    isPinConfigured: Boolean,
    onBackToSafety: () -> Unit,
    onAskGrownUp: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PebbleBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Reassurance Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isLiveIntercept) {
                IconButton(onClick = onBackToSafety) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = PebbleMuted
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(48.dp))
            }

            Surface(
                color = PebbleMint,
                shape = RoundedCornerShape(100),
                border = BorderStroke(1.dp, PebbleMintBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = PebbleForest,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Pebble has your back",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PebbleForest
                    )
                }
            }
            Spacer(modifier = Modifier.width(48.dp))
        }

        Spacer(modifier = Modifier.height(16.dp))

        PebbleMascotIllustration(showCardContainer = false, imageSize = 132.dp)

        Spacer(modifier = Modifier.height(20.dp))

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Let's try a\nfriendlier place.",
                style = MaterialTheme.typography.headlineLarge,
                color = PebbleText,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "This page isn't for your age group. You haven't done anything wrong — we're here to help you explore safely.",
                style = MaterialTheme.typography.bodyMedium,
                color = PebbleMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            if (!interceptTarget.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    color = PebblePeach,
                    shape = RoundedCornerShape(100),
                    border = BorderStroke(1.dp, PebblePeachBorder)
                ) {
                    Text(
                        text = "Guarded site: $interceptTarget",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = PebbleAmber,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        PebbleSurfaceCard(
            containerColor = PebbleCard,
            borderColor = PebbleBorder,
            contentPadding = PaddingValues(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(PebbleMint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Eco,
                        contentDescription = null,
                        tint = PebbleForest,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Why was this paused?",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = PebbleText
                    )
                    Text(
                        text = "A restricted keyword or domain appeared in your browser.",
                        fontSize = 12.sp,
                        color = PebbleMuted
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Column(modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onBackToSafety,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PebbleForest),
                shape = RoundedCornerShape(100)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Back to safety",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onAskGrownUp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(100),
                border = BorderStroke(2.dp, PebbleForest)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = PebbleForest,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isPinConfigured) "Ask a grown-up (5 min pass)" else "Allow once & go back",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PebbleForest
                )
            }
        }
    }
}

// ==========================================
// 5. PARENTAL LOCK & SYSTEM HEALTH SCREEN
// ==========================================
@Composable
fun PebbleParentScreen(
    uiState: PebbleUiSnapshot,
    permissions: PermissionSnapshot,
    isAccessibilityLive: Boolean,
    isScreenCaptureLive: Boolean,
    audioModelStatus: AudioModelStatus,
    isSessionUnlocked: Boolean,
    onSetOrChangePin: () -> Unit,
    onRemovePin: () -> Unit,
    onLockSettingsNow: () -> Unit,
    onUpdateProfileName: (String) -> Unit,
    onOpenPermissionSetup: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onNavigate: (String) -> Unit
) {
    var editingName by remember(uiState.profileName) { mutableStateOf(uiState.profileName) }
    val coreProtectionLive = uiState.isShieldEnabled && (isAccessibilityLive || isScreenCaptureLive)

    Scaffold(
        containerColor = PebbleBg,
        bottomBar = {
            PebbleBottomNavigation(
                activeTab = "PARENT",
                isPinConfigured = uiState.isPinConfigured,
                isSessionUnlocked = isSessionUnlocked,
                onNavigate = onNavigate
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "PARENTAL INSIGHTS",
                        style = MaterialTheme.typography.labelSmall,
                        color = PebbleMuted
                    )
                    Text(
                        text = "A safer space.",
                        style = MaterialTheme.typography.headlineLarge,
                        color = PebbleText
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(PebbleMint)
                        .clickable { onNavigate("SHIELD") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = PebbleForest,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 4-Digit Master PIN Card
            PebbleSurfaceCard(contentPadding = PaddingValues(20.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(PebbleMint),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = PebbleForest,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (uiState.isPinConfigured) "Parental PIN Protection Active" else "Set 4-Digit Master PIN",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        color = PebbleText,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Settings, blacklist edits, and disabling shields require your 4-digit PIN.",
                        fontSize = 12.sp,
                        color = PebbleMuted,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = onSetOrChangePin,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PebbleForest),
                        shape = RoundedCornerShape(100)
                    ) {
                        Text(
                            text = if (uiState.isPinConfigured) "Change 4-Digit Master PIN" else "Create 4-Digit Master PIN",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }

                    if (uiState.isPinConfigured) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onLockSettingsNow,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(100),
                                border = BorderStroke(1.dp, PebbleMintBorder)
                            ) {
                                Text(
                                    text = "Lock Now",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PebbleForest
                                )
                            }
                            OutlinedButton(
                                onClick = onRemovePin,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(100),
                                border = BorderStroke(1.dp, PebbleBorder)
                            ) {
                                Text(
                                    text = "Remove PIN",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PebbleMuted
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Profile Name Setting
            PebbleSectionLabel("Profile Name")
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = editingName,
                    onValueChange = { editingName = it },
                    singleLine = true,
                    placeholder = { Text("Display name", color = PebbleMutedLight) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onUpdateProfileName(editingName) }),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PebbleForest,
                        unfocusedBorderColor = PebbleBorder,
                        focusedContainerColor = PebbleCard,
                        unfocusedContainerColor = PebbleCard
                    )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onUpdateProfileName(editingName) },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PebbleForest),
                    modifier = Modifier.height(54.dp)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Guarded Apps Status Card (from pebble_app_preview.html)
            PebbleSectionLabel("Protected Apps Status")
            Spacer(modifier = Modifier.height(8.dp))

            PebbleSurfaceCard(contentPadding = PaddingValues(16.dp)) {
                GuardedAppRow("YouTube & YouTube Kids", coreProtectionLive)
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = PebbleBorder)
                Spacer(modifier = Modifier.height(10.dp))
                GuardedAppRow("TikTok & Instagram Feeds", coreProtectionLive)
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = PebbleBorder)
                Spacer(modifier = Modifier.height(10.dp))
                GuardedAppRow("Google Chrome & Browsers", uiState.isShieldEnabled && isAccessibilityLive)
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Android System Services Health Banner
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = PebbleMint,
                border = BorderStroke(1.dp, PebbleMintBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !permissions.allOneTimePermissionsGranted) {
                        onOpenPermissionSetup()
                    }
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Android System Services",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        color = PebbleForest
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    ServiceStatusLine(
                        label = "Accessibility zero-lag text filter",
                        status = when {
                            isAccessibilityLive && uiState.isShieldEnabled && uiState.isVisualCensorOn -> "Active"
                            permissions.accessibilityGranted -> "Paused"
                            else -> "Tap to allow once"
                        },
                        isHealthy = isAccessibilityLive && uiState.isShieldEnabled
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    ServiceStatusLine(
                        label = "Internal audio & image capture",
                        status = if (isScreenCaptureLive) "Active" else "Standby",
                        isHealthy = isScreenCaptureLive
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    ServiceStatusLine(
                        label = "Vosk offline speech model",
                        status = when (audioModelStatus) {
                            is AudioModelStatus.Ready -> "Ready"
                            is AudioModelStatus.Downloading -> "Downloading ${audioModelStatus.progressPercent}%"
                            is AudioModelStatus.Error -> audioModelStatus.message
                            is AudioModelStatus.Unsupported -> "Requires Android 10+"
                            is AudioModelStatus.Idle -> "Standby"
                        },
                        isHealthy = audioModelStatus is AudioModelStatus.Ready
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !uiState.isBatteryUnrestricted) {
                                onOpenBatterySettings()
                            },
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Background keep-alive priority",
                            fontSize = 12.sp,
                            color = PebbleMuted
                        )
                        Text(
                            text = if (uiState.isBatteryUnrestricted) "Unrestricted" else "Standard (Tap)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (uiState.isBatteryUnrestricted) PebbleForest else PebbleAmber
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuardedAppRow(name: String, protected: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (protected) Icons.Rounded.CheckCircle else Icons.Rounded.Shield,
                contentDescription = null,
                tint = if (protected) PebbleForest else PebbleMutedLight,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = name,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = PebbleText
            )
        }
        Text(
            text = if (protected) "Protected ✓" else "Paused",
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (protected) PebbleForest else PebbleMutedLight
        )
    }
}

@Composable
private fun ServiceStatusLine(label: String, status: String, isHealthy: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = PebbleMuted
        )
        Text(
            text = status,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (isHealthy) PebbleForest else PebbleAmber
        )
    }
}
