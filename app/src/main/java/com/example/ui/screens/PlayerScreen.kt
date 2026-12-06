package com.example.ui.screens

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.TextureView
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.model.AudioDspConfig
import com.example.data.model.AudioEqPreset
import com.example.data.model.ChapterType
import com.example.data.model.DanmakuComment
import com.example.data.model.DanmakuConfig
import com.example.data.model.DanmakuMode
import com.example.data.model.DecryptedChatMessage
import com.example.data.model.FloatingReactionEvent
import com.example.data.model.LibraryItem
import com.example.data.model.LrcLine
import com.example.data.model.MediaBookmark
import com.example.data.model.MediaChapter
import com.example.data.model.NtpSyncMetrics
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.TranscodeProfile
import com.example.data.model.VideoAspectMode
import com.example.data.model.VideoColorGrade
import com.example.data.model.VideoLutPreset
import com.example.data.model.WatchPartyQueueItem
import com.example.data.model.WatchRoom
import com.example.media.LoadedSubtitleTrack
import com.example.media.PlayerUiSnapshot
import com.example.media.SubtitleEngine
import com.example.media.VideoGradingEngine
import com.example.ui.components.AudioStudioPanelContent
import com.example.ui.components.DanmakuOverlay
import com.example.ui.components.PlayerInspectorHost
import com.example.ui.components.PlayerPanelType
import com.example.ui.components.SubtitleOverlay
import com.example.ui.components.SubtitleStudioPanelContent
import com.example.ui.components.VideoToolsPanelContent
import com.example.ui.components.WatchPartyChatPanelContent
import com.example.ui.components.formatTimeCompact
import kotlinx.coroutines.delay
import kotlin.math.abs

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    exoPlayer: ExoPlayer,
    playerState: PlayerUiSnapshot,
    subtitleStyle: SubtitleStyleConfig,
    externalSubtitleTrack: LoadedSubtitleTrack?,
    secondarySubtitleTrack: LoadedSubtitleTrack?,
    aspectMode: VideoAspectMode,
    colorGrade: VideoColorGrade,
    videoLutPreset: VideoLutPreset,
    audioDsp: AudioDspConfig,
    autoRotateVideo: Boolean,
    hapticsEnabled: Boolean,
    skipIntroSeconds: Int,
    autoSkipOpEdEnabled: Boolean,
    chapters: List<MediaChapter>,
    lrcLines: List<LrcLine>,
    danmakuConfig: DanmakuConfig,
    danmakuComments: List<DanmakuComment>,
    ntpMetrics: NtpSyncMetrics,
    roomQueue: List<WatchPartyQueueItem>,
    currentUserId: String,
    activeRoom: WatchRoom?,
    isRoomHost: Boolean,
    chatMessages: List<DecryptedChatMessage>,
    floatingReactions: List<FloatingReactionEvent>,
    bookmarks: List<MediaBookmark>,
    upNextItem: LibraryItem?,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onManualRotate: () -> Unit,
    onToggleAutoRotate: (Boolean) -> Unit,
    onSelectAspectMode: (VideoAspectMode) -> Unit,
    onUpdateColorGrade: (VideoColorGrade) -> Unit,
    onSelectVideoLut: (VideoLutPreset) -> Unit,
    onUpdateAudioDsp: (AudioDspConfig) -> Unit,
    onToggleAutoSkipOpEd: (Boolean) -> Unit,
    onSkipChapter: (MediaChapter) -> Unit,
    onExtractFilmstripFrame: suspend (Long) -> ImageBitmap?,
    onLoadLrcUri: (android.net.Uri) -> Unit,
    onClearLrc: () -> Unit,
    onUpdateDanmakuConfig: (DanmakuConfig) -> Unit,
    onSendDanmaku: (String, Long, DanmakuMode) -> Unit,
    onRecalibrateClock: () -> Unit,
    onToggleQueueVote: (WatchPartyQueueItem) -> Unit,
    onPlayQueueItem: (WatchPartyQueueItem) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onRetry: () -> Unit,
    onToggleSubtitles: (Boolean) -> Unit,
    onSelectEmbeddedSubtitle: (Int, Int) -> Unit,
    onSelectAudioTrack: (Int, Int) -> Unit,
    onSelectEqPreset: (AudioEqPreset) -> Unit,
    onSetVolumeBoost: (Int) -> Unit,
    onSetAudioDelay: (Long) -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onSelectTranscode: (TranscodeProfile) -> Unit,
    onLoadPrimarySubtitleUri: (android.net.Uri) -> Unit,
    onClearPrimarySubtitle: () -> Unit,
    onLoadSecondarySubtitleUri: (android.net.Uri) -> Unit,
    onClearSecondarySubtitle: () -> Unit,
    onUpdateSubtitleStyle: (SubtitleStyleConfig) -> Unit,
    onAutoSyncSubtitle: () -> Unit,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onClearLoop: () -> Unit,
    onStepFrame: (Boolean) -> Unit,
    onAddBookmark: (String) -> Unit,
    onSendChatMessage: (String) -> Unit,
    onSendReaction: (String) -> Unit,
    onForceSync: () -> Unit,
    onPlayUpNext: (LibraryItem) -> Unit,
    onSnapshotSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val haptic = LocalHapticFeedback.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var controlsVisible by remember { mutableStateOf(true) }
    var isScreenLocked by remember { mutableStateOf(false) }
    var activePanel by remember { mutableStateOf<PlayerPanelType?>(null) }
    var showStatsOverlay by remember { mutableStateOf(false) }
    var isHoldBoostActive by remember { mutableStateOf(false) }
    var preBoostSpeed by remember { mutableFloatStateOf(1f) }
    var gestureHudLabel by remember { mutableStateOf<String?>(null) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosMs by remember { mutableLongStateOf(0L) }
    var scrubPreviewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var dismissedAutoSkipChapterStart by remember { mutableLongStateOf(-1L) }
    var autoSkipCountdownSec by remember { mutableIntStateOf(3) }

    val primarySubPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onLoadPrimarySubtitleUri(uri)
    }
    val secondarySubPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onLoadSecondarySubtitleUri(uri)
    }
    val lrcPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onLoadLrcUri(uri)
    }

    val activeSkipChapter = remember(chapters, playerState.positionMs) {
        chapters.firstOrNull { ch ->
            ch.type != ChapterType.CHAPTER &&
                playerState.positionMs >= ch.startMs &&
                playerState.positionMs < ch.endMs - 1_500L
        }
    }

    // Live Filmstrip Preview while scrubbing
    LaunchedEffect(isScrubbing, scrubPosMs / 1_000L) {
        if (isScrubbing) {
            delay(85L)
            scrubPreviewBitmap = onExtractFilmstripFrame(scrubPosMs)
        } else {
            scrubPreviewBitmap = null
        }
    }

    // Auto-Skip OP/ED 3-second countdown when enabled
    LaunchedEffect(activeSkipChapter?.startMs, autoSkipOpEdEnabled, dismissedAutoSkipChapterStart, playerState.isPlaying) {
        val ch = activeSkipChapter
        if (ch != null && autoSkipOpEdEnabled && playerState.isPlaying && dismissedAutoSkipChapterStart != ch.startMs) {
            for (sec in 3 downTo 1) {
                autoSkipCountdownSec = sec
                delay(1_000L)
            }
            if (activeSkipChapter?.startMs == ch.startMs && dismissedAutoSkipChapterStart != ch.startMs) {
                onSkipChapter(ch)
            }
        }
    }

    // Back closes active inspector first, then exits player cleanly
    BackHandler {
        when {
            activePanel != null -> activePanel = null
            isScreenLocked -> isScreenLocked = false
            else -> onBack()
        }
    }

    // Auto-hide HUD after 3.5s while playing
    LaunchedEffect(controlsVisible, playerState.isPlaying, activePanel, isScrubbing) {
        if (controlsVisible && playerState.isPlaying && activePanel == null && !isScrubbing) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    // Auto-clear gesture HUD badge
    LaunchedEffect(gestureHudLabel) {
        if (gestureHudLabel != null) {
            delay(1_100L)
            gestureHudLabel = null
        }
    }

    // Resolve visible primary + dual subtitle cues
    val primaryCues = remember(
        playerState.subtitlesEnabled,
        externalSubtitleTrack,
        playerState.embeddedSubtitleText,
        playerState.positionMs,
        subtitleStyle.syncOffsetMs
    ) {
        SubtitleEngine.resolveVisibleCues(
            subtitlesEnabled = playerState.subtitlesEnabled,
            externalTrack = externalSubtitleTrack,
            embeddedText = playerState.embeddedSubtitleText,
            positionMs = playerState.positionMs,
            syncOffsetMs = subtitleStyle.syncOffsetMs
        )
    }
    val secondaryCues = remember(
        playerState.subtitlesEnabled,
        subtitleStyle.dualSubtitleEnabled,
        secondarySubtitleTrack,
        playerState.positionMs,
        subtitleStyle.syncOffsetMs
    ) {
        SubtitleEngine.resolveSecondaryCues(
            subtitlesEnabled = playerState.subtitlesEnabled,
            dualEnabled = subtitleStyle.dualSubtitleEnabled,
            secondaryTrack = secondarySubtitleTrack,
            positionMs = playerState.positionMs,
            syncOffsetMs = subtitleStyle.syncOffsetMs
        )
    }

    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("player_screen_root")
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            // ─── Main Theater Viewport ───
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                val viewportW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val viewportH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val edgeDeadzonePx = 90f // Safe margin for Android system back & notification gestures

                // 1. Video Surface with Aspect / Crop Support
                val videoBoxModifier = when (aspectMode) {
                    VideoAspectMode.RATIO_16_9 -> Modifier.align(Alignment.Center).aspectRatio(16f / 9f)
                    VideoAspectMode.RATIO_4_3 -> Modifier.align(Alignment.Center).aspectRatio(4f / 3f)
                    else -> Modifier.fillMaxSize()
                }
                Box(modifier = videoBoxModifier) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                useController = false
                                keepScreenOn = true
                                subtitleView?.visibility = android.view.View.GONE
                                player = exoPlayer
                                playerViewRef = this
                            }
                        },
                        update = { view ->
                            if (view.player != exoPlayer) view.player = exoPlayer
                            view.resizeMode = when (aspectMode) {
                                VideoAspectMode.ORIGINAL_FIT, VideoAspectMode.RATIO_16_9, VideoAspectMode.RATIO_4_3 ->
                                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                                VideoAspectMode.FILL_CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                VideoAspectMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            }
                            view.subtitleView?.visibility = android.view.View.GONE
                            VideoGradingEngine.applyToView(view, videoLutPreset, colorGrade)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // 2. Live Warm Eye-Care & Brightness Safety Fallback Layer
                if (!colorGrade.isNeutral && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    if (colorGrade.brightnessBoost < -0.02f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = (-colorGrade.brightnessBoost).coerceIn(0f, 0.5f)))
                        )
                    } else if (colorGrade.brightnessBoost > 0.02f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.White.copy(alpha = (colorGrade.brightnessBoost * 0.45f).coerceIn(0f, 0.25f)))
                        )
                    }
                    if (colorGrade.warmEyeCareTint > 0.02f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFFFF9E40).copy(alpha = colorGrade.warmEyeCareTint.coerceIn(0f, 0.35f)))
                        )
                    }
                }

                // 3. Spatial ASS (including \p vector paths, \t transforms, \fad, \k karaoke, \clip) Subtitle Layer
                SubtitleOverlay(
                    primaryCues = primaryCues,
                    secondaryCues = secondaryCues,
                    externalTrack = externalSubtitleTrack,
                    styleConfig = subtitleStyle,
                    playbackPositionMs = playerState.positionMs,
                    videoWidth = playerState.videoWidth,
                    videoHeight = playerState.videoHeight,
                    aspectMode = aspectMode,
                    modifier = Modifier.fillMaxSize()
                )

                // 3b. Optional 120fps Timed Danmaku Bullet Comment Layer
                if (danmakuConfig.enabled && danmakuComments.isNotEmpty()) {
                    DanmakuOverlay(
                        comments = danmakuComments,
                        playbackPositionMs = playerState.positionMs,
                        config = danmakuConfig,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // 4. Touch / Gesture Capture Layer (Double-tap seek, Hold-to-2x, Pinch Fit↔Crop, Portrait Swipe-Down Minimize, Brightness/Volume/Scrub)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(isScreenLocked, aspectMode, hapticsEnabled) {
                            var zoomAccum = 1f
                            var zoomTriggered = false
                            detectTransformGestures { _, _, zoom, _ ->
                                if (isScreenLocked) return@detectTransformGestures
                                if (zoom != 1f) {
                                    zoomAccum *= zoom
                                    if (!zoomTriggered && zoomAccum > 1.24f) {
                                        zoomTriggered = true
                                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onSelectAspectMode(VideoAspectMode.FILL_CROP)
                                        gestureHudLabel = "Fill Crop (Pinch)"
                                    } else if (!zoomTriggered && zoomAccum < 0.80f) {
                                        zoomTriggered = true
                                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onSelectAspectMode(VideoAspectMode.ORIGINAL_FIT)
                                        gestureHudLabel = "Original Fit (Pinch)"
                                    }
                                } else {
                                    zoomAccum = 1f
                                    zoomTriggered = false
                                }
                            }
                        }
                        .pointerInput(isScreenLocked, hapticsEnabled) {
                            detectTapGestures(
                                onTap = {
                                    if (isScreenLocked) {
                                        controlsVisible = !controlsVisible
                                    } else if (activePanel != null) {
                                        activePanel = null
                                    } else {
                                        controlsVisible = !controlsVisible
                                    }
                                },
                                onDoubleTap = { offset ->
                                    if (isScreenLocked) return@detectTapGestures
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (offset.x < viewportW * 0.42f) {
                                        onSeekBy(-10_000L)
                                        gestureHudLabel = "« -10s"
                                    } else if (offset.x > viewportW * 0.58f) {
                                        onSeekBy(10_000L)
                                        gestureHudLabel = "+10s »"
                                    } else {
                                        onTogglePlayPause()
                                    }
                                },
                                onPress = {
                                    if (isScreenLocked) return@detectTapGestures
                                    var holdTriggered = false
                                    val pressStart = System.currentTimeMillis()
                                    val released = tryAwaitRelease()
                                    val heldMs = System.currentTimeMillis() - pressStart
                                    if (holdTriggered || isHoldBoostActive) {
                                        isHoldBoostActive = false
                                        onSetSpeed(preBoostSpeed)
                                    } else if (released && heldMs > 550L) {
                                        // Fallback reset if release was quick after long press
                                        isHoldBoostActive = false
                                    }
                                },
                                onLongPress = {
                                    if (isScreenLocked) return@detectTapGestures
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    preBoostSpeed = playerState.playbackSpeed
                                    isHoldBoostActive = true
                                    onSetSpeed(2.0f)
                                }
                            )
                        }
                        .pointerInput(isScreenLocked, isLandscape, viewportW, viewportH) {
                            var dragMode = 0 // 0=none, 1=brightness, 2=volume, 3=seek, 4=portrait_minimize
                            var accumulatedSeekMs = 0L
                            var accumulatedDownY = 0f
                            detectDragGestures(
                                onDragStart = { start ->
                                    if (isScreenLocked ||
                                        start.x < edgeDeadzonePx || start.x > viewportW - edgeDeadzonePx ||
                                        start.y < edgeDeadzonePx || start.y > viewportH - edgeDeadzonePx
                                    ) {
                                        dragMode = 0
                                    } else {
                                        dragMode = if (!isLandscape && start.x in (viewportW * 0.35f)..(viewportW * 0.65f)) {
                                            4
                                        } else if (start.x < viewportW * 0.5f) {
                                            1
                                        } else {
                                            2
                                        }
                                        accumulatedSeekMs = 0L
                                        accumulatedDownY = 0f
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    if (isScreenLocked || dragMode == 0) return@detectDragGestures
                                    change.consume()
                                    if (abs(dragAmount.x) > abs(dragAmount.y) * 1.4f && dragMode != 3) {
                                        dragMode = 3
                                    }
                                    when (dragMode) {
                                        1 -> {
                                            val win = activity?.window
                                            if (win != null) {
                                                val lp = win.attributes
                                                val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                                val next = (cur - dragAmount.y / viewportH).coerceIn(0.05f, 1f)
                                                lp.screenBrightness = next
                                                win.attributes = lp
                                                gestureHudLabel = "Brightness ${(next * 100).toInt()}%"
                                            }
                                        }
                                        2 -> {
                                            audioManager?.let { am ->
                                                val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                                val curV = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                                                val deltaSteps = (-dragAmount.y / (viewportH * 0.08f)).toInt()
                                                if (deltaSteps != 0) {
                                                    val nextV = (curV + deltaSteps).coerceIn(0, maxV)
                                                    am.setStreamVolume(AudioManager.STREAM_MUSIC, nextV, 0)
                                                    gestureHudLabel = "Volume ${(nextV * 100) / maxV}%"
                                                }
                                            }
                                        }
                                        3 -> {
                                            accumulatedSeekMs += (dragAmount.x * 65f).toLong()
                                            val sec = accumulatedSeekMs / 1000L
                                            gestureHudLabel = if (sec >= 0) "+${sec}s" else "${sec}s"
                                        }
                                        4 -> {
                                            accumulatedDownY += dragAmount.y
                                            if (accumulatedDownY > 70f) {
                                                gestureHudLabel = "Release to Minimize ↓"
                                            }
                                        }
                                    }
                                },
                                onDragEnd = {
                                    if (dragMode == 3 && abs(accumulatedSeekMs) >= 1_000L) {
                                        onSeekBy(accumulatedSeekMs)
                                    } else if (dragMode == 4 && accumulatedDownY > 220f) {
                                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onBack()
                                    }
                                    dragMode = 0
                                    accumulatedSeekMs = 0L
                                    accumulatedDownY = 0f
                                }
                            )
                        }
                )

                // 5. Floating Emoji Reactions (Watch Party)
                if (floatingReactions.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        floatingReactions.takeLast(4).forEach { reaction ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.Black.copy(alpha = 0.65f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(reaction.emoji, style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        reaction.senderName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFCCFFEE)
                                    )
                                }
                            }
                        }
                    }
                }

                // 6. Stats for Nerds Monospace Telemetry
                if (showStatsOverlay) {
                    val t = playerState.telemetry
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .statusBarsPadding()
                            .padding(start = 16.dp, top = 56.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                "KURO TELEMETRY • ${t.videoWidth}x${t.videoHeight} @ ${"%.1f".format(t.videoFps)}fps",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFCCFFEE)
                            )
                            Text(
                                "Video: ${t.videoCodec} • Audio: ${t.audioCodec}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                            Text(
                                "Bitrate: ${t.bitrateKbps} kbps • Buffer: ${t.bufferedPercent}% • Dropped: ${t.droppedFrames}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }

                // 7. Hold-2x / Gesture Center Feedback Pill
                val badgeText = when {
                    isHoldBoostActive -> "2.0x Speed »»"
                    gestureHudLabel != null -> gestureHudLabel
                    else -> null
                }
                if (badgeText != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.78f),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 18.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.FastForward, null, tint = Color(0xFFCCFFEE), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(badgeText, style = MaterialTheme.typography.labelLarge, color = Color(0xFFCCFFEE))
                        }
                    }
                }

                // 8. Buffering or Error Center Indicator
                if (playerState.isBuffering && playerState.errorMessage == null) {
                    CircularProgressIndicator(
                        color = Color(0xFFCCFFEE),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                playerState.errorMessage?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xEE181214),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Playback Interrupted", style = MaterialTheme.typography.titleMedium, color = Color(0xFFFFB4AB))
                            Text(err, style = MaterialTheme.typography.bodySmall, color = Color.White)
                            Button(onClick = onRetry) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry Stream")
                            }
                        }
                    }
                }

                // 9. Screen Lock Unlock Pill
                if (isScreenLocked && controlsVisible) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.76f),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 20.dp)
                            .clickable { isScreenLocked = false }
                            .testTag("unlock_screen_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = "Unlock controls", tint = Color(0xFFCCFFEE))
                            Spacer(Modifier.width(6.dp))
                            Text("Unlock", style = MaterialTheme.typography.labelLarge, color = Color(0xFFCCFFEE))
                        }
                    }
                }

                // 10a. MKV / AniSkip Smart OP/ED/Recap Auto-Skip Pill
                val skipCh = activeSkipChapter
                if (skipCh != null && !isScreenLocked && dismissedAutoSkipChapterStart != skipCh.startMs) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xEC091B18),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 18.dp, bottom = if (controlsVisible) 124.dp else 44.dp)
                            .testTag("auto_skip_chapter_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFCCFFEE),
                                modifier = Modifier.clickable { onSkipChapter(skipCh) }
                            ) {
                                Text(
                                    text = if (autoSkipOpEdEnabled) "Skip ${skipCh.type.badge} (${autoSkipCountdownSec}s)" else "Skip ${skipCh.type.badge}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFF04201A),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                            Text(
                                text = "Watch",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.8f),
                                modifier = Modifier
                                    .clickable { dismissedAutoSkipChapterStart = skipCh.startMs }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // 10b. Up-Next Auto-Queue Prompt (final 15s)
                val remainingMs = (playerState.durationMs - playerState.positionMs).coerceAtLeast(0L)
                if (upNextItem != null && playerState.durationMs > 30_000L && remainingMs in 1_000L..15_000L && !isScreenLocked) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xE60B1715),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 18.dp, bottom = 92.dp)
                            .clickable { onPlayUpNext(upNextItem) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.SkipNext, null, tint = Color(0xFFCCFFEE))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text("Up Next", style = MaterialTheme.typography.labelSmall, color = Color(0xFFCCFFEE))
                                Text(upNextItem.title, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
                            }
                        }
                    }
                }

                // 11. Compact Cinema HUD Overlay
                androidx.compose.animation.AnimatedVisibility(
                    visible = controlsVisible && !isScreenLocked,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.70f),
                                    0.24f to Color.Transparent,
                                    0.72f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.84f)
                                )
                            )
                    ) {
                        // Top Compact Bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .align(Alignment.TopCenter),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("player_back_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                            }
                            Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                                Text(
                                    text = playerState.title.ifBlank { "Kuro Theater" },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitleBadge = buildString {
                                    if (activeRoom != null) {
                                        append("Party ${activeRoom.roomCode}")
                                        if (ntpMetrics.calibrated) append(" • ±${ntpMetrics.rttMs / 2}ms NTP")
                                        append(" • ")
                                    }
                                    append("${aspectMode.shortBadge} • ${playerState.playbackSpeed}x")
                                    if (videoLutPreset != VideoLutPreset.ORIGINAL) append(" • ${videoLutPreset.label}")
                                    if (playerState.loopPointAMs != null) append(" • A-B")
                                }
                                Text(
                                    text = subtitleBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFCCFFEE),
                                    maxLines = 1
                                )
                            }
                            // Quick Aspect / Crop Cycle Pill
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .clickable {
                                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectAspectMode(aspectMode.next())
                                    }
                                    .testTag("player_aspect_cycle_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.AspectRatio, contentDescription = "Cycle crop", tint = Color(0xFFCCFFEE), modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(aspectMode.shortBadge, style = MaterialTheme.typography.labelSmall, color = Color.White)
                                }
                            }
                            IconButton(
                                onClick = onManualRotate,
                                modifier = Modifier.testTag("player_rotate_button")
                            ) {
                                Icon(Icons.Rounded.ScreenRotation, contentDescription = "Rotate screen", tint = Color.White)
                            }
                            IconButton(onClick = onEnterPip) {
                                Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Picture in picture", tint = Color.White)
                            }
                            IconButton(
                                onClick = { isScreenLocked = true },
                                modifier = Modifier.testTag("lock_screen_button")
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = "Lock controls", tint = Color.White)
                            }
                        }

                        // Center Compact Transport Controls
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onSeekBy(-10_000L) },
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.42f))
                            ) {
                                Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10s", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                            IconButton(
                                onClick = {
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onTogglePlayPause()
                                },
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFCCFFEE))
                                    .testTag("player_play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                                    tint = Color(0xFF04201A),
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            IconButton(
                                onClick = { onSeekBy(10_000L) },
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.42f))
                            ) {
                                Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10s", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }

                        // Bottom Scrubber & Compact Studio Action Row
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            // Smart +85s Anime OP/ED Skip pill
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${formatTimeCompact(if (isScrubbing) scrubPosMs else playerState.positionMs)} / ${formatTimeCompact(playerState.durationMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0xFFCCFFEE).copy(alpha = 0.18f),
                                    modifier = Modifier
                                        .clickable {
                                            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSeekBy(skipIntroSeconds * 1_000L)
                                            gestureHudLabel = "+${skipIntroSeconds}s Skip"
                                        }
                                        .testTag("player_skip_intro_button")
                                ) {
                                    Text(
                                        "+${skipIntroSeconds}s Skip",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFCCFFEE),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            // Live Scrub Filmstrip Preview Card
                            AnimatedVisibility(
                                visible = isScrubbing,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                val scrubChapter = chapters.firstOrNull { scrubPosMs in it.startMs..it.endMs }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xEA081412),
                                    modifier = Modifier.padding(bottom = 8.dp)
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(6.dp)
                                    ) {
                                        val bmp = scrubPreviewBitmap
                                        if (bmp != null) {
                                            Image(
                                                bitmap = bmp,
                                                contentDescription = "Scrub frame preview",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .width(152.dp)
                                                    .height(86.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                            Spacer(Modifier.height(4.dp))
                                        }
                                        Text(
                                            text = buildString {
                                                append(formatTimeCompact(scrubPosMs))
                                                if (scrubChapter != null) append(" • ${scrubChapter.title}")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFCCFFEE),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            val sliderMax = playerState.durationMs.coerceAtLeast(1L).toFloat()
                            val sliderVal = (if (isScrubbing) scrubPosMs else playerState.positionMs)
                                .coerceIn(0L, playerState.durationMs.coerceAtLeast(1L)).toFloat()

                            // Segmented Chapter Highlight Track (OP/ED/Recap in Mint & Amber)
                            if (chapters.isNotEmpty() && playerState.durationMs > 0L) {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .padding(horizontal = 8.dp)
                                ) {
                                    val dur = playerState.durationMs.toFloat().coerceAtLeast(1f)
                                    drawRect(Color.White.copy(alpha = 0.16f), size = size)
                                    chapters.forEach { ch ->
                                        val startX = (ch.startMs / dur).coerceIn(0f, 1f) * size.width
                                        val endX = (ch.endMs / dur).coerceIn(0f, 1f) * size.width
                                        val segColor = when (ch.type) {
                                            ChapterType.OPENING -> Color(0xFFCCFFEE)
                                            ChapterType.ENDING -> Color(0xFFFFD54F)
                                            ChapterType.RECAP -> Color(0xFF80DEEA)
                                            ChapterType.PREVIEW -> Color(0xFFA5D6A7)
                                            ChapterType.CHAPTER -> Color.White.copy(alpha = 0.25f)
                                        }
                                        drawRect(
                                            color = segColor,
                                            topLeft = Offset(startX, 0f),
                                            size = Size((endX - startX).coerceAtLeast(2f), size.height)
                                        )
                                    }
                                }
                            }

                            Slider(
                                value = sliderVal,
                                onValueChange = {
                                    isScrubbing = true
                                    scrubPosMs = it.toLong()
                                },
                                onValueChangeFinished = {
                                    onSeekTo(scrubPosMs)
                                    isScrubbing = false
                                },
                                valueRange = 0f..sliderMax,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color(0xFFCCFFEE),
                                    activeTrackColor = Color(0xFFCCFFEE),
                                    inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                                ),
                                modifier = Modifier.height(28.dp)
                            )

                            // Compact Bottom Action Pills
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CompactHudChip(
                                    icon = Icons.Rounded.Subtitles,
                                    label = "Subtitles",
                                    active = activePanel == PlayerPanelType.SUBTITLES,
                                    tag = "hud_subtitles_button",
                                    onClick = { activePanel = PlayerPanelType.SUBTITLES }
                                )
                                CompactHudChip(
                                    icon = Icons.Rounded.GraphicEq,
                                    label = "Audio",
                                    active = activePanel == PlayerPanelType.AUDIO,
                                    tag = "hud_audio_button",
                                    onClick = { activePanel = PlayerPanelType.AUDIO }
                                )
                                CompactHudChip(
                                    icon = Icons.Rounded.Tune,
                                    label = "Tools",
                                    active = activePanel == PlayerPanelType.VIDEO,
                                    tag = "hud_tools_button",
                                    onClick = { activePanel = PlayerPanelType.VIDEO }
                                )
                                if (activeRoom != null) {
                                    CompactHudChip(
                                        icon = Icons.AutoMirrored.Rounded.Chat,
                                        label = "Party (${chatMessages.size})",
                                        active = activePanel == PlayerPanelType.CHAT,
                                        tag = "hud_chat_button",
                                        onClick = { activePanel = PlayerPanelType.CHAT }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ─── Landscape Full-Height Side Inspector Panel ───
            if (isLandscape && activePanel != null) {
                PlayerInspectorHost(
                    activePanel = activePanel,
                    isLandscape = true,
                    onDismiss = { activePanel = null }
                ) {
                    InspectorSwitchContent(
                        panel = activePanel!!,
                        playerState = playerState,
                        subtitleStyle = subtitleStyle,
                        danmakuConfig = danmakuConfig,
                        audioDsp = audioDsp,
                        lrcLines = lrcLines,
                        videoLutPreset = videoLutPreset,
                        chapters = chapters,
                        autoSkipOpEdEnabled = autoSkipOpEdEnabled,
                        ntpMetrics = ntpMetrics,
                        roomQueue = roomQueue,
                        currentUserId = currentUserId,
                        externalSubtitleTrack = externalSubtitleTrack,
                        secondarySubtitleTrack = secondarySubtitleTrack,
                        aspectMode = aspectMode,
                        colorGrade = colorGrade,
                        autoRotateVideo = autoRotateVideo,
                        showStatsOverlay = showStatsOverlay,
                        bookmarks = bookmarks,
                        chatMessages = chatMessages,
                        isRoomHost = isRoomHost,
                        onToggleSubtitles = onToggleSubtitles,
                        onSelectEmbeddedSubtitle = onSelectEmbeddedSubtitle,
                        onPickPrimaryExternal = { primarySubPicker.launch(arrayOf("*/*")) },
                        onClearPrimaryExternal = onClearPrimarySubtitle,
                        onPickSecondaryExternal = { secondarySubPicker.launch(arrayOf("*/*")) },
                        onClearSecondaryExternal = onClearSecondarySubtitle,
                        onUpdateSubtitleStyle = onUpdateSubtitleStyle,
                        onUpdateDanmakuConfig = onUpdateDanmakuConfig,
                        onSendDanmaku = onSendDanmaku,
                        onAutoSyncSubtitle = onAutoSyncSubtitle,
                        onSelectAudioTrack = onSelectAudioTrack,
                        onSelectEqPreset = onSelectEqPreset,
                        onSetVolumeBoost = onSetVolumeBoost,
                        onSetAudioDelay = onSetAudioDelay,
                        onUpdateAudioDsp = onUpdateAudioDsp,
                        onPickLrcFile = { lrcPicker.launch(arrayOf("*/*")) },
                        onClearLrc = onClearLrc,
                        onStartSleepTimer = onStartSleepTimer,
                        onSelectTranscode = onSelectTranscode,
                        onSelectAspectMode = onSelectAspectMode,
                        onSetSpeed = onSetSpeed,
                        onToggleAutoRotate = onToggleAutoRotate,
                        onManualRotate = onManualRotate,
                        onToggleAutoSkipOpEd = onToggleAutoSkipOpEd,
                        onSetLoopA = onSetLoopA,
                        onSetLoopB = onSetLoopB,
                        onClearLoop = onClearLoop,
                        onStepFrame = onStepFrame,
                        onCaptureSnapshot = {
                            captureCleanVideoSnapshot(context, playerViewRef, playerState.title) { msg ->
                                onSnapshotSaved(msg)
                            }
                        },
                        onAddBookmark = onAddBookmark,
                        onSeekTo = onSeekTo,
                        onUpdateColorGrade = onUpdateColorGrade,
                        onSelectVideoLut = onSelectVideoLut,
                        onToggleStats = { showStatsOverlay = it },
                        onSendChatMessage = onSendChatMessage,
                        onSendReaction = onSendReaction,
                        onForceSync = onForceSync,
                        onRecalibrateClock = onRecalibrateClock,
                        onToggleQueueVote = onToggleQueueVote,
                        onPlayQueueItem = onPlayQueueItem
                    )
                }
            }
        }

        // ─── Portrait Full-Opening Modal Sheet ───
        if (!isLandscape && activePanel != null) {
            PlayerInspectorHost(
                activePanel = activePanel,
                isLandscape = false,
                onDismiss = { activePanel = null }
            ) {
                InspectorSwitchContent(
                    panel = activePanel!!,
                    playerState = playerState,
                    subtitleStyle = subtitleStyle,
                    danmakuConfig = danmakuConfig,
                    audioDsp = audioDsp,
                    lrcLines = lrcLines,
                    videoLutPreset = videoLutPreset,
                    chapters = chapters,
                    autoSkipOpEdEnabled = autoSkipOpEdEnabled,
                    ntpMetrics = ntpMetrics,
                    roomQueue = roomQueue,
                    currentUserId = currentUserId,
                    externalSubtitleTrack = externalSubtitleTrack,
                    secondarySubtitleTrack = secondarySubtitleTrack,
                    aspectMode = aspectMode,
                    colorGrade = colorGrade,
                    autoRotateVideo = autoRotateVideo,
                    showStatsOverlay = showStatsOverlay,
                    bookmarks = bookmarks,
                    chatMessages = chatMessages,
                    isRoomHost = isRoomHost,
                    onToggleSubtitles = onToggleSubtitles,
                    onSelectEmbeddedSubtitle = onSelectEmbeddedSubtitle,
                    onPickPrimaryExternal = { primarySubPicker.launch(arrayOf("*/*")) },
                    onClearPrimaryExternal = onClearPrimarySubtitle,
                    onPickSecondaryExternal = { secondarySubPicker.launch(arrayOf("*/*")) },
                    onClearSecondaryExternal = onClearSecondarySubtitle,
                    onUpdateSubtitleStyle = onUpdateSubtitleStyle,
                    onUpdateDanmakuConfig = onUpdateDanmakuConfig,
                    onSendDanmaku = onSendDanmaku,
                    onAutoSyncSubtitle = onAutoSyncSubtitle,
                    onSelectAudioTrack = onSelectAudioTrack,
                    onSelectEqPreset = onSelectEqPreset,
                    onSetVolumeBoost = onSetVolumeBoost,
                    onSetAudioDelay = onSetAudioDelay,
                    onUpdateAudioDsp = onUpdateAudioDsp,
                    onPickLrcFile = { lrcPicker.launch(arrayOf("*/*")) },
                    onClearLrc = onClearLrc,
                    onStartSleepTimer = onStartSleepTimer,
                    onSelectTranscode = onSelectTranscode,
                    onSelectAspectMode = onSelectAspectMode,
                    onSetSpeed = onSetSpeed,
                    onToggleAutoRotate = onToggleAutoRotate,
                    onManualRotate = onManualRotate,
                    onToggleAutoSkipOpEd = onToggleAutoSkipOpEd,
                    onSetLoopA = onSetLoopA,
                    onSetLoopB = onSetLoopB,
                    onClearLoop = onClearLoop,
                    onStepFrame = onStepFrame,
                    onCaptureSnapshot = {
                        captureCleanVideoSnapshot(context, playerViewRef, playerState.title) { msg ->
                            onSnapshotSaved(msg)
                        }
                    },
                    onAddBookmark = onAddBookmark,
                    onSeekTo = onSeekTo,
                    onUpdateColorGrade = onUpdateColorGrade,
                    onSelectVideoLut = onSelectVideoLut,
                    onToggleStats = { showStatsOverlay = it },
                    onSendChatMessage = onSendChatMessage,
                    onSendReaction = onSendReaction,
                    onForceSync = onForceSync,
                    onRecalibrateClock = onRecalibrateClock,
                    onToggleQueueVote = onToggleQueueVote,
                    onPlayQueueItem = onPlayQueueItem
                )
            }
        }
    }
}

@Composable
private fun CompactHudChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) Color(0xFFCCFFEE) else Color.White.copy(alpha = 0.10f),
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (active) Color(0xFF04201A) else Color.White,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) Color(0xFF04201A) else Color.White
            )
        }
    }
}

@Composable
private fun InspectorSwitchContent(
    panel: PlayerPanelType,
    playerState: PlayerUiSnapshot,
    subtitleStyle: SubtitleStyleConfig,
    danmakuConfig: DanmakuConfig,
    audioDsp: AudioDspConfig,
    lrcLines: List<LrcLine>,
    videoLutPreset: VideoLutPreset,
    chapters: List<MediaChapter>,
    autoSkipOpEdEnabled: Boolean,
    ntpMetrics: NtpSyncMetrics,
    roomQueue: List<WatchPartyQueueItem>,
    currentUserId: String,
    externalSubtitleTrack: LoadedSubtitleTrack?,
    secondarySubtitleTrack: LoadedSubtitleTrack?,
    aspectMode: VideoAspectMode,
    colorGrade: VideoColorGrade,
    autoRotateVideo: Boolean,
    showStatsOverlay: Boolean,
    bookmarks: List<MediaBookmark>,
    chatMessages: List<DecryptedChatMessage>,
    isRoomHost: Boolean,
    onToggleSubtitles: (Boolean) -> Unit,
    onSelectEmbeddedSubtitle: (Int, Int) -> Unit,
    onPickPrimaryExternal: () -> Unit,
    onClearPrimaryExternal: () -> Unit,
    onPickSecondaryExternal: () -> Unit,
    onClearSecondaryExternal: () -> Unit,
    onUpdateSubtitleStyle: (SubtitleStyleConfig) -> Unit,
    onUpdateDanmakuConfig: (DanmakuConfig) -> Unit,
    onSendDanmaku: (String, Long, DanmakuMode) -> Unit,
    onAutoSyncSubtitle: () -> Unit,
    onSelectAudioTrack: (Int, Int) -> Unit,
    onSelectEqPreset: (AudioEqPreset) -> Unit,
    onSetVolumeBoost: (Int) -> Unit,
    onSetAudioDelay: (Long) -> Unit,
    onUpdateAudioDsp: (AudioDspConfig) -> Unit,
    onPickLrcFile: () -> Unit,
    onClearLrc: () -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onSelectTranscode: (TranscodeProfile) -> Unit,
    onSelectAspectMode: (VideoAspectMode) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onToggleAutoRotate: (Boolean) -> Unit,
    onManualRotate: () -> Unit,
    onToggleAutoSkipOpEd: (Boolean) -> Unit,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onClearLoop: () -> Unit,
    onStepFrame: (Boolean) -> Unit,
    onCaptureSnapshot: () -> Unit,
    onAddBookmark: (String) -> Unit,
    onSeekTo: (Long) -> Unit,
    onUpdateColorGrade: (VideoColorGrade) -> Unit,
    onSelectVideoLut: (VideoLutPreset) -> Unit,
    onToggleStats: (Boolean) -> Unit,
    onSendChatMessage: (String) -> Unit,
    onSendReaction: (String) -> Unit,
    onForceSync: () -> Unit,
    onRecalibrateClock: () -> Unit,
    onToggleQueueVote: (WatchPartyQueueItem) -> Unit,
    onPlayQueueItem: (WatchPartyQueueItem) -> Unit
) {
    when (panel) {
        PlayerPanelType.SUBTITLES -> SubtitleStudioPanelContent(
            playerState = playerState,
            styleConfig = subtitleStyle,
            danmakuConfig = danmakuConfig,
            externalTrack = externalSubtitleTrack,
            secondaryTrack = secondarySubtitleTrack,
            onToggleSubtitles = onToggleSubtitles,
            onSelectEmbeddedTrack = onSelectEmbeddedSubtitle,
            onPickPrimaryExternal = onPickPrimaryExternal,
            onClearPrimaryExternal = onClearPrimaryExternal,
            onPickSecondaryExternal = onPickSecondaryExternal,
            onClearSecondaryExternal = onClearSecondaryExternal,
            onUpdateStyle = onUpdateSubtitleStyle,
            onUpdateDanmakuConfig = onUpdateDanmakuConfig,
            onSendDanmaku = onSendDanmaku,
            onAutoSync = onAutoSyncSubtitle
        )
        PlayerPanelType.AUDIO -> AudioStudioPanelContent(
            playerState = playerState,
            audioDsp = audioDsp,
            lrcLines = lrcLines,
            onSelectAudioTrack = onSelectAudioTrack,
            onSelectEqPreset = onSelectEqPreset,
            onSetVolumeBoost = onSetVolumeBoost,
            onSetAudioDelay = onSetAudioDelay,
            onUpdateAudioDsp = onUpdateAudioDsp,
            onPickLrcFile = onPickLrcFile,
            onClearLrc = onClearLrc,
            onSeekTo = onSeekTo,
            onStartSleepTimer = onStartSleepTimer,
            onSelectTranscode = onSelectTranscode
        )
        PlayerPanelType.VIDEO -> VideoToolsPanelContent(
            playerState = playerState,
            aspectMode = aspectMode,
            colorGrade = colorGrade,
            videoLutPreset = videoLutPreset,
            chapters = chapters,
            autoSkipOpEdEnabled = autoSkipOpEdEnabled,
            autoRotateVideo = autoRotateVideo,
            showStatsOverlay = showStatsOverlay,
            bookmarks = bookmarks,
            onSelectAspectMode = onSelectAspectMode,
            onSetSpeed = onSetSpeed,
            onToggleAutoRotate = onToggleAutoRotate,
            onManualRotate = onManualRotate,
            onToggleAutoSkipOpEd = onToggleAutoSkipOpEd,
            onSetLoopA = onSetLoopA,
            onSetLoopB = onSetLoopB,
            onClearLoop = onClearLoop,
            onStepFrame = onStepFrame,
            onCaptureSnapshot = onCaptureSnapshot,
            onAddBookmark = onAddBookmark,
            onSeekToBookmark = onSeekTo,
            onUpdateColorGrade = onUpdateColorGrade,
            onSelectVideoLut = onSelectVideoLut,
            onToggleStats = onToggleStats
        )
        PlayerPanelType.CHAT -> WatchPartyChatPanelContent(
            messages = chatMessages,
            ntpMetrics = ntpMetrics,
            roomQueue = roomQueue,
            currentUserId = currentUserId,
            isHost = isRoomHost,
            onSendMessage = onSendChatMessage,
            onSendReaction = onSendReaction,
            onForceSync = onForceSync,
            onRecalibrateClock = onRecalibrateClock,
            onToggleQueueVote = onToggleQueueVote,
            onPlayQueueItem = onPlayQueueItem
        )
    }
}

private fun captureCleanVideoSnapshot(
    context: Context,
    playerView: PlayerView?,
    title: String,
    onResult: (String) -> Unit
) {
    val surfaceView = playerView?.videoSurfaceView
    val bitmap: Bitmap? = when (surfaceView) {
        is TextureView -> surfaceView.bitmap
        else -> null
    }
    if (bitmap == null) {
        onResult("Snapshot unavailable for DRM or non-texture surface")
        return
    }
    runCatching {
        val safeName = title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(28).ifBlank { "KuroFrame" }
        val fileName = "${safeName}_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Kuro")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not allocate MediaStore image")
        context.contentResolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        onResult("Saved frame snapshot to Pictures/Kuro/$fileName")
    }.onFailure { err ->
        onResult("Snapshot failed: ${err.localizedMessage ?: "error"}")
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
