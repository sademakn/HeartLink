package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Lightweight, 60/120fps-friendly Apple Liquid Glass & Telegram 2026 motion system.
 * Uses translucent luminance layers, diagonal specular rim borders, and zero-jank spring physics
 * rather than heavy per-item RenderEffect blurs.
 */

@Composable
fun isDarkSurfaceTheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.4f

@Composable
fun LiquidAmbientBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = isDarkSurfaceTheme()
    val primaryGlow = colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.12f)
    val secondaryGlow = colorScheme.secondary.copy(alpha = if (isDark) 0.12f else 0.08f)
    val tertiaryGlow = colorScheme.tertiary.copy(alpha = if (isDark) 0.09f else 0.06f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryGlow, Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.08f),
                        radius = size.maxDimension * 0.55f
                    ),
                    radius = size.maxDimension * 0.55f,
                    center = Offset(size.width * 0.12f, size.height * 0.08f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(secondaryGlow, Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.42f),
                        radius = size.maxDimension * 0.50f
                    ),
                    radius = size.maxDimension * 0.50f,
                    center = Offset(size.width * 0.88f, size.height * 0.42f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(tertiaryGlow, Color.Transparent),
                        center = Offset(size.width * 0.30f, size.height * 0.90f),
                        radius = size.maxDimension * 0.48f
                    ),
                    radius = size.maxDimension * 0.48f,
                    center = Offset(size.width * 0.30f, size.height * 0.90f)
                )
            }
    ) {
        content()
    }
}

@Composable
fun liquidSpecularBorder(
    accentColor: Color? = null,
    isDarkGlass: Boolean = isDarkSurfaceTheme(),
    highlighted: Boolean = false
): BorderStroke {
    val topCatch = when {
        highlighted && accentColor != null -> accentColor.copy(alpha = if (isDarkGlass) 0.82f else 0.85f)
        isDarkGlass -> Color.White.copy(alpha = 0.34f)
        else -> Color.White.copy(alpha = 0.98f)
    }
    val midStop = accentColor?.copy(alpha = if (highlighted) 0.42f else 0.22f)
        ?: MaterialTheme.colorScheme.outline.copy(alpha = if (isDarkGlass) 0.65f else 0.62f)
    val bottomEdge = if (isDarkGlass) {
        Color.White.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    }
    return BorderStroke(
        width = if (highlighted) 1.5.dp else 1.1.dp,
        brush = Brush.linearGradient(listOf(topCatch, midStop, bottomEdge))
    )
}

@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    accentColor: Color? = null,
    highlighted: Boolean = false,
    darkOverlayMode: Boolean = false,
    elevation: Dp = 2.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val isDark = darkOverlayMode || isDarkSurfaceTheme()
    val colorScheme = MaterialTheme.colorScheme

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (onClick != null && isPressed) 0.968f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "liquid_press_scale"
    )

    val elevatedCardBase = if (darkOverlayMode) {
        Color(0xFF0E1525).copy(alpha = 0.90f)
    } else if (isDark) {
        colorScheme.surface.copy(alpha = 0.96f)
    } else {
        colorScheme.surface.copy(alpha = 0.98f)
    }

    val baseFill = if (highlighted && accentColor != null) {
        accentColor.copy(alpha = if (isDark) 0.24f else 0.13f).compositeOver(elevatedCardBase)
    } else {
        elevatedCardBase
    }

    val sheenBrush = remember(isDark, accentColor, highlighted, darkOverlayMode) {
        val topSheen = if (darkOverlayMode || isDark) {
            Color.White.copy(alpha = 0.09f)
        } else {
            Color.White.copy(alpha = 0.65f)
        }
        val midTint = if (highlighted && accentColor != null) {
            accentColor.copy(alpha = if (isDark) 0.07f else 0.04f)
        } else {
            Color.Transparent
        }
        Brush.verticalGradient(listOf(topSheen, midTint, Color.Transparent))
    }

    val interactiveMod = if (onClick != null) {
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick
            )
    } else {
        modifier
    }

    Surface(
        modifier = interactiveMod,
        shape = shape,
        color = baseFill,
        border = liquidSpecularBorder(
            accentColor = accentColor,
            isDarkGlass = isDark,
            highlighted = highlighted
        ),
        shadowElevation = elevation
    ) {
        Box(
            modifier = Modifier.background(sheenBrush)
        ) {
            content()
        }
    }
}

@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    accentColor: Color? = null,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    LiquidGlassSurface(
        modifier = modifier,
        shape = shape,
        accentColor = accentColor,
        highlighted = highlighted,
        elevation = if (highlighted) 4.dp else 1.5.dp,
        onClick = onClick
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun PulseStatusDot(
    isOnline: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 8.dp,
    animate: Boolean = false
) {
    if (!isOnline) {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(inactiveColor)
        )
        return
    }
    if (!animate) {
        Box(
            modifier = modifier.size(size * 1.75f),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(size * 1.65f)
                    .clip(CircleShape)
                    .background(activeColor.copy(alpha = 0.24f))
            )
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(activeColor)
            )
        }
        return
    }
    val transition = rememberInfiniteTransition(label = "live_dot_pulse")
    val haloScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "halo_scale"
    )
    val haloAlpha by transition.animateFloat(
        initialValue = 0.50f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "halo_alpha"
    )
    Box(
        modifier = modifier.size(size * 1.9f),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = haloScale
                    scaleY = haloScale
                    alpha = haloAlpha
                }
                .clip(CircleShape)
                .background(activeColor)
        )
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(activeColor)
        )
    }
}

@Composable
fun MonogramGlassAvatar(
    name: String,
    accentColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    shape: Shape = RoundedCornerShape(15.dp),
    iconContent: (@Composable () -> Unit)? = null
) {
    val initials = remember(name) {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
            parts.isNotEmpty() -> parts[0].take(2).uppercase()
            else -> "HL"
        }
    }
    Surface(
        shape = shape,
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.55f),
                    accentColor.copy(alpha = 0.35f)
                )
            )
        ),
        modifier = modifier.size(size)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(
                            accentColor.copy(alpha = 0.90f),
                            secondaryColor.copy(alpha = 0.85f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            if (iconContent != null) {
                iconContent()
            } else {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun LiquidSegmentedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    testTags: List<String> = emptyList(),
    modifier: Modifier = Modifier
) {
    if (tabs.isEmpty()) return
    val isDark = isDarkSurfaceTheme()
    val safeIndex = selectedIndex.coerceIn(0, tabs.lastIndex)

    LiquidGlassSurface(
        shape = CircleShape,
        elevation = 1.dp,
        modifier = modifier.height(48.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
        ) {
            val segmentWidth = maxWidth / tabs.size
            val indicatorOffset by animateDpAsState(
                targetValue = segmentWidth * safeIndex,
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "segment_thumb_offset"
            )

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(segmentWidth)
                    .fillMaxHeight()
            ) {
                Box(
                    modifier = Modifier.background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (isDark) 0.16f else 0.25f),
                                Color.Transparent
                            )
                        )
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { idx, label ->
                    val selected = idx == safeIndex
                    val textColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = tween(180),
                        label = "segment_text_color_$idx"
                    )
                    val tagMod = testTags.getOrNull(idx)?.let { Modifier.testTag(it) } ?: Modifier
                    Box(
                        modifier = tagMod
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab
                            ) { onSelect(idx) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = textColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
