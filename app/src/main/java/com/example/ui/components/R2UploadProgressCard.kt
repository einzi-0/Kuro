package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.R2MediaStatus
import com.example.data.model.R2UploadPhase
import com.example.data.model.R2UploadUiState
import com.example.data.model.WatchRoom
import com.example.data.model.WatchRoomMediaSource
import kotlin.math.max

/**
 * Obsidian Glass status & control card for direct-to-Cloudflare-R2 Watch Party media.
 * Shows host upload progress (pause/resume/cancel/delete) and viewer streaming readiness.
 */
@Composable
fun R2UploadProgressCard(
    room: WatchRoom,
    uploadState: R2UploadUiState,
    isHost: Boolean,
    workerConfigured: Boolean,
    onPickLocalVideo: () -> Unit,
    onPauseUpload: () -> Unit,
    onResumeUpload: () -> Unit,
    onCancelUpload: () -> Unit,
    onDeleteR2Media: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isThisRoomUpload = uploadState.roomCode.equals(room.roomCode, ignoreCase = true) &&
        uploadState.phase != R2UploadPhase.IDLE &&
        uploadState.phase != R2UploadPhase.CANCELLED
    val roomIsR2 = WatchRoomMediaSource.fromRaw(room.mediaSourceType) == WatchRoomMediaSource.R2_SHARED
    val roomR2Status = R2MediaStatus.fromRaw(room.r2Status)

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("r2_shared_media_card"),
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
                    val headerIcon = when {
                        isThisRoomUpload && uploadState.phase == R2UploadPhase.FAILED -> Icons.Rounded.ErrorOutline
                        roomIsR2 && roomR2Status == R2MediaStatus.READY -> Icons.Rounded.CloudDone
                        else -> Icons.Rounded.CloudUpload
                    }
                    val iconTint = when {
                        isThisRoomUpload && uploadState.phase == R2UploadPhase.FAILED -> MaterialTheme.colorScheme.error
                        roomIsR2 && roomR2Status == R2MediaStatus.READY -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Icon(
                        imageVector = headerIcon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.r2_shared_stream_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = when {
                                isThisRoomUpload && uploadState.phase == R2UploadPhase.INITIALIZING ->
                                    stringResource(R.string.r2_status_initializing)
                                isThisRoomUpload && uploadState.phase == R2UploadPhase.UPLOADING ->
                                    "Confirmed ${uploadState.completedParts}/${max(uploadState.totalParts, 1)} parts • ${formatBytesPerSec(uploadState.bytesPerSecond)}"
                                isThisRoomUpload && uploadState.phase == R2UploadPhase.PAUSED ->
                                    stringResource(R.string.r2_status_paused)
                                isThisRoomUpload && uploadState.phase == R2UploadPhase.COMPLETING ->
                                    stringResource(R.string.r2_status_completing)
                                isThisRoomUpload && uploadState.phase == R2UploadPhase.FAILED ->
                                    uploadState.errorMessage ?: stringResource(R.string.r2_status_failed)
                                roomIsR2 && roomR2Status == R2MediaStatus.READY ->
                                    "Direct R2 Stream • ${formatByteSize(room.r2FileSizeBytes)} • ${formatRetentionRemaining(room.r2ExpiresAtMs)}"
                                roomIsR2 && roomR2Status == R2MediaStatus.UPLOADING ->
                                    "Host is uploading ${room.r2FileName.ifBlank { "video" }} to R2…"
                                else ->
                                    stringResource(R.string.r2_shared_stream_subtitle)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isThisRoomUpload && uploadState.phase == R2UploadPhase.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (roomIsR2 && roomR2Status == R2MediaStatus.READY) {
                    GlassTagPill("R2 DIRECT", accent = MaterialTheme.colorScheme.secondary)
                } else if (isThisRoomUpload && uploadState.phase == R2UploadPhase.FAILED && !uploadState.errorCode.isNullOrBlank()) {
                    GlassTagPill(uploadState.errorCode, accent = MaterialTheme.colorScheme.error)
                } else if (isThisRoomUpload && uploadState.isActive) {
                    GlassTagPill("${(uploadState.progressFraction * 100).toInt()}%")
                }
            }

            // Active / Paused / Failed Host Upload Progress Bar
            if (isHost && isThisRoomUpload && uploadState.phase != R2UploadPhase.COMPLETED) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = uploadState.fileName,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (uploadState.phase == R2UploadPhase.INITIALIZING || uploadState.phase == R2UploadPhase.COMPLETING) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { uploadState.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Verified ${formatByteSize(uploadState.confirmedBytes)} / ${formatByteSize(uploadState.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (uploadState.phase == R2UploadPhase.UPLOADING && uploadState.completedParts < uploadState.totalParts && uploadState.progressFraction >= 0.95f) {
                                "Confirming part…"
                            } else {
                                "${(uploadState.progressFraction * 100).toInt()}%"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (uploadState.phase == R2UploadPhase.UPLOADING) {
                        OutlinedButton(
                            onClick = onPauseUpload,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("r2_pause_upload_button")
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.r2_action_pause))
                        }
                    } else if ((uploadState.phase == R2UploadPhase.PAUSED || uploadState.phase == R2UploadPhase.FAILED) && uploadState.resumable) {
                        Button(
                            onClick = onResumeUpload,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("r2_resume_upload_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.r2_action_resume))
                        }
                    }

                    OutlinedButton(
                        onClick = onCancelUpload,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("r2_cancel_upload_button")
                    ) {
                        Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.r2_action_cancel))
                    }
                }
            } else if (isHost) {
                if (!workerConfigured) {
                    Text(
                        text = stringResource(R.string.r2_worker_unconfigured_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPickLocalVideo,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("r2_upload_local_video_button")
                    ) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (roomIsR2 && roomR2Status == R2MediaStatus.READY) {
                                stringResource(R.string.r2_action_replace_video)
                            } else {
                                stringResource(R.string.r2_action_upload_local_video)
                            }
                        )
                    }

                    if (roomIsR2 && room.r2MediaId.isNotBlank() && roomR2Status == R2MediaStatus.READY) {
                        OutlinedButton(
                            onClick = onDeleteR2Media,
                            shape = RoundedCornerShape(20.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.testTag("r2_delete_media_button")
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.r2_action_delete_cd))
                        }
                    }
                }
            } else if (roomIsR2 && roomR2Status == R2MediaStatus.READY) {
                Text(
                    text = "Streaming original ${room.r2FileName.ifBlank { room.mediaTitle }} directly from private R2 with automatic signed URL renewal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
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

private fun formatBytesPerSec(bps: Long): String {
    if (bps <= 0L) return "Calculating…"
    return "${formatByteSize(bps)}/s"
}

private fun formatRetentionRemaining(expiresAtMs: Long): String {
    if (expiresAtMs <= 0L) return "Auto-cleanup active"
    val remainingMs = expiresAtMs - System.currentTimeMillis()
    if (remainingMs <= 0L) return "Expiring soon"
    val totalMin = remainingMs / 60_000L
    val hours = totalMin / 60L
    val mins = totalMin % 60L
    return if (hours > 0) "Expires in ${hours}h ${mins}m" else "Expires in ${mins}m"
}
