package com.example.ui.screens

import android.net.Uri
import android.os.Build
import android.view.Display
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tonality
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.KuroLocalPrefs
import com.example.data.local.KuroPreferences
import com.example.data.model.AssOverrideMode
import com.example.data.model.KuroThemePreset
import com.example.data.model.StorageProfile
import com.example.data.model.StorageProviderType
import com.example.data.model.SubtitleStyleConfig
import com.example.ui.components.SubtitleLivePreviewBox

@Composable
fun SetupWizardScreen(
    prefs: KuroLocalPrefs,
    onSelectTheme: (KuroThemePreset) -> Unit,
    onSaveProfile: (username: String, displayName: String, bio: String, avatarUri: String, presetId: Int) -> Unit,
    onSaveStorageProfile: (StorageProfile) -> Unit,
    onTestStorageProfile: (StorageProfile, (String) -> Unit) -> Unit,
    onToggleAutoRotate: (Boolean) -> Unit,
    onToggleHighRefresh: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onUpdateSubtitleStyle: (SubtitleStyleConfig) -> Unit,
    onRestoreBackupUri: (Uri, String, () -> Unit) -> Unit,
    onComplete: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var step by remember { mutableIntStateOf(0) }
    val totalSteps = 5

    // Profile draft state
    var username by remember(prefs.profile.username) { mutableStateOf(prefs.profile.username) }
    var displayName by remember(prefs.profile.displayName) { mutableStateOf(prefs.profile.displayName) }
    var bio by remember(prefs.profile.bio) { mutableStateOf(prefs.profile.bio) }
    var avatarUri by remember(prefs.profile.avatarUri) { mutableStateOf(prefs.profile.avatarUri) }
    var avatarPreset by remember(prefs.profile.avatarPresetId) { mutableIntStateOf(prefs.profile.avatarPresetId) }

    // Storage draft state
    var provider by remember { mutableStateOf(StorageProviderType.CLOUDFLARE_R2) }
    var storageName by remember { mutableStateOf("My Cloudflare R2") }
    var endpointUrl by remember { mutableStateOf("") }
    var bucketName by remember { mutableStateOf("") }
    var region by remember { mutableStateOf(StorageProviderType.CLOUDFLARE_R2.defaultRegion) }
    var accessKey by remember { mutableStateOf("") }
    var secretKey by remember { mutableStateOf("") }
    var testResultMsg by remember { mutableStateOf<String?>(null) }

    // Restore backup state
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var restorePassphrase by remember { mutableStateOf("") }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) avatarUri = uri.toString()
    }
    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingRestoreUri = uri
    }

    val detectedRefreshHz = remember(context) {
        runCatching {
            val disp: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display
            } else {
                @Suppress("DEPRECATION")
                (context.getSystemService(android.content.Context.WINDOW_SERVICE) as? android.view.WindowManager)?.defaultDisplay
            }
            disp?.supportedModes?.maxOfOrNull { it.refreshRate }?.toInt() ?: 60
        }.getOrDefault(60)
    }

    val animatedBg by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.background,
        animationSpec = tween(360),
        label = "wizard_bg_morph"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(animatedBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("setup_wizard_root")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Animated Step Indicator Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(totalSteps) { index ->
                        val active = index == step
                        val done = index < step
                        val pillWidth by animateDpAsState(
                            targetValue = if (active) 34.dp else 10.dp,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                            label = "step_dot_$index"
                        )
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(pillWidth)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        active -> MaterialTheme.colorScheme.primary
                                        done -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                        else -> MaterialTheme.colorScheme.outlineVariant
                                    }
                                )
                        )
                    }
                }
                TextButton(
                    onClick = {
                        onSaveProfile(username, displayName, bio, avatarUri, avatarPreset)
                        onComplete()
                    },
                    modifier = Modifier.testTag("wizard_skip_all_button")
                ) {
                    Text("Skip Setup", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Main Animated Step Content
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val forward = targetState >= initialState
                    val slideIn = slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) {
                        if (forward) it / 3 else -it / 3
                    } + fadeIn(tween(240))
                    val slideOut = slideOutHorizontally(spring(stiffness = Spring.StiffnessMedium)) {
                        if (forward) -it / 3 else it / 3
                    } + fadeOut(tween(180))
                    slideIn togetherWith slideOut
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "wizard_step_content"
            ) { currentStep ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (currentStep) {
                        0 -> WizardWelcomeStep(
                            detectedRefreshHz = detectedRefreshHz,
                            onRestoreBackup = { backupPicker.launch(arrayOf("*/*")) }
                        )
                        1 -> WizardThemeStep(
                            selectedPreset = prefs.themePreset,
                            onSelectTheme = { preset ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectTheme(preset)
                            }
                        )
                        2 -> WizardProfileStep(
                            username = username,
                            onUsernameChange = { username = it },
                            displayName = displayName,
                            onDisplayNameChange = { displayName = it },
                            bio = bio,
                            onBioChange = { bio = it },
                            avatarUri = avatarUri,
                            avatarPreset = avatarPreset,
                            onSelectPreset = {
                                avatarPreset = it
                                avatarUri = ""
                            },
                            onPickPhoto = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        )
                        3 -> WizardCloudStorageStep(
                            provider = provider,
                            onSelectProvider = { p ->
                                provider = p
                                region = p.defaultRegion
                                storageName = "My ${p.label}"
                                testResultMsg = null
                            },
                            storageName = storageName,
                            onStorageNameChange = { storageName = it },
                            endpointUrl = endpointUrl,
                            onEndpointChange = { endpointUrl = it },
                            bucketName = bucketName,
                            onBucketChange = { bucketName = it },
                            region = region,
                            onRegionChange = { region = it },
                            accessKey = accessKey,
                            onAccessKeyChange = { accessKey = it },
                            secretKey = secretKey,
                            onSecretKeyChange = { secretKey = it },
                            testResultMsg = testResultMsg,
                            onTestConnection = {
                                val draft = StorageProfile(
                                    name = storageName,
                                    providerType = provider,
                                    endpointUrl = endpointUrl,
                                    region = region,
                                    bucketName = bucketName,
                                    accessKeyId = accessKey,
                                    secretAccessKey = secretKey,
                                    pathStyleEnabled = provider.defaultPathStyle,
                                    isDefault = true
                                )
                                onTestStorageProfile(draft) { msg -> testResultMsg = msg }
                            }
                        )
                        4 -> WizardTheaterComfortStep(
                            prefs = prefs,
                            onToggleAutoRotate = onToggleAutoRotate,
                            onToggleHighRefresh = onToggleHighRefresh,
                            onToggleHaptics = onToggleHaptics,
                            onUpdateSubtitleStyle = onUpdateSubtitleStyle
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }

            // Bottom Navigation Bar
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step > 0) {
                        OutlinedButton(
                            onClick = { step-- },
                            modifier = Modifier.testTag("wizard_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Back")
                        }
                    } else {
                        Spacer(Modifier.width(12.dp))
                    }

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            when (step) {
                                2 -> {
                                    onSaveProfile(username, displayName, bio, avatarUri, avatarPreset)
                                    step++
                                }
                                3 -> {
                                    if (endpointUrl.isNotBlank() && (bucketName.isNotBlank() || provider == StorageProviderType.CLOUDFLARE_WORKER)) {
                                        onSaveStorageProfile(
                                            StorageProfile(
                                                name = storageName.ifBlank { "My ${provider.label}" },
                                                providerType = provider,
                                                endpointUrl = endpointUrl,
                                                region = region,
                                                bucketName = bucketName,
                                                accessKeyId = accessKey,
                                                secretAccessKey = secretKey,
                                                pathStyleEnabled = provider.defaultPathStyle,
                                                isDefault = true
                                            )
                                        )
                                    }
                                    step++
                                }
                                totalSteps - 1 -> {
                                    onSaveProfile(username, displayName, bio, avatarUri, avatarPreset)
                                    onComplete()
                                }
                                else -> step++
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.testTag(if (step == totalSteps - 1) "wizard_launch_button" else "wizard_next_button")
                    ) {
                        if (step == totalSteps - 1) {
                            Icon(Icons.Rounded.RocketLaunch, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Launch Kuro", fontWeight = FontWeight.Bold)
                        } else {
                            Text(if (step == 3 && endpointUrl.isBlank()) "Skip for Now" else "Continue")
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (pendingRestoreUri != null) {
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text("Restore Encrypted Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Enter the passphrase you used when exporting your Kuro backup.")
                    OutlinedTextField(
                        value = restorePassphrase,
                        onValueChange = { restorePassphrase = it },
                        label = { Text("Backup Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val uri = pendingRestoreUri ?: return@Button
                        onRestoreBackupUri(uri, restorePassphrase) {
                            pendingRestoreUri = null
                            onComplete()
                        }
                    }
                ) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun WizardWelcomeStep(
    detectedRefreshHz: Int,
    onRestoreBackup: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(24.dp))
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_wizard_hero_1796494819209),
            contentDescription = "Kuro Mint Obsidian Cinema Artwork",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.72f)
                    )
                )
        )
        Surface(
            shape = RoundedCornerShape(50),
            color = Color(0xCC061411),
            border = BorderStroke(1.dp, Color(0xFFCCFFEE).copy(alpha = 0.55f)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Speed, null, tint = Color(0xFFCCFFEE), modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("${detectedRefreshHz}Hz Native", style = MaterialTheme.typography.labelSmall, color = Color(0xFFCCFFEE))
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(18.dp)
        ) {
            Text(
                "KURO v1.0002",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFFCCFFEE),
                fontWeight = FontWeight.Bold
            )
            Text(
                "Zero-Account Cinema & Watch Parties",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }
    }

    Text(
        "Stream from Cloudflare R2, AWS S3, DigitalOcean Spaces, Backblaze B2, MinIO, or local storage with accurate ASS sign subtitles and buttery 120fps motion.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onRestoreBackup)
            .testTag("wizard_restore_backup_button")
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Restore, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Returning to Kuro?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "Restore your AES-256 encrypted profile, library & cloud keys",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun WizardThemeStep(
    selectedPreset: KuroThemePreset,
    onSelectTheme: (KuroThemePreset) -> Unit
) {
    Text("Choose Your Display Mood", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text(
        "Pick Mint Obsidian for OLED displays or Mint Slate for crisp, glare-free IPS/LCD panels. Watch the UI morph instantly.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    val featured = listOf(
        Triple(KuroThemePreset.MINT_OBSIDIAN, Icons.Rounded.DarkMode, "True #060A09 OLED dark with luminous #CCFFEE Mint accents"),
        Triple(KuroThemePreset.MINT_SLATE_LCD, Icons.Rounded.Tonality, "Elevated #141B1A slate surfaces tuned specifically for Non-OLED LCD screens"),
        Triple(KuroThemePreset.MINT_DAYLIGHT, Icons.Rounded.LightMode, "Clean daylight studio surface with deep emerald-mint contrast")
    )
    featured.forEach { (preset, icon, desc) ->
        val selected = selectedPreset == preset
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelectTheme(preset) }
                .testTag("wizard_theme_${preset.name.lowercase()}")
        ) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    icon,
                    null,
                    tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(preset.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (selected) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun WizardProfileStep(
    username: String,
    onUsernameChange: (String) -> Unit,
    displayName: String,
    onDisplayNameChange: (String) -> Unit,
    bio: String,
    onBioChange: (String) -> Unit,
    avatarUri: String,
    avatarPreset: Int,
    onSelectPreset: (Int) -> Unit,
    onPickPhoto: () -> Unit
) {
    val validUser = KuroPreferences.isValidUsername(username)
    Text("Create Your Kuro Identity", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text(
        "No Google sign-in required. Your handle is used locally and when hosting or joining Watch Parties.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        ProfileAvatarBadge(avatarUri = avatarUri, presetId = avatarPreset, sizeDp = 72)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPickPhoto) {
                Icon(Icons.Rounded.PhotoLibrary, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Choose Photo")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (0..5).forEach { id ->
                    val selected = avatarUri.isBlank() && avatarPreset == id
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(presetAvatarBrush(id))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { onSelectPreset(id) }
                    )
                }
            }
        }
    }

    OutlinedTextField(
        value = username,
        onValueChange = onUsernameChange,
        label = { Text("Username") },
        prefix = { Text("@") },
        supportingText = {
            Text(if (validUser) "Handle looks great!" else "3–24 letters, numbers, dots or underscores")
        },
        isError = username.isNotBlank() && !validUser,
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("wizard_username_input")
    )
    OutlinedTextField(
        value = displayName,
        onValueChange = onDisplayNameChange,
        label = { Text("Display Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("wizard_displayname_input")
    )
    OutlinedTextField(
        value = bio,
        onValueChange = onBioChange,
        label = { Text("Bio / Status") },
        maxLines = 2,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun WizardCloudStorageStep(
    provider: StorageProviderType,
    onSelectProvider: (StorageProviderType) -> Unit,
    storageName: String,
    onStorageNameChange: (String) -> Unit,
    endpointUrl: String,
    onEndpointChange: (String) -> Unit,
    bucketName: String,
    onBucketChange: (String) -> Unit,
    region: String,
    onRegionChange: (String) -> Unit,
    accessKey: String,
    onAccessKeyChange: (String) -> Unit,
    secretKey: String,
    onSecretKeyChange: (String) -> Unit,
    testResultMsg: String?,
    onTestConnection: () -> Unit
) {
    Text("Connect Cloud Storage (Optional)", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text(
        "Connect Cloudflare R2, AWS S3, DigitalOcean Spaces, Backblaze B2, Wasabi, or MinIO right here. Keys stay encrypted in Android Keystore.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StorageProviderType.entries.forEach { p ->
            FilterChip(
                selected = provider == p,
                onClick = { onSelectProvider(p) },
                label = { Text(p.label) }
            )
        }
    }

    OutlinedTextField(value = storageName, onValueChange = onStorageNameChange, label = { Text("Profile Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = endpointUrl, onValueChange = onEndpointChange, label = { Text("Endpoint URL") }, placeholder = { Text(provider.endpointPlaceholder) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    if (provider.supportsS3Api) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(value = bucketName, onValueChange = onBucketChange, label = { Text("Bucket") }, singleLine = true, modifier = Modifier.weight(1.4f))
            OutlinedTextField(value = region, onValueChange = onRegionChange, label = { Text("Region") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        OutlinedTextField(value = accessKey, onValueChange = onAccessKeyChange, label = { Text("Access Key ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = secretKey, onValueChange = onSecretKeyChange, label = { Text("Secret Access Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
    }

    OutlinedButton(
        onClick = onTestConnection,
        modifier = Modifier.fillMaxWidth().testTag("wizard_test_storage_button")
    ) {
        Icon(Icons.Rounded.CloudDone, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Test Connection")
    }
    testResultMsg?.let { msg ->
        Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun WizardTheaterComfortStep(
    prefs: KuroLocalPrefs,
    onToggleAutoRotate: (Boolean) -> Unit,
    onToggleHighRefresh: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onUpdateSubtitleStyle: (SubtitleStyleConfig) -> Unit
) {
    Text("Theater & Subtitle Comfort", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    SubtitleLivePreviewBox(styleConfig = prefs.subtitleStyle)

    WizardToggleRow("Auto-Rotate Video", "Landscape on open, Portrait when closed", prefs.autoRotateVideo, onToggleAutoRotate)
    WizardToggleRow("Native 120Hz Motion", "Use highest display refresh rate automatically", prefs.highRefreshRateEnabled, onToggleHighRefresh)
    WizardToggleRow("Tactile Haptics", "Subtle confirmation ticks on seeks & gestures", prefs.hapticsEnabled, onToggleHaptics)
    WizardToggleRow(
        "Preserve ASS Sign Layout",
        "Keep board/sign text positioned right above video signs",
        prefs.subtitleStyle.assOverrideMode == AssOverrideMode.RESPECT_ASS
    ) { respect ->
        onUpdateSubtitleStyle(
            prefs.subtitleStyle.copy(
                assOverrideMode = if (respect) AssOverrideMode.RESPECT_ASS else AssOverrideMode.FONT_AND_SIZE_ONLY
            )
        )
    }
}

@Composable
private fun WizardToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
fun ProfileAvatarBadge(
    avatarUri: String,
    presetId: Int,
    sizeDp: Int = 64,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(presetAvatarBrush(presetId))
            .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (avatarUri.isNotBlank()) {
            AsyncImage(
                model = avatarUri,
                contentDescription = "Profile avatar",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (presetId % 2 == 0) Icons.Rounded.AutoAwesome else Icons.Rounded.Person,
                contentDescription = "Preset avatar",
                tint = Color(0xFF04201A),
                modifier = Modifier.size((sizeDp * 0.48f).dp)
            )
        }
    }
}

fun presetAvatarBrush(id: Int): Brush = when (id % 6) {
    0 -> Brush.linearGradient(listOf(Color(0xFFCCFFEE), Color(0xFF56D8C0)))
    1 -> Brush.linearGradient(listOf(Color(0xFF80F2E0), Color(0xFF34A89B)))
    2 -> Brush.linearGradient(listOf(Color(0xFFB39DFF), Color(0xFFCCFFEE)))
    3 -> Brush.linearGradient(listOf(Color(0xFF66E8FF), Color(0xFF2882A8)))
    4 -> Brush.linearGradient(listOf(Color(0xFFFFB5D0), Color(0xFFCCFFEE)))
    else -> Brush.linearGradient(listOf(Color(0xFF99FFE0), Color(0xFF3E635B)))
}
