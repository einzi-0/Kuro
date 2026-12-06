package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tonality
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.KuroPreferences
import com.example.data.model.KuroThemePreset
import com.example.ui.components.GlassCard
import com.example.ui.components.kuroBounceClick
import com.example.viewmodel.KuroViewModel

@Composable
fun ProfileScreen(
    viewModel: KuroViewModel
) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val library by viewModel.libraryItems.collectAsStateWithLifecycle()
    val storageProfiles by viewModel.storageProfiles.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()

    val profile = prefs.profile
    var showEditDialog by remember { mutableStateOf(false) }
    var showBackupExportDialog by remember { mutableStateOf(false) }
    var showBackupImportDialog by remember { mutableStateOf(false) }
    var backupPassphrase by remember { mutableStateOf("") }
    var includeStorageKeys by remember { mutableStateOf(true) }
    var pendingExportPass by remember { mutableStateOf("") }
    var pendingExportIncludeKeys by remember { mutableStateOf(true) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }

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
            showBackupImportDialog = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("profile_screen_root"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "Profile",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        // Hero Profile Identity Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProfileAvatarBadge(
                    avatarUri = profile.avatarUri,
                    presetId = profile.avatarPresetId,
                    sizeDp = 74
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = profile.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = profile.formattedHandle,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (profile.bio.isNotBlank()) {
                        Text(
                            text = profile.bio,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { showEditDialog = true },
                    modifier = Modifier.weight(1f).testTag("edit_profile_button")
                ) {
                    Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Edit Profile")
                }
                OutlinedButton(
                    onClick = { viewModel.reopenSetupWizard() },
                    modifier = Modifier.weight(1f).testTag("rerun_wizard_button")
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Setup Wizard")
                }
            }
        }

        // Quick Display Panel Switch (OLED vs Non-OLED LCD)
        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
            Text(
                "Display Panel Mode",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Instant switch between Mint Obsidian (OLED) and Mint Slate (Non-OLED LCD).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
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

        // Personal Watch-Time Analytics Bento Grid
        Text("Watch Analytics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        val hoursWatched = profile.totalWatchTimeMs / 3_600_000.0
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            AnalyticsStatCard(
                icon = Icons.Rounded.Schedule,
                value = String.format("%.1fh", hoursWatched),
                label = "Watch Time",
                modifier = Modifier.weight(1f)
            )
            AnalyticsStatCard(
                icon = Icons.Rounded.LocalFireDepartment,
                value = "${profile.watchStreakDays}d",
                label = "Streak",
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            AnalyticsStatCard(
                icon = Icons.Rounded.Movie,
                value = "${library.size} (${bookmarks.size} pins)",
                label = "Library & Pins",
                modifier = Modifier.weight(1f)
            )
            AnalyticsStatCard(
                icon = Icons.Rounded.CloudQueue,
                value = "${storageProfiles.size}",
                label = "Cloud Buckets",
                modifier = Modifier.weight(1f)
            )
        }

        // Encrypted Backup & Restore
        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
            Text("Encrypted Local Backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Your profile, library, playlists, bookmarks & cloud storage keys stay 100% private on-device. Export an AES-256 encrypted backup anytime.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        backupPassphrase = ""
                        showBackupExportDialog = true
                    },
                    modifier = Modifier.weight(1f).testTag("export_backup_button")
                ) {
                    Icon(Icons.Rounded.Backup, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export")
                }
                OutlinedButton(
                    onClick = { importDocLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f).testTag("import_backup_button")
                ) {
                    Icon(Icons.Rounded.Restore, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restore")
                }
            }
        }

        Spacer(Modifier.height(110.dp))
    }

    if (showEditDialog) {
        EditProfileDialog(
            initialUsername = profile.username,
            initialDisplayName = profile.displayName,
            initialBio = profile.bio,
            initialAvatarUri = profile.avatarUri,
            initialPresetId = profile.avatarPresetId,
            onDismiss = { showEditDialog = false },
            onSave = { u, d, b, uri, preset ->
                viewModel.updateProfile(u, d, b, uri, preset)
                showEditDialog = false
            }
        )
    }

    if (showBackupExportDialog) {
        AlertDialog(
            onDismissRequest = { showBackupExportDialog = false },
            title = { Text("Export Encrypted Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Choose a strong passphrase to encrypt your .kurobackup file with AES-256-GCM.")
                    OutlinedTextField(
                        value = backupPassphrase,
                        onValueChange = { backupPassphrase = it },
                        label = { Text("Passphrase (min 4 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = includeStorageKeys, onCheckedChange = { includeStorageKeys = it })
                        Text("Include encrypted S3 / R2 storage keys", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = backupPassphrase.length >= 4,
                    onClick = {
                        pendingExportPass = backupPassphrase
                        pendingExportIncludeKeys = includeStorageKeys
                        showBackupExportDialog = false
                        exportDocLauncher.launch("kuro_backup_${System.currentTimeMillis()}.kurobackup")
                    }
                ) { Text("Save File") }
            },
            dismissButton = {
                TextButton(onClick = { showBackupExportDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showBackupImportDialog && pendingImportUri != null) {
        AlertDialog(
            onDismissRequest = { showBackupImportDialog = false },
            title = { Text("Restore Backup") },
            text = {
                OutlinedTextField(
                    value = backupPassphrase,
                    onValueChange = { backupPassphrase = it },
                    label = { Text("Backup Passphrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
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
            dismissButton = {
                TextButton(onClick = { showBackupImportDialog = false }) { Text("Cancel") }
            }
        )
    }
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
    val containerColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        label = "theme_pill_bg_$tag"
    )
    val borderColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        label = "theme_pill_border_$tag"
    )
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
        modifier = modifier
            .kuroBounceClick(pressedScale = 0.96f, onClick = onClick)
            .testTag(tag)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AnalyticsStatCard(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    GlassCard(modifier = modifier, contentPadding = PaddingValues(14.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(8.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EditProfileDialog(
    initialUsername: String,
    initialDisplayName: String,
    initialBio: String,
    initialAvatarUri: String,
    initialPresetId: Int,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Int) -> Unit
) {
    var username by remember { mutableStateOf(initialUsername) }
    var displayName by remember { mutableStateOf(initialDisplayName) }
    var bio by remember { mutableStateOf(initialBio) }
    var avatarUri by remember { mutableStateOf(initialAvatarUri) }
    var presetId by remember { mutableIntStateOf(initialPresetId) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) avatarUri = uri.toString()
    }
    val validUsername = KuroPreferences.isValidUsername(username)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ProfileAvatarBadge(avatarUri = avatarUri, presetId = presetId, sizeDp = 56)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pick Photo")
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
                    modifier = Modifier.fillMaxWidth().testTag("edit_profile_username_input")
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_profile_displayname_input")
                )
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it },
                    label = { Text("Bio") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = validUsername && displayName.isNotBlank(),
                onClick = { onSave(username, displayName, bio, avatarUri, presetId) },
                modifier = Modifier.testTag("save_profile_button")
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
