package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddToQueue
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CloudBucketObject
import com.example.data.model.StorageProfile
import com.example.data.model.StorageProviderType
import com.example.data.model.UiState
import com.example.data.s3.S3ConnectionTestResult

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageProfileEditorSheet(
    initialProfile: StorageProfile?,
    onDismiss: () -> Unit,
    onTestConnection: (StorageProfile, (S3ConnectionTestResult) -> Unit) -> Unit,
    onSave: (StorageProfile) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var provider by remember { mutableStateOf(initialProfile?.providerType ?: StorageProviderType.CLOUDFLARE_R2) }
    var name by remember { mutableStateOf(initialProfile?.name.orEmpty()) }
    var endpointUrl by remember { mutableStateOf(initialProfile?.endpointUrl.orEmpty()) }
    var bucketName by remember { mutableStateOf(initialProfile?.bucketName.orEmpty()) }
    var region by remember { mutableStateOf(initialProfile?.region ?: provider.defaultRegion) }
    var accessKeyId by remember { mutableStateOf(initialProfile?.accessKeyId.orEmpty()) }
    var secretAccessKey by remember { mutableStateOf(initialProfile?.secretAccessKey.orEmpty()) }
    var showSecret by remember { mutableStateOf(false) }
    var pathStyle by remember { mutableStateOf(initialProfile?.pathStyleEnabled ?: provider.defaultPathStyle) }
    var publicCdnUrl by remember { mutableStateOf(initialProfile?.publicCdnBaseUrl.orEmpty()) }
    var expiryHours by remember { mutableFloatStateOf((initialProfile?.presignedUrlExpiryHours ?: 12).toFloat()) }
    var isDefault by remember { mutableStateOf(initialProfile?.isDefault ?: false) }

    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<S3ConnectionTestResult?>(null) }

    fun buildDraft() = StorageProfile(
        id = initialProfile?.id.orEmpty(),
        name = name.ifBlank { "${provider.label} (${bucketName.ifBlank { "Main" }})" },
        providerType = provider,
        endpointUrl = endpointUrl.trim(),
        region = region.trim().ifBlank { provider.defaultRegion },
        bucketName = bucketName.trim(),
        accessKeyId = accessKeyId.trim(),
        secretAccessKey = secretAccessKey.trim(),
        pathStyleEnabled = pathStyle,
        publicCdnBaseUrl = publicCdnUrl.trim(),
        presignedUrlExpiryHours = expiryHours.toInt().coerceIn(1, 168),
        isDefault = isDefault
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .testTag("storage_profile_editor_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (initialProfile == null) "Add Cloud Storage Source" else "Edit ${initialProfile.name}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Keys are encrypted locally via Android Keystore AES-256-GCM and signed on-device — zero Wrangler CLI needed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Provider Type Picker
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StorageProviderType.entries.forEach { p ->
                    FilterChip(
                        selected = provider == p,
                        onClick = {
                            provider = p
                            region = p.defaultRegion
                            pathStyle = p.defaultPathStyle
                            testResult = null
                        },
                        label = { Text(p.label) }
                    )
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Profile Label") },
                placeholder = { Text("e.g. Anime R2 Vault") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("storage_name_input")
            )

            OutlinedTextField(
                value = endpointUrl,
                onValueChange = { endpointUrl = it },
                label = { Text(if (provider == StorageProviderType.CLOUDFLARE_WORKER) "Worker Base URL" else "S3 Endpoint URL") },
                placeholder = { Text(provider.endpointPlaceholder) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("storage_endpoint_input")
            )

            if (provider.supportsS3Api) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = bucketName,
                        onValueChange = { bucketName = it },
                        label = { Text("Bucket Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f).testTag("storage_bucket_input")
                    )
                    OutlinedTextField(
                        value = region,
                        onValueChange = { region = it },
                        label = { Text("Region") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("storage_region_input")
                    )
                }

                OutlinedTextField(
                    value = accessKeyId,
                    onValueChange = { accessKeyId = it },
                    label = { Text("Access Key ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("storage_access_key_input")
                )

                OutlinedTextField(
                    value = secretAccessKey,
                    onValueChange = { secretAccessKey = it },
                    label = { Text("Secret Access Key") },
                    visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showSecret = !showSecret }) {
                            Icon(
                                if (showSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle secret visibility"
                            )
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("storage_secret_key_input")
                )

                OutlinedTextField(
                    value = publicCdnUrl,
                    onValueChange = { publicCdnUrl = it },
                    label = { Text("Optional Public CDN / Custom Domain") },
                    placeholder = { Text("https://cdn.yourdomain.com (leave blank for presigned URLs)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Presigned Watch-Party URL Expiry", style = MaterialTheme.typography.labelLarge)
                        Text("${expiryHours.toInt()} hours", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = expiryHours,
                        onValueChange = { expiryHours = it },
                        valueRange = 1f..168f
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Path-Style Endpoint", style = MaterialTheme.typography.labelLarge)
                        Text("Recommended for Cloudflare R2, Backblaze B2 & MinIO", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = pathStyle, onCheckedChange = { pathStyle = it })
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Set as Default Upload / Stream Storage", style = MaterialTheme.typography.labelLarge)
                Switch(checked = isDefault, onCheckedChange = { isDefault = it })
            }

            testResult?.let { res ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (res.ok) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = res.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (res.ok) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    enabled = !testing && endpointUrl.isNotBlank(),
                    onClick = {
                        testing = true
                        onTestConnection(buildDraft()) { res ->
                            testing = false
                            testResult = res
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("test_storage_connection_button")
                ) {
                    if (testing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.CloudDone, null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Test")
                }
                Button(
                    enabled = endpointUrl.isNotBlank(),
                    onClick = { onSave(buildDraft()) },
                    modifier = Modifier.weight(1.2f).testTag("save_storage_profile_button")
                ) {
                    Text("Save Profile", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudBucketBrowserSheet(
    profile: StorageProfile,
    currentPrefix: String,
    objectsState: UiState<List<CloudBucketObject>>,
    onNavigatePrefix: (String) -> Unit,
    onPlayObject: (CloudBucketObject) -> Unit,
    onImportObject: (CloudBucketObject) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .testTag("cloud_bucket_browser_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(profile.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "${profile.providerType.label} • /${profile.bucketName}/${currentPrefix}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (currentPrefix.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            val parent = currentPrefix.trimEnd('/').substringBeforeLast('/', "")
                            onNavigatePrefix(if (parent.isBlank()) "" else "$parent/")
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Up")
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            when (objectsState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Text(objectsState.message, color = MaterialTheme.colorScheme.error)
                }
                is UiState.Success -> {
                    val items = objectsState.data
                    if (items.isEmpty()) {
                        Text(
                            "No files found in this folder.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 20.dp)
                        )
                    } else {
                        items.forEach { obj ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (obj.isFolder) onNavigatePrefix(obj.key)
                                        else onPlayObject(obj)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (obj.isFolder) Icons.Rounded.Folder else Icons.Rounded.Movie,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            obj.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!obj.isFolder && obj.sizeBytes > 0L) {
                                            Text(
                                                "${obj.sizeBytes / (1024 * 1024)} MB",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (!obj.isFolder) {
                                        IconButton(onClick = { onImportObject(obj) }) {
                                            Icon(Icons.Rounded.AddToQueue, contentDescription = "Import to library", tint = MaterialTheme.colorScheme.primary)
                                        }
                                        IconButton(onClick = { onPlayObject(obj) }) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Stream now", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}
