package com.example.webrtc

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import org.webrtc.CapturerObserver
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoFrame
import org.webrtc.VideoSink

/**
 * Resilient MediaProjection screen capturer compatible with Android 7–16+ (API 24–36).
 * Handles Android 14+ single-app capture resizing, avoids WindowManager non-visual context crashes,
 * validates MediaProjection tokens cleanly, and falls back across VirtualDisplay flags/resolutions.
 */
class LanScreenCapturer(
    private val context: Context,
    private val permissionData: Intent,
    private val onStoppedBySystem: () -> Unit
) {
    companion object {
        private const val TAG = "LanScreenCapturer"

        fun computeSafeDimensions(context: Context, maxSide: Float = 960f): Pair<Int, Int> {
            val dm = context.resources.displayMetrics
            var rawW = dm.widthPixels.coerceAtLeast(320)
            var rawH = dm.heightPixels.coerceAtLeast(480)

            val displayMgr = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val defaultDisplay = displayMgr?.getDisplay(Display.DEFAULT_DISPLAY)
            if (defaultDisplay != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val wmMetrics = runCatching {
                        val windowCtx = context.createDisplayContext(defaultDisplay)
                        val wm = windowCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                        wm?.maximumWindowMetrics?.bounds
                    }.getOrNull()
                    if (wmMetrics != null && wmMetrics.width() >= 320 && wmMetrics.height() >= 320) {
                        rawW = wmMetrics.width()
                        rawH = wmMetrics.height()
                    }
                } else {
                    val metrics = DisplayMetrics()
                    @Suppress("DEPRECATION")
                    defaultDisplay.getRealMetrics(metrics)
                    if (metrics.widthPixels >= 320 && metrics.heightPixels >= 320) {
                        rawW = metrics.widthPixels
                        rawH = metrics.heightPixels
                    }
                }
            }
            return alignDimensions(rawW, rawH, maxSide)
        }

        internal fun alignDimensions(rawW: Int, rawH: Int, maxSide: Float = 960f): Pair<Int, Int> {
            val safeW = rawW.coerceAtLeast(320)
            val safeH = rawH.coerceAtLeast(320)
            val scale = minOf(1f, maxSide / maxOf(safeW, safeH).toFloat())
            val alignedW = (((safeW * scale).toInt() + 8) and 15.inv()).coerceAtLeast(320)
            val alignedH = (((safeH * scale).toInt() + 8) and 15.inv()).coerceAtLeast(320)
            return alignedW to alignedH
        }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var capturerObserver: CapturerObserver? = null
    private var captureSurface: Surface? = null
    private var projectionCallback: MediaProjection.Callback? = null

    @Volatile
    private var isStopped = false

    @Synchronized
    fun start(
        texHelper: SurfaceTextureHelper,
        observer: CapturerObserver,
        initialWidth: Int,
        initialHeight: Int
    ) {
        isStopped = false
        surfaceTextureHelper = texHelper
        capturerObserver = observer

        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            ?: throw IllegalStateException("MediaProjectionManager unavailable")

        val projection = mpm.getMediaProjection(Activity.RESULT_OK, permissionData)
            ?: throw IllegalStateException("MediaProjection token rejected or null")
        mediaProjection = projection

        val cb = object : MediaProjection.Callback() {
            override fun onStop() {
                if (!isStopped) {
                    isStopped = true
                    releaseResourcesOnHandler()
                    onStoppedBySystem()
                }
            }

            override fun onCapturedContentResize(width: Int, height: Int) {
                if (isStopped || width <= 0 || height <= 0) return
                val (alignedW, alignedH) = alignDimensions(width, height, maxSide = 960f)
                runCatching {
                    surfaceTextureHelper?.setTextureSize(alignedW, alignedH)
                    virtualDisplay?.resize(alignedW, alignedH, safeDensityDpi())
                }
            }
        }
        projectionCallback = cb
        projection.registerCallback(cb, texHelper.handler)

        val vd = createVirtualDisplayWithFallback(projection, texHelper, initialWidth, initialHeight)
        virtualDisplay = vd

        observer.onCapturerStarted(true)
        texHelper.startListening(VideoSink { frame: VideoFrame ->
            if (!isStopped) {
                runCatching { observer.onFrameCaptured(frame) }
            }
        })
    }

    private fun createVirtualDisplayWithFallback(
        projection: MediaProjection,
        texHelper: SurfaceTextureHelper,
        preferredW: Int,
        preferredH: Int
    ): VirtualDisplay {
        val dpi = safeDensityDpi()
        val sizeCandidates = buildList {
            add(preferredW to preferredH)
            val fallbackPortrait = preferredH >= preferredW
            if (fallbackPortrait) {
                add(544 to 960)
                add(368 to 640)
            } else {
                add(960 to 544)
                add(640 to 368)
            }
        }.distinct()

        val flagCandidates = listOf(
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR
        )

        var lastFailure: Throwable? = null
        for ((w, h) in sizeCandidates) {
            texHelper.setTextureSize(w, h)
            val surface = captureSurface ?: Surface(texHelper.surfaceTexture).also { captureSurface = it }
            for (flags in flagCandidates) {
                val created = runCatching {
                    projection.createVirtualDisplay(
                        "HearthLink_ScreenShare",
                        w,
                        h,
                        dpi,
                        flags,
                        surface,
                        null,
                        texHelper.handler
                    )
                }
                val vd = created.getOrNull()
                if (vd != null) {
                    return vd
                }
                lastFailure = created.exceptionOrNull()
                Log.w(TAG, "createVirtualDisplay(${w}x${h}, flags=$flags) failed: ${lastFailure?.message}")
            }
        }
        throw IllegalStateException("VirtualDisplay creation failed: ${lastFailure?.message}", lastFailure)
    }

    private fun safeDensityDpi(): Int {
        return context.resources.displayMetrics.densityDpi.coerceIn(160, 480)
    }

    @Synchronized
    fun stop() {
        if (isStopped && mediaProjection == null && virtualDisplay == null) return
        isStopped = true
        releaseResourcesOnHandler()
    }

    private fun releaseResourcesOnHandler() {
        val helper = surfaceTextureHelper
        val vd = virtualDisplay
        val proj = mediaProjection
        val cb = projectionCallback
        val obs = capturerObserver
        val surf = captureSurface

        virtualDisplay = null
        mediaProjection = null
        projectionCallback = null
        capturerObserver = null
        captureSurface = null

        val cleanup = Runnable {
            runCatching { helper?.stopListening() }
            runCatching { vd?.release() }
            runCatching { surf?.release() }
            runCatching {
                if (proj != null && cb != null) {
                    proj.unregisterCallback(cb)
                }
            }
            runCatching { proj?.stop() }
            runCatching { obs?.onCapturerStopped() }
        }

        if (helper != null && helper.handler.looper.thread.isAlive) {
            if (android.os.Looper.myLooper() == helper.handler.looper) {
                cleanup.run()
            } else {
                helper.handler.post(cleanup)
            }
        } else {
            cleanup.run()
        }
    }
}
