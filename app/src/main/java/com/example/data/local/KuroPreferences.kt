package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.crypto.KuroCrypto
import com.example.data.model.KuroThemePreset
import com.example.data.model.ServerConfig
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.TranscodeProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.kuroDataStore by preferencesDataStore(name = "kuro_settings")

data class KuroLocalPrefs(
    val displayName: String = "",
    val guestId: String = "",
    val themePreset: KuroThemePreset = KuroThemePreset.OBSIDIAN_VIOLET,
    val audioReactiveGlow: Boolean = true,
    val lowEndMode: Boolean = false,
    val hardwareAcceleration: Boolean = true,
    val transcodeProfile: TranscodeProfile = TranscodeProfile.ORIGINAL,
    val subtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(),
    val serverConfig: ServerConfig = ServerConfig()
)

class KuroPreferences(private val context: Context) {

    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("user_display_name")
        val GUEST_ID = stringPreferencesKey("guest_session_id")
        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val AUDIO_REACTIVE = booleanPreferencesKey("audio_reactive_glow")
        val LOW_END_MODE = booleanPreferencesKey("low_end_mode")
        val HARDWARE_ACCEL = booleanPreferencesKey("hardware_accel")
        val TRANSCODE_PROFILE = stringPreferencesKey("transcode_profile")
        val SUB_FONT_SIZE = floatPreferencesKey("sub_font_size")
        val SUB_COLOR = longPreferencesKey("sub_color")
        val SUB_BG_OPACITY = floatPreferencesKey("sub_bg_opacity")
        val SUB_OUTLINE = booleanPreferencesKey("sub_outline")
        val SUB_BOLD = booleanPreferencesKey("sub_bold")
        val SUB_BOTTOM_PAD = floatPreferencesKey("sub_bottom_pad")
        val SUB_OFFSET_MS = longPreferencesKey("sub_offset_ms")
        val R2_BASE_URL = stringPreferencesKey("r2_base_url")
        val R2_WORKER_BASE_URL = stringPreferencesKey("r2_worker_base_url")
        val VPS_BASE_URL = stringPreferencesKey("vps_base_url")
        val P2P_BRIDGE_URL = stringPreferencesKey("p2p_bridge_url")
        val ENCRYPTED_JWT = stringPreferencesKey("encrypted_jwt")
    }

    val prefsFlow: Flow<KuroLocalPrefs> = context.kuroDataStore.data.map { p ->
        val decryptedJwt = p[Keys.ENCRYPTED_JWT]?.let { KuroCrypto.decryptSecretString(it) } ?: ""
        KuroLocalPrefs(
            displayName = p[Keys.DISPLAY_NAME] ?: "",
            guestId = p[Keys.GUEST_ID] ?: "",
            themePreset = KuroThemePreset.fromRaw(p[Keys.THEME_PRESET]),
            audioReactiveGlow = p[Keys.AUDIO_REACTIVE] ?: true,
            lowEndMode = p[Keys.LOW_END_MODE] ?: false,
            hardwareAcceleration = p[Keys.HARDWARE_ACCEL] ?: true,
            transcodeProfile = TranscodeProfile.entries.firstOrNull {
                it.id == p[Keys.TRANSCODE_PROFILE]
            } ?: TranscodeProfile.ORIGINAL,
            subtitleStyle = SubtitleStyleConfig(
                fontSizeSp = p[Keys.SUB_FONT_SIZE] ?: 18f,
                textColorArgb = p[Keys.SUB_COLOR] ?: 0xFFFFFFFF,
                backgroundOpacity = p[Keys.SUB_BG_OPACITY] ?: 0.55f,
                outlineEnabled = p[Keys.SUB_OUTLINE] ?: true,
                boldText = p[Keys.SUB_BOLD] ?: false,
                bottomPaddingDp = p[Keys.SUB_BOTTOM_PAD] ?: 36f,
                syncOffsetMs = p[Keys.SUB_OFFSET_MS] ?: 0L
            ),
            serverConfig = ServerConfig(
                r2BaseUrl = p[Keys.R2_BASE_URL] ?: "",
                r2WorkerBaseUrl = p[Keys.R2_WORKER_BASE_URL] ?: "",
                vpsBaseUrl = p[Keys.VPS_BASE_URL] ?: "",
                p2pBridgeUrl = p[Keys.P2P_BRIDGE_URL] ?: "",
                jwtToken = decryptedJwt
            )
        )
    }

    suspend fun setDisplayName(name: String) {
        context.kuroDataStore.edit { it[Keys.DISPLAY_NAME] = name.trim().take(80) }
    }

    suspend fun saveGuestSession(guestId: String, displayName: String) {
        context.kuroDataStore.edit {
            it[Keys.GUEST_ID] = guestId.trim()
            it[Keys.DISPLAY_NAME] = displayName.trim().take(80)
        }
    }

    suspend fun setThemePreset(preset: KuroThemePreset) {
        context.kuroDataStore.edit { it[Keys.THEME_PRESET] = preset.name }
    }

    suspend fun setAudioReactiveGlow(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.AUDIO_REACTIVE] = enabled }
    }

    suspend fun setLowEndMode(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.LOW_END_MODE] = enabled }
    }

    suspend fun setHardwareAcceleration(enabled: Boolean) {
        context.kuroDataStore.edit { it[Keys.HARDWARE_ACCEL] = enabled }
    }

    suspend fun setTranscodeProfile(profile: TranscodeProfile) {
        context.kuroDataStore.edit { it[Keys.TRANSCODE_PROFILE] = profile.id }
    }

    suspend fun saveSubtitleStyle(style: SubtitleStyleConfig) {
        context.kuroDataStore.edit {
            it[Keys.SUB_FONT_SIZE] = style.fontSizeSp.coerceIn(12f, 40f)
            it[Keys.SUB_COLOR] = style.textColorArgb
            it[Keys.SUB_BG_OPACITY] = style.backgroundOpacity.coerceIn(0f, 1f)
            it[Keys.SUB_OUTLINE] = style.outlineEnabled
            it[Keys.SUB_BOLD] = style.boldText
            it[Keys.SUB_BOTTOM_PAD] = style.bottomPaddingDp.coerceIn(8f, 120f)
            it[Keys.SUB_OFFSET_MS] = style.syncOffsetMs.coerceIn(-15000L, 15000L)
        }
    }

    suspend fun saveServerConfig(config: ServerConfig) {
        val encJwt = if (config.jwtToken.isNotBlank()) {
            KuroCrypto.encryptSecretString(config.jwtToken.trim())
        } else ""
        context.kuroDataStore.edit {
            it[Keys.R2_BASE_URL] = config.r2BaseUrl.trim()
            it[Keys.R2_WORKER_BASE_URL] = config.r2WorkerBaseUrl.trim().trimEnd('/')
            it[Keys.VPS_BASE_URL] = config.vpsBaseUrl.trim()
            it[Keys.P2P_BRIDGE_URL] = config.p2pBridgeUrl.trim()
            it[Keys.ENCRYPTED_JWT] = encJwt
        }
    }
}
