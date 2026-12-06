package com.example.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.crypto.KuroCrypto
import com.example.data.model.AssOverrideMode
import com.example.data.model.AudioDspConfig
import com.example.data.model.AudioEqPreset
import com.example.data.model.DanmakuConfig
import com.example.data.model.KuroThemePreset
import com.example.data.model.LibrarySortOption
import com.example.data.model.LibraryViewMode
import com.example.data.model.LocalUserProfile
import com.example.data.model.ServerConfig
import com.example.data.model.SubtitleFontOption
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.TranscodeProfile
import com.example.data.model.VideoAspectMode
import com.example.data.model.VideoLutPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.kuroDataStore by preferencesDataStore(name = "kuro_media_prefs")

@Immutable
data class KuroLocalPrefs(
    val themePreset: KuroThemePreset = KuroThemePreset.MINT_OBSIDIAN,
    val audioReactiveGlow: Boolean = true,
    val lowEndMode: Boolean = false,
    val hardwareAcceleration: Boolean = true,
    val highRefreshRateEnabled: Boolean = true,
    val autoRotateVideo: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val backgroundAudioEnabled: Boolean = false,
    val showStatsOverlay: Boolean = false,
    val introSkipSeconds: Int = 85,
    val autoSkipOpEdEnabled: Boolean = true,
    val audioDelayMs: Long = 0L,
    val nightVolumeBoostPercent: Int = 100,
    val audioEqPreset: AudioEqPreset = AudioEqPreset.FLAT,
    val audioDsp: AudioDspConfig = AudioDspConfig(),
    val videoLutPreset: VideoLutPreset = VideoLutPreset.ORIGINAL,
    val danmakuConfig: DanmakuConfig = DanmakuConfig(),
    val vaultWifiOnly: Boolean = false,
    val autoIndexCloudEnabled: Boolean = false,
    val defaultAspectMode: VideoAspectMode = VideoAspectMode.ORIGINAL_FIT,
    val libraryViewMode: LibraryViewMode = LibraryViewMode.GRID_2,
    val librarySortOption: LibrarySortOption = LibrarySortOption.RECENTLY_WATCHED,
    val transcodeProfile: TranscodeProfile = TranscodeProfile.ORIGINAL,
    val subtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(),
    val serverConfig: ServerConfig = ServerConfig(),
    val profile: LocalUserProfile = LocalUserProfile(),
    val setupWizardCompleted: Boolean = false,
    val displayName: String = "Kuro Viewer",
    val syncVaultEnabled: Boolean = false,
    val syncVaultPassphrase: String = "",
    val syncVaultLastSyncedAtMs: Long = 0L,
    // v1.0005 Workspace Folder & Storage
    val workspaceTreeUri: String = "",
    val workspaceDisplayName: String = "",
    val autoOrganizeImportsToWorkspace: Boolean = true,
    val autoBackupToWorkspace: Boolean = true,
    // v1.0005 Transitions, Blur & Gestures
    val pageTransitionStyle: String = "SLIDE_FADE", // SLIDE_FADE, FADE_ONLY, SNAPPY_SCALE, INSTANT
    val blurEffectsEnabled: Boolean = true,
    val swipeBetweenTabsEnabled: Boolean = true,
    val swipeBetweenCategoriesEnabled: Boolean = true,
    val reduceMotionEnabled: Boolean = false,
    val showMiniPlayerProgressBar: Boolean = true,
    val confirmDestructiveActions: Boolean = true,
    // v1.0005 Player Gestures, PiP & Engine Controls
    val doubleTapSeekSeconds: Int = 10,
    val longPressSpeedMultiplier: Float = 2.0f,
    val volumeGestureEnabled: Boolean = true,
    val brightnessGestureEnabled: Boolean = true,
    val horizontalSeekGestureEnabled: Boolean = true,
    val pinchToZoomGestureEnabled: Boolean = true,
    val swipeDownToMinimizeEnabled: Boolean = true,
    val autoEnterPipOnLeave: Boolean = true,
    val minimalPipMode: Boolean = true,
    val controlsAutoHideSeconds: Int = 4,
    val rememberPlaybackSpeed: Boolean = true,
    val defaultPlaybackSpeed: Float = 1.0f,
    val autoPlayNextEpisode: Boolean = true,
    val resumeThresholdSeconds: Int = 10,
    val markWatchedPercent: Int = 90,
    val keepScreenOnInPlayer: Boolean = true,
    val showRemainingTime: Boolean = false,
    val showFilmstripPreviewOnScrub: Boolean = true,
    val seekKeyframeAccurate: Boolean = true,
    val pauseOnHeadsetUnplug: Boolean = true,
    val audioFocusDucking: Boolean = true,
    // v1.0005 Direct Torrent Server & Pre-Transcode
    val torrentAutoStartServer: Boolean = true,
    val torrentServerPort: Int = 0,
    val torrentMaxPeers: Int = 50,
    val torrentSequentialOnly: Boolean = true,
    val preTranscodeBeforePlayDefault: Boolean = false,
    val preTranscodeTargetProfile: TranscodeProfile = TranscodeProfile.H264_720P_4MBPS,
    val preTranscodeSaveToWorkspace: Boolean = true,
    // v1.0005 Notifications
    val notifyUploadProgress: Boolean = true,
    val notifyDownloadProgress: Boolean = true,
    val notifyTranscodeProgress: Boolean = true,
    val notifyTorrentServer: Boolean = true,
    // v1.0005 Library & Cloud Indexer
    val showContinueWatchingRow: Boolean = true,
    val showSeriesEpisodeBadges: Boolean = true,
    val autoEnrichAniListOnImport: Boolean = true,
    val scanSubfoldersDepth: Int = 4,
    // v1.01-beta Custom Theme Colors & Deliberate Gesture Sensitivity
    val customThemeEnabled: Boolean = false,
    val customPrimaryArgb: Long = 0xFFCCFFEE,
    val customSecondaryArgb: Long = 0xFF7CF2D2,
    val customBackgroundArgb: Long = 0xFF060B0A,
    val swipeGestureSensitivity: Float = 0.75f,
    val playerGestureSensitivity: Float = 0.75f
)

class KuroPreferences(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_preset_v2")
        val AUDIO_GLOW = booleanPreferencesKey("audio_reactive_glow")
        val LOW_END = booleanPreferencesKey("low_end_mode")
        val HW_ACCEL = booleanPreferencesKey("hardware_acceleration")
        val HIGH_REFRESH_RATE = booleanPreferencesKey("high_refresh_rate_120hz")
        val AUTO_ROTATE_VIDEO = booleanPreferencesKey("auto_rotate_video")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val BACKGROUND_AUDIO = booleanPreferencesKey("background_audio_enabled")
        val SHOW_STATS = booleanPreferencesKey("show_stats_overlay")
        val INTRO_SKIP_SEC = intPreferencesKey("intro_skip_seconds")
        val AUTO_SKIP_OP_ED = booleanPreferencesKey("auto_skip_op_ed_v3")
        val AUDIO_DELAY_MS = longPreferencesKey("audio_delay_ms")
        val VOLUME_BOOST_PCT = intPreferencesKey("night_volume_boost_pct")
        val AUDIO_EQ_PRESET = stringPreferencesKey("audio_eq_preset")
        val DSP_BASS_BOOST = intPreferencesKey("dsp_bass_boost_strength")
        val DSP_VIRTUALIZER = intPreferencesKey("dsp_virtualizer_strength")
        val DSP_NIGHT_COMPRESSOR = booleanPreferencesKey("dsp_night_compressor")
        val DSP_LOUDNESS_NORM = booleanPreferencesKey("dsp_loudness_norm")
        val VIDEO_LUT_PRESET = stringPreferencesKey("video_lut_preset_v3")
        val DANMAKU_ENABLED = booleanPreferencesKey("danmaku_enabled_v3")
        val DANMAKU_OPACITY = floatPreferencesKey("danmaku_opacity_v3")
        val DANMAKU_SPEED = floatPreferencesKey("danmaku_speed_v3")
        val DANMAKU_MAX_LANES = intPreferencesKey("danmaku_max_lanes_v3")
        val VAULT_WIFI_ONLY = booleanPreferencesKey("vault_wifi_only_v3")
        val AUTO_INDEX_CLOUD = booleanPreferencesKey("auto_index_cloud_v3")
        val ASPECT_MODE = stringPreferencesKey("default_aspect_mode")
        val LIBRARY_VIEW_MODE = stringPreferencesKey("library_view_mode")
        val LIBRARY_SORT = stringPreferencesKey("library_sort_option")
        val TRANSCODE = stringPreferencesKey("transcode_profile")

        // Subtitle Studio keys
        val SUB_ASS_OVERRIDE = stringPreferencesKey("sub_ass_override")
        val SUB_FONT_OPTION = stringPreferencesKey("sub_font_option")
        val SUB_SIZE = floatPreferencesKey("sub_size_sp")
        val SUB_COLOR = longPreferencesKey("sub_color_argb")
        val SUB_OUTLINE = booleanPreferencesKey("sub_outline")
        val SUB_OUTLINE_COLOR = longPreferencesKey("sub_outline_color_argb")
        val SUB_OUTLINE_WIDTH = floatPreferencesKey("sub_outline_width_dp")
        val SUB_SHADOW_DEPTH = floatPreferencesKey("sub_shadow_depth_dp")
        val SUB_SHADOW_OPACITY = floatPreferencesKey("sub_shadow_opacity")
        val SUB_BG_COLOR = longPreferencesKey("sub_bg_color_argb")
        val SUB_BG_OPACITY = floatPreferencesKey("sub_bg_opacity")
        val SUB_BOLD = booleanPreferencesKey("sub_bold")
        val SUB_BOTTOM_PAD = floatPreferencesKey("sub_bottom_pad_dp")
        val SUB_TOP_PAD = floatPreferencesKey("sub_top_pad_dp")
        val SUB_LINE_SPACING = floatPreferencesKey("sub_line_spacing")
        val SUB_OFFSET = longPreferencesKey("sub_offset_ms")
        val SUB_DUAL_ENABLED = booleanPreferencesKey("sub_dual_enabled")

        // Legacy / Worker / VPS / P2P Server Config
        val R2_URL = stringPreferencesKey("server_r2_url")
        val R2_WORKER_URL = stringPreferencesKey("server_r2_worker_url")
        val VPS_URL = stringPreferencesKey("server_vps_url")
        val P2P_URL = stringPreferencesKey("server_p2p_url")
        val JWT_ENC = stringPreferencesKey("server_jwt_encrypted")

        // Account-free Local Profile & Setup Wizard
        val PROFILE_ID = stringPreferencesKey("local_profile_id")
        val PROFILE_USERNAME = stringPreferencesKey("local_profile_username")
        val PROFILE_DISPLAY_NAME = stringPreferencesKey("display_name")
        val PROFILE_BIO = stringPreferencesKey("local_profile_bio")
        val PROFILE_AVATAR_URI = stringPreferencesKey("local_profile_avatar_uri")
        val PROFILE_AVATAR_CLOUD_URL = stringPreferencesKey("local_profile_avatar_cloud_url")
        val PROFILE_AVATAR_PRESET = intPreferencesKey("local_profile_avatar_preset")
        val PROFILE_CREATED_AT = longPreferencesKey("local_profile_created_at")
        val PROFILE_WATCH_TIME_MS = longPreferencesKey("local_profile_watch_time_ms")
        val PROFILE_EPS_COMPLETED = intPreferencesKey("local_profile_eps_completed")
        val PROFILE_STREAK_DAYS = intPreferencesKey("local_profile_streak_days")
        val PROFILE_LAST_DAY_KEY = stringPreferencesKey("local_profile_last_day_key")
        val SETUP_WIZARD_DONE = booleanPreferencesKey("setup_wizard_completed_v10002")

        // Shared Cross-Device Passphrase Sync Vault (v1.0004)
        val SYNC_VAULT_ENABLED = booleanPreferencesKey("sync_vault_enabled_v1")
        val SYNC_VAULT_PASSPHRASE_ENC = stringPreferencesKey("sync_vault_passphrase_enc_v1")
        val SYNC_VAULT_LAST_SYNCED = longPreferencesKey("sync_vault_last_synced_ms_v1")

        // v1.0005 Workspace, Transitions, Blur, Gestures, Torrent, Pre-Transcode & Notifications
        val WORKSPACE_TREE_URI = stringPreferencesKey("workspace_tree_uri_v5")
        val WORKSPACE_DISPLAY_NAME = stringPreferencesKey("workspace_display_name_v5")
        val AUTO_ORGANIZE_IMPORTS = booleanPreferencesKey("auto_organize_imports_v5")
        val AUTO_BACKUP_WORKSPACE = booleanPreferencesKey("auto_backup_workspace_v5")
        val PAGE_TRANSITION_STYLE = stringPreferencesKey("page_transition_style_v5")
        val BLUR_EFFECTS_ENABLED = booleanPreferencesKey("blur_effects_enabled_v5")
        val SWIPE_TABS_ENABLED = booleanPreferencesKey("swipe_tabs_enabled_v5")
        val SWIPE_CATEGORIES_ENABLED = booleanPreferencesKey("swipe_categories_enabled_v5")
        val REDUCE_MOTION_ENABLED = booleanPreferencesKey("reduce_motion_enabled_v5")
        val MINI_PLAYER_PROGRESS_BAR = booleanPreferencesKey("mini_player_progress_bar_v5")
        val CONFIRM_DESTRUCTIVE = booleanPreferencesKey("confirm_destructive_v5")
        val DOUBLE_TAP_SEEK_SEC = intPreferencesKey("double_tap_seek_sec_v5")
        val LONG_PRESS_SPEED = floatPreferencesKey("long_press_speed_v5")
        val VOLUME_GESTURE = booleanPreferencesKey("volume_gesture_v5")
        val BRIGHTNESS_GESTURE = booleanPreferencesKey("brightness_gesture_v5")
        val HORIZ_SEEK_GESTURE = booleanPreferencesKey("horiz_seek_gesture_v5")
        val PINCH_ZOOM_GESTURE = booleanPreferencesKey("pinch_zoom_gesture_v5")
        val SWIPE_DOWN_MINIMIZE = booleanPreferencesKey("swipe_down_minimize_v5")
        val AUTO_ENTER_PIP = booleanPreferencesKey("auto_enter_pip_v5")
        val MINIMAL_PIP_MODE = booleanPreferencesKey("minimal_pip_mode_v5")
        val CONTROLS_AUTO_HIDE_SEC = intPreferencesKey("controls_auto_hide_sec_v5")
        val REMEMBER_SPEED = booleanPreferencesKey("remember_speed_v5")
        val DEFAULT_SPEED = floatPreferencesKey("default_speed_v5")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next_v5")
        val RESUME_THRESHOLD_SEC = intPreferencesKey("resume_threshold_sec_v5")
        val MARK_WATCHED_PCT = intPreferencesKey("mark_watched_pct_v5")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on_v5")
        val SHOW_REMAINING_TIME = booleanPreferencesKey("show_remaining_time_v5")
        val SHOW_FILMSTRIP_SCRUB = booleanPreferencesKey("show_filmstrip_scrub_v5")
        val SEEK_KEYFRAME_ACCURATE = booleanPreferencesKey("seek_keyframe_accurate_v5")
        val PAUSE_HEADSET_UNPLUG = booleanPreferencesKey("pause_headset_unplug_v5")
        val AUDIO_FOCUS_DUCKING = booleanPreferencesKey("audio_focus_ducking_v5")
        val TORRENT_AUTO_SERVER = booleanPreferencesKey("torrent_auto_server_v5")
        val TORRENT_SERVER_PORT = intPreferencesKey("torrent_server_port_v5")
        val TORRENT_MAX_PEERS = intPreferencesKey("torrent_max_peers_v5")
        val TORRENT_SEQUENTIAL = booleanPreferencesKey("torrent_sequential_v5")
        val PRE_TRANSCODE_DEFAULT = booleanPreferencesKey("pre_transcode_default_v5")
        val PRE_TRANSCODE_PROFILE = stringPreferencesKey("pre_transcode_profile_v5")
        val PRE_TRANSCODE_SAVE_WS = booleanPreferencesKey("pre_transcode_save_ws_v5")
        val NOTIFY_UPLOAD = booleanPreferencesKey("notify_upload_v5")
        val NOTIFY_DOWNLOAD = booleanPreferencesKey("notify_download_v5")
        val NOTIFY_TRANSCODE = booleanPreferencesKey("notify_transcode_v5")
        val NOTIFY_TORRENT = booleanPreferencesKey("notify_torrent_v5")
        val SHOW_CONTINUE_ROW = booleanPreferencesKey("show_continue_row_v5")
        val SHOW_EPISODE_BADGES = booleanPreferencesKey("show_episode_badges_v5")
        val AUTO_ENRICH_ANILIST = booleanPreferencesKey("auto_enrich_anilist_v5")
        val SCAN_SUBFOLDERS_DEPTH = intPreferencesKey("scan_subfolders_depth_v5")
        // v1.01-beta Custom Theme & Gesture Sensitivity
        val CUSTOM_THEME_ENABLED = booleanPreferencesKey("custom_theme_enabled_v6")
        val CUSTOM_PRIMARY_ARGB = longPreferencesKey("custom_primary_argb_v6")
        val CUSTOM_SECONDARY_ARGB = longPreferencesKey("custom_secondary_argb_v6")
        val CUSTOM_BACKGROUND_ARGB = longPreferencesKey("custom_background_argb_v6")
        val SWIPE_GESTURE_SENSITIVITY = floatPreferencesKey("swipe_gesture_sensitivity_v6")
        val PLAYER_GESTURE_SENSITIVITY = floatPreferencesKey("player_gesture_sensitivity_v6")
    }

    val prefsFlow: Flow<KuroLocalPrefs> = context.kuroDataStore.data.map { p ->
        val displayName = p[Keys.PROFILE_DISPLAY_NAME]?.takeIf { it.isNotBlank() } ?: "Kuro Viewer"
        val username = p[Keys.PROFILE_USERNAME]?.takeIf { it.isNotBlank() }
            ?: sanitizeUsername(displayName)
        val profile = LocalUserProfile(
            profileId = p[Keys.PROFILE_ID].orEmpty(),
            username = username,
            displayName = displayName,
            bio = p[Keys.PROFILE_BIO] ?: "Watching in 120Hz Mint Obsidian",
            avatarUri = p[Keys.PROFILE_AVATAR_URI].orEmpty(),
            avatarCloudUrl = p[Keys.PROFILE_AVATAR_CLOUD_URL].orEmpty(),
            avatarPresetId = p[Keys.PROFILE_AVATAR_PRESET] ?: 0,
            createdAtMs = p[Keys.PROFILE_CREATED_AT] ?: System.currentTimeMillis(),
            totalWatchTimeMs = p[Keys.PROFILE_WATCH_TIME_MS] ?: 0L,
            episodesCompleted = p[Keys.PROFILE_EPS_COMPLETED] ?: 0,
            watchStreakDays = (p[Keys.PROFILE_STREAK_DAYS] ?: 1).coerceAtLeast(1),
            lastWatchedDayKey = p[Keys.PROFILE_LAST_DAY_KEY].orEmpty()
        )
        KuroLocalPrefs(
            themePreset = KuroThemePreset.fromRaw(p[Keys.THEME]),
            audioReactiveGlow = p[Keys.AUDIO_GLOW] ?: true,
            lowEndMode = p[Keys.LOW_END] ?: false,
            hardwareAcceleration = p[Keys.HW_ACCEL] ?: true,
            highRefreshRateEnabled = p[Keys.HIGH_REFRESH_RATE] ?: true,
            autoRotateVideo = p[Keys.AUTO_ROTATE_VIDEO] ?: true,
            hapticsEnabled = p[Keys.HAPTICS_ENABLED] ?: true,
            backgroundAudioEnabled = p[Keys.BACKGROUND_AUDIO] ?: false,
            showStatsOverlay = p[Keys.SHOW_STATS] ?: false,
            introSkipSeconds = (p[Keys.INTRO_SKIP_SEC] ?: 85).coerceIn(15, 180),
            autoSkipOpEdEnabled = p[Keys.AUTO_SKIP_OP_ED] ?: true,
            audioDelayMs = (p[Keys.AUDIO_DELAY_MS] ?: 0L).coerceIn(-5000L, 5000L),
            nightVolumeBoostPercent = (p[Keys.VOLUME_BOOST_PCT] ?: 100).coerceIn(100, 200),
            audioEqPreset = AudioEqPreset.fromRaw(p[Keys.AUDIO_EQ_PRESET]),
            audioDsp = AudioDspConfig(
                bassBoostStrength = (p[Keys.DSP_BASS_BOOST] ?: 0).coerceIn(0, 1000),
                virtualizerStrength = (p[Keys.DSP_VIRTUALIZER] ?: 0).coerceIn(0, 1000),
                nightCompressorEnabled = p[Keys.DSP_NIGHT_COMPRESSOR] ?: false,
                loudnessNormalizerEnabled = p[Keys.DSP_LOUDNESS_NORM] ?: false
            ),
            videoLutPreset = VideoLutPreset.fromRaw(p[Keys.VIDEO_LUT_PRESET]),
            danmakuConfig = DanmakuConfig(
                enabled = p[Keys.DANMAKU_ENABLED] ?: true,
                opacity = (p[Keys.DANMAKU_OPACITY] ?: 0.85f).coerceIn(0.2f, 1f),
                speedMultiplier = (p[Keys.DANMAKU_SPEED] ?: 1.0f).coerceIn(0.6f, 1.8f),
                maxLanes = (p[Keys.DANMAKU_MAX_LANES] ?: 6).coerceIn(2, 10)
            ),
            vaultWifiOnly = p[Keys.VAULT_WIFI_ONLY] ?: false,
            autoIndexCloudEnabled = p[Keys.AUTO_INDEX_CLOUD] ?: false,
            defaultAspectMode = VideoAspectMode.fromRaw(p[Keys.ASPECT_MODE]),
            libraryViewMode = LibraryViewMode.entries.firstOrNull { it.name == p[Keys.LIBRARY_VIEW_MODE] }
                ?: LibraryViewMode.GRID_2,
            librarySortOption = LibrarySortOption.entries.firstOrNull { it.name == p[Keys.LIBRARY_SORT] }
                ?: LibrarySortOption.RECENTLY_WATCHED,
            transcodeProfile = TranscodeProfile.entries.firstOrNull { it.name == p[Keys.TRANSCODE] }
                ?: TranscodeProfile.ORIGINAL,
            subtitleStyle = SubtitleStyleConfig(
                assOverrideMode = AssOverrideMode.fromRaw(p[Keys.SUB_ASS_OVERRIDE]),
                fontOption = SubtitleFontOption.fromRaw(p[Keys.SUB_FONT_OPTION]),
                fontSizeSp = (p[Keys.SUB_SIZE] ?: 19f).coerceIn(12f, 44f),
                textColorArgb = p[Keys.SUB_COLOR] ?: 0xFFFFFFFF,
                outlineEnabled = p[Keys.SUB_OUTLINE] ?: true,
                outlineColorArgb = p[Keys.SUB_OUTLINE_COLOR] ?: 0xFF000000,
                outlineWidthDp = (p[Keys.SUB_OUTLINE_WIDTH] ?: 2.0f).coerceIn(0f, 6f),
                shadowDepthDp = (p[Keys.SUB_SHADOW_DEPTH] ?: 2.0f).coerceIn(0f, 6f),
                shadowOpacity = (p[Keys.SUB_SHADOW_OPACITY] ?: 0.75f).coerceIn(0f, 1f),
                backgroundColorArgb = p[Keys.SUB_BG_COLOR] ?: 0xFF000000,
                backgroundOpacity = (p[Keys.SUB_BG_OPACITY] ?: 0.0f).coerceIn(0f, 0.95f),
                boldText = p[Keys.SUB_BOLD] ?: false,
                bottomPaddingDp = (p[Keys.SUB_BOTTOM_PAD] ?: 28f).coerceIn(4f, 120f),
                topPaddingDp = (p[Keys.SUB_TOP_PAD] ?: 20f).coerceIn(4f, 120f),
                lineSpacingMultiplier = (p[Keys.SUB_LINE_SPACING] ?: 1.12f).coerceIn(0.9f, 1.8f),
                syncOffsetMs = (p[Keys.SUB_OFFSET] ?: 0L).coerceIn(-15_000L, 15_000L),
                dualSubtitleEnabled = p[Keys.SUB_DUAL_ENABLED] ?: false
            ),
            serverConfig = ServerConfig(
                r2BaseUrl = p[Keys.R2_URL].orEmpty(),
                r2WorkerBaseUrl = p[Keys.R2_WORKER_URL].orEmpty(),
                vpsBaseUrl = p[Keys.VPS_URL].orEmpty(),
                p2pBridgeUrl = p[Keys.P2P_URL].orEmpty(),
                jwtToken = KuroCrypto.decryptSecretString(p[Keys.JWT_ENC].orEmpty())
            ),
            profile = profile,
            setupWizardCompleted = p[Keys.SETUP_WIZARD_DONE] ?: false,
            displayName = displayName,
            syncVaultEnabled = p[Keys.SYNC_VAULT_ENABLED] ?: false,
            syncVaultPassphrase = KuroCrypto.decryptSecretString(p[Keys.SYNC_VAULT_PASSPHRASE_ENC].orEmpty()),
            syncVaultLastSyncedAtMs = p[Keys.SYNC_VAULT_LAST_SYNCED] ?: 0L,
            workspaceTreeUri = p[Keys.WORKSPACE_TREE_URI].orEmpty(),
            workspaceDisplayName = p[Keys.WORKSPACE_DISPLAY_NAME].orEmpty(),
            autoOrganizeImportsToWorkspace = p[Keys.AUTO_ORGANIZE_IMPORTS] ?: true,
            autoBackupToWorkspace = p[Keys.AUTO_BACKUP_WORKSPACE] ?: true,
            pageTransitionStyle = p[Keys.PAGE_TRANSITION_STYLE] ?: "SLIDE_FADE",
            blurEffectsEnabled = p[Keys.BLUR_EFFECTS_ENABLED] ?: true,
            swipeBetweenTabsEnabled = p[Keys.SWIPE_TABS_ENABLED] ?: true,
            swipeBetweenCategoriesEnabled = p[Keys.SWIPE_CATEGORIES_ENABLED] ?: true,
            reduceMotionEnabled = p[Keys.REDUCE_MOTION_ENABLED] ?: false,
            showMiniPlayerProgressBar = p[Keys.MINI_PLAYER_PROGRESS_BAR] ?: true,
            confirmDestructiveActions = p[Keys.CONFIRM_DESTRUCTIVE] ?: true,
            doubleTapSeekSeconds = (p[Keys.DOUBLE_TAP_SEEK_SEC] ?: 10).coerceIn(5, 60),
            longPressSpeedMultiplier = (p[Keys.LONG_PRESS_SPEED] ?: 2.0f).coerceIn(1.25f, 3.0f),
            volumeGestureEnabled = p[Keys.VOLUME_GESTURE] ?: true,
            brightnessGestureEnabled = p[Keys.BRIGHTNESS_GESTURE] ?: true,
            horizontalSeekGestureEnabled = p[Keys.HORIZ_SEEK_GESTURE] ?: true,
            pinchToZoomGestureEnabled = p[Keys.PINCH_ZOOM_GESTURE] ?: true,
            swipeDownToMinimizeEnabled = p[Keys.SWIPE_DOWN_MINIMIZE] ?: true,
            autoEnterPipOnLeave = p[Keys.AUTO_ENTER_PIP] ?: true,
            minimalPipMode = p[Keys.MINIMAL_PIP_MODE] ?: true,
            controlsAutoHideSeconds = (p[Keys.CONTROLS_AUTO_HIDE_SEC] ?: 4).coerceIn(2, 12),
            rememberPlaybackSpeed = p[Keys.REMEMBER_SPEED] ?: true,
            defaultPlaybackSpeed = (p[Keys.DEFAULT_SPEED] ?: 1.0f).coerceIn(0.5f, 2.5f),
            autoPlayNextEpisode = p[Keys.AUTO_PLAY_NEXT] ?: true,
            resumeThresholdSeconds = (p[Keys.RESUME_THRESHOLD_SEC] ?: 10).coerceIn(0, 60),
            markWatchedPercent = (p[Keys.MARK_WATCHED_PCT] ?: 90).coerceIn(75, 98),
            keepScreenOnInPlayer = p[Keys.KEEP_SCREEN_ON] ?: true,
            showRemainingTime = p[Keys.SHOW_REMAINING_TIME] ?: false,
            showFilmstripPreviewOnScrub = p[Keys.SHOW_FILMSTRIP_SCRUB] ?: true,
            seekKeyframeAccurate = p[Keys.SEEK_KEYFRAME_ACCURATE] ?: true,
            pauseOnHeadsetUnplug = p[Keys.PAUSE_HEADSET_UNPLUG] ?: true,
            audioFocusDucking = p[Keys.AUDIO_FOCUS_DUCKING] ?: true,
            torrentAutoStartServer = p[Keys.TORRENT_AUTO_SERVER] ?: true,
            torrentServerPort = (p[Keys.TORRENT_SERVER_PORT] ?: 0).coerceIn(0, 65535),
            torrentMaxPeers = (p[Keys.TORRENT_MAX_PEERS] ?: 50).coerceIn(10, 200),
            torrentSequentialOnly = p[Keys.TORRENT_SEQUENTIAL] ?: true,
            preTranscodeBeforePlayDefault = p[Keys.PRE_TRANSCODE_DEFAULT] ?: false,
            preTranscodeTargetProfile = TranscodeProfile.entries.firstOrNull { it.name == p[Keys.PRE_TRANSCODE_PROFILE] }
                ?: TranscodeProfile.H264_720P_4MBPS,
            preTranscodeSaveToWorkspace = p[Keys.PRE_TRANSCODE_SAVE_WS] ?: true,
            notifyUploadProgress = p[Keys.NOTIFY_UPLOAD] ?: true,
            notifyDownloadProgress = p[Keys.NOTIFY_DOWNLOAD] ?: true,
            notifyTranscodeProgress = p[Keys.NOTIFY_TRANSCODE] ?: true,
            notifyTorrentServer = p[Keys.NOTIFY_TORRENT] ?: true,
            showContinueWatchingRow = p[Keys.SHOW_CONTINUE_ROW] ?: true,
            showSeriesEpisodeBadges = p[Keys.SHOW_EPISODE_BADGES] ?: true,
            autoEnrichAniListOnImport = p[Keys.AUTO_ENRICH_ANILIST] ?: true,
            scanSubfoldersDepth = (p[Keys.SCAN_SUBFOLDERS_DEPTH] ?: 4).coerceIn(1, 8),
            customThemeEnabled = p[Keys.CUSTOM_THEME_ENABLED] ?: false,
            customPrimaryArgb = p[Keys.CUSTOM_PRIMARY_ARGB] ?: 0xFFCCFFEE,
            customSecondaryArgb = p[Keys.CUSTOM_SECONDARY_ARGB] ?: 0xFF7CF2D2,
            customBackgroundArgb = p[Keys.CUSTOM_BACKGROUND_ARGB] ?: 0xFF060B0A,
            swipeGestureSensitivity = (p[Keys.SWIPE_GESTURE_SENSITIVITY] ?: 0.75f).coerceIn(0.45f, 1.4f),
            playerGestureSensitivity = (p[Keys.PLAYER_GESTURE_SENSITIVITY] ?: 0.75f).coerceIn(0.45f, 1.4f)
        )
    }

    suspend fun getOrCreateProfileId(): String {
        val current = context.kuroDataStore.data.first()[Keys.PROFILE_ID]
        if (!current.isNullOrBlank() && current.matches(Regex("^(kuro|guest)_[a-zA-Z0-9_\\-]{6,48}$"))) {
            return current
        }
        val generated = "kuro_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val now = System.currentTimeMillis()
        context.kuroDataStore.edit {
            it[Keys.PROFILE_ID] = generated
            if (it[Keys.PROFILE_CREATED_AT] == null) {
                it[Keys.PROFILE_CREATED_AT] = now
            }
        }
        return generated
    }

    suspend fun saveLocalProfile(
        username: String,
        displayName: String,
        bio: String,
        avatarUri: String,
        avatarPresetId: Int
    ) {
        val safeUser = sanitizeUsername(username)
        val safeDisplay = displayName.trim().ifBlank { safeUser }.take(48)
        val safeBio = bio.trim().take(140)
        context.kuroDataStore.edit {
            it[Keys.PROFILE_USERNAME] = safeUser
            it[Keys.PROFILE_DISPLAY_NAME] = safeDisplay
            it[Keys.PROFILE_BIO] = safeBio
            it[Keys.PROFILE_AVATAR_URI] = avatarUri.trim().take(512)
            it[Keys.PROFILE_AVATAR_PRESET] = avatarPresetId.coerceIn(0, 7)
        }
    }

    suspend fun recordWatchAnalytics(deltaWatchMs: Long, completedEpisode: Boolean, dayKey: String) {
        context.kuroDataStore.edit { p ->
            val curMs = p[Keys.PROFILE_WATCH_TIME_MS] ?: 0L
            p[Keys.PROFILE_WATCH_TIME_MS] = (curMs + deltaWatchMs.coerceAtLeast(0L)).coerceAtLeast(0L)
            if (completedEpisode) {
                p[Keys.PROFILE_EPS_COMPLETED] = (p[Keys.PROFILE_EPS_COMPLETED] ?: 0) + 1
            }
            val prevDay = p[Keys.PROFILE_LAST_DAY_KEY].orEmpty()
            if (prevDay != dayKey) {
                val curStreak = p[Keys.PROFILE_STREAK_DAYS] ?: 0
                p[Keys.PROFILE_STREAK_DAYS] = (curStreak + 1).coerceAtLeast(1)
                p[Keys.PROFILE_LAST_DAY_KEY] = dayKey
            }
        }
    }

    suspend fun setSetupWizardCompleted(completed: Boolean) {
        context.kuroDataStore.edit { it[Keys.SETUP_WIZARD_DONE] = completed }
    }

    suspend fun setThemePreset(preset: KuroThemePreset) {
        context.kuroDataStore.edit { it[Keys.THEME] = preset.name }
    }

    suspend fun setAudioReactiveGlow(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.AUDIO_GLOW] = enabled }
    }

    suspend fun setLowEndMode(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.LOW_END] = enabled }
    }

    suspend fun setHardwareAcceleration(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.HW_ACCEL] = enabled }
    }

    suspend fun setHighRefreshRateEnabled(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.HIGH_REFRESH_RATE] = enabled }
    }

    suspend fun setAutoRotateVideo(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.AUTO_ROTATE_VIDEO] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setBackgroundAudioEnabled(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.BACKGROUND_AUDIO] = enabled }
    }

    suspend fun setShowStatsOverlay(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.SHOW_STATS] = enabled }
    }

    suspend fun setIntroSkipSeconds(seconds: Int) {
        context.kuroDataStore.edit { it[Keys.INTRO_SKIP_SEC] = seconds.coerceIn(15, 180) }
    }

    suspend fun setAutoSkipOpEdEnabled(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.AUTO_SKIP_OP_ED] = enabled }
    }

    suspend fun setAudioDspConfig(config: AudioDspConfig) {
        context.kuroDataStore.edit {
            it[Keys.DSP_BASS_BOOST] = config.bassBoostStrength.coerceIn(0, 1000)
            it[Keys.DSP_VIRTUALIZER] = config.virtualizerStrength.coerceIn(0, 1000)
            it[Keys.DSP_NIGHT_COMPRESSOR] = config.nightCompressorEnabled
            it[Keys.DSP_LOUDNESS_NORM] = config.loudnessNormalizerEnabled
        }
    }

    suspend fun setVideoLutPreset(preset: VideoLutPreset) {
        context.kuroDataStore.edit { it[Keys.VIDEO_LUT_PRESET] = preset.name }
    }

    suspend fun saveDanmakuConfig(config: DanmakuConfig) {
        context.kuroDataStore.edit {
            it[Keys.DANMAKU_ENABLED] = config.enabled
            it[Keys.DANMAKU_OPACITY] = config.opacity.coerceIn(0.2f, 1f)
            it[Keys.DANMAKU_SPEED] = config.speedMultiplier.coerceIn(0.6f, 1.8f)
            it[Keys.DANMAKU_MAX_LANES] = config.maxLanes.coerceIn(2, 10)
        }
    }

    suspend fun setVaultWifiOnly(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.VAULT_WIFI_ONLY] = enabled }
    }

    suspend fun setAutoIndexCloudEnabled(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.AUTO_INDEX_CLOUD] = enabled }
    }

    suspend fun setAudioDelayMs(delayMs: Long) {
        context.kuroDataStore.edit { it[Keys.AUDIO_DELAY_MS] = delayMs.coerceIn(-5000L, 5000L) }
    }

    suspend fun setNightVolumeBoostPercent(percent: Int) {
        context.kuroDataStore.edit { it[Keys.VOLUME_BOOST_PCT] = percent.coerceIn(100, 200) }
    }

    suspend fun setAudioEqPreset(preset: AudioEqPreset) {
        context.kuroDataStore.edit { it[Keys.AUDIO_EQ_PRESET] = preset.name }
    }

    suspend fun setDefaultAspectMode(mode: VideoAspectMode) {
        context.kuroDataStore.edit { it[Keys.ASPECT_MODE] = mode.name }
    }

    suspend fun setLibraryViewMode(mode: LibraryViewMode) {
        context.kuroDataStore.edit { it[Keys.LIBRARY_VIEW_MODE] = mode.name }
    }

    suspend fun setLibrarySortOption(sort: LibrarySortOption) {
        context.kuroDataStore.edit { it[Keys.LIBRARY_SORT] = sort.name }
    }

    suspend fun setTranscodeProfile(profile: TranscodeProfile) {
        context.kuroDataStore.edit { it[Keys.TRANSCODE] = profile.name }
    }

    suspend fun setDisplayName(name: String) {
        val clean = name.trim().take(48)
        if (clean.isEmpty()) return
        context.kuroDataStore.edit { it[Keys.PROFILE_DISPLAY_NAME] = clean }
    }

    suspend fun saveSubtitleStyle(style: SubtitleStyleConfig) {
        context.kuroDataStore.edit {
            it[Keys.SUB_ASS_OVERRIDE] = style.assOverrideMode.name
            it[Keys.SUB_FONT_OPTION] = style.fontOption.name
            it[Keys.SUB_SIZE] = style.fontSizeSp.coerceIn(12f, 44f)
            it[Keys.SUB_COLOR] = style.textColorArgb
            it[Keys.SUB_OUTLINE] = style.outlineEnabled
            it[Keys.SUB_OUTLINE_COLOR] = style.outlineColorArgb
            it[Keys.SUB_OUTLINE_WIDTH] = style.outlineWidthDp.coerceIn(0f, 6f)
            it[Keys.SUB_SHADOW_DEPTH] = style.shadowDepthDp.coerceIn(0f, 6f)
            it[Keys.SUB_SHADOW_OPACITY] = style.shadowOpacity.coerceIn(0f, 1f)
            it[Keys.SUB_BG_COLOR] = style.backgroundColorArgb
            it[Keys.SUB_BG_OPACITY] = style.backgroundOpacity.coerceIn(0f, 0.95f)
            it[Keys.SUB_BOLD] = style.boldText
            it[Keys.SUB_BOTTOM_PAD] = style.bottomPaddingDp.coerceIn(4f, 120f)
            it[Keys.SUB_TOP_PAD] = style.topPaddingDp.coerceIn(4f, 120f)
            it[Keys.SUB_LINE_SPACING] = style.lineSpacingMultiplier.coerceIn(0.9f, 1.8f)
            it[Keys.SUB_OFFSET] = style.syncOffsetMs.coerceIn(-15_000L, 15_000L)
            it[Keys.SUB_DUAL_ENABLED] = style.dualSubtitleEnabled
        }
    }

    suspend fun saveServerConfig(config: ServerConfig) {
        val encJwt = KuroCrypto.encryptSecretString(config.jwtToken.trim())
        context.kuroDataStore.edit {
            it[Keys.R2_URL] = config.r2BaseUrl.trim()
            it[Keys.R2_WORKER_URL] = config.r2WorkerBaseUrl.trim()
            it[Keys.VPS_URL] = config.vpsBaseUrl.trim()
            it[Keys.P2P_URL] = config.p2pBridgeUrl.trim()
            it[Keys.JWT_ENC] = encJwt
        }
    }

    suspend fun saveSyncVaultConfig(enabled: Boolean, passphrase: String, lastSyncedAtMs: Long = System.currentTimeMillis()) {
        val encPassphrase = if (enabled && passphrase.isNotBlank()) {
            KuroCrypto.encryptSecretString(passphrase.trim())
        } else {
            ""
        }
        context.kuroDataStore.edit {
            it[Keys.SYNC_VAULT_ENABLED] = enabled && encPassphrase.isNotEmpty()
            it[Keys.SYNC_VAULT_PASSPHRASE_ENC] = encPassphrase
            if (lastSyncedAtMs > 0L) {
                it[Keys.SYNC_VAULT_LAST_SYNCED] = lastSyncedAtMs
            }
        }
    }

    suspend fun updateSyncVaultLastSynced(timestampMs: Long) {
        context.kuroDataStore.edit {
            it[Keys.SYNC_VAULT_LAST_SYNCED] = timestampMs.coerceAtLeast(0L)
        }
    }

    // ─── v1.0005 EXTENDED SETTINGS SETTERS ───

    suspend fun saveWorkspaceFolder(treeUri: String, displayName: String) {
        context.kuroDataStore.edit {
            it[Keys.WORKSPACE_TREE_URI] = treeUri.trim()
            it[Keys.WORKSPACE_DISPLAY_NAME] = displayName.trim().take(80)
        }
    }

    suspend fun setBooleanSetting(keyName: String, value: Boolean) {
        context.kuroDataStore.edit { p ->
            when (keyName) {
                "auto_organize_imports" -> p[Keys.AUTO_ORGANIZE_IMPORTS] = value
                "auto_backup_workspace" -> p[Keys.AUTO_BACKUP_WORKSPACE] = value
                "blur_effects" -> p[Keys.BLUR_EFFECTS_ENABLED] = value
                "swipe_tabs" -> p[Keys.SWIPE_TABS_ENABLED] = value
                "swipe_categories" -> p[Keys.SWIPE_CATEGORIES_ENABLED] = value
                "reduce_motion" -> p[Keys.REDUCE_MOTION_ENABLED] = value
                "mini_player_progress" -> p[Keys.MINI_PLAYER_PROGRESS_BAR] = value
                "confirm_destructive" -> p[Keys.CONFIRM_DESTRUCTIVE] = value
                "volume_gesture" -> p[Keys.VOLUME_GESTURE] = value
                "brightness_gesture" -> p[Keys.BRIGHTNESS_GESTURE] = value
                "horiz_seek_gesture" -> p[Keys.HORIZ_SEEK_GESTURE] = value
                "pinch_zoom_gesture" -> p[Keys.PINCH_ZOOM_GESTURE] = value
                "swipe_down_minimize" -> p[Keys.SWIPE_DOWN_MINIMIZE] = value
                "auto_enter_pip" -> p[Keys.AUTO_ENTER_PIP] = value
                "minimal_pip_mode" -> p[Keys.MINIMAL_PIP_MODE] = value
                "remember_speed" -> p[Keys.REMEMBER_SPEED] = value
                "auto_play_next" -> p[Keys.AUTO_PLAY_NEXT] = value
                "keep_screen_on" -> p[Keys.KEEP_SCREEN_ON] = value
                "show_remaining_time" -> p[Keys.SHOW_REMAINING_TIME] = value
                "show_filmstrip_scrub" -> p[Keys.SHOW_FILMSTRIP_SCRUB] = value
                "seek_keyframe_accurate" -> p[Keys.SEEK_KEYFRAME_ACCURATE] = value
                "pause_headset_unplug" -> p[Keys.PAUSE_HEADSET_UNPLUG] = value
                "audio_focus_ducking" -> p[Keys.AUDIO_FOCUS_DUCKING] = value
                "torrent_auto_server" -> p[Keys.TORRENT_AUTO_SERVER] = value
                "torrent_sequential" -> p[Keys.TORRENT_SEQUENTIAL] = value
                "pre_transcode_default" -> p[Keys.PRE_TRANSCODE_DEFAULT] = value
                "pre_transcode_save_ws" -> p[Keys.PRE_TRANSCODE_SAVE_WS] = value
                "notify_upload" -> p[Keys.NOTIFY_UPLOAD] = value
                "notify_download" -> p[Keys.NOTIFY_DOWNLOAD] = value
                "notify_transcode" -> p[Keys.NOTIFY_TRANSCODE] = value
                "notify_torrent" -> p[Keys.NOTIFY_TORRENT] = value
                "show_continue_row" -> p[Keys.SHOW_CONTINUE_ROW] = value
                "show_episode_badges" -> p[Keys.SHOW_EPISODE_BADGES] = value
                "auto_enrich_anilist" -> p[Keys.AUTO_ENRICH_ANILIST] = value
                "custom_theme_enabled" -> p[Keys.CUSTOM_THEME_ENABLED] = value
            }
        }
    }

    suspend fun setIntSetting(keyName: String, value: Int) {
        context.kuroDataStore.edit { p ->
            when (keyName) {
                "double_tap_seek" -> p[Keys.DOUBLE_TAP_SEEK_SEC] = value.coerceIn(5, 60)
                "controls_auto_hide" -> p[Keys.CONTROLS_AUTO_HIDE_SEC] = value.coerceIn(2, 12)
                "resume_threshold" -> p[Keys.RESUME_THRESHOLD_SEC] = value.coerceIn(0, 60)
                "mark_watched_pct" -> p[Keys.MARK_WATCHED_PCT] = value.coerceIn(75, 98)
                "torrent_server_port" -> p[Keys.TORRENT_SERVER_PORT] = value.coerceIn(0, 65535)
                "torrent_max_peers" -> p[Keys.TORRENT_MAX_PEERS] = value.coerceIn(10, 200)
                "scan_subfolders_depth" -> p[Keys.SCAN_SUBFOLDERS_DEPTH] = value.coerceIn(1, 8)
            }
        }
    }

    suspend fun setFloatSetting(keyName: String, value: Float) {
        context.kuroDataStore.edit { p ->
            when (keyName) {
                "long_press_speed" -> p[Keys.LONG_PRESS_SPEED] = value.coerceIn(1.25f, 3.0f)
                "default_speed" -> p[Keys.DEFAULT_SPEED] = value.coerceIn(0.5f, 2.5f)
                "swipe_sensitivity" -> p[Keys.SWIPE_GESTURE_SENSITIVITY] = value.coerceIn(0.45f, 1.4f)
                "player_gesture_sensitivity" -> p[Keys.PLAYER_GESTURE_SENSITIVITY] = value.coerceIn(0.45f, 1.4f)
            }
        }
    }

    suspend fun setCustomThemeColors(
        enabled: Boolean,
        primaryArgb: Long? = null,
        secondaryArgb: Long? = null,
        backgroundArgb: Long? = null
    ) {
        context.kuroDataStore.edit { p ->
            p[Keys.CUSTOM_THEME_ENABLED] = enabled
            if (primaryArgb != null) p[Keys.CUSTOM_PRIMARY_ARGB] = primaryArgb
            if (secondaryArgb != null) p[Keys.CUSTOM_SECONDARY_ARGB] = secondaryArgb
            if (backgroundArgb != null) p[Keys.CUSTOM_BACKGROUND_ARGB] = backgroundArgb
        }
    }

    suspend fun setProfileAvatarCloudUrl(cloudUrl: String) {
        context.kuroDataStore.edit { p ->
            p[Keys.PROFILE_AVATAR_CLOUD_URL] = cloudUrl.trim().take(2048)
        }
    }

    suspend fun setPageTransitionStyle(style: String) {
        context.kuroDataStore.edit { it[Keys.PAGE_TRANSITION_STYLE] = style }
    }

    suspend fun setPreTranscodeTargetProfile(profile: TranscodeProfile) {
        context.kuroDataStore.edit { it[Keys.PRE_TRANSCODE_PROFILE] = profile.name }
    }

    suspend fun resetStudioPreferencesToDefaults() {
        context.kuroDataStore.edit { p ->
            p.remove(Keys.THEME)
            p.remove(Keys.PAGE_TRANSITION_STYLE)
            p.remove(Keys.BLUR_EFFECTS_ENABLED)
            p.remove(Keys.SWIPE_TABS_ENABLED)
            p.remove(Keys.SWIPE_CATEGORIES_ENABLED)
            p.remove(Keys.REDUCE_MOTION_ENABLED)
            p.remove(Keys.DOUBLE_TAP_SEEK_SEC)
            p.remove(Keys.LONG_PRESS_SPEED)
            p.remove(Keys.VOLUME_GESTURE)
            p.remove(Keys.BRIGHTNESS_GESTURE)
            p.remove(Keys.HORIZ_SEEK_GESTURE)
            p.remove(Keys.PINCH_ZOOM_GESTURE)
            p.remove(Keys.SWIPE_DOWN_MINIMIZE)
            p.remove(Keys.MINIMAL_PIP_MODE)
            p.remove(Keys.CONTROLS_AUTO_HIDE_SEC)
            p.remove(Keys.DEFAULT_SPEED)
            p.remove(Keys.AUTO_PLAY_NEXT)
            p.remove(Keys.MARK_WATCHED_PCT)
            p.remove(Keys.TORRENT_AUTO_SERVER)
            p.remove(Keys.TORRENT_MAX_PEERS)
            p.remove(Keys.PRE_TRANSCODE_DEFAULT)
            p.remove(Keys.NOTIFY_UPLOAD)
            p.remove(Keys.NOTIFY_DOWNLOAD)
            p.remove(Keys.NOTIFY_TRANSCODE)
            p.remove(Keys.NOTIFY_TORRENT)
            p.remove(Keys.CUSTOM_THEME_ENABLED)
            p.remove(Keys.CUSTOM_PRIMARY_ARGB)
            p.remove(Keys.CUSTOM_SECONDARY_ARGB)
            p.remove(Keys.CUSTOM_BACKGROUND_ARGB)
            p.remove(Keys.SWIPE_GESTURE_SENSITIVITY)
            p.remove(Keys.PLAYER_GESTURE_SENSITIVITY)
        }
    }

    companion object {
        fun sanitizeUsername(raw: String): String {
            val cleaned = raw.trim()
                .trimStart('@')
                .lowercase()
                .replace(Regex("[^a-z0-9_\\.]"), "_")
                .replace(Regex("_+"), "_")
                .trim('_')
                .take(24)
            return if (cleaned.length >= 3) cleaned else "kuro_viewer"
        }

        fun isValidUsername(raw: String): Boolean {
            val trimmed = raw.trim().trimStart('@')
            return trimmed.matches(Regex("^[a-zA-Z0-9_\\.]{3,24}$"))
        }
    }
}
