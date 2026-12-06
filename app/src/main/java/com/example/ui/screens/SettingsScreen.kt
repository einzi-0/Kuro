package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AssOverrideMode
import com.example.data.model.AudioEqPreset
import com.example.data.model.KuroThemePreset
import com.example.data.model.StorageProfile
import com.example.data.model.SubtitleFontOption
import com.example.data.model.VideoAspectMode
import com.example.data.model.VideoLutPreset
import com.example.ui.components.CloudBucketBrowserSheet
import com.example.ui.components.ColorSwatchRow
import com.example.ui.components.KuroBadge
import com.example.ui.components.KuroEmptyState
import com.example.ui.components.KuroLottieVisual
import com.example.ui.components.KuroSurfaceCard
import com.example.ui.components.StorageProfileEditorSheet
import com.example.ui.components.SubtitleLivePreviewBox
import com.example.ui.components.kuroBounceClick
import com.example.ui.theme.KuroMotion
import com.example.ui.theme.LocalBottomChromePadding
import com.example.viewmodel.KuroViewModel

private enum class StudioTab(val label: String) {
    STORAGE("Cloud Storage"),
    PLAYBACK("Playback"),
    SUBTITLES("Subtitles"),
    APPEARANCE("Themes & 120Hz"),
    ABOUT("About")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: KuroViewModel,
    onOpenPlayer: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val storageProfiles by viewModel.storageProfiles.collectAsStateWithLifecycle()
    val bucketObjects by viewModel.bucketObjects.collectAsStateWithLifecycle()
    val bucketPrefix by viewModel.bucketCurrentPrefix.collectAsStateWithLifecycle()
    val isScanningCloud by viewModel.isScanningCloudUpdates.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(StudioTab.STORAGE) }
    var editingProfile by remember { mutableStateOf<StorageProfile?>(null) }
    var showCreateProfileSheet by remember { mutableStateOf(false) }
    var browsingProfile by remember { mutableStateOf<StorageProfile?>(null) }

    val measuredChrome = LocalBottomChromePadding.current
    val bottomPadding = (if (measuredChrome > 0.dp) measuredChrome else 104.dp) + 32.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .testTag("settings_screen_root")
    ) {
        Text(
            text = "Kuro Studio",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
        )

        // Quiet Borderless Tonal Pill Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioTab.entries.forEach { tab ->
                val selected = activeTab == tab
                val bg by animateColorAsState(
                    targetValue = if (selected) scheme.primary else scheme.surfaceContainerLow,
                    animationSpec = KuroMotion.fastTween(),
                    label = "studio_tab_bg_${tab.name}"
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) scheme.onPrimary else scheme.onSurface,
                    animationSpec = KuroMotion.fastTween(),
                    label = "studio_tab_fg_${tab.name}"
                )
                Surface(
                    shape = CircleShape,
                    color = bg,
                    modifier = Modifier
                        .kuroBounceClick(pressedScale = 0.94f) { activeTab = tab }
                        .testTag("studio_tab_${tab.name.lowercase()}")
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = fg,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }

        AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                (fadeIn(KuroMotion.standardTween()) +
                    slideInHorizontally(KuroMotion.spatialSpring()) { dir * it / 10 }) togetherWith
                    (fadeOut(KuroMotion.fastTween()) +
                        slideOutHorizontally(KuroMotion.spatialSpring()) { -dir * it / 10 })
            },
            label = "studio_tab_transition",
            modifier = Modifier.weight(1f)
        ) { tab ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (tab) {
                    StudioTab.STORAGE -> {
                        item(key = "storage_header") {
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Universal Cloud Sources", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Cloudflare R2, AWS S3, DigitalOcean Spaces, Backblaze B2, Wasabi, MinIO & Workers — keys encrypted in Android Keystore.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = {
                                            editingProfile = null
                                            showCreateProfileSheet = true
                                        },
                                        modifier = Modifier
                                            .weight(1.2f)
                                            .testTag("add_storage_profile_button")
                                    ) {
                                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Add Source")
                                    }
                                    OutlinedButton(
                                        enabled = !isScanningCloud && storageProfiles.isNotEmpty(),
                                        onClick = { viewModel.scanCloudBucketsNow() },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_scan_buckets_button")
                                    ) {
                                        Icon(Icons.Rounded.CloudSync, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isScanningCloud) "Scanning…" else "Scan Now")
                                    }
                                }
                            }
                        }

                        item(key = "auto_index_switch") {
                            SettingsSwitchCard(
                                title = "Background Cloud Auto-Indexer",
                                subtitle = "Scan S3 / R2 buckets every 6h for new episodes in Library Updates",
                                checked = prefs.autoIndexCloudEnabled,
                                onCheckedChange = { viewModel.setAutoIndexCloudEnabled(it) }
                            )
                        }

                        if (storageProfiles.isEmpty()) {
                            item(key = "storage_empty") {
                                KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(8.dp)) {
                                    KuroEmptyState(
                                        title = "No Cloud Buckets Linked",
                                        body = "Add Cloudflare R2, AWS S3, Spaces, B2, Wasabi, or MinIO to stream & auto-index directly in-app.",
                                        lottie = KuroLottieVisual.EMPTY_STATE
                                    )
                                }
                            }
                        } else {
                            items(storageProfiles, key = { "sp_${it.id}" }) { profile ->
                                StorageProfileCard(
                                    profile = profile,
                                    onSetDefault = { viewModel.setDefaultStorageProfile(profile.id) },
                                    onTest = { viewModel.testStorageProfile(profile) },
                                    onBrowse = {
                                        browsingProfile = profile
                                        viewModel.browseBucket(profile, "")
                                    },
                                    onEdit = {
                                        editingProfile = profile
                                        showCreateProfileSheet = true
                                    },
                                    onDelete = { viewModel.deleteStorageProfile(profile.id) }
                                )
                            }
                        }

                        item(key = "relay_card") {
                            var vpsUrl by remember(prefs.serverConfig.vpsBaseUrl) { mutableStateOf(prefs.serverConfig.vpsBaseUrl) }
                            var p2pUrl by remember(prefs.serverConfig.p2pBridgeUrl) { mutableStateOf(prefs.serverConfig.p2pBridgeUrl) }
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Optional VPS & P2P Relay", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = vpsUrl,
                                    onValueChange = { vpsUrl = it },
                                    label = { Text("VPS Transcode Base URL") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = p2pUrl,
                                    onValueChange = { p2pUrl = it },
                                    label = { Text("P2P / Magnet Stream Bridge URL") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(
                                    onClick = {
                                        viewModel.saveServerConfig(
                                            prefs.serverConfig.copy(vpsBaseUrl = vpsUrl, p2pBridgeUrl = p2pUrl)
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Save Relay URLs") }
                            }
                        }
                    }

                    StudioTab.PLAYBACK -> {
                        item(key = "playback_switches") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SettingsSwitchCard(
                                    title = "Auto-Rotate Video Player",
                                    subtitle = "Portrait across app → Landscape on video open → Portrait on close",
                                    checked = prefs.autoRotateVideo,
                                    onCheckedChange = { viewModel.setAutoRotateVideo(it) }
                                )
                                SettingsSwitchCard(
                                    title = "Auto-Skip OP / ED / Recap",
                                    subtitle = "Uses native MKV chapters & AniSkip v2 with a 3s cancelable pill",
                                    checked = prefs.autoSkipOpEdEnabled,
                                    onCheckedChange = { viewModel.setAutoSkipOpEdEnabled(it) }
                                )
                                SettingsSwitchCard(
                                    title = "Vault Downloads on Wi-Fi Only",
                                    subtitle = "Restricts background KRV2 AES-GCM offline caching to unmetered Wi-Fi",
                                    checked = prefs.vaultWifiOnly,
                                    onCheckedChange = { viewModel.setVaultWifiOnly(it) }
                                )
                                SettingsSwitchCard(
                                    title = "Hardware Video Decoding",
                                    subtitle = "Zero-drop GPU playback for 4K / 10-bit HEVC",
                                    checked = prefs.hardwareAcceleration,
                                    onCheckedChange = { viewModel.setHardwareAcceleration(it) }
                                )
                                SettingsSwitchCard(
                                    title = "Low-End Device Optimizer",
                                    subtitle = "Leaner buffers, pauses decorative Lottie/glow animations",
                                    checked = prefs.lowEndMode,
                                    onCheckedChange = { viewModel.setLowEndMode(it) }
                                )
                                SettingsSwitchCard(
                                    title = "Tactile Haptic Feedback",
                                    subtitle = "Micro-haptics on seeks, hold-2x & swipe gestures",
                                    checked = prefs.hapticsEnabled,
                                    onCheckedChange = { viewModel.setHapticsEnabled(it) }
                                )
                            }
                        }

                        item(key = "playback_lut_aspect") {
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Default Cinematic Video LUT", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    VideoLutPreset.entries.forEach { lut ->
                                        FilterChip(
                                            selected = prefs.videoLutPreset == lut,
                                            onClick = { viewModel.setVideoLutPreset(lut) },
                                            label = { Text(lut.label) }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Text("Default Aspect & Cropping", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    VideoAspectMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = prefs.defaultAspectMode == mode,
                                            onClick = { viewModel.setAspectMode(mode) },
                                            label = { Text(mode.label) }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    "Manual Intro Skip Duration: +${prefs.introSkipSeconds}s",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
                                )
                                Slider(
                                    value = prefs.introSkipSeconds.toFloat(),
                                    onValueChange = { viewModel.setIntroSkipSeconds(it.toInt()) },
                                    valueRange = 30f..150f
                                )
                            }
                        }

                        item(key = "playback_audio_eq") {
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Audio Equalizer & Night Boost", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AudioEqPreset.entries.forEach { preset ->
                                        FilterChip(
                                            selected = prefs.audioEqPreset == preset,
                                            onClick = { viewModel.setAudioEqPreset(preset) },
                                            label = { Text(preset.label) }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "Night Volume Boost: ${prefs.nightVolumeBoostPercent}%",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
                                )
                                Slider(
                                    value = prefs.nightVolumeBoostPercent.toFloat(),
                                    onValueChange = { viewModel.setVolumeBoostPercent(it.toInt()) },
                                    valueRange = 100f..200f
                                )
                            }
                        }
                    }

                    StudioTab.SUBTITLES -> {
                        val style = prefs.subtitleStyle
                        item(key = "sub_preview") {
                            SubtitleLivePreviewBox(styleConfig = style)
                        }
                        item(key = "sub_danmaku") {
                            SettingsSwitchCard(
                                title = "Danmaku Timed Bullet Comments",
                                subtitle = "120fps scrolling live comments overlay inside Theater & Watch Parties",
                                checked = prefs.danmakuConfig.enabled,
                                onCheckedChange = {
                                    viewModel.saveDanmakuConfig(prefs.danmakuConfig.copy(enabled = it))
                                }
                            )
                        }
                        item(key = "sub_ass_mode") {
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                Text("ASS Board, Sign & Vector Layout Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(10.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AssOverrideMode.entries.forEach { mode ->
                                        val selected = style.assOverrideMode == mode
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { viewModel.updateSubtitleStyle(style.copy(assOverrideMode = mode)) }
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Text(
                                                    mode.label,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    mode.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = scheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "sub_typography") {
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Typography & Borders", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SubtitleFontOption.entries.forEach { f ->
                                        FilterChip(
                                            selected = style.fontOption == f,
                                            onClick = { viewModel.updateSubtitleStyle(style.copy(fontOption = f)) },
                                            label = { Text(f.label) }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Text("Font Size: ${style.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                                Slider(value = style.fontSizeSp, onValueChange = { viewModel.updateSubtitleStyle(style.copy(fontSizeSp = it)) }, valueRange = 12f..38f)

                                Text("Border Width: ${String.format("%.1f", style.outlineWidthDp)} dp", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                                Slider(
                                    value = style.outlineWidthDp,
                                    onValueChange = { viewModel.updateSubtitleStyle(style.copy(outlineWidthDp = it, outlineEnabled = it > 0.1f)) },
                                    valueRange = 0f..5f
                                )

                                Text("Shadow Depth: ${String.format("%.1f", style.shadowDepthDp)} dp", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                                Slider(value = style.shadowDepthDp, onValueChange = { viewModel.updateSubtitleStyle(style.copy(shadowDepthDp = it)) }, valueRange = 0f..5f)

                                Text("Background Box Opacity: ${(style.backgroundOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                                Slider(value = style.backgroundOpacity, onValueChange = { viewModel.updateSubtitleStyle(style.copy(backgroundOpacity = it)) }, valueRange = 0f..0.9f)

                                Text("Bottom Margin: ${style.bottomPaddingDp.toInt()} dp", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                                Slider(value = style.bottomPaddingDp, onValueChange = { viewModel.updateSubtitleStyle(style.copy(bottomPaddingDp = it)) }, valueRange = 4f..110f)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Bold Subtitles", style = MaterialTheme.typography.labelLarge)
                                    Switch(checked = style.boldText, onCheckedChange = { viewModel.updateSubtitleStyle(style.copy(boldText = it)) })
                                }

                                Spacer(Modifier.height(10.dp))
                                ColorSwatchRow(
                                    title = "Text Color",
                                    selectedArgb = style.textColorArgb,
                                    onSelect = { argb -> viewModel.updateSubtitleStyle(style.copy(textColorArgb = argb)) }
                                )
                                Spacer(Modifier.height(12.dp))
                                ColorSwatchRow(
                                    title = "Border / Outline Color",
                                    selectedArgb = style.outlineColorArgb,
                                    onSelect = { argb -> viewModel.updateSubtitleStyle(style.copy(outlineColorArgb = argb)) }
                                )
                            }
                        }
                    }

                    StudioTab.APPEARANCE -> {
                        item(key = "appearance_switches") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SettingsSwitchCard(
                                    title = "Native 120Hz / High Refresh Rate",
                                    subtitle = "Unlocks maximum display refresh rate (90/120/144Hz) for fluid motion",
                                    checked = prefs.highRefreshRateEnabled,
                                    onCheckedChange = { viewModel.setHighRefreshRateEnabled(it) }
                                )
                                SettingsSwitchCard(
                                    title = "Audio-Reactive Mint Glow",
                                    subtitle = "GPU draw-phase ambient glow reacting smoothly to playback rhythm",
                                    checked = prefs.audioReactiveGlow,
                                    onCheckedChange = { viewModel.setAudioReactiveGlow(it) }
                                )
                            }
                        }

                        item(key = "presets_heading") {
                            Text(
                                "Theme Presets (OLED & Non-OLED LCD)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        items(KuroThemePreset.entries, key = { "preset_${it.name}" }) { preset ->
                            val selected = prefs.themePreset == preset
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (selected) scheme.primaryContainer else scheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .kuroBounceClick(pressedScale = 0.98f) { viewModel.setThemePreset(preset) }
                                    .testTag("theme_preset_${preset.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            preset.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            preset.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = scheme.onSurfaceVariant
                                        )
                                    }
                                    if (selected) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = scheme.primary)
                                    }
                                }
                            }
                        }
                    }

                    StudioTab.ABOUT -> {
                        item(key = "about_card") {
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
                                Text("Kuro Media Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = scheme.primary)
                                Text("Version 1.0004 • Editorial Tonal Cinema Engine", style = MaterialTheme.typography.labelLarge)
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "Account-free local-first media player with 120Hz spring motion, MKV/AniSkip chapters, live scrub filmstrip, full ASS vector & karaoke renderer, zero-cloud Wi-Fi LAN server, seekable KRV2 AES-GCM Vault, 3-way resumable S3 uploads, NTP-calibrated Watch Parties, and Passphrase-Synced Firestore Vaults.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(14.dp))
                                Button(
                                    onClick = { viewModel.reopenSetupWizard() },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.AutoFixHigh, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Launch Setup Wizard Again")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateProfileSheet) {
        StorageProfileEditorSheet(
            initialProfile = editingProfile,
            onDismiss = { showCreateProfileSheet = false },
            onTestConnection = { draft, cb -> viewModel.testStorageProfile(draft, cb) },
            onSave = { saved ->
                viewModel.saveStorageProfile(saved)
                showCreateProfileSheet = false
            }
        )
    }

    browsingProfile?.let { profile ->
        CloudBucketBrowserSheet(
            profile = profile,
            currentPrefix = bucketPrefix,
            objectsState = bucketObjects,
            onNavigatePrefix = { nextPrefix -> viewModel.browseBucket(profile, nextPrefix) },
            onPlayObject = { obj ->
                viewModel.playBucketObject(profile, obj)
                browsingProfile = null
                onOpenPlayer()
            },
            onImportObject = { obj -> viewModel.importBucketObjectToLibrary(profile, obj) },
            onDismiss = { browsingProfile = null }
        )
    }
}

@Composable
private fun StorageProfileCard(
    profile: StorageProfile,
    onSetDefault: () -> Unit,
    onTest: () -> Unit,
    onBrowse: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(profile.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    KuroBadge(text = profile.providerType.shortBadge)
                }
                Text(
                    "${profile.bucketName.ifBlank { profile.endpointUrl }} • ${profile.region}",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                if (profile.lastTestSummary.isNotBlank()) {
                    Text(
                        profile.lastTestSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.primary
                    )
                }
            }
            IconButton(onClick = onSetDefault) {
                Icon(
                    imageVector = if (profile.isDefault) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = "Set default storage",
                    tint = if (profile.isDefault) scheme.primary else scheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (profile.providerType.supportsS3Api) {
                Button(onClick = onBrowse, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Browse")
                }
            }
            OutlinedButton(onClick = onTest, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.CloudDone, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Test")
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit profile")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete profile")
            }
        }
    }
}

@Composable
private fun SettingsSwitchCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    KuroSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
