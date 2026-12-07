package com.example.babymonitor

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * High-speed Computer Vision analyzer running on subsampled CameraX Y-plane luminance:
 * - Global illumination compensation (eliminates false alarms from light switches/flicker)
 * - 4x4 spatial motion heatmap radar
 * - Optional Crib-Center ROI weighting
 * - Ambient room luminance estimation for Auto Night Vision
 */
class MotionDetectorAnalyzer(
    private val onMotionDetected: (Float) -> Unit
) : ImageAnalysis.Analyzer {

    companion object {
        private const val MIN_ANALYSIS_INTERVAL_MS = 400L
    }

    @Volatile
    var sensitivity: Float = 0.55f // 0.1 (low) .. 1.0 (high)

    @Volatile
    var cooldownMs: Long = 15_000L

    @Volatile
    var roiFocusCenter: Boolean = false

    private var previousSample: IntArray? = null
    private var reusableCurrentSample: IntArray? = null
    private var previousMean: Int = 128
    private var lastTriggerAt: Long = 0L
    private var lastAnalyzedAt: Long = 0L

    // Reusable 16-cell spatial heatmap buffer
    private val cellChanged = IntArray(16)
    private val cellTotal = IntArray(16)
    private var smoothedHeatmap = FloatArray(16)

    private val _motionLevel = MutableStateFlow(0f)
    val motionLevel: StateFlow<Float> = _motionLevel.asStateFlow()

    private val _motionHeatmap = MutableStateFlow(List(16) { 0f })
    val motionHeatmap: StateFlow<List<Float>> = _motionHeatmap.asStateFlow()

    private val _ambientBrightness = MutableStateFlow(0.5f)
    val ambientBrightness: StateFlow<Float> = _ambientBrightness.asStateFlow()

    override fun analyze(image: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (now - lastAnalyzedAt < MIN_ANALYSIS_INTERVAL_MS) return
            lastAnalyzedAt = now

            val yPlane = image.planes.firstOrNull() ?: return
            val buffer = yPlane.buffer
            val rowStride = yPlane.rowStride
            val pixelStride = yPlane.pixelStride
            val width = image.width
            val height = image.height

            val step = 6 // ~106x80 subsample grid (< 0.8ms CPU per frame)
            val cols = (width + step - 1) / step
            val rows = (height + step - 1) / step
            val totalSamples = cols * rows
            if (totalSamples <= 0) return

            val current = reusableCurrentSample?.takeIf { it.size == totalSamples } ?: IntArray(totalSamples)
            var idx = 0
            var lumaSum = 0L
            val limit = buffer.limit()
            for (y in 0 until height step step) {
                val rowOffset = y * rowStride
                for (x in 0 until width step step) {
                    val pos = rowOffset + x * pixelStride
                    val px = if (pos < limit) buffer.get(pos).toInt() and 0xFF else 0
                    current[idx++] = px
                    lumaSum += px
                }
            }

            val meanCur = (lumaSum / idx.coerceAtLeast(1)).toInt()
            _ambientBrightness.value = (meanCur / 255f).coerceIn(0f, 1f)

            val prev = previousSample
            val meanPrev = previousMean
            // Ping-pong reuse between previousSample and reusableCurrentSample
            reusableCurrentSample = prev
            previousSample = current
            previousMean = meanCur
            if (prev == null || prev.size != current.size || cols < 4 || rows < 4) return

            // Higher sensitivity lowers the compensated delta threshold
            val pixelDeltaThreshold = (36 - (sensitivity * 21)).toInt().coerceIn(11, 38)
            cellChanged.fill(0)
            cellTotal.fill(0)

            var weightedChanged = 0f
            var weightedTotal = 0f

            for (r in 0 until rows) {
                val gridR = (r * 4 / rows).coerceIn(0, 3)
                for (c in 0 until cols) {
                    val i = r * cols + c
                    if (i >= idx) break
                    val gridC = (c * 4 / cols).coerceIn(0, 3)
                    val cellIdx = gridR * 4 + gridC

                    val isCenterCell = gridR in 1..2 && gridC in 1..2
                    val weight = if (roiFocusCenter) {
                        if (isCenterCell) 1.65f else 0.42f
                    } else {
                        1.0f
                    }

                    // Illumination-compensated difference removes whole-room lighting flicker
                    val curNorm = current[i] - meanCur
                    val prevNorm = prev[i] - meanPrev
                    val diff = abs(curNorm - prevNorm)

                    cellTotal[cellIdx]++
                    weightedTotal += weight
                    if (diff > pixelDeltaThreshold) {
                        cellChanged[cellIdx]++
                        weightedChanged += weight
                    }
                }
            }

            // Smooth 4x4 radar cells via EMA
            val nextHeatmap = List(16) { k ->
                val raw = if (cellTotal[k] > 0) (cellChanged[k].toFloat() / cellTotal[k]) * 4.5f else 0f
                val ema = smoothedHeatmap[k] * 0.55f + raw.coerceIn(0f, 1f) * 0.45f
                smoothedHeatmap[k] = ema
                ema
            }
            _motionHeatmap.value = nextHeatmap

            val changedRatio = weightedChanged / weightedTotal.coerceAtLeast(1f)
            val triggerRatio = (0.14f - (sensitivity * 0.105f)).coerceIn(0.02f, 0.16f)
            val normalizedScore = (changedRatio / triggerRatio).coerceIn(0f, 1.5f)
            _motionLevel.value = normalizedScore.coerceAtMost(1f)

            if (changedRatio >= triggerRatio && now - lastTriggerAt >= cooldownMs) {
                lastTriggerAt = now
                onMotionDetected(changedRatio.coerceIn(0f, 1f))
            }
        } finally {
            image.close()
        }
    }

    fun reset() {
        previousSample = null
        reusableCurrentSample = null
        lastAnalyzedAt = 0L
        smoothedHeatmap.fill(0f)
        _motionLevel.value = 0f
        _motionHeatmap.value = List(16) { 0f }
    }
}
