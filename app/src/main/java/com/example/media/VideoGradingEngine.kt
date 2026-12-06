package com.example.media

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import com.example.data.model.VideoColorGrade
import com.example.data.model.VideoLutPreset
import kotlin.math.abs

/**
 * Cinematic Video LUT & Color Grading Engine.
 *
 * - On Android 13+ (API 33+): Compiles a GPU-accelerated AGSL [RuntimeShader] applying
 *   Rec.709 luminance-preserving saturation, contrast pivot, gamma curve, warm night shift,
 *   and OLED true-black crush directly to the video surface view via [RenderEffect].
 * - On Android 12 (API 31-32): Uses native [RenderEffect.createColorFilterEffect] with
 *   a combined 4x5 [ColorMatrix].
 * - On Android 7-11 (API 24-30): Provides normalized grading values for Compose overlay fallback.
 */
object VideoGradingEngine {

    private const val AGSL_LUT_SHADER = """
        uniform shader inputShader;
        uniform float uContrast;
        uniform float uSaturation;
        uniform float uBrightness;
        uniform float uWarmth;
        uniform float uGamma;
        uniform float uBlackCrush;

        half4 main(float2 fragCoord) {
            half4 src = inputShader.eval(fragCoord);
            half3 c = src.rgb;

            // 1. OLED true-black crush & brightness offset
            c = max(c - half3(uBlackCrush), half3(0.0)) / max(1.0 - uBlackCrush, 0.01);
            c = clamp(c + half3(uBrightness), half3(0.0), half3(1.0));

            // 2. Contrast around mid-grey pivot
            c = clamp((c - half3(0.5)) * uContrast + half3(0.5), half3(0.0), half3(1.0));

            // 3. Gamma tone curve
            c = pow(max(c, half3(0.0001)), half3(uGamma));

            // 4. Rec.709 luminance-preserving saturation
            half luma = dot(c, half3(0.2126, 0.7152, 0.0722));
            c = mix(half3(luma), c, uSaturation);

            // 5. Warm night eye-care tint (reduces blue channel cleanly)
            c.r = clamp(c.r + uWarmth * 0.14, 0.0, 1.0);
            c.g = clamp(c.g + uWarmth * 0.03, 0.0, 1.0);
            c.b = clamp(c.b * (1.0 - uWarmth * 0.42), 0.0, 1.0);

            return half4(clamp(c, half3(0.0), half3(1.0)), src.a);
        }
    """

    data class EffectiveGradeParams(
        val contrast: Float,
        val saturation: Float,
        val brightness: Float,
        val warmth: Float,
        val gamma: Float,
        val blackCrush: Float
    ) {
        val isNeutral: Boolean
            get() = abs(contrast - 1f) < 0.015f &&
                abs(saturation - 1f) < 0.015f &&
                abs(brightness) < 0.015f &&
                warmth < 0.015f &&
                abs(gamma - 1f) < 0.015f &&
                blackCrush < 0.01f
    }

    fun combineParams(preset: VideoLutPreset, customGrade: VideoColorGrade): EffectiveGradeParams {
        return EffectiveGradeParams(
            contrast = (preset.contrast * customGrade.contrast).coerceIn(0.6f, 1.65f),
            saturation = (preset.saturation * customGrade.saturation).coerceIn(0.0f, 1.85f),
            brightness = customGrade.brightnessBoost.coerceIn(-0.25f, 0.30f),
            warmth = (preset.warmth + customGrade.warmEyeCareTint).coerceIn(0f, 0.55f),
            gamma = preset.gamma.coerceIn(0.75f, 1.35f),
            blackCrush = preset.oledBlackCrush.coerceIn(0f, 0.12f)
        )
    }

    /**
     * Pure-math 20-element 4x5 ColorMatrix array (testable on JVM without Android framework mocks).
     */
    fun buildColorMatrixValues(preset: VideoLutPreset, customGrade: VideoColorGrade): FloatArray {
        val p = combineParams(preset, customGrade)
        val c = p.contrast
        val s = p.saturation
        val b = (p.brightness - p.blackCrush * 0.6f) * 255f
        val translate = 128f * (1f - c) + b

        // Rec.709 saturation matrix multiplied by contrast
        val invS = 1f - s
        val rWeight = 0.2126f * invS
        val gWeight = 0.7152f * invS
        val bWeight = 0.0722f * invS

        val rGain = 1f + p.warmth * 0.12f
        val gGain = 1f + p.warmth * 0.02f
        val bGain = (1f - p.warmth * 0.38f).coerceIn(0.55f, 1f)

        return floatArrayOf(
            (rWeight + s) * c * rGain, gWeight * c * rGain, bWeight * c * rGain, 0f, translate,
            rWeight * c * gGain, (gWeight + s) * c * gGain, bWeight * c * gGain, 0f, translate,
            rWeight * c * bGain, gWeight * c * bGain, (bWeight + s) * c * bGain, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    }

    /**
     * Applies the active LUT + custom grade directly onto an Android [View] (such as Media3 PlayerView).
     */
    fun applyToView(view: View, preset: VideoLutPreset, customGrade: VideoColorGrade) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val params = combineParams(preset, customGrade)
        if (params.isNeutral) {
            view.setRenderEffect(null)
            return
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val shader = RuntimeShader(AGSL_LUT_SHADER).apply {
                    setFloatUniform("uContrast", params.contrast)
                    setFloatUniform("uSaturation", params.saturation)
                    setFloatUniform("uBrightness", params.brightness)
                    setFloatUniform("uWarmth", params.warmth)
                    setFloatUniform("uGamma", params.gamma)
                    setFloatUniform("uBlackCrush", params.blackCrush)
                }
                view.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "inputShader"))
            } else {
                val cm = ColorMatrix(buildColorMatrixValues(preset, customGrade))
                view.setRenderEffect(RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm)))
            }
        }.onFailure {
            view.setRenderEffect(null)
        }
    }
}
