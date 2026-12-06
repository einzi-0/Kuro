package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class KuroThemePreset(
    val label: String,
    val subtitle: String,
    val isOled: Boolean = true,
    val isLight: Boolean = false,
    val previewAccentArgb: Long = 0xFFCCFFEE,
    val previewSurfaceArgb: Long = 0xFF060B0A
) {
    MINT_OBSIDIAN("Mint Obsidian", "Default OLED • #CCFFEE", true, false, 0xFFCCFFEE, 0xFF060B0A),
    MINT_SLATE_LCD("Mint Slate", "Non-OLED LCD Dark", false, false, 0xFFCCFFEE, 0xFF121818),
    MINT_DAYLIGHT("Mint Daylight", "Crisp Light Mode", false, true, 0xFF007A62, 0xFFF2FAF7),
    OBSIDIAN_VIOLET("Obsidian Violet", "OLED Deep Violet", true, false, 0xFFB388FF, 0xFF09070F),
    CYBER_CYAN("Cyber Cyan", "OLED Neon Cyan", true, false, 0xFF38BDF8, 0xFF060A10),
    SAKURA_ROSE("Sakura Rose", "OLED Warm Rose", true, false, 0xFFFF7A9A, 0xFF0D070A),
    EMERALD_PULSE("Emerald Pulse", "OLED Vivid Emerald", true, false, 0xFF34D399, 0xFF050C09),
    AMOLED_MONO("AMOLED Mono", "Pure Black Studio", true, false, 0xFFF8FAFC, 0xFF000000),
    CRIMSON_CINEMA("Crimson Cinema", "OLED Velvet Red", true, false, 0xFFFF5268, 0xFF0D0507),
    AMBER_NOIR("Amber Noir", "OLED Golden Amber", true, false, 0xFFFFB74D, 0xFF0C0905),
    COBALT_MIDNIGHT("Cobalt Midnight", "Deep Royal Blue", true, false, 0xFF60A5FA, 0xFF060913),
    MATCHA_FOREST("Matcha Forest", "Warm Moss OLED", false, false, 0xFFA3E635, 0xFF0D120A),
    SUNSET_CORAL("Sunset Coral", "Vibrant Tangerine", true, false, 0xFFFF7E5F, 0xFF0E0806),
    LAVENDER_DUSK("Lavender Dusk", "Soft Lilac Night", false, false, 0xFFD8B4FE, 0xFF130F1A),
    ARCTIC_ICE("Arctic Ice", "Glacial Frost Dark", false, false, 0xFF7DD3FC, 0xFF0D141B),
    DRACULA_GOTHIC("Dracula Gothic", "Classic Purple Pink", false, false, 0xFFBD93F9, 0xFF171822),
    NORD_FROST("Nord Frost", "Scandinavian Slate", false, false, 0xFF88C0D0, 0xFF1B202A),
    CATPPUCCIN_MOCHA("Catppuccin Mocha", "Pastel Mauve Dark", false, false, 0xFFCBA6F7, 0xFF181825),
    TOKYO_NIGHT("Tokyo Night", "Shibuya Electric Blue", false, false, 0xFF7AA2F7, 0xFF131521),
    GRUVBOX_WARM("Gruvbox Warm", "Retro Terracotta", false, false, 0xFFFE8019, 0xFF1B1917),
    SOLARIZED_INK("Solarized Ink", "Precision Teal Dark", false, false, 0xFF2AA198, 0xFF00242E),
    GOLD_SOVEREIGN("Gold Sovereign", "Champagne Obsidian", true, false, 0xFFE6C27A, 0xFF0A0906),
    PAPER_WARM_LIGHT("Warm Paper", "Editorial Cream Light", false, true, 0xFFB45309, 0xFFFAF6F0),
    INDIGO_SKY_LIGHT("Indigo Sky", "Clean Daylight Blue", false, true, 0xFF4338CA, 0xFFF4F6FC);

    companion object {
        fun fromRaw(raw: String?): KuroThemePreset =
            entries.firstOrNull { it.name == raw } ?: MINT_OBSIDIAN
    }
}

enum class StorageProviderType(
    val label: String,
    val shortBadge: String,
    val defaultRegion: String,
    val endpointPlaceholder: String,
    val defaultPathStyle: Boolean,
    val supportsS3Api: Boolean = true
) {
    CLOUDFLARE_R2(
        label = "Cloudflare R2",
        shortBadge = "R2",
        defaultRegion = "auto",
        endpointPlaceholder = "https://<account-id>.r2.cloudflarestorage.com",
        defaultPathStyle = true
    ),
    AWS_S3(
        label = "Amazon AWS S3",
        shortBadge = "S3",
        defaultRegion = "us-east-1",
        endpointPlaceholder = "https://s3.us-east-1.amazonaws.com",
        defaultPathStyle = false
    ),
    DIGITALOCEAN_SPACES(
        label = "DigitalOcean Spaces",
        shortBadge = "DO",
        defaultRegion = "nyc3",
        endpointPlaceholder = "https://nyc3.digitaloceanspaces.com",
        defaultPathStyle = false
    ),
    BACKBLAZE_B2(
        label = "Backblaze B2",
        shortBadge = "B2",
        defaultRegion = "us-west-004",
        endpointPlaceholder = "https://s3.us-west-004.backblazeb2.com",
        defaultPathStyle = true
    ),
    WASABI(
        label = "Wasabi Cloud",
        shortBadge = "WASABI",
        defaultRegion = "us-east-1",
        endpointPlaceholder = "https://s3.us-east-1.wasabisys.com",
        defaultPathStyle = false
    ),
    CUSTOM_S3(
        label = "MinIO / Custom S3",
        shortBadge = "MINIO",
        defaultRegion = "us-east-1",
        endpointPlaceholder = "https://s3.yourdomain.com",
        defaultPathStyle = true
    ),
    CLOUDFLARE_WORKER(
        label = "Cloudflare Worker",
        shortBadge = "WORKER",
        defaultRegion = "auto",
        endpointPlaceholder = "https://kuro-r2-worker.your-subdomain.workers.dev",
        defaultPathStyle = true,
        supportsS3Api = false
    ),
    WEBDAV_HTTP(
        label = "WebDAV / Direct HTTP",
        shortBadge = "HTTP",
        defaultRegion = "direct",
        endpointPlaceholder = "https://media.yourdomain.com/anime",
        defaultPathStyle = true,
        supportsS3Api = false
    );

    fun toMediaSourceType(): MediaSourceType = when (this) {
        CLOUDFLARE_R2, CLOUDFLARE_WORKER -> MediaSourceType.CLOUDFLARE_R2
        AWS_S3 -> MediaSourceType.AWS_S3
        DIGITALOCEAN_SPACES -> MediaSourceType.DIGITALOCEAN_SPACES
        BACKBLAZE_B2 -> MediaSourceType.BACKBLAZE_B2
        WASABI -> MediaSourceType.WASABI
        CUSTOM_S3 -> MediaSourceType.CUSTOM_S3
        WEBDAV_HTTP -> MediaSourceType.WEBDAV_HTTP
    }

    companion object {
        fun fromRaw(raw: String?): StorageProviderType =
            entries.firstOrNull { it.name == raw } ?: CLOUDFLARE_R2
    }
}

@Immutable
data class StorageProfile(
    val id: String = "",
    val name: String = "",
    val providerType: StorageProviderType = StorageProviderType.CLOUDFLARE_R2,
    val endpointUrl: String = "",
    val region: String = "auto",
    val bucketName: String = "",
    val accessKeyId: String = "",
    val secretAccessKey: String = "",
    val pathStyleEnabled: Boolean = true,
    val publicCdnBaseUrl: String = "",
    val presignedUrlExpiryHours: Int = 12,
    val isDefault: Boolean = false,
    val lastTestedMs: Long = 0L,
    val lastLatencyMs: Long = -1L,
    val lastTestSummary: String = ""
) {
    val isConfiguredForS3: Boolean
        get() = providerType.supportsS3Api &&
            endpointUrl.isNotBlank() &&
            bucketName.isNotBlank() &&
            accessKeyId.isNotBlank() &&
            secretAccessKey.isNotBlank()
}

@Immutable
data class CloudBucketObject(
    val key: String,
    val displayName: String,
    val isFolder: Boolean,
    val sizeBytes: Long = 0L,
    val lastModified: String = "",
    val isMediaFile: Boolean = false
)

enum class MediaSourceType(val label: String, val badge: String) {
    CLOUDFLARE_R2("Cloudflare R2", "R2"),
    AWS_S3("AWS S3", "S3"),
    DIGITALOCEAN_SPACES("DO Spaces", "DO"),
    BACKBLAZE_B2("Backblaze B2", "B2"),
    WASABI("Wasabi", "WSB"),
    CUSTOM_S3("Custom S3 / MinIO", "MINIO"),
    WEBDAV_HTTP("WebDAV / HTTP", "HTTP"),
    VPS_JWT("VPS Stream", "VPS"),
    P2P_TORRENT("P2P Torrent", "P2P"),
    LOCAL_SAF("Local File", "LOCAL");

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

enum class TranscodeProfile(
    val id: String,
    val label: String,
    val badge: String,
    val targetHeightPx: Int = 0,
    val isHevc: Boolean = false
) {
    ORIGINAL("original", "Original Passthrough", "RAW / MKV", 0, false),
    HIRES_FLAC("hires_flac", "Hi-Res Audio 24-bit", "FLAC 96kHz", 0, false),
    OPUS_BALANCED("opus_balanced", "Balanced Opus 5.1", "OPUS 256k", 0, false),
    LOW_BANDWIDTH("low_bandwidth", "Low-Latency Mobile", "HEVC / 96k", 480, true),
    H264_1080P_8MBPS("h264_1080p_8mbps", "H.264 1080p Full HD", "H.264 1080p", 1080, false),
    HEVC_1080P_5MBPS("hevc_1080p_5mbps", "HEVC 1080p Full HD", "HEVC 1080p", 1080, true),
    H264_720P_4MBPS("h264_720p_4mbps", "H.264 720p HD", "H.264 720p", 720, false),
    HEVC_720P_3MBPS("hevc_720p_3mbps", "HEVC 720p Compact", "HEVC 720p", 720, true),
    H264_480P_2MBPS("h264_480p_2mbps", "H.264 480p Saver", "H.264 480p", 480, false)
}

enum class CastProtocol(val label: String) {
    CHROMECAST("Chromecast"),
    DLNA("DLNA / UPnP"),
    AIRPLAY("AirPlay"),
    VPS_RELAY("VPS Low-Latency Cast")
}

@Immutable
data class CastDevice(
    val id: String,
    val name: String,
    val protocol: CastProtocol,
    val endpoint: String,
    val subtitle: String = ""
)

enum class AssOverrideMode(val label: String, val description: String) {
    RESPECT_ASS("Respect ASS Typesetting", "Honors creator board signs, \\pos, \\an & inline colors"),
    FONT_AND_SIZE_ONLY("Keep Layout, Override Font", "Keeps ASS board positions while applying your font & border"),
    OVERRIDE_ALL("Override All Styles", "Forces your custom styling uniformly on every subtitle");

    companion object {
        fun fromRaw(raw: String?): AssOverrideMode =
            entries.firstOrNull { it.name == raw } ?: RESPECT_ASS
    }
}

enum class SubtitleFontOption(val label: String) {
    PLUS_JAKARTA("Plus Jakarta"),
    OUTFIT("Outfit Rounded"),
    SPACE_GROTESK("Space Grotesk"),
    MERRIWEATHER("Merriweather Serif"),
    JETBRAINS_MONO("JetBrains Mono");

    companion object {
        fun fromRaw(raw: String?): SubtitleFontOption =
            entries.firstOrNull { it.name == raw } ?: PLUS_JAKARTA
    }
}

enum class VideoAspectMode(val label: String, val shortBadge: String) {
    ORIGINAL_FIT("Original (Fit)", "FIT"),
    FILL_CROP("Fill / Crop (Zoom)", "CROP"),
    STRETCH("Stretch", "STRETCH"),
    RATIO_16_9("16:9 Cinema", "16:9"),
    RATIO_4_3("4:3 Classic", "4:3");

    fun next(): VideoAspectMode {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        fun fromRaw(raw: String?): VideoAspectMode =
            entries.firstOrNull { it.name == raw } ?: ORIGINAL_FIT
    }
}

@Immutable
data class VideoColorGrade(
    val contrast: Float = 1.0f,       // 0.7f .. 1.4f
    val saturation: Float = 1.0f,     // 0.0f .. 1.6f
    val brightnessBoost: Float = 0f,  // -0.25f .. 0.3f
    val warmEyeCareTint: Float = 0f   // 0f .. 0.35f
) {
    val isNeutral: Boolean
        get() = kotlin.math.abs(contrast - 1f) < 0.02f &&
            kotlin.math.abs(saturation - 1f) < 0.02f &&
            kotlin.math.abs(brightnessBoost) < 0.02f &&
            warmEyeCareTint < 0.02f
}

enum class AudioEqPreset(val label: String, val bandLevelsMb: List<Int>) {
    FLAT("Flat", listOf(0, 0, 0, 0, 0)),
    CINEMA("Cinema", listOf(350, 150, 0, 200, 350)),
    ANIME_VOICE("Anime Voice", listOf(-100, 100, 400, 350, 150)),
    DEEP_BASS("Deep Bass", listOf(550, 350, 50, -50, 100)),
    NIGHT_CLARITY("Night Clarity", listOf(-250, 50, 350, 400, 200));

    companion object {
        fun fromRaw(raw: String?): AudioEqPreset =
            entries.firstOrNull { it.name == raw } ?: FLAT
    }
}

@Immutable
data class SubtitleStyleConfig(
    val assOverrideMode: AssOverrideMode = AssOverrideMode.RESPECT_ASS,
    val fontOption: SubtitleFontOption = SubtitleFontOption.PLUS_JAKARTA,
    val fontSizeSp: Float = 19f,
    val textColorArgb: Long = 0xFFFFFFFF,
    val outlineEnabled: Boolean = true,
    val outlineColorArgb: Long = 0xFF000000,
    val outlineWidthDp: Float = 2.0f,
    val shadowDepthDp: Float = 2.0f,
    val shadowOpacity: Float = 0.75f,
    val backgroundColorArgb: Long = 0xFF000000,
    val backgroundOpacity: Float = 0.0f,
    val boldText: Boolean = false,
    val bottomPaddingDp: Float = 28f,
    val topPaddingDp: Float = 20f,
    val lineSpacingMultiplier: Float = 1.12f,
    val syncOffsetMs: Long = 0L,
    val dualSubtitleEnabled: Boolean = false
)

enum class WatchRoomMediaSource(val label: String) {
    DIRECT("Direct URL"),
    R2_SHARED("Cloudflare R2"),
    S3_PRESIGNED("Cloud Presigned"),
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
    NONE("No Cloud Media"),
    UPLOADING("Uploading"),
    READY("Ready"),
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

@Immutable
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
    val resumable: Boolean = false,
    val providerLabel: String = "Cloudflare R2"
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

@Immutable
data class ServerConfig(
    val r2BaseUrl: String = "",
    val r2WorkerBaseUrl: String = "",
    val vpsBaseUrl: String = "",
    val p2pBridgeUrl: String = "",
    val jwtToken: String = ""
)

@Immutable
data class LocalUserProfile(
    val profileId: String = "",
    val username: String = "kuro_viewer",
    val displayName: String = "Kuro Viewer",
    val bio: String = "Watching in 120Hz Mint Obsidian",
    val avatarUri: String = "",
    val avatarCloudUrl: String = "",
    val avatarPresetId: Int = 0,
    val createdAtMs: Long = 0L,
    val totalWatchTimeMs: Long = 0L,
    val episodesCompleted: Int = 0,
    val watchStreakDays: Int = 1,
    val lastWatchedDayKey: String = ""
) {
    val formattedHandle: String
        get() = "@${username.trim().trimStart('@').ifBlank { "kuro_viewer" }}"

    val effectiveAvatarSource: String
        get() = avatarCloudUrl.ifBlank { avatarUri }
}

enum class LibraryViewMode(val label: String) {
    GRID_2("2-Col Grid"),
    GRID_3("3-Col Grid"),
    LIST("List")
}

enum class LibrarySortOption(val label: String) {
    RECENTLY_WATCHED("Last Watched"),
    ALPHABETICAL("Alphabetical"),
    UNWATCHED_COUNT("Unwatched Count"),
    DATE_ADDED("Date Added"),
    EPISODE_COUNT("Episode Count")
}

enum class LibraryFilterOption(val label: String) {
    ALL("All"),
    UNWATCHED("Unwatched"),
    STARTED("In Progress"),
    COMPLETED("Completed"),
    VIDEO_ONLY("Video"),
    AUDIO_ONLY("Audio")
}

@Immutable
data class MediaBookmark(
    val id: String,
    val mediaId: String,
    val mediaTitle: String,
    val positionMs: Long,
    val note: String,
    val createdAtMs: Long
)

@Immutable
data class SeriesGroup(
    val seriesKey: String,
    val title: String,
    val coverUrl: String,
    val bannerUrl: String,
    val synopsis: String,
    val genres: List<String>,
    val studioOrGroup: String,
    val sourceType: MediaSourceType,
    val category: String,
    val episodes: List<LibraryItem>,
    val unwatchedCount: Int,
    val resumeEpisode: LibraryItem,
    val lastUpdatedMs: Long
) {
    val totalEpisodes: Int get() = episodes.size
    val watchedCount: Int get() = episodes.count { it.isCompleted }
}

@Immutable
data class FloatingReactionEvent(
    val id: String,
    val emoji: String,
    val senderName: String,
    val createdAtMs: Long = System.currentTimeMillis()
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
    val themePreset: String = KuroThemePreset.MINT_OBSIDIAN.name,
    val audioReactiveGlow: Boolean = true,
    val lowEndMode: Boolean = false,
    val subtitleFontSizeSp: Double = 19.0,
    val subtitleOffsetMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
@Immutable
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
    val category: String = "Watching",
    val watched: Boolean = false,
    val storageProfileId: String = "",
    val storageObjectKey: String = "",
    val updatedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (lastPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val isCompleted: Boolean
        get() = watched || (durationMs > 0L && progressFraction >= 0.90f)
}

@Keep
@IgnoreExtraProperties
@Immutable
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
@Immutable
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
@Immutable
data class RoomParticipant(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val isHost: Boolean = false,
    val avatarUrl: String = "",
    val avatarPresetId: Int = 0,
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

@Immutable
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
@Immutable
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

// ==================== KURO v1.0003 ADVANCED MODELS ====================

enum class ChapterType(val label: String, val badge: String) {
    OPENING("Opening", "OP"),
    ENDING("Ending", "ED"),
    RECAP("Recap", "RECAP"),
    PREVIEW("Preview", "NEXT"),
    CHAPTER("Chapter", "CH");

    companion object {
        fun fromRaw(raw: String?): ChapterType =
            entries.firstOrNull { it.name == raw } ?: CHAPTER
    }
}

@Immutable
data class MediaChapter(
    val id: String = "",
    val title: String = "",
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val type: ChapterType = ChapterType.CHAPTER,
    val source: String = "MKV" // "MKV" or "ANISKIP"
)

enum class VideoLutPreset(
    val label: String,
    val subtitle: String,
    val contrast: Float,
    val saturation: Float,
    val warmth: Float,
    val gamma: Float,
    val oledBlackCrush: Float
) {
    ORIGINAL("Original", "Untouched source grade", 1.0f, 1.0f, 0.0f, 1.0f, 0.0f),
    ANIME_VIVID("Anime Vivid", "Crisp cel saturation & pop", 1.08f, 1.24f, 0.02f, 0.96f, 0.02f),
    OLED_CINEMA("OLED Cinema", "Deep true blacks & HDR punch", 1.14f, 1.10f, 0.03f, 0.94f, 0.05f),
    STUDIO_REC709("Studio Rec.709", "Balanced mastering curve", 1.03f, 0.98f, 0.0f, 1.02f, 0.0f),
    MANGA_NOIR("Manga Noir", "High-contrast monochrome ink", 1.26f, 0.05f, 0.0f, 0.95f, 0.06f),
    WARM_NIGHT("Warm Night", "Blue-light reduced late viewing", 0.96f, 0.92f, 0.24f, 1.04f, 0.01f);

    companion object {
        fun fromRaw(raw: String?): VideoLutPreset =
            entries.firstOrNull { it.name == raw } ?: ORIGINAL
    }
}

@Immutable
data class AudioDspConfig(
    val bassBoostStrength: Int = 0,       // 0..1000
    val virtualizerStrength: Int = 0,     // 0..1000
    val nightCompressorEnabled: Boolean = false,
    val loudnessNormalizerEnabled: Boolean = false,
    val stereoWidthPercent: Int = 100     // 50..150
)

enum class DanmakuMode(val label: String) {
    SCROLL("Scroll"),
    TOP("Top"),
    BOTTOM("Bottom");

    companion object {
        fun fromRaw(raw: String?): DanmakuMode =
            entries.firstOrNull { it.name == raw } ?: SCROLL
    }
}

@Keep
@IgnoreExtraProperties
@Immutable
data class DanmakuComment(
    @DocumentId val id: String = "",
    val mediaKey: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val text: String = "",
    val timeMs: Long = 0L,
    val colorArgb: Long = 0xFFCCFFEE,
    val mode: String = DanmakuMode.SCROLL.name,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Immutable
data class DanmakuConfig(
    val enabled: Boolean = true,
    val opacity: Float = 0.85f,
    val speedMultiplier: Float = 1.0f,
    val maxLanes: Int = 6,
    val fontSizeSp: Float = 16f
)

@Keep
@IgnoreExtraProperties
@Immutable
data class WatchPartyQueueItem(
    @DocumentId val id: String = "",
    val title: String = "",
    val mediaUrl: String = "",
    val coverUrl: String = "",
    val proposedByUid: String = "",
    val proposedByName: String = "",
    val voterUids: List<String> = emptyList(),
    val voteCount: Int = 0,
    val played: Boolean = false,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Immutable
data class NtpSyncMetrics(
    val calibrated: Boolean = false,
    val offsetMs: Long = 0L,
    val rttMs: Long = 0L,
    val jitterMs: Long = 0L,
    val sampleCount: Int = 0,
    val lastCalibratedMs: Long = 0L
)

@Immutable
data class CloudUpdateItem(
    val id: String,
    val storageProfileId: String,
    val providerBadge: String,
    val objectKey: String,
    val seriesTitle: String,
    val displayName: String,
    val episodeNumber: Int,
    val resolution: String,
    val coverUrl: String,
    val sizeBytes: Long,
    val discoveredAtMs: Long,
    val importedToLibrary: Boolean = false
)

@Immutable
data class LrcLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<LrcWord> = emptyList()
)

@Immutable
data class LrcWord(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

@Immutable
data class LanServerStatus(
    val running: Boolean = false,
    val hostIp: String = "",
    val port: Int = 0,
    val sessionToken: String = "",
    val streamUrl: String = "",
    val webCompanionUrl: String = "",
    val activeTitle: String = "",
    val connectedClients: Int = 0,
    val error: String? = null
)

@Immutable
data class DiscoveredLanRoom(
    val serviceName: String,
    val hostName: String,
    val hostIp: String,
    val port: Int,
    val roomTitle: String,
    val webUrl: String,
    val streamUrl: String
)

