package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HeadsetOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.LibraryItem
import com.example.data.model.ParticipantMatchStatus
import com.example.data.model.UiState
import com.example.data.model.VoiceParticipant
import com.example.data.model.WatchRoom
import com.example.data.model.WatchRoomMediaSource
import com.example.data.model.WatchRoomMode
import com.example.ui.components.AudioSpectrumBars
import com.example.ui.components.DirectPlaybackSyncCard
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassTagPill
import com.example.ui.components.R2UploadProgressCard
import com.example.viewmodel.KuroViewModel
import kotlinx.coroutines.delay

@Composable
fun WatchPartyScreen(
    viewModel: KuroViewModel,
    onOpenFullscreenPlayer: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val activeRoom by viewModel.activeRoom.collectAsStateWithLifecycle()
    val myRoomsState by viewModel.myRoomsState.collectAsStateWithLifecycle()
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val voiceParticipants by viewModel.voiceParticipants.collectAsStateWithLifecycle()
    val roomParticipants by viewModel.roomParticipants.collectAsStateWithLifecycle()
    val localDirectFingerprint by viewModel.localDirectFingerprint.collectAsStateWithLifecycle()
    val localMatchEvaluation by viewModel.localMatchEvaluation.collectAsStateWithLifecycle()
    val isFingerprintingLocalFile by viewModel.isFingerprintingLocalFile.collectAsStateWithLifecycle()
    val syncHealthStatus by viewModel.syncHealthStatus.collectAsStateWithLifecycle()
    val syncDriftMs by viewModel.syncDriftMs.collectAsStateWithLifecycle()
    val playerSnap by viewModel.playerState.collectAsStateWithLifecycle()
    val r2UploadState by viewModel.r2UploadState.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()

    val isInVoice by viewModel.voiceController.isInVoice.collectAsStateWithLifecycle()
    val isMuted by viewModel.voiceController.isMuted.collectAsStateWithLifecycle()
    val isDeafened by viewModel.voiceController.isDeafened.collectAsStateWithLifecycle()

    var roomTitleInput by remember { mutableStateOf("") }
    var selectedMode by remember { mutableStateOf(WatchRoomMode.CINEMA) }
    var joinCodeInput by remember { mutableStateOf("") }
    var passphraseInput by remember { mutableStateOf("") }
    var chatDraft by remember { mutableStateOf("") }
    var copiedRoomCode by remember { mutableStateOf(false) }

    LaunchedEffect(copiedRoomCode) {
        if (copiedRoomCode) {
            delay(1800L)
            copiedRoomCode = false
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.joinVoiceChannel(hasMicPermission = granted)
    }

    val localVideoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.startLocalVideoUploadToRoom(uri)
        }
    }

    val directSyncFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.selectLocalFileForDirectSync(uri)
        }
    }

    val libraryItems = (libraryState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Watch Parties & Voice",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Real-time Cinema sync, Collaborative Listening Rooms, E2EE Chat & Voice",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (activeRoom != null) {
            val room = activeRoom!!
            val isListeningRoom = room.mode == WatchRoomMode.LISTENING.name

            // Active Room Stage Card
            item {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(30.dp),
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    GlassTagPill("CODE: ${room.roomCode}")
                                    IconButton(
                                        onClick = {
                                            clipboardManager.setText(AnnotatedString(room.roomCode))
                                            copiedRoomCode = true
                                        },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                                            .testTag("copy_room_code_button")
                                    ) {
                                        Icon(
                                            imageVector = if (copiedRoomCode) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy invite code",
                                            tint = if (copiedRoomCode) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    val sourceBadge = when (WatchRoomMediaSource.fromRaw(room.mediaSourceType)) {
                                        WatchRoomMediaSource.LOCAL_DIRECT_SYNC -> "DIRECT SYNC"
                                        WatchRoomMediaSource.R2_SHARED -> "R2 STREAM"
                                        WatchRoomMediaSource.DIRECT -> if (isListeningRoom) "LISTENING" else "CINEMA"
                                    }
                                    GlassTagPill(
                                        text = sourceBadge,
                                        accent = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = room.title,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${room.memberUids.size} synced • Host: ${room.hostName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (room.hostUid == viewModel.currentUserId) {
                                OutlinedButton(
                                    onClick = { viewModel.endActiveRoom() },
                                    shape = RoundedCornerShape(18.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                ) {
                                    Text("End")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { viewModel.closeActiveRoomView() },
                                    shape = RoundedCornerShape(18.dp)
                                ) {
                                    Text("Leave")
                                }
                            }
                        }

                        // Listening Room Audio-Reactive Art Stage OR Cinema Launch Bar
                        if (isListeningRoom) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(176.dp)
                                    .clip(RoundedCornerShape(24.dp))
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_listening_ambient_1796359465052),
                                    contentDescription = "Collaborative Listening Room",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                                            )
                                        )
                                )
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = room.mediaTitle.ifBlank { "Pick a track below to listen together" },
                                            style = MaterialTheme.typography.titleMedium,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatTimestamp(playerSnap.positionMs)} / ${formatTimestamp(playerSnap.durationMs)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White.copy(alpha = 0.78f)
                                        )
                                    }
                                    AudioSpectrumBars(
                                        energy = if (playerSnap.isPlaying) playerSnap.audioEnergy else 0.18f,
                                        barCount = 7
                                    )
                                }
                            }
                        }

                        // Synchronized Playback Controls
                        val isDirectSyncWaiting =
                            WatchRoomMediaSource.fromRaw(room.mediaSourceType) == WatchRoomMediaSource.LOCAL_DIRECT_SYNC &&
                                localMatchEvaluation?.status != ParticipantMatchStatus.READY
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    val nextPlay = !playerSnap.isPlaying
                                    viewModel.playerController.setPlaying(nextPlay)
                                    viewModel.broadcastRoomPlayback(nextPlay, playerSnap.positionMs, force = true)
                                },
                                enabled = !isDirectSyncWaiting,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("party_sync_play_button")
                            ) {
                                Icon(
                                    imageVector = if (playerSnap.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    when {
                                        isDirectSyncWaiting -> "Match File First"
                                        playerSnap.isPlaying -> "Pause All"
                                        else -> "Play All"
                                    }
                                )
                            }

                            if (!isListeningRoom) {
                                OutlinedButton(
                                    onClick = onOpenFullscreenPlayer,
                                    shape = RoundedCornerShape(22.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("party_open_cinema_button")
                                ) {
                                    Icon(Icons.Rounded.Movie, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Fullscreen")
                                }
                            }
                        }

                        if (libraryItems.isNotEmpty()) {
                            Text(
                                text = "Queue from Library",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(libraryItems.take(8), key = { it.id }) { item ->
                                    FilterChip(
                                        selected = room.mediaUrl == item.sourceUrl,
                                        onClick = { viewModel.loadMediaIntoActiveRoom(item) },
                                        label = { Text(item.title.take(22), maxLines = 1) },
                                        shape = RoundedCornerShape(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Direct Playback Synchronisation Panel (Local Matched Video — Zero R2 Upload)
            item {
                DirectPlaybackSyncCard(
                    room = room,
                    currentUserId = viewModel.currentUserId,
                    isHost = room.hostUid == viewModel.currentUserId,
                    participants = roomParticipants,
                    localFingerprint = localDirectFingerprint,
                    matchEvaluation = localMatchEvaluation,
                    isFingerprinting = isFingerprintingLocalFile,
                    syncHealth = syncHealthStatus,
                    driftMs = syncDriftMs,
                    onSelectLocalFile = {
                        directSyncFilePickerLauncher.launch(
                            arrayOf("video/*", "audio/*", "application/octet-stream")
                        )
                    },
                    onStartSyncedPlayback = { viewModel.startDirectSyncedPlayback() },
                    onFallbackToR2Upload = {
                        localVideoPickerLauncher.launch(
                            arrayOf("video/*", "audio/*", "application/octet-stream")
                        )
                    },
                    onTransferHost = { participant -> viewModel.transferHostTo(participant) }
                )
            }

            // Direct-to-Cloudflare-R2 Shared Watch-Party Media Panel
            item {
                R2UploadProgressCard(
                    room = room,
                    uploadState = r2UploadState,
                    isHost = room.hostUid == viewModel.currentUserId,
                    workerConfigured = prefs.serverConfig.r2WorkerBaseUrl.isNotBlank(),
                    onPickLocalVideo = {
                        localVideoPickerLauncher.launch(
                            arrayOf("video/*", "audio/*", "application/octet-stream")
                        )
                    },
                    onPauseUpload = { viewModel.pauseRoomR2Upload() },
                    onResumeUpload = { viewModel.resumeRoomR2Upload() },
                    onCancelUpload = { viewModel.cancelRoomR2Upload() },
                    onDeleteR2Media = { viewModel.deleteRoomR2Media() }
                )
            }

            // Discord-like Voice Channel Panel
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text("Voice Channel", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        text = "${voiceParticipants.size} active • WebRTC Signaling",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (!isInVoice) {
                                Button(
                                    onClick = {
                                        val hasPerm = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (hasPerm) {
                                            viewModel.joinVoiceChannel(true)
                                        } else {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.testTag("join_voice_button")
                                ) {
                                    Text("Join Voice")
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    IconButton(
                                        onClick = { viewModel.toggleVoiceMute() },
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(
                                                if (isMuted) MaterialTheme.colorScheme.error.copy(alpha = 0.25f)
                                                else MaterialTheme.colorScheme.surfaceVariant
                                            )
                                    ) {
                                        Icon(
                                            imageVector = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                            contentDescription = if (isMuted) "Unmute" else "Mute",
                                            tint = if (isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.toggleVoiceDeafen() },
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(
                                                if (isDeafened) MaterialTheme.colorScheme.error.copy(alpha = 0.25f)
                                                else MaterialTheme.colorScheme.surfaceVariant
                                            )
                                    ) {
                                        Icon(
                                            imageVector = if (isDeafened) Icons.Rounded.HeadsetOff else Icons.Rounded.Headphones,
                                            contentDescription = if (isDeafened) "Undeafen" else "Deafen"
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.leaveVoiceChannel() },
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.error)
                                    ) {
                                        Icon(
                                            Icons.Rounded.CallEnd,
                                            contentDescription = "Leave Voice",
                                            tint = Color.White
                                        )
                                    }
                                }
                            }
                        }

                        if (voiceParticipants.isEmpty()) {
                            Text(
                                text = "Tap Join Voice to open a live low-latency voice lounge while watching together.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(voiceParticipants, key = { it.userId }) { p ->
                                    VoiceAvatarBadge(participant = p)
                                }
                            }
                        }
                    }
                }
            }

            // End-to-End Encrypted Chat Panel
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("E2E Encrypted Chat", style = MaterialTheme.typography.titleLarge)
                            }
                            GlassTagPill("AES-256-GCM")
                        }

                        if (chatMessages.isEmpty()) {
                            Text(
                                text = "Messages are encrypted on-device before syncing. Only members with this room key can read them.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                chatMessages.takeLast(12).forEach { msg ->
                                    val isMe = msg.senderUid == viewModel.currentUserId
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(
                                                if (isMe) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                            )
                                            .padding(12.dp)
                                    ) {
                                        Text(
                                            text = msg.senderName,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                                        )
                                        Text(
                                            text = msg.plaintext,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = chatDraft,
                                onValueChange = { chatDraft = it },
                                placeholder = { Text("Send E2EE message…") },
                                singleLine = true,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("party_chat_input")
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(
                                onClick = {
                                    if (chatDraft.isNotBlank()) {
                                        viewModel.sendE2eeChatMessage(chatDraft)
                                        chatDraft = ""
                                    }
                                },
                                modifier = Modifier
                                    .testTag("party_chat_send_button")
                                    .size(48.dp)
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
        } else {
            // Create Party / Listening Room Card
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Host a Synced Session", style = MaterialTheme.typography.titleLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WatchRoomMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = selectedMode == mode,
                                    onClick = { selectedMode = mode },
                                    label = { Text(mode.label) },
                                    shape = RoundedCornerShape(18.dp)
                                )
                            }
                        }
                        OutlinedTextField(
                            value = roomTitleInput,
                            onValueChange = { roomTitleInput = it },
                            label = { Text("Room Name") },
                            placeholder = { Text("Frieren Episode 1 Watch Party") },
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("create_room_title_input")
                        )
                        OutlinedTextField(
                            value = passphraseInput,
                            onValueChange = { passphraseInput = it },
                            label = { Text("E2EE Chat Secret Passphrase (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                viewModel.createWatchRoom(
                                    title = roomTitleInput,
                                    mode = selectedMode,
                                    mediaItem = libraryItems.firstOrNull(),
                                    passphrase = passphraseInput
                                )
                            },
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("create_room_button")
                        ) {
                            Icon(
                                imageVector = if (selectedMode == WatchRoomMode.CINEMA) Icons.Rounded.Movie else Icons.Rounded.Headphones,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Create ${selectedMode.label}")
                        }
                    }
                }
            }

            // Join Existing Room by Invite Code + Display Name
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    var nameInput by remember(prefs.displayName) {
                        mutableStateOf(viewModel.currentDisplayName())
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Join via Invite Code", style = MaterialTheme.typography.titleLarge)
                            if (viewModel.isGuestSession) {
                                GlassTagPill("GUEST MODE", accent = MaterialTheme.colorScheme.secondary)
                            }
                        }
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it.take(36) },
                            label = { Text("Your Display Name in Room") },
                            placeholder = { Text("e.g. Akira") },
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("party_display_name_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = joinCodeInput,
                                onValueChange = { joinCodeInput = it.uppercase().take(12) },
                                label = { Text("6-Char Code") },
                                placeholder = { Text("KURO99") },
                                singleLine = true,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("join_room_code_input")
                            )
                            Button(
                                onClick = {
                                    if (nameInput.isNotBlank() && nameInput.trim() != prefs.displayName) {
                                        viewModel.updateDisplayName(nameInput.trim())
                                    }
                                    viewModel.joinWatchRoom(joinCodeInput, passphraseInput)
                                },
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("join_room_button")
                            ) {
                                Icon(Icons.Rounded.GroupAdd, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Join")
                            }
                        }
                    }
                }
            }

            // Active Rooms List
            val rooms = (myRoomsState as? UiState.Success)?.data.orEmpty()
            if (rooms.isNotEmpty()) {
                item {
                    Text("Your Active Rooms", style = MaterialTheme.typography.titleLarge)
                }
                items(rooms, key = { it.roomCode }) { room: WatchRoom ->
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { viewModel.openExistingRoom(room, passphraseInput) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(room.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${WatchRoomMode.fromRaw(room.mode).label} • ${room.memberUids.size} members",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            GlassTagPill(room.roomCode)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceAvatarBadge(participant: VoiceParticipant) {
    val isSpeaking = !participant.muted && participant.speakingLevel > 0.12
    val ringColor by animateColorAsState(
        targetValue = if (isSpeaking) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
        label = "voice_ring_color"
    )
    val ringWidth by animateDpAsState(
        targetValue = if (isSpeaking) 3.dp else 1.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "voice_ring_width"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.width(72.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .border(BorderStroke(ringWidth, ringColor), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = participant.displayName.take(2).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            if (participant.muted) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.MicOff,
                        contentDescription = "Muted",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
        Text(
            text = participant.displayName,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
