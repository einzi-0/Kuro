package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.LocalAudioEnergyFlow
import com.example.ui.theme.LocalAudioReactiveEnabled
import com.example.ui.theme.LocalLowEndMode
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
 * High-performance 120fps Glass Card:
 * Uses crisp solid/tonal surfaces + hairline mint/outline border with zero per-item RenderEffect blur
 * or per-frame gradient allocations, keeping LazyColumn scrolling locked at 120Hz.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.48f),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val clickableMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    Box(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .border(BorderStroke(1.dp, borderColor), shape)
            .then(clickableMod)
            .padding(contentPadding),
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
 * Slim, crisp floating Mint Obsidian / Mint Slate navigation dock (zero layout thrash at 120Hz).
 */
@Composable
fun FloatingGlassNavBar(
    items: List<FloatingNavItem>,
    selectedRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(scheme.surfaceContainerHigh.copy(alpha = 0.96f))
            .border(
                BorderStroke(1.dp, scheme.primary.copy(alpha = 0.22f)),
                RoundedCornerShape(28.dp)
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item ->
            val selected = item.route == selectedRoute
            val bgColor = if (selected) scheme.primary.copy(alpha = 0.16f) else Color.Transparent
            val tint = if (selected) scheme.primary else scheme.onSurfaceVariant

            Row(
                modifier = Modifier
                    .testTag(item.testTag)
                    .height(48.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(bgColor)
                    .clickable { onSelect(item.route) }
                    .padding(horizontal = if (selected) 14.dp else 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = tint,
                    modifier = Modifier.size(21.dp)
                )
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = tint,
                        maxLines = 1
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
