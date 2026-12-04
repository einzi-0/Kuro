package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.CloudPlaylist
import com.example.data.model.LibraryItem
import com.example.data.model.MediaKind
import com.example.data.model.MediaSourceType
import com.example.data.model.UiState
import com.example.data.network.ReleaseFilenameParser
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassTagPill
import com.example.ui.components.obsidianBlur
import com.example.ui.theme.LocalLowEndMode
import com.example.viewmodel.KuroViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: KuroViewModel,
    onOpenPlayer: (LibraryItem) -> Unit,
    onOpenCastSheet: () -> Unit
) {
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val playlistsState by viewModel.playlistsState.collectAsStateWithLifecycle()
    val vaultItems by viewModel.vaultItems.collectAsStateWithLifecycle()
    val isFetching by viewModel.isFetchingMetadata.collectAsStateWithLifecycle()
    val isSynced by viewModel.isOfflineSynced.collectAsStateWithLifecycle()
    val lowEnd = LocalLowEndMode.current

    var selectedFilter by remember { mutableStateOf<MediaSourceType?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddSheet by remember { mutableStateOf(false) }
    var playlistPickerItem by remember { mutableStateOf<LibraryItem?>(null) }

    val safMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importLocalSafMedia(uri)
            showAddSheet = false
        }
    }

    val allItems = (libraryState as? UiState.Success)?.data.orEmpty()
    val filteredItems = remember(allItems, selectedFilter, searchQuery) {
        allItems.filter { item ->
            val matchesSource = selectedFilter == null || item.sourceType == selectedFilter!!.name
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.releaseGroup.contains(searchQuery, ignoreCase = true) ||
                item.genres.any { it.contains(searchQuery, ignoreCase = true) }
            matchesSource && matchesQuery
        }
    }
    val heroItem = allItems.firstOrNull()
    val vaultedIds = remember(vaultItems) {
        vaultItems.filter { it.downloadState == "ENCRYPTED" }.map { it.itemId }.toSet()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 124.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Kuro Library",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isSynced) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                contentDescription = "Sync status",
                                tint = if (isSynced) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isSynced) "Cloud & Offline Vault Synced" else "Offline Mirror Active",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(
                            onClick = onOpenCastSheet,
                            modifier = Modifier
                                .testTag("library_cast_button")
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cast,
                                contentDescription = "Cast to Chromecast, DLNA, or AirPlay",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Hero Featured Card
            item {
                HeroCinemaBanner(
                    heroItem = heroItem,
                    lowEndMode = lowEnd,
                    onPlay = { item ->
                        viewModel.playLibraryItem(item)
                        onOpenPlayer(item)
                    },
                    onAddFirst = { showAddSheet = true }
                )
            }

            // Search & Source Filter Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search anime, SubsPlease group, or genre…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_search_input")
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedFilter == null,
                                onClick = { selectedFilter = null },
                                label = { Text("All (${allItems.size})") },
                                shape = RoundedCornerShape(20.dp)
                            )
                        }
                        items(MediaSourceType.entries) { src ->
                            FilterChip(
                                selected = selectedFilter == src,
                                onClick = { selectedFilter = if (selectedFilter == src) null else src },
                                label = { Text(src.label) },
                                shape = RoundedCornerShape(20.dp)
                            )
                        }
                    }
                }
            }

            if (isFetching) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "Parsing release filename & fetching AniList cover art…",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            when (val st = libraryState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = st.message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    if (filteredItems.isEmpty()) {
                        item {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = "Your Obsidian Library is Ready",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Text(
                                        text = "Add a Cloudflare R2 MKV link (like a SubsPlease/Nyaa release), a VPS JWT stream, a P2P magnet link, or a local MKV file. Kuro will auto-fetch cover art from AniList.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { showAddSheet = true },
                                        shape = RoundedCornerShape(22.dp),
                                        modifier = Modifier.testTag("empty_add_media_button")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Add R2 / VPS / MKV Source")
                                    }
                                }
                            }
                        }
                    } else {
                        items(filteredItems, key = { it.id }) { item ->
                            LibraryMediaCard(
                                item = item,
                                isVaultCached = item.id in vaultedIds,
                                onPlay = {
                                    viewModel.playLibraryItem(item)
                                    onOpenPlayer(item)
                                },
                                onCacheVault = { viewModel.cacheItemToEncryptedVault(item) },
                                onAddToPlaylist = { playlistPickerItem = item },
                                onDelete = { viewModel.deleteLibraryItem(item.id) }
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddSheet = true },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 22.dp, bottom = 104.dp)
                .testTag("fab_add_media")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add media source")
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
        ) {
            AddMediaSourceSheet(
                onSubmit = { url, type, customTitle, kind ->
                    viewModel.addMediaSource(url, type, customTitle, kind)
                    showAddSheet = false
                },
                onPickLocalFile = {
                    safMediaLauncher.launch(arrayOf("video/*", "audio/*", "application/octet-stream"))
                }
            )
        }
    }

    if (playlistPickerItem != null) {
        val playlists = (playlistsState as? UiState.Success)?.data.orEmpty()
        ModalBottomSheet(
            onDismissRequest = { playlistPickerItem = null },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Add \"${playlistPickerItem!!.title}\" to Playlist",
                    style = MaterialTheme.typography.titleLarge
                )
                if (playlists.isEmpty()) {
                    Text(
                        text = "No playlists yet. Create one in the Vault & Playlists tab first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    playlists.forEach { pl: CloudPlaylist ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                viewModel.addItemToPlaylist(pl, playlistPickerItem!!.id)
                                playlistPickerItem = null
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(pl.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${pl.itemIds.size} items",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(Icons.Rounded.PlaylistAdd, contentDescription = null)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun HeroCinemaBanner(
    heroItem: LibraryItem?,
    lowEndMode: Boolean,
    onPlay: (LibraryItem) -> Unit,
    onAddFirst: () -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .height(216.dp),
        shape = RoundedCornerShape(30.dp),
        contentPadding = PaddingValues(0.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (heroItem != null && (heroItem.bannerUrl.isNotBlank() || heroItem.coverUrl.isNotBlank())) {
                AsyncImage(
                    model = heroItem.bannerUrl.ifBlank { heroItem.coverUrl },
                    contentDescription = heroItem.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .obsidianBlur(4.dp, lowEndMode)
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_obsidian_1796359464197),
                    contentDescription = "Obsidian Cinema Hero",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.15f),
                                Color.Black.copy(alpha = 0.72f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassTagPill(
                        text = if (heroItem != null) {
                            MediaSourceType.fromRaw(heroItem.sourceType).label
                        } else "CLOUDFLARE R2 • VPS • P2P"
                    )
                    if (heroItem != null && heroItem.resolution.isNotBlank()) {
                        GlassTagPill(heroItem.resolution, accent = MaterialTheme.colorScheme.secondary)
                    }
                }

                Text(
                    text = heroItem?.title ?: "Stream MKV Releases in Obsidian Glass",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = heroItem?.let {
                            buildString {
                                if (it.episodeNumber > 0) append("Episode ${it.episodeNumber}")
                                if (it.releaseGroup.isNotBlank()) {
                                    if (isNotEmpty()) append(" • ")
                                    append(it.releaseGroup)
                                }
                                if (isEmpty()) append("Ready for Hardware Playback")
                            }
                        } ?: "Auto-match Nyaa & SubsPlease files with AniList",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(12.dp))
                    Button(
                        onClick = { if (heroItem != null) onPlay(heroItem) else onAddFirst() },
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.testTag("hero_primary_button")
                    ) {
                        Icon(
                            imageVector = if (heroItem != null) Icons.Rounded.PlayArrow else Icons.Rounded.Add,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (heroItem != null) "Play" else "Add")
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryMediaCard(
    item: LibraryItem,
    isVaultCached: Boolean,
    onPlay: () -> Unit,
    onCacheVault: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDelete: () -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("library_item_card_${item.id}"),
        onClick = onPlay,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 76.dp, height = 104.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (item.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = item.coverUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(
                            id = if (item.mediaKind == MediaKind.AUDIO.name) {
                                R.drawable.img_listening_ambient_1796359465052
                            } else {
                                R.drawable.img_hero_obsidian_1796359464197
                            }
                        ),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (isVaultCached) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.92f))
                            .padding(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Encrypted in Offline Vault",
                            tint = MaterialTheme.colorScheme.onSecondary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.episodeNumber > 0) {
                        GlassTagPill("EP ${item.episodeNumber}")
                    }
                    if (item.resolution.isNotBlank()) {
                        GlassTagPill(item.resolution, accent = MaterialTheme.colorScheme.secondary)
                    }
                    if (item.releaseGroup.isNotBlank()) {
                        GlassTagPill(item.releaseGroup, accent = MaterialTheme.colorScheme.tertiary)
                    }
                }

                if (item.synopsis.isNotBlank()) {
                    Text(
                        text = item.synopsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (item.durationMs > 0L && item.lastPositionMs > 0L) {
                    val progress = (item.lastPositionMs.toFloat() / item.durationMs.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(onClick = onCacheVault) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadForOffline,
                            contentDescription = "Cache encrypted in offline vault",
                            tint = if (isVaultCached) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onAddToPlaylist) {
                        Icon(
                            imageVector = Icons.Rounded.PlaylistAdd,
                            contentDescription = "Add to cloud playlist",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete media item",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddMediaSourceSheet(
    onSubmit: (String, MediaSourceType, String, MediaKind) -> Unit,
    onPickLocalFile: () -> Unit
) {
    var urlInput by remember { mutableStateOf("") }
    var customTitle by remember { mutableStateOf("") }
    var sourceType by remember { mutableStateOf(MediaSourceType.CLOUDFLARE_R2) }
    var mediaKind by remember { mutableStateOf(MediaKind.VIDEO) }

    val parsedPreview = remember(urlInput) {
        if (urlInput.isNotBlank()) ReleaseFilenameParser.parse(urlInput) else null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Add Media to Kuro", style = MaterialTheme.typography.headlineMedium)
        Text(
            text = "Paste a Cloudflare R2 MKV URL (SubsPlease/Nyaa), VPS JWT endpoint, or P2P magnet link. Kuro parses release tags and fetches AniList cover art automatically.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(MediaSourceType.entries) { src ->
                FilterChip(
                    selected = sourceType == src,
                    onClick = { sourceType = src },
                    label = { Text(src.label) },
                    shape = RoundedCornerShape(18.dp)
                )
            }
        }

        OutlinedTextField(
            value = urlInput,
            onValueChange = { urlInput = it },
            label = {
                Text(
                    when (sourceType) {
                        MediaSourceType.CLOUDFLARE_R2 -> "Cloudflare R2 URL or bucket MKV path"
                        MediaSourceType.VPS_JWT -> "VPS Stream URL (Bearer JWT auto-attached)"
                        MediaSourceType.P2P_TORRENT -> "Magnet URI (magnet:?xt=urn:btih:...)"
                        MediaSourceType.LOCAL_SAF -> "Local Media URI"
                    }
                )
            },
            placeholder = { Text("https://r2.bucket.dev/[SubsPlease] Frieren - 01 (1080p).mkv") },
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("add_media_url_input")
        )

        AnimatedVisibility(visible = parsedPreview != null) {
            parsedPreview?.let { p ->
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Auto-Parsed Release Preview",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${p.cleanTitle}" +
                                (if (p.episodeNumber > 0) " • Ep ${p.episodeNumber}" else "") +
                                (if (p.resolution.isNotBlank()) " • ${p.resolution}" else "") +
                                (if (p.releaseGroup.isNotBlank()) " • [${p.releaseGroup}]" else ""),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = customTitle,
            onValueChange = { customTitle = it },
            label = { Text("Override Title (optional for AniList lookup)") },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mediaKind == MediaKind.VIDEO,
                onClick = { mediaKind = MediaKind.VIDEO },
                label = { Text("Video / MKV") },
                shape = RoundedCornerShape(18.dp)
            )
            FilterChip(
                selected = mediaKind == MediaKind.AUDIO,
                onClick = { mediaKind = MediaKind.AUDIO },
                label = { Text("Hi-Res Audio") },
                shape = RoundedCornerShape(18.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onPickLocalFile,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("pick_local_mkv_button")
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Pick Local File")
            }

            Button(
                onClick = { onSubmit(urlInput, sourceType, customTitle, mediaKind) },
                enabled = urlInput.isNotBlank(),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("confirm_add_media_button")
            ) {
                Text("Fetch & Add")
            }
        }

        Spacer(Modifier.height(22.dp))
    }
}
