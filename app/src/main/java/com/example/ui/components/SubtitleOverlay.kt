package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AssOverrideMode
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.VideoAspectMode
import com.example.media.AssClipRect
import com.example.media.AssVectorCommand
import com.example.media.EvaluatedCueStyle
import com.example.media.LoadedSubtitleTrack
import com.example.media.SubtitleCue
import com.example.media.SubtitleEngine
import com.example.media.VideoViewportRect
import com.example.ui.theme.subtitleFontFamilyFor
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Full ASS / SRT / VTT Subtitle Renderer (Kuro v1.0003).
 *
 * Supports:
 * - ASS Vector Drawing Paths (\p1..\p4: m, l, b, n, s) rendered onto Compose Canvas
 * - Positioned signs/boards (\pos, \move, \frz, \fscx, \fscy) projected onto the active video rect
 * - Animated tag transforms (\t(t1, t2, accel, ...)) & opacity fades (\fad / \fade)
 * - Karaoke sweeps (\k, \kf, \ko, \K) with live dual-color progressive highlight
 * - Rectangular clipping (\clip / \iclip)
 * - 9-zone numpad alignment grid (\an1..\an9) + Dual Subtitle top track
 */
@Composable
fun SubtitleOverlay(
    primaryCues: List<SubtitleCue>,
    secondaryCues: List<SubtitleCue>,
    externalTrack: LoadedSubtitleTrack?,
    styleConfig: SubtitleStyleConfig,
    playbackPositionMs: Long,
    videoWidth: Int,
    videoHeight: Int,
    aspectMode: VideoAspectMode,
    modifier: Modifier = Modifier
) {
    if (primaryCues.isEmpty() && secondaryCues.isEmpty()) return

    val density = LocalDensity.current
    val playResX = externalTrack?.playResX ?: 1920f
    val playResY = externalTrack?.playResY ?: 1080f
    val adjustedMs = playbackPositionMs + styleConfig.syncOffsetMs

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerW = constraints.maxWidth.toFloat()
        val containerH = constraints.maxHeight.toFloat()
        val viewport = remember(containerW, containerH, videoWidth, videoHeight, aspectMode) {
            SubtitleEngine.computeRenderedVideoRect(
                containerWidth = containerW,
                containerHeight = containerH,
                videoWidth = videoWidth,
                videoHeight = videoHeight,
                aspectMode = aspectMode
            )
        }

        val overrideMode = styleConfig.assOverrideMode
        val vectorCues = remember(primaryCues, overrideMode) {
            if (overrideMode == AssOverrideMode.OVERRIDE_ALL) {
                emptyList()
            } else {
                primaryCues.filter { it.isVectorDrawing }
            }
        }
        val positionedCues = remember(primaryCues, overrideMode) {
            if (overrideMode == AssOverrideMode.OVERRIDE_ALL) {
                emptyList()
            } else {
                primaryCues.filter { it.isPositioned && !it.isVectorDrawing }
            }
        }
        val gridCues = remember(primaryCues, overrideMode) {
            if (overrideMode == AssOverrideMode.OVERRIDE_ALL) {
                primaryCues.filterNot { it.isVectorDrawing }
            } else {
                primaryCues.filter { !it.isPositioned && !it.isVectorDrawing }
            }
        }

        // 0. ASS Vector Drawing Paths (\p1..4) drawn onto Canvas in exact video viewport space
        if (vectorCues.isNotEmpty()) {
            AssVectorDrawingLayer(
                cues = vectorCues,
                playbackMs = adjustedMs,
                playResX = playResX,
                playResY = playResY,
                viewport = viewport,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 1. Positioned ASS board / sign cues projected directly onto the active video frame
        positionedCues.forEach { cue ->
            val point = SubtitleEngine.projectAssPoint(
                cue = cue,
                playbackMs = adjustedMs,
                playResX = playResX,
                playResY = playResY,
                viewport = viewport
            )
            if (point != null) {
                val dynamic = SubtitleEngine.evaluateDynamicStyle(cue, adjustedMs)
                if (dynamic.alpha > 0.01f) {
                    AssPositionedCueBox(
                        cue = cue,
                        dynamicStyle = dynamic,
                        playbackMs = adjustedMs,
                        anchorX = point.xPx,
                        anchorY = point.yPx,
                        scaleY = point.scaleY,
                        playResX = playResX,
                        playResY = playResY,
                        viewport = viewport,
                        styleConfig = styleConfig,
                        isSecondary = false
                    )
                }
            }
        }

        // 2. Non-positioned cues arranged into the 9-zone numpad alignment grid inside video bounds
        val viewportTopDp = with(density) { viewport.top.coerceAtLeast(0f).toDp() }
        val viewportBottomDp = with(density) {
            (containerH - (viewport.top + viewport.height)).coerceAtLeast(0f).toDp()
        }
        val viewportStartDp = with(density) { viewport.left.coerceAtLeast(0f).toDp() }
        val viewportEndDp = with(density) {
            (containerW - (viewport.left + viewport.width)).coerceAtLeast(0f).toDp()
        }

        val groupedByZone = remember(gridCues, overrideMode) {
            gridCues.groupBy { cue ->
                if (overrideMode == AssOverrideMode.OVERRIDE_ALL) 2 else cue.alignment.coerceIn(1, 9)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = viewportStartDp + 12.dp,
                    end = viewportEndDp + 12.dp,
                    top = viewportTopDp + styleConfig.topPaddingDp.dp,
                    bottom = viewportBottomDp + styleConfig.bottomPaddingDp.dp
                )
        ) {
            groupedByZone.forEach { (zone, cuesInZone) ->
                val boxAlign = numpadToComposeAlignment(zone)
                val horizAlign = when (zone) {
                    1, 4, 7 -> Alignment.Start
                    3, 6, 9 -> Alignment.End
                    else -> Alignment.CenterHorizontally
                }
                val textAlign = when (zone) {
                    1, 4, 7 -> TextAlign.Start
                    3, 6, 9 -> TextAlign.End
                    else -> TextAlign.Center
                }
                Column(
                    modifier = Modifier.align(boxAlign),
                    horizontalAlignment = horizAlign,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    cuesInZone.forEach { cue ->
                        val dynamic = SubtitleEngine.evaluateDynamicStyle(cue, adjustedMs)
                        if (dynamic.alpha > 0.01f) {
                            Box(
                                modifier = Modifier.graphicsLayer {
                                    alpha = dynamic.alpha
                                    scaleX = dynamic.scaleX
                                    scaleY = dynamic.scaleY
                                    rotationZ = -dynamic.rotationZDeg
                                }
                            ) {
                                StyledSubtitleText(
                                    cue = cue,
                                    dynamicStyle = dynamic,
                                    playbackMs = adjustedMs,
                                    styleConfig = styleConfig,
                                    textAlign = textAlign,
                                    assScaleY = null,
                                    isSecondary = false
                                )
                            }
                        }
                    }
                }
            }

            // 3. Secondary Dual Subtitle track cleanly pinned at top-center
            if (secondaryCues.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    secondaryCues.forEach { secCue ->
                        val secDyn = SubtitleEngine.evaluateDynamicStyle(secCue, adjustedMs)
                        StyledSubtitleText(
                            cue = secCue,
                            dynamicStyle = secDyn,
                            playbackMs = adjustedMs,
                            styleConfig = styleConfig,
                            textAlign = TextAlign.Center,
                            assScaleY = null,
                            isSecondary = true
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AssVectorDrawingLayer(
    cues: List<SubtitleCue>,
    playbackMs: Long,
    playResX: Float,
    playResY: Float,
    viewport: VideoViewportRect,
    modifier: Modifier = Modifier
) {
    val safeResX = if (playResX > 1f) playResX else 1920f
    val safeResY = if (playResY > 1f) playResY else 1080f

    Canvas(modifier = modifier) {
        val sx = viewport.width / safeResX
        val sy = viewport.height / safeResY

        for (cue in cues) {
            val drawing = cue.vectorDrawing ?: continue
            val dynamic = SubtitleEngine.evaluateDynamicStyle(cue, playbackMs)
            if (dynamic.alpha <= 0.01f) continue

            val point = SubtitleEngine.projectAssPoint(cue, playbackMs, safeResX, safeResY, viewport)
            val originX = point?.xPx ?: viewport.left
            val originY = point?.yPx ?: viewport.top
            val pDiv = 2.0.pow((drawing.scalePower - 1).coerceIn(0, 3)).toFloat()
            val scaleX = (sx / pDiv) * dynamic.scaleX
            val scaleY = (sy / pDiv) * dynamic.scaleY

            val path = Path()
            for (cmd in drawing.commands) {
                when (cmd) {
                    is AssVectorCommand.MoveTo -> {
                        path.moveTo(originX + cmd.x * scaleX, originY + cmd.y * scaleY)
                    }
                    is AssVectorCommand.LineTo -> {
                        path.lineTo(originX + cmd.x * scaleX, originY + cmd.y * scaleY)
                    }
                    is AssVectorCommand.CubicTo -> {
                        path.cubicTo(
                            originX + cmd.x1 * scaleX, originY + cmd.y1 * scaleY,
                            originX + cmd.x2 * scaleX, originY + cmd.y2 * scaleY,
                            originX + cmd.x3 * scaleX, originY + cmd.y3 * scaleY
                        )
                    }
                }
            }

            val fillColor = (dynamic.primaryColor ?: Color.White).copy(
                alpha = ((dynamic.primaryColor?.alpha ?: 1f) * dynamic.alpha).coerceIn(0f, 1f)
            )
            val strokeColor = (cue.outlineColor ?: Color.Black).copy(
                alpha = ((cue.outlineColor?.alpha ?: 1f) * dynamic.alpha).coerceIn(0f, 1f)
            )
            val strokeWidth = ((dynamic.borderWidthAss ?: 0f) * sy).coerceIn(0f, 16f)

            val clip = cue.clipRect
            if (clip != null) {
                val cLeft = viewport.left + clip.x1 * sx
                val cTop = viewport.top + clip.y1 * sy
                val cRight = viewport.left + clip.x2 * sx
                val cBottom = viewport.top + clip.y2 * sy
                clipRect(
                    left = cLeft,
                    top = cTop,
                    right = cRight,
                    bottom = cBottom,
                    clipOp = if (clip.inverse) ClipOp.Difference else ClipOp.Intersect
                ) {
                    drawPath(path = path, color = fillColor)
                    if (strokeWidth > 0.5f) {
                        drawPath(path = path, color = strokeColor, style = Stroke(width = strokeWidth, join = StrokeJoin.Round))
                    }
                }
            } else {
                drawPath(path = path, color = fillColor)
                if (strokeWidth > 0.5f) {
                    drawPath(path = path, color = strokeColor, style = Stroke(width = strokeWidth, join = StrokeJoin.Round))
                }
            }
        }
    }
}

private fun Modifier.applyAssClipRect(
    clipRect: AssClipRect?,
    playResX: Float,
    playResY: Float,
    viewport: VideoViewportRect
): Modifier {
    if (clipRect == null) return this
    val sx = viewport.width / playResX.coerceAtLeast(1f)
    val sy = viewport.height / playResY.coerceAtLeast(1f)
    val left = viewport.left + clipRect.x1 * sx
    val top = viewport.top + clipRect.y1 * sy
    val right = viewport.left + clipRect.x2 * sx
    val bottom = viewport.top + clipRect.y2 * sy
    return this.drawWithContent {
        clipRect(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            clipOp = if (clipRect.inverse) ClipOp.Difference else ClipOp.Intersect
        ) {
            this@drawWithContent.drawContent()
        }
    }
}

@Composable
private fun AssPositionedCueBox(
    cue: SubtitleCue,
    dynamicStyle: EvaluatedCueStyle,
    playbackMs: Long,
    anchorX: Float,
    anchorY: Float,
    scaleY: Float,
    playResX: Float,
    playResY: Float,
    viewport: VideoViewportRect,
    styleConfig: SubtitleStyleConfig,
    isSecondary: Boolean
) {
    val textAlign = when (cue.alignment) {
        1, 4, 7 -> TextAlign.Start
        3, 6, 9 -> TextAlign.End
        else -> TextAlign.Center
    }
    Layout(
        modifier = Modifier.applyAssClipRect(cue.clipRect, playResX, playResY, viewport),
        content = {
            Box(
                modifier = Modifier.graphicsLayer {
                    rotationZ = -dynamicStyle.rotationZDeg
                    alpha = dynamicStyle.alpha
                    this.scaleX = dynamicStyle.scaleX
                    this.scaleY = dynamicStyle.scaleY
                }
            ) {
                StyledSubtitleText(
                    cue = cue,
                    dynamicStyle = dynamicStyle,
                    playbackMs = playbackMs,
                    styleConfig = styleConfig,
                    textAlign = textAlign,
                    assScaleY = scaleY,
                    isSecondary = isSecondary
                )
            }
        }
    ) { measurables, constraints ->
        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val placeable = measurables.first().measure(looseConstraints)
        val xOffset = when (cue.alignment) {
            1, 4, 7 -> anchorX
            3, 6, 9 -> anchorX - placeable.width
            else -> anchorX - placeable.width / 2f
        }
        val yOffset = when (cue.alignment) {
            7, 8, 9 -> anchorY
            4, 5, 6 -> anchorY - placeable.height / 2f
            else -> anchorY - placeable.height
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place(xOffset.roundToInt(), yOffset.roundToInt())
        }
    }
}

@Composable
fun StyledSubtitleText(
    cue: SubtitleCue,
    dynamicStyle: EvaluatedCueStyle = EvaluatedCueStyle(
        alpha = cue.alphaFactor,
        scaleX = 1f,
        scaleY = 1f,
        rotationZDeg = cue.rotationZDeg,
        primaryColor = cue.inlineColor,
        borderWidthAss = cue.borderWidthAss
    ),
    playbackMs: Long = cue.startMs,
    styleConfig: SubtitleStyleConfig,
    textAlign: TextAlign,
    assScaleY: Float?,
    isSecondary: Boolean
) {
    val density = LocalDensity.current
    val overrideMode = styleConfig.assOverrideMode
    val fontFamily = subtitleFontFamilyFor(styleConfig.fontOption)

    val effectiveFontSp = remember(cue.fontSizeAss, assScaleY, styleConfig.fontSizeSp, overrideMode, isSecondary) {
        when {
            isSecondary -> (styleConfig.fontSizeSp * 0.84f).coerceIn(12f, 32f)
            overrideMode == AssOverrideMode.RESPECT_ASS && cue.fontSizeAss != null && assScaleY != null -> {
                val pxSize = cue.fontSizeAss * assScaleY * 0.82f
                with(density) { pxSize.toSp().value }.coerceIn(11f, 44f)
            }
            else -> styleConfig.fontSizeSp
        }
    }

    val textColor = when {
        isSecondary -> Color(0xFFCCFFEE).copy(alpha = 0.94f)
        overrideMode == AssOverrideMode.RESPECT_ASS && dynamicStyle.primaryColor != null -> dynamicStyle.primaryColor
        else -> Color(styleConfig.textColorArgb)
    }

    val karaokeSecondaryColor = cue.secondaryColor ?: Color(0xFFCCFFEE).copy(alpha = 0.55f)

    val outlineColor = remember(cue.outlineColor, styleConfig.outlineColorArgb, overrideMode) {
        if (overrideMode == AssOverrideMode.RESPECT_ASS && cue.outlineColor != null) {
            cue.outlineColor
        } else {
            Color(styleConfig.outlineColorArgb)
        }
    }

    val outlineWidthPx = with(density) {
        val dpVal = if (overrideMode == AssOverrideMode.RESPECT_ASS && dynamicStyle.borderWidthAss != null && assScaleY != null) {
            (dynamicStyle.borderWidthAss * assScaleY).coerceIn(0f, 10f)
        } else {
            styleConfig.outlineWidthDp
        }
        (dpVal * 2f).dp.toPx()
    }

    val shadowDepthPx = with(density) {
        val dpVal = if (overrideMode == AssOverrideMode.RESPECT_ASS && cue.shadowDepthAss != null && assScaleY != null) {
            (cue.shadowDepthAss * assScaleY).coerceIn(0f, 8f)
        } else {
            styleConfig.shadowDepthDp
        }
        dpVal.dp.toPx()
    }

    val bgAlpha = if (isSecondary) {
        maxOf(styleConfig.backgroundOpacity, 0.42f)
    } else {
        styleConfig.backgroundOpacity
    }
    val bgColor = Color(styleConfig.backgroundColorArgb).copy(alpha = bgAlpha.coerceIn(0f, 0.92f))

    val fontWeight = if (styleConfig.boldText || (overrideMode != AssOverrideMode.OVERRIDE_ALL && cue.isBold)) {
        FontWeight.Bold
    } else {
        FontWeight.SemiBold
    }
    val fontStyle = if (overrideMode != AssOverrideMode.OVERRIDE_ALL && cue.isItalic) {
        FontStyle.Italic
    } else {
        FontStyle.Normal
    }
    val decoration = when {
        overrideMode != AssOverrideMode.OVERRIDE_ALL && cue.isUnderline -> TextDecoration.Underline
        overrideMode != AssOverrideMode.OVERRIDE_ALL && cue.isStrikeOut -> TextDecoration.LineThrough
        else -> TextDecoration.None
    }

    val lineHeightSp = (effectiveFontSp * styleConfig.lineSpacingMultiplier).sp
    val baseStyle = TextStyle(
        fontFamily = fontFamily,
        fontSize = effectiveFontSp.sp,
        lineHeight = lineHeightSp,
        fontWeight = fontWeight,
        fontStyle = fontStyle,
        textAlign = textAlign,
        textDecoration = decoration
    )

    // Build karaoke annotated string if cue contains \k/\kf/\ko/\K syllables
    val karaokeAnnotated = if (cue.hasKaraoke && overrideMode != AssOverrideMode.OVERRIDE_ALL) {
        val elapsedMs = (playbackMs - cue.startMs).coerceAtLeast(0L)
        buildAnnotatedString {
            for (syl in cue.karaokeSyllables) {
                val sylEnd = syl.startOffsetMs + syl.durationMs
                val ratio = when {
                    elapsedMs >= sylEnd -> 1f
                    elapsedMs <= syl.startOffsetMs -> 0f
                    syl.isSweep -> ((elapsedMs - syl.startOffsetMs).toFloat() / syl.durationMs.coerceAtLeast(1L).toFloat())
                    else -> 1f
                }
                val startIdx = length
                append(syl.text)
                val endIdx = length
                if (ratio >= 0.99f) {
                    addStyle(SpanStyle(color = textColor), startIdx, endIdx)
                } else if (ratio <= 0.01f) {
                    addStyle(SpanStyle(color = karaokeSecondaryColor), startIdx, endIdx)
                } else {
                    val splitChar = (startIdx + ((endIdx - startIdx) * ratio).roundToInt())
                        .coerceIn(startIdx, endIdx)
                    if (splitChar > startIdx) {
                        addStyle(SpanStyle(color = textColor), startIdx, splitChar)
                    }
                    if (splitChar < endIdx) {
                        addStyle(SpanStyle(color = karaokeSecondaryColor), splitChar, endIdx)
                    }
                }
            }
        }
    } else {
        null
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .padding(
                horizontal = if (bgAlpha > 0.02f) 10.dp else 4.dp,
                vertical = if (bgAlpha > 0.02f) 4.dp else 2.dp
            )
    ) {
        // Pass 1: True Stroke Outline + Soft Drop Shadow
        if (styleConfig.outlineEnabled && outlineWidthPx > 0.5f) {
            Text(
                text = cue.text,
                style = baseStyle.copy(
                    color = outlineColor,
                    drawStyle = Stroke(
                        width = outlineWidthPx,
                        join = StrokeJoin.Round
                    ),
                    shadow = if (shadowDepthPx > 0.5f) {
                        androidx.compose.ui.graphics.Shadow(
                            color = Color.Black.copy(alpha = styleConfig.shadowOpacity.coerceIn(0f, 1f)),
                            offset = Offset(shadowDepthPx, shadowDepthPx),
                            blurRadius = shadowDepthPx * 1.4f
                        )
                    } else {
                        null
                    }
                )
            )
        }
        // Pass 2: Crisp Foreground Fill (with Karaoke highlight sweep when active)
        val fgShadow = if ((!styleConfig.outlineEnabled || outlineWidthPx <= 0.5f) && shadowDepthPx > 0.5f) {
            androidx.compose.ui.graphics.Shadow(
                color = Color.Black.copy(alpha = styleConfig.shadowOpacity.coerceIn(0f, 1f)),
                offset = Offset(shadowDepthPx, shadowDepthPx),
                blurRadius = shadowDepthPx * 1.4f
            )
        } else {
            null
        }
        if (karaokeAnnotated != null) {
            Text(
                text = karaokeAnnotated,
                style = baseStyle.copy(shadow = fgShadow)
            )
        } else {
            Text(
                text = cue.text,
                style = baseStyle.copy(
                    color = textColor,
                    shadow = fgShadow
                )
            )
        }
    }
}

private fun numpadToComposeAlignment(an: Int): Alignment = when (an) {
    1 -> Alignment.BottomStart
    2 -> Alignment.BottomCenter
    3 -> Alignment.BottomEnd
    4 -> Alignment.CenterStart
    5 -> Alignment.Center
    6 -> Alignment.CenterEnd
    7 -> Alignment.TopStart
    8 -> Alignment.TopCenter
    9 -> Alignment.TopEnd
    else -> Alignment.BottomCenter
}

@Composable
fun SubtitleLivePreviewBox(
    styleConfig: SubtitleStyleConfig,
    modifier: Modifier = Modifier
) {
    val sampleTrack = remember {
        LoadedSubtitleTrack(
            name = "Preview.ass",
            format = com.example.media.SubtitleFormat.ASS,
            playResX = 1920f,
            playResY = 1080f,
            cues = listOf(
                SubtitleCue(
                    startMs = 0L,
                    endMs = 10_000L,
                    text = "SHIBUYA STATION • PLATFORM 3",
                    isBold = true,
                    inlineColor = Color(0xFFCCFFEE),
                    outlineColor = Color(0xFF0A1412),
                    alignment = 5,
                    posX = 960f,
                    posY = 230f,
                    fontSizeAss = 66f,
                    borderWidthAss = 3f
                ),
                SubtitleCue(
                    startMs = 0L,
                    endMs = 10_000L,
                    text = "Mint Obsidian subtitles look crisp on every screen.",
                    alignment = 2
                )
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(152.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF081412), Color(0xFF102420), Color(0xFF0B1618))
                )
            )
    ) {
        SubtitleOverlay(
            primaryCues = sampleTrack.cues,
            secondaryCues = if (styleConfig.dualSubtitleEnabled) {
                listOf(
                    SubtitleCue(
                        startMs = 0L,
                        endMs = 10_000L,
                        text = "字幕プレビュー (Dual Track)",
                        alignment = 8
                    )
                )
            } else {
                emptyList()
            },
            externalTrack = sampleTrack,
            styleConfig = styleConfig.copy(
                bottomPaddingDp = (styleConfig.bottomPaddingDp * 0.45f).coerceIn(6f, 24f),
                topPaddingDp = (styleConfig.topPaddingDp * 0.4f).coerceIn(4f, 16f)
            ),
            playbackPositionMs = 1_000L,
            videoWidth = 1920,
            videoHeight = 1080,
            aspectMode = VideoAspectMode.ORIGINAL_FIT,
            modifier = Modifier.fillMaxSize()
        )
    }
}
