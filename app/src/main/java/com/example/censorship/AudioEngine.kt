package com.example.censorship

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.math.PI
import kotlin.math.sin

/**
 * Offline speech-to-text interceptor backed by Android's AudioPlaybackCapture and Vosk.
 * Downloads the small English Vosk model on first use, monitors device media playback in real time,
 * and ducks playback + emits a 1000 Hz TV-style censor tone when blacklisted words are detected.
 */
class AudioEngine(
    private val context: Context,
    private val mediaProjection: MediaProjection,
    private val settingsManager: SettingsManager
) {
    companion object {
        private const val TAG = "PebbleAudioEngine"
        private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
        private const val SAMPLE_RATE = 16_000
        private const val BLEEP_DURATION_MS = 650
        private const val BLEEP_COOLDOWN_MS = 1_200L
        private const val READY_MARKER = ".pebble_model_ready"

        /**
         * Builds a smooth fade-enveloped 1000 Hz sine wave PCM buffer for censorship bleeps.
         */
        fun buildSmoothSineWave(freqHz: Double = 1000.0, durationMs: Int = BLEEP_DURATION_MS): ShortArray {
            val sampleCount = (SAMPLE_RATE * durationMs) / 1000
            val fadeSamples = (SAMPLE_RATE * 20) / 1000
            val samples = ShortArray(sampleCount)
            val amplitude = Short.MAX_VALUE * 0.55

            for (i in 0 until sampleCount) {
                val angle = 2.0 * PI * i * freqHz / SAMPLE_RATE
                val envelope = when {
                    i < fadeSamples -> i.toDouble() / fadeSamples
                    i > sampleCount - fadeSamples -> (sampleCount - i).toDouble() / fadeSamples
                    else -> 1.0
                }.coerceIn(0.0, 1.0)
                samples[i] = (sin(angle) * amplitude * envelope).toInt().toShort()
            }
            return samples
        }

        /**
         * Creates a static [AudioTrack] ready to play [pcm], reusable by both AudioEngine and UI Test Sandbox.
         */
        fun createStaticBleepTrack(pcm: ShortArray = buildSmoothSineWave()): AudioTrack? {
            return runCatching {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()

                AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                    .apply { write(pcm, 0, pcm.size) }
            }.getOrNull()
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var compiledBlacklist: CompiledBlacklist = CensorMatcher.compileBlacklist(settingsManager.getBadWords())

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var voskModel: Model? = null

    @Volatile
    private var isRunning = false

    private var workerJob: Job? = null
    private var lastBleepTimeMs = 0L

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var bleepPcm: ShortArray = buildSmoothSineWave(freqHz = 1000.0, durationMs = BLEEP_DURATION_MS)
    private var activeBleepTrack: AudioTrack? = null

    @Suppress("DEPRECATION")
    private val legacyFocusListener = AudioManager.OnAudioFocusChangeListener { }

    fun updateBlacklist(rawWords: Collection<String>) {
        compiledBlacklist = CensorMatcher.compileBlacklist(rawWords)
    }

    fun start() {
        if (isRunning) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            ProtectionState.setAudioModelStatus(AudioModelStatus.Unsupported)
            return
        }

        isRunning = true
        workerJob = scope.launch {
            val modelPath = ensureModelAvailable()
            if (modelPath == null || !isRunning || !isActive) {
                isRunning = false
                return@launch
            }

            try {
                val model = Model(modelPath)
                voskModel = model
                ProtectionState.setAudioModelStatus(AudioModelStatus.Ready)
                runRecognitionLoop(model)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize Vosk model", e)
                ProtectionState.setAudioModelStatus(
                    AudioModelStatus.Error(e.message ?: "Voice AI failed to start")
                )
            } finally {
                stopAudioHardware()
                voskModel?.close()
                voskModel = null
                isRunning = false
            }
        }
    }

    fun stop() {
        isRunning = false
        workerJob?.cancel()
        stopAudioHardware()
        mainHandler.removeCallbacksAndMessages(null)
        abandonTransientDuckFocus()
        runCatching {
            activeBleepTrack?.stop()
            activeBleepTrack?.release()
        }
        activeBleepTrack = null
        scope.cancel()
    }

    private fun ensureModelAvailable(): String? {
        val modelRoot = File(context.filesDir, "vosk-model-en-us")
        val readyMarker = File(modelRoot, READY_MARKER)
        if (readyMarker.exists() && isValidVoskModelDir(modelRoot)) {
            ProtectionState.setAudioModelStatus(AudioModelStatus.Ready)
            return modelRoot.absolutePath
        }

        val tempZip = File(context.filesDir, "vosk-model.zip.part")
        val stagingDir = File(context.filesDir, "vosk-model-staging")
        tempZip.delete()
        stagingDir.deleteRecursively()
        modelRoot.deleteRecursively()

        ProtectionState.setAudioModelStatus(AudioModelStatus.Downloading(0))
        var connection: HttpURLConnection? = null

        return try {
            val url = URL(MODEL_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
            }
            connection.connect()
            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                throw IllegalStateException("Server returned HTTP $statusCode")
            }

            val totalBytes = connection.contentLengthLong.coerceAtLeast(1L)
            var downloadedBytes = 0L
            var lastReportedPct = -1

            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(tempZip).use { out ->
                    val buf = ByteArray(16_384)
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        if (!isRunning) return null
                        out.write(buf, 0, read)
                        downloadedBytes += read
                        val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 95)
                        if (pct != lastReportedPct) {
                            lastReportedPct = pct
                            ProtectionState.setAudioModelStatus(AudioModelStatus.Downloading(pct))
                        }
                    }
                }
            }

            unzipSafely(tempZip, stagingDir)
            ProtectionState.setAudioModelStatus(AudioModelStatus.Downloading(98))

            val extractedModelDir = locateModelRoot(stagingDir)
                ?: throw IllegalStateException("Downloaded archive missing Vosk model files")

            if (!extractedModelDir.renameTo(modelRoot)) {
                extractedModelDir.copyRecursively(modelRoot, overwrite = true)
            }
            File(modelRoot, READY_MARKER).writeText("ok")
            tempZip.delete()
            stagingDir.deleteRecursively()

            ProtectionState.setAudioModelStatus(AudioModelStatus.Ready)
            modelRoot.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "Failed downloading/unpacking Vosk model", e)
            tempZip.delete()
            stagingDir.deleteRecursively()
            ProtectionState.setAudioModelStatus(
                AudioModelStatus.Error("Audio AI download failed. Check internet connection.")
            )
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun unzipSafely(zipFile: File, destDir: File) {
        destDir.mkdirs()
        val canonicalDest = destDir.canonicalPath
        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zis ->
            val buffer = ByteArray(16_384)
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(destDir, entry.name)
                val canonicalOut = outFile.canonicalPath
                if (!canonicalOut.startsWith(canonicalDest + File.separator)) {
                    throw SecurityException("Blocked unsafe zip entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        var count: Int
                        while (zis.read(buffer).also { count = it } != -1) {
                            fos.write(buffer, 0, count)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun locateModelRoot(dir: File): File? {
        if (isValidVoskModelDir(dir)) return dir
        return dir.listFiles()?.firstNotNullOfOrNull { child ->
            if (child.isDirectory) locateModelRoot(child) else null
        }
    }

    private fun isValidVoskModelDir(dir: File): Boolean {
        return File(dir, "am/final.mdl").exists() || File(dir, "conf/model.conf").exists()
    }

    @SuppressLint("MissingPermission")
    private fun runRecognitionLoop(model: Model) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (!settingsManager.hasRecordAudioPermission()) {
            ProtectionState.setAudioModelStatus(AudioModelStatus.Error("Microphone permission required"))
            return
        }

        try {
            val captureConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .build()

            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()

            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val record = AudioRecord.Builder()
                .setAudioFormat(format)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .setBufferSizeInBytes(maxOf(minBuf * 2, 8192))
                .build()

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                ProtectionState.setAudioModelStatus(
                    AudioModelStatus.Error("Internal audio capture unavailable on this device")
                )
                return
            }

            audioRecord = record
            record.startRecording()

            val recognizer = Recognizer(model, SAMPLE_RATE.toFloat())
            val buffer = ShortArray(2048)

            try {
                while (isRunning) {
                    val read = record.read(buffer, 0, buffer.size)
                    if (read <= 0) continue

                    val isFinal = recognizer.acceptWaveForm(buffer, read)
                    val jsonString = if (isFinal) recognizer.result else recognizer.partialResult
                    val fieldKey = if (isFinal) "text" else "partial"
                    val transcript = extractJsonField(jsonString, fieldKey)

                    if (transcript.isNotBlank()) {
                        val matched = CensorMatcher.findSpokenMatch(transcript, compiledBlacklist)
                        if (matched != null) {
                            triggerCensorBleep()
                            recognizer.reset()
                        }
                    }
                }
            } finally {
                recognizer.close()
            }
        } catch (se: SecurityException) {
            Log.e(TAG, "Audio capture permission error", se)
            ProtectionState.setAudioModelStatus(AudioModelStatus.Error("Audio permission denied"))
        } catch (e: Exception) {
            Log.e(TAG, "Audio recognition loop failed", e)
            ProtectionState.setAudioModelStatus(AudioModelStatus.Error("Audio listener stopped"))
        }
    }

    private fun extractJsonField(rawJson: String?, field: String): String {
        if (rawJson.isNullOrBlank()) return ""
        return runCatching {
            JSONObject(rawJson).optString(field, "")
        }.getOrDefault("")
    }

    @Synchronized
    private fun triggerCensorBleep() {
        val now = System.currentTimeMillis()
        if (now - lastBleepTimeMs < BLEEP_COOLDOWN_MS) return
        lastBleepTimeMs = now

        settingsManager.incrementAudioBleeps(1)

        // Duck active media slightly so the censorship bleep stands out cleanly
        requestTransientDuckFocus()
        playSmoothBleepTone()

        mainHandler.postDelayed({ abandonTransientDuckFocus() }, BLEEP_DURATION_MS + 80L)
    }

    private fun playSmoothBleepTone() {
        runCatching {
            activeBleepTrack?.stop()
            activeBleepTrack?.release()

            val track = createStaticBleepTrack(bleepPcm) ?: return
            track.play()
            activeBleepTrack = track
        }
    }

    private var activeFocusRequest: AudioFocusRequest? = null

    private fun requestTransientDuckFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .build()
                activeFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    legacyFocusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        }
    }

    private fun abandonTransientDuckFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activeFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                activeFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(legacyFocusListener)
            }
        }
    }

    private fun stopAudioHardware() {
        runCatching {
            audioRecord?.stop()
        }
        runCatching {
            audioRecord?.release()
        }
        audioRecord = null
    }
}
