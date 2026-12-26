package com.example.censorship

import android.accessibilityservice.AccessibilityServiceInfo
import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CensorStyle {
    FROSTED,
    BLACKOUT
}

sealed class AudioModelStatus {
    data object Idle : AudioModelStatus()
    data class Downloading(val progressPercent: Int) : AudioModelStatus()
    data object Ready : AudioModelStatus()
    data class Error(val message: String) : AudioModelStatus()
    data object Unsupported : AudioModelStatus()
}

data class BlacklistPresetPack(
    val id: String,
    val title: String,
    val description: String,
    val words: Set<String>
)

/**
 * In-process live status bridge shared between Pebble background engines and Compose UI.
 */
object ProtectionState {
    private val _isScreenCaptureRunning = MutableStateFlow(false)
    val isScreenCaptureRunning: StateFlow<Boolean> = _isScreenCaptureRunning.asStateFlow()

    private val _isAccessibilityRunning = MutableStateFlow(false)
    val isAccessibilityRunning: StateFlow<Boolean> = _isAccessibilityRunning.asStateFlow()

    private val _audioModelStatus = MutableStateFlow<AudioModelStatus>(AudioModelStatus.Idle)
    val audioModelStatus: StateFlow<AudioModelStatus> = _audioModelStatus.asStateFlow()

    private val _activeForegroundPackage = MutableStateFlow<String?>(null)
    val activeForegroundPackage: StateFlow<String?> = _activeForegroundPackage.asStateFlow()

    @Volatile
    var interceptBypassUntilMs: Long = 0L

    fun setScreenCaptureRunning(running: Boolean) {
        _isScreenCaptureRunning.value = running
    }

    fun setAccessibilityRunning(running: Boolean) {
        _isAccessibilityRunning.value = running
    }

    fun setAudioModelStatus(status: AudioModelStatus) {
        _audioModelStatus.value = status
    }

    fun setActiveForegroundPackage(packageName: String?) {
        _activeForegroundPackage.value = packageName
    }

    fun grantTemporaryInterceptBypass(durationMs: Long = 5 * 60 * 1000L) {
        interceptBypassUntilMs = System.currentTimeMillis() + durationMs
    }

    fun isInterceptBypassed(): Boolean = System.currentTimeMillis() < interceptBypassUntilMs
}

/**
 * Persistent preferences store for Pebble's word blacklist, AI engine toggles,
 * visual style, daily protection stats, and Parental PIN lock.
 */
class SettingsManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("CensorPrefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_BAD_WORDS = "BAD_WORDS"
        private const val KEY_BAD_WORDS_SEEDED = "BAD_WORDS_SEEDED"
        private const val KEY_ONBOARDING_DONE = "ONBOARDING_DONE"
        private const val KEY_PROFILE_NAME = "PROFILE_NAME"
        private const val KEY_SHIELD_ENABLED = "SHIELD_ENABLED"
        private const val KEY_VISUAL_CENSOR = "VISUAL_CENSOR"
        private const val KEY_AUDIO_BLEEPER = "AUDIO_BLEEPER"
        private const val KEY_IMAGE_CENSOR = "IMAGE_CENSOR"
        private const val KEY_INTERCEPT_ON = "INTERCEPT_ON"
        private const val KEY_CENSOR_STYLE = "CENSOR_STYLE"
        private const val KEY_PIN_CODE = "PIN_CODE"
        private const val KEY_STATS_DATE = "STATS_DATE"
        private const val KEY_WORDS_TODAY = "WORDS_TODAY"
        private const val KEY_BLEEPS_TODAY = "BLEEPS_TODAY"
        private const val KEY_IMAGES_TODAY = "IMAGES_TODAY"
        private const val KEY_INTERCEPTS_TODAY = "INTERCEPTS_TODAY"

        private val EXEMPT_SYSTEM_PACKAGES = setOf(
            "com.android.systemui",
            "com.android.settings",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
            "com.touchtype.swiftkey",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller"
        )

        val DEFAULT_WORDS = setOf(
            "password", "secret", "idiot", "stupid", "hate", "ugly", "loser", "damn"
        )

        val PRESET_PACKS = listOf(
            BlacklistPresetPack(
                id = "kindness",
                title = "Kindness & Anti-Bullying",
                description = "Insults, harassment, and toxic phrases",
                words = setOf("idiot", "stupid", "loser", "ugly", "hate", "dumb", "trash", "pathetic", "freak")
            ),
            BlacklistPresetPack(
                id = "profanity",
                title = "Profanity & Swearing",
                description = "Common spoken and written swear words",
                words = setOf("damn", "hell", "crap", "bullshit", "bastard", "bitch", "asshole", "shit", "fuck")
            ),
            BlacklistPresetPack(
                id = "privacy",
                title = "Privacy & Sensitive Info",
                description = "Mask passwords and confidential terms on screen",
                words = setOf("password", "secret", "passcode", "pin code", "recovery phrase")
            ),
            BlacklistPresetPack(
                id = "violence",
                title = "Violence & Harm Guard",
                description = "Disturbing violence and self-harm keywords",
                words = setOf("kill", "murder", "suicide", "gore", "bloodbath", "self harm")
            )
        )
    }

    init {
        if (!prefs.getBoolean(KEY_BAD_WORDS_SEEDED, false)) {
            prefs.edit()
                .putStringSet(KEY_BAD_WORDS, DEFAULT_WORDS)
                .putBoolean(KEY_BAD_WORDS_SEEDED, true)
                .apply()
        }
        ensureStatsDateCurrent()
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun getBadWords(): Set<String> {
        val raw = prefs.getStringSet(KEY_BAD_WORDS, null) ?: emptySet()
        return raw.toSortedSet()
    }

    fun addBadWord(word: String): Boolean {
        val cleaned = word.lowercase().trim()
        if (cleaned.isEmpty()) return false
        val current = getBadWords().toMutableSet()
        if (!current.add(cleaned)) return false
        prefs.edit().putStringSet(KEY_BAD_WORDS, current).apply()
        return true
    }

    fun addPresetPack(pack: BlacklistPresetPack): Int {
        val current = getBadWords().toMutableSet()
        val before = current.size
        current.addAll(pack.words.map { it.lowercase().trim() })
        prefs.edit().putStringSet(KEY_BAD_WORDS, current).apply()
        return current.size - before
    }

    fun removeBadWord(word: String) {
        val current = getBadWords().toMutableSet()
        current.remove(word)
        prefs.edit().putStringSet(KEY_BAD_WORDS, current).apply()
    }

    var hasCompletedOnboarding: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    var profileName: String
        get() = prefs.getString(KEY_PROFILE_NAME, "Alex") ?: "Alex"
        set(value) = prefs.edit().putString(KEY_PROFILE_NAME, value.trim().ifEmpty { "Alex" }).apply()

    var isShieldEnabled: Boolean
        get() = prefs.getBoolean(KEY_SHIELD_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_SHIELD_ENABLED, value).apply()

    var isVisualCensorOn: Boolean
        get() = prefs.getBoolean(KEY_VISUAL_CENSOR, true)
        set(value) = prefs.edit().putBoolean(KEY_VISUAL_CENSOR, value).apply()

    var isAudioBleeperOn: Boolean
        get() = prefs.getBoolean(KEY_AUDIO_BLEEPER, true)
        set(value) = prefs.edit().putBoolean(KEY_AUDIO_BLEEPER, value).apply()

    var isImageCensorOn: Boolean
        get() = prefs.getBoolean(KEY_IMAGE_CENSOR, true)
        set(value) = prefs.edit().putBoolean(KEY_IMAGE_CENSOR, value).apply()

    var isInterceptOn: Boolean
        get() = prefs.getBoolean(KEY_INTERCEPT_ON, true)
        set(value) = prefs.edit().putBoolean(KEY_INTERCEPT_ON, value).apply()

    var censorStyle: CensorStyle
        get() {
            val raw = prefs.getString(KEY_CENSOR_STYLE, CensorStyle.FROSTED.name)
            return runCatching { CensorStyle.valueOf(raw ?: CensorStyle.FROSTED.name) }
                .getOrDefault(CensorStyle.FROSTED)
        }
        set(value) = prefs.edit().putString(KEY_CENSOR_STYLE, value.name).apply()

    var pinCode: String?
        get() = prefs.getString(KEY_PIN_CODE, null)
        set(value) = prefs.edit().putString(KEY_PIN_CODE, value).apply()

    fun isPinConfigured(): Boolean = pinCode?.length == 4

    fun verifyPin(candidate: String): Boolean = !pinCode.isNullOrEmpty() && pinCode == candidate

    val wordsCensoredToday: Int
        get() {
            ensureStatsDateCurrent()
            return prefs.getInt(KEY_WORDS_TODAY, 0)
        }

    val audioBleepsToday: Int
        get() {
            ensureStatsDateCurrent()
            return prefs.getInt(KEY_BLEEPS_TODAY, 0)
        }

    val imagesBlockedToday: Int
        get() {
            ensureStatsDateCurrent()
            return prefs.getInt(KEY_IMAGES_TODAY, 0)
        }

    val interceptsToday: Int
        get() {
            ensureStatsDateCurrent()
            return prefs.getInt(KEY_INTERCEPTS_TODAY, 0)
        }

    @Synchronized
    fun incrementWordsCensored(delta: Int = 1) {
        if (delta <= 0) return
        ensureStatsDateCurrent()
        val updated = prefs.getInt(KEY_WORDS_TODAY, 0) + delta
        prefs.edit().putInt(KEY_WORDS_TODAY, updated).apply()
    }

    @Synchronized
    fun incrementAudioBleeps(delta: Int = 1) {
        if (delta <= 0) return
        ensureStatsDateCurrent()
        val updated = prefs.getInt(KEY_BLEEPS_TODAY, 0) + delta
        prefs.edit().putInt(KEY_BLEEPS_TODAY, updated).apply()
    }

    @Synchronized
    fun incrementImagesBlocked(delta: Int = 1) {
        if (delta <= 0) return
        ensureStatsDateCurrent()
        val updated = prefs.getInt(KEY_IMAGES_TODAY, 0) + delta
        prefs.edit().putInt(KEY_IMAGES_TODAY, updated).apply()
    }

    @Synchronized
    fun incrementIntercepts(delta: Int = 1) {
        if (delta <= 0) return
        ensureStatsDateCurrent()
        val updated = prefs.getInt(KEY_INTERCEPTS_TODAY, 0) + delta
        prefs.edit().putInt(KEY_INTERCEPTS_TODAY, updated).apply()
    }

    @Synchronized
    private fun ensureStatsDateCurrent() {
        val today = currentDayKey()
        val storedDay = prefs.getString(KEY_STATS_DATE, null)
        if (storedDay != today) {
            prefs.edit()
                .putString(KEY_STATS_DATE, today)
                .putInt(KEY_WORDS_TODAY, 0)
                .putInt(KEY_BLEEPS_TODAY, 0)
                .putInt(KEY_IMAGES_TODAY, 0)
                .putInt(KEY_INTERCEPTS_TODAY, 0)
                .apply()
        }
    }

    private fun currentDayKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(appContext)

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isExemptPackage(pkg: String?): Boolean {
        return pkg != null && (pkg == appContext.packageName || pkg in EXEMPT_SYSTEM_PACKAGES)
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(appContext.packageName)
    }

    fun isAccessibilityServiceEnabled(): Boolean {
        val expectedComponent = ComponentName(appContext, CensorAccessibilityService::class.java)
        val am = appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabledServices = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        if (enabledServices != null) {
            for (service in enabledServices) {
                val info = service.resolveInfo?.serviceInfo ?: continue
                if (info.packageName == expectedComponent.packageName &&
                    info.name == expectedComponent.className
                ) {
                    return true
                }
            }
        }
        val flat = Settings.Secure.getString(
            appContext.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return flat.split(':').any {
            ComponentName.unflattenFromString(it) == expectedComponent
        }
    }
}
