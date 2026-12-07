package com.example.webrtc

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.example.core.model.VideoFilterMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.CapturerObserver
import org.webrtc.JavaI420Buffer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.VideoTrack
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.pow

/**
 * Lightweight, zero-overhead-when-natural real-time YUV I420 Video Processor.
 * Runs LUT-based Night Vision gamma boost, Warm Studio toning, and downsampled Privacy Blur
 * directly in camera capture thread at ~1-2ms/frame.
 */
class LanVideoProcessor(
    private val downstream: CapturerObserver
) : CapturerObserver {

    @Volatile
    var filterMode: VideoFilterMode = VideoFilterMode.NATURAL

    @Volatile
    var autoNightVision: Boolean = true

    private val _ambientLuminance = MutableStateFlow(128)
    val ambientLuminance: StateFlow<Int> = _ambientLuminance.asStateFlow()

    private val _effectiveNightBoost = MutableStateFlow(false)
    val effectiveNightBoost: StateFlow<Boolean> = _effectiveNightBoost.asStateFlow()

    // Precomputed 256-entry Gamma LUT (gamma = 0.56 with subtle black-floor lift)
    private val nightVisionYLut = ByteArray(256) { i ->
        val norm = i / 255.0
        val lifted = (norm.pow(0.54) * 242.0 + 10.0).toInt().coerceIn(0, 255)
        lifted.toByte()
    }

    // Warm Cinema subtle S-curve LUT on Y
    private val warmYLut = ByteArray(256) { i ->
        val norm = i / 255.0
        val curved = ((norm - 0.5) * 1.12 + 0.52).coerceIn(0.0, 1.0) * 255.0
        curved.toInt().toByte()
    }

    private var frameCounter = 0
    private var reusableSrcRow = ByteArray(0)
    private var reusableDstRow = ByteArray(0)

    private fun ensureRowCapacity(width: Int) {
        if (reusableSrcRow.size < width) {
            reusableSrcRow = ByteArray(width)
        }
        if (reusableDstRow.size < width) {
            reusableDstRow = ByteArray(width)
        }
    }

    override fun onCapturerStarted(success: Boolean) {
        downstream.onCapturerStarted(success)
    }

    override fun onCapturerStopped() {
        downstream.onCapturerStopped()
    }

    override fun onFrameCaptured(frame: VideoFrame?) {
        frame ?: return
        val mode = filterMode
        frameCounter++

        if (mode == VideoFilterMode.NATURAL && !autoNightVision) {
            downstream.onFrameCaptured(frame)
            return
        }

        // Fast-path: when autoNightVision is active and currently off, only sample luma every 30 frames
        // instead of converting every camera frame via toI420()
        if (mode == VideoFilterMode.NATURAL && autoNightVision && !_effectiveNightBoost.value && frameCounter % 30 != 0) {
            downstream.onFrameCaptured(frame)
            return
        }

        val i420 = runCatching { frame.buffer.toI420() }.getOrNull()
        if (i420 == null) {
            downstream.onFrameCaptured(frame)
            return
        }

        var useNightBoost = mode == VideoFilterMode.NIGHT_VISION
        if (mode == VideoFilterMode.NATURAL && autoNightVision) {
            if (frameCounter % 30 == 0) {
                val avgY = measureAverageLuma(i420.dataY, i420.strideY, i420.width, i420.height)
                _ambientLuminance.value = avgY
                val shouldBoost = if (_effectiveNightBoost.value) avgY < 78 else avgY < 60
                _effectiveNightBoost.value = shouldBoost
                useNightBoost = shouldBoost
            } else {
                useNightBoost = _effectiveNightBoost.value
            }
        } else if (mode != VideoFilterMode.NATURAL) {
            _effectiveNightBoost.value = useNightBoost
        }

        if (mode == VideoFilterMode.NATURAL && !useNightBoost) {
            i420.release()
            downstream.onFrameCaptured(frame)
            return
        }

        val processedBuffer = when {
            mode == VideoFilterMode.PRIVACY_BLUR -> applyFastPrivacyBlur(i420)
            useNightBoost -> applyNightVision(i420)
            mode == VideoFilterMode.WARM_STUDIO -> applyWarmStudio(i420)
            else -> null
        }

        i420.release()

        if (processedBuffer != null) {
            val outFrame = VideoFrame(processedBuffer, frame.rotation, frame.timestampNs)
            downstream.onFrameCaptured(outFrame)
            processedBuffer.release()
        } else {
            downstream.onFrameCaptured(frame)
        }
    }

    private fun measureAverageLuma(dataY: ByteBuffer, strideY: Int, width: Int, height: Int): Int {
        var sum = 0L
        var count = 0
        val step = 12
        val limit = dataY.limit()
        for (y in 0 until height step step) {
            val row = y * strideY
            for (x in 0 until width step step) {
                val idx = row + x
                if (idx < limit) {
                    sum += dataY.get(idx).toInt() and 0xFF
                    count++
                }
            }
        }
        return if (count > 0) (sum / count).toInt() else 128
    }

    private fun applyNightVision(src: VideoFrame.I420Buffer): JavaI420Buffer {
        val w = src.width
        val h = src.height
        val dst = JavaI420Buffer.allocate(w, h)
        applyLutToPlane(src.dataY, src.strideY, dst.dataY, dst.strideY, w, h, nightVisionYLut)
        copyChromaWithShift(src.dataU, src.strideU, dst.dataU, dst.strideU, (w + 1) / 2, (h + 1) / 2, 0)
        copyChromaWithShift(src.dataV, src.strideV, dst.dataV, dst.strideV, (w + 1) / 2, (h + 1) / 2, -6)
        return dst
    }

    private fun applyWarmStudio(src: VideoFrame.I420Buffer): JavaI420Buffer {
        val w = src.width
        val h = src.height
        val dst = JavaI420Buffer.allocate(w, h)
        applyLutToPlane(src.dataY, src.strideY, dst.dataY, dst.strideY, w, h, warmYLut)
        copyChromaWithShift(src.dataU, src.strideU, dst.dataU, dst.strideU, (w + 1) / 2, (h + 1) / 2, -7)
        copyChromaWithShift(src.dataV, src.strideV, dst.dataV, dst.strideV, (w + 1) / 2, (h + 1) / 2, 9)
        return dst
    }

    private fun applyFastPrivacyBlur(src: VideoFrame.I420Buffer): JavaI420Buffer {
        val w = src.width
        val h = src.height
        val dst = JavaI420Buffer.allocate(w, h)
        ensureRowCapacity(w)
        val block = 16
        val srcY = src.dataY
        val srcStrideY = src.strideY
        val dstY = dst.dataY.duplicate()
        val dstStrideY = dst.strideY
        val srcLimit = srcY.limit()

        for (by in 0 until h step block) {
            val maxY = (by + block).coerceAtMost(h)
            for (bx in 0 until w step block) {
                val maxX = (bx + block).coerceAtMost(w)
                var sum = 0
                var cnt = 0
                for (y in by until maxY step 4) {
                    val r = y * srcStrideY
                    for (x in bx until maxX step 4) {
                        val pos = r + x
                        if (pos < srcLimit) {
                            sum += srcY.get(pos).toInt() and 0xFF
                            cnt++
                        }
                    }
                }
                val avg = if (cnt > 0) (sum / cnt).toByte() else 128.toByte()
                val fillLen = maxX - bx
                reusableDstRow.fill(avg, 0, fillLen)
                for (y in by until maxY) {
                    dstY.position(y * dstStrideY + bx)
                    dstY.put(reusableDstRow, 0, fillLen)
                }
            }
        }

        val cw = (w + 1) / 2
        val ch = (h + 1) / 2
        copyChromaWithShift(src.dataU, src.strideU, dst.dataU, dst.strideU, cw, ch, 0)
        copyChromaWithShift(src.dataV, src.strideV, dst.dataV, dst.strideV, cw, ch, 0)
        return dst
    }

    private fun applyLutToPlane(
        src: ByteBuffer,
        srcStride: Int,
        dst: ByteBuffer,
        dstStride: Int,
        width: Int,
        height: Int,
        lut: ByteArray
    ) {
        ensureRowCapacity(width)
        val srcDup = src.duplicate()
        val dstDup = dst.duplicate()
        val limit = srcDup.limit()
        for (y in 0 until height) {
            val sRow = y * srcStride
            if (sRow >= limit) break
            val copyLen = minOf(width, limit - sRow)
            srcDup.position(sRow)
            srcDup.get(reusableSrcRow, 0, copyLen)
            for (x in 0 until copyLen) {
                reusableDstRow[x] = lut[reusableSrcRow[x].toInt() and 0xFF]
            }
            dstDup.position(y * dstStride)
            dstDup.put(reusableDstRow, 0, copyLen)
        }
    }

    private fun copyChromaWithShift(
        src: ByteBuffer,
        srcStride: Int,
        dst: ByteBuffer,
        dstStride: Int,
        width: Int,
        height: Int,
        shift: Int
    ) {
        ensureRowCapacity(width)
        val srcDup = src.duplicate()
        val dstDup = dst.duplicate()
        val limit = srcDup.limit()
        for (y in 0 until height) {
            val sRow = y * srcStride
            if (sRow >= limit) break
            val copyLen = minOf(width, limit - sRow)
            srcDup.position(sRow)
            srcDup.get(reusableSrcRow, 0, copyLen)
            if (shift == 0) {
                dstDup.position(y * dstStride)
                dstDup.put(reusableSrcRow, 0, copyLen)
            } else {
                for (x in 0 until copyLen) {
                    val v = ((reusableSrcRow[x].toInt() and 0xFF) + shift).coerceIn(16, 240)
                    reusableDstRow[x] = v.toByte()
                }
                dstDup.position(y * dstStride)
                dstDup.put(reusableDstRow, 0, copyLen)
            }
        }
    }
}

object VideoSnapshotHelper {
    private val mainHandler = Handler(Looper.getMainLooper())

    fun captureOneFrame(
        context: Context,
        track: VideoTrack?,
        onResult: (Boolean, String?) -> Unit
    ) {
        if (track == null) {
            mainHandler.post { onResult(false, null) }
            return
        }
        val captured = AtomicBoolean(false)
        lateinit var sink: VideoSink
        sink = VideoSink { frame ->
            if (!captured.compareAndSet(false, true)) return@VideoSink
            val retained = runCatching {
                frame.retain()
                true
            }.getOrDefault(false)
            mainHandler.post { runCatching { track.removeSink(sink) } }
            if (retained) {
                Thread({
                    val savedName = try {
                        saveFrameAsJpeg(context, frame)
                    } finally {
                        runCatching { frame.release() }
                    }
                    mainHandler.post { onResult(savedName != null, savedName) }
                }, "HearthSnapshotWorker").start()
            } else {
                val savedName = saveFrameAsJpeg(context, frame)
                mainHandler.post { onResult(savedName != null, savedName) }
            }
        }
        val attached = runCatching {
            track.addSink(sink)
            true
        }.getOrDefault(false)
        if (!attached) {
            mainHandler.post { onResult(false, null) }
        }
    }

    private fun saveFrameAsJpeg(context: Context, frame: VideoFrame): String? {
        val i420 = runCatching { frame.buffer.toI420() }.getOrNull() ?: return null
        return try {
            val w = i420.width
            val h = i420.height
            val cw = (w + 1) / 2
            val ch = (h + 1) / 2
            val nv21 = ByteArray(w * h + cw * ch * 2)
            i420ToNv21(i420, nv21)
            val yuvImage = YuvImage(nv21, ImageFormat.NV21, w, h, null)
            val jpegOut = ByteArrayOutputStream()
            yuvImage.compressToJpeg(Rect(0, 0, w, h), 92, jpegOut)
            var bytes = jpegOut.toByteArray()

            if (frame.rotation != 0) {
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp != null) {
                    val m = Matrix().apply { postRotate(frame.rotation.toFloat()) }
                    val rotated = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                    val rotOut = ByteArrayOutputStream()
                    rotated.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, rotOut)
                    bytes = rotOut.toByteArray()
                    bmp.recycle()
                    rotated.recycle()
                }
            }

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val filename = "HearthLink_$stamp.jpg"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/HearthLink")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                filename
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
                val outFile = File(dir, filename)
                FileOutputStream(outFile).use { it.write(bytes) }
                filename
            }
        } catch (_: Exception) {
            null
        } finally {
            i420.release()
        }
    }

    private fun i420ToNv21(src: VideoFrame.I420Buffer, out: ByteArray) {
        val w = src.width
        val h = src.height
        val yBuf = src.dataY
        val uBuf = src.dataU
        val vBuf = src.dataV
        val yStride = src.strideY
        val uStride = src.strideU
        val vStride = src.strideV

        var pos = 0
        for (y in 0 until h) {
            val row = y * yStride
            for (x in 0 until w) {
                out[pos++] = yBuf.get(row + x)
            }
        }
        val ch = (h + 1) / 2
        val cw = (w + 1) / 2
        for (y in 0 until ch) {
            val uRow = y * uStride
            val vRow = y * vStride
            for (x in 0 until cw) {
                out[pos++] = vBuf.get(vRow + x)
                out[pos++] = uBuf.get(uRow + x)
            }
        }
    }
}
