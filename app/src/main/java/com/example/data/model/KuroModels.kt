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

data class ServerConfig(
    val r2BaseUrl: String = "",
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
    val lastSyncedByUid: String = "",
    val e2eeSaltB64: String = "",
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
