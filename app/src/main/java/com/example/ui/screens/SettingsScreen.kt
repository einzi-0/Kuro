package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.example.ui.components.GlassCard
import com.example.ui.components.StorageProfileEditorSheet
import com.example.ui.components.SubtitleLivePreviewBox
import com.example.ui.components.kuroBounceClick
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
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val storageProfiles by viewModel.storageProfiles.collectAsStateWithLifecycle()
    val bucketObjects by viewModel.bucketObjects.collectAsStateWithLifecycle()
    val bucketPrefix by viewModel.bucketCurrentPrefix.collectAsStateWithLifecycle()
    val isScanningCloud by viewModel.isScanningCloudUpdates.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(StudioTab.STORAGE) }
    var editingProfile by remember { mutableStateOf<StorageProfile?>(null) }
    var showCreateProfileSheet by remember { mutableStateOf(false) }
    var browsingProfile by remember { mutableStateOf<StorageProfile?>(null) }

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

        // Clean Categorized Pill Tabs (eliminates settings congestion)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) },
                    modifier = Modifier.testTag("studio_tab_${tab.name.lowercase()}")
                )
            }
        }

        AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                    slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { dir * it / 8 }) togetherWith
                    (fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
                        slideOutHorizontally(spring(stiffness = Spring.StiffnessMedium)) { -dir * it / 8 })
            },
            label = "studio_tab_transition",
            modifier = Modifier.weight(1f)
        ) { tab ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (tab) {
                    StudioTab.STORAGE -> {
                        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                            Text("Universal Cloud Sources", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Cloudflare R2, AWS S3, DigitalOcean Spaces, Backblaze B2, Wasabi, MinIO & Workers — keys encrypted in Android Keystore.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        editingProfile = null
                                        showCreateProfileSheet = true
                                    },
                                    modifier = Modifier.weight(1.2f).testTag("add_storage_profile_button")
                                ) {
                                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add Source")
                                }
                                OutlinedButton(
                                    enabled = !isScanningCloud && storageProfiles.isNotEmpty(),
                                    onClick = { viewModel.scanCloudBucketsNow() },
                                    modifier = Modifier.weight(1f).testTag("settings_scan_buckets_button")
                                ) {
                                    Icon(Icons.Rounded.CloudSync, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isScanningCloud) "Scanning…" else "Scan Now")
                                }
                            }
                        }

                        SettingsSwitchCard(
                            title = "Background Cloud Auto-Indexer",
                            subtitle = "Automatically scan S3 / R2 buckets every 6h for new episodes in Library Updates",
                            checked = prefs.autoIndexCloudEnabled,
                            onCheckedChange = { viewModel.setAutoIndexCloudEnabled(it) }
                        )

                        if (storageProfiles.isEmpty()) {
                            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
                                Text(
                                    "No storage profiles added yet. Tap Add Source above to configure Cloudflare R2, S3, DigitalOcean Spaces, Backblaze B2, Wasabi, or MinIO directly in-app.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            storageProfiles.forEach { profile ->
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

                        // Optional Legacy VPS / P2P Bridge Card
                        var vpsUrl by remember(prefs.serverConfig.vpsBaseUrl) { mutableStateOf(prefs.serverConfig.vpsBaseUrl) }
                        var p2pUrl by remember(prefs.serverConfig.p2pBridgeUrl) { mutableStateOf(prefs.serverConfig.p2pBridgeUrl) }
                        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                            Text("Optional VPS & P2P Relay", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = vpsUrl,
                                onValueChange = { vpsUrl = it },
                                label = { Text("VPS Transcode Base URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = p2pUrl,
                                onValueChange = { p2pUrl = it },
                                label = { Text("P2P / Magnet Stream Bridge URL") },
                                singleLine = true,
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

                    StudioTab.PLAYBACK -> {
                        SettingsSwitchCard(
                            title = "Auto-Rotate Video Player",
                            subtitle = "Portrait across app → Landscape when video opens → Portrait on close",
                            checked = prefs.autoRotateVideo,
                            onCheckedChange = { viewModel.setAutoRotateVideo(it) }
                        )
                        SettingsSwitchCard(
                            title = "Auto-Skip OP / ED / Recap",
                            subtitle = "Uses native MKV chapters & AniSkip v2 with a 3s cancelable countdown pill",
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
                            subtitle = "Leaner buffers & simplified effects for budget devices",
                            checked = prefs.lowEndMode,
                            onCheckedChange = { viewModel.setLowEndMode(it) }
                        )
                        SettingsSwitchCard(
                            title = "Tactile Haptic Feedback",
                            subtitle = "Micro-haptics on double-tap seeks, hold-2x & swipe gestures",
                            checked = prefs.hapticsEnabled,
                            onCheckedChange = { viewModel.setHapticsEnabled(it) }
                        )

                        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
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
                            Text("Manual Intro Skip Duration: +${prefs.introSkipSeconds}s", style = MaterialTheme.typography.labelLarge)
                            Slider(
                                value = prefs.introSkipSeconds.toFloat(),
                                onValueChange = { viewModel.setIntroSkipSeconds(it.toInt()) },
                                valueRange = 30f..150f
                            )
                        }

                        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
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
                            Text("Night Volume Boost: ${prefs.nightVolumeBoostPercent}%", style = MaterialTheme.typography.labelLarge)
                            Slider(
                                value = prefs.nightVolumeBoostPercent.toFloat(),
                                onValueChange = { viewModel.setVolumeBoostPercent(it.toInt()) },
                                valueRange = 100f..200f
                            )
                        }
                    }

                    StudioTab.SUBTITLES -> {
                        val style = prefs.subtitleStyle
                        SubtitleLivePreviewBox(styleConfig = style)

                        SettingsSwitchCard(
                            title = "Danmaku Timed Bullet Comments",
                            subtitle = "120fps scrolling live comments overlay inside Theater & Watch Parties",
                            checked = prefs.danmakuConfig.enabled,
                            onCheckedChange = {
                                viewModel.saveDanmakuConfig(prefs.danmakuConfig.copy(enabled = it))
                            }
                        )

                        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                            Text("ASS Board, Sign & Vector Layout Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssOverrideMode.entries.forEach { mode ->
                                    val selected = style.assOverrideMode == mode
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { viewModel.updateSubtitleStyle(style.copy(assOverrideMode = mode)) }
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(mode.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                            Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }

                        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                            Text("Typography & Borders", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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
                            Spacer(Modifier.height(10.dp))
                            Text("Font Size: ${style.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelLarge)
                            Slider(value = style.fontSizeSp, onValueChange = { viewModel.updateSubtitleStyle(style.copy(fontSizeSp = it)) }, valueRange = 12f..38f)

                            Text("Border Width: ${String.format("%.1f", style.outlineWidthDp)} dp", style = MaterialTheme.typography.labelLarge)
                            Slider(
                                value = style.outlineWidthDp,
                                onValueChange = { viewModel.updateSubtitleStyle(style.copy(outlineWidthDp = it, outlineEnabled = it > 0.1f)) },
                                valueRange = 0f..5f
                            )

                            Text("Shadow Depth: ${String.format("%.1f", style.shadowDepthDp)} dp", style = MaterialTheme.typography.labelLarge)
                            Slider(value = style.shadowDepthDp, onValueChange = { viewModel.updateSubtitleStyle(style.copy(shadowDepthDp = it)) }, valueRange = 0f..5f)

                            Text("Background Box Opacity: ${(style.backgroundOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                            Slider(value = style.backgroundOpacity, onValueChange = { viewModel.updateSubtitleStyle(style.copy(backgroundOpacity = it)) }, valueRange = 0f..0.9f)

                            Text("Bottom Margin: ${style.bottomPaddingDp.toInt()} dp", style = MaterialTheme.typography.labelLarge)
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

                    StudioTab.APPEARANCE -> {
                        SettingsSwitchCard(
                            title = "Native 120Hz / High Refresh Rate",
                            subtitle = "Unlocks maximum display refresh rate (90/120/144Hz) for ultra-fluid motion",
                            checked = prefs.highRefreshRateEnabled,
                            onCheckedChange = { viewModel.setHighRefreshRateEnabled(it) }
                        )
                        SettingsSwitchCard(
                            title = "Audio-Reactive Mint Glow",
                            subtitle = "GPU draw-phase ambient glow reacting smoothly to playback rhythm",
                            checked = prefs.audioReactiveGlow,
                            onCheckedChange = { viewModel.setAudioReactiveGlow(it) }
                        )

                        Text("Theme Presets (OLED & Non-OLED LCD)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        KuroThemePreset.entries.forEach { preset ->
                            val selected = prefs.themePreset == preset
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .kuroBounceClick(pressedScale = 0.98f) { viewModel.setThemePreset(preset) }
                                    .testTag("theme_preset_${preset.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(preset.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(preset.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (selected) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }

                    StudioTab.ABOUT -> {
                        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
                            Text("Kuro Media Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text("Version 1.0003 • Mint Obsidian Engine", style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Account-free local-first media player with MKV/AniSkip chapters, live scrub filmstrip, full ASS vector & karaoke renderer, zero-cloud Wi-Fi LAN server, seekable KRV2 AES-GCM Vault, 3-way resumable S3 uploads, and NTP-calibrated Watch Party cinema.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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

                Spacer(Modifier.height(130.dp))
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
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(profile.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            profile.providerType.shortBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    "${profile.bucketName.ifBlank { profile.endpointUrl }} • ${profile.region}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (profile.lastTestSummary.isNotBlank()) {
                    Text(
                        profile.lastTestSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            IconButton(onClick = onSetDefault) {
                Icon(
                    imageVector = if (profile.isDefault) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = "Set default storage",
                    tint = if (profile.isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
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
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
