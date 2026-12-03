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
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

data class AudioTelemetry(
    val decibelsDb: Float = -60f,
    val topLabel: String = "Quiet",
    val cryConfidence: Float = 0f,
    val coughConfidence: Float = 0f,
    val babbleConfidence: Float = 0f,
    val spectrumBands: List<Float> = List(8) { 0.05f },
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
        private val COUGH_KEYWORDS = listOf("cough", "throat clearing", "sneeze")
        private val BABBLE_KEYWORDS = listOf("babbling", "child speech", "giggle", "laughter")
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
    private var lastCoughTriggerAt = 0L

    private val _telemetry = MutableStateFlow(AudioTelemetry())
    val telemetry: StateFlow<AudioTelemetry> = _telemetry.asStateFlow()

    @SuppressLint("MissingPermission")
    fun start(
        onCryDetected: (label: String, confidence: Float) -> Unit,
        onSoundPeakDetected: (db: Float) -> Unit,
        onCoughDetected: (label: String, confidence: Float) -> Unit = { _, _ -> }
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
                val spectrum = computeSubBandSpectrum(shortBuffer, offset)
                var topLabel = if (db > soundThresholdDb) "Room Sound" else "Quiet"
                var cryConf = 0f
                var coughConf = 0f
                var babbleConf = 0f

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
                        categories.forEach { cat ->
                            val name = cat.categoryName().lowercase()
                            val score = cat.score()
                            if (CRY_KEYWORDS.any { name.contains(it) }) {
                                cryConf = maxOf(cryConf, score)
                            }
                            if (COUGH_KEYWORDS.any { name.contains(it) }) {
                                coughConf = maxOf(coughConf, score)
                            }
                            if (BABBLE_KEYWORDS.any { name.contains(it) }) {
                                babbleConf = maxOf(babbleConf, score)
                            }
                        }
                    }.onFailure {
                        Log.w(TAG, "YAMNet classify error: ${it.message}")
                    }
                }

                _telemetry.value = AudioTelemetry(
                    decibelsDb = db,
                    topLabel = topLabel,
                    cryConfidence = cryConf,
                    coughConfidence = coughConf,
                    babbleConfidence = babbleConf,
                    spectrumBands = spectrum,
                    isClassifierReady = activeClassifier != null
                )

                val now = System.currentTimeMillis()
                if (cryDetectionEnabled && cryConf >= 0.28f && now - lastCryTriggerAt >= cooldownMs) {
                    lastCryTriggerAt = now
                    onCryDetected(topLabel, cryConf)
                } else if (cryDetectionEnabled && coughConf >= 0.28f && now - lastCoughTriggerAt >= cooldownMs) {
                    lastCoughTriggerAt = now
                    onCoughDetected(topLabel, coughConf)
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
                .setMaxResults(8)
                .setScoreThreshold(0.14f)
                .build()
            classifier = AudioClassifier.createFromOptions(context, options)
            _telemetry.value = _telemetry.value.copy(isClassifierReady = true)
            Log.i(TAG, "YAMNet AudioClassifier initialized offline")
        }.onFailure {
            Log.e(TAG, "Failed to load yamnet.tflite: ${it.message}")
            _telemetry.value = _telemetry.value.copy(isClassifierReady = false)
        }
    }

    /**
     * Sub-millisecond 8-band temporal/frequency-weighted energy meter for live hardware equalizer.
     */
    private fun computeSubBandSpectrum(samples: ShortArray, count: Int): List<Float> {
        val bands = 8
        val chunkSize = (count / bands).coerceAtLeast(1)
        return List(bands) { b ->
            val start = b * chunkSize
            val end = (start + chunkSize).coerceAtMost(count)
            var energy = 0.0
            var diffEnergy = 0.0
            var prev = samples[start].toDouble()
            for (i in start until end step 2) {
                val s = samples[i].toDouble()
                energy += abs(s)
                diffEnergy += abs(s - prev)
                prev = s
            }
            val n = ((end - start) / 2).coerceAtLeast(1)
            val highWeight = b / 7.0
            val mixed = ((energy / n) * (1.0 - 0.35 * highWeight) + (diffEnergy / n) * (0.35 + 0.45 * highWeight)) / 4200.0
            mixed.toFloat().coerceIn(0.06f, 1.0f)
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
