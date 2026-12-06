package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.LocalAudioEnergyFlow
import com.example.ui.theme.LocalAudioReactiveEnabled
import com.example.ui.theme.LocalLowEndMode
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

/**
 * 120fps-optimized Obsidian backdrop:
 * - Caches radial gradient brushes in drawWithCache (zero per-frame Brush allocations).
 * - Only reads live audioEnergy inside an isolated leaf Canvas draw phase so the rest of the
 *   navigation tree never recomposes on playback ticks.
 */
@Composable
fun AudioReactiveBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val lowEnd = LocalLowEndMode.current
    val reactive = LocalAudioReactiveEnabled.current
    val scheme = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background)
    ) {
        if (!lowEnd && reactive) {
            AudioGlowLayer(
                primary = scheme.primary,
                secondary = scheme.secondary,
                modifier = Modifier.fillMaxSize()
            )
        }
        content()
    }
}

@Composable
private fun AudioGlowLayer(
    primary: Color,
    secondary: Color,
    modifier: Modifier = Modifier
) {
    val energyFlow = LocalAudioEnergyFlow.current
    val energy by energyFlow.collectAsStateWithLifecycle()

    Spacer(
        modifier = modifier.drawWithCache {
            val topCenter = Offset(size.width * 0.16f, size.height * 0.08f)
            val bottomCenter = Offset(size.width * 0.86f, size.height * 0.88f)
            val topRadius = size.maxDimension * 0.56f
            val bottomRadius = size.maxDimension * 0.46f
            val primaryBrush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.20f), Color.Transparent),
                center = topCenter,
                radius = topRadius
            )
            val secondaryBrush = Brush.radialGradient(
                colors = listOf(secondary.copy(alpha = 0.14f), Color.Transparent),
                center = bottomCenter,
                radius = bottomRadius
            )
            onDrawBehind {
                val boost = (0.45f + energy * 0.55f).coerceIn(0.35f, 1f)
                drawCircle(
                    brush = primaryBrush,
                    radius = topRadius,
                    center = topCenter,
                    alpha = boost
                )
                drawCircle(
                    brush = secondaryBrush,
                    radius = bottomRadius,
                    center = bottomCenter,
                    alpha = boost * 0.85f
                )
            }
        }
    )
}

/**
 * Tactile 120Hz spring press scale modifier for interactive cards, posters, and pills.
 */
fun Modifier.kuroBounceClick(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "kuro_bounce_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

/**
 * High-performance 120fps Glass Card:
 * Uses a vertical [Column] scope so multiple child rows/sliders/texts stack cleanly with zero overlap,
 * paired with crisp tonal obsidian surfaces, subtle mint outline, and optional tactile spring click.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.48f),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.975f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "glass_card_scale"
    )
    val clickableMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = androidx.compose.material3.ripple(),
            onClick = onClick
        )
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(containerColor)
            .border(BorderStroke(1.dp, borderColor), shape)
            .then(clickableMod)
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        content = content
    )
}

@Composable
fun GlassTagPill(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.14f))
            .border(BorderStroke(1.dp, accent.copy(alpha = 0.32f)), CircleShape)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

data class FloatingNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

/**
 * Animated 120Hz Floating Mint Obsidian / Mint Slate Navigation Dock:
 * - Spring pill width & label reveal (`AnimatedVisibility` + `animateContentSize`)
 * - Smooth color transitions and icon spring scale pop
 * - Horizontal swipe right across the dock glides smoothly to adjacent tabs
 */
@Composable
fun FloatingGlassNavBar(
    items: List<FloatingNavItem>,
    selectedRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val selectedIdx = items.indexOfFirst { it.route == selectedRoute }.coerceAtLeast(0)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(scheme.surfaceContainerHigh.copy(alpha = 0.96f))
            .border(
                BorderStroke(1.dp, scheme.primary.copy(alpha = 0.24f)),
                RoundedCornerShape(28.dp)
            )
            .pointerInput(items, selectedIdx) {
                var dragAccum = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                    onDragEnd = {
                        if (dragAccum < -60f && selectedIdx < items.lastIndex) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(items[selectedIdx + 1].route)
                        } else if (dragAccum > 60f && selectedIdx > 0) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(items[selectedIdx - 1].route)
                        }
                    }
                )
            }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item ->
            val selected = item.route == selectedRoute
            val bgColor by animateColorAsState(
                targetValue = if (selected) scheme.primary.copy(alpha = 0.18f) else Color.Transparent,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "nav_bg_${item.route}"
            )
            val tint by animateColorAsState(
                targetValue = if (selected) scheme.primary else scheme.onSurfaceVariant,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "nav_tint_${item.route}"
            )
            val iconScale by animateFloatAsState(
                targetValue = if (selected) 1.1f else 0.96f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "nav_icon_scale_${item.route}"
            )

            Row(
                modifier = Modifier
                    .testTag(item.testTag)
                    .height(48.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(bgColor)
                    .clickable {
                        if (!selected) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onSelect(item.route)
                    }
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                    .padding(horizontal = if (selected) 14.dp else 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = tint,
                    modifier = Modifier
                        .size(21.dp)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                )
                AnimatedVisibility(
                    visible = selected,
                    enter = fadeIn(spring(stiffness = Spring.StiffnessMedium)) +
                        expandHorizontally(spring(stiffness = Spring.StiffnessMedium)),
                    exit = fadeOut(spring(stiffness = Spring.StiffnessHigh)) +
                        shrinkHorizontally(spring(stiffness = Spring.StiffnessMedium))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = tint,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Gesture-driven Mini-Player Pill:
 * - Swipe left or right to dismiss & close cleanly (with spring physics & haptic tick)
 * - Swipe up or tap to smoothly expand full-screen theater
 * - Explicit compact close (×) button for one-tap removal without gestures
 */
@Composable
fun DismissibleMiniPlayerPill(
    title: String,
    subtitle: String,
    isPlaying: Boolean,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    val dismissThresholdPx = 220f

    val alphaFactor = (1f - (abs(offsetX.value) / (dismissThresholdPx * 1.4f))).coerceIn(0.2f, 1f)

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .graphicsLayer {
                translationX = offsetX.value
                translationY = offsetY.value
                alpha = alphaFactor
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (abs(offsetX.value) > dismissThresholdPx) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val target = if (offsetX.value > 0f) 900f else -900f
                                offsetX.animateTo(target, spring(stiffness = Spring.StiffnessMedium))
                                onDismiss()
                                offsetX.snapTo(0f)
                            } else {
                                offsetX.animateTo(
                                    0f,
                                    spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    )
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { offsetX.animateTo(0f, spring()) }
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        scope.launch { offsetX.snapTo(offsetX.value + dragAmount) }
                    }
                )
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (offsetY.value < -65f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                offsetY.snapTo(0f)
                                onExpand()
                            } else if (offsetY.value > 90f) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                offsetY.snapTo(0f)
                                onDismiss()
                            } else {
                                offsetY.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { offsetY.animateTo(0f, spring()) }
                    },
                    onVerticalDrag = { _, dragAmount ->
                        scope.launch {
                            offsetY.snapTo((offsetY.value + dragAmount).coerceIn(-120f, 140f))
                        }
                    }
                )
            }
            .testTag("mini_player_pill"),
        shape = RoundedCornerShape(22.dp),
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
        contentPadding = PaddingValues(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        onClick = onExpand
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                AudioSpectrumBars(
                    energy = if (isPlaying) 0.72f else 0.14f,
                    barCount = 4
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { "Now Playing" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.testTag("mini_player_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("mini_player_dismiss_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss mini player",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Draw-phase-only 120fps audio spectrum bars (zero per-bar animateDpAsState relayouts).
 */
@Composable
fun AudioSpectrumBars(
    energy: Float,
    modifier: Modifier = Modifier,
    barCount: Int = 5,
    maxHeight: Dp = 20.dp
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    Canvas(
        modifier = modifier
            .width((barCount * 7).dp)
            .height(maxHeight)
    ) {
        val barWidth = 3.5.dp.toPx()
        val gap = if (barCount > 1) {
            ((size.width - barWidth * barCount) / (barCount - 1)).coerceAtLeast(2f)
        } else 0f
        val minBarH = 4.dp.toPx()
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)

        for (i in 0 until barCount) {
            val wave = abs(sin((energy * 6.28f) + i * 0.92f))
            val frac = (0.22f + wave * energy * 0.78f).coerceIn(0.18f, 1f)
            val barH = (minBarH + (size.height - minBarH) * frac).coerceAtMost(size.height)
            val x = i * (barWidth + gap)
            val y = (size.height - barH) / 2f
            val color = if (i % 2 == 0) primary else secondary
            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barWidth, barH),
                cornerRadius = radius
            )
        }
    }
}

/**
 * Kept as no-op for backward compatibility — heavy RenderEffect blur inside scrolling lists
 * caused frame drops on 120Hz displays and has been replaced with crisp tonal surfaces.
 */
fun Modifier.obsidianBlur(radius: Dp, enabled: Boolean): Modifier = this
