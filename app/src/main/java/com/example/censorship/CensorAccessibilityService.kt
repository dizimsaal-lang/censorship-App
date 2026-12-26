package com.example.censorship

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.util.DisplayMetrics
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Zero-lag Accessibility engine that detects blacklisted text across foreground apps,
 * draws Pebble Frosted/Blackout overlay capsules over matching word spans, tracks daily stats,
 * and triggers Pebble's Friendly Intercept screen on age-restricted or blocked browser domains.
 */
class CensorAccessibilityService : AccessibilityService() {

    companion object {
        const val EXTRA_OPEN_SCREEN = "OPEN_SCREEN"
        const val EXTRA_INTERCEPT_TARGET = "INTERCEPT_TARGET"
        private const val STAT_DEDUP_MS = 15_000L
        private const val INTERCEPT_COOLDOWN_MS = 4_000L

        private val BROWSER_PACKAGES = setOf(
            "com.android.chrome",
            "com.chrome.beta",
            "com.chrome.dev",
            "org.mozilla.firefox",
            "org.mozilla.focus",
            "com.sec.android.app.sbrowser",
            "com.microsoft.emmx",
            "com.opera.browser",
            "com.opera.mini.native",
            "com.brave.browser",
            "com.duckduckgo.mobile.android"
        )
    }

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: AccessibilityOverlayView
    private lateinit var settingsManager: SettingsManager

    @Volatile
    private var compiledBlacklist = CompiledBlacklist(emptySet(), emptyList(), emptySet())

    @Volatile
    private var visualCensorEnabled = true

    @Volatile
    private var shieldEnabled = true

    @Volatile
    private var interceptEnabled = true

    @Volatile
    private var censorStyle = CensorStyle.FROSTED

    private var lastPackageName: String? = null
    private var lastInterceptTimeMs = 0L
    private var screenWidthPx = 1080
    private var screenHeightPx = 2400
    private var density = 3f

    private val recentlyCountedWords = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 100
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "WORDS_TODAY" || key == "BLEEPS_TODAY" || key == "IMAGES_TODAY" ||
            key == "INTERCEPTS_TODAY" || key == "STATS_DATE"
        ) {
            return@OnSharedPreferenceChangeListener
        }
        reloadPreferences()
        if (!shieldEnabled || !visualCensorEnabled) {
            overlayView.updateBoxes(emptyList(), censorStyle)
        } else {
            scanActiveWindow()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        ProtectionState.setAccessibilityRunning(true)

        val metrics: DisplayMetrics = resources.displayMetrics
        screenWidthPx = metrics.widthPixels
        screenHeightPx = metrics.heightPixels
        density = metrics.density

        settingsManager = SettingsManager(this)
        reloadPreferences()
        settingsManager.registerListener(prefListener)
        setupOverlayWindow()
    }

    private fun reloadPreferences() {
        compiledBlacklist = CensorMatcher.compileBlacklist(settingsManager.getBadWords())
        visualCensorEnabled = settingsManager.isVisualCensorOn
        shieldEnabled = settingsManager.isShieldEnabled
        interceptEnabled = settingsManager.isInterceptOn
        censorStyle = settingsManager.censorStyle
    }

    private fun setupOverlayWindow() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        overlayView = AccessibilityOverlayView(this)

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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!::overlayView.isInitialized) return
        scanActiveWindow()
    }

    private fun scanActiveWindow() {
        val rootNode = rootInActiveWindow ?: return
        try {
            val activePkg = rootNode.packageName?.toString()
            ProtectionState.setActiveForegroundPackage(activePkg)

            // Never censor Pebble itself, system notification shade, settings, or keyboards
            if (settingsManager.isExemptPackage(activePkg) || !shieldEnabled) {
                lastPackageName = activePkg
                overlayView.updateBoxes(emptyList(), censorStyle)
                return
            }

            if (activePkg != lastPackageName) {
                lastPackageName = activePkg
                overlayView.updateBoxes(emptyList(), censorStyle)
            }

            val foundBoxes = mutableListOf<RectF>()
            val isBrowser = activePkg != null && activePkg in BROWSER_PACKAGES
            traverseAndCollect(rootNode, activePkg.orEmpty(), isBrowser, foundBoxes)

            if (visualCensorEnabled) {
                overlayView.updateBoxes(foundBoxes, censorStyle)
            } else {
                overlayView.updateBoxes(emptyList(), censorStyle)
            }
        } finally {
            safeRecycle(rootNode)
        }
    }

    private fun traverseAndCollect(
        node: AccessibilityNodeInfo,
        pkg: String,
        isBrowser: Boolean,
        outBoxes: MutableList<RectF>
    ) {
        if (!node.isVisibleToUser) return

        val nodeText = node.text?.toString()
        if (!nodeText.isNullOrBlank()) {
            // 1. Check Friendly Intercept trigger on browser omnibox / URL bars
            if (isBrowser && interceptEnabled && !ProtectionState.isInterceptBypassed()) {
                val viewId = node.viewIdResourceName?.lowercase().orEmpty()
                val looksLikeAddressBar = viewId.contains("url") ||
                    viewId.contains("omnibox") ||
                    viewId.contains("location") ||
                    viewId.contains("address")
                if (looksLikeAddressBar) {
                    val restrictedTarget = CensorMatcher.findRestrictedDomainMatch(nodeText, compiledBlacklist)
                    if (restrictedTarget != null) {
                        launchFriendlyIntercept(restrictedTarget)
                    }
                }
            }

            // 2. Collect visual censorship word spans
            if (visualCensorEnabled) {
                val matches = CensorMatcher.findVisualMatches(nodeText, compiledBlacklist)
                if (matches.isNotEmpty()) {
                    val bounds = Rect()
                    node.getBoundsInScreen(bounds)
                    if (!bounds.isEmpty &&
                        bounds.bottom > 0 &&
                        bounds.top < screenHeightPx &&
                        bounds.right > 0 &&
                        bounds.left < screenWidthPx
                    ) {
                        for (match in matches) {
                            val matchRects = computeWordRects(nodeText, bounds, match)
                            outBoxes.addAll(matchRects)
                            recordWordStatIfNew(pkg, match.matchedWord, bounds.top)
                        }
                    }
                }
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                traverseAndCollect(child, pkg, isBrowser, outBoxes)
            } finally {
                safeRecycle(child)
            }
        }
    }

    private data class LineSpan(val start: Int, val endExclusive: Int)

    /**
     * Estimates screen-space rectangles for [match] inside [nodeText], handling explicit line breaks
     * and wrapped multi-line paragraphs so the box tracks the word rather than the whole paragraph.
     */
    private fun computeWordRects(
        nodeText: String,
        nodeBounds: Rect,
        match: TextMatchSpan
    ): List<RectF> {
        val visualLines = buildVisualLines(nodeText, nodeBounds)
        if (visualLines.isEmpty()) return emptyList()

        val lineCount = visualLines.size
        val lineHeight = nodeBounds.height().toFloat() / lineCount
        val padH = 4f * density
        val padV = 2f * density
        val rects = mutableListOf<RectF>()

        for ((lineIdx, lineSpan) in visualLines.withIndex()) {
            val overlapStart = maxOf(match.startIndex, lineSpan.start)
            val overlapEnd = minOf(match.endIndex, lineSpan.endExclusive)
            if (overlapStart >= overlapEnd) continue

            val lineChars = (lineSpan.endExclusive - lineSpan.start).coerceAtLeast(1)
            val relStart = overlapStart - lineSpan.start
            val relEnd = overlapEnd - lineSpan.start

            val charWidth = (nodeBounds.width().toFloat() / lineChars)
                .coerceIn(4f * density, 16f * density)

            val rawLeft = nodeBounds.left + relStart * charWidth
            val rawRight = if (nodeBounds.width() < (lineChars * charWidth * 1.15f)) {
                nodeBounds.left + (relEnd.toFloat() / lineChars) * nodeBounds.width()
            } else {
                nodeBounds.left + relEnd * charWidth
            }

            val top = nodeBounds.top + lineIdx * lineHeight
            val bottom = top + lineHeight

            rects.add(
                RectF(
                    (rawLeft - padH).coerceAtLeast(0f),
                    (top - padV).coerceAtLeast(0f),
                    (maxOf(rawRight, rawLeft + 18f * density) + padH).coerceAtMost(screenWidthPx.toFloat()),
                    (bottom + padV).coerceAtMost(screenHeightPx.toFloat())
                )
            )
        }
        return rects
    }

    private fun buildVisualLines(text: String, bounds: Rect): List<LineSpan> {
        val approxLineHeight = (20f * density).coerceAtLeast(24f)
        val estimatedRowCapacity = (bounds.width() / (8f * density)).toInt().coerceIn(14, 72)
        val explicitHeightSuggestsSingleLine = bounds.height() <= approxLineHeight * 1.55f

        val lines = mutableListOf<LineSpan>()
        var cursor = 0
        val explicitLines = text.split('\n')

        for (rawLine in explicitLines) {
            val len = rawLine.length
            if (explicitHeightSuggestsSingleLine || len <= estimatedRowCapacity) {
                lines.add(LineSpan(cursor, cursor + len))
            } else {
                var offset = 0
                while (offset < len) {
                    val hardEnd = minOf(offset + estimatedRowCapacity, len)
                    var breakEnd = hardEnd
                    if (hardEnd < len) {
                        val lastSpace = rawLine.lastIndexOf(' ', hardEnd)
                        if (lastSpace > offset + (estimatedRowCapacity / 3)) {
                            breakEnd = lastSpace + 1
                        }
                    }
                    lines.add(LineSpan(cursor + offset, cursor + breakEnd))
                    offset = breakEnd
                }
            }
            cursor += len + 1
        }
        return lines
    }

    private fun recordWordStatIfNew(pkg: String, word: String, approxTop: Int) {
        val bucketY = approxTop / 120
        val key = "$pkg|$word|$bucketY"
        val now = System.currentTimeMillis()
        val lastSeen = recentlyCountedWords[key]
        if (lastSeen == null || now - lastSeen > STAT_DEDUP_MS) {
            recentlyCountedWords[key] = now
            settingsManager.incrementWordsCensored(1)
        }
    }

    private fun launchFriendlyIntercept(target: String) {
        val now = System.currentTimeMillis()
        if (now - lastInterceptTimeMs < INTERCEPT_COOLDOWN_MS) return
        lastInterceptTimeMs = now

        settingsManager.incrementIntercepts(1)
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_SCREEN, "INTERCEPT")
            putExtra(EXTRA_INTERCEPT_TARGET, target)
        }
        startActivity(intent)
    }

    @Suppress("DEPRECATION")
    private fun safeRecycle(node: AccessibilityNodeInfo?) {
        if (node != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { node.recycle() }
        }
    }

    override fun onInterrupt() {
        if (::overlayView.isInitialized) {
            overlayView.updateBoxes(emptyList(), censorStyle)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        ProtectionState.setAccessibilityRunning(false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        ProtectionState.setAccessibilityRunning(false)
        if (::settingsManager.isInitialized) {
            settingsManager.unregisterListener(prefListener)
        }
        if (::windowManager.isInitialized && ::overlayView.isInitialized) {
            runCatching { windowManager.removeView(overlayView) }
        }
    }
}

/**
 * Click-through full-screen overlay drawn by the Accessibility engine.
 * Renders soft Pebble Frosted Glass capsules or solid Blackout capsules depending on settings.
 */
class AccessibilityOverlayView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val cornerRadius = 10f * density

    private val frostedFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(244, 230, 245, 240) // #E6F5F0 Pebble Mint frosted glass veil
        style = Paint.Style.FILL
    }

    private val frostedBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(255, 167, 211, 197)
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }

    private val frostedDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 10, 108, 87)
        style = Paint.Style.FILL
    }

    private val blackoutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(19, 46, 39) // Deep Pebble Slate blackout
        style = Paint.Style.FILL
    }

    private var boxesToDraw = emptyList<RectF>()
    private var style = CensorStyle.FROSTED

    fun updateBoxes(boxes: List<RectF>, activeStyle: CensorStyle) {
        boxesToDraw = boxes.toList()
        style = activeStyle
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (box in boxesToDraw) {
            if (style == CensorStyle.BLACKOUT) {
                canvas.drawRoundRect(box, cornerRadius, cornerRadius, blackoutPaint)
            } else {
                canvas.drawRoundRect(box, cornerRadius, cornerRadius, frostedFillPaint)
                canvas.drawRoundRect(box, cornerRadius, cornerRadius, frostedBorderPaint)
                val centerY = box.centerY()
                if (box.width() > 30f * density) {
                    val step = 10f * density
                    var dotX = box.left + 12f * density
                    while (dotX < box.right - 10f * density) {
                        canvas.drawCircle(dotX, centerY, 2f * density, frostedDotPaint)
                        dotX += step
                    }
                }
            }
        }
    }
}
