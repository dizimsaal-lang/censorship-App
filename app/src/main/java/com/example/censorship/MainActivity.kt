package com.example.censorship

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color as AndroidColor
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.censorship.ui.*
import com.example.censorship.ui.theme.CensorshipTheme
import com.example.censorship.ui.theme.PebbleBg

class MainActivity : ComponentActivity() {

    private var deepLinkScreen by mutableStateOf<String?>(null)
    private var deepLinkInterceptTarget by mutableStateOf<String?>(null)
    private var deepLinkIsLiveIntercept by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                AndroidColor.WHITE,
                AndroidColor.WHITE
            )
        )
        consumeIntent(intent)

        setContent {
            CensorshipTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = PebbleBg) {
                    PebbleAppRoot(
                        externalScreenRequest = deepLinkScreen,
                        externalInterceptTarget = deepLinkInterceptTarget,
                        externalIsLiveIntercept = deepLinkIsLiveIntercept,
                        onClearExternalRequest = {
                            deepLinkScreen = null
                            deepLinkIsLiveIntercept = false
                        },
                        onGoDeviceHome = {
                            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                                addCategory(Intent.CATEGORY_HOME)
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            startActivity(homeIntent)
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        val requested = intent?.getStringExtra(CensorAccessibilityService.EXTRA_OPEN_SCREEN)
        if (requested == "INTERCEPT") {
            deepLinkScreen = "INTERCEPT"
            deepLinkInterceptTarget = intent.getStringExtra(CensorAccessibilityService.EXTRA_INTERCEPT_TARGET)
            deepLinkIsLiveIntercept = true
        }
    }
}

@Composable
private fun PebbleAppRoot(
    externalScreenRequest: String?,
    externalInterceptTarget: String?,
    externalIsLiveIntercept: Boolean,
    onClearExternalRequest: () -> Unit,
    onGoDeviceHome: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settingsManager = remember { SettingsManager(context) }

    fun snapshotSettings(): PebbleUiSnapshot = PebbleUiSnapshot(
        profileName = settingsManager.profileName,
        isShieldEnabled = settingsManager.isShieldEnabled,
        isVisualCensorOn = settingsManager.isVisualCensorOn,
        isAudioBleeperOn = settingsManager.isAudioBleeperOn,
        isImageCensorOn = settingsManager.isImageCensorOn,
        isInterceptOn = settingsManager.isInterceptOn,
        censorStyle = settingsManager.censorStyle,
        badWords = settingsManager.getBadWords().toList(),
        wordsToday = settingsManager.wordsCensoredToday,
        bleepsToday = settingsManager.audioBleepsToday,
        imagesToday = settingsManager.imagesBlockedToday,
        interceptsToday = settingsManager.interceptsToday,
        isPinConfigured = settingsManager.isPinConfigured(),
        isBatteryUnrestricted = settingsManager.isIgnoringBatteryOptimizations()
    )

    fun snapshotPermissions(): PermissionSnapshot = PermissionSnapshot(
        overlayGranted = settingsManager.canDrawOverlays(),
        accessibilityGranted = settingsManager.isAccessibilityServiceEnabled(),
        audioGranted = settingsManager.hasRecordAudioPermission(),
        notificationsGranted = settingsManager.hasNotificationPermission()
    )

    var uiSnapshot by remember { mutableStateOf(snapshotSettings()) }
    var permissionSnapshot by remember { mutableStateOf(snapshotPermissions()) }
    var hasCompletedOnboarding by remember { mutableStateOf(settingsManager.hasCompletedOnboarding) }
    var currentScreen by remember { mutableStateOf("SHIELD") }
    var isSessionUnlocked by remember { mutableStateOf(!settingsManager.isPinConfigured()) }

    var showPermissionModal by remember { mutableStateOf(false) }
    var showTestSandboxModal by remember { mutableStateOf(false) }
    var pendingPinAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var activePinDialogMode by remember { mutableStateOf<PinDialogMode?>(null) }
    var activePinSubtitle by remember { mutableStateOf<String?>(null) }

    val isAccessibilityLive by ProtectionState.isAccessibilityRunning.collectAsState()
    val isScreenCaptureLive by ProtectionState.isScreenCaptureRunning.collectAsState()
    val audioModelStatus by ProtectionState.audioModelStatus.collectAsState()

    // Live preference sync (including background stat updates)
    DisposableEffect(settingsManager) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            uiSnapshot = snapshotSettings()
            if (!settingsManager.isPinConfigured()) {
                isSessionUnlocked = true
            }
        }
        settingsManager.registerListener(listener)
        onDispose { settingsManager.unregisterListener(listener) }
    }

    // Refresh permission statuses automatically whenever returning from Android Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionSnapshot = snapshotPermissions()
                uiSnapshot = snapshotSettings()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Handle deep-link intercepts triggered by CensorAccessibilityService
    LaunchedEffect(externalScreenRequest) {
        if (externalScreenRequest == "INTERCEPT") {
            currentScreen = "INTERCEPT"
        }
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(context, CensorService::class.java).apply {
                action = CensorService.ACTION_START
                putExtra("RESULT_CODE", result.resultCode)
                putExtra("RESULT_DATA", result.data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
            settingsManager.isShieldEnabled = true
        }
    }

    var audioPromptAttempted by remember { mutableStateOf(false) }
    var notifPromptAttempted by remember { mutableStateOf(false) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionSnapshot = snapshotPermissions()
        if (!granted) {
            Toast.makeText(
                context,
                "Audio permission allows Pebble to mute spoken profanity.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        permissionSnapshot = snapshotPermissions()
    }

    fun openAppDetailsSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(intent)
    }

    fun openOverlayPermissionSettings() {
        if (permissionSnapshot.overlayGranted) return
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(intent)
    }

    fun openAccessibilityPermissionSettings() {
        if (permissionSnapshot.accessibilityGranted) return
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun requestAudioPermissionOnce() {
        if (permissionSnapshot.audioGranted) return
        val activity = context as? Activity
        if (audioPromptAttempted && activity != null &&
            !activity.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
        ) {
            openAppDetailsSettings()
        } else {
            audioPromptAttempted = true
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun requestNotificationPermissionOnce() {
        if (permissionSnapshot.notificationsGranted) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val activity = context as? Activity
            if (notifPromptAttempted && activity != null &&
                !activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
            ) {
                openAppDetailsSettings()
            } else {
                notifPromptAttempted = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun grantNextMissingPermission() {
        val current = snapshotPermissions()
        permissionSnapshot = current
        when {
            !current.overlayGranted -> openOverlayPermissionSettings()
            !current.accessibilityGranted -> openAccessibilityPermissionSettings()
            !current.audioGranted -> requestAudioPermissionOnce()
            !current.notificationsGranted -> requestNotificationPermissionOnce()
            else -> showPermissionModal = false
        }
    }

    fun launchMediaProjectionCapture() {
        val perms = snapshotPermissions()
        permissionSnapshot = perms
        if (!perms.overlayGranted) {
            showPermissionModal = true
            return
        }
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    fun stopCaptureService() {
        val stopIntent = Intent(context, CensorService::class.java).apply {
            action = CensorService.ACTION_STOP
        }
        context.startService(stopIntent)
    }

    fun runWithParentPinIfNeeded(
        alwaysAskEvenIfUnlocked: Boolean = false,
        subtitle: String? = null,
        action: () -> Unit
    ) {
        if (!settingsManager.isPinConfigured()) {
            action()
            return
        }
        if (isSessionUnlocked && !alwaysAskEvenIfUnlocked) {
            action()
            return
        }
        pendingPinAction = action
        activePinSubtitle = subtitle
        activePinDialogMode = PinDialogMode.VERIFY
    }

    fun navigateToTab(targetScreen: String) {
        onClearExternalRequest()
        if (targetScreen == "BLACKLIST" || targetScreen == "PARENT") {
            runWithParentPinIfNeeded(subtitle = "Enter Parent PIN to access controls.") {
                currentScreen = targetScreen
            }
        } else {
            currentScreen = targetScreen
        }
    }

    if (externalIsLiveIntercept && currentScreen == "INTERCEPT") {
        BackHandler {
            onClearExternalRequest()
            currentScreen = "SHIELD"
            onGoDeviceHome()
        }
    } else if (hasCompletedOnboarding && currentScreen != "SHIELD") {
        BackHandler {
            currentScreen = "SHIELD"
        }
    }

    val displayedScreen = if (!hasCompletedOnboarding) "ONBOARDING" else currentScreen

    Crossfade(targetState = displayedScreen, label = "pebbleNav") { screen ->
        when (screen) {
            "ONBOARDING" -> PebbleOnboardingScreen(
                initialName = uiSnapshot.profileName,
                permissionSnapshot = permissionSnapshot,
                onSaveName = { name -> settingsManager.profileName = name },
                onApplyPreset = { pack -> settingsManager.addPresetPack(pack) },
                onOpenPermissionSetup = { showPermissionModal = true },
                onCompleteOnboarding = {
                    settingsManager.hasCompletedOnboarding = true
                    hasCompletedOnboarding = true
                }
            )

            "SHIELD" -> PebbleShieldDashboard(
                uiState = uiSnapshot,
                permissions = permissionSnapshot,
                isAccessibilityLive = isAccessibilityLive,
                isScreenCaptureLive = isScreenCaptureLive,
                audioModelStatus = audioModelStatus,
                isSessionUnlocked = isSessionUnlocked,
                onToggleMasterShield = { enable ->
                    if (enable) {
                        settingsManager.isShieldEnabled = true
                        val perms = snapshotPermissions()
                        permissionSnapshot = perms
                        if (!perms.allOneTimePermissionsGranted) {
                            showPermissionModal = true
                        } else if ((uiSnapshot.isAudioBleeperOn || uiSnapshot.isImageCensorOn) && !isScreenCaptureLive) {
                            launchMediaProjectionCapture()
                        }
                    } else {
                        runWithParentPinIfNeeded(subtitle = "Enter Parent PIN to pause Pebble Shield.") {
                            settingsManager.isShieldEnabled = false
                            if (isScreenCaptureLive) {
                                stopCaptureService()
                            }
                        }
                    }
                },
                onToggleVisualCensor = { enable ->
                    if (enable) {
                        settingsManager.isVisualCensorOn = true
                        if (!permissionSnapshot.accessibilityGranted || !permissionSnapshot.overlayGranted) {
                            showPermissionModal = true
                        }
                    } else {
                        runWithParentPinIfNeeded(subtitle = "Enter Parent PIN to turn off Text Blur.") {
                            settingsManager.isVisualCensorOn = false
                        }
                    }
                },
                onToggleAudioBleeper = { enable ->
                    if (enable) {
                        settingsManager.isAudioBleeperOn = true
                        if (!permissionSnapshot.audioGranted || !permissionSnapshot.overlayGranted) {
                            showPermissionModal = true
                        } else if (uiSnapshot.isShieldEnabled && !isScreenCaptureLive) {
                            launchMediaProjectionCapture()
                        }
                    } else {
                        runWithParentPinIfNeeded(subtitle = "Enter Parent PIN to turn off Audio Bleeper.") {
                            settingsManager.isAudioBleeperOn = false
                        }
                    }
                },
                onToggleImageCensor = { enable ->
                    if (enable) {
                        settingsManager.isImageCensorOn = true
                        if (!permissionSnapshot.overlayGranted) {
                            showPermissionModal = true
                        } else if (uiSnapshot.isShieldEnabled && !isScreenCaptureLive) {
                            launchMediaProjectionCapture()
                        }
                    } else {
                        runWithParentPinIfNeeded(subtitle = "Enter Parent PIN to turn off Image Blocker.") {
                            settingsManager.isImageCensorOn = false
                        }
                    }
                },
                onToggleIntercept = { enable ->
                    if (enable) {
                        settingsManager.isInterceptOn = true
                        if (!permissionSnapshot.accessibilityGranted) {
                            showPermissionModal = true
                        }
                    } else {
                        runWithParentPinIfNeeded(subtitle = "Enter Parent PIN to turn off Safe Browser Intercept.") {
                            settingsManager.isInterceptOn = false
                        }
                    }
                },
                onOpenPermissionSetup = { showPermissionModal = true },
                onRequestMediaCapture = { launchMediaProjectionCapture() },
                onOpenSandbox = { showTestSandboxModal = true },
                onNavigate = { target ->
                    if (target == "INTERCEPT") {
                        onClearExternalRequest()
                        currentScreen = "INTERCEPT"
                    } else {
                        navigateToTab(target)
                    }
                }
            )

            "BLACKLIST" -> PebbleBlacklistScreen(
                uiState = uiSnapshot,
                isSessionUnlocked = isSessionUnlocked,
                onAddWord = { rawEntry ->
                    rawEntry.split(',')
                        .map { it.trim().lowercase() }
                        .filter { it.isNotEmpty() }
                        .forEach { settingsManager.addBadWord(it) }
                },
                onRemoveWord = { word -> settingsManager.removeBadWord(word) },
                onAddPresetPack = { pack ->
                    val added = settingsManager.addPresetPack(pack)
                    val msg = if (added > 0) "Added $added words from ${pack.title}" else "${pack.title} already included"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                },
                onSelectStyle = { style -> settingsManager.censorStyle = style },
                onNavigate = { target -> navigateToTab(target) }
            )

            "INTERCEPT" -> PebbleInterceptScreen(
                interceptTarget = externalInterceptTarget,
                isLiveIntercept = externalIsLiveIntercept,
                isPinConfigured = uiSnapshot.isPinConfigured,
                onBackToSafety = {
                    val wasLive = externalIsLiveIntercept
                    onClearExternalRequest()
                    currentScreen = "SHIELD"
                    if (wasLive) {
                        onGoDeviceHome()
                    }
                },
                onAskGrownUp = {
                    if (settingsManager.isPinConfigured()) {
                        runWithParentPinIfNeeded(
                            alwaysAskEvenIfUnlocked = true,
                            subtitle = "Parent PIN grants 5 minutes of temporary access."
                        ) {
                            ProtectionState.grantTemporaryInterceptBypass()
                            onClearExternalRequest()
                            currentScreen = "SHIELD"
                            Toast.makeText(context, "Temporary 5-minute bypass granted", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        ProtectionState.grantTemporaryInterceptBypass()
                        onClearExternalRequest()
                        currentScreen = "SHIELD"
                    }
                }
            )

            "PARENT" -> PebbleParentScreen(
                uiState = uiSnapshot,
                permissions = permissionSnapshot,
                isAccessibilityLive = isAccessibilityLive,
                isScreenCaptureLive = isScreenCaptureLive,
                audioModelStatus = audioModelStatus,
                isSessionUnlocked = isSessionUnlocked,
                onSetOrChangePin = {
                    activePinSubtitle = null
                    activePinDialogMode = PinDialogMode.CREATE
                },
                onRemovePin = {
                    settingsManager.pinCode = null
                    isSessionUnlocked = true
                    Toast.makeText(context, "Parent PIN removed", Toast.LENGTH_SHORT).show()
                },
                onLockSettingsNow = {
                    isSessionUnlocked = false
                    currentScreen = "SHIELD"
                    Toast.makeText(context, "Parent controls locked", Toast.LENGTH_SHORT).show()
                },
                onUpdateProfileName = { newName ->
                    settingsManager.profileName = newName
                    Toast.makeText(context, "Saved profile name", Toast.LENGTH_SHORT).show()
                },
                onOpenPermissionSetup = { showPermissionModal = true },
                onOpenBatterySettings = {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                },
                onNavigate = { target -> navigateToTab(target) }
            )
        }
    }

    if (showTestSandboxModal) {
        PebbleTestSandboxDialog(
            badWords = uiSnapshot.badWords,
            censorStyle = uiSnapshot.censorStyle,
            onDismiss = { showTestSandboxModal = false }
        )
    }

    if (showPermissionModal) {
        PebblePermissionSetupModal(
            snapshot = permissionSnapshot,
            onGrantNext = { grantNextMissingPermission() },
            onOpenNotifications = { requestNotificationPermissionOnce() },
            onOpenOverlay = { openOverlayPermissionSettings() },
            onOpenAccessibility = { openAccessibilityPermissionSettings() },
            onOpenAudio = { requestAudioPermissionOnce() },
            onDismiss = { showPermissionModal = false }
        )
    }

    activePinDialogMode?.let { mode ->
        PebblePinKeypadDialog(
            mode = mode,
            subtitleOverride = activePinSubtitle,
            onValidatePin = { candidate -> settingsManager.verifyPin(candidate) },
            onPinConfirmed = { confirmedPin ->
                if (mode == PinDialogMode.CREATE) {
                    settingsManager.pinCode = confirmedPin
                    isSessionUnlocked = true
                    Toast.makeText(context, "4-digit Master PIN saved", Toast.LENGTH_SHORT).show()
                } else {
                    isSessionUnlocked = true
                    val action = pendingPinAction
                    pendingPinAction = null
                    action?.invoke()
                }
                activePinDialogMode = null
                activePinSubtitle = null
            },
            onDismiss = {
                pendingPinAction = null
                activePinDialogMode = null
                activePinSubtitle = null
            }
        )
    }
}
