package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.UiState
import com.example.ui.components.KuroBadge
import com.example.ui.components.KuroConfirmDialog
import com.example.ui.components.KuroDialog
import com.example.ui.components.KuroEmptyState
import com.example.ui.components.KuroLottieVisual
import com.example.ui.components.KuroSegmentedTabs
import com.example.ui.components.KuroSurfaceCard
import com.example.ui.components.formatTimeCompact
import com.example.ui.components.kuroHorizontalSwipeStepper
import com.example.ui.theme.LocalBottomChromePadding
import com.example.viewmodel.KuroViewModel

@Composable
fun VaultPlaylistsScreen(
    viewModel: KuroViewModel,
    onOpenPlayer: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val vaultItems by viewModel.vaultItems.collectAsStateWithLifecycle()
    val playlistsState by viewModel.playlistsState.collectAsStateWithLifecycle()
    val libraryItems by viewModel.libraryItems.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) } // 0=Vault, 1=Playlists, 2=Bookmarks
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var pendingConfirmTitle by remember { mutableStateOf("") }
    var pendingConfirmMessage by remember { mutableStateOf("") }
    var pendingConfirmLabel by remember { mutableStateOf("Delete") }
    var pendingConfirmAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val measuredChrome = LocalBottomChromePadding.current
    val bottomPadding = (if (measuredChrome > 0.dp) measuredChrome else 104.dp) + 32.dp
    val playlists = (playlistsState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .kuroHorizontalSwipeStepper(
                enabled = prefs.swipeBetweenCategoriesEnabled,
                onSwipeNext = { if (selectedTab < 2) selectedTab++ },
                onSwipePrev = { if (selectedTab > 0) selectedTab-- }
            )
            .testTag("vault_screen_root"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "header", contentType = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Vault & Lists",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Offline AES-256-GCM chunks, custom playlists & scene pins",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }

        item(key = "tabs", contentType = "tabs") {
            KuroSegmentedTabs(
                labels = listOf("Vault", "Playlists", "Bookmarks"),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                testTagPrefix = "vault_tab"
            )
        }

        when (selectedTab) {
            0 -> {
                item(key = "wifi_pref", contentType = "wifi_pref") {
                    KuroSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Icon(Icons.Rounded.Wifi, null, tint = scheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("Wi-Fi Only Downloads", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "WorkManager encrypts 256 KiB KRV2 AES-GCM chunks for O(1) instant seeking.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = prefs.vaultWifiOnly,
                                onCheckedChange = { viewModel.setVaultWifiOnly(it) },
                                modifier = Modifier.testTag("vault_wifi_only_switch")
                            )
                        }
                    }
                }

                if (vaultItems.isEmpty()) {
                    item(key = "vault_empty", contentType = "empty") {
                        KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(8.dp)) {
                            KuroEmptyState(
                                title = "Offline Vault is Empty",
                                body = "Swipe left on any episode in Series Detail to cache encrypted KRV2 AES-256-GCM chunks for instant offline playback.",
                                lottie = KuroLottieVisual.EMPTY_STATE,
                                fallbackIcon = Icons.Rounded.Lock
                            )
                        }
                    }
                } else {
                    items(vaultItems, key = { "vault_${it.itemId}" }, contentType = { "vault_item" }) { item ->
                        val isActiveDownload = item.downloadState == "DOWNLOADING" || item.downloadState == "QUEUED"
                        val isEncrypted = item.downloadState == "ENCRYPTED"
                        KuroSurfaceCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(14.dp),
                            onClick = if (isEncrypted) {
                                {
                                    viewModel.playVaultItem(item)
                                    onOpenPlayer()
                                }
                            } else null
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.Lock, null, tint = scheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            item.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isEncrypted) {
                                            KuroBadge(text = "KRV2")
                                        }
                                    }
                                    Text(
                                        if (isActiveDownload) {
                                            "${item.downloadState} • ${(item.progress * 100).toInt()}%"
                                        } else {
                                            "${item.downloadState} • ${(item.fileSizeBytes / (1024 * 1024)).coerceAtLeast(1)} MB"
                                        },
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                                if (isActiveDownload) {
                                    IconButton(onClick = {
                                        if (prefs.confirmDestructiveActions) {
                                            pendingConfirmTitle = "Cancel Vault Download?"
                                            pendingConfirmMessage = "Stop downloading '${item.title}' to the encrypted Offline Vault?"
                                            pendingConfirmLabel = "Cancel Download"
                                            pendingConfirmAction = { viewModel.cancelVaultDownload(item.itemId) }
                                        } else {
                                            viewModel.cancelVaultDownload(item.itemId)
                                        }
                                    }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Cancel download", tint = scheme.error)
                                    }
                                } else {
                                    IconButton(onClick = {
                                        viewModel.playVaultItem(item)
                                        onOpenPlayer()
                                    }) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play encrypted media", tint = scheme.primary)
                                    }
                                    IconButton(onClick = {
                                        if (prefs.confirmDestructiveActions) {
                                            pendingConfirmTitle = "Delete Cached Vault File?"
                                            pendingConfirmMessage = "Remove encrypted offline chunks for '${item.title}'? Your library entry stays intact."
                                            pendingConfirmLabel = "Delete Cache"
                                            pendingConfirmAction = { viewModel.deleteVaultItem(item.itemId) }
                                        } else {
                                            viewModel.deleteVaultItem(item.itemId)
                                        }
                                    }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete cached media")
                                    }
                                }
                            }
                            if (isActiveDownload) {
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { item.progress.coerceIn(0f, 1f) },
                                    color = scheme.primary,
                                    trackColor = scheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(CircleShape)
                                )
                            }
                        }
                    }
                }
            }

            1 -> {
                item(key = "new_playlist_btn", contentType = "action") {
                    Button(
                        onClick = { showCreatePlaylist = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_playlist_button")
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New Playlist", fontWeight = FontWeight.Bold)
                    }
                }

                if (playlists.isEmpty()) {
                    item(key = "playlists_empty", contentType = "empty") {
                        KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(8.dp)) {
                            KuroEmptyState(
                                title = "No Playlists Yet",
                                body = "Create custom queues & marathons for anime arcs, OST albums, or weekend movie nights.",
                                lottie = KuroLottieVisual.EMPTY_STATE,
                                fallbackIcon = Icons.AutoMirrored.Rounded.QueueMusic
                            )
                        }
                    }
                } else {
                    items(playlists, key = { "pl_${it.id}" }, contentType = { "playlist_item" }) { pl ->
                        KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = scheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${pl.itemIds.size} items${if (pl.description.isNotBlank()) " • ${pl.description}" else ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    val first = libraryItems.firstOrNull { it.id in pl.itemIds }
                                    if (first != null) {
                                        viewModel.playLibraryItem(first)
                                        onOpenPlayer()
                                    } else {
                                        viewModel.showToast("Add items to play this list")
                                    }
                                }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play playlist", tint = scheme.primary)
                                }
                                IconButton(onClick = {
                                    if (prefs.confirmDestructiveActions) {
                                        pendingConfirmTitle = "Delete Playlist?"
                                        pendingConfirmMessage = "Delete '${pl.name}' (${pl.itemIds.size} items)? The media files themselves won't be deleted."
                                        pendingConfirmLabel = "Delete Playlist"
                                        pendingConfirmAction = { viewModel.deletePlaylist(pl.id) }
                                    } else {
                                        viewModel.deletePlaylist(pl.id)
                                    }
                                }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete playlist")
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                if (bookmarks.isEmpty()) {
                    item(key = "bookmarks_empty", contentType = "empty") {
                        KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(8.dp)) {
                            KuroEmptyState(
                                title = "No Scene Bookmarks",
                                body = "Drop timestamped scene pins inside the Player's Tools drawer to jump straight back to favorite fights, quotes, or OST tracks.",
                                lottie = KuroLottieVisual.EMPTY_STATE,
                                fallbackIcon = Icons.Rounded.Bookmark
                            )
                        }
                    }
                } else {
                    items(bookmarks, key = { "bm_${it.id}" }, contentType = { "bookmark_item" }) { bm ->
                        KuroSurfaceCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(14.dp),
                            onClick = {
                                val target = libraryItems.firstOrNull { it.id == bm.mediaId }
                                if (target != null) {
                                    viewModel.playLibraryItem(target.copy(lastPositionMs = bm.positionMs))
                                    onOpenPlayer()
                                }
                            }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.Bookmark, null, tint = scheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bm.note, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${bm.mediaTitle} • ${formatTimeCompact(bm.positionMs)}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    if (prefs.confirmDestructiveActions) {
                                        pendingConfirmTitle = "Delete Scene Pin?"
                                        pendingConfirmMessage = "Remove bookmark '${bm.note}' at ${formatTimeCompact(bm.positionMs)}?"
                                        pendingConfirmLabel = "Delete Pin"
                                        pendingConfirmAction = { viewModel.deleteBookmark(bm.id) }
                                    } else {
                                        viewModel.deleteBookmark(bm.id)
                                    }
                                }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete bookmark")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    var name by remember(showCreatePlaylist) { mutableStateOf("") }
    var desc by remember(showCreatePlaylist) { mutableStateOf("") }
    KuroDialog(
        visible = showCreatePlaylist,
        onDismissRequest = { showCreatePlaylist = false },
        title = "Create Playlist",
        subtitle = "Organize episodes, films, or soundtracks.",
        confirmAction = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    viewModel.createPlaylist(name, desc, libraryItems.take(5).map { it.id })
                    showCreatePlaylist = false
                }
            ) { Text("Create") }
        },
        dismissAction = {
            TextButton(onClick = { showCreatePlaylist = false }) { Text("Cancel") }
        }
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Playlist Name") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = desc,
            onValueChange = { desc = it },
            label = { Text("Description (optional)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }

    KuroConfirmDialog(
        visible = pendingConfirmAction != null,
        title = pendingConfirmTitle,
        message = pendingConfirmMessage,
        confirmLabel = pendingConfirmLabel,
        destructive = true,
        icon = Icons.Rounded.DeleteOutline,
        onConfirm = { pendingConfirmAction?.invoke() },
        onDismiss = { pendingConfirmAction = null }
    )
}
