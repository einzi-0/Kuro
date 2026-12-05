package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.model.KuroThemePreset
import com.example.data.model.ServerConfig
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassTagPill
import com.example.ui.theme.colorSchemeForPreset
import com.example.viewmodel.KuroViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@Composable
fun SettingsScreen(
    viewModel: KuroViewModel,
    onSignOutClicked: () -> Unit
) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val workerHealthStatus by viewModel.workerHealthStatus.collectAsStateWithLifecycle()
    val user = Firebase.auth.currentUser

    var r2Url by remember { mutableStateOf(prefs.serverConfig.r2BaseUrl) }
    var r2WorkerUrl by remember { mutableStateOf(prefs.serverConfig.r2WorkerBaseUrl) }
    var vpsUrl by remember { mutableStateOf(prefs.serverConfig.vpsBaseUrl) }
    var p2pUrl by remember { mutableStateOf(prefs.serverConfig.p2pBridgeUrl) }
    var jwtToken by remember { mutableStateOf(prefs.serverConfig.jwtToken) }

    LaunchedEffect(prefs.serverConfig) {
        if (r2Url.isEmpty()) r2Url = prefs.serverConfig.r2BaseUrl
        if (r2WorkerUrl.isEmpty()) r2WorkerUrl = prefs.serverConfig.r2WorkerBaseUrl
        if (vpsUrl.isEmpty()) vpsUrl = prefs.serverConfig.vpsBaseUrl
        if (p2pUrl.isEmpty()) p2pUrl = prefs.serverConfig.p2pBridgeUrl
        if (jwtToken.isEmpty()) jwtToken = prefs.serverConfig.jwtToken
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column {
                Text("Studio & Sources", style = MaterialTheme.typography.headlineLarge)
                Text(
                    text = "Themes, Audio-Reactive Glow, Low-End Mode & R2/VPS JWT",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Theme Presets & Audio-Reactive Lighting
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Obsidian Glass Themes", style = MaterialTheme.typography.titleLarge)
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(KuroThemePreset.entries) { preset ->
                            val scheme = colorSchemeForPreset(preset)
                            val selected = prefs.themePreset == preset
                            Column(
                                modifier = Modifier
                                    .testTag("theme_preset_${preset.name.lowercase()}")
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(scheme.surfaceVariant)
                                    .border(
                                        BorderStroke(
                                            if (selected) 2.dp else 1.dp,
                                            if (selected) scheme.primary else scheme.outline
                                        ),
                                        RoundedCornerShape(20.dp)
                                    )
                                    .clickable { viewModel.setThemePreset(preset) }
                                    .padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(18.dp).clip(CircleShape).background(scheme.primary))
                                    Box(Modifier.size(18.dp).clip(CircleShape).background(scheme.secondary))
                                }
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onSurface
                                )
                            }
                        }
                    }

                    SettingToggleRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Audio-Reactive Ambient Glow",
                        subtitle = "Syncs Obsidian backdrop halos to live audio track rhythm",
                        checked = prefs.audioReactiveGlow,
                        onCheckedChange = { viewModel.setAudioReactiveGlow(it) },
                        testTag = "toggle_audio_reactive"
                    )
                }
            }
        }

        // Hardware Acceleration & Low-End Device Optimization
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(8.dp))
                            Text("Performance & Decoding", style = MaterialTheme.typography.titleLarge)
                        }
                        if (viewModel.isLowRamDevice) {
                            GlassTagPill("LOW-RAM DETECTED", accent = MaterialTheme.colorScheme.secondary)
                        }
                    }

                    SettingToggleRow(
                        icon = Icons.Rounded.Memory,
                        title = "Low-End Device Optimization",
                        subtitle = "Disables heavy RenderEffect blur, reduces buffer ceiling & throttles glow redraws",
                        checked = prefs.lowEndMode,
                        onCheckedChange = { viewModel.setLowEndMode(it) },
                        testTag = "toggle_low_end_mode"
                    )

                    SettingToggleRow(
                        icon = Icons.Rounded.Speed,
                        title = "Native Hardware Acceleration",
                        subtitle = "Uses MediaCodec GPU video pipeline for 1080p/4K MKV playback",
                        checked = prefs.hardwareAcceleration,
                        onCheckedChange = { viewModel.setHardwareAcceleration(it) },
                        testTag = "toggle_hw_accel"
                    )
                }
            }
        }

        // Cloudflare R2, VPS Streaming, P2P Bridge & JWT Credentials
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Cloudflare R2, VPS & P2P Bridge", style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        text = "Credentials are encrypted at rest with Android Keystore and injected as Bearer JWT headers on VPS, R2, Cast relay, and P2P streams.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = r2WorkerUrl,
                        onValueChange = { r2WorkerUrl = it },
                        label = { Text("Cloudflare R2 Watch-Party Worker URL") },
                        placeholder = { Text("https://kuro-r2-worker.your-subdomain.workers.dev") },
                        supportingText = {
                            Text(
                                workerHealthStatus
                                    ?: "Authenticates via your Google/Firebase session for direct R2 uploads & signed streaming"
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("r2_worker_url_input")
                    )

                    OutlinedButton(
                        onClick = { viewModel.testR2WorkerConnection(r2WorkerUrl) },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_r2_worker_button")
                    ) {
                        Text("Test R2 Worker Connection")
                    }

                    OutlinedTextField(
                        value = r2Url,
                        onValueChange = { r2Url = it },
                        label = { Text("Legacy Static Cloudflare R2 Base URL (optional)") },
                        placeholder = { Text("https://media.your-r2-domain.dev") },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = vpsUrl,
                        onValueChange = { vpsUrl = it },
                        label = { Text("External VM / VPS Streaming & Cast Relay URL") },
                        placeholder = { Text("https://vps.yourdomain.com") },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = p2pUrl,
                        onValueChange = { p2pUrl = it },
                        label = { Text("P2P Torrent-to-HTTP/HLS Bridge URL") },
                        placeholder = { Text("https://p2p.yourdomain.com") },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = jwtToken,
                        onValueChange = { jwtToken = it },
                        label = { Text("Bearer JWT Token (Keystore Encrypted)") },
                        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            viewModel.saveServerConfig(
                                ServerConfig(
                                    r2BaseUrl = r2Url,
                                    r2WorkerBaseUrl = r2WorkerUrl,
                                    vpsBaseUrl = vpsUrl,
                                    p2pBridgeUrl = p2pUrl,
                                    jwtToken = jwtToken
                                )
                            )
                        },
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("save_server_config_button")
                    ) {
                        Text("Save Encrypted Server Config")
                    }
                }
            }
        }

        // Signed-in Google Account or Guest Session Card
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (viewModel.isGuestSession) {
                                "${viewModel.currentDisplayName()} (Guest)"
                            } else {
                                user?.displayName ?: viewModel.currentDisplayName()
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (viewModel.isGuestSession) {
                                "Quick Join Guest Mode • Sign in with Google to host rooms & sync library"
                            } else {
                                user?.email ?: "Google Auth Active"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    OutlinedButton(
                        onClick = onSignOutClicked,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (viewModel.isGuestSession) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        ),
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (viewModel.isGuestSession) "Sign In" else "Sign Out")
                    }
                }
            }
        }

        // About Kuro & Build Version Card
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_about_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Kuro Media Studio",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Media3 • Direct Sync • R2 SigV4 • E2EE",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassTagPill(
                        text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        accent = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
