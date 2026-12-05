package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.model.KuroThemePreset

val LocalLowEndMode = staticCompositionLocalOf { false }
val LocalAudioEnergy = staticCompositionLocalOf { 0.25f }
val LocalAudioReactiveEnabled = staticCompositionLocalOf { true }

val KuroShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

fun colorSchemeForPreset(preset: KuroThemePreset): ColorScheme = when (preset) {
    KuroThemePreset.OBSIDIAN_VIOLET -> darkColorScheme(
        primary = VioletPrimary,
        onPrimary = VioletOnPrimary,
        primaryContainer = Color(0xFF281D45),
        onPrimaryContainer = Color(0xFFE9DDFF),
        secondary = VioletSecondary,
        onSecondary = Color(0xFF042622),
        secondaryContainer = Color(0xFF10302E),
        onSecondaryContainer = Color(0xFFB8F7EE),
        tertiary = VioletTertiary,
        onTertiary = Color(0xFF061E3A),
        tertiaryContainer = Color(0xFF142A48),
        onTertiaryContainer = Color(0xFFD6E9FF),
        background = ObsidianVoid,
        onBackground = ObsidianTextPrimary,
        surface = ObsidianSurface,
        onSurface = ObsidianTextPrimary,
        surfaceVariant = ObsidianSurfaceElevated,
        onSurfaceVariant = ObsidianTextSecondary,
        surfaceContainerLowest = ObsidianVoid,
        surfaceContainerLow = ObsidianSurface,
        surfaceContainer = ObsidianSurfaceElevated,
        surfaceContainerHigh = ObsidianSurfaceHigh,
        surfaceContainerHighest = Color(0xFF282F45),
        outline = ObsidianOutline,
        outlineVariant = ObsidianOutlineVariant,
        error = ObsidianError,
        onError = ObsidianOnError,
        errorContainer = ObsidianErrorContainer,
        onErrorContainer = ObsidianOnErrorContainer
    )
    KuroThemePreset.CYBER_CYAN -> darkColorScheme(
        primary = CyanPrimary,
        onPrimary = CyanOnPrimary,
        primaryContainer = Color(0xFF0E2A3F),
        onPrimaryContainer = Color(0xFFD6F1FF),
        secondary = CyanSecondary,
        onSecondary = Color(0xFF111433),
        secondaryContainer = Color(0xFF1F234A),
        onSecondaryContainer = Color(0xFFE0E4FF),
        tertiary = CyanTertiary,
        onTertiary = Color(0xFF04261B),
        tertiaryContainer = Color(0xFF0C3326),
        onTertiaryContainer = Color(0xFFC8FAE7),
        background = ObsidianVoid,
        onBackground = ObsidianTextPrimary,
        surface = ObsidianSurface,
        onSurface = ObsidianTextPrimary,
        surfaceVariant = ObsidianSurfaceElevated,
        onSurfaceVariant = ObsidianTextSecondary,
        surfaceContainerLowest = ObsidianVoid,
        surfaceContainerLow = ObsidianSurface,
        surfaceContainer = ObsidianSurfaceElevated,
        surfaceContainerHigh = ObsidianSurfaceHigh,
        surfaceContainerHighest = Color(0xFF282F45),
        outline = ObsidianOutline,
        outlineVariant = ObsidianOutlineVariant,
        error = ObsidianError,
        onError = ObsidianOnError,
        errorContainer = ObsidianErrorContainer,
        onErrorContainer = ObsidianOnErrorContainer
    )
    KuroThemePreset.SAKURA_ROSE -> darkColorScheme(
        primary = RosePrimary,
        onPrimary = RoseOnPrimary,
        primaryContainer = Color(0xFF3E1420),
        onPrimaryContainer = Color(0xFFFFD9DF),
        secondary = RoseSecondary,
        onSecondary = Color(0xFF240C3A),
        secondaryContainer = Color(0xFF2D1942),
        onSecondaryContainer = Color(0xFFF0D9FF),
        tertiary = RoseTertiary,
        onTertiary = Color(0xFF2B1B00),
        tertiaryContainer = Color(0xFF3D2A07),
        onTertiaryContainer = Color(0xFFFFEAB0),
        background = ObsidianVoid,
        onBackground = ObsidianTextPrimary,
        surface = ObsidianSurface,
        onSurface = ObsidianTextPrimary,
        surfaceVariant = ObsidianSurfaceElevated,
        onSurfaceVariant = ObsidianTextSecondary,
        surfaceContainerLowest = ObsidianVoid,
        surfaceContainerLow = ObsidianSurface,
        surfaceContainer = ObsidianSurfaceElevated,
        surfaceContainerHigh = ObsidianSurfaceHigh,
        surfaceContainerHighest = Color(0xFF282F45),
        outline = ObsidianOutline,
        outlineVariant = ObsidianOutlineVariant,
        error = ObsidianError,
        onError = ObsidianOnError,
        errorContainer = ObsidianErrorContainer,
        onErrorContainer = ObsidianOnErrorContainer
    )
    KuroThemePreset.EMERALD_PULSE -> darkColorScheme(
        primary = EmeraldPrimary,
        onPrimary = EmeraldOnPrimary,
        primaryContainer = Color(0xFF0C3226),
        onPrimaryContainer = Color(0xFFC8FAE7),
        secondary = EmeraldSecondary,
        onSecondary = Color(0xFF031F2E),
        secondaryContainer = Color(0xFF0E2A3C),
        onSecondaryContainer = Color(0xFFD3F0FF),
        tertiary = EmeraldTertiary,
        onTertiary = Color(0xFF170B33),
        tertiaryContainer = Color(0xFF281D45),
        onTertiaryContainer = Color(0xFFE9DDFF),
        background = ObsidianVoid,
        onBackground = ObsidianTextPrimary,
        surface = ObsidianSurface,
        onSurface = ObsidianTextPrimary,
        surfaceVariant = ObsidianSurfaceElevated,
        onSurfaceVariant = ObsidianTextSecondary,
        surfaceContainerLowest = ObsidianVoid,
        surfaceContainerLow = ObsidianSurface,
        surfaceContainer = ObsidianSurfaceElevated,
        surfaceContainerHigh = ObsidianSurfaceHigh,
        surfaceContainerHighest = Color(0xFF282F45),
        outline = ObsidianOutline,
        outlineVariant = ObsidianOutlineVariant,
        error = ObsidianError,
        onError = ObsidianOnError,
        errorContainer = ObsidianErrorContainer,
        onErrorContainer = ObsidianOnErrorContainer
    )
    KuroThemePreset.AMOLED_MONO -> darkColorScheme(
        primary = MonoPrimary,
        onPrimary = MonoOnPrimary,
        primaryContainer = Color(0xFF222630),
        onPrimaryContainer = Color(0xFFF8FAFC),
        secondary = MonoSecondary,
        onSecondary = Color(0xFF090A0F),
        secondaryContainer = Color(0xFF1B1E26),
        onSecondaryContainer = Color(0xFFE2E8F0),
        tertiary = MonoTertiary,
        onTertiary = Color(0xFF0F131A),
        tertiaryContainer = Color(0xFF252932),
        onTertiaryContainer = Color(0xFFF1F5F9),
        background = Color(0xFF000000),
        onBackground = Color(0xFFF8FAFC),
        surface = Color(0xFF0B0D12),
        onSurface = Color(0xFFF8FAFC),
        surfaceVariant = Color(0xFF151822),
        onSurfaceVariant = Color(0xFFB4C0D4),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF0B0D12),
        surfaceContainer = Color(0xFF151822),
        surfaceContainerHigh = Color(0xFF1D2230),
        surfaceContainerHighest = Color(0xFF272D3D),
        outline = Color(0xFF33394A),
        outlineVariant = Color(0xFF222633),
        error = ObsidianError,
        onError = ObsidianOnError,
        errorContainer = ObsidianErrorContainer,
        onErrorContainer = ObsidianOnErrorContainer
    )
}

@Composable
fun KuroTheme(
    preset: KuroThemePreset = KuroThemePreset.OBSIDIAN_VIOLET,
    lowEndMode: Boolean = false,
    audioReactiveEnabled: Boolean = true,
    audioEnergy: Float = 0.25f,
    content: @Composable () -> Unit
) {
    val scheme = colorSchemeForPreset(preset)
    CompositionLocalProvider(
        LocalLowEndMode provides lowEndMode,
        LocalAudioReactiveEnabled provides audioReactiveEnabled,
        LocalAudioEnergy provides audioEnergy
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = KuroTypography,
            shapes = KuroShapes
        ) {
            // Ensure default LocalContentColor is ALWAYS high-contrast light text on dark Obsidian surfaces
            CompositionLocalProvider(
                LocalContentColor provides scheme.onBackground,
                content = content
            )
        }
    }
}
