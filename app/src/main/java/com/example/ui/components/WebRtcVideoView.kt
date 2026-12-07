package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.getstream.webrtc.android.ui.VideoTextureViewRenderer
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.VideoTrack

@Composable
fun WebRtcVideoView(
    videoTrack: VideoTrack?,
    eglBase: EglBase,
    modifier: Modifier = Modifier,
    mirror: Boolean = false,
    fitInside: Boolean = false,
    placeholderText: String = "Waiting for video..."
) {
    // VideoTextureViewRenderer releases its underlying EglRenderer permanently inside
    // onDetachedFromWindow(). Never cache a renderer across detachments; let AndroidView's
    // factory/onRelease own a fresh instance for every window attachment.
    var activeRenderer by remember(eglBase) { mutableStateOf<VideoTextureViewRenderer?>(null) }
    var attachedTrack by remember(eglBase) { mutableStateOf<VideoTrack?>(null) }

    DisposableEffect(videoTrack, activeRenderer) {
        val track = videoTrack
        val renderer = activeRenderer
        if (track != null && renderer != null) {
            runCatching {
                renderer.setMirror(mirror)
                renderer.setScalingType(
                    if (fitInside) RendererCommon.ScalingType.SCALE_ASPECT_FIT
                    else RendererCommon.ScalingType.SCALE_ASPECT_FILL
                )
                renderer.resumeVideo()
                track.addSink(renderer)
                attachedTrack = track
            }
        }
        onDispose {
            if (renderer != null) {
                val prevTrack = attachedTrack
                attachedTrack = null
                runCatching { prevTrack?.removeSink(renderer) }
                runCatching { renderer.pauseVideo() }
            }
        }
    }

    Box(
        modifier = modifier.background(
            Brush.radialGradient(
                listOf(
                    Color(0xFF1A202C),
                    Color(0xFF0C0E14)
                )
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        if (videoTrack != null) {
            AndroidView(
                factory = { ctx ->
                    VideoTextureViewRenderer(ctx).apply {
                        runCatching {
                            init(
                                eglBase.eglBaseContext,
                                object : RendererCommon.RendererEvents {
                                    override fun onFirstFrameRendered() {}
                                    override fun onFrameResolutionChanged(
                                        videoWidth: Int,
                                        videoHeight: Int,
                                        rotation: Int
                                    ) {}
                                }
                            )
                            setMirror(mirror)
                            setScalingType(
                                if (fitInside) RendererCommon.ScalingType.SCALE_ASPECT_FIT
                                else RendererCommon.ScalingType.SCALE_ASPECT_FILL
                            )
                        }
                        activeRenderer = this
                    }
                },
                update = { view ->
                    if (activeRenderer !== view) {
                        activeRenderer = view
                    }
                    runCatching {
                        view.setMirror(mirror)
                        view.setScalingType(
                            if (fitInside) RendererCommon.ScalingType.SCALE_ASPECT_FIT
                            else RendererCommon.ScalingType.SCALE_ASPECT_FILL
                        )
                    }
                },
                onRelease = { view ->
                    val prevTrack = attachedTrack
                    attachedTrack = null
                    runCatching { prevTrack?.removeSink(view) }
                    runCatching { view.pauseVideo() }
                    if (activeRenderer === view) {
                        activeRenderer = null
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Videocam,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (placeholderText.isNotBlank()) {
                    Text(
                        text = placeholderText,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
