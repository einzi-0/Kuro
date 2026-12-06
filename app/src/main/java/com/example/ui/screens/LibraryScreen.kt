package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.library.LibrarySeriesOrganizer
import com.example.data.model.CloudUpdateItem
import com.example.data.model.LibraryFilterOption
import com.example.data.model.LibraryItem
import com.example.data.model.LibrarySortOption
import com.example.data.model.LibraryViewMode
import com.example.data.model.MediaKind
import com.example.data.model.MediaSourceType
import com.example.data.model.SeriesGroup
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassTagPill
import com.example.ui.components.formatTimeCompact
import com.example.ui.components.kuroBounceClick
import com.example.viewmodel.KuroViewModel

private const val TAB_UPDATES = "Updates"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    viewModel: KuroViewModel,
    onOpenSeriesDetail: (String) -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenCastSheet: () -> Unit,
    miniPlayerVisible: Boolean = false
) {
    val allItems by viewModel.libraryItems.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val cloudUpdates by viewModel.cloudUpdates.collectAsStateWithLifecycle()
    val isScanningUpdates by viewModel.isScanningCloudUpdates.collectAsStateWithLifecycle()

    var selectedCategory by remember { mutableStateOf("All") }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(LibraryFilterOption.ALL) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showAddMediaDialog by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }

    val localFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val targetCategory = if (selectedCategory == "All" || selectedCategory == TAB_UPDATES) "Watching" else selectedCategory
            viewModel.addLocalFileToLibrary(uri = uri, category = targetCategory)
        }
    }

    val categoryCounts = remember(allItems, categories) {
        LibrarySeriesOrganizer.categoryCounts(allItems, categories)
    }
    val seriesList = remember(allItems, selectedCategory, searchQuery, activeFilter, prefs.librarySortOption) {
        val catForFilter = if (selectedCategory == TAB_UPDATES) "All" else selectedCategory
        LibrarySeriesOrganizer.groupIntoSeries(
            items = allItems,
            selectedCategory = catForFilter,
            searchQuery = searchQuery,
            filter = activeFilter,
            sort = prefs.librarySortOption
        )
    }
    val continueWatching = remember(allItems) {
        LibrarySeriesOrganizer.continueWatchingItems(allItems)
    }
    val pendingUpdatesCount = remember(cloudUpdates) {
        cloudUpdates.count { !it.importedToLibrary }
    }

    val gridColumns = when (prefs.libraryViewMode) {
        LibraryViewMode.GRID_2 -> 2
        LibraryViewMode.GRID_3 -> 3
        LibraryViewMode.LIST -> 1
    }

    val fabBottomPadding by animateDpAsState(
        targetValue = if (miniPlayerVisible) 174.dp else 104.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "library_fab_bottom"
    )
    val listBottomPadding by animateDpAsState(
        targetValue = if (miniPlayerVisible) 224.dp else 144.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "library_list_bottom"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .testTag("library_screen_root")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Clean Spacious Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (searchOpen) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search series, genres, studio…") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = {
                                searchQuery = ""
                                searchOpen = false
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close search")
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("library_search_input")
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Library",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(10.dp))
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = if (selectedCategory == TAB_UPDATES) "$pendingUpdatesCount" else "${seriesList.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { searchOpen = true }, modifier = Modifier.testTag("library_search_button")) {
                            Icon(Icons.Rounded.Search, contentDescription = "Search library")
                        }
                        IconButton(onClick = { showFilterSheet = true }, modifier = Modifier.testTag("library_filter_button")) {
                            Icon(
                                Icons.Rounded.FilterList,
                                contentDescription = "Filter and sort",
                                tint = if (activeFilter != LibraryFilterOption.ALL) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = {
                                val nextMode = when (prefs.libraryViewMode) {
                                    LibraryViewMode.GRID_2 -> LibraryViewMode.GRID_3
                                    LibraryViewMode.GRID_3 -> LibraryViewMode.LIST
                                    LibraryViewMode.LIST -> LibraryViewMode.GRID_2
                                }
                                viewModel.setLibraryViewMode(nextMode)
                            },
                            modifier = Modifier.testTag("library_view_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (prefs.libraryViewMode == LibraryViewMode.LIST) {
                                    Icons.AutoMirrored.Rounded.ViewList
                                } else {
                                    Icons.Rounded.GridView
                                },
                                contentDescription = "Switch grid layout"
                            )
                        }
                        IconButton(onClick = onOpenCastSheet) {
                            Icon(Icons.Rounded.Cast, contentDescription = "Cast devices")
                        }
                    }
                }
            }

            // Category Tabs + Cloud Auto-Indexer Updates Feed Pill
            val allTabs = remember(categories) { listOf("All", TAB_UPDATES) + categories }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                allTabs.forEach { cat ->
                    val count = if (cat == TAB_UPDATES) pendingUpdatesCount else (categoryCounts[cat] ?: 0)
                    val selected = selectedCategory.equals(cat, ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .kuroBounceClick(pressedScale = 0.94f) { selectedCategory = cat }
                            .testTag("category_tab_${cat.lowercase().replace(" ", "_")}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (cat == TAB_UPDATES) {
                                Icon(
                                    Icons.Rounded.CloudSync,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Text(
                                text = cat,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                            Text(
                                text = "$count",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { showAddCategoryDialog = true },
                    modifier = Modifier.size(34.dp).testTag("add_category_button")
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Add category", tint = MaterialTheme.colorScheme.primary)
                }
            }

            // Pull-to-refresh wraps both Updates Feed and Series Library Grid
            PullToRefreshBox(
                isRefreshing = isScanningUpdates,
                onRefresh = { viewModel.scanCloudBucketsNow() },
                modifier = Modifier.fillMaxSize()
            ) {
                AnimatedContent(
                    targetState = selectedCategory == TAB_UPDATES,
                    transitionSpec = {
                        val dir = if (targetState) 1 else -1
                        (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                            slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { dir * it / 8 }) togetherWith
                            (fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
                                slideOutHorizontally(spring(stiffness = Spring.StiffnessMedium)) { -dir * it / 8 })
                    },
                    label = "library_updates_switch",
                    modifier = Modifier.fillMaxSize()
                ) { isUpdatesTab ->
                    if (isUpdatesTab) {
                        CloudUpdatesFeedList(
                            updates = cloudUpdates,
                            isScanning = isScanningUpdates,
                            bottomPadding = listBottomPadding,
                            onScanNow = { viewModel.scanCloudBucketsNow() },
                            onImportAndPlay = { item ->
                                viewModel.importCloudUpdateToLibrary(item, autoPlay = true)
                                onOpenPlayer()
                            },
                            onImportOnly = { item ->
                                viewModel.importCloudUpdateToLibrary(item, autoPlay = false)
                            },
                            onDismissUpdate = { id -> viewModel.dismissCloudUpdate(id) }
                        )
                    } else {
                        // Series Poster Grid + Continue Watching Rail
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(gridColumns),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = listBottomPadding),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // Continue Watching Horizontal Rail
                            if (continueWatching.isNotEmpty() && selectedCategory == "All" && searchQuery.isBlank()) {
                                item(span = { GridItemSpan(gridColumns) }, key = "continue_watching_rail") {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            "Continue Watching",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            continueWatching.forEach { item ->
                                                ContinueWatchingCard(
                                                    item = item,
                                                    onClick = {
                                                        viewModel.playLibraryItem(item)
                                                        onOpenPlayer()
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Empty State
                            if (seriesList.isEmpty()) {
                                item(span = { GridItemSpan(gridColumns) }, key = "empty_library") {
                                    GlassCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 24.dp),
                                        contentPadding = PaddingValues(22.dp)
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(
                                                Icons.Rounded.Movie,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(44.dp)
                                            )
                                            Text(
                                                "Your Library is Ready",
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                "Import videos from Cloudflare R2, AWS S3, DigitalOcean Spaces, Backblaze B2, MinIO, direct URLs, or local files. Pull down anytime to scan cloud buckets.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Button(onClick = { showAddMediaDialog = true }) {
                                                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Add URL")
                                                }
                                                OutlinedButton(onClick = { localFilePicker.launch(arrayOf("video/*", "audio/*")) }) {
                                                    Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Local File")
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                items(seriesList, key = { it.seriesKey }) { series ->
                                    if (prefs.libraryViewMode == LibraryViewMode.LIST) {
                                        SeriesListRowCard(
                                            series = series,
                                            onOpenDetail = { onOpenSeriesDetail(series.seriesKey) },
                                            onQuickPlay = {
                                                viewModel.playLibraryItem(series.resumeEpisode)
                                                onOpenPlayer()
                                            }
                                        )
                                    } else {
                                        SeriesPosterCard(
                                            series = series,
                                            compact = prefs.libraryViewMode == LibraryViewMode.GRID_3,
                                            onOpenDetail = { onOpenSeriesDetail(series.seriesKey) },
                                            onQuickPlay = {
                                                viewModel.playLibraryItem(series.resumeEpisode)
                                                onOpenPlayer()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Add Media FAB — dynamically clears the swipe-dismissible Mini-Player Pill with spring motion
        FloatingActionButton(
            onClick = { showAddMediaDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = fabBottomPadding)
                .testTag("add_media_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add media")
        }
    }

    // Filter & Sort Bottom Sheet
    if (showFilterSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Filter Library", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LibraryFilterOption.entries.forEach { opt ->
                        FilterChip(
                            selected = activeFilter == opt,
                            onClick = { activeFilter = opt },
                            label = { Text(opt.label) }
                        )
                    }
                }
                Text("Sort By", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LibrarySortOption.entries.forEach { sort ->
                        FilterChip(
                            selected = prefs.librarySortOption == sort,
                            onClick = { viewModel.setLibrarySortOption(sort) },
                            label = { Text(sort.label) }
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showAddMediaDialog) {
        AddMediaDialog(
            categories = categories,
            defaultCategory = if (selectedCategory == "All" || selectedCategory == TAB_UPDATES) "Watching" else selectedCategory,
            onPickLocalFile = {
                showAddMediaDialog = false
                localFilePicker.launch(arrayOf("video/*", "audio/*"))
            },
            onDismiss = { showAddMediaDialog = false },
            onAdd = { title, url, sourceType, mediaKind, category ->
                viewModel.addMediaItem(title, url, sourceType, mediaKind, category)
                showAddMediaDialog = false
            }
        )
    }

    if (showAddCategoryDialog) {
        var catName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCategoryDialog = false },
            title = { Text("New Library Category") },
            text = {
                OutlinedTextField(
                    value = catName,
                    onValueChange = { catName = it },
                    label = { Text("Category Name (e.g. Spring 2026)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = catName.isNotBlank(),
                    onClick = {
                        viewModel.addCustomCategory(catName)
                        showAddCategoryDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showAddCategoryDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CloudUpdatesFeedList(
    updates: List<CloudUpdateItem>,
    isScanning: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onScanNow: () -> Unit,
    onImportAndPlay: (CloudUpdateItem) -> Unit,
    onImportOnly: (CloudUpdateItem) -> Unit,
    onDismissUpdate: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().testTag("cloud_updates_feed_list")
    ) {
        item(key = "updates_header_card") {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            "Cloud Bucket Auto-Indexer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Recursively discovers new anime & media uploads across your R2, S3, Spaces, B2 & MinIO buckets.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        enabled = !isScanning,
                        onClick = onScanNow,
                        modifier = Modifier.testTag("scan_cloud_buckets_button")
                    ) {
                        Icon(Icons.Rounded.CloudSync, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isScanning) "Scanning…" else "Scan")
                    }
                }
            }
        }

        if (updates.isEmpty()) {
            item(key = "updates_empty") {
                GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.CloudDownload, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                        Text("No New Bucket Uploads Yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Add an S3/R2 storage source in Studio Settings, then tap Scan or pull down to index new episodes automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(updates, key = { it.id }) { update ->
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(14.dp),
                    onClick = { onImportAndPlay(update) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                GlassTagPill(text = update.providerBadge)
                                if (update.episodeNumber > 0) {
                                    GlassTagPill(text = "EP ${update.episodeNumber}")
                                }
                                if (update.resolution.isNotBlank()) {
                                    GlassTagPill(text = update.resolution)
                                }
                                if (update.importedToLibrary) {
                                    GlassTagPill(text = "IN LIBRARY", accent = MaterialTheme.colorScheme.secondary)
                                }
                            }
                            Text(
                                text = update.seriesTitle.ifBlank { update.displayName },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${update.displayName} • ${(update.sizeBytes / (1024 * 1024)).coerceAtLeast(1)} MB",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onDismissUpdate(update.id) }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss update", modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { onImportAndPlay(update) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Import & Play")
                        }
                        if (!update.importedToLibrary) {
                            OutlinedButton(onClick = { onImportOnly(update) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add to Library")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeriesPosterCard(
    series: SeriesGroup,
    compact: Boolean,
    onOpenDetail: () -> Unit,
    onQuickPlay: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .kuroBounceClick(pressedScale = 0.96f, onClick = onOpenDetail)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .testTag("series_card_${series.seriesKey.take(16)}")
    ) {
        if (series.coverUrl.isNotBlank()) {
            AsyncImage(
                model = series.coverUrl,
                contentDescription = series.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                    modifier = Modifier.size(38.dp)
                )
            }
        }

        // Bottom Title Readability Gradient
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.55f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.88f)
                    )
                )
        )

        // Top-Left Unwatched Count Badge (Mint Pill)
        if (series.unwatchedCount > 0) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFFCCFFEE),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            ) {
                Text(
                    text = "${series.unwatchedCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF04201A),
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }

        // Top-Right Storage Source Badge
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color.Black.copy(alpha = 0.68f),
            border = BorderStroke(0.75.dp, Color(0xFFCCFFEE).copy(alpha = 0.45f)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
        ) {
            Text(
                text = series.sourceType.badge,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFCCFFEE),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        // Bottom Title + One-Tap Quick-Resume Play Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 9.dp, vertical = 9.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = series.title,
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 6.dp)
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFCCFFEE),
                modifier = Modifier
                    .size(if (compact) 30.dp else 36.dp)
                    .clickable(onClick = onQuickPlay)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "Quick resume ${series.title}",
                        tint = Color(0xFF04201A),
                        modifier = Modifier.size(if (compact) 18.dp else 22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesListRowCard(
    series: SeriesGroup,
    onOpenDetail: () -> Unit,
    onQuickPlay: () -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(12.dp),
        onClick = onOpenDetail
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(width = 56.dp, height = 78.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (series.coverUrl.isNotBlank()) {
                    AsyncImage(model = series.coverUrl, contentDescription = series.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Rounded.Movie, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(series.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${series.totalEpisodes} ep • ${series.unwatchedCount} unwatched • ${series.sourceType.badge}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onQuickPlay) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    item: LibraryItem,
    onClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier.width(204.dp),
        contentPadding = PaddingValues(12.dp),
        onClick = onClick
    ) {
        Text(
            item.title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "${formatTimeCompact(item.lastPositionMs)} / ${formatTimeCompact(item.durationMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { item.progressFraction },
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
        )
    }
}

@Composable
private fun AddMediaDialog(
    categories: List<String>,
    defaultCategory: String,
    onPickLocalFile: () -> Unit,
    onDismiss: () -> Unit,
    onAdd: (title: String, url: String, sourceType: MediaSourceType, mediaKind: MediaKind, category: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var sourceType by remember { mutableStateOf(MediaSourceType.CLOUDFLARE_R2) }
    var category by remember { mutableStateOf(defaultCategory) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Media to Library") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onPickLocalFile, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Pick Local Video / Audio File")
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Filename or Title (auto-matches AniList)") },
                    placeholder = { Text("[SubsPlease] Frieren - 01 (1080p).mkv") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("add_media_title_input")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Stream URL (R2, S3, DO, B2, HTTP, Magnet)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("add_media_url_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        MediaSourceType.CLOUDFLARE_R2,
                        MediaSourceType.AWS_S3,
                        MediaSourceType.DIGITALOCEAN_SPACES,
                        MediaSourceType.BACKBLAZE_B2,
                        MediaSourceType.CUSTOM_S3,
                        MediaSourceType.WEBDAV_HTTP
                    ).forEach { st ->
                        FilterChip(selected = sourceType == st, onClick = { sourceType = st }, label = { Text(st.badge) })
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = url.isNotBlank(),
                onClick = { onAdd(title, url, sourceType, MediaKind.VIDEO, category) },
                modifier = Modifier.testTag("confirm_add_media_button")
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
