package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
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

fun colorSchemeForPreset(preset: KuroThemePreset) = when (preset) {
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
        background = ObsidianVoid,
        onBackground = ObsidianTextPrimary,
        surface = ObsidianSurface,
        onSurface = ObsidianTextPrimary,
        surfaceVariant = ObsidianSurfaceElevated,
        onSurfaceVariant = ObsidianTextSecondary,
        outline = ObsidianOutline,
        error = ObsidianError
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
        background = ObsidianVoid,
        onBackground = ObsidianTextPrimary,
        surface = ObsidianSurface,
        onSurface = ObsidianTextPrimary,
        surfaceVariant = ObsidianSurfaceElevated,
        onSurfaceVariant = ObsidianTextSecondary,
        outline = ObsidianOutline,
        error = ObsidianError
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
        background = ObsidianVoid,
        onBackground = ObsidianTextPrimary,
        surface = ObsidianSurface,
        onSurface = ObsidianTextPrimary,
        surfaceVariant = ObsidianSurfaceElevated,
        onSurfaceVariant = ObsidianTextSecondary,
        outline = ObsidianOutline,
        error = ObsidianError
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
        background = ObsidianVoid,
        onBackground = ObsidianTextPrimary,
        surface = ObsidianSurface,
        onSurface = ObsidianTextPrimary,
        surfaceVariant = ObsidianSurfaceElevated,
        onSurfaceVariant = ObsidianTextSecondary,
        outline = ObsidianOutline,
        error = ObsidianError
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
        background = Color(0xFF000000),
        onBackground = Color(0xFFF8FAFC),
        surface = Color(0xFF0A0B0F),
        onSurface = Color(0xFFF8FAFC),
        surfaceVariant = Color(0xFF14161D),
        onSurfaceVariant = Color(0xFF94A3B8),
        outline = Color(0xFF272B36),
        error = ObsidianError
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
    CompositionLocalProvider(
        LocalLowEndMode provides lowEndMode,
        LocalAudioReactiveEnabled provides audioReactiveEnabled,
        LocalAudioEnergy provides audioEnergy
    ) {
        MaterialTheme(
            colorScheme = colorSchemeForPreset(preset),
            typography = KuroTypography,
            shapes = KuroShapes,
            content = content
        )
    }
}
