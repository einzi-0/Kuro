package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.KuroMotion
import com.example.ui.theme.LocalAudioEnergyFlow
import com.example.ui.theme.LocalAudioReactiveEnabled
import com.example.ui.theme.LocalLowEndMode
import com.example.ui.theme.kuroPressScale
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

/**
 * 120fps-optimized Obsidian backdrop:
 * - Mounted ONCE behind the root navigation shell (zero double overdraw during transitions).
 * - Caches radial gradient brushes in drawWithCache (zero per-frame allocations).
 * - Only reads live audioEnergy inside an isolated leaf Canvas draw phase.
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
    val energyState = energyFlow.collectAsStateWithLifecycle()

    Spacer(
        modifier = modifier.drawWithCache {
            val topCenter = Offset(size.width * 0.16f, size.height * 0.07f)
            val bottomCenter = Offset(size.width * 0.86f, size.height * 0.90f)
            val topRadius = size.maxDimension * 0.52f
            val bottomRadius = size.maxDimension * 0.42f
            val primaryBrush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.16f), Color.Transparent),
                center = topCenter,
                radius = topRadius
            )
            val secondaryBrush = Brush.radialGradient(
                colors = listOf(secondary.copy(alpha = 0.11f), Color.Transparent),
                center = bottomCenter,
                radius = bottomRadius
            )
            onDrawBehind {
                val energy = energyState.value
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
 * Zero-allocation tactile press-scale click helper using our custom [Modifier.Node] instead of
 * deprecated `Modifier.composed`.
 */
@Composable
fun Modifier.kuroBounceClick(
    enabled: Boolean = true,
    pressedScale: Float = 0.968f,
    onClick: () -> Unit
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return this
        .kuroPressScale(
            interactionSource = interactionSource,
            pressedScale = pressedScale,
            enabled = enabled
        )
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

/**
 * Editorial Tonal Cinema Card (backward-compatible signature with legacy GlassCard).
 * - Borderless by default (`borderColor = Color.Transparent`) to eliminate visual box clutter.
 * - Zero interaction/animation state allocated when `onClick == null`.
 * - Uses zero-allocation `Modifier.Node` [kuroPressScale] when clickable.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color = Color.Transparent,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderMod = if (borderColor.alpha > 0.001f) {
        Modifier.border(BorderStroke(0.75.dp, borderColor), shape)
    } else {
        Modifier
    }

    val interactiveMod = if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        Modifier
            .kuroPressScale(interactionSource = interactionSource, pressedScale = 0.978f)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick
            )
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .then(borderMod)
            .then(interactiveMod)
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        content = content
    )
}

/**
 * Clean borderless tonal tag pill (backward-compatible with GlassTagPill).
 */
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
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Immutable
data class FloatingNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

/**
 * 120Hz Fixed-Geometry Floating Navigation Dock:
 * - Equal-width slots prevent ANY horizontal icon wobble or sibling relayout jitter.
 * - Single draw-phase sliding tonal pill indicator glides via [Animatable] + `drawBehind`.
 * - Horizontal swipe across the dock glides smoothly to adjacent tabs with haptic feedback.
 */
@Composable
fun FloatingGlassNavBar(
    items: List<FloatingNavItem>,
    selectedRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val selectedIdx = items.indexOfFirst { it.route == selectedRoute }.coerceAtLeast(0)

    val indicatorPos = remember { Animatable(selectedIdx.toFloat()) }
    LaunchedEffect(selectedIdx) {
        indicatorPos.animateTo(
            targetValue = selectedIdx.toFloat(),
            animationSpec = KuroMotion.spatialSpring()
        )
    }

    val pillColor = scheme.primary.copy(alpha = 0.16f)

    Surface(
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(26.dp),
        color = scheme.surfaceContainerHigh.copy(alpha = 0.97f),
        shadowElevation = 10.dp,
        border = BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(items, selectedIdx) {
                    var dragAccum = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                        onDragEnd = {
                            if (dragAccum < -56f && selectedIdx < items.lastIndex) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(items[selectedIdx + 1].route)
                            } else if (dragAccum > 56f && selectedIdx > 0) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(items[selectedIdx - 1].route)
                            }
                        }
                    )
                }
                .padding(horizontal = 6.dp, vertical = 6.dp)
                .drawBehind {
                    val slotWidth = size.width / items.size
                    val insetX = 4.dp.toPx()
                    val left = indicatorPos.value * slotWidth + insetX
                    val width = (slotWidth - insetX * 2f).coerceAtLeast(0f)
                    drawRoundRect(
                        color = pillColor,
                        topLeft = Offset(left, 0f),
                        size = Size(width, size.height),
                        cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx())
                    )
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { idx, item ->
                val selected = idx == selectedIdx
                val tint by animateColorAsState(
                    targetValue = if (selected) scheme.primary else scheme.onSurfaceVariant,
                    animationSpec = KuroMotion.fastTween(),
                    label = "nav_tint_${item.route}"
                )
                val interactionSource = remember { MutableInteractionSource() }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .kuroPressScale(interactionSource = interactionSource, pressedScale = 0.93f)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            if (!selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onSelect(item.route)
                        }
                        .testTag(item.testTag),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = tint,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = tint,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Adaptive Left Navigation Rail for Medium & Expanded Android screens (tablets & foldables).
 */
@Composable
fun KuroNavigationRail(
    items: List<FloatingNavItem>,
    selectedRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val selectedIdx = items.indexOfFirst { it.route == selectedRoute }.coerceAtLeast(0)

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(84.dp)
            .background(scheme.surfaceContainerLow)
            .statusBarsPadding()
            .padding(vertical = 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "KURO",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        items.forEachIndexed { idx, item ->
            val selected = idx == selectedIdx
            val tint by animateColorAsState(
                targetValue = if (selected) scheme.primary else scheme.onSurfaceVariant,
                animationSpec = KuroMotion.fastTween(),
                label = "rail_tint_${item.route}"
            )
            val bg by animateColorAsState(
                targetValue = if (selected) scheme.primary.copy(alpha = 0.16f) else Color.Transparent,
                animationSpec = KuroMotion.fastTween(),
                label = "rail_bg_${item.route}"
            )
            val interactionSource = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(bg)
                    .kuroPressScale(interactionSource = interactionSource, pressedScale = 0.94f)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null
                    ) {
                        if (!selected) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onSelect(item.route)
                    }
                    .testTag(item.testTag),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(item.icon, contentDescription = item.label, tint = tint, modifier = Modifier.size(22.dp))
                Spacer(Modifier.height(3.dp))
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = tint,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * 120Hz Zero-Recomposition Gesture-Driven Mini-Player Pill:
 * - Single unified directional pointer recognizer locks cleanly to Horizontal (dismiss) or Vertical (expand/dismiss)
 *   after touch slop — zero competing pointerInput blocks and zero diagonal jitter.
 * - Reads `offsetX.value` and `offsetY.value` strictly inside `graphicsLayer` -> ZERO recompositions per drag pixel.
 * - Live draw-phase animated [AudioSpectrumBars] while playing.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DismissibleMiniPlayerPill(
    title: String,
    subtitle: String,
    isPlaying: Boolean,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onDismiss: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    val dismissThresholdPx = 250f

    Surface(
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .graphicsLayer {
                val dx = offsetX.value
                val dy = offsetY.value
                translationX = dx
                translationY = dy
                rotationZ = (dx / 1200f) * 3.5f
                alpha = (1f - (abs(dx) / (dismissThresholdPx * 1.55f))).coerceIn(0.18f, 1f)
            }
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop * 1.65f
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var lockedAxis = 0 // 0=undecided, 1=horizontal, 2=vertical
                    var totalX = 0f
                    var totalY = 0f
                    var didDrag = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        val delta = change.positionChange()
                        if (delta == Offset.Zero) continue

                        totalX += delta.x
                        totalY += delta.y

                        if (lockedAxis == 0) {
                            if (abs(totalX) > slop || abs(totalY) > slop) {
                                lockedAxis = if (abs(totalX) >= abs(totalY)) 1 else 2
                                didDrag = true
                            }
                        }

                        if (lockedAxis == 1) {
                            change.consume()
                            scope.launch { offsetX.snapTo(totalX) }
                        } else if (lockedAxis == 2) {
                            change.consume()
                            scope.launch { offsetY.snapTo(totalY.coerceIn(-110f, 120f)) }
                        }
                    }

                    if (didDrag) {
                        scope.launch {
                            when (lockedAxis) {
                                1 -> {
                                    if (abs(offsetX.value) > dismissThresholdPx) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val target = if (offsetX.value > 0f) 960f else -960f
                                        offsetX.animateTo(target, KuroMotion.exitTween())
                                        onDismiss()
                                        offsetX.snapTo(0f)
                                    } else {
                                        offsetX.animateTo(0f, KuroMotion.gentleSpring())
                                    }
                                }
                                2 -> {
                                    if (offsetY.value < -68f) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        offsetY.snapTo(0f)
                                        onExpand()
                                    } else if (offsetY.value > 92f) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        offsetY.snapTo(0f)
                                        onDismiss()
                                    } else {
                                        offsetY.animateTo(0f, KuroMotion.gentleSpring())
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onExpand,
                onLongClick = {
                    if (onLongClick != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    }
                }
            )
            .testTag("mini_player_pill"),
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        border = BorderStroke(0.5.dp, scheme.primary.copy(alpha = 0.22f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                AnimatedAudioSpectrumBars(
                    isPlaying = isPlaying,
                    barCount = 4
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { "Now Playing" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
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
                        tint = scheme.primary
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
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Live 120Hz draw-phase animated audio spectrum bars (auto-pauses when paused or Low-End Mode).
 */
@Composable
fun AnimatedAudioSpectrumBars(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = 4,
    maxHeight: Dp = 20.dp
) {
    val lowEnd = LocalLowEndMode.current
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    val phaseState = if (isPlaying && !lowEnd) {
        val transition = rememberInfiniteTransition(label = "spectrum_wave")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 6.2831855f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "spectrum_phase"
        )
    } else {
        null
    }

    Canvas(
        modifier = modifier
            .width((barCount * 7).dp)
            .height(maxHeight)
    ) {
        val barWidth = 3.2.dp.toPx()
        val gap = if (barCount > 1) {
            ((size.width - barWidth * barCount) / (barCount - 1)).coerceAtLeast(2f)
        } else 0f
        val minBarH = 4.dp.toPx()
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
        val phase = phaseState?.value ?: 0f
        val energy = if (isPlaying) 0.85f else 0.14f

        for (i in 0 until barCount) {
            val wave = if (isPlaying && !lowEnd) {
                abs(sin(phase + i * 1.15f))
            } else {
                0.25f + (i % 2) * 0.15f
            }
            val frac = (0.20f + wave * energy * 0.80f).coerceIn(0.18f, 1f)
            val barH = (minBarH + (size.height - minBarH) * frac).coerceAtMost(size.height)
            val x = i * (barWidth + gap)
            val y = (size.height - barH) / 2f
            drawRoundRect(
                color = if (i % 2 == 0) primary else secondary,
                topLeft = Offset(x, y),
                size = Size(barWidth, barH),
                cornerRadius = radius
            )
        }
    }
}

/**
 * Backward-compatible static energy spectrum bars.
 */
@Composable
fun AudioSpectrumBars(
    energy: Float,
    modifier: Modifier = Modifier,
    barCount: Int = 5,
    maxHeight: Dp = 20.dp
) {
    AnimatedAudioSpectrumBars(
        isPlaying = energy > 0.25f,
        modifier = modifier,
        barCount = barCount,
        maxHeight = maxHeight
    )
}

/**
 * Kept as no-op for backward compatibility — real-time blur inside scrolling containers
 * degrades 120Hz frame budgets on Android GPUs.
 */
fun Modifier.obsidianBlur(radius: Dp, enabled: Boolean): Modifier = this
