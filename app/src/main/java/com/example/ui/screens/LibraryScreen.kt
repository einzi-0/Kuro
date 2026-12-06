package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.example.data.library.LibrarySeriesOrganizer
import com.example.data.model.CloudUpdateItem
import com.example.data.model.LibraryFilterOption
import com.example.data.model.LibraryItem
import com.example.data.model.LibrarySortOption
import com.example.data.model.LibraryViewMode
import com.example.data.model.MediaKind
import com.example.data.model.MediaSourceType
import com.example.data.model.SeriesGroup
import com.example.data.model.TranscodeProfile
import com.example.ui.components.BatchRenamerDialog
import com.example.ui.components.HoldMenuAction
import com.example.ui.components.KuroBadge
import com.example.ui.components.KuroBottomSheet
import com.example.ui.components.KuroConfirmDialog
import com.example.ui.components.KuroDialog
import com.example.ui.components.KuroEmptyState
import com.example.ui.components.KuroHoldContextMenuDialog
import com.example.ui.components.KuroLottieVisual
import com.example.ui.components.KuroSectionHeader
import com.example.ui.components.KuroShimmerBox
import com.example.ui.components.KuroSurfaceCard
import com.example.ui.components.LibraryItemEditorDialog
import com.example.ui.components.MediaRemovalOptionsDialog
import com.example.ui.components.SeriesMetadataEditorDialog
import com.example.ui.components.formatTimeCompact
import com.example.ui.components.kuroBounceClick
import com.example.ui.components.kuroCombinedBounceClick
import com.example.ui.components.kuroHorizontalSwipeStepper
import com.example.ui.theme.KuroMotion
import com.example.ui.theme.LocalBottomChromePadding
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
    val isReindexing by viewModel.isReindexingWorkspace.collectAsStateWithLifecycle()
    val torrentState by viewModel.torrentServerState.collectAsStateWithLifecycle()
    val transcodeState by viewModel.preTranscodeState.collectAsStateWithLifecycle()

    var selectedCategory by remember { mutableStateOf("All") }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(LibraryFilterOption.ALL) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showAddMediaDialog by remember { mutableStateOf(false) }
    var showManualEntryDialog by remember { mutableStateOf(false) }
    var showMagnetDialog by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var confirmStopTorrent by remember { mutableStateOf(false) }
    var confirmCancelTranscode by remember { mutableStateOf(false) }

    // Hold Contextual Selection Mode + Editors + Batch Renamer + Multi-Option Remove
    var selectedSeriesKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var editingSingleItem by remember { mutableStateOf<LibraryItem?>(null) }
    var editingSeriesGroup by remember { mutableStateOf<SeriesGroup?>(null) }
    var batchRenameItems by remember { mutableStateOf<List<LibraryItem>?>(null) }
    var removalTargets by remember { mutableStateOf<List<LibraryItem>?>(null) }
    var showMoveCategoryDialog by remember { mutableStateOf(false) }
    var holdCategoryTarget by remember { mutableStateOf<String?>(null) }
    var holdContinueWatchingItem by remember { mutableStateOf<LibraryItem?>(null) }
    var pendingPreTranscodeItem by remember { mutableStateOf<LibraryItem?>(null) }
    var chosenTranscodeProfile by remember(prefs.preTranscodeTargetProfile) {
        mutableStateOf(prefs.preTranscodeTargetProfile)
    }

    val inSelectionMode = selectedSeriesKeys.isNotEmpty()
    LaunchedEffect(inSelectionMode) {
        viewModel.setContextualBarActive(inSelectionMode)
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.setContextualBarActive(false) }
    }
    BackHandler(enabled = inSelectionMode) {
        selectedSeriesKeys = emptySet()
    }

    val localFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val targetCategory = if (selectedCategory == "All" || selectedCategory == TAB_UPDATES) "Watching" else selectedCategory
            viewModel.addLocalFileToLibrary(uri = uri, category = targetCategory)
        }
    }
    val localFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val targetCategory = if (selectedCategory == "All" || selectedCategory == TAB_UPDATES) "Watching" else selectedCategory
            viewModel.importFolderToLibrary(treeUri = uri, category = targetCategory)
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
    val selectedSeriesGroups = remember(seriesList, selectedSeriesKeys) {
        seriesList.filter { it.seriesKey in selectedSeriesKeys }
    }
    val selectedAllEpisodes = remember(selectedSeriesGroups) {
        selectedSeriesGroups.flatMap { it.episodes }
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

    // Dynamic bottom chrome clearance measured directly from MainActivity's dock + mini-player
    val measuredChrome = LocalBottomChromePadding.current
    val fallbackChrome = if (miniPlayerVisible) 168.dp else 96.dp
    val effectiveChrome = if (measuredChrome > 0.dp) measuredChrome else fallbackChrome

    val fabBottomPadding by animateDpAsState(
        targetValue = effectiveChrome + 16.dp,
        animationSpec = KuroMotion.expressiveSpring(),
        label = "library_fab_bottom"
    )
    val listBottomPadding by animateDpAsState(
        targetValue = if (inSelectionMode) 118.dp else (effectiveChrome + 92.dp),
        animationSpec = KuroMotion.expressiveSpring(),
        label = "library_list_bottom"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .testTag("library_screen_root")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Editorial Top Header -> smoothly replaced by Contextual Selection Top Bar when holding entries!
            AnimatedContent(
                targetState = when {
                    inSelectionMode -> 2
                    searchOpen -> 1
                    else -> 0
                },
                transitionSpec = {
                    fadeIn(KuroMotion.enterTween()) togetherWith fadeOut(KuroMotion.exitTween())
                },
                label = "library_header_mode"
            ) { headerMode ->
                when (headerMode) {
                    2 -> {
                        val scheme = MaterialTheme.colorScheme
                        Surface(
                            color = scheme.primaryContainer,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .testTag("library_contextual_top_bar")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { selectedSeriesKeys = emptySet() },
                                        modifier = Modifier.testTag("library_selection_close")
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Exit selection", tint = scheme.onPrimaryContainer)
                                    }
                                    Column {
                                        Text(
                                            text = "${selectedSeriesGroups.size} selected",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = scheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = "${selectedAllEpisodes.size} ${if (selectedAllEpisodes.size == 1) "entry" else "entries"} total",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onPrimaryContainer.copy(alpha = 0.78f)
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            selectedSeriesKeys = if (selectedSeriesKeys.size == seriesList.size) {
                                                emptySet()
                                            } else {
                                                seriesList.map { it.seriesKey }.toSet()
                                            }
                                        },
                                        modifier = Modifier.testTag("library_selection_all")
                                    ) {
                                        Icon(Icons.Rounded.SelectAll, contentDescription = "Select all", tint = scheme.onPrimaryContainer)
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search series, genres, studio…") },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            trailingIcon = {
                                IconButton(onClick = {
                                    searchQuery = ""
                                    searchOpen = false
                                }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Close search")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("library_search_input")
                        )
                    }
                    }
                    else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Library",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(10.dp))
                            KuroBadge(
                                text = if (selectedCategory == TAB_UPDATES) "$pendingUpdatesCount" else "${seriesList.size}"
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { searchOpen = true },
                                modifier = Modifier.testTag("library_search_button")
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = "Search library")
                            }
                            IconButton(
                                onClick = { showFilterSheet = true },
                                modifier = Modifier.testTag("library_filter_button")
                            ) {
                                Icon(
                                    Icons.Rounded.FilterList,
                                    contentDescription = "Filter and sort",
                                    tint = if (activeFilter != LibraryFilterOption.ALL) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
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
                }
            }

            // Borderless Tonal Category Rail + Cloud Auto-Indexer Updates Feed Pill
            val allTabs = remember(categories) { listOf("All", TAB_UPDATES) + categories }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                allTabs.forEach { cat ->
                    val count = if (cat == TAB_UPDATES) pendingUpdatesCount else (categoryCounts[cat] ?: 0)
                    val selected = selectedCategory.equals(cat, ignoreCase = true)
                    val bg by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        animationSpec = KuroMotion.fastTween(),
                        label = "cat_bg_$cat"
                    )
                    val fg by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        animationSpec = KuroMotion.fastTween(),
                        label = "cat_fg_$cat"
                    )
                    Surface(
                        shape = CircleShape,
                        color = bg,
                        modifier = Modifier
                            .kuroCombinedBounceClick(
                                pressedScale = 0.94f,
                                onClick = { selectedCategory = cat },
                                onLongClick = {
                                    if (cat != TAB_UPDATES) {
                                        holdCategoryTarget = cat
                                    }
                                }
                            )
                            .testTag("category_tab_${cat.lowercase().replace(" ", "_")}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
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
                                color = fg,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                            Text(
                                text = "$count",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.82f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { showAddCategoryDialog = true },
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("add_category_button")
                ) {
                    Icon(
                        Icons.Rounded.CreateNewFolder,
                        contentDescription = "Add category",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Quick Library Action Rail: Manual Entry, Add Folder, Add Episode, Batch Rename, Torrent/Magnet, Reindex, Fetch R2
            AnimatedVisibility(
                visible = !inSelectionMode,
                enter = fadeIn(KuroMotion.enterTween()),
                exit = fadeOut(KuroMotion.exitTween())
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LibraryQuickChip(
                        icon = Icons.Rounded.NoteAdd,
                        label = "Manual Entry",
                        tag = "library_manual_entry_chip",
                        onClick = { showManualEntryDialog = true }
                    )
                    LibraryQuickChip(
                        icon = Icons.Rounded.FolderOpen,
                        label = "Add Folder",
                        tag = "library_add_folder_chip",
                        onClick = { localFolderPicker.launch(null) }
                    )
                    LibraryQuickChip(
                        icon = Icons.Rounded.VideoFile,
                        label = "Add Episode",
                        tag = "library_add_episode_chip",
                        onClick = { localFilePicker.launch(arrayOf("video/*", "audio/*")) }
                    )
                    if (allItems.isNotEmpty()) {
                        LibraryQuickChip(
                            icon = Icons.Rounded.AutoFixHigh,
                            label = "Batch Rename",
                            tag = "library_batch_rename_chip",
                            onClick = { batchRenameItems = seriesList.flatMap { it.episodes }.ifEmpty { allItems } }
                        )
                    }
                    LibraryQuickChip(
                        icon = Icons.Rounded.Hub,
                        label = "Torrent / Magnet",
                        tag = "library_add_magnet_chip",
                        onClick = { showMagnetDialog = true }
                    )
                    LibraryQuickChip(
                        icon = Icons.Rounded.Refresh,
                        label = if (isReindexing) "Reindexing…" else "Reindex Downloads",
                        tag = "library_reindex_chip",
                        onClick = { viewModel.reindexDownloadsAndWorkspace() }
                    )
                    LibraryQuickChip(
                        icon = Icons.Rounded.CloudSync,
                        label = if (isScanningUpdates) "Fetching R2…" else "Fetch New R2",
                        tag = "library_fetch_r2_chip",
                        onClick = { viewModel.scanCloudBucketsNow() }
                    )
                }
            }

            // Live Torrent Streaming Server Status Card (auto-shown while active)
            if (torrentState.running) {
                KuroSurfaceCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp)
                        .testTag("library_torrent_active_card"),
                    contentPadding = PaddingValues(12.dp),
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Hub, null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Torrent Server :${torrentState.port} • ${torrentState.title}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${torrentState.peersDiscovered} peers • ${torrentState.seedersReported} seeders • ${torrentState.statusMessage}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = onOpenPlayer) { Text("Watch") }
                        IconButton(onClick = {
                            if (prefs.confirmDestructiveActions) confirmStopTorrent = true
                            else viewModel.stopTorrentServer()
                        }) {
                            Icon(Icons.Rounded.StopCircle, contentDescription = "Stop torrent server", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // Live Pre-Playback Video Transcoding Card
            if (transcodeState.active) {
                KuroSurfaceCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp)
                        .testTag("library_pretranscode_active_card"),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Transform, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Pre-Transcoding: ${transcodeState.title} (${transcodeState.progressPercent}%)",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = {
                                if (prefs.confirmDestructiveActions) confirmCancelTranscode = true
                                else viewModel.cancelPreTranscode()
                            }) { Text("Cancel") }
                        }
                        LinearProgressIndicator(
                            progress = { (transcodeState.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                        )
                    }
                }
            }

            // Pull-to-refresh wraps both Cloud Updates Feed and Series Library Grid + calibrated horizontal category swipe
            PullToRefreshBox(
                isRefreshing = isScanningUpdates || isReindexing,
                onRefresh = { viewModel.scanCloudBucketsNow() },
                modifier = Modifier
                    .fillMaxSize()
                    .kuroHorizontalSwipeStepper(
                        enabled = prefs.swipeBetweenCategoriesEnabled && !inSelectionMode,
                        sensitivityMultiplier = prefs.swipeGestureSensitivity,
                        onSwipeNext = {
                            val idx = allTabs.indexOfFirst { it.equals(selectedCategory, ignoreCase = true) }
                            if (idx >= 0 && idx < allTabs.lastIndex) selectedCategory = allTabs[idx + 1]
                        },
                        onSwipePrev = {
                            val idx = allTabs.indexOfFirst { it.equals(selectedCategory, ignoreCase = true) }
                            if (idx > 0) selectedCategory = allTabs[idx - 1]
                        }
                    )
            ) {
                AnimatedContent(
                    targetState = selectedCategory == TAB_UPDATES,
                    transitionSpec = {
                        val dir = if (targetState) 1 else -1
                        (fadeIn(KuroMotion.enterTween()) +
                            slideInHorizontally(KuroMotion.enterTween()) { dir * it / 8 }) togetherWith
                            (fadeOut(KuroMotion.exitTween()) +
                                slideOutHorizontally(KuroMotion.exitTween()) { -dir * it / 10 })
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
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(gridColumns),
                            contentPadding = PaddingValues(
                                start = 18.dp,
                                end = 18.dp,
                                top = 12.dp,
                                bottom = listBottomPadding
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // Structured Continue Watching Horizontal Rail
                            if (prefs.showContinueWatchingRow && continueWatching.isNotEmpty() && selectedCategory == "All" && searchQuery.isBlank()) {
                                item(
                                    span = { GridItemSpan(gridColumns) },
                                    key = "continue_watching_rail",
                                    contentType = "continue_watching_rail"
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    ) {
                                        KuroSectionHeader(
                                            title = "Continue Watching",
                                            subtitle = "Pick up right where you paused"
                                        )
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            items(
                                                items = continueWatching,
                                                key = { "cw_${it.id}" },
                                                contentType = { "cw_card" }
                                            ) { item ->
                                                ContinueWatchingCard(
                                                    item = item,
                                                    onClick = {
                                                        viewModel.playLibraryItem(item)
                                                        onOpenPlayer()
                                                    },
                                                    onLongClick = { holdContinueWatchingItem = item }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Editorial Empty State with Theme-Tinted Airbnb Lottie
                            if (seriesList.isEmpty()) {
                                item(
                                    span = { GridItemSpan(gridColumns) },
                                    key = "empty_library",
                                    contentType = "empty_library"
                                ) {
                                    KuroSurfaceCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 16.dp),
                                        contentPadding = PaddingValues(8.dp)
                                    ) {
                                        KuroEmptyState(
                                            title = "Your Cinema Shelf Awaits",
                                            body = "Add manual entries, local files, folders, magnet links, or stream from Cloudflare R2 & S3. Hold any card anytime for bulk edit, batch rename, or removal.",
                                            lottie = KuroLottieVisual.EMPTY_STATE,
                                            fallbackIcon = Icons.Rounded.Movie,
                                            actions = {
                                                Button(onClick = { showManualEntryDialog = true }) {
                                                    Icon(Icons.Rounded.NoteAdd, null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Manual Entry")
                                                }
                                                OutlinedButton(
                                                    onClick = { localFilePicker.launch(arrayOf("video/*", "audio/*")) }
                                                ) {
                                                    Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Local File")
                                                }
                                            }
                                        )
                                    }
                                }
                            } else {
                                items(
                                    items = seriesList,
                                    key = { it.seriesKey },
                                    contentType = { if (prefs.libraryViewMode == LibraryViewMode.LIST) "series_row" else "series_poster" }
                                ) { series ->
                                    val isSelected = series.seriesKey in selectedSeriesKeys
                                    val toggleSelect = {
                                        selectedSeriesKeys = if (isSelected) {
                                            selectedSeriesKeys - series.seriesKey
                                        } else {
                                            selectedSeriesKeys + series.seriesKey
                                        }
                                    }
                                    if (prefs.libraryViewMode == LibraryViewMode.LIST) {
                                        SeriesListRowCard(
                                            series = series,
                                            selected = isSelected,
                                            inSelectionMode = inSelectionMode,
                                            onOpenDetail = {
                                                if (inSelectionMode) toggleSelect() else onOpenSeriesDetail(series.seriesKey)
                                            },
                                            onLongClick = toggleSelect,
                                            onQuickPlay = {
                                                if (inSelectionMode) {
                                                    toggleSelect()
                                                } else {
                                                    viewModel.playLibraryItem(series.resumeEpisode)
                                                    onOpenPlayer()
                                                }
                                            }
                                        )
                                    } else {
                                        SeriesPosterCard(
                                            series = series,
                                            compact = prefs.libraryViewMode == LibraryViewMode.GRID_3,
                                            selected = isSelected,
                                            inSelectionMode = inSelectionMode,
                                            onOpenDetail = {
                                                if (inSelectionMode) toggleSelect() else onOpenSeriesDetail(series.seriesKey)
                                            },
                                            onLongClick = toggleSelect,
                                            onQuickPlay = {
                                                if (inSelectionMode) {
                                                    toggleSelect()
                                                } else {
                                                    viewModel.playLibraryItem(series.resumeEpisode)
                                                    onOpenPlayer()
                                                }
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

        // Contextual Bottom Action Dock (replaces Bottom Navigation Bar while holding/selecting Library entries!)
        AnimatedVisibility(
            visible = inSelectionMode,
            enter = slideInVertically(KuroMotion.enterTween()) { it } + fadeIn(KuroMotion.enterTween()),
            exit = slideOutVertically(KuroMotion.exitTween()) { it } + fadeOut(KuroMotion.exitTween()),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            val scheme = MaterialTheme.colorScheme
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = scheme.surfaceContainerHighest,
                shadowElevation = 12.dp,
                border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.28f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_contextual_bottom_dock")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectedSeriesGroups.size == 1) {
                        val sole = selectedSeriesGroups.first()
                        LibraryContextActionButton(
                            icon = Icons.Rounded.Edit,
                            label = "Edit Entry",
                            tag = "ctx_action_edit",
                            onClick = {
                                if (sole.episodes.size == 1) {
                                    editingSingleItem = sole.episodes.first()
                                } else {
                                    editingSeriesGroup = sole
                                }
                                selectedSeriesKeys = emptySet()
                            }
                        )
                    }
                    LibraryContextActionButton(
                        icon = Icons.Rounded.AutoFixHigh,
                        label = "Rename",
                        tag = "ctx_action_batch_rename",
                        onClick = {
                            batchRenameItems = selectedAllEpisodes
                            selectedSeriesKeys = emptySet()
                        }
                    )
                    LibraryContextActionButton(
                        icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                        label = "Category",
                        tag = "ctx_action_move_category",
                        onClick = { showMoveCategoryDialog = true }
                    )
                    LibraryContextActionButton(
                        icon = Icons.Rounded.DoneAll,
                        label = "Watched",
                        tag = "ctx_action_toggle_watched",
                        onClick = {
                            val allWatched = selectedAllEpisodes.all { it.isCompleted }
                            viewModel.setItemsWatched(selectedAllEpisodes, !allWatched)
                            selectedSeriesKeys = emptySet()
                        }
                    )
                    LibraryContextActionButton(
                        icon = Icons.Rounded.Transform,
                        label = "Transcode",
                        tag = "ctx_action_pretranscode",
                        onClick = {
                            pendingPreTranscodeItem = selectedAllEpisodes.firstOrNull { it.sourceUrl.isNotBlank() }
                                ?: selectedAllEpisodes.firstOrNull()
                            selectedSeriesKeys = emptySet()
                        }
                    )
                    LibraryContextActionButton(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Remove",
                        destructive = true,
                        tag = "ctx_action_remove",
                        onClick = {
                            removalTargets = selectedAllEpisodes
                            selectedSeriesKeys = emptySet()
                        }
                    )
                }
            }
        }

        // Add Media FAB — smoothly hides while Contextual Hold Selection Mode is active
        AnimatedVisibility(
            visible = !inSelectionMode,
            enter = fadeIn(KuroMotion.enterTween()),
            exit = fadeOut(KuroMotion.exitTween()),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = fabBottomPadding)
        ) {
            FloatingActionButton(
                onClick = { showAddMediaDialog = true },
                shape = RoundedCornerShape(18.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_media_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add media")
            }
        }
    }

    // Filter & Sort Compose Unstyled Bottom Sheet
    KuroBottomSheet(
        visible = showFilterSheet,
        onDismiss = { showFilterSheet = false },
        title = "Filter & Sort"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                "Filter Library",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LibraryFilterOption.entries.forEach { opt ->
                    FilterChip(
                        selected = activeFilter == opt,
                        onClick = { activeFilter = opt },
                        label = { Text(opt.label) }
                    )
                }
            }
            Text(
                "Sort Order",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LibrarySortOption.entries.forEach { sort ->
                    FilterChip(
                        selected = prefs.librarySortOption == sort,
                        onClick = { viewModel.setLibrarySortOption(sort) },
                        label = { Text(sort.label) }
                    )
                }
            }
        }
    }

    AddMediaDialog(
        visible = showAddMediaDialog,
        categories = categories,
        defaultCategory = if (selectedCategory == "All" || selectedCategory == TAB_UPDATES) "Watching" else selectedCategory,
        onPickLocalFile = {
            showAddMediaDialog = false
            localFilePicker.launch(arrayOf("video/*", "audio/*"))
        },
        onPickLocalFolder = {
            showAddMediaDialog = false
            localFolderPicker.launch(null)
        },
        onManualEntry = {
            showAddMediaDialog = false
            showManualEntryDialog = true
        },
        onDismiss = { showAddMediaDialog = false },
        onAdd = { title, url, sourceType, mediaKind, category ->
            if (url.trim().startsWith("magnet:", ignoreCase = true)) {
                viewModel.playOrAddMagnetStream(
                    magnetUri = url.trim(),
                    category = category,
                    playImmediately = true,
                    onReadyToPlay = onOpenPlayer
                )
            } else {
                viewModel.addMediaItem(title, url, sourceType, mediaKind, category)
            }
            showAddMediaDialog = false
        }
    )

    // Manual Entry Dialog (no file or folder required)
    if (showManualEntryDialog) {
        val defaultCat = if (selectedCategory == "All" || selectedCategory == TAB_UPDATES) "Watching" else selectedCategory
        LibraryItemEditorDialog(
            existingItem = null,
            categories = categories,
            defaultCategory = defaultCat,
            onDismiss = { showManualEntryDialog = false },
            onSaveNew = { title, rawFn, srcUrl, epNum, cat, grp, res, cover, banner, syn, genres, kind, watched ->
                viewModel.addManualLibraryEntry(
                    title = title,
                    rawFilename = rawFn,
                    sourceUrl = srcUrl,
                    episodeNumber = epNum,
                    category = cat,
                    releaseGroup = grp,
                    resolution = res,
                    coverUrl = cover,
                    bannerUrl = banner,
                    synopsis = syn,
                    genres = genres,
                    mediaKind = kind,
                    watched = watched
                )
            }
        )
    }

    // Complete Single-Item Editor Dialog
    editingSingleItem?.let { item ->
        LibraryItemEditorDialog(
            existingItem = item,
            categories = categories,
            onDismiss = { editingSingleItem = null },
            onSaveExisting = { updated -> viewModel.updateLibraryItemFull(updated) }
        )
    }

    // Complete Series Metadata Editor Dialog
    editingSeriesGroup?.let { group ->
        SeriesMetadataEditorDialog(
            episodes = group.episodes,
            categories = categories,
            onDismiss = { editingSeriesGroup = null },
            onSave = { newTitle, newCat, newCover, newBanner, newSyn, newGenres, newGroup ->
                viewModel.updateSeriesMetadata(
                    episodes = group.episodes,
                    newTitle = newTitle,
                    newCategory = newCat,
                    newCoverUrl = newCover,
                    newBannerUrl = newBanner,
                    newSynopsis = newSyn,
                    newGenres = newGenres,
                    newReleaseGroup = newGroup
                )
            }
        )
    }

    // Custom Batch Renamer Dialog
    batchRenameItems?.let { items ->
        BatchRenamerDialog(
            items = items,
            onDismiss = { batchRenameItems = null },
            onApply = { previews, renameFiles ->
                viewModel.applyBatchRename(previews, renameFiles)
            }
        )
    }

    // Multi-Option Removal Dialog (Library Only / Library + Vault / Library + Source File)
    removalTargets?.let { targets ->
        MediaRemovalOptionsDialog(
            targetCount = targets.size,
            targetLabel = if (targets.size == 1) targets.first().title else "${targets.size} library entries",
            hasSourceFiles = targets.any { it.sourceUrl.isNotBlank() },
            onDismiss = { removalTargets = null },
            onConfirm = { scope ->
                viewModel.removeLibraryItems(targets, scope)
                removalTargets = null
            }
        )
    }

    // Batch Move Category Dialog
    KuroDialog(
        visible = showMoveCategoryDialog,
        onDismissRequest = { showMoveCategoryDialog = false },
        title = "Move ${selectedSeriesGroups.size} Selected to Category",
        subtitle = "Choose a library category shelf.",
        dismissAction = {
            TextButton(onClick = { showMoveCategoryDialog = false }) { Text("Cancel") }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.forEach { cat ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.updateSeriesCategory(selectedAllEpisodes, cat)
                            showMoveCategoryDialog = false
                            selectedSeriesKeys = emptySet()
                        }
                ) {
                    Text(
                        text = cat,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }

    // Pre-Transcode Dialog (including 1080p H.264 & 1080p HEVC!)
    val transcodeTarget = pendingPreTranscodeItem
    KuroDialog(
        visible = transcodeTarget != null,
        onDismissRequest = { pendingPreTranscodeItem = null },
        title = "Pre-Transcode Before Playing",
        subtitle = "Hardware-encode ${transcodeTarget?.title.orEmpty()} with Media3 Transformer.",
        confirmAction = {
            Button(
                onClick = {
                    val item = transcodeTarget ?: return@Button
                    pendingPreTranscodeItem = null
                    viewModel.startPreTranscodeForItem(
                        item = item,
                        profile = chosenTranscodeProfile,
                        autoPlayWhenDone = false
                    )
                }
            ) { Text("Start Pre-Transcode") }
        },
        dismissAction = {
            TextButton(onClick = { pendingPreTranscodeItem = null }) { Text("Cancel") }
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                TranscodeProfile.H264_1080P_8MBPS,
                TranscodeProfile.HEVC_1080P_5MBPS,
                TranscodeProfile.H264_720P_4MBPS,
                TranscodeProfile.HEVC_720P_3MBPS,
                TranscodeProfile.H264_480P_2MBPS
            ).forEach { profile ->
                FilterChip(
                    selected = chosenTranscodeProfile == profile,
                    onClick = { chosenTranscodeProfile = profile },
                    label = { Text(profile.label) }
                )
            }
        }
    }

    // Category Hold Menu
    holdCategoryTarget?.let { cat ->
        val catSeries = remember(allItems, cat) {
            LibrarySeriesOrganizer.groupIntoSeries(allItems, selectedCategory = cat)
        }
        val catEpisodes = remember(catSeries) { catSeries.flatMap { it.episodes } }
        val isCustom = cat != "All" && cat !in KuroViewModel.DEFAULT_CATEGORIES
        KuroHoldContextMenuDialog(
            title = cat,
            subtitle = "${catSeries.size} series • ${catEpisodes.size} entries",
            onDismiss = { holdCategoryTarget = null },
            actions = buildList {
                if (catSeries.isNotEmpty()) {
                    add(
                        HoldMenuAction(
                            id = "cat_select_all",
                            label = "Select All in \"$cat\"",
                            subtitle = "Open contextual edit & batch toolbar",
                            icon = Icons.Rounded.SelectAll,
                            onClick = {
                                selectedCategory = cat
                                selectedSeriesKeys = catSeries.map { it.seriesKey }.toSet()
                            }
                        )
                    )
                    add(
                        HoldMenuAction(
                            id = "cat_batch_rename",
                            label = "Batch Rename Category",
                            subtitle = "Rename ${catEpisodes.size} entries with templates or regex",
                            icon = Icons.Rounded.AutoFixHigh,
                            onClick = { batchRenameItems = catEpisodes }
                        )
                    )
                }
                if (isCustom) {
                    add(
                        HoldMenuAction(
                            id = "cat_delete",
                            label = "Delete Custom Category",
                            subtitle = "Removes shelf label (keeps your media)",
                            icon = Icons.Rounded.DeleteOutline,
                            destructive = true,
                            onClick = {
                                if (selectedCategory == cat) selectedCategory = "All"
                                viewModel.deleteCustomCategory(cat)
                            }
                        )
                    )
                }
            }
        )
    }

    // Continue Watching Hold Menu
    holdContinueWatchingItem?.let { item ->
        KuroHoldContextMenuDialog(
            title = item.title,
            subtitle = item.rawFilename.ifBlank { "Continue Watching" },
            onDismiss = { holdContinueWatchingItem = null },
            actions = listOf(
                HoldMenuAction(
                    id = "cw_play",
                    label = "Resume Playback",
                    subtitle = "Continue from ${formatTimeCompact(item.lastPositionMs)}",
                    icon = Icons.Rounded.PlayArrow,
                    onClick = {
                        viewModel.playLibraryItem(item)
                        onOpenPlayer()
                    }
                ),
                HoldMenuAction(
                    id = "cw_edit",
                    label = "Edit Entry Metadata",
                    subtitle = "Change title, episode #, poster, URL or synopsis",
                    icon = Icons.Rounded.Edit,
                    onClick = { editingSingleItem = item }
                ),
                HoldMenuAction(
                    id = "cw_watched",
                    label = "Mark as Completed",
                    subtitle = "Clears from Continue Watching rail",
                    icon = Icons.Rounded.CheckCircle,
                    onClick = { viewModel.setItemsWatched(listOf(item), true) }
                ),
                HoldMenuAction(
                    id = "cw_pretranscode",
                    label = "Pre-Transcode",
                    subtitle = "Hardware-encode 1080p / 720p before watching",
                    icon = Icons.Rounded.Transform,
                    onClick = { pendingPreTranscodeItem = item }
                ),
                HoldMenuAction(
                    id = "cw_remove",
                    label = "Remove Entry…",
                    subtitle = "Library only, Vault cache, or Delete source",
                    icon = Icons.Rounded.DeleteOutline,
                    destructive = true,
                    onClick = { removalTargets = listOf(item) }
                )
            )
        )
    }

    // Direct Torrent / Magnet Streaming Dialog
    var magnetInput by remember(showMagnetDialog) { mutableStateOf("") }
    KuroDialog(
        visible = showMagnetDialog,
        onDismissRequest = { showMagnetDialog = false },
        title = "Direct Torrent / Magnet Stream",
        subtitle = "Paste a magnet:?xt=urn:btih:... link. Kuro automatically starts its local HTTP streaming server and connects to trackers/WebSeeds.",
        confirmAction = {
            Button(
                enabled = magnetInput.trim().startsWith("magnet:", ignoreCase = true),
                onClick = {
                    val cat = if (selectedCategory == "All" || selectedCategory == TAB_UPDATES) "Watching" else selectedCategory
                    viewModel.playOrAddMagnetStream(
                        magnetUri = magnetInput.trim(),
                        category = cat,
                        playImmediately = true,
                        onReadyToPlay = onOpenPlayer
                    )
                    showMagnetDialog = false
                },
                modifier = Modifier.testTag("confirm_magnet_stream_button")
            ) { Text("Start Server & Stream") }
        },
        dismissAction = {
            TextButton(onClick = { showMagnetDialog = false }) { Text("Cancel") }
        }
    ) {
        OutlinedTextField(
            value = magnetInput,
            onValueChange = { magnetInput = it },
            label = { Text("Magnet URI") },
            placeholder = { Text("magnet:?xt=urn:btih:...&dn=Episode.mkv&ws=https://...") },
            maxLines = 3,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("magnet_uri_input")
        )
    }

    KuroConfirmDialog(
        visible = confirmStopTorrent,
        title = "Stop Torrent Server?",
        message = "This will close the local HTTP streaming server on port ${torrentState.port} and disconnect active torrent playback.",
        confirmLabel = "Stop Server",
        destructive = true,
        onConfirm = {
            confirmStopTorrent = false
            viewModel.stopTorrentServer()
        },
        onDismiss = { confirmStopTorrent = false }
    )

    KuroConfirmDialog(
        visible = confirmCancelTranscode,
        title = "Cancel Pre-Transcode?",
        message = "Stop encoding ${transcodeState.title}? Progress (${transcodeState.progressPercent}%) will be discarded.",
        confirmLabel = "Cancel Encode",
        destructive = true,
        onConfirm = {
            confirmCancelTranscode = false
            viewModel.cancelPreTranscode()
        },
        onDismiss = { confirmCancelTranscode = false }
    )

    var catName by remember(showAddCategoryDialog) { mutableStateOf("") }
    KuroDialog(
        visible = showAddCategoryDialog,
        onDismissRequest = { showAddCategoryDialog = false },
        title = "New Category",
        subtitle = "Group anime, films, or seasonal collections.",
        confirmAction = {
            Button(
                enabled = catName.isNotBlank(),
                onClick = {
                    viewModel.addCustomCategory(catName)
                    showAddCategoryDialog = false
                }
            ) { Text("Create") }
        },
        dismissAction = {
            TextButton(onClick = { showAddCategoryDialog = false }) { Text("Cancel") }
        }
    ) {
        OutlinedTextField(
            value = catName,
            onValueChange = { catName = it },
            label = { Text("Category Name (e.g. Spring 2026)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun LibraryQuickChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = scheme.surfaceContainerLow,
        modifier = Modifier
            .kuroBounceClick(pressedScale = 0.94f, onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = label, tint = scheme.primary, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurface,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun CloudUpdatesFeedList(
    updates: List<CloudUpdateItem>,
    isScanning: Boolean,
    bottomPadding: Dp,
    onScanNow: () -> Unit,
    onImportAndPlay: (CloudUpdateItem) -> Unit,
    onImportOnly: (CloudUpdateItem) -> Unit,
    onDismissUpdate: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("cloud_updates_feed_list")
    ) {
        item(key = "updates_header_card", contentType = "updates_header") {
            KuroSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Cloud Bucket Auto-Indexer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Recursively discovers new uploads across your R2, S3, Spaces, B2 & MinIO buckets.",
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

        if (isScanning && updates.isEmpty()) {
            items(3, key = { "shimmer_$it" }, contentType = { "shimmer" }) {
                KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KuroShimmerBox(modifier = Modifier.size(width = 58.dp, height = 20.dp), shape = CircleShape)
                            KuroShimmerBox(modifier = Modifier.size(width = 48.dp, height = 20.dp), shape = CircleShape)
                        }
                        KuroShimmerBox(modifier = Modifier.fillMaxWidth(0.72f).height(18.dp))
                        KuroShimmerBox(modifier = Modifier.fillMaxWidth(0.48f).height(13.dp))
                    }
                }
            }
        } else if (updates.isEmpty()) {
            item(key = "updates_empty", contentType = "updates_empty") {
                KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(8.dp)) {
                    KuroEmptyState(
                        title = "No New Cloud Uploads",
                        body = "Add an S3 or R2 storage profile in Studio, then tap Scan or pull down to index fresh episodes automatically.",
                        lottie = KuroLottieVisual.SCAN_RADAR,
                        fallbackIcon = Icons.Rounded.CloudDownload
                    )
                }
            }
        } else {
            items(updates, key = { it.id }, contentType = { "update_item" }) { update ->
                KuroSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    onClick = { onImportAndPlay(update) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                KuroBadge(text = update.providerBadge)
                                if (update.episodeNumber > 0) {
                                    KuroBadge(text = "EP ${update.episodeNumber}")
                                }
                                if (update.resolution.isNotBlank()) {
                                    KuroBadge(
                                        text = update.resolution,
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (update.importedToLibrary) {
                                    KuroBadge(
                                        text = "IN LIBRARY",
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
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
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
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
private fun LibraryContextActionButton(
    icon: ImageVector,
    label: String,
    tag: String,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (destructive) scheme.error else scheme.primary
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .kuroBounceClick(pressedScale = 0.92f, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
            .testTag(tag)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (destructive) scheme.error else scheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun SeriesPosterCard(
    series: SeriesGroup,
    compact: Boolean,
    selected: Boolean,
    inSelectionMode: Boolean,
    onOpenDetail: () -> Unit,
    onLongClick: () -> Unit,
    onQuickPlay: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val imageRequest = remember(series.coverUrl) {
        if (series.coverUrl.isNotBlank()) {
            ImageRequest.Builder(context)
                .data(series.coverUrl)
                .size(Size(420, 630))
                .crossfade(true)
                .build()
        } else null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .kuroCombinedBounceClick(
                pressedScale = 0.962f,
                onClick = onOpenDetail,
                onLongClick = onLongClick
            )
            .clip(RoundedCornerShape(18.dp))
            .then(
                if (selected) Modifier.border(2.5.dp, scheme.primary, RoundedCornerShape(18.dp)) else Modifier
            )
            .background(scheme.surfaceContainerLow)
            .testTag("series_card_${series.seriesKey.take(16)}")
    ) {
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = series.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Editorial typographic fallback art
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                scheme.surfaceContainerHigh,
                                scheme.primaryContainer.copy(alpha = 0.42f),
                                scheme.surfaceContainerLow
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                val initials = series.title
                    .split(" ", ".", "_", "-")
                    .filter { it.isNotBlank() }
                    .take(2)
                    .joinToString("") { it.first().uppercase() }
                    .ifBlank { "K" }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = scheme.primary.copy(alpha = 0.14f),
                        modifier = Modifier.size(if (compact) 42.dp else 54.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = initials,
                                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                                color = scheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Smooth bottom readability gradient
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.50f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.88f)
                    )
                )
        )

        // Top-Left Selection Check OR Unwatched Count Pill
        if (selected || inSelectionMode) {
            Surface(
                shape = CircleShape,
                color = if (selected) scheme.primary else Color.Black.copy(alpha = 0.62f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .size(26.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = if (selected) "Selected" else "Not selected",
                        tint = if (selected) scheme.onPrimary else Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else if (series.unwatchedCount > 0) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = scheme.primary,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            ) {
                Text(
                    text = "${series.unwatchedCount}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }

        // Top-Right Quiet Borderless Source Badge
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color.Black.copy(alpha = 0.64f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
        ) {
            Text(
                text = series.sourceType.badge,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }

        // Bottom Title + One-Tap Quick-Resume Play Pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 10.dp, vertical = 10.dp),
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
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp)
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = scheme.primary,
                modifier = Modifier
                    .size(if (compact) 30.dp else 36.dp)
                    .clickable(onClick = onQuickPlay)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "Quick resume ${series.title}",
                        tint = scheme.onPrimary,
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
    selected: Boolean,
    inSelectionMode: Boolean,
    onOpenDetail: () -> Unit,
    onLongClick: () -> Unit,
    onQuickPlay: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    KuroSurfaceCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) Modifier.border(2.dp, scheme.primary, RoundedCornerShape(20.dp)) else Modifier
            ),
        containerColor = if (selected) scheme.primaryContainer.copy(alpha = 0.36f) else scheme.surfaceContainerLow,
        contentPadding = PaddingValues(12.dp),
        onClick = onOpenDetail,
        onLongClick = onLongClick
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (inSelectionMode) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = if (selected) "Selected" else "Unselected",
                    tint = if (selected) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.size(22.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(width = 54.dp, height = 76.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                if (series.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(series.coverUrl)
                            .size(Size(180, 260))
                            .crossfade(true)
                            .build(),
                        contentDescription = series.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Rounded.Movie, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    series.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${series.totalEpisodes} ep • ${series.unwatchedCount} unwatched • ${series.sourceType.badge}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onQuickPlay)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "Resume",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    item: LibraryItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    KuroSurfaceCard(
        modifier = Modifier
            .width(244.dp)
            .height(92.dp),
        shape = RoundedCornerShape(18.dp),
        containerColor = scheme.surfaceContainerLow,
        contentPadding = PaddingValues(10.dp),
        onClick = onClick,
        onLongClick = onLongClick
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Left thumbnail box
            Box(
                modifier = Modifier
                    .width(54.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(scheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                if (item.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(item.coverUrl)
                            .size(Size(180, 240))
                            .crossfade(true)
                            .build(),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Right structured text hierarchy — zero overlap possible
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = "${formatTimeCompact(item.lastPositionMs)} / ${formatTimeCompact(item.durationMs)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    LinearProgressIndicator(
                        progress = { item.progressFraction.coerceIn(0f, 1f) },
                        color = scheme.primary,
                        trackColor = scheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun AddMediaDialog(
    visible: Boolean,
    categories: List<String>,
    defaultCategory: String,
    onPickLocalFile: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onManualEntry: () -> Unit,
    onDismiss: () -> Unit,
    onAdd: (title: String, url: String, sourceType: MediaSourceType, mediaKind: MediaKind, category: String) -> Unit
) {
    var title by remember(visible) { mutableStateOf("") }
    var url by remember(visible) { mutableStateOf("") }
    var sourceType by remember(visible) { mutableStateOf(MediaSourceType.CLOUDFLARE_R2) }
    var category by remember(visible, defaultCategory) { mutableStateOf(defaultCategory) }

    KuroDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = "Add Media",
        subtitle = "Create a manual entry (no file required), or import a folder, file, cloud URL, or magnet:? link.",
        confirmAction = {
            Button(
                enabled = url.isNotBlank(),
                onClick = { onAdd(title, url, sourceType, MediaKind.VIDEO, category) },
                modifier = Modifier.testTag("confirm_add_media_button")
            ) { Text(if (url.trim().startsWith("magnet:", true)) "Stream Magnet" else "Add") }
        },
        dismissAction = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    ) {
        OutlinedButton(
            onClick = onManualEntry,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("add_media_manual_entry_button")
        ) {
            Icon(Icons.Rounded.NoteAdd, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Manual Entry (No File / Folder Needed)")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onPickLocalFolder,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Import Folder")
            }
            OutlinedButton(
                onClick = onPickLocalFile,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.VideoFile, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Single File")
            }
        }
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Filename or Title (auto-matches AniList)") },
            placeholder = { Text("[SubsPlease] Frieren - 01 (1080p).mkv") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("add_media_title_input")
        )
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Stream URL (R2, S3, DO, B2, HTTP, Magnet)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("add_media_url_input")
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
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
                FilterChip(
                    selected = sourceType == st,
                    onClick = { sourceType = st },
                    label = { Text(st.badge) }
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { category = cat },
                    label = { Text(cat) }
                )
            }
        }
    }
}
