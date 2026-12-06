package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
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
import com.example.data.model.StorageProfile
import com.example.data.model.SubtitleFontOption
import com.example.ui.components.CloudBucketBrowserSheet
import com.example.ui.components.ColorSwatchRow
import com.example.ui.components.KuroBadge
import com.example.ui.components.KuroConfirmDialog
import com.example.ui.components.KuroEmptyState
import com.example.ui.components.KuroLottieVisual
import com.example.ui.components.KuroSurfaceCard
import com.example.ui.components.StorageProfileEditorSheet
import com.example.ui.components.SubtitleLivePreviewBox
import com.example.ui.components.kuroBounceClick
import com.example.ui.components.kuroHorizontalSwipeStepper
import com.example.ui.theme.KuroMotion
import com.example.ui.theme.LocalBottomChromePadding
import com.example.viewmodel.KuroViewModel

private enum class StudioTab(val label: String) {
    PLAYBACK("Playback & Audio"),
    GESTURES("Gestures & PiP"),
    SUBTITLES("Subtitles"),
    DISPLAY("Display & Motion"),
    TORRENT("Torrent & Transcode"),
    CLOUD_WORKSPACE("Cloud & Workspace")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: KuroViewModel,
    onOpenPlayer: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    if (onBack != null) {
        BackHandler(onBack = onBack)
    }
    val scheme = MaterialTheme.colorScheme
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val storageProfiles by viewModel.storageProfiles.collectAsStateWithLifecycle()
    val bucketObjects by viewModel.bucketObjects.collectAsStateWithLifecycle()
    val bucketPrefix by viewModel.bucketCurrentPrefix.collectAsStateWithLifecycle()
    val isScanningCloud by viewModel.isScanningCloudUpdates.collectAsStateWithLifecycle()
    val workspaceSummary by viewModel.workspaceSummary.collectAsStateWithLifecycle()
    val isReindexingWorkspace by viewModel.isReindexingWorkspace.collectAsStateWithLifecycle()
    val torrentState by viewModel.torrentServerState.collectAsStateWithLifecycle()
    val preTranscodeState by viewModel.preTranscodeState.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(StudioTab.PLAYBACK) }
    var editingProfile by remember { mutableStateOf<StorageProfile?>(null) }
    var showCreateProfileSheet by remember { mutableStateOf(false) }
    var browsingProfile by remember { mutableStateOf<StorageProfile?>(null) }

    var pendingConfirmTitle by remember { mutableStateOf("") }
    var pendingConfirmMessage by remember { mutableStateOf("") }
    var pendingConfirmLabel by remember { mutableStateOf("Confirm") }
    var pendingConfirmDestructive by remember { mutableStateOf(true) }
    var pendingConfirmAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val workspaceFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.configureWorkspaceFolder(treeUri)
        }
    }

    fun requestConfirmOrRun(
        title: String,
        message: String,
        confirmLabel: String,
        destructive: Boolean = true,
        action: () -> Unit
    ) {
        if (prefs.confirmDestructiveActions) {
            pendingConfirmTitle = title
            pendingConfirmMessage = message
            pendingConfirmLabel = confirmLabel
            pendingConfirmDestructive = destructive
            pendingConfirmAction = action
        } else {
            action()
        }
    }

    val measuredChrome = LocalBottomChromePadding.current
    val bottomPadding = if (onBack != null) 36.dp else (if (measuredChrome > 0.dp) measuredChrome else 104.dp) + 32.dp
    val tabs = StudioTab.entries

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .let { if (onBack != null) it.navigationBarsPadding() else it }
            .testTag("settings_screen_root")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("studio_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to More")
                    }
                }
                Column {
                    Text(
                        text = "Kuro Studio",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "v1.01-beta • Swipe left/right across 6 studio panels",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
            KuroBadge(text = "70+ OPS")
        }

        // Fast Horizontal Pill Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEach { tab ->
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
                if (prefs.reduceMotionEnabled || prefs.pageTransitionStyle == "INSTANT") {
                    fadeIn(KuroMotion.fastTween()) togetherWith fadeOut(KuroMotion.fastTween())
                } else if (prefs.pageTransitionStyle == "FADE_ONLY") {
                    fadeIn(KuroMotion.enterTween()) togetherWith fadeOut(KuroMotion.exitTween())
                } else {
                    (fadeIn(KuroMotion.enterTween()) +
                        slideInHorizontally(KuroMotion.enterTween()) { dir * it / 10 }) togetherWith
                        (fadeOut(KuroMotion.exitTween()) +
                            slideOutHorizontally(KuroMotion.exitTween()) { -dir * it / 14 })
                }
            },
            label = "studio_tab_transition",
            modifier = Modifier
                .weight(1f)
                .kuroHorizontalSwipeStepper(
                    enabled = prefs.swipeBetweenCategoriesEnabled,
                    sensitivityMultiplier = prefs.swipeGestureSensitivity,
                    onSwipeNext = {
                        val nextIdx = (activeTab.ordinal + 1).coerceAtMost(tabs.lastIndex)
                        activeTab = tabs[nextIdx]
                    },
                    onSwipePrev = {
                        val prevIdx = (activeTab.ordinal - 1).coerceAtLeast(0)
                        activeTab = tabs[prevIdx]
                    }
                )
        ) { tab ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (tab) {
                    StudioTab.PLAYBACK -> {
                        playbackAndAudioTabItems(prefs = prefs, viewModel = viewModel)
                    }

                    StudioTab.GESTURES -> {
                        gesturesAndPipTabItems(prefs = prefs, viewModel = viewModel)
                    }

                    StudioTab.SUBTITLES -> {
                        val style = prefs.subtitleStyle
                        val danmaku = prefs.danmakuConfig
                        item(key = "sub_preview") {
                            SubtitleLivePreviewBox(styleConfig = style)
                        }
                        item(key = "sub_danmaku") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SettingsSwitchCard(
                                    title = "Danmaku Timed Bullet Comments",
                                    subtitle = "120fps scrolling live comments overlay inside Theater & Watch Parties",
                                    checked = danmaku.enabled,
                                    onCheckedChange = {
                                        viewModel.saveDanmakuConfig(danmaku.copy(enabled = it))
                                    }
                                )
                                if (danmaku.enabled) {
                                    KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                        SettingsSliderItem(
                                            label = "Danmaku Opacity",
                                            valueText = "${(danmaku.opacity * 100).toInt()}%",
                                            value = danmaku.opacity,
                                            valueRange = 0.25f..1.0f,
                                            onValueChange = { viewModel.saveDanmakuConfig(danmaku.copy(opacity = it)) }
                                        )
                                        SettingsSliderItem(
                                            label = "Danmaku Scroll Speed",
                                            valueText = String.format("%.1fx", danmaku.speedMultiplier),
                                            value = danmaku.speedMultiplier,
                                            valueRange = 0.5f..2.0f,
                                            onValueChange = { viewModel.saveDanmakuConfig(danmaku.copy(speedMultiplier = it)) }
                                        )
                                        SettingsSliderItem(
                                            label = "Danmaku Max Lanes",
                                            valueText = "${danmaku.maxLanes} lanes",
                                            value = danmaku.maxLanes.toFloat(),
                                            valueRange = 2f..10f,
                                            steps = 7,
                                            onValueChange = { viewModel.saveDanmakuConfig(danmaku.copy(maxLanes = it.toInt())) }
                                        )
                                    }
                                }
                            }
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
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Dual Subtitle Layer Default", style = MaterialTheme.typography.labelLarge)
                                    Switch(checked = style.dualSubtitleEnabled, onCheckedChange = { viewModel.updateSubtitleStyle(style.copy(dualSubtitleEnabled = it)) })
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

                    StudioTab.DISPLAY -> {
                        displayAndMotionTabItems(prefs = prefs, viewModel = viewModel)
                    }

                    StudioTab.TORRENT -> {
                        torrentAndTranscodeTabItems(
                            prefs = prefs,
                            torrentState = torrentState,
                            preTranscodeState = preTranscodeState,
                            viewModel = viewModel,
                            onRequestStopTorrent = {
                                requestConfirmOrRun(
                                    title = "Stop Torrent Server?",
                                    message = "Shut down the local HTTP/206 torrent server on port ${torrentState.port}?",
                                    confirmLabel = "Stop Server"
                                ) { viewModel.stopTorrentServer() }
                            },
                            onRequestCancelTranscode = {
                                requestConfirmOrRun(
                                    title = "Cancel Pre-Transcoding?",
                                    message = "Abort hardware Media3 transcoding for '${preTranscodeState.title}'?",
                                    confirmLabel = "Cancel Job"
                                ) { viewModel.cancelPreTranscode() }
                            }
                        )
                    }

                    StudioTab.CLOUD_WORKSPACE -> {
                        item(key = "cw_workspace_heading") {
                            SettingsSectionHeading(
                                title = "Kuro Workspace Folder",
                                subtitle = "Organizes library/{series}/{episode}, downloads/, transcodes/ & backups/ without ever storing secrets unencrypted"
                            )
                        }
                        item(key = "cw_workspace_card") {
                            val hasWorkspace = workspaceSummary.treeUriString.isNotBlank()
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            if (hasWorkspace) workspaceSummary.displayName.ifBlank { "Workspace Active" } else "No Workspace Folder Set",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            if (hasWorkspace) {
                                                "${workspaceSummary.librarySeriesCount} series • ${workspaceSummary.totalMediaFiles} media files • ${workspaceSummary.backupCount} backups"
                                            } else {
                                                "Tap Choose Folder to let Kuro save & reindex media cleanly in one directory"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = scheme.onSurfaceVariant
                                        )
                                    }
                                    if (hasWorkspace) {
                                        KuroBadge(text = "SAF")
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = { workspaceFolderLauncher.launch(null) },
                                        modifier = Modifier
                                            .weight(1.1f)
                                            .testTag("settings_choose_workspace_button")
                                    ) {
                                        Icon(Icons.Rounded.CreateNewFolder, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (hasWorkspace) "Change Folder" else "Choose Folder")
                                    }
                                    if (hasWorkspace) {
                                        OutlinedButton(
                                            enabled = !isReindexingWorkspace,
                                            onClick = { viewModel.reindexDownloadsAndWorkspace() },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (isReindexingWorkspace) "Scanning…" else "Reindex")
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "cw_workspace_toggles") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SettingsSwitchCard(
                                    title = "Auto-Organize Imports into library/{series}/{episode}",
                                    subtitle = "Automatically structure imported local media inside your Workspace folder",
                                    checked = prefs.autoOrganizeImportsToWorkspace,
                                    onCheckedChange = { viewModel.setBooleanSetting("auto_organize_imports", it) }
                                )
                                SettingsSwitchCard(
                                    title = "Auto-Backup Snapshots to Workspace",
                                    subtitle = "Default new encrypted .kurobackup files into Workspace/backups/",
                                    checked = prefs.autoBackupToWorkspace,
                                    onCheckedChange = { viewModel.setBooleanSetting("auto_backup_workspace", it) }
                                )
                                SettingsSwitchCard(
                                    title = "Auto-Enrich AniList Metadata on Import",
                                    subtitle = "Fetch posters, synopsis & episode counts automatically when adding series",
                                    checked = prefs.autoEnrichAniListOnImport,
                                    onCheckedChange = { viewModel.setBooleanSetting("auto_enrich_anilist", it) }
                                )
                                KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                    SettingsSliderItem(
                                        label = "Folder Import Subfolder Scan Depth",
                                        valueText = "${prefs.scanSubfoldersDepth} levels",
                                        value = prefs.scanSubfoldersDepth.toFloat(),
                                        valueRange = 1f..8f,
                                        steps = 6,
                                        onValueChange = { viewModel.setIntSetting("scan_subfolders_depth", it.toInt()) }
                                    )
                                }
                            }
                        }

                        item(key = "storage_header") {
                            SettingsSectionHeading(
                                title = "Universal Cloud Sources",
                                subtitle = "Cloudflare R2, AWS S3, Spaces, B2, Wasabi, MinIO & Workers"
                            )
                        }
                        item(key = "storage_actions") {
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "All credentials are encrypted strictly in Android Keystore and never written to your Workspace folder.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(10.dp))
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
                                        Text(if (isScanningCloud) "Scanning…" else "Fetch R2/S3")
                                    }
                                }
                            }
                        }

                        item(key = "auto_index_switch") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SettingsSwitchCard(
                                    title = "Background Cloud Auto-Indexer",
                                    subtitle = "Scan S3 / R2 buckets every 6h for new episodes in Library",
                                    checked = prefs.autoIndexCloudEnabled,
                                    onCheckedChange = { viewModel.setAutoIndexCloudEnabled(it) }
                                )
                                SettingsSwitchCard(
                                    title = "Vault Downloads on Wi-Fi Only",
                                    subtitle = "Restrict background KRV2 AES-GCM offline caching to unmetered Wi-Fi",
                                    checked = prefs.vaultWifiOnly,
                                    onCheckedChange = { viewModel.setVaultWifiOnly(it) }
                                )
                            }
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
                                    onDelete = {
                                        requestConfirmOrRun(
                                            title = "Remove Cloud Profile?",
                                            message = "Delete '${profile.name}' (${profile.providerType.shortBadge}) and remove its encrypted credentials from Android Keystore?",
                                            confirmLabel = "Remove Profile"
                                        ) { viewModel.deleteStorageProfile(profile.id) }
                                    }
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

                        item(key = "cw_notifications_heading") {
                            SettingsSectionHeading(
                                title = "System Progress Notifications",
                                subtitle = "Live Android notification tray bars for background jobs"
                            )
                        }
                        item(key = "cw_notifications_switches") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SettingsSwitchCard(
                                    title = "Upload Progress Notifications",
                                    subtitle = "Show live percentage bar during 3-way S3 / R2 uploads",
                                    checked = prefs.notifyUploadProgress,
                                    onCheckedChange = { viewModel.setBooleanSetting("notify_upload", it) }
                                )
                                SettingsSwitchCard(
                                    title = "Download Progress Notifications",
                                    subtitle = "Show live progress while caching Offline Vault episodes",
                                    checked = prefs.notifyDownloadProgress,
                                    onCheckedChange = { viewModel.setBooleanSetting("notify_download", it) }
                                )
                                SettingsSwitchCard(
                                    title = "Pre-Transcode Notifications",
                                    subtitle = "Show real-time hardware Media3 encoding percentage",
                                    checked = prefs.notifyTranscodeProgress,
                                    onCheckedChange = { viewModel.setBooleanSetting("notify_transcode", it) }
                                )
                                SettingsSwitchCard(
                                    title = "Torrent Server Status Notification",
                                    subtitle = "Show active localhost port & peer count while streaming magnets",
                                    checked = prefs.notifyTorrentServer,
                                    onCheckedChange = { viewModel.setBooleanSetting("notify_torrent", it) }
                                )
                            }
                        }

                        item(key = "cw_safety_maintenance") {
                            SettingsSectionHeading(
                                title = "Safety, Maintenance & About",
                                subtitle = "Confirmation safeguards, cache cleanup & Studio defaults"
                            )
                        }
                        item(key = "cw_confirm_switch") {
                            SettingsSwitchCard(
                                title = "Confirm Destructive Actions",
                                subtitle = "Show confirmation dialogs before deleting media, playlists, profiles, or ending parties",
                                checked = prefs.confirmDestructiveActions,
                                onCheckedChange = { viewModel.setBooleanSetting("confirm_destructive", it) },
                                testTag = "setting_confirm_destructive_switch"
                            )
                        }
                        item(key = "cw_maintenance_card") {
                            KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
                                Text("Kuro Media Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = scheme.primary)
                                Text("Version v1.01-beta • 120Hz Editorial Cinema & Torrent Engine", style = MaterialTheme.typography.labelLarge)
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Local-first media suite with Google M3 player scrubber, minimalist PiP, opposite-side Volume/Brightness HUDs, swipeable 120Hz pages, Workspace folder organization, direct Torrent/Magnet server, hardware pre-transcoding, live Android notifications, ASS vector/karaoke subtitles, and E2EE Sync Vaults.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = {
                                            requestConfirmOrRun(
                                                title = "Clear Temporary Cache?",
                                                message = "Delete temporary thumbnails and transcoder staging files? Your library, Vault, and Workspace media remain untouched.",
                                                confirmLabel = "Clear Cache",
                                                destructive = false
                                            ) { viewModel.clearTemporaryCache() }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_clear_cache_button")
                                    ) {
                                        Icon(Icons.Rounded.CleaningServices, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Clear Cache")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            requestConfirmOrRun(
                                                title = "Reset Studio Preferences?",
                                                message = "Restore playback, gesture, display, blur, notification, and torrent settings to factory defaults? Your library, profile, and cloud keys stay safe.",
                                                confirmLabel = "Reset Defaults",
                                                destructive = true
                                            ) { viewModel.resetStudioPreferencesToDefaults() }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_reset_defaults_button")
                                    ) {
                                        Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Reset Prefs")
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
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

    KuroConfirmDialog(
        visible = pendingConfirmAction != null,
        title = pendingConfirmTitle,
        message = pendingConfirmMessage,
        confirmLabel = pendingConfirmLabel,
        destructive = pendingConfirmDestructive,
        onConfirm = { pendingConfirmAction?.invoke() },
        onDismiss = { pendingConfirmAction = null }
    )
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
