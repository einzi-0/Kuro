package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.model.SyncHealthStatus
import com.example.data.model.TranscodeProfile
import com.example.media.SubtitleEngine
import com.example.ui.components.AudioSpectrumBars
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassTagPill
import com.example.viewmodel.KuroViewModel
import kotlinx.coroutines.delay
import kotlin.math.abs

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    viewModel: KuroViewModel,
    isInPipMode: Boolean,
    onEnterPip: () -> Unit,
    onOpenCastSheet: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    val playerSnap by viewModel.playerState.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val loadedSubtitle by viewModel.loadedSubtitle.collectAsStateWithLifecycle()
    val activeRoom by viewModel.activeRoom.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val syncHealth by viewModel.syncHealthStatus.collectAsStateWithLifecycle()

    val exoPlayer = remember { viewModel.playerController.getOrCreatePlayer() }

    var controlsVisible by remember { mutableStateOf(true) }
    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var gestureHudIcon by remember { mutableStateOf(Icons.Rounded.Brightness6) }
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showAudioDecodeSheet by remember { mutableStateOf(false) }
    var showChatDrawer by remember { mutableStateOf(false) }
    var brightnessLevel by remember { mutableFloatStateOf(0.6f) }

    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.loadExternalSubtitleUri(uri)
    }

    BackHandler {
        viewModel.persistCurrentProgress()
        onBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.persistCurrentProgress()
        }
    }

    LaunchedEffect(gestureHudText) {
        if (gestureHudText != null) {
            delay(1100L)
            gestureHudText = null
        }
    }

    // Auto-hide controls cleanly while video is actively playing
    LaunchedEffect(controlsVisible, playerSnap.isPlaying, showSubtitleSheet, showAudioDecodeSheet, showChatDrawer) {
        if (controlsVisible && playerSnap.isPlaying && !showSubtitleSheet && !showAudioDecodeSheet && !showChatDrawer) {
            delay(4500L)
            controlsVisible = false
        }
    }

    // Single source of truth for subtitle rendering (prevents external + embedded duplication)
    val displayLines = remember(
        playerSnap.subtitlesEnabled,
        loadedSubtitle,
        playerSnap.embeddedSubtitleText,
        playerSnap.positionMs,
        prefs.subtitleStyle.syncOffsetMs
    ) {
        SubtitleEngine.resolveVisibleCues(
            subtitlesEnabled = playerSnap.subtitlesEnabled,
            externalTrack = loadedSubtitle,
            embeddedText = playerSnap.embeddedSubtitleText,
            positionMs = playerSnap.positionMs,
            syncOffsetMs = prefs.subtitleStyle.syncOffsetMs
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Hardware-Accelerated Media3 Video Surface (native SubtitleView disabled so Compose is the sole renderer)
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    subtitleView?.visibility = View.GONE
                    player = exoPlayer
                }
            },
            update = { view ->
                if (view.player != exoPlayer) view.player = exoPlayer
                if (view.subtitleView?.visibility != View.GONE) {
                    view.subtitleView?.visibility = View.GONE
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Gesture Surface: Left = Brightness, Right = Volume, Horizontal = Seek, Double-tap = +/-10s
        if (!isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                val isRight = offset.x > size.width / 2f
                                val delta = if (isRight) 10_000L else -10_000L
                                viewModel.playerController.seekBy(delta)
                                if (activeRoom != null) {
                                    viewModel.broadcastRoomPlayback(
                                        playerSnap.isPlaying,
                                        (playerSnap.positionMs + delta).coerceAtLeast(0L)
                                    )
                                }
                                gestureHudIcon = if (isRight) Icons.Rounded.FastForward else Icons.Rounded.FastRewind
                                gestureHudText = if (isRight) "+10s" else "-10s"
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        var dragMode = 0 // 0=none, 1=seek, 2=brightness, 3=volume
                        detectDragGestures(
                            onDragStart = { dragMode = 0 },
                            onDragEnd = {
                                if (dragMode == 1 && activeRoom != null) {
                                    viewModel.broadcastRoomPlayback(
                                        playerSnap.isPlaying,
                                        viewModel.playerState.value.positionMs
                                    )
                                }
                                dragMode = 0
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                if (dragMode == 0) {
                                    dragMode = if (abs(dragAmount.x) > abs(dragAmount.y)) {
                                        1
                                    } else if (change.position.x < size.width / 2f) {
                                        2
                                    } else {
                                        3
                                    }
                                }
                                when (dragMode) {
                                    1 -> {
                                        val seekDelta = (dragAmount.x * 160f).toLong()
                                        viewModel.playerController.seekBy(seekDelta)
                                        gestureHudIcon = if (seekDelta >= 0) Icons.Rounded.FastForward else Icons.Rounded.FastRewind
                                        gestureHudText = formatTimestamp(viewModel.playerState.value.positionMs)
                                    }
                                    2 -> {
                                        brightnessLevel = (brightnessLevel - dragAmount.y / 900f).coerceIn(0.05f, 1f)
                                        activity?.window?.let { win ->
                                            val lp = win.attributes
                                            lp.screenBrightness = brightnessLevel
                                            win.attributes = lp
                                        }
                                        gestureHudIcon = Icons.Rounded.Brightness6
                                        gestureHudText = "Brightness ${(brightnessLevel * 100).toInt()}%"
                                    }
                                    3 -> {
                                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                        if (abs(dragAmount.y) > 14f) {
                                            val step = if (dragAmount.y < 0) 1 else -1
                                            val next = (curVol + step).coerceIn(0, maxVol)
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                                            gestureHudIcon = Icons.AutoMirrored.Rounded.VolumeUp
                                            gestureHudText = "Volume ${(next * 100) / maxVol}%"
                                        }
                                    }
                                }
                            }
                        )
                    }
            )
        }

        // Single-Renderer Styled ASS / SRT / VTT Subtitle Overlay
        val style = prefs.subtitleStyle

        if (displayLines.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = if (isInPipMode) 8.dp else style.bottomPaddingDp.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                displayLines.forEach { cue ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = style.backgroundOpacity))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = cue.text,
                            textAlign = TextAlign.Center,
                            style = TextStyle(
                                color = cue.inlineColor ?: Color(style.textColorArgb),
                                fontSize = if (isInPipMode) 11.sp else style.fontSizeSp.sp,
                                fontWeight = if (cue.isBold || style.boldText) FontWeight.Bold else FontWeight.Medium,
                                fontStyle = if (cue.isItalic) FontStyle.Italic else FontStyle.Normal,
                                shadow = if (style.outlineEnabled) {
                                    Shadow(color = Color.Black, blurRadius = 6f)
                                } else null
                            )
                        )
                    }
                }
            }
        }

        // Gesture Feedback Glass Pill
        AnimatedVisibility(
            visible = gestureHudText != null && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            GlassCard(
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = gestureHudIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = gestureHudText.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                }
            }
        }

        // Buffering or Error Overlay
        if (playerSnap.isBuffering) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (playerSnap.errorMessage != null && !isInPipMode) {
            GlassCard(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Playback Notice",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = playerSnap.errorMessage!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { viewModel.playerController.retryPlayback() },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.testTag("player_retry_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry")
                        }
                        OutlinedButton(
                            onClick = { viewModel.playerController.clearError() },
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }

        // Glass Controls Overlay (Hidden in PiP)
        AnimatedVisibility(
            visible = controlsVisible && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.72f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.84f)
                            )
                        )
                    )
                    .safeDrawingPadding()
                    .padding(16.dp)
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            viewModel.persistCurrentProgress()
                            onBack()
                        },
                        modifier = Modifier
                            .testTag("player_back_button")
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playerSnap.title.ifBlank { "Kuro Player" },
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (playerSnap.isOfflineVault) {
                                GlassTagPill("AES-256 VAULT", accent = MaterialTheme.colorScheme.secondary)
                            }
                            if (playerSnap.isLocalDirectSync) {
                                GlassTagPill("DIRECT SYNC", accent = MaterialTheme.colorScheme.secondary)
                            }
                            if (activeRoom != null) {
                                GlassTagPill("PARTY ${activeRoom!!.roomCode}")
                                if (syncHealth != SyncHealthStatus.IDLE) {
                                    GlassTagPill(
                                        text = syncHealth.label.uppercase(),
                                        accent = if (syncHealth == SyncHealthStatus.IN_SYNC) {
                                            MaterialTheme.colorScheme.secondary
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        }
                                    )
                                }
                            }
                            GlassTagPill(
                                if (playerSnap.hardwareAccelEnabled) "HW DECODER" else "SW DECODER",
                                accent = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }

                    IconButton(
                        onClick = onOpenCastSheet,
                        modifier = Modifier.testTag("player_cast_button")
                    ) {
                        Icon(Icons.Rounded.Cast, contentDescription = "Cast", tint = Color.White)
                    }
                    IconButton(
                        onClick = onEnterPip,
                        modifier = Modifier.testTag("player_pip_button")
                    ) {
                        Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Picture in Picture", tint = Color.White)
                    }
                    IconButton(
                        onClick = { showChatDrawer = !showChatDrawer },
                        modifier = Modifier.testTag("player_chat_drawer_button")
                    ) {
                        Icon(Icons.Rounded.Forum, contentDescription = "Encrypted Party Chat", tint = Color.White)
                    }
                }

                // Center Transport Buttons
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            viewModel.playerController.seekBy(-10_000L)
                            if (activeRoom != null) {
                                viewModel.broadcastRoomPlayback(
                                    playerSnap.isPlaying,
                                    (playerSnap.positionMs - 10_000L).coerceAtLeast(0L)
                                )
                            }
                        },
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        Icon(Icons.Rounded.FastRewind, contentDescription = "Rewind 10s", tint = Color.White)
                    }

                    IconButton(
                        onClick = {
                            val nextPlaying = !playerSnap.isPlaying
                            viewModel.playerController.togglePlayPause()
                            if (activeRoom != null) {
                                viewModel.broadcastRoomPlayback(nextPlaying, playerSnap.positionMs)
                            }
                        },
                        modifier = Modifier
                            .testTag("player_play_pause_button")
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(
                            imageVector = if (playerSnap.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playerSnap.isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            viewModel.playerController.seekBy(10_000L)
                            if (activeRoom != null) {
                                viewModel.broadcastRoomPlayback(
                                    playerSnap.isPlaying,
                                    playerSnap.positionMs + 10_000L
                                )
                            }
                        },
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        Icon(Icons.Rounded.FastForward, contentDescription = "Forward 10s", tint = Color.White)
                    }
                }

                // Bottom Scrub Bar & Tool Pills
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatTimestamp(playerSnap.positionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                        AudioSpectrumBars(
                            energy = if (playerSnap.isPlaying) playerSnap.audioEnergy else 0.15f,
                            barCount = 9
                        )
                        Text(
                            text = formatTimestamp(playerSnap.durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }

                    val safeDuration = playerSnap.durationMs.coerceAtLeast(1L)
                    Slider(
                        value = (playerSnap.positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { frac ->
                            val targetMs = (frac * safeDuration).toLong()
                            viewModel.playerController.seekTo(targetMs)
                        },
                        onValueChangeFinished = {
                            if (activeRoom != null) {
                                viewModel.broadcastRoomPlayback(
                                    playerSnap.isPlaying,
                                    viewModel.playerState.value.positionMs
                                )
                            }
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        OutlinedButton(
                            onClick = { showSubtitleSheet = true },
                            shape = RoundedCornerShape(20.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                            modifier = Modifier.testTag("player_subtitles_button")
                        ) {
                            Icon(Icons.Rounded.Subtitles, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                when {
                                    !playerSnap.subtitlesEnabled -> "Subtitles Off"
                                    loadedSubtitle != null -> loadedSubtitle!!.format.label
                                    else -> "Subtitles"
                                }
                            )
                        }

                        OutlinedButton(
                            onClick = { showAudioDecodeSheet = true },
                            shape = RoundedCornerShape(20.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                            modifier = Modifier.testTag("player_audio_decode_button")
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("${playerSnap.playbackSpeed}x • ${playerSnap.transcodeProfile.badge}")
                        }
                    }
                }
            }
        }

        // Slide-in E2EE Chat Overlay Drawer inside Player
        AnimatedVisibility(
            visible = showChatDrawer && !isInPipMode,
            enter = slideInHorizontally { it },
            exit = slideOutHorizontally { it },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(320.dp)
        ) {
            InPlayerEncryptedChatDrawer(
                roomCode = activeRoom?.roomCode,
                messages = chatMessages,
                onSend = { viewModel.sendE2eeChatMessage(it) },
                onClose = { showChatDrawer = false }
            )
        }
    }

    // Subtitle Style, Track Picker & Auto-Sync Bottom Sheet
    if (showSubtitleSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSubtitleSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
        ) {
            val st = prefs.subtitleStyle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Subtitles • ASS / SRT / VTT",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Switch(
                        checked = playerSnap.subtitlesEnabled,
                        onCheckedChange = { viewModel.playerController.setSubtitlesEnabled(it) },
                        modifier = Modifier.testTag("subtitle_enabled_switch")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { subtitlePicker.launch(arrayOf("*/*")) },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Load External")
                    }
                    OutlinedButton(
                        onClick = { viewModel.autoSyncSubtitles() },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Auto-Sync")
                    }
                }

                if (loadedSubtitle != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassTagPill("${loadedSubtitle!!.name} (${loadedSubtitle!!.cues.size} cues)")
                        TextButton(onClick = { viewModel.clearSubtitleTrack() }) {
                            Text("Clear External", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                if (playerSnap.subtitleTracks.isNotEmpty()) {
                    Text(
                        text = "Embedded Subtitle Tracks",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(playerSnap.subtitleTracks) { track ->
                            FilterChip(
                                selected = track.selected && loadedSubtitle == null && playerSnap.subtitlesEnabled,
                                onClick = {
                                    viewModel.clearSubtitleTrack()
                                    viewModel.playerController.selectEmbeddedSubtitleTrack(
                                        track.groupIndex,
                                        track.trackIndex
                                    )
                                },
                                label = { Text(track.label, maxLines = 1) },
                                shape = RoundedCornerShape(16.dp)
                            )
                        }
                    }
                }

                Text("Font Size: ${st.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = st.fontSizeSp,
                    onValueChange = { viewModel.updateSubtitleStyle(st.copy(fontSizeSp = it)) },
                    valueRange = 12f..36f
                )

                Text("Backdrop Opacity: ${(st.backgroundOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = st.backgroundOpacity,
                    onValueChange = { viewModel.updateSubtitleStyle(st.copy(backgroundOpacity = it)) },
                    valueRange = 0f..0.9f
                )

                Text("Sync Offset: ${if (st.syncOffsetMs >= 0) "+${st.syncOffsetMs}" else "${st.syncOffsetMs}"} ms", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = st.syncOffsetMs.toFloat(),
                    onValueChange = { viewModel.updateSubtitleStyle(st.copy(syncOffsetMs = it.toLong())) },
                    valueRange = -5000f..5000f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Bold & Text Shadow Outline", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = st.boldText,
                        onCheckedChange = { viewModel.updateSubtitleStyle(st.copy(boldText = it, outlineEnabled = true)) }
                    )
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    // Decoding, Hardware Acceleration, Audio Tracks & High-Res Audio Transcoding Sheet
    if (showAudioDecodeSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAudioDecodeSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Decoder & Hi-Res Audio", style = MaterialTheme.typography.headlineMedium)

                if (playerSnap.audioTracks.isNotEmpty()) {
                    Text("Audio Tracks", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(playerSnap.audioTracks) { track ->
                            FilterChip(
                                selected = track.selected,
                                onClick = {
                                    viewModel.playerController.selectAudioTrack(
                                        track.groupIndex,
                                        track.trackIndex
                                    )
                                },
                                label = { Text(track.label, maxLines = 1) },
                                shape = RoundedCornerShape(16.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hardware Acceleration (MediaCodec)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Native GPU decoding for 10-bit HEVC & MKV",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.hardwareAcceleration,
                        onCheckedChange = { viewModel.setHardwareAcceleration(it) }
                    )
                }

                Text("Playback Speed", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                        FilterChip(
                            selected = abs(playerSnap.playbackSpeed - spd) < 0.05f,
                            onClick = {
                                viewModel.playerController.setPlaybackSpeed(spd)
                                if (activeRoom != null) {
                                    viewModel.broadcastRoomPlayback(playerSnap.isPlaying, playerSnap.positionMs, spd, force = true)
                                }
                            },
                            label = { Text("${spd}x") },
                            shape = RoundedCornerShape(16.dp)
                        )
                    }
                }

                Text("High-Res Audio / VPS Transcode Profile", style = MaterialTheme.typography.titleMedium)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TranscodeProfile.entries.forEach { prof ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(14.dp),
                            borderColor = if (prefs.transcodeProfile == prof) {
                                MaterialTheme.colorScheme.primary
                            } else MaterialTheme.colorScheme.outline,
                            onClick = { viewModel.setTranscodeProfile(prof) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(prof.label, style = MaterialTheme.typography.titleMedium)
                                }
                                GlassTagPill(prof.badge)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun InPlayerEncryptedChatDrawer(
    roomCode: String?,
    messages: List<com.example.data.model.DecryptedChatMessage>,
    onSend: (String) -> Unit,
    onClose: () -> Unit
) {
    var draft by remember { mutableStateOf("") }

    GlassCard(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(10.dp),
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (roomCode != null) "E2EE • $roomCode" else "Watch Party Chat",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close chat")
                }
            }

            if (roomCode == null) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Join or start a Watch Party from the Party tab to enable AES-256-GCM encrypted live chat.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                                .padding(10.dp)
                        ) {
                            Text(
                                text = msg.senderName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = msg.plaintext,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Encrypted message…") },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    IconButton(
                        onClick = {
                            if (draft.isNotBlank()) {
                                onSend(draft)
                                draft = ""
                            }
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send encrypted message",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}

fun formatTimestamp(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}
