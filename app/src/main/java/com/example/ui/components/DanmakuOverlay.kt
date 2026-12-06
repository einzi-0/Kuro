package com.example.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.data.model.DanmakuComment
import com.example.data.model.DanmakuConfig
import com.example.data.model.DanmakuMode
import com.example.ui.theme.SpaceGroteskFontFamily

@Immutable
data class ScheduledDanmakuItem(
    val comment: DanmakuComment,
    val lane: Int,
    val mode: DanmakuMode,
    val progress: Float // 0f..1f across its display window
)

/**
 * Collision-free Danmaku lane scheduler.
 * Assigns each active bullet comment to the lowest available horizontal lane based on
 * timestamp spacing and mode (SCROLL / TOP / BOTTOM), avoiding overlapping comments.
 */
object DanmakuLaneScheduler {

    const val BASE_SCROLL_DURATION_MS = 7500L
    const val BASE_PINNED_DURATION_MS = 4000L

    fun scheduleVisible(
        comments: List<DanmakuComment>,
        playbackPositionMs: Long,
        config: DanmakuConfig
    ): List<ScheduledDanmakuItem> {
        if (!config.enabled || comments.isEmpty()) return emptyList()
        return scheduleVisiblePreSorted(
            sortedComments = comments.sortedBy { it.timeMs },
            playbackPositionMs = playbackPositionMs,
            config = config
        )
    }

    fun scheduleVisiblePreSorted(
        sortedComments: List<DanmakuComment>,
        playbackPositionMs: Long,
        config: DanmakuConfig
    ): List<ScheduledDanmakuItem> {
        if (!config.enabled || sortedComments.isEmpty()) return emptyList()
        val maxLanes = config.maxLanes.coerceIn(2, 10)
        val scrollWindowMs = (BASE_SCROLL_DURATION_MS / config.speedMultiplier.coerceIn(0.5f, 2f)).toLong()
        val pinnedWindowMs = BASE_PINNED_DURATION_MS

        // Deterministically assign lanes for all comments in timestamp order up to playbackPositionMs
        val scrollLaneFreeAt = LongArray(maxLanes) { Long.MIN_VALUE }
        val topLaneFreeAt = LongArray(maxLanes) { Long.MIN_VALUE }
        val bottomLaneFreeAt = LongArray(maxLanes) { Long.MIN_VALUE }

        val active = mutableListOf<ScheduledDanmakuItem>()

        for (c in sortedComments) {
            val mode = DanmakuMode.fromRaw(c.mode)
            val durationMs = if (mode == DanmakuMode.SCROLL) scrollWindowMs else pinnedWindowMs
            if (c.timeMs > playbackPositionMs) break
            val endTime = c.timeMs + durationMs

            val laneArray = when (mode) {
                DanmakuMode.SCROLL -> scrollLaneFreeAt
                DanmakuMode.TOP -> topLaneFreeAt
                DanmakuMode.BOTTOM -> bottomLaneFreeAt
            }

            // Separation gap proportional to comment text length
            val safeGapMs = if (mode == DanmakuMode.SCROLL) {
                (950L + c.text.length * 42L).coerceAtMost(durationMs / 2)
            } else {
                durationMs
            }

            var chosenLane = -1
            for (l in 0 until maxLanes) {
                if (laneArray[l] <= c.timeMs) {
                    chosenLane = l
                    break
                }
            }
            if (chosenLane == -1) {
                chosenLane = laneArray.indices.minByOrNull { laneArray[it] } ?: 0
            }
            laneArray[chosenLane] = c.timeMs + safeGapMs

            if (playbackPositionMs in c.timeMs..endTime) {
                val progress = ((playbackPositionMs - c.timeMs).toFloat() / durationMs.coerceAtLeast(1L).toFloat())
                    .coerceIn(0f, 1f)
                active.add(
                    ScheduledDanmakuItem(
                        comment = c,
                        lane = chosenLane,
                        mode = mode,
                        progress = progress
                    )
                )
            }
        }
        return active
    }
}

/**
 * 120fps Hardware-Accelerated Danmaku Timed Bullet Comment Overlay.
 * Pre-sorts comments once per collection change and translates items strictly in GPU `graphicsLayer`.
 */
@Composable
fun DanmakuOverlay(
    comments: List<DanmakuComment>,
    playbackPositionMs: Long,
    config: DanmakuConfig,
    modifier: Modifier = Modifier
) {
    if (!config.enabled || comments.isEmpty()) return

    val sortedComments = remember(comments) { comments.sortedBy { it.timeMs } }
    val visibleItems = remember(sortedComments, playbackPositionMs / 32L, config) {
        DanmakuLaneScheduler.scheduleVisiblePreSorted(sortedComments, playbackPositionMs, config)
    }
    if (visibleItems.isEmpty()) return

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val laneHeightPx = (heightPx * 0.70f / config.maxLanes.coerceIn(2, 10)).coerceIn(36f, 84f)
        val topMarginPx = heightPx * 0.10f

        visibleItems.forEach { item ->
            val estimatedTextWidthPx = (item.comment.text.length * config.fontSizeSp * 1.45f)
                .coerceIn(120f, widthPx * 0.85f)
            val tx = when (item.mode) {
                DanmakuMode.SCROLL -> widthPx - item.progress * (widthPx + estimatedTextWidthPx + 80f)
                DanmakuMode.TOP, DanmakuMode.BOTTOM -> (widthPx - estimatedTextWidthPx) / 2f
            }
            val ty = when (item.mode) {
                DanmakuMode.SCROLL, DanmakuMode.TOP -> topMarginPx + item.lane * laneHeightPx
                DanmakuMode.BOTTOM -> (heightPx * 0.82f) - item.lane * laneHeightPx
            }

            val baseStyle = TextStyle(
                fontFamily = SpaceGroteskFontFamily,
                fontSize = config.fontSizeSp.sp,
                fontWeight = FontWeight.Bold
            )

            Box(
                modifier = Modifier.graphicsLayer {
                    translationX = tx
                    translationY = ty
                    alpha = config.opacity.coerceIn(0.2f, 1f)
                }
            ) {
                // Dark crisp stroke outline
                Text(
                    text = item.comment.text,
                    maxLines = 1,
                    style = baseStyle.copy(
                        color = Color.Black.copy(alpha = 0.88f),
                        drawStyle = Stroke(width = 4f, join = StrokeJoin.Round),
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.7f),
                            offset = Offset(1.5f, 1.5f),
                            blurRadius = 3f
                        )
                    )
                )
                // Vibrant foreground fill
                Text(
                    text = item.comment.text,
                    maxLines = 1,
                    style = baseStyle.copy(
                        color = Color(item.comment.colorArgb)
                    )
                )
            }
        }
    }
}
