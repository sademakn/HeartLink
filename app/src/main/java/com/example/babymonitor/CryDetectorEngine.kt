package com.example.babymonitor

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.google.mediapipe.tasks.audio.audioclassifier.AudioClassifier
import com.google.mediapipe.tasks.audio.core.RunningMode
import com.google.mediapipe.tasks.components.containers.AudioData
import com.google.mediapipe.tasks.core.BaseOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.sqrt

data class AudioTelemetry(
    val decibelsDb: Float = -60f,
    val topLabel: String = "Quiet",
    val cryConfidence: Float = 0f,
    val isClassifierReady: Boolean = false
)

class CryDetectorEngine(
    private val context: Context
) {
    companion object {
        private const val TAG = "CryDetectorEngine"
        private const val SAMPLE_RATE = 16000
        private const val WINDOW_SAMPLES = 15600 // ~0.975s expected by YAMNet
        private val CRY_KEYWORDS = listOf("baby cry", "infant cry", "crying", "sobbing", "whimper", "screaming")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var captureJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var classifier: AudioClassifier? = null

    @Volatile
    var soundThresholdDb: Float = -26f

    @Volatile
    var cryDetectionEnabled: Boolean = true

    @Volatile
    var cooldownMs: Long = 15_000L

    private var lastSoundTriggerAt = 0L
    private var lastCryTriggerAt = 0L

    private val _telemetry = MutableStateFlow(AudioTelemetry())
    val telemetry: StateFlow<AudioTelemetry> = _telemetry.asStateFlow()

    @SuppressLint("MissingPermission")
    fun start(
        onCryDetected: (label: String, confidence: Float) -> Unit,
        onSoundPeakDetected: (db: Float) -> Unit
    ) {
        if (captureJob?.isActive == true) return
        initClassifierIfNeeded()

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(WINDOW_SAMPLES * 2)

        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        }.getOrNull()

        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord failed to initialize")
            return
        }

        audioRecord = record
        runCatching { record.startRecording() }.onFailure {
            Log.e(TAG, "AudioRecord startRecording failed: ${it.message}")
            return
        }

        val format = AudioData.AudioDataFormat.builder()
            .setNumOfChannels(1)
            .setSampleRate(SAMPLE_RATE.toFloat())
            .build()
        val audioData = AudioData.create(format, WINDOW_SAMPLES)
        val shortBuffer = ShortArray(WINDOW_SAMPLES)

        captureJob = scope.launch {
            while (isActive) {
                var offset = 0
                while (offset < WINDOW_SAMPLES && isActive) {
                    val read = record.read(shortBuffer, offset, WINDOW_SAMPLES - offset)
                    if (read > 0) {
                        offset += read
                    } else {
                        break
                    }
                }
                if (offset < WINDOW_SAMPLES || !isActive) continue

                val db = computeDbfs(shortBuffer, offset)
                var topLabel = if (db > soundThresholdDb) "Room Sound" else "Quiet"
                var cryConf = 0f

                val activeClassifier = classifier
                if (cryDetectionEnabled && activeClassifier != null && db > -48f) {
                    runCatching {
                        audioData.load(shortBuffer)
                        val result = activeClassifier.classify(audioData)
                        val categories = result.classificationResults()
                            .firstOrNull()
                            ?.classifications()
                            ?.firstOrNull()
                            ?.categories()
                            .orEmpty()

                        if (categories.isNotEmpty()) {
                            topLabel = categories.first().categoryName()
                        }
                        val cryCategory = categories.firstOrNull { cat ->
                            val name = cat.categoryName().lowercase()
                            CRY_KEYWORDS.any { kw -> name.contains(kw) }
                        }
                        if (cryCategory != null) {
                            cryConf = cryCategory.score()
                        }
                    }.onFailure {
                        Log.w(TAG, "YAMNet classify error: ${it.message}")
                    }
                }

                _telemetry.value = AudioTelemetry(
                    decibelsDb = db,
                    topLabel = topLabel,
                    cryConfidence = cryConf,
                    isClassifierReady = activeClassifier != null
                )

                val now = System.currentTimeMillis()
                if (cryDetectionEnabled && cryConf >= 0.28f && now - lastCryTriggerAt >= cooldownMs) {
                    lastCryTriggerAt = now
                    onCryDetected(topLabel, cryConf)
                } else if (db >= soundThresholdDb && now - lastSoundTriggerAt >= cooldownMs) {
                    lastSoundTriggerAt = now
                    onSoundPeakDetected(db)
                }
            }
        }
    }

    fun stop() {
        captureJob?.cancel()
        captureJob = null
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
    }

    fun release() {
        stop()
        runCatching { classifier?.close() }
        classifier = null
    }

    private fun initClassifierIfNeeded() {
        if (classifier != null) return
        runCatching {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath("yamnet.tflite")
                .build()
            val options = AudioClassifier.AudioClassifierOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.AUDIO_CLIPS)
                .setMaxResults(5)
                .setScoreThreshold(0.15f)
                .build()
            classifier = AudioClassifier.createFromOptions(context, options)
            _telemetry.value = _telemetry.value.copy(isClassifierReady = true)
            Log.i(TAG, "YAMNet AudioClassifier initialized offline")
        }.onFailure {
            Log.e(TAG, "Failed to load yamnet.tflite: ${it.message}")
            _telemetry.value = _telemetry.value.copy(isClassifierReady = false)
        }
    }

    private fun computeDbfs(samples: ShortArray, count: Int): Float {
        if (count <= 0) return -60f
        var sumSq = 0.0
        for (i in 0 until count) {
            val s = samples[i].toDouble()
            sumSq += s * s
        }
        val rms = sqrt(sumSq / count)
        if (rms <= 1.0) return -60f
        return (20.0 * log10(rms / 32768.0)).toFloat().coerceIn(-60f, 0f)
    }
}
