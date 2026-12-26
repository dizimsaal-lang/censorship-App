package com.example.censorship.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.censorship.AudioEngine
import com.example.censorship.AudioModelStatus
import com.example.censorship.CensorMatcher
import com.example.censorship.CensorStyle
import com.example.censorship.R
import com.example.censorship.ui.theme.*

data class PermissionSnapshot(
    val overlayGranted: Boolean,
    val accessibilityGranted: Boolean,
    val audioGranted: Boolean,
    val notificationsGranted: Boolean
) {
    val missingCount: Int
        get() = listOf(
            overlayGranted,
            accessibilityGranted,
            audioGranted,
            notificationsGranted
        ).count { !it }

    val allOneTimePermissionsGranted: Boolean
        get() = missingCount == 0
}

enum class PinDialogMode {
    VERIFY,
    CREATE
}

@Composable
fun PebbleBrandHeader(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Eco,
            contentDescription = "Pebble",
            tint = PebbleForest,
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "pebble",
            fontSize = 26.sp,
            fontWeight = FontWeight.Black,
            color = PebbleForest,
            letterSpacing = (-0.5).sp
        )
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            color = PebbleMint,
            shape = RoundedCornerShape(100),
            border = BorderStroke(1.dp, PebbleMintBorder)
        ) {
            Text(
                text = "CENSOR AI",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = PebbleForest,
                letterSpacing = 0.6.sp
            )
        }
    }
}

@Composable
fun PebbleMascotIllustration(
    modifier: Modifier = Modifier,
    showCardContainer: Boolean = true,
    imageSize: Dp = 148.dp
) {
    if (showCardContainer) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(228.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(PebbleMint)
                .clickable(enabled = false) {},
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color.Transparent,
                shape = RoundedCornerShape(32.dp),
                border = BorderStroke(1.dp, PebbleMintBorder)
            ) {}

            // Subtle floating accent orbs inspired by Pebble's calm craft
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 24.dp, top = 22.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.75f))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 22.dp, bottom = 22.dp)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(PebblePeach)
            )
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = PebbleAmber.copy(alpha = 0.45f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 28.dp, top = 24.dp)
                    .size(24.dp)
            )
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = PebbleForest.copy(alpha = 0.16f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 28.dp, bottom = 24.dp)
                    .size(22.dp)
            )

            Surface(
                shape = CircleShape,
                color = Color.White,
                border = BorderStroke(2.dp, PebbleMintBorder),
                shadowElevation = 4.dp,
                modifier = Modifier.size(imageSize + 18.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(id = R.drawable.pebble_mascot),
                        contentDescription = "Pebble Mascot",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(imageSize)
                            .clip(CircleShape)
                    )
                }
            }
        }
    } else {
        Surface(
            shape = CircleShape,
            color = Color.White,
            border = BorderStroke(2.dp, PebbleMintBorder),
            shadowElevation = 3.dp,
            modifier = modifier.size(imageSize + 16.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Image(
                    painter = painterResource(id = R.drawable.pebble_mascot),
                    contentDescription = "Pebble Mascot",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(imageSize)
                        .clip(CircleShape)
                )
            }
        }
    }
}

@Composable
fun PebbleSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = PebbleMuted,
        modifier = modifier.padding(horizontal = 4.dp)
    )
}

@Composable
fun PebbleSurfaceCard(
    modifier: Modifier = Modifier,
    containerColor: Color = PebbleCard,
    borderColor: Color = PebbleBorder,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun PebbleCensorEngineRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    checked: Boolean,
    statusBadge: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(21.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = PebbleText
                    )
                    if (statusBadge != null) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = iconBg,
                            shape = RoundedCornerShape(100)
                        ) {
                            Text(
                                text = statusBadge,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = iconTint,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = PebbleMutedLight,
                    lineHeight = 16.sp
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = PebbleForest,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = PebbleBorder,
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

@Composable
fun PebbleQuickStatCard(
    value: String,
    label: String,
    icon: ImageVector,
    tint: Color,
    iconBg: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = PebbleCard,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, PebbleBorder),
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = value,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    color = tint
                )
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = PebbleMuted
                )
            }
        }
    }
}

@Composable
fun AudioModelStatusBadge(status: AudioModelStatus): String? = when (status) {
    is AudioModelStatus.Idle -> null
    is AudioModelStatus.Downloading -> "AI ${status.progressPercent}%"
    is AudioModelStatus.Ready -> "AI Ready"
    is AudioModelStatus.Error -> "Check Audio"
    is AudioModelStatus.Unsupported -> "Android 10+"
}

@Composable
fun PebblePermissionSetupModal(
    snapshot: PermissionSnapshot,
    onGrantNext: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenOverlay: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenAudio: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = PebbleCard,
            border = BorderStroke(1.dp, PebbleBorder),
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(PebbleMint),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = PebbleForest,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "One-Time Permissions",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Black,
                                color = PebbleText
                            )
                            Text(
                                text = if (snapshot.allOneTimePermissionsGranted) {
                                    "All set — Pebble won't ask again"
                                } else {
                                    "${snapshot.missingCount} left to grant once"
                                },
                                fontSize = 12.sp,
                                color = PebbleMuted
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = PebbleMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                PermissionRowItem(
                    title = "Display Over Apps",
                    subtitle = "Draws frosted blur capsules over blocked words",
                    granted = snapshot.overlayGranted,
                    onClick = onOpenOverlay
                )
                Spacer(modifier = Modifier.height(8.dp))
                PermissionRowItem(
                    title = "Accessibility Text Filter",
                    subtitle = "Zero-lag text & safe browser guard across apps",
                    granted = snapshot.accessibilityGranted,
                    onClick = onOpenAccessibility
                )
                Spacer(modifier = Modifier.height(8.dp))
                PermissionRowItem(
                    title = "Audio Capture Access",
                    subtitle = "Required by Android for internal video bleeping",
                    granted = snapshot.audioGranted,
                    onClick = onOpenAudio
                )
                Spacer(modifier = Modifier.height(8.dp))
                PermissionRowItem(
                    title = "Shield Notifications",
                    subtitle = "Keeps live background protection running smoothly",
                    granted = snapshot.notificationsGranted,
                    onClick = onOpenNotifications
                )

                Spacer(modifier = Modifier.height(18.dp))

                Button(
                    onClick = {
                        if (snapshot.allOneTimePermissionsGranted) onDismiss() else onGrantNext()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(100),
                    colors = ButtonDefaults.buttonColors(containerColor = PebbleForest)
                ) {
                    Text(
                        text = if (snapshot.allOneTimePermissionsGranted) {
                            "Done — All Granted"
                        } else {
                            "Grant Next Missing Permission"
                        },
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionRowItem(
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (granted) PebbleMint else PebbleBg,
        label = "permBg"
    )
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(1.dp, if (granted) PebbleMintBorder else PebbleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !granted, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = PebbleText
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = PebbleMuted
                )
            }
            if (granted) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Granted",
                    tint = PebbleForest,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                Surface(
                    color = PebbleForest,
                    shape = RoundedCornerShape(100)
                ) {
                    Text(
                        text = "Allow",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun PebblePinKeypadDialog(
    mode: PinDialogMode,
    subtitleOverride: String? = null,
    onValidatePin: (String) -> Boolean,
    onPinConfirmed: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var enteredDigits by remember { mutableStateOf("") }
    var firstStepPin by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val title = when {
        mode == PinDialogMode.VERIFY -> "Parent PIN Required"
        firstStepPin == null -> "Set 4-Digit Master PIN"
        else -> "Confirm Master PIN"
    }
    val subtitle = subtitleOverride ?: when {
        mode == PinDialogMode.VERIFY -> "Enter your 4-digit PIN to unlock protected controls."
        firstStepPin == null -> "Lock settings and filters so children cannot disable Pebble."
        else -> "Re-enter the same 4 digits to confirm."
    }

    fun handleDigit(digit: String) {
        if (enteredDigits.length >= 4) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        errorMessage = null
        val updated = enteredDigits + digit
        enteredDigits = updated

        if (updated.length == 4) {
            if (mode == PinDialogMode.VERIFY) {
                if (onValidatePin(updated)) {
                    onPinConfirmed(updated)
                } else {
                    errorMessage = "Incorrect PIN. Try again."
                    enteredDigits = ""
                }
            } else {
                val pendingFirst = firstStepPin
                if (pendingFirst == null) {
                    firstStepPin = updated
                    enteredDigits = ""
                } else if (pendingFirst == updated) {
                    onPinConfirmed(updated)
                } else {
                    errorMessage = "PINs did not match. Start over."
                    firstStepPin = null
                    enteredDigits = ""
                }
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = PebbleCard,
            border = BorderStroke(1.dp, PebbleBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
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
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    color = PebbleText,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = PebbleMuted,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(18.dp))

                // 4-Dot Visual PIN Indicator
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(4) { index ->
                        val filled = index < enteredDigits.length
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        errorMessage != null -> PebbleDanger.copy(alpha = 0.25f)
                                        filled -> PebbleForest
                                        else -> PebbleBorder
                                    }
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = errorMessage ?: " ",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = PebbleDanger
                )
                Spacer(modifier = Modifier.height(8.dp))

                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9")
                )
                for (row in rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        for (num in row) {
                            PinKeyButton(label = num) { handleDigit(num) }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Text(
                            text = "Cancel",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = PebbleMuted
                        )
                    }
                    PinKeyButton(label = "0") { handleDigit("0") }
                    Surface(
                        shape = CircleShape,
                        color = PebbleBg,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (enteredDigits.isNotEmpty()) {
                                    enteredDigits = enteredDigits.dropLast(1)
                                }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = "Backspace",
                                tint = PebbleText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinKeyButton(label: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = PebbleMint.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, PebbleMintBorder),
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = PebbleText
            )
        }
    }
}

@Composable
fun PebbleBottomNavigation(
    activeTab: String,
    isPinConfigured: Boolean,
    isSessionUnlocked: Boolean,
    onNavigate: (String) -> Unit
) {
    Surface(
        color = Color.White,
        shadowElevation = 4.dp
    ) {
        Column {
            HorizontalDivider(color = PebbleBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PebbleBottomNavItem(
                    label = "Shield",
                    icon = Icons.Rounded.Shield,
                    active = activeTab == "SHIELD",
                    showLockDot = false
                ) { onNavigate("SHIELD") }

                PebbleBottomNavItem(
                    label = "Blacklist",
                    icon = Icons.Rounded.Tune,
                    active = activeTab == "BLACKLIST",
                    showLockDot = isPinConfigured && !isSessionUnlocked
                ) { onNavigate("BLACKLIST") }

                PebbleBottomNavItem(
                    label = "Parents",
                    icon = Icons.Rounded.Lock,
                    active = activeTab == "PARENT",
                    showLockDot = isPinConfigured && !isSessionUnlocked
                ) { onNavigate("PARENT") }
            }
        }
    }
}

@Composable
private fun PebbleBottomNavItem(
    label: String,
    icon: ImageVector,
    active: Boolean,
    showLockDot: Boolean,
    onClick: () -> Unit
) {
    val tint = if (active) PebbleForest else PebbleMutedLight
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(24.dp)
            )
            if (showLockDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(PebbleAmber)
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = tint
        )
    }
}

@Composable
fun PebbleTestSandboxDialog(
    badWords: List<String>,
    censorStyle: CensorStyle,
    onDismiss: () -> Unit
) {
    var sampleInput by remember {
        mutableStateOf("Keep your p@ssw0rd and s e c r e t safe, don't be stupid!")
    }
    val compiled = remember(badWords) { CensorMatcher.compileBlacklist(badWords) }
    val matches = remember(sampleInput, compiled) {
        CensorMatcher.findVisualMatches(sampleInput, compiled)
    }
    var activeTrack by remember { mutableStateOf<android.media.AudioTrack?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                activeTrack?.stop()
                activeTrack?.release()
            }
        }
    }

    val previewText = remember(sampleInput, matches, censorStyle) {
        buildAnnotatedString {
            var cursor = 0
            for (span in matches) {
                if (span.startIndex > cursor) {
                    append(sampleInput.substring(cursor, span.startIndex))
                }
                val maskLength = (span.endIndex - span.startIndex).coerceIn(3, 12)
                if (censorStyle == CensorStyle.FROSTED) {
                    withStyle(
                        SpanStyle(
                            color = PebbleForest,
                            background = PebbleMint,
                            fontWeight = FontWeight.ExtraBold
                        )
                    ) {
                        append(" ${"•".repeat(maskLength)} ")
                    }
                } else {
                    withStyle(
                        SpanStyle(
                            color = PebbleText,
                            background = PebbleText,
                            fontWeight = FontWeight.ExtraBold
                        )
                    ) {
                        append(" ${"█".repeat(maskLength)} ")
                    }
                }
                cursor = span.endIndex
            }
            if (cursor < sampleInput.length) {
                append(sampleInput.substring(cursor))
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = PebbleCard,
            border = BorderStroke(1.dp, PebbleBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(PebbleMint),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Science,
                                contentDescription = null,
                                tint = PebbleForest,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Live Filter Sandbox",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Black,
                                color = PebbleText
                            )
                            Text(
                                text = "Test word matching & censor bleep right here",
                                fontSize = 11.sp,
                                color = PebbleMuted
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = PebbleMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = sampleInput,
                    onValueChange = { sampleInput = it },
                    label = { Text("Try typing obfuscated words", fontSize = 12.sp) },
                    shape = RoundedCornerShape(16.dp),
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PebbleForest,
                        unfocusedBorderColor = PebbleBorder,
                        focusedContainerColor = PebbleBg,
                        unfocusedContainerColor = PebbleBg
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = PebbleBg,
                    border = BorderStroke(1.dp, PebbleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (censorStyle == CensorStyle.FROSTED) {
                                    "FROSTED GLASS OUTPUT"
                                } else {
                                    "BLACKOUT OUTPUT"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = PebbleMuted
                            )
                            Surface(
                                color = if (matches.isNotEmpty()) PebbleMint else PebbleBorder,
                                shape = RoundedCornerShape(100)
                            ) {
                                Text(
                                    text = "${matches.size} blocked",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (matches.isNotEmpty()) PebbleForest else PebbleMuted,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = previewText,
                            fontSize = 14.sp,
                            color = PebbleText,
                            lineHeight = 22.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                activeTrack?.stop()
                                activeTrack?.release()
                                val track = AudioEngine.createStaticBleepTrack()
                                activeTrack = track
                                track?.play()
                            }
                        },
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(100),
                        border = BorderStroke(1.5.dp, PebbleViolet)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = PebbleViolet,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Test Bleep",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PebbleViolet
                        )
                    }

                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(100),
                        colors = ButtonDefaults.buttonColors(containerColor = PebbleForest)
                    ) {
                        Text("Done", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
