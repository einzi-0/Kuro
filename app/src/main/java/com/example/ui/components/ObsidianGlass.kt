package com.example.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalAudioEnergy
import com.example.ui.theme.LocalAudioReactiveEnabled
import com.example.ui.theme.LocalLowEndMode
import com.example.ui.theme.ObsidianGlassBorder
import kotlin.math.abs
import kotlin.math.sin

/**
 * Dynamic Obsidian Glass ambient backdrop synced to real-time audio rhythm energy.
 * Automatically simplifies into a flat dark gradient when Low-End Device Optimization is active.
 */
@Composable
fun AudioReactiveBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val lowEnd = LocalLowEndMode.current
    val reactive = LocalAudioReactiveEnabled.current
    val rawEnergy = LocalAudioEnergy.current
    val smoothEnergy by animateFloatAsState(
        targetValue = if (reactive && !lowEnd) rawEnergy else 0.18f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow),
        label = "audio_glow_energy"
    )
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val bg = MaterialTheme.colorScheme.background

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Box(modifier = modifier.fillMaxSize().background(bg)) {
            if (!lowEnd) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius1 = size.minDimension * (0.68f + smoothEnergy * 0.34f)
                    val radius2 = size.minDimension * (0.52f + smoothEnergy * 0.28f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primary.copy(alpha = (0.14f + smoothEnergy * 0.18f).coerceAtMost(0.36f)),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.18f, size.height * 0.12f),
                            radius = radius1
                        ),
                        radius = radius1,
                        center = Offset(size.width * 0.18f, size.height * 0.12f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                secondary.copy(alpha = (0.10f + smoothEnergy * 0.15f).coerceAtMost(0.30f)),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.86f, size.height * 0.76f),
                            radius = radius2
                        ),
                        radius = radius2,
                        center = Offset(size.width * 0.86f, size.height * 0.76f)
                    )
                }
            }
            content()
        }
    }
}

/**
 * Rounded frosted Obsidian Glass container with luminous 1dp top-lit border
 * and guaranteed high-contrast `LocalContentColor`.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    containerColor: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
    borderColor: Color = ObsidianGlassBorder,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val lowEnd = LocalLowEndMode.current
    val resolvedFill = if (lowEnd) MaterialTheme.colorScheme.surface else containerColor
    val baseMod = modifier
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(
                    resolvedFill.copy(alpha = (resolvedFill.alpha + 0.08f).coerceAtMost(1f)),
                    resolvedFill
                )
            )
        )
        .border(BorderStroke(1.dp, borderColor), shape)
        .let { m -> if (onClick != null) m.clickable(onClick = onClick) else m }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(modifier = baseMod.padding(contentPadding), content = content)
    }
}

/**
 * Decorative frosted blur layer applied behind headers/banners on API 31+ when Low-End Mode is off.
 */
fun Modifier.obsidianBlur(radius: Dp = 18.dp, lowEndMode: Boolean): Modifier {
    return if (!lowEndMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.blur(radius)
    } else {
        this
    }
}

@Composable
fun GlassTagPill(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

data class NavTabItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

/**
 * Floating ultra-rounded Obsidian Glass bottom pill navigation bar.
 * Strictly respects WindowInsets.navigationBars so gesture pills never overlap icons.
 */
@Composable
fun KuroFloatingNavBar(
    tabs: List<NavTabItem>,
    selectedRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, ObsidianGlassBorder),
            tonalElevation = 8.dp,
            shadowElevation = 16.dp
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val isSelected = tab.route == selectedRoute
                    val pillColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "nav_pill_color"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        label = "nav_content_color"
                    )
                    val horizontalPad by animateDpAsState(
                        targetValue = if (isSelected) 16.dp else 12.dp,
                        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
                        label = "nav_pad"
                    )

                    Row(
                        modifier = Modifier
                            .testTag(tab.testTag)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(24.dp))
                            .background(pillColor)
                            .clickable { onSelect(tab.route) }
                            .padding(horizontal = horizontalPad, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            tint = contentColor,
                            modifier = Modifier.size(22.dp)
                        )
                        if (isSelected) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = contentColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AudioSpectrumBars(
    energy: Float,
    barCount: Int = 7,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary
) {
    Row(
        modifier = modifier.height(26.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until barCount) {
            val weight = abs(sin((i + 1) * 1.15f + energy * 5.2f)).coerceIn(0.2f, 1f)
            val targetH = (6f + 20f * energy * weight).dp
            val animH by animateDpAsState(
                targetValue = targetH,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
                label = "bar_$i"
            )
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(animH)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(color, MaterialTheme.colorScheme.secondary)
                        )
                    )
            )
        }
    }
}
