package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Timer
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.DanmakuMode
import com.example.data.model.DecryptedChatMessage
import com.example.data.model.DiscoveredLanRoom
import com.example.data.model.LanServerStatus
import com.example.data.model.R2UploadPhase
import com.example.data.model.RoomParticipant
import com.example.data.model.WatchPartyQueueItem
import com.example.data.model.WatchRoomMode
import com.example.ui.components.HoldMenuAction
import com.example.ui.components.KuroBadge
import com.example.ui.components.KuroConfirmDialog
import com.example.ui.components.KuroDialog
import com.example.ui.components.KuroHoldContextMenuDialog
import com.example.ui.components.KuroLottieAccent
import com.example.ui.components.KuroLottieVisual
import com.example.ui.components.KuroQrCodeImage
import com.example.ui.components.KuroQrCodec
import com.example.ui.components.KuroQrScannerDialog
import com.example.ui.components.KuroSegmentedTabs
import com.example.ui.components.KuroSurfaceCard
import com.example.ui.components.ReactionEmojis
import com.example.ui.components.kuroBounceClick
import com.example.ui.components.kuroHorizontalSwipeStepper
import com.example.ui.theme.KuroMotion
import com.example.ui.theme.LocalBottomChromePadding
import com.example.viewmodel.KuroViewModel

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WatchPartyScreen(
    viewModel: KuroViewModel,
    onOpenFullscreenPlayer: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val activeRoom by viewModel.activeRoom.collectAsStateWithLifecycle()
    val roomPassphrase by viewModel.roomPassphrase.collectAsStateWithLifecycle()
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
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()

    var roomTitle by remember { mutableStateOf("") }
    var mediaUrl by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var joinCode by remember { mutableStateOf("") }
    var roomMode by remember { mutableStateOf(WatchRoomMode.CINEMA) }
    var selectedUploadProfile by remember(storageProfiles) {
        mutableStateOf(storageProfiles.firstOrNull { it.isDefault } ?: storageProfiles.firstOrNull())
    }
    var showQrInviteDialog by remember { mutableStateOf(false) }
    var showQrScannerDialog by remember { mutableStateOf(false) }
    var showConfirmLeaveRoom by remember { mutableStateOf(false) }
    var showConfirmCancelUpload by remember { mutableStateOf(false) }

    var holdQueueItem by remember { mutableStateOf<WatchPartyQueueItem?>(null) }
    var holdViewer by remember { mutableStateOf<RoomParticipant?>(null) }
    var holdChatMessage by remember { mutableStateOf<DecryptedChatMessage?>(null) }

    // Segmented views eliminate stacked vertical card walls
    var lobbySegment by remember { mutableIntStateOf(0) } // 0=Join, 1=Host, 2=LAN Wi-Fi
    var roomSegment by remember { mutableIntStateOf(0) }  // 0=Queue, 1=Viewers, 2=Media & LAN, 3=Chat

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

    val measuredChrome = LocalBottomChromePadding.current
    val bottomPadding = (if (measuredChrome > 0.dp) measuredChrome else 104.dp) + 32.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .kuroHorizontalSwipeStepper(
                enabled = prefs.swipeBetweenCategoriesEnabled,
                sensitivityMultiplier = prefs.swipeGestureSensitivity,
                onSwipeNext = {
                    if (activeRoom == null) {
                        if (lobbySegment < 2) lobbySegment++
                    } else {
                        if (roomSegment < 3) roomSegment++
                    }
                },
                onSwipePrev = {
                    if (activeRoom == null) {
                        if (lobbySegment > 0) lobbySegment--
                    } else {
                        if (roomSegment > 0) roomSegment--
                    }
                }
            )
            .testTag("watch_party_screen_root"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "header", contentType = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Watch Party",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Account-free synced cinema • ${viewModel.activeDisplayLabel()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                if (activeRoom != null) {
                    KuroLottieAccent(
                        visual = KuroLottieVisual.SYNC_PULSE,
                        size = 38.dp,
                        tint = scheme.primary
                    )
                } else {
                    IconButton(
                        onClick = { showQrScannerDialog = true },
                        modifier = Modifier.testTag("header_scan_qr_button")
                    ) {
                        Icon(
                            Icons.Rounded.QrCodeScanner,
                            contentDescription = "Scan Watch Party QR",
                            tint = scheme.primary
                        )
                    }
                }
            }
        }

        val room = activeRoom
        if (room == null) {
            item(key = "lobby_segments", contentType = "segments") {
                KuroSegmentedTabs(
                    labels = listOf("Join", "Host", "LAN Wi-Fi"),
                    selectedIndex = lobbySegment,
                    onSelect = { lobbySegment = it },
                    testTagPrefix = "party_lobby_tab"
                )
            }

            item(key = "lobby_body_$lobbySegment", contentType = "lobby_body") {
                AnimatedContent(
                    targetState = lobbySegment,
                    transitionSpec = {
                        fadeIn(KuroMotion.standardTween()) togetherWith fadeOut(KuroMotion.fastTween())
                    },
                    label = "lobby_segment_switch"
                ) { seg ->
                    when (seg) {
                        0 -> {
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Join with Room Code", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Enter a 6-character party code from any Android, Windows, or Linux Kuro host — zero sign-in required.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = joinCode,
                                        onValueChange = { joinCode = it.uppercase().take(10) },
                                        label = { Text("Room Code") },
                                        placeholder = { Text("ABC123") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("join_room_code_input")
                                    )
                                    Button(
                                        enabled = joinCode.trim().length >= 4,
                                        onClick = { viewModel.joinWatchRoom(joinCode, passphrase) },
                                        modifier = Modifier.testTag("join_room_button")
                                    ) {
                                        Text("Join", fontWeight = FontWeight.Bold)
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = passphrase,
                                    onValueChange = { passphrase = it },
                                    label = { Text("Optional E2EE Chat Passphrase") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = { showQrScannerDialog = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("scan_party_qr_button")
                                ) {
                                    Icon(Icons.Rounded.QrCodeScanner, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Scan QR Invite (Camera or Screenshot)", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        1 -> {
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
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
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("create_room_title_input")
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = mediaUrl,
                                    onValueChange = { mediaUrl = it },
                                    label = { Text("Optional Direct Stream URL") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = passphrase,
                                    onValueChange = { passphrase = it },
                                    label = { Text("Optional E2EE Chat Passphrase") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(14.dp))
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
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("create_room_button")
                                ) {
                                    Icon(Icons.Rounded.Groups, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Start Watch Party", fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        else -> {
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
                        }
                    }
                }
            }
        } else {
            val isHost = viewModel.isCurrentUserRoomHost(room)

            // Active Room Hero Summary Card
            item(key = "active_room_header", contentType = "room_header") {
                KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(room.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                "Code ${room.roomCode} • Host ${room.hostName} • ${room.memberUids.size} viewer(s)",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = scheme.primary
                            )
                        }
                        Row {
                            IconButton(onClick = {
                                clipboard.setText(AnnotatedString(room.roomCode))
                                viewModel.showToast("Copied room code ${room.roomCode}")
                            }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy room code")
                            }
                            IconButton(
                                onClick = { showQrInviteDialog = true },
                                modifier = Modifier.testTag("show_qr_invite_button")
                            ) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = "Show QR invite", tint = scheme.primary)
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

                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = CircleShape,
                        color = scheme.primaryContainer.copy(alpha = 0.72f),
                        modifier = Modifier
                            .kuroBounceClick(pressedScale = 0.94f) { viewModel.recalibrateRoomClock() }
                            .testTag("ntp_calibrate_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Timer, null, tint = scheme.primary, modifier = Modifier.size(14.dp))
                            Text(
                                text = if (ntpMetrics.calibrated) {
                                    "NTP ±${ntpMetrics.rttMs / 2}ms • Offset ${ntpMetrics.offsetMs}ms"
                                } else {
                                    "Tap to Calibrate NTP Clock"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = scheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onOpenFullscreenPlayer,
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("open_party_player_button")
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
                            onClick = {
                                if (prefs.confirmDestructiveActions) {
                                    showConfirmLeaveRoom = true
                                } else {
                                    if (isHost) viewModel.endWatchRoom() else viewModel.leaveWatchRoom()
                                }
                            },
                            modifier = Modifier.testTag("leave_room_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ExitToApp,
                                contentDescription = "Leave room",
                                tint = scheme.error
                            )
                        }
                    }
                }
            }

            item(key = "room_segments", contentType = "segments") {
                KuroSegmentedTabs(
                    labels = listOf(
                        "Queue (${roomQueue.size})",
                        "Viewers (${roomParticipants.size})",
                        "Media & LAN",
                        "Chat (${chatMessages.size})"
                    ),
                    selectedIndex = roomSegment,
                    onSelect = { roomSegment = it },
                    testTagPrefix = "party_room_tab"
                )
            }

            when (roomSegment) {
                0 -> {
                    item(key = "queue_propose_card", contentType = "queue_propose") {
                        KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Episode Voting Queue", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Propose cloud/HTTP links, vote on what plays next, or hold any item for quick actions.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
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
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("queue_title_input")
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = queueUrl,
                                    onValueChange = { queueUrl = it },
                                    label = { Text("Stream URL (https://…)") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("queue_url_input")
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
                        }
                    }

                    items(roomQueue, key = { "q_${it.id}" }, contentType = { "queue_item" }) { item ->
                        val voted = viewModel.currentUserId in item.voterUids
                        KuroSurfaceCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(14.dp),
                            onClick = { viewModel.toggleQueueVote(item) },
                            onLongClick = { holdQueueItem = item }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "By ${item.proposedByName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                                FilterChip(
                                    selected = voted,
                                    onClick = { viewModel.toggleQueueVote(item) },
                                    label = { Text("${item.voteCount}") },
                                    leadingIcon = { Icon(Icons.Rounded.ThumbUp, null, modifier = Modifier.size(15.dp)) }
                                )
                                if (isHost) {
                                    IconButton(onClick = { viewModel.playQueueItemAsHost(item) }) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play queued episode", tint = scheme.primary)
                                    }
                                }
                                IconButton(onClick = { viewModel.deleteQueueItem(item.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove from queue", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item(key = "viewers_header", contentType = "viewers_header") {
                        KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Room Viewers", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Live R2 profile avatars, sync drift & direct-file match status. Hold any viewer for options.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                                KuroBadge(text = "${roomParticipants.size} LIVE")
                            }
                            if (prefs.profile.avatarCloudUrl.isBlank()) {
                                Spacer(Modifier.height(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = scheme.primaryContainer.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Rounded.Person, null, tint = scheme.primary, modifier = Modifier.size(18.dp))
                                        Text(
                                            "Tip: Upload your Profile Icon to R2 in the More tab so everyone here sees your avatar!",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (roomParticipants.isEmpty()) {
                        item(key = "viewers_empty", contentType = "empty") {
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "Waiting for viewers to report presence…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(roomParticipants, key = { "viewer_${it.userId}" }, contentType = { "viewer_row" }) { p ->
                            val isSelf = p.userId == viewModel.currentUserId
                            KuroSurfaceCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("viewer_card_${p.userId}"),
                                contentPadding = PaddingValues(14.dp),
                                onLongClick = { holdViewer = p }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    ProfileAvatarBadge(
                                        avatarUri = p.avatarUrl,
                                        presetId = p.avatarPresetId,
                                        sizeDp = 48
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = p.displayName + if (isSelf) " (You)" else "",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (p.isHost) {
                                                KuroBadge(text = "HOST")
                                            }
                                            if (p.avatarUrl.startsWith("http", ignoreCase = true)) {
                                                KuroBadge(text = "R2")
                                            }
                                        }
                                        Text(
                                            text = "${p.syncStatus} • Drift ${p.driftMs}ms • ${p.matchStatus}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = scheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    item(key = "shared_media_card", contentType = "media_sync") {
                        KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Shared Media Source", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))

                            if (isHost) {
                                if (storageProfiles.isNotEmpty()) {
                                    Text(
                                        "Upload Target Bucket (3-Way Parallel Resumable)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.primary
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(vertical = 6.dp),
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
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("party_cloud_upload_button")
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
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.primary
                                )
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { uploadState.progressFraction.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape)
                                )
                                uploadState.errorMessage?.let { err ->
                                    Text(err, style = MaterialTheme.typography.bodySmall, color = scheme.error)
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
                                        TextButton(
                                            onClick = {
                                                if (prefs.confirmDestructiveActions) {
                                                    showConfirmCancelUpload = true
                                                } else {
                                                    viewModel.cancelActiveUpload()
                                                }
                                            }
                                        ) { Text("Cancel") }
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("party_local_direct_sync_button")
                            ) {
                                Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Select Matching Local File (${directMatch.status.label})")
                            }
                            if (roomParticipants.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                roomParticipants.forEach { p ->
                                    Text(
                                        "• ${p.displayName}${if (p.isHost) " (Host)" else ""} — ${p.matchStatus}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    item(key = "lan_in_room", contentType = "lan_card") {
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
                    }
                }

                else -> {
                    item(key = "voice_bar", contentType = "voice") {
                        KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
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
                                        color = scheme.onSurfaceVariant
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
                    }

                    item(key = "chat_card", contentType = "chat") {
                        KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Encrypted Chat & Reactions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                ReactionEmojis.forEach { emoji ->
                                    Surface(
                                        shape = CircleShape,
                                        color = scheme.surfaceContainerHigh,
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
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 12.dp),
                                color = scheme.outlineVariant.copy(alpha = 0.35f)
                            )
                            if (chatMessages.isEmpty()) {
                                Text(
                                    "No messages yet. All chat messages are AES-256-GCM encrypted before leaving your device.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    chatMessages.takeLast(16).forEach { msg ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = scheme.surfaceContainerHigh.copy(alpha = 0.55f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .combinedClickable(
                                                    onClick = {},
                                                    onLongClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        holdChatMessage = msg
                                                    }
                                                )
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                                Text(msg.senderName, style = MaterialTheme.typography.labelSmall, color = scheme.primary, fontWeight = FontWeight.Bold)
                                                Text(msg.plaintext, style = MaterialTheme.typography.bodyMedium)
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            var draft by remember { mutableStateOf("") }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = draft,
                                    onValueChange = { draft = it },
                                    placeholder = { Text("Send encrypted message…") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("party_chat_input")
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
                                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = scheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val leaveRoom = activeRoom
    val leaveIsHost = leaveRoom != null && viewModel.isCurrentUserRoomHost(leaveRoom)
    KuroConfirmDialog(
        visible = showConfirmLeaveRoom && leaveRoom != null,
        title = if (leaveIsHost) "End Watch Party?" else "Leave Watch Party?",
        message = if (leaveIsHost) {
            "Ending '${leaveRoom?.title.orEmpty()}' will disconnect all viewers in room ${leaveRoom?.roomCode.orEmpty()}."
        } else {
            "Leave '${leaveRoom?.title.orEmpty()}'? You can rejoin anytime using code ${leaveRoom?.roomCode.orEmpty()}."
        },
        confirmLabel = if (leaveIsHost) "End Party" else "Leave Party",
        destructive = true,
        icon = Icons.AutoMirrored.Rounded.ExitToApp,
        onConfirm = {
            if (leaveIsHost) viewModel.endWatchRoom() else viewModel.leaveWatchRoom()
        },
        onDismiss = { showConfirmLeaveRoom = false }
    )

    KuroConfirmDialog(
        visible = showConfirmCancelUpload,
        title = "Cancel Cloud Upload?",
        message = "Stop uploading '${uploadState.fileName}'? Partial chunks will be discarded.",
        confirmLabel = "Cancel Upload",
        destructive = true,
        icon = Icons.Rounded.Stop,
        onConfirm = { viewModel.cancelActiveUpload() },
        onDismiss = { showConfirmCancelUpload = false }
    )

    // Genuine ZXing ISO-scannable Room Invite QR Dialog
    val inviteRoom = activeRoom
    KuroDialog(
        visible = showQrInviteDialog && inviteRoom != null,
        onDismissRequest = { showQrInviteDialog = false },
        title = inviteRoom?.let { "Invite to ${it.title}" } ?: "Room Invite",
        subtitle = "Friends can scan this QR with Kuro's built-in QR scanner to join directly.",
        confirmAction = {
            Button(
                onClick = {
                    inviteRoom?.let { r ->
                        clipboard.setText(AnnotatedString(r.roomCode))
                        viewModel.showToast("Room code ${r.roomCode} copied")
                    }
                    showQrInviteDialog = false
                },
                colors = ButtonDefaults.buttonColors(containerColor = scheme.primary)
            ) { Text("Copy Code") }
        },
        dismissAction = {
            TextButton(onClick = { showQrInviteDialog = false }) { Text("Close") }
        }
    ) {
        inviteRoom?.let { r ->
            val qrPayload = remember(r.roomCode, roomPassphrase) {
                KuroQrCodec.buildInvitePayload(r.roomCode, roomPassphrase)
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                KuroQrCodeImage(
                    payload = qrPayload,
                    modifier = Modifier.size(204.dp)
                )
                Text(
                    text = r.roomCode,
                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.primary
                )
                if (roomPassphrase.isNotBlank()) {
                    KuroBadge(text = "E2EE PASSPHRASE EMBEDDED")
                }
            }
        }
    }

    // Real CameraX + Screenshot Gallery QR Scanner Dialog
    KuroQrScannerDialog(
        visible = showQrScannerDialog,
        onDismiss = { showQrScannerDialog = false },
        onInviteScanned = { invite ->
            showQrScannerDialog = false
            joinCode = invite.roomCode
            if (invite.passphrase.isNotBlank()) {
                passphrase = invite.passphrase
            }
            viewModel.joinWatchRoom(invite.roomCode, invite.passphrase.ifBlank { passphrase })
        },
        onError = { msg -> viewModel.showToast(msg) }
    )

    // Long-Press Hold Menu for Queue Items
    holdQueueItem?.let { qItem ->
        val isHostNow = activeRoom != null && viewModel.isCurrentUserRoomHost(activeRoom!!)
        val voted = viewModel.currentUserId in qItem.voterUids
        val actions = buildList {
            if (isHostNow) {
                add(
                    HoldMenuAction(
                        id = "queue_play",
                        label = "Play Now (Host)",
                        subtitle = "Switch the entire room to this episode",
                        icon = Icons.Rounded.PlayArrow
                    ) { viewModel.playQueueItemAsHost(qItem) }
                )
            }
            add(
                HoldMenuAction(
                    id = "queue_vote",
                    label = if (voted) "Remove Vote" else "Upvote Episode",
                    subtitle = "${qItem.voteCount} vote(s) so far",
                    icon = Icons.Rounded.ThumbUp
                ) { viewModel.toggleQueueVote(qItem) }
            )
            add(
                HoldMenuAction(
                    id = "queue_copy_url",
                    label = "Copy Stream URL",
                    subtitle = qItem.mediaUrl.take(48),
                    icon = Icons.Rounded.ContentCopy
                ) {
                    clipboard.setText(AnnotatedString(qItem.mediaUrl))
                    viewModel.showToast("Stream URL copied")
                }
            )
            add(
                HoldMenuAction(
                    id = "queue_delete",
                    label = "Remove from Queue",
                    subtitle = "Delete this proposal",
                    icon = Icons.Rounded.DeleteOutline,
                    destructive = true
                ) { viewModel.deleteQueueItem(qItem.id) }
            )
        }
        KuroHoldContextMenuDialog(
            title = qItem.title,
            subtitle = "Proposed by ${qItem.proposedByName}",
            actions = actions,
            onDismiss = { holdQueueItem = null }
        )
    }

    // Long-Press Hold Menu for Viewers
    holdViewer?.let { viewer ->
        val isHostNow = activeRoom != null && viewModel.isCurrentUserRoomHost(activeRoom!!)
        val actions = buildList {
            add(
                HoldMenuAction(
                    id = "viewer_copy_name",
                    label = "Copy Display Name",
                    subtitle = viewer.displayName,
                    icon = Icons.Rounded.ContentCopy
                ) {
                    clipboard.setText(AnnotatedString(viewer.displayName))
                    viewModel.showToast("Copied ${viewer.displayName}")
                }
            )
            if (isHostNow && viewer.userId != viewModel.currentUserId && !viewer.isHost) {
                add(
                    HoldMenuAction(
                        id = "viewer_transfer_host",
                        label = "Transfer Host Role",
                        subtitle = "Make ${viewer.displayName} the room controller",
                        icon = Icons.Rounded.Star
                    ) { viewModel.transferRoomHost(viewer.userId, viewer.displayName) }
                )
            }
        }
        KuroHoldContextMenuDialog(
            title = viewer.displayName,
            subtitle = "${viewer.syncStatus} • ${viewer.matchStatus}",
            actions = actions,
            onDismiss = { holdViewer = null }
        )
    }

    // Long-Press Hold Menu for Chat Messages
    holdChatMessage?.let { msg ->
        KuroHoldContextMenuDialog(
            title = msg.senderName,
            subtitle = msg.plaintext.take(64),
            actions = listOf(
                HoldMenuAction(
                    id = "chat_copy",
                    label = "Copy Message",
                    subtitle = "Copy plaintext to clipboard",
                    icon = Icons.Rounded.ContentCopy
                ) {
                    clipboard.setText(AnnotatedString(msg.plaintext))
                    viewModel.showToast("Message copied")
                },
                HoldMenuAction(
                    id = "chat_danmaku",
                    label = "Send as Danmaku",
                    subtitle = "Float this message across the theater screen",
                    icon = Icons.Rounded.Subtitles
                ) {
                    viewModel.sendDanmakuComment(msg.plaintext, mode = DanmakuMode.SCROLL)
                }
            ),
            onDismiss = { holdChatMessage = null }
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
    val scheme = MaterialTheme.colorScheme
    KuroSurfaceCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lan_wifi_studio_card"),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Router, null, tint = scheme.primary)
                Text("Zero-Cloud Wi-Fi LAN Theater", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            if (status.running) {
                KuroBadge(text = "LIVE • ${status.connectedClients} peer")
            } else if (isScanning) {
                KuroLottieAccent(visual = KuroLottieVisual.SCAN_RADAR, size = 28.dp, tint = scheme.primary)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Stream local files directly over Wi-Fi with HTTP Range seeking + browser Web Companion — zero cloud upload required.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        if (status.running) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = scheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(status.activeTitle.ifBlank { "Hosting Active Media" }, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(status.webCompanionUrl, style = MaterialTheme.typography.labelSmall, color = scheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { onCopyWebUrl(status.webCompanionUrl) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy LAN URL")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onStopHost,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lan_stop_host_button")
            ) {
                Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Stop LAN Server")
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onStartHost,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("lan_start_host_button")
                ) {
                    Icon(Icons.Rounded.Router, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Host Active")
                }
                OutlinedButton(
                    onClick = onScanRooms,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("lan_scan_rooms_button")
                ) {
                    Icon(Icons.Rounded.Radar, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isScanning) "Scanning…" else "Scan Wi-Fi")
                }
            }
        }

        if (discoveredRooms.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Nearby Kuro Wi-Fi Rooms", style = MaterialTheme.typography.labelMedium, color = scheme.primary)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                discoveredRooms.forEach { lan ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.surfaceContainerHigh,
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
                                Text(
                                    "${lan.hostName} • ${lan.hostIp}:${lan.port}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.onSurfaceVariant
                                )
                            }
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Join LAN room", tint = scheme.primary)
                        }
                    }
                }
            }
        }
    }
}
