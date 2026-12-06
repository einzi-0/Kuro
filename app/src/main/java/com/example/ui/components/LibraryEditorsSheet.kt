package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.library.BatchRenameCaseMode
import com.example.data.library.BatchRenamePreviewItem
import com.example.data.library.BatchRenameRule
import com.example.data.library.BatchRenamerEngine
import com.example.data.model.LibraryItem
import com.example.data.model.MediaKind
import com.example.ui.theme.KuroMotion
import com.example.viewmodel.MediaRemovalScope

data class HoldMenuAction(
    val id: String,
    val label: String,
    val subtitle: String = "",
    val icon: ImageVector,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Clean, high-craft hold context menu modal reusable across Library, Watch Party, Vault,
 * Playlists, Bookmarks, and Mini-Player.
 */
@Composable
fun KuroHoldContextMenuDialog(
    title: String,
    subtitle: String = "",
    actions: List<HoldMenuAction>,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = cs.surfaceContainerHigh,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("hold_context_menu_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close options")
                    }
                }
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))
                actions.forEach { action ->
                    val accent = if (action.destructive) cs.error else cs.primary
                    Surface(
                        onClick = {
                            onDismiss()
                            action.onClick()
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = if (action.destructive) cs.errorContainer.copy(alpha = 0.25f) else cs.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hold_action_${action.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = action.icon,
                                    contentDescription = action.label,
                                    tint = accent,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = action.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (action.destructive) cs.error else cs.onSurface
                                )
                                if (action.subtitle.isNotBlank()) {
                                    Text(
                                        text = action.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Multi-option Removal Dialog invoked when removing entries from Contextual Hold Mode or Detail menus.
 * Lets the user explicitly choose:
 * 1. Remove from Library only (keep all files & cache)
 * 2. Remove from Library + Offline Vault cache
 * 3. Remove from Library + Delete Source File (Local SAF file or R2/S3 cloud object)
 */
@Composable
fun MediaRemovalOptionsDialog(
    targetCount: Int,
    targetLabel: String,
    hasSourceFiles: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (MediaRemovalScope) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var selectedScope by remember { mutableStateOf(MediaRemovalScope.LIBRARY_ONLY) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerHigh,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("media_removal_options_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(cs.errorContainer.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = cs.error
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (targetCount == 1) "Remove Entry" else "Remove $targetCount Entries",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = targetLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                RemovalOptionTile(
                    title = "Remove from Library only",
                    description = "Deletes catalog entry from Kuro. Your local files, R2 objects, and vault remain untouched.",
                    icon = Icons.Rounded.DeleteOutline,
                    selected = selectedScope == MediaRemovalScope.LIBRARY_ONLY,
                    destructive = false,
                    tag = "remove_scope_library_only",
                    onClick = { selectedScope = MediaRemovalScope.LIBRARY_ONLY }
                )

                RemovalOptionTile(
                    title = "Remove from Library + Offline Vault",
                    description = "Removes catalog entry and wipes any encrypted KRV2 offline cache for these items.",
                    icon = Icons.Rounded.Storage,
                    selected = selectedScope == MediaRemovalScope.LIBRARY_AND_VAULT,
                    destructive = false,
                    tag = "remove_scope_library_vault",
                    onClick = { selectedScope = MediaRemovalScope.LIBRARY_AND_VAULT }
                )

                RemovalOptionTile(
                    title = "Remove from Library + Delete Source",
                    description = if (hasSourceFiles) {
                        "Permanently deletes the underlying local SAF file or Cloudflare R2/S3 object as well."
                    } else {
                        "Deletes library entry, vault cache, and any linked local/cloud source file."
                    },
                    icon = Icons.Rounded.DeleteForever,
                    selected = selectedScope == MediaRemovalScope.LIBRARY_AND_SOURCE,
                    destructive = true,
                    tag = "remove_scope_library_source",
                    onClick = { selectedScope = MediaRemovalScope.LIBRARY_AND_SOURCE }
                )

                AnimatedVisibility(
                    visible = selectedScope == MediaRemovalScope.LIBRARY_AND_SOURCE,
                    enter = fadeIn(KuroMotion.enterTween()),
                    exit = fadeOut(KuroMotion.exitTween())
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.errorContainer.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = cs.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Deleting source files cannot be undone.",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onErrorContainer
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("remove_dialog_cancel")
                    ) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(selectedScope) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedScope == MediaRemovalScope.LIBRARY_AND_SOURCE) cs.error else cs.primary,
                            contentColor = if (selectedScope == MediaRemovalScope.LIBRARY_AND_SOURCE) cs.onError else cs.onPrimary
                        ),
                        modifier = Modifier.testTag("remove_dialog_confirm")
                    ) {
                        Text(
                            if (selectedScope == MediaRemovalScope.LIBRARY_AND_SOURCE) "Delete Permanently" else "Remove"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RemovalOptionTile(
    title: String,
    description: String,
    icon: ImageVector,
    selected: Boolean,
    destructive: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val accent = if (destructive) cs.error else cs.primary
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else cs.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else cs.outlineVariant.copy(alpha = 0.4f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (selected) Icons.Rounded.CheckCircle else icon,
                contentDescription = null,
                tint = if (selected) accent else cs.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (destructive && selected) cs.error else cs.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Full Metadata Editor for an existing [LibraryItem] OR Manual Entry creator (when [existingItem] == null).
 * Works completely without requiring a file or folder!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryItemEditorDialog(
    existingItem: LibraryItem?,
    categories: List<String>,
    defaultSeriesTitle: String = "",
    defaultCategory: String = "Watching",
    defaultEpisodeNumber: Int = 0,
    onDismiss: () -> Unit,
    onSaveNew: (
        title: String,
        rawFilename: String,
        sourceUrl: String,
        episodeNumber: Int,
        category: String,
        releaseGroup: String,
        resolution: String,
        coverUrl: String,
        bannerUrl: String,
        synopsis: String,
        genres: List<String>,
        mediaKind: MediaKind,
        watched: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onSaveExisting: (LibraryItem) -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    var title by remember { mutableStateOf(existingItem?.title ?: defaultSeriesTitle) }
    var rawFilename by remember { mutableStateOf(existingItem?.rawFilename.orEmpty()) }
    var sourceUrl by remember { mutableStateOf(existingItem?.sourceUrl.orEmpty()) }
    var episodeText by remember {
        val ep = existingItem?.episodeNumber ?: defaultEpisodeNumber
        mutableStateOf(if (ep > 0) ep.toString() else "")
    }
    var category by remember { mutableStateOf(existingItem?.category?.ifBlank { defaultCategory } ?: defaultCategory) }
    var releaseGroup by remember { mutableStateOf(existingItem?.releaseGroup.orEmpty()) }
    var resolution by remember { mutableStateOf(existingItem?.resolution.orEmpty()) }
    var coverUrl by remember { mutableStateOf(existingItem?.coverUrl.orEmpty()) }
    var bannerUrl by remember { mutableStateOf(existingItem?.bannerUrl.orEmpty()) }
    var synopsis by remember { mutableStateOf(existingItem?.synopsis.orEmpty()) }
    var genresCsv by remember { mutableStateOf(existingItem?.genres?.joinToString(", ").orEmpty()) }
    var mediaKind by remember {
        mutableStateOf(
            if (existingItem?.mediaKind == MediaKind.AUDIO.name) MediaKind.AUDIO else MediaKind.VIDEO
        )
    }
    var watched by remember { mutableStateOf(existingItem?.watched ?: false) }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) coverUrl = uri.toString()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerHigh,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 700.dp)
                .testTag("library_item_editor_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, tint = cs.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (existingItem == null) "New Manual Entry" else "Edit Library Entry",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (existingItem == null) {
                                "No file or folder required — attach a stream or file anytime"
                            } else {
                                "Customize all metadata, artwork, episode #, and source"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }

                Spacer(Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Cover preview + zero-permission PickVisualMedia button
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp, 86.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(cs.surfaceContainerHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            if (coverUrl.isNotBlank()) {
                                AsyncImage(
                                    model = coverUrl,
                                    contentDescription = "Poster preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize()
                                )
                            } else {
                                Icon(Icons.Rounded.Image, contentDescription = null, tint = cs.onSurfaceVariant)
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = title,
                                onValueChange = { title = it },
                                label = { Text("Series / Entry Title *") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("editor_title_input")
                            )
                            FilledTonalButton(
                                onClick = {
                                    coverPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.testTag("editor_pick_cover_button")
                            ) {
                                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pick Poster Photo")
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = episodeText,
                            onValueChange = { episodeText = it.filter(Char::isDigit).take(5) },
                            label = { Text("Episode #") },
                            placeholder = { Text("1") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .weight(0.36f)
                                .testTag("editor_episode_input")
                        )
                        OutlinedTextField(
                            value = resolution,
                            onValueChange = { resolution = it },
                            label = { Text("Resolution") },
                            placeholder = { Text("1080p") },
                            singleLine = true,
                            modifier = Modifier.weight(0.64f)
                        )
                    }

                    OutlinedTextField(
                        value = rawFilename,
                        onValueChange = { rawFilename = it },
                        label = { Text("Episode / File Label") },
                        placeholder = { Text("e.g. Series - 01 [1080p].mkv") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("editor_filename_input")
                    )

                    OutlinedTextField(
                        value = sourceUrl,
                        onValueChange = { sourceUrl = it },
                        label = { Text("Source URL / Magnet / Local URI (Optional)") },
                        placeholder = { Text("Leave blank for manual catalog entry") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("editor_source_url_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = releaseGroup,
                            onValueChange = { releaseGroup = it },
                            label = { Text("Studio / Group") },
                            placeholder = { Text("SubsPlease") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = genresCsv,
                            onValueChange = { genresCsv = it },
                            label = { Text("Genres (comma)") },
                            placeholder = { Text("Action, Sci-Fi") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedTextField(
                        value = coverUrl,
                        onValueChange = { coverUrl = it },
                        label = { Text("Cover Image URL (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = bannerUrl,
                        onValueChange = { bannerUrl = it },
                        label = { Text("Banner Image URL (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = synopsis,
                        onValueChange = { synopsis = it },
                        label = { Text("Synopsis / Notes") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Category",
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categories.forEach { cat ->
                            KuroPillChip(
                                label = cat,
                                selected = category.equals(cat, ignoreCase = true),
                                onClick = { category = cat }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KuroPillChip(
                                label = "Video",
                                selected = mediaKind == MediaKind.VIDEO,
                                onClick = { mediaKind = MediaKind.VIDEO }
                            )
                            KuroPillChip(
                                label = "Audio",
                                selected = mediaKind == MediaKind.AUDIO,
                                onClick = { mediaKind = MediaKind.AUDIO }
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Watched", style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.width(8.dp))
                            Switch(checked = watched, onCheckedChange = { watched = it })
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = title.trim().isNotEmpty(),
                        onClick = {
                            val epNum = episodeText.toIntOrNull() ?: 0
                            val parsedGenres = genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            if (existingItem == null) {
                                onSaveNew(
                                    title.trim(),
                                    rawFilename.trim(),
                                    sourceUrl.trim(),
                                    epNum,
                                    category,
                                    releaseGroup.trim(),
                                    resolution.trim(),
                                    coverUrl.trim(),
                                    bannerUrl.trim(),
                                    synopsis.trim(),
                                    parsedGenres,
                                    mediaKind,
                                    watched
                                )
                            } else {
                                onSaveExisting(
                                    existingItem.copy(
                                        title = title.trim(),
                                        rawFilename = rawFilename.trim().ifBlank { existingItem.rawFilename },
                                        sourceUrl = sourceUrl.trim(),
                                        episodeNumber = epNum,
                                        category = category,
                                        releaseGroup = releaseGroup.trim(),
                                        resolution = resolution.trim(),
                                        coverUrl = coverUrl.trim(),
                                        bannerUrl = bannerUrl.trim(),
                                        synopsis = synopsis.trim(),
                                        genres = parsedGenres,
                                        mediaKind = mediaKind.name,
                                        watched = watched
                                    )
                                )
                            }
                            onDismiss()
                        },
                        modifier = Modifier.testTag("editor_save_button")
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (existingItem == null) "Create Entry" else "Save Changes")
                    }
                }
            }
        }
    }
}

/**
 * Edits series-level metadata across all episodes in a series group.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeriesMetadataEditorDialog(
    episodes: List<LibraryItem>,
    categories: List<String>,
    onDismiss: () -> Unit,
    onSave: (
        newTitle: String,
        newCategory: String,
        newCoverUrl: String,
        newBannerUrl: String,
        newSynopsis: String,
        newGenres: List<String>,
        newReleaseGroup: String
    ) -> Unit
) {
    val first = episodes.firstOrNull() ?: return
    val cs = MaterialTheme.colorScheme
    var title by remember { mutableStateOf(first.title) }
    var category by remember { mutableStateOf(first.category.ifBlank { "Watching" }) }
    var releaseGroup by remember { mutableStateOf(first.releaseGroup) }
    var coverUrl by remember { mutableStateOf(episodes.firstNotNullOfOrNull { it.coverUrl.takeIf(String::isNotBlank) }.orEmpty()) }
    var bannerUrl by remember { mutableStateOf(episodes.firstNotNullOfOrNull { it.bannerUrl.takeIf(String::isNotBlank) }.orEmpty()) }
    var synopsis by remember { mutableStateOf(episodes.firstNotNullOfOrNull { it.synopsis.takeIf(String::isNotBlank) }.orEmpty()) }
    var genresCsv by remember { mutableStateOf(first.genres.joinToString(", ")) }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) coverUrl = uri.toString()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerHigh,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 660.dp)
                .testTag("series_editor_dialog")
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, tint = cs.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Edit Series Metadata", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Applies to all ${episodes.size} ${if (episodes.size == 1) "entry" else "episodes"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close") }
                }

                Spacer(Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Series Title *") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("series_editor_title_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = coverUrl,
                            onValueChange = { coverUrl = it },
                            label = { Text("Poster URL") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                coverPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = "Pick Poster")
                        }
                    }
                    OutlinedTextField(
                        value = bannerUrl,
                        onValueChange = { bannerUrl = it },
                        label = { Text("Banner URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = releaseGroup,
                            onValueChange = { releaseGroup = it },
                            label = { Text("Release Group / Studio") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = genresCsv,
                            onValueChange = { genresCsv = it },
                            label = { Text("Genres") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = synopsis,
                        onValueChange = { synopsis = it },
                        label = { Text("Synopsis") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Category", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        categories.forEach { cat ->
                            KuroPillChip(
                                label = cat,
                                selected = category.equals(cat, ignoreCase = true),
                                onClick = { category = cat }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = title.trim().isNotEmpty(),
                        onClick = {
                            onSave(
                                title.trim(),
                                category,
                                coverUrl.trim(),
                                bannerUrl.trim(),
                                synopsis.trim(),
                                genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                                releaseGroup.trim()
                            )
                            onDismiss()
                        },
                        modifier = Modifier.testTag("series_editor_save_button")
                    ) {
                        Text("Save Series")
                    }
                }
            }
        }
    }
}

/**
 * Custom Batch Renamer with template tokens, Find & Replace (plain or regex), prefix/suffix,
 * auto-renumbering, case transforms, live Before -> After preview, and optional SAF file rename.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchRenamerDialog(
    items: List<LibraryItem>,
    onDismiss: () -> Unit,
    onApply: (previews: List<BatchRenamePreviewItem>, renameWorkspaceFiles: Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var template by remember { mutableStateOf("{series} - E{ep02} [{res}].{ext}") }
    var useTemplate by remember { mutableStateOf(true) }
    var findPattern by remember { mutableStateOf("") }
    var replaceWith by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(false) }
    var ignoreCase by remember { mutableStateOf(true) }
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var autoRenumber by remember { mutableStateOf(false) }
    var renumberStart by remember { mutableStateOf("1") }
    var renumberStep by remember { mutableStateOf("1") }
    var caseMode by remember { mutableStateOf(BatchRenameCaseMode.KEEP) }
    var renameWorkspaceFiles by remember { mutableStateOf(false) }

    val rule = remember(
        template, useTemplate, findPattern, replaceWith, useRegex, ignoreCase,
        prefix, suffix, autoRenumber, renumberStart, renumberStep, caseMode
    ) {
        BatchRenameRule(
            template = template,
            useTemplate = useTemplate,
            findText = findPattern,
            replaceText = replaceWith,
            useRegex = useRegex,
            ignoreCase = ignoreCase,
            prefix = prefix,
            suffix = suffix,
            renumberEpisodes = autoRenumber,
            startEpisodeNumber = renumberStart.toIntOrNull() ?: 1,
            episodeStep = (renumberStep.toIntOrNull() ?: 1).coerceAtLeast(1),
            caseMode = caseMode,
            updateSeriesTitleToo = false
        )
    }

    val previews = remember(items, rule) { BatchRenamerEngine.preview(items, rule) }
    val changedCount = remember(previews) { previews.count { it.changed } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerHigh,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .heightIn(max = 760.dp)
                .testTag("batch_renamer_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = cs.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Custom Batch Renamer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${items.size} selected • $changedCount will change",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.primary
                        )
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close") }
                }

                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Template mode
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Pattern Template", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Switch(checked = useTemplate, onCheckedChange = { useTemplate = it })
                    }

                    if (useTemplate) {
                        OutlinedTextField(
                            value = template,
                            onValueChange = { template = it },
                            label = { Text("Template") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("batch_renamer_template_input")
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BatchRenamerEngine.AVAILABLE_TOKENS.forEach { (token, desc) ->
                                Surface(
                                    onClick = { template += token },
                                    shape = RoundedCornerShape(10.dp),
                                    color = cs.primaryContainer.copy(alpha = 0.55f),
                                    modifier = Modifier.testTag("token_chip_${token.trim('{', '}')}")
                                ) {
                                    Text(
                                        text = "$token · $desc",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Find & Replace
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = findPattern,
                            onValueChange = { findPattern = it },
                            label = { Text("Find") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_renamer_find_input")
                        )
                        OutlinedTextField(
                            value = replaceWith,
                            onValueChange = { replaceWith = it },
                            label = { Text("Replace") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_renamer_replace_input")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KuroPillChip(label = "Regex", selected = useRegex, onClick = { useRegex = !useRegex })
                        KuroPillChip(label = "Ignore Case", selected = ignoreCase, onClick = { ignoreCase = !ignoreCase })
                        KuroPillChip(label = "Renumber", selected = autoRenumber, onClick = { autoRenumber = !autoRenumber })
                    }

                    if (autoRenumber) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = renumberStart,
                                onValueChange = { renumberStart = it.filter(Char::isDigit).take(4) },
                                label = { Text("Start Ep #") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = renumberStep,
                                onValueChange = { renumberStep = it.filter(Char::isDigit).take(3) },
                                label = { Text("Step") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = prefix,
                            onValueChange = { prefix = it },
                            label = { Text("Prefix") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = suffix,
                            onValueChange = { suffix = it },
                            label = { Text("Suffix") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text("Case Transform", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        BatchRenameCaseMode.entries.forEach { mode ->
                            KuroPillChip(
                                label = mode.label,
                                selected = caseMode == mode,
                                onClick = { caseMode = mode }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.surfaceContainer)
                            .clickable { renameWorkspaceFiles = !renameWorkspaceFiles }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Also rename local SAF files",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Applies DocumentFile.renameTo when writable",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Switch(checked = renameWorkspaceFiles, onCheckedChange = { renameWorkspaceFiles = it })
                    }

                    // Live Preview
                    Text(
                        text = "Live Preview (${previews.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cs.surfaceContainerLowest,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 90.dp, max = 210.dp)
                    ) {
                        LazyColumn(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(previews, key = { it.item.id }) { p ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = p.originalDisplayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "→ ${p.newFilename}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = if (p.changed) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (p.changed) cs.primary else cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = changedCount > 0,
                        onClick = {
                            onApply(previews, renameWorkspaceFiles)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("batch_renamer_apply_button")
                    ) {
                        Text("Apply ($changedCount)")
                    }
                }
            }
        }
    }
}

@Composable
private fun KuroPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) cs.primaryContainer else cs.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}
