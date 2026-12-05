package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ParticipantMatchStatus
import com.example.data.model.RoomParticipant
import com.example.data.model.SyncHealthStatus
import com.example.data.model.WatchRoom
import com.example.data.model.WatchRoomMediaSource
import com.example.media.LocalMediaFingerprint
import com.example.media.MediaMatchEvaluation

/**
 * Obsidian Glass card for Direct Playback Synchronisation:
 * Allows 2+ Watch Party participants who already possess the same local video file to watch together
 * with zero R2 upload, displaying fast content verification and per-participant readiness.
 */
@Composable
fun DirectPlaybackSyncCard(
    room: WatchRoom,
    currentUserId: String,
    isHost: Boolean,
    participants: List<RoomParticipant>,
    localFingerprint: LocalMediaFingerprint?,
    matchEvaluation: MediaMatchEvaluation?,
    isFingerprinting: Boolean,
    syncHealth: SyncHealthStatus,
    driftMs: Long,
    onSelectLocalFile: () -> Unit,
    onStartSyncedPlayback: () -> Unit,
    onFallbackToR2Upload: () -> Unit,
    onTransferHost: (RoomParticipant) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDirectSyncMode = WatchRoomMediaSource.fromRaw(room.mediaSourceType) == WatchRoomMediaSource.LOCAL_DIRECT_SYNC
    val hasHostTarget = isDirectSyncMode && room.directMediaFingerprint.isNotBlank()
    val readyCount = participants.count {
        ParticipantMatchStatus.fromRaw(it.matchStatus) == ParticipantMatchStatus.READY
    }
    val totalKnown = participants.size.coerceAtLeast(room.memberUids.size)

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("direct_playback_sync_card"),
        shape = RoundedCornerShape(26.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = if (isDirectSyncMode) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.direct_sync_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                isFingerprinting -> stringResource(R.string.direct_sync_checking)
                                hasHostTarget -> "${room.directMediaLabel.ifBlank { room.mediaTitle }} • ${room.directMediaFormat.ifBlank { "VIDEO" }} • ${formatDirectSize(room.directMediaSizeBytes)}"
                                else -> stringResource(R.string.direct_sync_subtitle)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                if (isDirectSyncMode) {
                    val statusAccent = when (syncHealth) {
                        SyncHealthStatus.IN_SYNC -> MaterialTheme.colorScheme.secondary
                        SyncHealthStatus.CATCHING_UP, SyncHealthStatus.SEEKING -> MaterialTheme.colorScheme.primary
                        SyncHealthStatus.WAITING_FOR_MEDIA, SyncHealthStatus.RECONNECTING -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val pillText = if (syncHealth == SyncHealthStatus.IN_SYNC || syncHealth == SyncHealthStatus.CATCHING_UP) {
                        "${syncHealth.label.uppercase()} (${if (driftMs >= 0) "+${driftMs}" else "$driftMs"}ms)"
                    } else {
                        syncHealth.label.uppercase()
                    }
                    GlassTagPill(pillText, accent = statusAccent)
                } else {
                    GlassTagPill("ZERO UPLOAD", accent = MaterialTheme.colorScheme.secondary)
                }
            }

            // Local file verification feedback banner
            if (isFingerprinting) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .padding(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Verifying your local video file…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else if (matchEvaluation != null && isDirectSyncMode) {
                val (bannerBg, icon, tint) = when (matchEvaluation.status) {
                    ParticipantMatchStatus.READY -> Triple(
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        Icons.Rounded.CheckCircle,
                        MaterialTheme.colorScheme.secondary
                    )
                    ParticipantMatchStatus.MISMATCH -> Triple(
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                        Icons.Rounded.ErrorOutline,
                        MaterialTheme.colorScheme.error
                    )
                    else -> Triple(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        Icons.Rounded.WarningAmber,
                        MaterialTheme.colorScheme.tertiary
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(bannerBg)
                        .padding(12.dp)
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        if (localFingerprint != null) {
                            Text(
                                text = localFingerprint.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = matchEvaluation.userFriendlyMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val pickLabel = when {
                    isHost && hasHostTarget -> "Change Local Video"
                    isHost -> "Host Local Video"
                    matchEvaluation?.status == ParticipantMatchStatus.READY -> "Change My File"
                    else -> "Select Matching File"
                }
                if (isHost && hasHostTarget) {
                    OutlinedButton(
                        onClick = onSelectLocalFile,
                        enabled = !isFingerprinting,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("direct_sync_pick_file_button")
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(pickLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = onStartSyncedPlayback,
                        enabled = !isFingerprinting && readyCount >= 1,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("direct_sync_start_button")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Start ($readyCount/$totalKnown)", maxLines = 1)
                    }
                } else {
                    Button(
                        onClick = onSelectLocalFile,
                        enabled = !isFingerprinting && (isHost || hasHostTarget),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("direct_sync_pick_file_button")
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(pickLabel)
                    }
                }
            }

            // Host fallback hint if someone doesn't have the local file
            if (isHost && isDirectSyncMode && participants.any {
                    ParticipantMatchStatus.fromRaw(it.matchStatus) == ParticipantMatchStatus.MISMATCH ||
                        ParticipantMatchStatus.fromRaw(it.matchStatus) == ParticipantMatchStatus.NONE
                }
            ) {
                TextButton(
                    onClick = onFallbackToR2Upload,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(
                        text = "Viewer missing this file? Upload to Cloudflare R2 instead",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Participant Readiness List
            if (participants.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Participants ($readyCount/$totalKnown Ready)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    participants.forEach { participant ->
                        ParticipantReadinessRow(
                            participant = participant,
                            isMe = participant.userId == currentUserId,
                            canTransferHost = isHost &&
                                participant.userId != currentUserId &&
                                !participant.userId.startsWith("guest_"),
                            onTransferHost = { onTransferHost(participant) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ParticipantReadinessRow(
    participant: RoomParticipant,
    isMe: Boolean,
    canTransferHost: Boolean,
    onTransferHost: () -> Unit
) {
    val status = ParticipantMatchStatus.fromRaw(participant.matchStatus)
    val (statusIcon, statusTint) = when (status) {
        ParticipantMatchStatus.READY -> Icons.Rounded.CheckCircle to MaterialTheme.colorScheme.secondary
        ParticipantMatchStatus.MISMATCH -> Icons.Rounded.ErrorOutline to MaterialTheme.colorScheme.error
        ParticipantMatchStatus.CHECKING -> Icons.Rounded.HourglassEmpty to MaterialTheme.colorScheme.primary
        ParticipantMatchStatus.NONE -> Icons.Rounded.HourglassEmpty to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = participant.displayName.take(2).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = buildString {
                            append(participant.displayName)
                            if (isMe) append(" (You)")
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (participant.isHost) {
                        GlassTagPill("HOST", accent = MaterialTheme.colorScheme.primary)
                    }
                }
                Text(
                    text = if (participant.fileLabel.isNotBlank()) {
                        "${status.label} • ${participant.fileLabel}"
                    } else {
                        status.label
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (canTransferHost) {
                TextButton(
                    onClick = onTransferHost,
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = "Transfer host", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Host", style = MaterialTheme.typography.labelSmall)
                }
            }
            Icon(
                imageVector = statusIcon,
                contentDescription = status.label,
                tint = statusTint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun formatDirectSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown size"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format("%.2f GB", bytes / gb)
        bytes >= mb -> String.format("%.1f MB", bytes / mb)
        bytes >= kb -> String.format("%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
