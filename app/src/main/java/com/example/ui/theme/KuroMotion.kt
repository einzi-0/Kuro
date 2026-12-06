package com.example.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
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
 * Centralized 120Hz Motion Choreography Tokens for Kuro's Editorial Tonal Cinema aesthetic.
 * Critically damped, velocity-preserving springs keep motion crisp and physical with zero sluggish wobble.
 */
object KuroMotion {
    const val FAST_MS = 95
    const val STANDARD_MS = 155
    const val EMPHASIZED_MS = 210

    fun <T> tactileSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 820f
    )

    fun <T> spatialSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 620f
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 900f
    )

    fun <T> gentleSpring() = spring<T>(
        dampingRatio = 0.90f,
        stiffness = 560f
    )

    fun <T> fastTween() = tween<T>(
        durationMillis = FAST_MS,
        easing = FastOutSlowInEasing
    )

    fun <T> standardTween() = tween<T>(
        durationMillis = STANDARD_MS,
        easing = FastOutSlowInEasing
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
                            animationSpec = KuroMotion.gentleSpring()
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
