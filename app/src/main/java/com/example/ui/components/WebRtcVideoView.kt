package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
    val context = LocalContext.current
    val renderer = remember(eglBase) {
        VideoTextureViewRenderer(context).apply {
            runCatching {
                init(
                    eglBase.eglBaseContext,
                    object : RendererCommon.RendererEvents {
                        override fun onFirstFrameRendered() {}
                        override fun onFrameResolutionChanged(videoWidth: Int, videoHeight: Int, rotation: Int) {}
                    }
                )
                setScalingType(
                    if (fitInside) RendererCommon.ScalingType.SCALE_ASPECT_FIT
                    else RendererCommon.ScalingType.SCALE_ASPECT_FILL
                )
            }
        }
    }

    DisposableEffect(renderer) {
        onDispose {
            runCatching { renderer.pauseVideo() }
        }
    }

    DisposableEffect(renderer, mirror, fitInside) {
        runCatching {
            renderer.setMirror(mirror)
            renderer.setScalingType(
                if (fitInside) RendererCommon.ScalingType.SCALE_ASPECT_FIT
                else RendererCommon.ScalingType.SCALE_ASPECT_FILL
            )
        }
        onDispose { }
    }

    DisposableEffect(videoTrack, renderer) {
        if (videoTrack != null) {
            runCatching {
                renderer.resumeVideo()
                videoTrack.addSink(renderer)
            }
        } else {
            runCatching { renderer.pauseVideo() }
        }
        onDispose {
            runCatching { videoTrack?.removeSink(renderer) }
            runCatching { renderer.pauseVideo() }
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
                factory = { renderer },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val pulseTransition = rememberInfiniteTransition(label = "video_wait_pulse")
            val pulseAlpha by pulseTransition.animateFloat(
                initialValue = 0.45f,
                targetValue = 0.9f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1200),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "video_wait_alpha"
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    modifier = Modifier
                        .size(44.dp)
                        .alpha(pulseAlpha)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Videocam,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.85f),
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
