package com.example.ui.components

import androidx.annotation.RawRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.LottieProperty
import com.airbnb.lottie.RenderMode
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.airbnb.lottie.compose.rememberLottieDynamicProperties
import com.airbnb.lottie.compose.rememberLottieDynamicProperty
import com.example.R
import com.example.ui.theme.LocalLowEndMode

enum class KuroLottieVisual(@RawRes val rawRes: Int) {
    WELCOME_EMBLEM(R.raw.lottie_kuro_welcome),
    EMPTY_STATE(R.raw.lottie_kuro_empty),
    SCAN_RADAR(R.raw.lottie_kuro_radar),
    SYNC_PULSE(R.raw.lottie_kuro_sync_pulse),
    SUCCESS_CHECK(R.raw.lottie_kuro_success)
}

/**
 * Selective Android-native Airbnb Lottie vector accent renderer.
 * - Dynamically tints vector strokes & fills to match the active Mint Obsidian / Mint Slate /
 *   Mint Daylight / classic theme accent via [rememberLottieDynamicProperties].
 * - Automatically pauses animations when [LocalLowEndMode] is enabled to preserve battery & 120Hz budget.
 */
@Composable
fun KuroLottieAccent(
    visual: KuroLottieVisual,
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
    tint: Color = MaterialTheme.colorScheme.primary,
    playing: Boolean = true,
    iterations: Int = LottieConstants.IterateForever
) {
    val lowEnd = LocalLowEndMode.current
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(visual.rawRes))
    val progress by animateLottieCompositionAsState(
        composition = composition,
        isPlaying = playing && !lowEnd,
        iterations = iterations,
        speed = 1f,
        restartOnPlay = false
    )
    val dynamicProperties = rememberLottieDynamicProperties(
        rememberLottieDynamicProperty(
            property = LottieProperty.STROKE_COLOR,
            value = tint.toArgb(),
            keyPath = arrayOf("**")
        ),
        rememberLottieDynamicProperty(
            property = LottieProperty.COLOR,
            value = tint.toArgb(),
            keyPath = arrayOf("**")
        )
    )

    LottieAnimation(
        composition = composition,
        progress = { if (lowEnd) 0.5f else progress },
        dynamicProperties = dynamicProperties,
        renderMode = RenderMode.AUTOMATIC,
        modifier = modifier.size(size)
    )
}
