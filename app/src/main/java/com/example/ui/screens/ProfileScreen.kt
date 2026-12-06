package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tonality
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.KuroPreferences
import com.example.data.model.KuroThemePreset
import com.example.data.model.UiState
import com.example.ui.components.KuroBadge
import com.example.ui.components.KuroConfirmDialog
import com.example.ui.components.KuroDialog
import com.example.ui.components.KuroLottieAccent
import com.example.ui.components.KuroLottieVisual
import com.example.ui.components.KuroSurfaceCard
import com.example.ui.components.kuroBounceClick
import com.example.ui.theme.KuroMotion
import com.example.ui.theme.LocalBottomChromePadding
import com.example.viewmodel.KuroViewModel

@Composable
fun ProfileScreen(
    viewModel: KuroViewModel,
    onOpenStats: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    onOpenStudio: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val library by viewModel.libraryItems.collectAsStateWithLifecycle()
    val vaultItems by viewModel.vaultItems.collectAsStateWithLifecycle()
    val playlistsState by viewModel.playlistsState.collectAsStateWithLifecycle()
    val storageProfiles by viewModel.storageProfiles.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val syncVaultState by viewModel.syncVaultState.collectAsStateWithLifecycle()
    val workspaceSummary by viewModel.workspaceSummary.collectAsStateWithLifecycle()
    val workspaceBackups by viewModel.workspaceBackups.collectAsStateWithLifecycle()
    val isReindexingWorkspace by viewModel.isReindexingWorkspace.collectAsStateWithLifecycle()
    val isUploadingAvatar by viewModel.isUploadingAvatar.collectAsStateWithLifecycle()
    val playlists = (playlistsState as? UiState.Success)?.data.orEmpty()

    val profile = prefs.profile
    val r2AvatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            viewModel.uploadProfileAvatarToR2(uri)
        }
    }
    var showEditDialog by remember { mutableStateOf(false) }
    var showBackupExportDialog by remember { mutableStateOf(false) }
    var exportBackupToWorkspaceMode by remember { mutableStateOf(false) }
    var showBackupImportDialog by remember { mutableStateOf(false) }
    var showLinkPassphraseDialog by remember { mutableStateOf(false) }
    var showConfirmUnlinkVault by remember { mutableStateOf(false) }
    var revealPassphrase by remember { mutableStateOf(false) }

    var backupPassphrase by remember { mutableStateOf("") }
    var includeStorageKeys by remember { mutableStateOf(true) }
    var pendingExportPass by remember { mutableStateOf("") }
    var pendingExportIncludeKeys by remember { mutableStateOf(true) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }

    val workspaceFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.configureWorkspaceFolder(treeUri)
        }
    }

    val exportDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null && pendingExportPass.isNotBlank()) {
            viewModel.exportEncryptedBackupToUri(uri, pendingExportPass, pendingExportIncludeKeys)
        }
    }

    val importDocLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingImportUri = uri
            backupPassphrase = ""
            showBackupImportDialog = true
        }
    }

    val measuredChrome = LocalBottomChromePadding.current
    val bottomPadding = (if (measuredChrome > 0.dp) measuredChrome else 104.dp) + 32.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .testTag("profile_screen_root"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        "More",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Profile, encrypted sync, stats, vault & studio",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                KuroBadge(text = "v1.01-beta")
            }
        }

        // Hero Profile Identity Card
        item(key = "hero_identity") {
            KuroSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProfileAvatarBadge(
                        avatarUri = profile.effectiveAvatarSource,
                        presetId = profile.avatarPresetId,
                        sizeDp = 74
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = profile.displayName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            if (profile.avatarCloudUrl.isNotBlank()) {
                                KuroBadge(text = "R2 ICON")
                            }
                        }
                        Text(
                            text = profile.formattedHandle,
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.primary
                        )
                        if (profile.bio.isNotBlank()) {
                            Text(
                                text = profile.bio,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { showEditDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("edit_profile_button")
                    ) {
                        Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit Profile")
                    }
                    OutlinedButton(
                        onClick = { viewModel.reopenSetupWizard() },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("rerun_wizard_button")
                    ) {
                        Icon(Icons.Rounded.AutoFixHigh, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Setup Wizard")
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    enabled = !isUploadingAvatar,
                    onClick = {
                        r2AvatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("upload_avatar_r2_button")
                ) {
                    Icon(Icons.Rounded.CloudUpload, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isUploadingAvatar) "Uploading Profile Icon to R2…"
                        else if (profile.avatarCloudUrl.isNotBlank()) "Update R2 Watch Party Icon"
                        else "Upload Profile Icon to R2 (Watch Parties)"
                    )
                }
            }
        }

        // Shared Cross-Device Passphrase Sync Vault (Zero-Login E2EE Firestore Backend)
        item(key = "cross_device_sync_vault") {
            KuroSurfaceCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sync_vault_card"),
                contentPadding = PaddingValues(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.CloudSync, null, tint = scheme.primary)
                        Column {
                            Text(
                                "Cross-Device Sync Vault",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Zero-login E2EE Firestore sync for Library, Progress & Bookmarks",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                    if (syncVaultState.isSyncing) {
                        KuroLottieAccent(visual = KuroLottieVisual.SYNC_PULSE, size = 32.dp, tint = scheme.primary)
                    } else if (syncVaultState.enabled) {
                        KuroBadge(text = "E2EE ACTIVE")
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (syncVaultState.enabled) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Vault Passphrase", style = MaterialTheme.typography.labelSmall, color = scheme.primary)
                                Text(
                                    text = if (revealPassphrase) syncVaultState.passphrase else "KURO-••••-••••-••••-••••",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (syncVaultState.statusSummary.isNotBlank()) {
                                    Text(
                                        text = syncVaultState.statusSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row {
                                IconButton(onClick = { revealPassphrase = !revealPassphrase }) {
                                    Icon(
                                        if (revealPassphrase) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle passphrase"
                                    )
                                }
                                IconButton(onClick = {
                                    clipboard.setText(AnnotatedString(syncVaultState.passphrase))
                                    viewModel.showToast("Copied Sync Vault passphrase")
                                }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy passphrase", tint = scheme.primary)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            enabled = !syncVaultState.isSyncing,
                            onClick = { viewModel.syncVaultNow() },
                            modifier = Modifier
                                .weight(1.2f)
                                .testTag("sync_vault_now_button")
                        ) {
                            Icon(Icons.Rounded.Sync, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (syncVaultState.isSyncing) "Syncing…" else "Sync Now")
                        }
                        OutlinedButton(
                            onClick = {
                                if (prefs.confirmDestructiveActions) {
                                    showConfirmUnlinkVault = true
                                } else {
                                    viewModel.unlinkSyncVault()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("unlink_sync_vault_button")
                        ) {
                            Icon(Icons.Rounded.LinkOff, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Unlink")
                        }
                    }
                } else {
                    Text(
                        "Create a passphrase-derived encrypted vault so future Windows, Linux, or Web Kuro apps can sync your library, resume timestamps, and scene bookmarks automatically — S3 keys never leave this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { viewModel.generateAndEnableSyncVault() },
                            modifier = Modifier
                                .weight(1.1f)
                                .testTag("generate_sync_vault_button")
                        ) {
                            Icon(Icons.Rounded.Key, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Create Vault")
                        }
                        OutlinedButton(
                            onClick = { showLinkPassphraseDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("link_sync_vault_button")
                        ) {
                            Text("Link Phrase")
                        }
                    }
                }
            }
        }

        // Clean section divider separating the top 2 hero cards (Profile + Sync Vault) from Stats, Vault, Studio & Tools
        item(key = "more_section_divider") {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 2.dp),
                color = scheme.outlineVariant.copy(alpha = 0.45f)
            )
        }

        // Hub Destinations: Stats, Vault & Lists, Kuro Studio
        item(key = "more_destinations_group") {
            val hoursWatched = profile.totalWatchTimeMs / 3_600_000.0
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MoreDestinationRowCard(
                    icon = Icons.Rounded.BarChart,
                    title = "Stats",
                    subtitle = "${String.format("%.1fh", hoursWatched)} watched • ${profile.watchStreakDays}d streak • ${library.size} items",
                    badgeText = "${bookmarks.size} PINS",
                    tag = "more_open_stats_button",
                    onClick = onOpenStats
                )
                MoreDestinationRowCard(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    title = "Vault & Lists",
                    subtitle = "${vaultItems.size} encrypted offline • ${playlists.size} playlists • ${bookmarks.size} pins",
                    badgeText = if (vaultItems.isNotEmpty()) "KRV2" else null,
                    tag = "more_open_vault_button",
                    onClick = onOpenVault
                )
                MoreDestinationRowCard(
                    icon = Icons.Rounded.Tune,
                    title = "Kuro Studio",
                    subtitle = "24+ themes, custom colors, gestures, subtitles, torrent server & ${storageProfiles.size} R2/S3 bucket(s)",
                    badgeText = "70+ OPS",
                    tag = "more_open_studio_button",
                    onClick = onOpenStudio
                )
            }
        }

        // Quick Display Panel Switch (OLED vs Non-OLED LCD)
        item(key = "display_panel_switch") {
            KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Text(
                    "Display Panel Mode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Instant switch between Mint Obsidian (OLED) and Mint Slate (Non-OLED LCD).",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    ThemeQuickPill(
                        title = "Mint Obsidian",
                        subtitle = "OLED Dark",
                        icon = Icons.Rounded.DarkMode,
                        selected = prefs.themePreset == KuroThemePreset.MINT_OBSIDIAN,
                        tag = "quick_theme_oled",
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.setThemePreset(KuroThemePreset.MINT_OBSIDIAN) }
                    )
                    ThemeQuickPill(
                        title = "Mint Slate",
                        subtitle = "Non-OLED LCD",
                        icon = Icons.Rounded.Tonality,
                        selected = prefs.themePreset == KuroThemePreset.MINT_SLATE_LCD,
                        tag = "quick_theme_lcd",
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.setThemePreset(KuroThemePreset.MINT_SLATE_LCD) }
                    )
                }
            }
        }

        // Kuro Workspace Folder & Managed Backups (v1.0005)
        item(key = "workspace_folder_card") {
            val hasWorkspace = workspaceSummary.treeUriString.isNotBlank()
            KuroSurfaceCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_workspace_card"),
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, null, tint = scheme.primary)
                        Column {
                            Text(
                                "Kuro Workspace Folder",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                if (hasWorkspace) {
                                    "${workspaceSummary.displayName.ifBlank { "Selected Folder" }} • library/{series}/{episode}"
                                } else {
                                    "Pick one root folder for library/{series}/{episode}, downloads/, transcodes/ & backups/"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                    if (hasWorkspace) {
                        KuroBadge(text = "${workspaceSummary.totalMediaFiles} FILES")
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    "S3/R2 secret keys, JWT tokens & Sync Vault passphrases stay locked in Android Keystore and are never saved unencrypted inside this folder.",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )

                if (hasWorkspace) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Series: ${workspaceSummary.librarySeriesCount}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Transcodes: ${workspaceSummary.transcodeCount}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Backups: ${workspaceBackups.size}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = scheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { workspaceFolderLauncher.launch(null) },
                        modifier = Modifier
                            .weight(1.1f)
                            .testTag("profile_choose_workspace_button")
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (hasWorkspace) "Change Folder" else "Choose Folder")
                    }
                    if (hasWorkspace) {
                        OutlinedButton(
                            enabled = !isReindexingWorkspace,
                            onClick = { viewModel.reindexDownloadsAndWorkspace() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_reindex_workspace_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isReindexingWorkspace) "Scanning…" else "Reindex")
                        }
                    }
                }

                if (hasWorkspace && workspaceBackups.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Workspace Snapshots (backups/)",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        workspaceBackups.take(5).forEach { bk ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = scheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .kuroBounceClick(pressedScale = 0.98f) {
                                        pendingImportUri = Uri.parse(bk.uriString)
                                        backupPassphrase = ""
                                        showBackupImportDialog = true
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            bk.fileName,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            "${(bk.sizeBytes / 1024).coerceAtLeast(1)} KB • Tap to restore",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(Icons.Rounded.Restore, contentDescription = "Restore backup", tint = scheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Encrypted Local Backup & Restore
        item(key = "local_backup") {
            val hasWorkspace = workspaceSummary.treeUriString.isNotBlank()
            KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Text("Encrypted Backup & Restore", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Export a full AES-256-GCM .kurobackup snapshot to your Workspace backups/ folder or any external location.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                if (hasWorkspace) {
                    Button(
                        onClick = {
                            backupPassphrase = ""
                            exportBackupToWorkspaceMode = true
                            showBackupExportDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_workspace_backup_button")
                    ) {
                        Icon(Icons.Rounded.Backup, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Snapshot to Workspace/backups/")
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            backupPassphrase = ""
                            exportBackupToWorkspaceMode = false
                            showBackupExportDialog = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_backup_button")
                    ) {
                        Icon(Icons.Rounded.Backup, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export File")
                    }
                    OutlinedButton(
                        onClick = { importDocLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_backup_button")
                    ) {
                        Icon(Icons.Rounded.Restore, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Restore File")
                    }
                }
            }
        }
    }

    EditProfileDialog(
        visible = showEditDialog,
        initialUsername = profile.username,
        initialDisplayName = profile.displayName,
        initialBio = profile.bio,
        initialAvatarUri = profile.effectiveAvatarSource,
        initialPresetId = profile.avatarPresetId,
        isUploadingAvatar = isUploadingAvatar,
        onUploadToR2 = { uri -> viewModel.uploadProfileAvatarToR2(uri) },
        onDismiss = { showEditDialog = false },
        onSave = { u, d, b, uri, preset ->
            viewModel.updateProfile(u, d, b, uri, preset)
            showEditDialog = false
        }
    )

    var linkPhraseDraft by remember(showLinkPassphraseDialog) { mutableStateOf("") }
    KuroDialog(
        visible = showLinkPassphraseDialog,
        onDismissRequest = { showLinkPassphraseDialog = false },
        title = "Link Sync Vault",
        subtitle = "Enter your KURO passphrase from another device to decrypt and merge your synced library.",
        confirmAction = {
            Button(
                enabled = linkPhraseDraft.trim().length >= 8,
                onClick = {
                    viewModel.linkSyncVaultPassphrase(linkPhraseDraft.trim())
                    showLinkPassphraseDialog = false
                },
                modifier = Modifier.testTag("confirm_link_sync_vault_button")
            ) { Text("Link & Sync") }
        },
        dismissAction = {
            TextButton(onClick = { showLinkPassphraseDialog = false }) { Text("Cancel") }
        }
    ) {
        OutlinedTextField(
            value = linkPhraseDraft,
            onValueChange = { linkPhraseDraft = it },
            label = { Text("Sync Vault Passphrase") },
            placeholder = { Text("KURO-XXXX-XXXX-XXXX-XXXX") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("link_sync_vault_input")
        )
    }

    KuroDialog(
        visible = showBackupExportDialog,
        onDismissRequest = { showBackupExportDialog = false },
        title = if (exportBackupToWorkspaceMode) "Backup to Workspace/backups/" else "Export Encrypted Backup",
        subtitle = "Choose a strong passphrase to encrypt your .kurobackup file with AES-256-GCM.",
        confirmAction = {
            Button(
                enabled = backupPassphrase.length >= 4,
                onClick = {
                    pendingExportPass = backupPassphrase
                    pendingExportIncludeKeys = includeStorageKeys
                    showBackupExportDialog = false
                    if (exportBackupToWorkspaceMode) {
                        viewModel.exportBackupToWorkspace(pendingExportPass, pendingExportIncludeKeys)
                    } else {
                        exportDocLauncher.launch("kuro_backup_${System.currentTimeMillis()}.kurobackup")
                    }
                }
            ) { Text(if (exportBackupToWorkspaceMode) "Save to Workspace" else "Save File") }
        },
        dismissAction = {
            TextButton(onClick = { showBackupExportDialog = false }) { Text("Cancel") }
        }
    ) {
        OutlinedTextField(
            value = backupPassphrase,
            onValueChange = { backupPassphrase = it },
            label = { Text("Passphrase (min 4 chars)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = includeStorageKeys, onCheckedChange = { includeStorageKeys = it })
            Text("Include encrypted S3 / R2 storage keys", style = MaterialTheme.typography.bodySmall)
        }
    }

    KuroDialog(
        visible = showBackupImportDialog && pendingImportUri != null,
        onDismissRequest = { showBackupImportDialog = false },
        title = "Restore Backup",
        subtitle = "Enter the passphrase used when exporting your .kurobackup snapshot.",
        confirmAction = {
            Button(
                enabled = backupPassphrase.isNotBlank(),
                onClick = {
                    val uri = pendingImportUri ?: return@Button
                    viewModel.importEncryptedBackupFromUri(uri, backupPassphrase)
                    showBackupImportDialog = false
                    pendingImportUri = null
                }
            ) { Text("Decrypt & Restore") }
        },
        dismissAction = {
            TextButton(onClick = { showBackupImportDialog = false }) { Text("Cancel") }
        }
    ) {
        OutlinedTextField(
            value = backupPassphrase,
            onValueChange = { backupPassphrase = it },
            label = { Text("Backup Passphrase") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }

    KuroConfirmDialog(
        visible = showConfirmUnlinkVault,
        title = "Unlink Sync Vault?",
        message = "This stops cross-device E2EE Firestore syncing on this phone. Your local library stays intact, and you can relink with your KURO passphrase anytime.",
        confirmLabel = "Unlink Vault",
        destructive = true,
        icon = Icons.Rounded.LinkOff,
        onConfirm = { viewModel.unlinkSyncVault() },
        onDismiss = { showConfirmUnlinkVault = false }
    )
}

@Composable
private fun ThemeQuickPill(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh,
        animationSpec = KuroMotion.fastTween(),
        label = "theme_pill_bg_$tag"
    )
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        modifier = modifier
            .kuroBounceClick(pressedScale = 0.96f, onClick = onClick)
            .testTag(tag)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = scheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun MoreDestinationRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeText: String? = null,
    tag: String,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    KuroSurfaceCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = scheme.primaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (!badgeText.isNullOrBlank()) {
                        KuroBadge(text = badgeText)
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open $title",
                tint = scheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EditProfileDialog(
    visible: Boolean,
    initialUsername: String,
    initialDisplayName: String,
    initialBio: String,
    initialAvatarUri: String,
    initialPresetId: Int,
    isUploadingAvatar: Boolean = false,
    onUploadToR2: (Uri) -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Int) -> Unit
) {
    var username by remember(visible, initialUsername) { mutableStateOf(initialUsername) }
    var displayName by remember(visible, initialDisplayName) { mutableStateOf(initialDisplayName) }
    var bio by remember(visible, initialBio) { mutableStateOf(initialBio) }
    var avatarUri by remember(visible, initialAvatarUri) { mutableStateOf(initialAvatarUri) }
    var presetId by remember(visible, initialPresetId) { mutableIntStateOf(initialPresetId) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            avatarUri = uri.toString()
            onUploadToR2(uri)
        }
    }
    val validUsername = KuroPreferences.isValidUsername(username)

    KuroDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = "Edit Profile",
        subtitle = "Account-free handle & R2-synced Watch Party avatar.",
        confirmAction = {
            Button(
                enabled = validUsername && displayName.isNotBlank(),
                onClick = { onSave(username, displayName, bio, avatarUri, presetId) },
                modifier = Modifier.testTag("save_profile_button")
            ) { Text("Save") }
        },
        dismissAction = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProfileAvatarBadge(avatarUri = avatarUri, presetId = presetId, sizeDp = 56)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    enabled = !isUploadingAvatar,
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isUploadingAvatar) "Uploading to R2…" else "Pick & Upload to R2")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..5).forEach { id ->
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(presetAvatarBrush(id))
                                .border(
                                    width = if (avatarUri.isBlank() && presetId == id) 2.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = CircleShape
                                )
                                .clickable {
                                    presetId = id
                                    avatarUri = ""
                                }
                        )
                    }
                }
            }
        }
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            prefix = { Text("@") },
            isError = !validUsername,
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("edit_profile_username_input")
        )
        OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it },
            label = { Text("Display Name") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("edit_profile_displayname_input")
        )
        OutlinedTextField(
            value = bio,
            onValueChange = { bio = it },
            label = { Text("Bio") },
            maxLines = 2,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
