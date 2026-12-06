package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.example.data.model.KuroThemePreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

val LocalLowEndMode = staticCompositionLocalOf { false }
val LocalAudioReactiveEnabled = staticCompositionLocalOf { true }

/**
 * 120fps optimization: Audio energy is exposed as a StateFlow instead of a raw Float parameter
 * on KuroTheme so 180ms playback ticks never trigger root-level Compose tree recompositions.
 */
val LocalAudioEnergyFlow = staticCompositionLocalOf<StateFlow<Float>> { MutableStateFlow(0.2f) }

val KuroShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private fun contrastingInk(bg: Color): Color =
    if (bg.luminance() > 0.32f) Color(0xFF0A0E10) else Color(0xFFF6FAF8)

private fun buildTonalDarkScheme(
    primary: Color,
    secondary: Color,
    tertiary: Color,
    canvas: Color,
    surfaceStepTint: Color = Color.White
): ColorScheme {
    val surfaceLow = lerp(canvas, surfaceStepTint, 0.045f)
    val surfaceMid = lerp(canvas, surfaceStepTint, 0.085f)
    val surfaceHigh = lerp(canvas, surfaceStepTint, 0.135f)
    val surfaceHighest = lerp(canvas, surfaceStepTint, 0.19f)
    val primaryContainer = lerp(canvas, primary, 0.24f)
    val secondaryContainer = lerp(canvas, secondary, 0.22f)
    val tertiaryContainer = lerp(canvas, tertiary, 0.22f)
    val onText = lerp(Color(0xFFF4F8F7), primary, 0.06f)
    val onTextMuted = lerp(Color(0xFF9EB0AC), primary, 0.08f)
    return darkColorScheme(
        primary = primary,
        onPrimary = contrastingInk(primary),
        primaryContainer = primaryContainer,
        onPrimaryContainer = lerp(Color.White, primary, 0.35f),
        secondary = secondary,
        onSecondary = contrastingInk(secondary),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = lerp(Color.White, secondary, 0.35f),
        tertiary = tertiary,
        onTertiary = contrastingInk(tertiary),
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = lerp(Color.White, tertiary, 0.35f),
        background = canvas,
        onBackground = onText,
        surface = surfaceLow,
        onSurface = onText,
        surfaceVariant = surfaceMid,
        onSurfaceVariant = onTextMuted,
        surfaceContainerLowest = canvas,
        surfaceContainerLow = surfaceLow,
        surfaceContainer = surfaceMid,
        surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = surfaceHighest,
        outline = lerp(canvas, surfaceStepTint, 0.28f),
        outlineVariant = lerp(canvas, surfaceStepTint, 0.16f),
        error = ObsidianError,
        onError = ObsidianOnError,
        errorContainer = ObsidianErrorContainer,
        onErrorContainer = ObsidianOnErrorContainer
    )
}

private fun buildTonalLightScheme(
    primary: Color,
    secondary: Color,
    tertiary: Color,
    canvas: Color
): ColorScheme {
    val surface = Color.White
    val surfaceMid = lerp(canvas, primary, 0.06f)
    val surfaceHigh = lerp(canvas, primary, 0.11f)
    val surfaceHighest = lerp(canvas, primary, 0.16f)
    val primaryContainer = lerp(Color.White, primary, 0.18f)
    val secondaryContainer = lerp(Color.White, secondary, 0.16f)
    val tertiaryContainer = lerp(Color.White, tertiary, 0.16f)
    return lightColorScheme(
        primary = primary,
        onPrimary = contrastingInk(primary),
        primaryContainer = primaryContainer,
        onPrimaryContainer = lerp(Color(0xFF0A0D10), primary, 0.35f),
        secondary = secondary,
        onSecondary = contrastingInk(secondary),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = lerp(Color(0xFF0A0D10), secondary, 0.35f),
        tertiary = tertiary,
        onTertiary = contrastingInk(tertiary),
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = lerp(Color(0xFF0A0D10), tertiary, 0.35f),
        background = canvas,
        onBackground = Color(0xFF101818),
        surface = surface,
        onSurface = Color(0xFF101818),
        surfaceVariant = surfaceMid,
        onSurfaceVariant = Color(0xFF47575A),
        surfaceContainerLowest = surface,
        surfaceContainerLow = canvas,
        surfaceContainer = surfaceMid,
        surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = surfaceHighest,
        outline = lerp(Color(0xFF94A3B8), primary, 0.20f),
        outlineVariant = lerp(Color(0xFFCBD5E1), primary, 0.12f),
        error = Color(0xFFBA1A1A),
        onError = Color.White,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002)
    )
}

fun colorSchemeForPreset(
    preset: KuroThemePreset,
    customEnabled: Boolean = false,
    customPrimaryArgb: Long = 0L,
    customSecondaryArgb: Long = 0L,
    customBackgroundArgb: Long = 0L
): ColorScheme {
    val base = when (preset) {
        KuroThemePreset.MINT_OBSIDIAN -> darkColorScheme(
            primary = MintPrimary,
            onPrimary = MintOnPrimary,
            primaryContainer = MintPrimaryContainer,
            onPrimaryContainer = MintOnPrimaryContainer,
            secondary = MintSecondary,
            onSecondary = MintOnSecondary,
            secondaryContainer = MintSecondaryContainer,
            onSecondaryContainer = MintOnSecondaryContainer,
            tertiary = MintTertiary,
            onTertiary = MintOnTertiary,
            tertiaryContainer = MintTertiaryContainer,
            onTertiaryContainer = MintOnTertiaryContainer,
            background = MintObsidianCanvas,
            onBackground = MintTextPrimary,
            surface = MintObsidianSurface,
            onSurface = MintTextPrimary,
            surfaceVariant = MintObsidianSurfaceElevated,
            onSurfaceVariant = MintTextSecondary,
            surfaceContainerLowest = MintObsidianCanvas,
            surfaceContainerLow = MintObsidianSurface,
            surfaceContainer = MintObsidianSurfaceElevated,
            surfaceContainerHigh = MintObsidianSurfaceHigh,
            surfaceContainerHighest = MintObsidianSurfaceHighest,
            outline = MintObsidianOutline,
            outlineVariant = MintObsidianOutlineVariant,
            error = ObsidianError,
            onError = ObsidianOnError,
            errorContainer = ObsidianErrorContainer,
            onErrorContainer = ObsidianOnErrorContainer
        )
        KuroThemePreset.MINT_SLATE_LCD -> darkColorScheme(
            primary = MintPrimary,
            onPrimary = MintSlateOnPrimary,
            primaryContainer = MintSlatePrimaryContainer,
            onPrimaryContainer = MintOnPrimaryContainer,
            secondary = MintSlateSecondary,
            onSecondary = MintOnSecondary,
            secondaryContainer = Color(0xFF1D4037),
            onSecondaryContainer = MintOnSecondaryContainer,
            tertiary = MintSlateTertiary,
            onTertiary = MintOnTertiary,
            tertiaryContainer = Color(0xFF1D404D),
            onTertiaryContainer = MintOnTertiaryContainer,
            background = MintSlateCanvas,
            onBackground = MintSlateTextPrimary,
            surface = MintSlateSurface,
            onSurface = MintSlateTextPrimary,
            surfaceVariant = MintSlateSurfaceElevated,
            onSurfaceVariant = MintSlateTextSecondary,
            surfaceContainerLowest = MintSlateCanvas,
            surfaceContainerLow = MintSlateSurface,
            surfaceContainer = MintSlateSurfaceElevated,
            surfaceContainerHigh = MintSlateSurfaceHigh,
            surfaceContainerHighest = MintSlateSurfaceHighest,
            outline = MintSlateOutline,
            outlineVariant = MintSlateOutlineVariant,
            error = ObsidianError,
            onError = ObsidianOnError,
            errorContainer = ObsidianErrorContainer,
            onErrorContainer = ObsidianOnErrorContainer
        )
        KuroThemePreset.MINT_DAYLIGHT -> lightColorScheme(
            primary = MintDaylightPrimary,
            onPrimary = MintDaylightOnPrimary,
            primaryContainer = MintDaylightPrimaryContainer,
            onPrimaryContainer = MintDaylightOnPrimaryContainer,
            secondary = MintDaylightSecondary,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFD2F3EC),
            onSecondaryContainer = Color(0xFF062924),
            tertiary = MintDaylightTertiary,
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFCDEEF7),
            onTertiaryContainer = Color(0xFF062530),
            background = MintDaylightCanvas,
            onBackground = MintDaylightTextPrimary,
            surface = MintDaylightSurface,
            onSurface = MintDaylightTextPrimary,
            surfaceVariant = MintDaylightSurfaceElevated,
            onSurfaceVariant = MintDaylightTextSecondary,
            surfaceContainerLowest = MintDaylightSurface,
            surfaceContainerLow = MintDaylightCanvas,
            surfaceContainer = MintDaylightSurfaceElevated,
            surfaceContainerHigh = MintDaylightSurfaceHigh,
            surfaceContainerHighest = Color(0xFFC3E4DA),
            outline = MintDaylightOutline,
            outlineVariant = MintDaylightOutlineVariant,
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002)
        )
        KuroThemePreset.OBSIDIAN_VIOLET -> buildTonalDarkScheme(
            primary = VioletPrimary,
            secondary = VioletSecondary,
            tertiary = VioletTertiary,
            canvas = ObsidianVoid,
            surfaceStepTint = Color(0xFFE6DCFF)
        )
        KuroThemePreset.CYBER_CYAN -> buildTonalDarkScheme(
            primary = CyanPrimary,
            secondary = CyanSecondary,
            tertiary = CyanTertiary,
            canvas = Color(0xFF050A10),
            surfaceStepTint = Color(0xFFD4F1FF)
        )
        KuroThemePreset.SAKURA_ROSE -> buildTonalDarkScheme(
            primary = RosePrimary,
            secondary = RoseSecondary,
            tertiary = RoseTertiary,
            canvas = Color(0xFF0D070A),
            surfaceStepTint = Color(0xFFFFDCE5)
        )
        KuroThemePreset.EMERALD_PULSE -> buildTonalDarkScheme(
            primary = EmeraldPrimary,
            secondary = EmeraldSecondary,
            tertiary = EmeraldTertiary,
            canvas = Color(0xFF050C09),
            surfaceStepTint = Color(0xFFD6FFE8)
        )
        KuroThemePreset.AMOLED_MONO -> buildTonalDarkScheme(
            primary = MonoPrimary,
            secondary = MonoSecondary,
            tertiary = MonoTertiary,
            canvas = Color(0xFF000000),
            surfaceStepTint = Color(0xFFE2E8F0)
        )
        KuroThemePreset.CRIMSON_CINEMA -> buildTonalDarkScheme(
            primary = Color(0xFFFF5268),
            secondary = Color(0xFFFF9E80),
            tertiary = Color(0xFFFFD180),
            canvas = Color(0xFF0C0507),
            surfaceStepTint = Color(0xFFFFD9DE)
        )
        KuroThemePreset.AMBER_NOIR -> buildTonalDarkScheme(
            primary = Color(0xFFFFB74D),
            secondary = Color(0xFFFF8A65),
            tertiary = Color(0xFFFFE082),
            canvas = Color(0xFF0B0804),
            surfaceStepTint = Color(0xFFFFEBD2)
        )
        KuroThemePreset.COBALT_MIDNIGHT -> buildTonalDarkScheme(
            primary = Color(0xFF60A5FA),
            secondary = Color(0xFF818CF8),
            tertiary = Color(0xFF38BDF8),
            canvas = Color(0xFF060914),
            surfaceStepTint = Color(0xFFD9E8FF)
        )
        KuroThemePreset.MATCHA_FOREST -> buildTonalDarkScheme(
            primary = Color(0xFFA3E635),
            secondary = Color(0xFF4ADE80),
            tertiary = Color(0xFFFDE047),
            canvas = Color(0xFF0C1209),
            surfaceStepTint = Color(0xFFE9FCD4)
        )
        KuroThemePreset.SUNSET_CORAL -> buildTonalDarkScheme(
            primary = Color(0xFFFF7E5F),
            secondary = Color(0xFFFEB47B),
            tertiary = Color(0xFFF472B6),
            canvas = Color(0xFF0F0807),
            surfaceStepTint = Color(0xFFFFE2D9)
        )
        KuroThemePreset.LAVENDER_DUSK -> buildTonalDarkScheme(
            primary = Color(0xFFD8B4FE),
            secondary = Color(0xFFF0ABFC),
            tertiary = Color(0xFF93C5FD),
            canvas = Color(0xFF130F1B),
            surfaceStepTint = Color(0xFFF1E4FF)
        )
        KuroThemePreset.ARCTIC_ICE -> buildTonalDarkScheme(
            primary = Color(0xFF7DD3FC),
            secondary = Color(0xFF99F6E4),
            tertiary = Color(0xFFBAE6FD),
            canvas = Color(0xFF0C141C),
            surfaceStepTint = Color(0xFFE0F4FF)
        )
        KuroThemePreset.DRACULA_GOTHIC -> buildTonalDarkScheme(
            primary = Color(0xFFBD93F9),
            secondary = Color(0xFFFF79C6),
            tertiary = Color(0xFF50FA7B),
            canvas = Color(0xFF171822),
            surfaceStepTint = Color(0xFFEBE4FF)
        )
        KuroThemePreset.NORD_FROST -> buildTonalDarkScheme(
            primary = Color(0xFF88C0D0),
            secondary = Color(0xFF81A1C1),
            tertiary = Color(0xFFA3BE8C),
            canvas = Color(0xFF1A1F29),
            surfaceStepTint = Color(0xFFE5EEF5)
        )
        KuroThemePreset.CATPPUCCIN_MOCHA -> buildTonalDarkScheme(
            primary = Color(0xFFCBA6F7),
            secondary = Color(0xFFF5C2E7),
            tertiary = Color(0xFF94E2D5),
            canvas = Color(0xFF181825),
            surfaceStepTint = Color(0xFFF2E9FF)
        )
        KuroThemePreset.TOKYO_NIGHT -> buildTonalDarkScheme(
            primary = Color(0xFF7AA2F7),
            secondary = Color(0xFFBB9AF7),
            tertiary = Color(0xFF7DCFFF),
            canvas = Color(0xFF131522),
            surfaceStepTint = Color(0xFFE0E8FF)
        )
        KuroThemePreset.GRUVBOX_WARM -> buildTonalDarkScheme(
            primary = Color(0xFFFE8019),
            secondary = Color(0xFFFABD2F),
            tertiary = Color(0xFFB8BB26),
            canvas = Color(0xFF1B1917),
            surfaceStepTint = Color(0xFFF5E6D3)
        )
        KuroThemePreset.SOLARIZED_INK -> buildTonalDarkScheme(
            primary = Color(0xFF2AA198),
            secondary = Color(0xFF268BD2),
            tertiary = Color(0xFFB58900),
            canvas = Color(0xFF00232D),
            surfaceStepTint = Color(0xFFD9F3F2)
        )
        KuroThemePreset.GOLD_SOVEREIGN -> buildTonalDarkScheme(
            primary = Color(0xFFE6C27A),
            secondary = Color(0xFFF3D99B),
            tertiary = Color(0xFFCC9F52),
            canvas = Color(0xFF0A0906),
            surfaceStepTint = Color(0xFFFFF2D6)
        )
        KuroThemePreset.PAPER_WARM_LIGHT -> buildTonalLightScheme(
            primary = Color(0xFFB45309),
            secondary = Color(0xFF0F766E),
            tertiary = Color(0xFF9A3412),
            canvas = Color(0xFFFAF6F0)
        )
        KuroThemePreset.INDIGO_SKY_LIGHT -> buildTonalLightScheme(
            primary = Color(0xFF4338CA),
            secondary = Color(0xFF0284C7),
            tertiary = Color(0xFF7C3AED),
            canvas = Color(0xFFF4F6FC)
        )
    }

    if (!customEnabled) return base

    val accent = if (customPrimaryArgb != 0L) Color(customPrimaryArgb.toInt()) else base.primary
    val secondary = if (customSecondaryArgb != 0L) Color(customSecondaryArgb.toInt()) else base.secondary
    val bg = if (customBackgroundArgb != 0L) Color(customBackgroundArgb.toInt()) else base.background
    val isCustomLight = bg.luminance() > 0.55f

    return if (isCustomLight) {
        buildTonalLightScheme(
            primary = accent,
            secondary = secondary,
            tertiary = base.tertiary,
            canvas = bg
        )
    } else {
        buildTonalDarkScheme(
            primary = accent,
            secondary = secondary,
            tertiary = base.tertiary,
            canvas = bg,
            surfaceStepTint = lerp(Color.White, accent, 0.22f)
        )
    }
}

@Composable
fun KuroTheme(
    preset: KuroThemePreset = KuroThemePreset.MINT_OBSIDIAN,
    customThemeEnabled: Boolean = false,
    customPrimaryArgb: Long = 0L,
    customSecondaryArgb: Long = 0L,
    customBackgroundArgb: Long = 0L,
    lowEndMode: Boolean = false,
    audioReactiveEnabled: Boolean = true,
    audioEnergyFlow: StateFlow<Float>? = null,
    content: @Composable () -> Unit
) {
    val scheme = remember(
        preset,
        customThemeEnabled,
        customPrimaryArgb,
        customSecondaryArgb,
        customBackgroundArgb
    ) {
        colorSchemeForPreset(
            preset = preset,
            customEnabled = customThemeEnabled,
            customPrimaryArgb = customPrimaryArgb,
            customSecondaryArgb = customSecondaryArgb,
            customBackgroundArgb = customBackgroundArgb
        )
    }
    val fallbackEnergyFlow = remember { MutableStateFlow(0.2f) }
    CompositionLocalProvider(
        LocalLowEndMode provides lowEndMode,
        LocalAudioReactiveEnabled provides audioReactiveEnabled,
        LocalAudioEnergyFlow provides (audioEnergyFlow ?: fallbackEnergyFlow)
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = KuroTypography,
            shapes = KuroShapes
        ) {
            CompositionLocalProvider(
                LocalContentColor provides scheme.onBackground,
                content = content
            )
        }
    }
}
