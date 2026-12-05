package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class KuroThemePreset(val label: String) {
    OBSIDIAN_VIOLET("Obsidian Violet"),
    CYBER_CYAN("Cyber Cyan"),
    SAKURA_ROSE("Sakura Rose"),
    EMERALD_PULSE("Emerald Pulse"),
    AMOLED_MONO("AMOLED Mono");

    companion object {
        fun fromRaw(raw: String?): KuroThemePreset =
            entries.firstOrNull { it.name == raw } ?: OBSIDIAN_VIOLET
    }
}

enum class MediaSourceType(val label: String) {
    CLOUDFLARE_R2("Cloudflare R2"),
    VPS_JWT("VPS Stream"),
    P2P_TORRENT("P2P Torrent"),
    LOCAL_SAF("Local File");

    companion object {
        fun fromRaw(raw: String?): MediaSourceType =
            entries.firstOrNull { it.name == raw } ?: CLOUDFLARE_R2
    }
}

enum class MediaKind {
    VIDEO,
    AUDIO;

    companion object {
        fun fromRaw(raw: String?): MediaKind =
            entries.firstOrNull { it.name == raw } ?: VIDEO
    }
}

enum class WatchRoomMode(val label: String) {
    CINEMA("Cinema Party"),
    LISTENING("Listening Room");

    companion object {
        fun fromRaw(raw: String?): WatchRoomMode =
            entries.firstOrNull { it.name == raw } ?: CINEMA
    }
}

enum class TranscodeProfile(val id: String, val label: String, val badge: String) {
    ORIGINAL("original", "Original Passthrough", "RAW / MKV"),
    HIRES_FLAC("hires_flac", "Hi-Res Audio 24-bit", "FLAC 96kHz"),
    OPUS_BALANCED("opus_balanced", "Balanced Opus 5.1", "OPUS 256k"),
    LOW_BANDWIDTH("low_bandwidth", "Low-Latency Mobile", "HEVC / 96k")
}

enum class CastProtocol(val label: String) {
    CHROMECAST("Chromecast"),
    DLNA("DLNA / UPnP"),
    AIRPLAY("AirPlay"),
    VPS_RELAY("VPS Low-Latency Cast")
}

data class CastDevice(
    val id: String,
    val name: String,
    val protocol: CastProtocol,
    val endpoint: String,
    val subtitle: String = ""
)

data class SubtitleStyleConfig(
    val fontSizeSp: Float = 18f,
    val textColorArgb: Long = 0xFFFFFFFF,
    val backgroundOpacity: Float = 0.55f,
    val outlineEnabled: Boolean = true,
    val boldText: Boolean = false,
    val bottomPaddingDp: Float = 36f,
    val syncOffsetMs: Long = 0L
)

enum class WatchRoomMediaSource(val label: String) {
    DIRECT("Direct URL"),
    R2_SHARED("Cloudflare R2"),
    LOCAL_DIRECT_SYNC("Direct Playback");

    companion object {
        fun fromRaw(raw: String?): WatchRoomMediaSource =
            entries.firstOrNull { it.name == raw } ?: DIRECT
    }
}

enum class ParticipantMatchStatus(val label: String) {
    NONE("No File"),
    CHECKING("Checking…"),
    READY("Ready"),
    MISMATCH("Different File");

    companion object {
        fun fromRaw(raw: String?): ParticipantMatchStatus =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class SyncHealthStatus(val label: String) {
    IDLE("Standalone"),
    WAITING_FOR_MEDIA("Select Matching File"),
    IN_SYNC("In Sync"),
    CATCHING_UP("Smoothing Sync"),
    SEEKING("Resyncing"),
    PAUSED("Paused"),
    RECONNECTING("Reconnecting");

    companion object {
        fun fromRaw(raw: String?): SyncHealthStatus =
            entries.firstOrNull { it.name == raw } ?: IDLE
    }
}

enum class R2MediaStatus(val label: String) {
    NONE("No R2 Media"),
    UPLOADING("Uploading to R2"),
    READY("Ready on R2"),
    FAILED("Upload Failed"),
    DELETED("Deleted");

    companion object {
        fun fromRaw(raw: String?): R2MediaStatus =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class R2UploadPhase {
    IDLE,
    INITIALIZING,
    UPLOADING,
    PAUSED,
    COMPLETING,
    COMPLETED,
    CANCELLED,
    FAILED
}

data class R2UploadUiState(
    val phase: R2UploadPhase = R2UploadPhase.IDLE,
    val roomCode: String = "",
    val mediaId: String = "",
    val contentUri: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val totalBytes: Long = 0L,
    val uploadedBytes: Long = 0L,
    val confirmedBytes: Long = 0L,
    val completedParts: Int = 0,
    val totalParts: Int = 0,
    val bytesPerSecond: Long = 0L,
    val expiresAtMs: Long = 0L,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val resumable: Boolean = false
) {
    val progressFraction: Float
        get() {
            if (totalBytes <= 0L) return 0f
            val raw = (uploadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            return if (phase == R2UploadPhase.UPLOADING && totalParts > 0 && completedParts < totalParts) {
                raw.coerceAtMost(0.95f)
            } else {
                raw
            }
        }

    val confirmedFraction: Float
        get() = if (totalBytes > 0L) (confirmedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val isActive: Boolean
        get() = phase == R2UploadPhase.INITIALIZING || phase == R2UploadPhase.UPLOADING || phase == R2UploadPhase.COMPLETING
}

data class ServerConfig(
    val r2BaseUrl: String = "",
    val r2WorkerBaseUrl: String = "",
    val vpsBaseUrl: String = "",
    val p2pBridgeUrl: String = "",
    val jwtToken: String = ""
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Kuro Viewer",
    val themePreset: String = KuroThemePreset.OBSIDIAN_VIOLET.name,
    val audioReactiveGlow: Boolean = true,
    val lowEndMode: Boolean = false,
    val subtitleFontSizeSp: Double = 18.0,
    val subtitleOffsetMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LibraryItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val rawFilename: String = "",
    val sourceUrl: String = "",
    val sourceType: String = MediaSourceType.CLOUDFLARE_R2.name,
    val releaseGroup: String = "",
    val resolution: String = "",
    val episodeNumber: Int = 0,
    val anilistId: Int = 0,
    val coverUrl: String = "",
    val bannerUrl: String = "",
    val synopsis: String = "",
    val genres: List<String> = emptyList(),
    val mediaKind: String = MediaKind.VIDEO.name,
    val lastPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudPlaylist(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val coverUrl: String = "",
    val itemIds: List<String> = emptyList(),
    val collaborative: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WatchRoom(
    @DocumentId val id: String = "",
    val hostUid: String = "",
    val hostName: String = "",
    val roomCode: String = "",
    val title: String = "",
    val mode: String = WatchRoomMode.CINEMA.name,
    val status: String = "ACTIVE",
    val mediaUrl: String = "",
    val mediaTitle: String = "",
    val coverUrl: String = "",
    val playing: Boolean = false,
    val positionMs: Long = 0L,
    val playbackSpeed: Double = 1.0,
    val syncVersion: Long = 0L,
    val lastSyncedByUid: String = "",
    val e2eeSaltB64: String = "",
    val memberUids: List<String> = emptyList(),
    val mediaSourceType: String = WatchRoomMediaSource.DIRECT.name,
    val r2MediaId: String = "",
    val r2Status: String = R2MediaStatus.NONE.name,
    val r2FileName: String = "",
    val r2MimeType: String = "",
    val r2FileSizeBytes: Long = 0L,
    val r2ExpiresAtMs: Long = 0L,
    val directMediaFingerprint: String = "",
    val directMediaSizeBytes: Long = 0L,
    val directMediaDurationMs: Long = 0L,
    val directMediaFormat: String = "",
    val directMediaLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomParticipant(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val isHost: Boolean = false,
    val fileFingerprint: String = "",
    val fileSizeBytes: Long = 0L,
    val fileDurationMs: Long = 0L,
    val fileLabel: String = "",
    val matchStatus: String = ParticipantMatchStatus.NONE.name,
    val syncStatus: String = SyncHealthStatus.IDLE.name,
    val driftMs: Long = 0L,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EncryptedChatMessage(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val ciphertextB64: String = "",
    val ivB64: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class DecryptedChatMessage(
    val id: String,
    val senderUid: String,
    val senderName: String,
    val plaintext: String,
    val verifiedE2ee: Boolean,
    val timestampMs: Long
)

@Keep
@IgnoreExtraProperties
data class VoiceParticipant(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val muted: Boolean = false,
    val deafened: Boolean = false,
    val speakingLevel: Double = 0.0,
    val sdpSignal: String = "",
    val iceCandidate: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
