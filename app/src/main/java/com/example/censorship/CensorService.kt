package com.example.censorship

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * Foreground MediaProjection service powering:
 * 1) On-device ML Kit OCR word blurring inside videos, images, and non-accessibility views
 * 2) Targeted ML Kit Object Detection + Image Labeling pixelation for sensitive photos
 * 3) Internal audio profanity interception via [AudioEngine]
 */
class CensorService : Service() {

    companion object {
        const val ACTION_START = "com.example.censorship.ACTION_START"
        const val ACTION_STOP = "com.example.censorship.ACTION_STOP"
        private const val TAG = "PebbleCensorService"
        private const val CHANNEL_ID = "PEBBLE_SHIELD_CHANNEL"
        private const val NOTIFICATION_ID = 101
        private const val ANALYSIS_SCALE = 0.5f
        private const val MIN_FRAME_INTERVAL_MS = 220L
        private const val PERSISTENCE_MS = 1_000L
        private const val STAT_DEDUP_MS = 15_000L

        private val NSFW_LABELS = listOf(
            "weapon", "gun", "rifle", "knife", "blood", "violence",
            "underwear", "swimwear", "lingerie", "flesh", "bikini"
        )
    }

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: OverlayView
    private lateinit var settings: SettingsManager
    private var powerManager: PowerManager? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var callbackRegistered = false

    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val imageLabeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
    private val objectDetector = ObjectDetection.getClient(
        ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .enableMultipleObjects()
            .build()
    )

    @Volatile
    private var compiledBlacklist = CompiledBlacklist(emptySet(), emptyList(), emptySet())

    @Volatile
    private var visualCensorEnabled = true

    @Volatile
    private var imageCensorEnabled = true

    @Volatile
    private var audioBleeperEnabled = true

    @Volatile
    private var shieldEnabled = true

    @Volatile
    private var censorStyle = CensorStyle.FROSTED

    @Volatile
    private var isProcessing = false

    @Volatile
    private var lastFrameProcessedMs = 0L

    private val aiThread = HandlerThread("PebbleAIEngine").apply { start() }
    private val aiHandler = Handler(aiThread.looper)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var audioEngine: AudioEngine? = null
    private val activeCensors = mutableListOf<OverlayView.CensorData>()

    private val recentlyCountedItems = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 100
    }

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post {
                stopAllEnginesAndSelf()
            }
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "WORDS_TODAY" || key == "BLEEPS_TODAY" || key == "IMAGES_TODAY" ||
            key == "INTERCEPTS_TODAY" || key == "STATS_DATE"
        ) {
            return@OnSharedPreferenceChangeListener
        }
        reloadSettings()
    }

    override fun onCreate() {
        super.onCreate()
        settings = SettingsManager(this)
        powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        reloadSettings()
        settings.registerListener(prefListener)
        createNotificationChannel()
        setupOverlayWindow()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAllEnginesAndSelf()
            return START_NOT_STICKY
        }

        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val resultCode = intent?.getIntExtra("RESULT_CODE", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val resultData: Intent? = intent?.let { extractResultDataIntent(it) }

        if (resultCode == Activity.RESULT_OK && resultData != null) {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mpm.getMediaProjection(resultCode, resultData)
            if (projection != null) {
                releaseCaptureResources()
                mediaProjection = projection
                projection.registerCallback(projectionCallback, mainHandler)
                callbackRegistered = true
                ProtectionState.setScreenCaptureRunning(true)

                if (settings.isVisualCensorOn || settings.isImageCensorOn) {
                    setupVirtualDisplay()
                }
                syncAudioEngineState()
            }
        } else if (mediaProjection == null) {
            stopAllEnginesAndSelf()
        }

        return START_NOT_STICKY
    }

    private fun extractResultDataIntent(intent: Intent): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra("RESULT_DATA", Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra("RESULT_DATA")
        }
    }

    private fun reloadSettings() {
        val words = settings.getBadWords()
        compiledBlacklist = CensorMatcher.compileBlacklist(words)
        visualCensorEnabled = settings.isVisualCensorOn
        imageCensorEnabled = settings.isImageCensorOn
        audioBleeperEnabled = settings.isAudioBleeperOn
        shieldEnabled = settings.isShieldEnabled
        censorStyle = settings.censorStyle

        audioEngine?.updateBlacklist(words)

        if (!shieldEnabled) {
            stopAllEnginesAndSelf()
            return
        }

        if (!visualCensorEnabled && !imageCensorEnabled) {
            clearOverlayBoxesSafely()
        } else if (mediaProjection != null && virtualDisplay == null) {
            mainHandler.post {
                if (mediaProjection != null && virtualDisplay == null) {
                    setupVirtualDisplay()
                }
            }
        }
        syncAudioEngineState()
    }

    private fun syncAudioEngineState() {
        val projection = mediaProjection ?: return
        if (shieldEnabled && audioBleeperEnabled) {
            if (audioEngine == null) {
                audioEngine = AudioEngine(this, projection, settings).also { it.start() }
            }
        } else {
            audioEngine?.stop()
            audioEngine = null
            ProtectionState.setAudioModelStatus(AudioModelStatus.Idle)
        }
    }

    private fun setupOverlayWindow() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        overlayView = OverlayView(this)

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            legacyOverlayWindowType()
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        windowManager.addView(overlayView, params)
    }

    @Suppress("DEPRECATION")
    private fun legacyOverlayWindowType(): Int = WindowManager.LayoutParams.TYPE_PHONE

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (mediaProjection != null && (visualCensorEnabled || imageCensorEnabled)) {
            setupVirtualDisplay()
        }
    }

    private fun setupVirtualDisplay() {
        clearOverlayBoxesSafely()
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null

        val metrics = resources.displayMetrics
        val fullWidth = metrics.widthPixels.coerceAtLeast(360)
        val fullHeight = metrics.heightPixels.coerceAtLeast(640)
        val densityDpi = metrics.densityDpi

        val scaledWidth = (fullWidth * ANALYSIS_SCALE).toInt().coerceAtLeast(360)
        val scaledHeight = (fullHeight * ANALYSIS_SCALE).toInt().coerceAtLeast(640)
        val scaleX = fullWidth.toFloat() / scaledWidth.toFloat()
        val scaleY = fullHeight.toFloat() / scaledHeight.toFloat()

        val reader = ImageReader.newInstance(scaledWidth, scaledHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "PebbleScreenCapture",
            scaledWidth,
            scaledHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            null
        )

        reader.setOnImageAvailableListener({ imgReader ->
            val image = imgReader.acquireLatestImage() ?: return@setOnImageAvailableListener

            val now = System.currentTimeMillis()
            val screenInteractive = powerManager?.isInteractive != false
            val inExemptApp = settings.isExemptPackage(ProtectionState.activeForegroundPackage.value)

            if (isProcessing ||
                !shieldEnabled ||
                (!visualCensorEnabled && !imageCensorEnabled) ||
                !screenInteractive ||
                inExemptApp ||
                now - lastFrameProcessedMs < MIN_FRAME_INTERVAL_MS
            ) {
                image.close()
                if (inExemptApp || !shieldEnabled) {
                    clearOverlayBoxesSafely()
                }
                return@setOnImageAvailableListener
            }

            isProcessing = true
            lastFrameProcessedMs = now

            aiHandler.post {
                var rawBitmap: Bitmap? = null
                var frameBitmap: Bitmap? = null
                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * scaledWidth
                    val paddedWidth = scaledWidth + rowPadding / pixelStride

                    rawBitmap = Bitmap.createBitmap(paddedWidth, scaledHeight, Bitmap.Config.ARGB_8888)
                    rawBitmap.copyPixelsFromBuffer(buffer)

                    frameBitmap = if (paddedWidth != scaledWidth) {
                        Bitmap.createBitmap(rawBitmap, 0, 0, scaledWidth, scaledHeight).also {
                            rawBitmap.recycle()
                            rawBitmap = null
                        }
                    } else {
                        rawBitmap.also { rawBitmap = null }
                    }

                    val activeFrame = frameBitmap ?: return@post
                    val inputImage = InputImage.fromBitmap(activeFrame, 0)
                    val newBoxes = mutableListOf<OverlayView.CensorData>()

                    // 1. OCR Visual Word Engine (catches text rendered inside videos & images)
                    if (visualCensorEnabled) {
                        val textResult = Tasks.await(textRecognizer.process(inputImage))
                        for (block in textResult.textBlocks) {
                            for (line in block.lines) {
                                val lineText = line.text
                                val lineMatches = CensorMatcher.findVisualMatches(lineText, compiledBlacklist)
                                if (lineMatches.isEmpty()) continue

                                var matchedAnyElement = false
                                for (element in line.elements) {
                                    if (CensorMatcher.findVisualMatches(element.text, compiledBlacklist).isNotEmpty()) {
                                        element.boundingBox?.let { smallRect ->
                                            val screenRect = scaleToScreen(smallRect, scaleX, scaleY, fullWidth, fullHeight)
                                            newBoxes.add(
                                                OverlayView.CensorData(
                                                    rect = screenRect,
                                                    blurredBitmap = createPixelatedBlur(activeFrame, smallRect)
                                                )
                                            )
                                            recordStatDebounced("ocr|${element.text.lowercase()}", screenRect.top, isImage = false)
                                            matchedAnyElement = true
                                        }
                                    }
                                }

                                // Fallback for obfuscated words split across multiple OCR elements (e.g. "s e c r e t")
                                if (!matchedAnyElement) {
                                    line.boundingBox?.let { lineRect ->
                                        val screenRect = scaleToScreen(lineRect, scaleX, scaleY, fullWidth, fullHeight)
                                        newBoxes.add(
                                            OverlayView.CensorData(
                                                rect = screenRect,
                                                blurredBitmap = createPixelatedBlur(activeFrame, lineRect)
                                            )
                                        )
                                        recordStatDebounced("ocr|${lineMatches[0].matchedWord}", screenRect.top, isImage = false)
                                    }
                                }
                            }
                        }
                    }

                    // 2. Targeted Image Shield (NSFW/Violence pixelation on detected visual regions)
                    if (imageCensorEnabled) {
                        val objects = Tasks.await(objectDetector.process(inputImage))
                        for (obj in objects) {
                            val smallRect = obj.boundingBox
                            if (smallRect.width() > 36 && smallRect.height() > 36) {
                                val crop = createSafeCrop(activeFrame, smallRect) ?: continue
                                try {
                                    val labels = Tasks.await(imageLabeler.process(InputImage.fromBitmap(crop, 0)))
                                    val triggeredLabel = labels.firstOrNull { label ->
                                        label.confidence >= 0.65f &&
                                            NSFW_LABELS.any { bad -> label.text.lowercase().contains(bad) }
                                    }
                                    if (triggeredLabel != null) {
                                        val screenRect = scaleToScreen(smallRect, scaleX, scaleY, fullWidth, fullHeight)
                                        newBoxes.add(
                                            OverlayView.CensorData(
                                                rect = screenRect,
                                                blurredBitmap = createPixelatedBlurFromCrop(crop)
                                            )
                                        )
                                        recordStatDebounced("img|${triggeredLabel.text.lowercase()}", screenRect.top, isImage = true)
                                    }
                                } finally {
                                    crop.recycle()
                                }
                            }
                        }
                    }

                    // 3. Anti-Blink Persistence Cache
                    val currentTime = System.currentTimeMillis()
                    activeCensors.removeAll { currentTime - it.lastSeenTime > PERSISTENCE_MS }

                    for (newBox in newBoxes) {
                        val existing = activeCensors.find { Rect.intersects(it.rect, newBox.rect) }
                        if (existing != null) {
                            existing.rect = newBox.rect
                            existing.blurredBitmap = newBox.blurredBitmap
                            existing.lastSeenTime = currentTime
                        } else {
                            newBox.lastSeenTime = currentTime
                            activeCensors.add(newBox)
                        }
                    }

                    val snapshot = activeCensors.toList()
                    val style = censorStyle
                    mainHandler.post {
                        if (::overlayView.isInitialized) {
                            overlayView.updateBoxes(snapshot, style)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error analyzing captured frame", e)
                } finally {
                    rawBitmap?.recycle()
                    frameBitmap?.recycle()
                    image.close()
                    isProcessing = false
                }
            }
        }, aiHandler)
    }

    private fun scaleToScreen(
        smallRect: Rect,
        scaleX: Float,
        scaleY: Float,
        maxWidth: Int,
        maxHeight: Int
    ): Rect {
        return Rect(
            (smallRect.left * scaleX).toInt().coerceIn(0, maxWidth),
            (smallRect.top * scaleY).toInt().coerceIn(0, maxHeight),
            (smallRect.right * scaleX).toInt().coerceIn(0, maxWidth),
            (smallRect.bottom * scaleY).toInt().coerceIn(0, maxHeight)
        )
    }

    private fun createSafeCrop(source: Bitmap, rect: Rect): Bitmap? {
        return try {
            val left = rect.left.coerceAtLeast(0)
            val top = rect.top.coerceAtLeast(0)
            val right = rect.right.coerceAtMost(source.width)
            val bottom = rect.bottom.coerceAtMost(source.height)
            if (right > left && bottom > top) {
                Bitmap.createBitmap(source, left, top, right - left, bottom - top)
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun createPixelatedBlur(source: Bitmap, rect: Rect): Bitmap? {
        val crop = createSafeCrop(source, rect) ?: return null
        return try {
            createPixelatedBlurFromCrop(crop)
        } finally {
            crop.recycle()
        }
    }

    private fun createPixelatedBlurFromCrop(crop: Bitmap): Bitmap? {
        return try {
            val tinyW = (crop.width / 12).coerceAtLeast(2)
            val tinyH = (crop.height / 12).coerceAtLeast(2)
            val tiny = Bitmap.createScaledBitmap(crop, tinyW, tinyH, false)
            try {
                // Keep output bitmap modest in size; OverlayView stretches cleanly into target rect
                val outW = (crop.width / 2).coerceIn(24, 160)
                val outH = (crop.height / 2).coerceIn(24, 160)
                Bitmap.createScaledBitmap(tiny, outW, outH, false)
            } finally {
                tiny.recycle()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun recordStatDebounced(tag: String, topPx: Int, isImage: Boolean) {
        val key = "$tag|${topPx / 120}"
        val now = System.currentTimeMillis()
        val last = recentlyCountedItems[key]
        if (last == null || now - last > STAT_DEDUP_MS) {
            recentlyCountedItems[key] = now
            if (isImage) {
                settings.incrementImagesBlocked(1)
            } else {
                settings.incrementWordsCensored(1)
            }
        }
    }

    private fun clearOverlayBoxesSafely() {
        aiHandler.post { activeCensors.clear() }
        mainHandler.post {
            if (::overlayView.isInitialized) {
                overlayView.updateBoxes(emptyList(), censorStyle)
            }
        }
    }

    private fun releaseCaptureResources() {
        audioEngine?.stop()
        audioEngine = null
        ProtectionState.setAudioModelStatus(AudioModelStatus.Idle)

        virtualDisplay?.release()
        virtualDisplay = null

        imageReader?.close()
        imageReader = null

        if (callbackRegistered) {
            runCatching { mediaProjection?.unregisterCallback(projectionCallback) }
            callbackRegistered = false
        }
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        ProtectionState.setScreenCaptureRunning(false)
    }

    private fun stopAllEnginesAndSelf() {
        clearOverlayBoxesSafely()
        releaseCaptureResources()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::settings.isInitialized) {
            settings.unregisterListener(prefListener)
        }
        releaseCaptureResources()
        aiThread.quitSafely()
        mainHandler.removeCallbacksAndMessages(null)
        if (::windowManager.isInitialized && ::overlayView.isInitialized) {
            runCatching { windowManager.removeView(overlayView) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Pebble Live Shield",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun buildForegroundNotification(): android.app.Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, CensorService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Pebble Shield Active")
            .setContentText("Monitoring screen & audio privately on-device")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_media_pause, "Pause", stopPending)
            .setOngoing(true)
            .build()
    }
}

/**
 * Click-through overlay drawn by [CensorService] supporting rounded Frosted Pixelation
 * and Solid Blackout censor styles with 1-second anti-blink persistence.
 */
class OverlayView(context: Context) : View(context) {
    data class CensorData(
        var rect: Rect,
        var blurredBitmap: Bitmap?,
        var lastSeenTime: Long = 0L
    )

    private val density = resources.displayMetrics.density
    private val cornerRadius = 12f * density
    private val clipPath = Path()
    private val tempRectF = RectF()

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frostedVeilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(65, 230, 245, 240)
        style = Paint.Style.FILL
    }
    private val frostedBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(180, 167, 211, 197)
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val blackoutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(19, 46, 39)
        style = Paint.Style.FILL
    }

    private var boxesToDraw = emptyList<CensorData>()
    private var style = CensorStyle.FROSTED
    private val refreshHandler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (boxesToDraw.isNotEmpty()) {
                invalidate()
            }
            refreshHandler.postDelayed(this, 120L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refreshHandler.post(refreshRunnable)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        refreshHandler.removeCallbacks(refreshRunnable)
    }

    fun updateBoxes(boxes: List<CensorData>, activeStyle: CensorStyle) {
        boxesToDraw = boxes
        style = activeStyle
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val currentTime = System.currentTimeMillis()

        for (box in boxesToDraw) {
            if (currentTime - box.lastSeenTime > 1_000L) continue

            tempRectF.set(box.rect)
            if (style == CensorStyle.BLACKOUT || box.blurredBitmap == null) {
                canvas.drawRoundRect(tempRectF, cornerRadius, cornerRadius, blackoutPaint)
                continue
            }

            val bmp = box.blurredBitmap ?: continue
            if (bmp.isRecycled) continue

            val saveCount = canvas.save()
            clipPath.reset()
            clipPath.addRoundRect(tempRectF, cornerRadius, cornerRadius, Path.Direction.CW)
            canvas.clipPath(clipPath)
            canvas.drawBitmap(bmp, null, tempRectF, bitmapPaint)
            canvas.drawRect(tempRectF, frostedVeilPaint)
            canvas.restoreToCount(saveCount)

            canvas.drawRoundRect(tempRectF, cornerRadius, cornerRadius, frostedBorderPaint)
        }
    }
}
