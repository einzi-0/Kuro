package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.core.Dialog
import com.composables.core.DialogPanel
import com.composables.core.ModalBottomSheet
import com.composables.core.Scrim
import com.composables.core.Sheet
import com.composables.core.SheetDetent
import com.composables.core.rememberDialogState
import com.composables.core.rememberModalBottomSheetState
import com.composeunstyled.Slider
import com.composeunstyled.Thumb
import com.composeunstyled.rememberSliderState
import com.example.data.model.ChapterType
import com.example.data.model.MediaChapter
import com.example.ui.theme.KuroMotion
import com.example.ui.theme.LocalLowEndMode
import com.example.ui.theme.kuroPressScale

/**
 * Tier 2 Borderless Tonal Card — Editorial Tonal Cinema foundation.
 * - Zero heavy `1.dp` outline borders by default.
 * - Zero interaction/animation allocations when [onClick] is null.
 * - Uses zero-allocation `Modifier.Node` [kuroPressScale] when interactive.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KuroSurfaceCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interactiveMod = if (onClick != null || onLongClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        Modifier
            .kuroPressScale(interactionSource = interactionSource, pressedScale = 0.978f)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = { onClick?.invoke() },
                onLongClick = onLongClick?.let { longCb ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        longCb()
                    }
                }
            )
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .then(interactiveMod)
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        content = content
    )
}

/**
 * Clean borderless section title with optional trailing action slot.
 */
@Composable
fun KuroSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
        }
    }
}

/**
 * Quiet borderless tonal pill badge (replaces bordered GlassTagPill).
 */
@Composable
fun KuroBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Fixed-geometry segmented tab strip with a single draw-phase sliding tonal pill indicator.
 * Zero layout-phase width animation -> zero sibling text wobble at 120Hz.
 */
@Composable
fun KuroSegmentedTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "segmented_tab"
) {
    if (labels.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val safeIndex = selectedIndex.coerceIn(0, labels.lastIndex)
    val indicatorIndex = remember { Animatable(safeIndex.toFloat()) }

    LaunchedEffect(safeIndex) {
        indicatorIndex.animateTo(
            targetValue = safeIndex.toFloat(),
            animationSpec = KuroMotion.spatialSpring()
        )
    }

    val pillColor = scheme.primaryContainer
    val trackColor = scheme.surfaceContainerLow

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(trackColor)
            .padding(4.dp)
            .drawBehind {
                val count = labels.size.coerceAtLeast(1)
                val slotW = size.width / count
                val left = indicatorIndex.value * slotW
                drawRoundRect(
                    color = pillColor,
                    topLeft = Offset(left, 0f),
                    size = Size(slotW, size.height),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                )
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        labels.forEachIndexed { idx, label ->
            val selected = idx == safeIndex
            val textColor by animateColorAsState(
                targetValue = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                animationSpec = KuroMotion.fastTween(),
                label = "seg_text_$idx"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (!selected) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(idx)
                        }
                    }
                    .testTag("${testTagPrefix}_$idx"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = textColor,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Editorial Tonal Dialog powered by Compose Unstyled [Dialog], [Scrim], and [DialogPanel].
 * Spring scale+fade entry, focus trapping, Escape/Back dismissal, and consistent 24dp tonal styling.
 */
@Composable
fun KuroDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    confirmAction: (@Composable () -> Unit)? = null,
    dismissAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val dialogState = rememberDialogState(initiallyVisible = visible)
    LaunchedEffect(visible) {
        dialogState.visible = visible
    }

    Dialog(
        state = dialogState,
        onDismiss = onDismissRequest
    ) {
        Scrim(
            scrimColor = Color.Black.copy(alpha = 0.62f),
            enter = fadeIn(KuroMotion.fastTween()),
            exit = fadeOut(KuroMotion.fastTween())
        )
        DialogPanel(
            modifier = modifier
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .imePadding()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            enter = scaleIn(
                animationSpec = KuroMotion.spatialSpring(),
                initialScale = 0.94f
            ) + fadeIn(KuroMotion.fastTween()),
            exit = scaleOut(
                animationSpec = KuroMotion.fastTween(),
                targetScale = 0.95f
            ) + fadeOut(KuroMotion.fastTween())
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                content()
                if (confirmAction != null || dismissAction != null) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (dismissAction != null) {
                            dismissAction()
                            Spacer(Modifier.width(8.dp))
                        }
                        if (confirmAction != null) {
                            confirmAction()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Editorial Tonal Modal Bottom Sheet powered by Compose Unstyled [ModalBottomSheet] + [Sheet].
 * Smooth drag detents, edge-to-edge navigation bar padding, and clean tonal surface elevation.
 */
@Composable
fun KuroBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheetState = rememberModalBottomSheetState(
        initialDetent = if (visible) SheetDetent.FullyExpanded else SheetDetent.Hidden,
        detents = listOf(SheetDetent.Hidden, SheetDetent.FullyExpanded)
    )

    LaunchedEffect(visible) {
        sheetState.targetDetent = if (visible) SheetDetent.FullyExpanded else SheetDetent.Hidden
    }

    ModalBottomSheet(
        state = sheetState,
        onDismiss = onDismiss
    ) {
        Scrim(
            scrimColor = Color.Black.copy(alpha = 0.58f),
            enter = fadeIn(KuroMotion.fastTween()),
            exit = fadeOut(KuroMotion.fastTween())
        )
        Sheet(
            modifier = modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .navigationBarsPadding()
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 18.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f))
                )
                if (!title.isNullOrBlank()) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp)
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                } else {
                    Spacer(Modifier.height(10.dp))
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    content = content
                )
            }
        }
    }
}

/**
 * Precision 120Hz Media Scrubber powered by Compose Unstyled [Slider].
 * Renders buffered range, active Mint track, and MKV/AniSkip chapter segment ticks in one draw pass.
 */
@Composable
fun KuroPrecisionScrubber(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    bufferedFraction: Float = 0f,
    chapters: List<MediaChapter> = emptyList(),
    durationMs: Long = 0L,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = Color.White.copy(alpha = 0.24f),
    bufferedColor: Color = Color.White.copy(alpha = 0.44f),
    skipChapterColor: Color = MaterialTheme.colorScheme.tertiary
) {
    val sliderState = rememberSliderState(
        initialValue = value.coerceIn(valueRange.start, valueRange.endInclusive),
        valueRange = valueRange
    )
    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isInteracting = isDragged || isPressed
    var wasInteracting by remember { mutableStateOf(false) }

    // Keep state synced when external playback clock ticks and user isn't dragging
    LaunchedEffect(value, valueRange, isInteracting) {
        val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
        if (!isInteracting && kotlin.math.abs(sliderState.value - clamped) > 0.0001f) {
            sliderState.value = clamped
        }
    }

    LaunchedEffect(sliderState.value, isInteracting) {
        if (isInteracting) {
            onValueChange(sliderState.value)
        }
    }

    LaunchedEffect(isInteracting) {
        if (wasInteracting && !isInteracting) {
            onValueChangeFinished()
        }
        wasInteracting = isInteracting
    }

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
    val fraction = ((sliderState.value - valueRange.start) / span).coerceIn(0f, 1f)
    val trackHeight = if (isInteracting) 6.dp else 4.dp
    val thumbSize = if (isInteracting) 16.dp else 12.dp

    Slider(
        state = sliderState,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp),
        track = {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
            ) {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                // Base track
                drawRoundRect(
                    color = trackColor,
                    size = size,
                    cornerRadius = radius
                )
                // Buffered track
                if (bufferedFraction > 0.01f) {
                    drawRoundRect(
                        color = bufferedColor,
                        size = Size(size.width * bufferedFraction.coerceIn(0f, 1f), size.height),
                        cornerRadius = radius
                    )
                }
                // Chapter OP/ED highlight segments & markers
                if (durationMs > 0L && chapters.isNotEmpty()) {
                    chapters.forEach { ch ->
                        val startF = (ch.startMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        val endF = (ch.endMs.toFloat() / durationMs.toFloat()).coerceIn(startF, 1f)
                        if (ch.type != ChapterType.CHAPTER) {
                            drawRoundRect(
                                color = skipChapterColor.copy(alpha = 0.65f),
                                topLeft = Offset(size.width * startF, 0f),
                                size = Size((size.width * (endF - startF)).coerceAtLeast(3f), size.height),
                                cornerRadius = radius
                            )
                        }
                        if (startF in 0.01f..0.99f) {
                            drawRect(
                                color = Color.Black.copy(alpha = 0.72f),
                                topLeft = Offset(size.width * startF - 1f, 0f),
                                size = Size(2f, size.height)
                            )
                        }
                    }
                }
                // Active played progress
                drawRoundRect(
                    color = activeColor,
                    size = Size(size.width * fraction, size.height),
                    cornerRadius = radius
                )
            }
        },
        thumb = {
            Thumb(
                color = activeColor,
                shape = CircleShape,
                modifier = Modifier.size(thumbSize)
            )
        }
    )
}

/**
 * Draw-phase synchronized shimmer skeleton — zero recomposition per animation frame.
 */
@Composable
fun KuroShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp)
) {
    val lowEnd = LocalLowEndMode.current
    val base = MaterialTheme.colorScheme.surfaceContainerLow
    val highlight = MaterialTheme.colorScheme.surfaceContainerHigh

    if (lowEnd) {
        Box(
            modifier = modifier
                .clip(shape)
                .background(base)
        )
        return
    }

    val transition = rememberInfiniteTransition(label = "kuro_shimmer")
    val shimmerProgress = transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "kuro_shimmer_x"
    )

    Spacer(
        modifier = modifier
            .clip(shape)
            .drawWithCache {
                onDrawBehind {
                    val shift = shimmerProgress.value * size.width
                    val brush = Brush.linearGradient(
                        colors = listOf(base, highlight, base),
                        start = Offset(shift - size.width * 0.6f, 0f),
                        end = Offset(shift + size.width * 0.6f, size.height)
                    )
                    drawRect(brush = brush)
                }
            }
    )
}

/**
 * Editorial Empty / Info State with optional theme-tinted Airbnb Lottie illustration.
 */
@Composable
fun KuroEmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    lottie: KuroLottieVisual = KuroLottieVisual.EMPTY_STATE,
    fallbackIcon: ImageVector? = null,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (fallbackIcon != null && LocalLowEndMode.current) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp)
            )
        } else {
            KuroLottieAccent(
                visual = lottie,
                size = 76.dp,
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = 360.dp)
        )
        if (actions != null) {
            Spacer(Modifier.height(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions
            )
        }
    }
}

/**
 * Sleek top floating status toast pill (replaces raw default bottom snackbar).
 */
@Composable
fun KuroFloatingToastPill(
    message: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.widthIn(max = 420.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 8.dp,
        tonalElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Reusable confirmation dialog built on [KuroDialog] for destructive or heavy actions.
 */
@Composable
fun KuroConfirmDialog(
    visible: Boolean,
    title: String,
    message: String,
    confirmLabel: String = "Confirm",
    dismissLabel: String = "Cancel",
    destructive: Boolean = false,
    icon: ImageVector? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    KuroDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = title,
        subtitle = null,
        dismissAction = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("confirm_dialog_cancel")
            ) {
                Text(dismissLabel)
            }
        },
        confirmAction = {
            Button(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                colors = if (destructive) {
                    ButtonDefaults.buttonColors(
                        containerColor = scheme.error,
                        contentColor = scheme.onError
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.testTag("confirm_dialog_confirm")
            ) {
                Text(confirmLabel)
            }
        }
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (destructive) scheme.error else scheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Applies hardware RenderEffect blur on Android 12+ (API 31+) ONLY when enabled and not in Low-End Mode.
 * Never use inside scrolling LazyLists — reserved for modal backdrop dimming, player glass HUD, and header cards.
 */
@Composable
fun Modifier.kuroBackdropBlur(
    active: Boolean,
    radiusDp: Dp = 14.dp
): Modifier {
    val lowEnd = LocalLowEndMode.current
    return if (active && !lowEnd && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.blur(radiusDp)
    } else {
        this
    }
}

/**
 * Tactile bounce click + long-press hold helper with automatic LongPress haptic feedback.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.kuroCombinedBounceClick(
    pressedScale: Float = 0.965f,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    return this
        .kuroPressScale(interactionSource = interactionSource, pressedScale = pressedScale, enabled = enabled)
        .combinedClickable(
            interactionSource = interactionSource,
            indication = ripple(),
            enabled = enabled,
            onClick = onClick,
            onLongClick = onLongClick?.let { cb ->
                {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cb()
                }
            }
        )
}

/**
 * Deliberate horizontal swipe stepper for switching categories or sub-tabs without accidental triggers:
 * - Density-scaled minimum swipe distance (default 96.dp, adjustable via [sensitivityMultiplier]).
 * - Strict horizontal dominance check (|dx| > |dy| * 2.4) so vertical scrolling or slight thumb drift never fires.
 */
fun Modifier.kuroHorizontalSwipeStepper(
    enabled: Boolean = true,
    thresholdDp: Dp = 96.dp,
    sensitivityMultiplier: Float = 1.0f,
    onSwipeNext: () -> Unit,
    onSwipePrev: () -> Unit
): Modifier {
    if (!enabled) return this
    return this.pointerInput(enabled, thresholdDp, sensitivityMultiplier) {
        // Higher sensitivityMultiplier (e.g. 1.5 = sensitive) lowers required distance; lower (e.g. 0.5 = strict) raises it
        val clampedSens = sensitivityMultiplier.coerceIn(0.45f, 1.6f)
        val requiredPx = (thresholdDp.toPx() / clampedSens).coerceAtLeast(viewConfiguration.touchSlop * 4f)
        val lockSlopPx = viewConfiguration.touchSlop * 2.2f

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var totalDx = 0f
            var totalDy = 0f
            var lockedHorizontal = false
            var cancelledByVertical = false
            var pointerId = down.id

            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                if (!change.pressed) {
                    if (lockedHorizontal && !cancelledByVertical) {
                        if (totalDx <= -requiredPx) {
                            onSwipeNext()
                        } else if (totalDx >= requiredPx) {
                            onSwipePrev()
                        }
                    }
                    break
                }
                val delta = change.position - change.previousPosition
                totalDx += delta.x
                totalDy += delta.y

                if (!lockedHorizontal && !cancelledByVertical) {
                    val absX = kotlin.math.abs(totalDx)
                    val absY = kotlin.math.abs(totalDy)
                    if (absY > lockSlopPx && absY > absX * 0.9f) {
                        cancelledByVertical = true
                    } else if (absX > lockSlopPx && absX > absY * 2.4f) {
                        lockedHorizontal = true
                    }
                }
            }
        }
    }
}
