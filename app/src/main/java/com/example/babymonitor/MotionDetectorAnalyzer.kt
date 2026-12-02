package com.example.babymonitor

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

class MotionDetectorAnalyzer(
    private val onMotionDetected: (Float) -> Unit
) : ImageAnalysis.Analyzer {

    @Volatile
    var sensitivity: Float = 0.55f // 0.1 (low) .. 1.0 (high)

    @Volatile
    var cooldownMs: Long = 15_000L

    private var previousSample: IntArray? = null
    private var lastTriggerAt: Long = 0L

    private val _motionLevel = MutableStateFlow(0f)
    val motionLevel: StateFlow<Float> = _motionLevel.asStateFlow()

    override fun analyze(image: ImageProxy) {
        try {
            val yPlane = image.planes.firstOrNull() ?: return
            val buffer = yPlane.buffer
            val rowStride = yPlane.rowStride
            val pixelStride = yPlane.pixelStride
            val width = image.width
            val height = image.height

            val step = 6 // subsample grid for low CPU & battery on old phones
            val cols = (width + step - 1) / step
            val rows = (height + step - 1) / step
            val totalSamples = cols * rows
            if (totalSamples <= 0) return

            val current = IntArray(totalSamples)
            var idx = 0
            for (y in 0 until height step step) {
                val rowOffset = y * rowStride
                for (x in 0 until width step step) {
                    val pos = rowOffset + x * pixelStride
                    if (pos < buffer.limit()) {
                        current[idx++] = buffer.get(pos).toInt() and 0xFF
                    }
                }
            }

            val prev = previousSample
            previousSample = current
            if (prev == null || prev.size != current.size) return

            // Higher sensitivity lowers the pixel delta & area threshold
            val pixelDeltaThreshold = (38 - (sensitivity * 22)).toInt().coerceIn(12, 40)
            var changedPixels = 0
            for (i in 0 until idx) {
                if (abs(current[i] - prev[i]) > pixelDeltaThreshold) {
                    changedPixels++
                }
            }

            val changedRatio = changedPixels.toFloat() / idx.coerceAtLeast(1)
            val triggerRatio = (0.14f - (sensitivity * 0.105f)).coerceIn(0.02f, 0.16f)
            val normalizedScore = (changedRatio / triggerRatio).coerceIn(0f, 1.5f)
            _motionLevel.value = normalizedScore.coerceAtMost(1f)

            val now = System.currentTimeMillis()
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
        _motionLevel.value = 0f
    }
}
