package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.HeadsetOff
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.DiscoveredLanRoom
import com.example.data.model.LanServerStatus
import com.example.data.model.R2UploadPhase
import com.example.data.model.WatchRoomMode
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassTagPill
import com.example.ui.components.ReactionEmojis
import com.example.ui.components.kuroBounceClick
import com.example.viewmodel.KuroViewModel

@Composable
fun WatchPartyScreen(
    viewModel: KuroViewModel,
    onOpenFullscreenPlayer: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val activeRoom by viewModel.activeRoom.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val voiceParticipants by viewModel.voiceParticipants.collectAsStateWithLifecycle()
    val roomParticipants by viewModel.roomParticipants.collectAsStateWithLifecycle()
    val uploadState by viewModel.r2UploadState.collectAsStateWithLifecycle()
    val canResumeUpload by viewModel.canResumeDirectS3Upload.collectAsStateWithLifecycle()
    val storageProfiles by viewModel.storageProfiles.collectAsStateWithLifecycle()
    val voiceJoined by viewModel.voiceJoined.collectAsStateWithLifecycle()
    val voiceMuted by viewModel.voiceMuted.collectAsStateWithLifecycle()
    val voiceDeafened by viewModel.voiceDeafened.collectAsStateWithLifecycle()
    val directMatch by viewModel.directMatchEvaluation.collectAsStateWithLifecycle()
    val lanStatus by viewModel.lanServerStatus.collectAsStateWithLifecycle()
    val discoveredLanRooms by viewModel.discoveredLanRooms.collectAsStateWithLifecycle()
    val isLanScanning by viewModel.isLanScanning.collectAsStateWithLifecycle()
    val ntpMetrics by viewModel.ntpMetrics.collectAsStateWithLifecycle()
    val roomQueue by viewModel.roomQueue.collectAsStateWithLifecycle()

    var roomTitle by remember { mutableStateOf("") }
    var mediaUrl by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var joinCode by remember { mutableStateOf("") }
    var roomMode by remember { mutableStateOf(WatchRoomMode.CINEMA) }
    var selectedUploadProfile by remember(storageProfiles) {
        mutableStateOf(storageProfiles.firstOrNull { it.isDefault } ?: storageProfiles.firstOrNull())
    }
    var showQrInviteDialog by remember { mutableStateOf(false) }

    val cloudUploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.uploadWatchPartyVideo(uri, selectedUploadProfile)
        }
    }
    val localDirectPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.selectLocalVideoForDirectSync(uri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("watch_party_screen_root"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Watch Party",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        AnimatedContent(
            targetState = activeRoom,
            transitionSpec = {
                fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith
                    fadeOut(spring(stiffness = Spring.StiffnessMedium))
            },
            label = "watch_party_room_transition"
        ) { room ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (room == null) {
                    // Join Existing Room Card
                    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                        Text("Join with Room Code", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Joining as ${viewModel.activeDisplayLabel()} — zero sign-in required.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = joinCode,
                                onValueChange = { joinCode = it.uppercase().take(10) },
                                label = { Text("Room Code") },
                                placeholder = { Text("ABC123") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("join_room_code_input")
                            )
                            Button(
                                enabled = joinCode.trim().length >= 4,
                                onClick = { viewModel.joinWatchRoom(joinCode, passphrase) },
                                modifier = Modifier.testTag("join_room_button")
                            ) {
                                Text("Join")
                            }
                        }
                    }

                    // Create New Room Card
                    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                        Text("Host a New Party", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WatchRoomMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = roomMode == mode,
                                    onClick = { roomMode = mode },
                                    label = { Text(mode.label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = roomTitle,
                            onValueChange = { roomTitle = it },
                            label = { Text("Party Title") },
                            placeholder = { Text("Friday Anime Night") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("create_room_title_input")
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = mediaUrl,
                            onValueChange = { mediaUrl = it },
                            label = { Text("Optional Direct Stream URL (or upload after creating)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = { Text("Optional E2EE Chat Passphrase") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                viewModel.createWatchRoom(
                                    title = roomTitle,
                                    mode = roomMode,
                                    mediaUrl = mediaUrl,
                                    mediaTitle = roomTitle,
                                    coverUrl = "",
                                    passphrase = passphrase
                                )
                            },
                            modifier = Modifier.fillMaxWidth().testTag("create_room_button")
                        ) {
                            Icon(Icons.Rounded.Groups, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Start Watch Party", fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    val isHost = viewModel.isCurrentUserRoomHost(room)

                    // Active Room Header & NTP Clock Calibration Pill
                    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(room.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(
                                    "Code: ${room.roomCode} • Host: ${room.hostName} • ${room.memberUids.size} viewer(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row {
                                IconButton(onClick = {
                                    clipboard.setText(AnnotatedString(room.roomCode))
                                    viewModel.showToast("Copied room code ${room.roomCode}")
                                }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy room code")
                                }
                                IconButton(onClick = { showQrInviteDialog = true }, modifier = Modifier.testTag("show_qr_invite_button")) {
                                    Icon(Icons.Rounded.QrCode2, contentDescription = "Show QR invite", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = {
                                    val shareText = "Join my Kuro Watch Party!\nRoom Code: ${room.roomCode}\nTitle: ${room.title}"
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Share Kuro Party"))
                                }) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Share room invite")
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .kuroBounceClick(pressedScale = 0.94f) { viewModel.recalibrateRoomClock() }
                                    .testTag("ntp_calibrate_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Rounded.Timer, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = if (ntpMetrics.calibrated) {
                                            "NTP ±${ntpMetrics.rttMs / 2}ms • Offset ${ntpMetrics.offsetMs}ms"
                                        } else {
                                            "Tap to Calibrate NTP Clock"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onOpenFullscreenPlayer,
                                modifier = Modifier.weight(1.3f).testTag("open_party_player_button")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Theater", fontWeight = FontWeight.Bold)
                            }
                            if (isHost) {
                                OutlinedButton(
                                    onClick = { viewModel.syncCurrentPlaybackToRoom(forceBroadcast = true) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Sync, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Force Sync")
                                }
                            }
                            IconButton(
                                onClick = { if (isHost) viewModel.endWatchRoom() else viewModel.leaveWatchRoom() },
                                modifier = Modifier.testTag("leave_room_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = "Leave room", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    // Universal 3-Way Parallel Resumable Cloud Upload (Host) + Local Direct Sync (All)
                    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                        Text("Shared Media Source", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))

                        if (isHost) {
                            if (storageProfiles.isNotEmpty()) {
                                Text("Upload Target Bucket (3-Way Parallel Resumable)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    storageProfiles.forEach { sp ->
                                        FilterChip(
                                            selected = selectedUploadProfile?.id == sp.id,
                                            onClick = { selectedUploadProfile = sp },
                                            label = { Text("${sp.name} (${sp.providerType.shortBadge})") }
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = { cloudUploadPicker.launch(arrayOf("video/*", "audio/*")) },
                                modifier = Modifier.fillMaxWidth().testTag("party_cloud_upload_button")
                            ) {
                                Icon(Icons.Rounded.CloudUpload, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (selectedUploadProfile != null) "Upload via ${selectedUploadProfile!!.providerType.shortBadge} (Presigned)"
                                    else "Upload Video to Cloud Storage"
                                )
                            }
                        }

                        if (uploadState.phase != R2UploadPhase.IDLE) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "${uploadState.providerLabel}: ${uploadState.fileName} (${uploadState.phase.name} • ${uploadState.completedParts}/${uploadState.totalParts} parts)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { uploadState.progressFraction },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                            )
                            uploadState.errorMessage?.let { err ->
                                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                                if (uploadState.isActive) {
                                    OutlinedButton(
                                        onClick = { viewModel.pauseActiveS3Upload() },
                                        modifier = Modifier.testTag("pause_s3_upload_button")
                                    ) {
                                        Icon(Icons.Rounded.Pause, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Pause")
                                    }
                                    TextButton(onClick = { viewModel.cancelActiveUpload() }) { Text("Cancel") }
                                } else if (canResumeUpload) {
                                    Button(
                                        onClick = { viewModel.resumeDirectS3Upload() },
                                        modifier = Modifier.testTag("resume_s3_upload_button")
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Resume Upload")
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { localDirectPicker.launch(arrayOf("video/*", "audio/*")) },
                            modifier = Modifier.fillMaxWidth().testTag("party_local_direct_sync_button")
                        ) {
                            Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Or Select Matching Local File (${directMatch.status.label})")
                        }
                        if (roomParticipants.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            roomParticipants.forEach { p ->
                                Text(
                                    "• ${p.displayName}${if (p.isHost) " (Host)" else ""} — ${p.matchStatus}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Collaborative Episode Voting Queue
                    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                        Text("Collaborative Episode Voting Queue", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Everyone proposes cloud/HTTP links and votes on what plays next.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        var queueTitle by remember { mutableStateOf("") }
                        var queueUrl by remember { mutableStateOf("") }
                        OutlinedTextField(
                            value = queueTitle,
                            onValueChange = { queueTitle = it },
                            label = { Text("Episode Title") },
                            placeholder = { Text("Episode 02 — Next Arc") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("queue_title_input")
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = queueUrl,
                                onValueChange = { queueUrl = it },
                                label = { Text("Stream URL (https://…)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("queue_url_input")
                            )
                            Button(
                                enabled = queueTitle.isNotBlank() && queueUrl.isNotBlank(),
                                onClick = {
                                    viewModel.proposeQueueItem(queueTitle, queueUrl)
                                    queueTitle = ""
                                    queueUrl = ""
                                },
                                modifier = Modifier.testTag("queue_propose_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Propose episode", modifier = Modifier.size(18.dp))
                            }
                        }

                        if (roomQueue.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                roomQueue.forEach { item ->
                                    val voted = viewModel.currentUserId in item.voterUids
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("By ${item.proposedByName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        FilterChip(
                                            selected = voted,
                                            onClick = { viewModel.toggleQueueVote(item) },
                                            label = { Text("${item.voteCount}") },
                                            leadingIcon = { Icon(Icons.Rounded.ThumbUp, null, modifier = Modifier.size(15.dp)) }
                                        )
                                        if (isHost) {
                                            IconButton(onClick = { viewModel.playQueueItemAsHost(item) }) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play queued episode", tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                        IconButton(onClick = { viewModel.deleteQueueItem(item.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove from queue", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Live Voice Room Bar
                    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Party Voice (${voiceParticipants.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    if (voiceJoined) "Connected to room voice" else "Tap to join voice chat",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (voiceJoined) {
                                    IconButton(onClick = { viewModel.toggleVoiceMute() }) {
                                        Icon(if (voiceMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic, contentDescription = "Toggle mute")
                                    }
                                    IconButton(onClick = { viewModel.toggleVoiceDeafen() }) {
                                        Icon(if (voiceDeafened) Icons.Rounded.HeadsetOff else Icons.Rounded.Headset, contentDescription = "Toggle deafen")
                                    }
                                    OutlinedButton(onClick = { viewModel.leaveVoiceChannel() }) { Text("Leave") }
                                } else {
                                    Button(onClick = { viewModel.joinVoiceChannel() }) { Text("Join Voice") }
                                }
                            }
                        }
                    }

                    // E2EE Chat & Live Floating Emoji Reactions
                    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                        Text("Encrypted Party Chat & Reactions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            ReactionEmojis.forEach { emoji ->
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .kuroBounceClick(pressedScale = 0.86f) { viewModel.sendWatchPartyReaction(emoji) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(emoji, style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        if (chatMessages.isEmpty()) {
                            Text(
                                "No messages yet. All chat messages are AES-256-GCM encrypted before leaving your device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                chatMessages.takeLast(12).forEach { msg ->
                                    Column {
                                        Text(msg.senderName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                        Text(msg.plaintext, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        var draft by remember { mutableStateOf("") }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = draft,
                                onValueChange = { draft = it },
                                placeholder = { Text("Send encrypted message…") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("party_chat_input")
                            )
                            IconButton(
                                onClick = {
                                    if (draft.isNotBlank()) {
                                        viewModel.sendWatchPartyChatMessage(draft)
                                        draft = ""
                                    }
                                },
                                modifier = Modifier.testTag("party_chat_send_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }

        // Zero-Cloud LAN Wi-Fi Streaming & Web Companion Card (Always Available)
        LanWifiStudioCard(
            status = lanStatus,
            discoveredRooms = discoveredLanRooms,
            isScanning = isLanScanning,
            onStartHost = { viewModel.startLanHostingForActiveMedia() },
            onStopHost = { viewModel.stopLanHosting() },
            onCopyWebUrl = { url ->
                clipboard.setText(AnnotatedString(url))
                viewModel.showToast("Copied LAN Web Companion URL")
            },
            onScanRooms = { viewModel.scanLanRooms() },
            onJoinLanRoom = { lanRoom ->
                viewModel.joinLanRoom(lanRoom)
                onOpenFullscreenPlayer()
            }
        )

        Spacer(Modifier.height(130.dp))
    }

    // Visual Room Invite QR Card Dialog
    val room = activeRoom
    if (showQrInviteDialog && room != null) {
        AlertDialog(
            onDismissRequest = { showQrInviteDialog = false },
            title = { Text("Invite to ${room.title}") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    VisualInviteCodeMatrix(
                        seed = "KURO:${room.roomCode}",
                        modifier = Modifier.size(168.dp)
                    )
                    Text(
                        text = room.roomCode,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Share this code with friends to join directly from Kuro — no account needed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(room.roomCode))
                        viewModel.showToast("Room code ${room.roomCode} copied")
                        showQrInviteDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) { Text("Copy Code") }
            },
            dismissButton = {
                TextButton(onClick = { showQrInviteDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun LanWifiStudioCard(
    status: LanServerStatus,
    discoveredRooms: List<DiscoveredLanRoom>,
    isScanning: Boolean,
    onStartHost: () -> Unit,
    onStopHost: () -> Unit,
    onCopyWebUrl: (String) -> Unit,
    onScanRooms: () -> Unit,
    onJoinLanRoom: (DiscoveredLanRoom) -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("lan_wifi_studio_card"),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Router, null, tint = MaterialTheme.colorScheme.primary)
                Text("Zero-Cloud Wi-Fi LAN Theater", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            if (status.running) {
                GlassTagPill(text = "LIVE • ${status.connectedClients} peer")
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Stream local files directly over Wi-Fi with HTTP Range seeking + Mint Obsidian browser Web Companion — zero cloud upload required.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))

        if (status.running) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(status.activeTitle.ifBlank { "Hosting Active Media" }, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(status.webCompanionUrl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { onCopyWebUrl(status.webCompanionUrl) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy LAN URL")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onStopHost, modifier = Modifier.fillMaxWidth().testTag("lan_stop_host_button")) {
                Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Stop LAN Server")
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = onStartHost, modifier = Modifier.weight(1f).testTag("lan_start_host_button")) {
                    Icon(Icons.Rounded.Router, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Host Active")
                }
                OutlinedButton(onClick = onScanRooms, modifier = Modifier.weight(1f).testTag("lan_scan_rooms_button")) {
                    Icon(Icons.Rounded.Radar, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isScanning) "Scanning…" else "Scan Wi-Fi")
                }
            }
        }

        if (discoveredRooms.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("Nearby Kuro Wi-Fi Rooms", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                discoveredRooms.forEach { lan ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .kuroBounceClick(pressedScale = 0.97f) { onJoinLanRoom(lan) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(lan.roomTitle.ifBlank { lan.serviceName }, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                Text("${lan.hostName} • ${lan.hostIp}:${lan.port}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Join LAN room", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VisualInviteCodeMatrix(seed: String, modifier: Modifier = Modifier) {
    val modules = 21
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFFCCFFEE),
        border = BorderStroke(2.dp, Color(0xFF04201A)),
        modifier = modifier
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
            val cell = size.minDimension / modules
            val dark = Color(0xFF04201A)
            fun drawFinder(row: Int, col: Int) {
                for (r in 0..6) {
                    for (c in 0..6) {
                        val border = r == 0 || r == 6 || c == 0 || c == 6
                        val center = r in 2..4 && c in 2..4
                        if (border || center) {
                            drawRect(dark, Offset((col + c) * cell, (row + r) * cell), Size(cell, cell))
                        }
                    }
                }
            }
            drawFinder(0, 0)
            drawFinder(0, modules - 7)
            drawFinder(modules - 7, 0)

            var hash = seed.hashCode().toLong() * 2654435761L
            for (r in 0 until modules) {
                for (c in 0 until modules) {
                    val inFinder = (r < 8 && c < 8) || (r < 8 && c >= modules - 8) || (r >= modules - 8 && c < 8)
                    if (!inFinder) {
                        hash = hash xor (hash shl 13) xor (hash ushr 7) xor (r * 31L + c * 17L)
                        if ((hash and 1L) == 1L) {
                            drawRect(dark, Offset(c * cell, r * cell), Size(cell, cell))
                        }
                    }
                }
            }
        }
    }
}
