package com.example.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Shared dynamic bottom chrome clearance published by the app shell (Navigation Dock + Mini-Player)
 * so every screen's FAB and lazy list bottom padding automatically clear floating chrome with zero overlap.
 */
val LocalBottomChromePadding = compositionLocalOf<Dp> { 96.dp }

/**
 * Centralized 120Hz Expressive Motion Choreography Tokens for Kuro v1.01-beta.
 *
 * Uses asymmetric Material 3 Emphasized cubic-bezier easing curves (fast launch, silky ease-out settle)
 * paired with tuned physical springs so transitions feel organic and weighted rather than uniform/linear.
 */
object KuroMotion {
    const val FAST_MS = 140
    const val STANDARD_MS = 230
    const val EMPHASIZED_MS = 320
    const val EXIT_MS = 165

    /** Expressive M3 Emphasized curve: swift acceleration with a long, velvety deceleration tail. */
    val EmphasizedEasing = CubicBezierEasing(0.20f, 0.00f, 0.00f, 1.00f)

    /** Incoming elements (sheets, contextual bars, dialogs): crisp arrival that cushions smoothly into place. */
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.70f, 0.10f, 1.00f)

    /** Departing elements: gentle pull-out accelerating cleanly off-screen. */
    val EmphasizedAccelerate = CubicBezierEasing(0.30f, 0.00f, 0.80f, 0.15f)

    /** Asymmetric smooth ease-in-out for tonal color shifts, progress sweeps, and indicators. */
    val SmoothEaseInOut = CubicBezierEasing(0.42f, 0.00f, 0.18f, 1.00f)

    fun <T> tactileSpring() = spring<T>(
        dampingRatio = 0.82f,
        stiffness = 620f
    )

    fun <T> spatialSpring() = spring<T>(
        dampingRatio = 0.84f,
        stiffness = 440f
    )

    fun <T> expressiveSpring() = spring<T>(
        dampingRatio = 0.76f,
        stiffness = 480f
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.86f,
        stiffness = 680f
    )

    fun <T> gentleSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = 380f
    )

    fun <T> fastTween() = tween<T>(
        durationMillis = FAST_MS,
        easing = EmphasizedDecelerate
    )

    fun <T> standardTween() = tween<T>(
        durationMillis = STANDARD_MS,
        easing = EmphasizedEasing
    )

    fun <T> emphasizedTween() = tween<T>(
        durationMillis = EMPHASIZED_MS,
        easing = EmphasizedEasing
    )

    fun <T> enterTween() = tween<T>(
        durationMillis = STANDARD_MS,
        easing = EmphasizedDecelerate
    )

    fun <T> exitTween() = tween<T>(
        durationMillis = EXIT_MS,
        easing = EmphasizedAccelerate
    )

    fun <T> smoothColorTween() = tween<T>(
        durationMillis = 200,
        easing = SmoothEaseInOut
    )
}

/**
 * Zero-allocation [Modifier.Node] tactile press-scale modifier.
 * Animates strictly inside the Draw phase via [DrawModifierNode] without recomposing the subtree
 * or allocating deprecated `Modifier.composed` slots on scrolling cards.
 */
fun Modifier.kuroPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.968f,
    enabled: Boolean = true
): Modifier = if (enabled) {
    this.then(KuroPressScaleElement(interactionSource, pressedScale))
} else {
    this
}

private data class KuroPressScaleElement(
    val interactionSource: InteractionSource,
    val pressedScale: Float
) : ModifierNodeElement<KuroPressScaleNode>() {
    override fun create(): KuroPressScaleNode = KuroPressScaleNode(interactionSource, pressedScale)

    override fun update(node: KuroPressScaleNode) {
        node.updateParams(interactionSource, pressedScale)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "kuroPressScale"
        properties["pressedScale"] = pressedScale
    }
}

private class KuroPressScaleNode(
    private var interactionSource: InteractionSource,
    private var pressedScale: Float
) : Modifier.Node(), DrawModifierNode {

    private val scaleAnim = Animatable(1f)
    private var collectJob: Job? = null

    override fun onAttach() {
        startCollecting()
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
    }

    fun updateParams(newSource: InteractionSource, newPressedScale: Float) {
        pressedScale = newPressedScale
        if (interactionSource !== newSource) {
            interactionSource = newSource
            if (isAttached) {
                startCollecting()
            }
        }
    }

    private fun startCollecting() {
        collectJob?.cancel()
        collectJob = coroutineScope.launch {
            interactionSource.interactions.collectLatest { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        scaleAnim.animateTo(
                            targetValue = pressedScale,
                            animationSpec = KuroMotion.tactileSpring()
                        ) { invalidateDraw() }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        scaleAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = KuroMotion.expressiveSpring()
                        ) { invalidateDraw() }
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val s = scaleAnim.value
        if (s != 1f) {
            scale(scaleX = s, scaleY = s, pivot = center) {
                this@draw.drawContent()
            }
        } else {
            drawContent()
        }
    }
}
