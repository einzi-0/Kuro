package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.example.data.library.LibrarySeriesOrganizer
import com.example.data.model.LibraryItem
import com.example.data.model.TranscodeProfile
import com.example.ui.components.BatchRenamerDialog
import com.example.ui.components.HoldMenuAction
import com.example.ui.components.KuroBadge
import com.example.ui.components.KuroDialog
import com.example.ui.components.KuroHoldContextMenuDialog
import com.example.ui.components.KuroSurfaceCard
import com.example.ui.components.LibraryItemEditorDialog
import com.example.ui.components.MediaRemovalOptionsDialog
import com.example.ui.components.SeriesMetadataEditorDialog
import com.example.ui.components.formatTimeCompact
import com.example.ui.components.kuroBounceClick
import com.example.ui.theme.KuroMotion
import com.example.viewmodel.KuroViewModel

/**
 * Editorial Tonal Cinema Series Detail Screen:
 * - Atmospheric tinted poster backdrop gradient behind 2:3 poster hero
 * - Borderless 4-action utility bar
 * - Smooth spring-expanded synopsis & quiet genre pills
 * - Bidirectional swipe episode rows (right: watched, left: KRV2 Vault)
 * - Compose Unstyled [KuroDialog] for category assignment
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SeriesDetailScreen(
    seriesKey: String,
    viewModel: KuroViewModel,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onStartWatchParty: (LibraryItem) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val allItems by viewModel.libraryItems.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val vaultItems by viewModel.vaultItems.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()

    val allSeries = remember(allItems) { LibrarySeriesOrganizer.groupIntoSeries(allItems) }
    val series = remember(allSeries, seriesKey) { allSeries.firstOrNull { it.seriesKey == seriesKey } }

    if (series == null) {
        BackHandler { onBack() }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Series no longer in library", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onBack) { Text("Back to Library") }
            }
        }
        return
    }

    var sortDescending by remember { mutableStateOf(true) }
    var hideWatched by remember { mutableStateOf(false) }
    var synopsisExpanded by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var showEditSeriesDialog by remember { mutableStateOf(false) }
    var showAddEpisodeChoices by remember { mutableStateOf(false) }
    var showManualEpisodeEditor by remember { mutableStateOf(false) }
    var editingEpisode by remember { mutableStateOf<LibraryItem?>(null) }
    var batchRenameTargets by remember { mutableStateOf<List<LibraryItem>?>(null) }
    var removalTargets by remember { mutableStateOf<List<LibraryItem>?>(null) }
    var selectedEpisodeIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingPreTranscodeEpisode by remember { mutableStateOf<LibraryItem?>(null) }
    var chosenTranscodeProfile by remember(prefs.preTranscodeTargetProfile) {
        mutableStateOf(prefs.preTranscodeTargetProfile)
    }

    val inSelectionMode = selectedEpisodeIds.isNotEmpty()
    BackHandler {
        if (inSelectionMode) selectedEpisodeIds = emptySet() else onBack()
    }

    val localEpisodeFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.addLocalFileToLibrary(uri = uri, category = series.category)
        }
    }

    val displayedEpisodes = remember(series.episodes, sortDescending, hideWatched) {
        val filtered = if (hideWatched) series.episodes.filterNot { it.isCompleted } else series.episodes
        if (sortDescending) filtered.reversed() else filtered
    }
    val selectedEpisodes = remember(series.episodes, selectedEpisodeIds) {
        series.episodes.filter { it.id in selectedEpisodeIds }
    }
    val nextEpisodeNum = remember(series.episodes) {
        (series.episodes.maxOfOrNull { it.episodeNumber } ?: 0) + 1
    }

    val vaultIds = remember(vaultItems) {
        vaultItems.filter { it.downloadState == "ENCRYPTED" }.map { it.itemId }.toSet()
    }

    val relatedSeries = remember(allSeries, series) {
        allSeries.filter { other ->
            other.seriesKey != series.seriesKey &&
                (series.genres.isEmpty() || other.genres.any { it in series.genres })
        }.take(6)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("series_detail_root")
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 116.dp)
        ) {
            // Atmospheric Hero Banner + Top Action Bar + 2:3 Poster
            item(key = "hero_banner", contentType = "hero") {
                Box(modifier = Modifier.fillMaxWidth()) {
                    // Subtle atmospheric cover backdrop (no heavy blur)
                    if (series.coverUrl.isNotBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(series.coverUrl)
                                .size(Size(600, 400))
                                .crossfade(true)
                                .build(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.22f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(290.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(290.dp)
                            .background(
                                Brush.verticalGradient(
                                    0f to scheme.background.copy(alpha = 0.25f),
                                    0.65f to scheme.background.copy(alpha = 0.85f),
                                    1f to scheme.background
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                    ) {
                        AnimatedContent(
                            targetState = inSelectionMode,
                            transitionSpec = {
                                fadeIn(KuroMotion.enterTween()) togetherWith fadeOut(KuroMotion.exitTween())
                            },
                            label = "series_top_bar_mode"
                        ) { selecting ->
                            if (selecting) {
                                Surface(
                                    color = scheme.primaryContainer,
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .testTag("series_contextual_top_bar")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(onClick = { selectedEpisodeIds = emptySet() }) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Clear selection", tint = scheme.onPrimaryContainer)
                                            }
                                            Text(
                                                text = "${selectedEpisodes.size} selected",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = scheme.onPrimaryContainer
                                            )
                                        }
                                        IconButton(onClick = {
                                            selectedEpisodeIds = if (selectedEpisodeIds.size == displayedEpisodes.size) {
                                                emptySet()
                                            } else {
                                                displayedEpisodes.map { it.id }.toSet()
                                            }
                                        }) {
                                            Icon(Icons.Rounded.SelectAll, contentDescription = "Select all episodes", tint = scheme.onPrimaryContainer)
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    IconButton(onClick = onBack, modifier = Modifier.testTag("series_back_button")) {
                                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { showEditSeriesDialog = true },
                                            modifier = Modifier.testTag("series_edit_button")
                                        ) {
                                            Icon(Icons.Rounded.Edit, contentDescription = "Edit series")
                                        }
                                        IconButton(
                                            onClick = { batchRenameTargets = series.episodes },
                                            modifier = Modifier.testTag("series_batch_rename_button")
                                        ) {
                                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Batch rename episodes")
                                        }
                                        IconButton(onClick = { sortDescending = !sortDescending }) {
                                            Icon(Icons.Rounded.SwapVert, contentDescription = "Toggle episode order")
                                        }
                                        IconButton(onClick = { hideWatched = !hideWatched }) {
                                            Icon(
                                                Icons.Rounded.VisibilityOff,
                                                contentDescription = "Hide watched episodes",
                                                tint = if (hideWatched) scheme.primary else scheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(120.dp)
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(scheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center
                            ) {
                                if (series.coverUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(series.coverUrl)
                                            .size(Size(360, 540))
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = series.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        Icons.Rounded.Movie,
                                        contentDescription = null,
                                        tint = scheme.primary,
                                        modifier = Modifier.size(40.dp)
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = series.title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${series.studioOrGroup} • ${series.sourceType.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    KuroBadge(text = series.category)
                                    KuroBadge(
                                        text = "${series.watchedCount}/${series.totalEpisodes} watched",
                                        containerColor = scheme.surfaceContainerHigh,
                                        contentColor = scheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quiet Tonal Utility Strip (Add Episode, Edit, Batch Rename, Category, Watch Party, Sync Info, Vault, Transcode)
            item(key = "quick_actions", contentType = "quick_actions") {
                KuroSurfaceCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(20.dp),
                    containerColor = scheme.surfaceContainerLow,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SeriesQuickAction(
                            icon = Icons.Rounded.Add,
                            label = "Add Ep",
                            onClick = { showAddEpisodeChoices = true }
                        )
                        SeriesQuickAction(
                            icon = Icons.Rounded.Edit,
                            label = "Edit Series",
                            onClick = { showEditSeriesDialog = true }
                        )
                        SeriesQuickAction(
                            icon = Icons.Rounded.AutoFixHigh,
                            label = "Rename",
                            onClick = { batchRenameTargets = series.episodes }
                        )
                        SeriesQuickAction(
                            icon = Icons.Rounded.Folder,
                            label = series.category,
                            onClick = { showCategoryDialog = true }
                        )
                        SeriesQuickAction(
                            icon = Icons.Rounded.Groups,
                            label = "Party",
                            onClick = { onStartWatchParty(series.resumeEpisode) }
                        )
                        SeriesQuickAction(
                            icon = Icons.Rounded.Refresh,
                            label = "Sync Info",
                            onClick = { viewModel.refreshSeriesMetadata(series.episodes) }
                        )
                        SeriesQuickAction(
                            icon = Icons.Rounded.DownloadForOffline,
                            label = "Vault Next",
                            onClick = { viewModel.downloadToVault(series.resumeEpisode) }
                        )
                        SeriesQuickAction(
                            icon = Icons.Rounded.Transform,
                            label = "Transcode",
                            onClick = { pendingPreTranscodeEpisode = series.resumeEpisode }
                        )
                    }
                }
            }

            // Expandable Synopsis & Quiet Tonal Genre Pills
            if (series.synopsis.isNotBlank() || series.genres.isNotEmpty()) {
                item(key = "synopsis", contentType = "synopsis") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                            .animateContentSize(animationSpec = KuroMotion.spatialSpring()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (series.synopsis.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { synopsisExpanded = !synopsisExpanded }
                                    .padding(vertical = 2.dp)
                            ) {
                                Text(
                                    text = series.synopsis,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = if (synopsisExpanded) 24 else 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (synopsisExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = "Toggle synopsis",
                                        tint = scheme.primary
                                    )
                                }
                            }
                        }
                        if (series.genres.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                series.genres.forEach { genre ->
                                    KuroBadge(
                                        text = genre,
                                        containerColor = scheme.surfaceContainerLow,
                                        contentColor = scheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Related / Recommendations Rail
            if (relatedSeries.isNotEmpty()) {
                item(key = "related_rail", contentType = "related_rail") {
                    Column(modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)) {
                        Text(
                            "More in Your Library",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            relatedSeries.forEach { rel ->
                                KuroSurfaceCard(
                                    modifier = Modifier.width(142.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(12.dp),
                                    onClick = {
                                        viewModel.playLibraryItem(rel.resumeEpisode)
                                        onOpenPlayer()
                                    }
                                ) {
                                    Text(
                                        rel.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        "${rel.totalEpisodes} ep • ${rel.sourceType.badge}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Episodes Section Header
            item(key = "episodes_header", contentType = "episodes_header") {
                HorizontalDivider(
                    color = scheme.outlineVariant.copy(alpha = 0.35f),
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${displayedEpisodes.size} episodes",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Hold to select/edit • Swipe → watched • Swipe ← Vault",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = { showAddEpisodeChoices = true },
                        modifier = Modifier.testTag("series_add_episode_button")
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Ep")
                    }
                }
            }

            // Borderless Full-Width Swipeable & Hold-Selectable Episode Rows
            items(displayedEpisodes, key = { it.id }, contentType = { "episode_row" }) { episode ->
                val isVaulted = episode.id in vaultIds
                val isSelected = episode.id in selectedEpisodeIds
                val epLabel = if (episode.episodeNumber > 0) {
                    "Episode ${episode.episodeNumber}"
                } else {
                    episode.rawFilename.ifBlank { episode.title }
                }
                val metaLine = buildString {
                    if (episode.resolution.isNotBlank()) append("${episode.resolution} • ")
                    if (episode.durationMs > 0L) {
                        append("${formatTimeCompact(episode.lastPositionMs)} / ${formatTimeCompact(episode.durationMs)}")
                    } else if (episode.sourceUrl.isBlank()) {
                        append("Manual entry (no file yet)")
                    } else {
                        append(episode.sourceType)
                    }
                    if (isVaulted) append(" • Vaulted")
                }

                val dismissState = rememberSwipeToDismissBoxState(
                    confirmValueChange = { value ->
                        if (inSelectionMode) return@rememberSwipeToDismissBoxState false
                        when (value) {
                            SwipeToDismissBoxValue.StartToEnd -> {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.toggleEpisodeWatched(episode)
                                false
                            }
                            SwipeToDismissBoxValue.EndToStart -> {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.downloadToVault(episode)
                                false
                            }
                            SwipeToDismissBoxValue.Settled -> false
                        }
                    }
                )

                SwipeToDismissBox(
                    state = dismissState,
                    enableDismissFromStartToEnd = !inSelectionMode,
                    enableDismissFromEndToStart = !inSelectionMode,
                    backgroundContent = {
                        val dir = dismissState.dismissDirection
                        val bgColor by animateColorAsState(
                            targetValue = when (dir) {
                                SwipeToDismissBoxValue.StartToEnd -> scheme.primaryContainer
                                SwipeToDismissBoxValue.EndToStart -> scheme.secondaryContainer
                                SwipeToDismissBoxValue.Settled -> Color.Transparent
                            },
                            animationSpec = KuroMotion.smoothColorTween(),
                            label = "ep_swipe_bg"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(bgColor)
                                .padding(horizontal = 24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = if (dir == SwipeToDismissBoxValue.EndToStart) Arrangement.End else Arrangement.Start
                        ) {
                            if (dir == SwipeToDismissBoxValue.StartToEnd) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = scheme.onPrimaryContainer)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (episode.isCompleted) "Mark Unwatched" else "Mark Watched",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = scheme.onPrimaryContainer
                                )
                            } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                                Text(
                                    "Save to KRV2 Vault",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = scheme.onSecondaryContainer
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(Icons.Rounded.DownloadForOffline, null, tint = scheme.onSecondaryContainer)
                            }
                        }
                    }
                ) {
                    val rowBg by animateColorAsState(
                        targetValue = if (isSelected) scheme.primaryContainer.copy(alpha = 0.32f) else scheme.background,
                        animationSpec = KuroMotion.smoothColorTween(),
                        label = "ep_sel_bg"
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(rowBg)
                            .combinedClickable(
                                onClick = {
                                    if (inSelectionMode) {
                                        selectedEpisodeIds = if (isSelected) {
                                            selectedEpisodeIds - episode.id
                                        } else {
                                            selectedEpisodeIds + episode.id
                                        }
                                    } else if (episode.sourceUrl.isBlank()) {
                                        editingEpisode = episode
                                    } else {
                                        viewModel.playLibraryItem(episode)
                                        onOpenPlayer()
                                    }
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    selectedEpisodeIds = if (isSelected) {
                                        selectedEpisodeIds - episode.id
                                    } else {
                                        selectedEpisodeIds + episode.id
                                    }
                                }
                            )
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    if (inSelectionMode) {
                                        selectedEpisodeIds = if (isSelected) selectedEpisodeIds - episode.id else selectedEpisodeIds + episode.id
                                    } else {
                                        viewModel.toggleEpisodeWatched(episode)
                                    }
                                },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = when {
                                        isSelected -> Icons.Rounded.CheckCircle
                                        episode.isCompleted -> Icons.Rounded.CheckCircle
                                        else -> Icons.Rounded.RadioButtonUnchecked
                                    },
                                    contentDescription = if (inSelectionMode) "Select episode" else "Toggle watched",
                                    tint = if (isSelected || episode.isCompleted) scheme.primary else scheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = epLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (episode.isCompleted && !isSelected) scheme.onSurfaceVariant else scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!inSelectionMode) {
                                IconButton(onClick = { editingEpisode = episode }) {
                                    Icon(
                                        Icons.Rounded.Edit,
                                        contentDescription = "Edit episode",
                                        tint = scheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { pendingPreTranscodeEpisode = episode }) {
                                    Icon(
                                        Icons.Rounded.Transform,
                                        contentDescription = "Pre-transcode before playing",
                                        tint = scheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { removalTargets = listOf(episode) }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove episode",
                                        tint = scheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (episode.progressFraction > 0.02f && !episode.isCompleted) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { episode.progressFraction.coerceIn(0f, 1f) },
                                color = scheme.primary,
                                trackColor = scheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }
                }
            }
        }

        // Contextual Bottom Action Bar when episodes are selected via Hold
        AnimatedVisibility(
            visible = inSelectionMode,
            enter = slideInVertically(KuroMotion.enterTween()) { it } + fadeIn(KuroMotion.enterTween()),
            exit = slideOutVertically(KuroMotion.exitTween()) { it } + fadeOut(KuroMotion.exitTween()),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = scheme.surfaceContainerHighest,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("series_contextual_bottom_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    if (selectedEpisodes.size == 1) {
                        SeriesQuickAction(
                            icon = Icons.Rounded.Edit,
                            label = "Edit",
                            onClick = {
                                editingEpisode = selectedEpisodes.first()
                                selectedEpisodeIds = emptySet()
                            }
                        )
                    }
                    SeriesQuickAction(
                        icon = Icons.Rounded.AutoFixHigh,
                        label = "Rename",
                        onClick = {
                            batchRenameTargets = selectedEpisodes
                            selectedEpisodeIds = emptySet()
                        }
                    )
                    SeriesQuickAction(
                        icon = Icons.Rounded.DoneAll,
                        label = "Watched",
                        onClick = {
                            val allWatched = selectedEpisodes.all { it.isCompleted }
                            viewModel.setItemsWatched(selectedEpisodes, !allWatched)
                            selectedEpisodeIds = emptySet()
                        }
                    )
                    SeriesQuickAction(
                        icon = Icons.Rounded.DownloadForOffline,
                        label = "Vault",
                        onClick = {
                            selectedEpisodes.forEach { viewModel.downloadToVault(it) }
                            selectedEpisodeIds = emptySet()
                        }
                    )
                    SeriesQuickAction(
                        icon = Icons.Rounded.Transform,
                        label = "Transcode",
                        onClick = {
                            pendingPreTranscodeEpisode = selectedEpisodes.firstOrNull()
                            selectedEpisodeIds = emptySet()
                        }
                    )
                    SeriesQuickAction(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Remove",
                        onClick = {
                            removalTargets = selectedEpisodes
                            selectedEpisodeIds = emptySet()
                        }
                    )
                }
            }
        }

        // Floating "Resume" FAB (hidden during contextual hold selection)
        AnimatedVisibility(
            visible = !inSelectionMode,
            enter = fadeIn(KuroMotion.enterTween()),
            exit = fadeOut(KuroMotion.exitTween()),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(20.dp)
        ) {
            ExtendedFloatingActionButton(
                onClick = {
                    viewModel.playLibraryItem(series.resumeEpisode)
                    onOpenPlayer()
                },
                shape = RoundedCornerShape(18.dp),
                containerColor = scheme.primary,
                contentColor = scheme.onPrimary,
                modifier = Modifier.testTag("series_resume_fab")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume")
                Spacer(Modifier.width(6.dp))
                Text(
                    if (series.resumeEpisode.lastPositionMs > 2_000L) "Resume" else "Play",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    KuroDialog(
        visible = showCategoryDialog,
        onDismissRequest = { showCategoryDialog = false },
        title = "Move to Category",
        subtitle = "Assign ${series.title} to a library shelf.",
        dismissAction = {
            TextButton(onClick = { showCategoryDialog = false }) { Text("Close") }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.forEach { cat ->
                val selected = cat == series.category
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) scheme.primaryContainer else scheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.updateSeriesCategory(series.episodes, cat)
                            showCategoryDialog = false
                        }
                ) {
                    Text(
                        text = cat,
                        color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
        }
    }

    // Pre-Transcode Before Playing Dialog
    val targetEp = pendingPreTranscodeEpisode
    KuroDialog(
        visible = targetEp != null,
        onDismissRequest = { pendingPreTranscodeEpisode = null },
        title = "Pre-Transcode Before Playing",
        subtitle = "Hardware-encode ${targetEp?.title.orEmpty()} with Media3 Transformer before playback (progress shown in notification).",
        confirmAction = {
            Button(
                onClick = {
                    val ep = targetEp ?: return@Button
                    pendingPreTranscodeEpisode = null
                    viewModel.startPreTranscodeForItem(
                        item = ep,
                        profile = chosenTranscodeProfile,
                        autoPlayWhenDone = true,
                        onReadyToPlay = onOpenPlayer
                    )
                },
                modifier = Modifier.testTag("confirm_pretranscode_button")
            ) { Text("Transcode & Play") }
        },
        dismissAction = {
            TextButton(onClick = { pendingPreTranscodeEpisode = null }) { Text("Cancel") }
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
        Text(
            text = if (prefs.workspaceTreeUri.isNotBlank() && prefs.preTranscodeSaveToWorkspace) {
                "Output saves automatically to Workspace/transcodes/ and appears in Library."
            } else {
                "Output caches locally and appears in Library when finished."
            },
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant
        )
    }

    if (showAddEpisodeChoices) {
        KuroHoldContextMenuDialog(
            title = "Add Episode to ${series.title}",
            subtitle = "Choose how to add Episode $nextEpisodeNum",
            onDismiss = { showAddEpisodeChoices = false },
            actions = listOf(
                HoldMenuAction(
                    id = "add_ep_manual",
                    label = "Manual Episode Entry (No File)",
                    subtitle = "Create Episode $nextEpisodeNum with optional URL & metadata",
                    icon = Icons.Rounded.Edit,
                    onClick = { showManualEpisodeEditor = true }
                ),
                HoldMenuAction(
                    id = "add_ep_file",
                    label = "Pick Local Video / Audio File",
                    subtitle = "Import from device storage via Android picker",
                    icon = Icons.Rounded.VideoFile,
                    onClick = { localEpisodeFilePicker.launch(arrayOf("video/*", "audio/*")) }
                )
            )
        )
    }

    if (showManualEpisodeEditor) {
        LibraryItemEditorDialog(
            existingItem = null,
            categories = categories,
            defaultSeriesTitle = series.title,
            defaultCategory = series.category,
            defaultEpisodeNumber = nextEpisodeNum,
            onDismiss = { showManualEpisodeEditor = false },
            onSaveNew = { title, rawFn, srcUrl, epNum, cat, grp, res, cover, banner, syn, genres, kind, watched ->
                viewModel.addManualLibraryEntry(
                    title = title,
                    rawFilename = rawFn,
                    sourceUrl = srcUrl,
                    episodeNumber = epNum,
                    category = cat,
                    releaseGroup = grp,
                    resolution = res,
                    coverUrl = cover.ifBlank { series.coverUrl },
                    bannerUrl = banner,
                    synopsis = syn.ifBlank { series.synopsis },
                    genres = genres.ifEmpty { series.genres },
                    mediaKind = kind,
                    watched = watched
                )
            }
        )
    }

    editingEpisode?.let { ep ->
        LibraryItemEditorDialog(
            existingItem = ep,
            categories = categories,
            onDismiss = { editingEpisode = null },
            onSaveExisting = { updated -> viewModel.updateLibraryItemFull(updated) }
        )
    }

    if (showEditSeriesDialog) {
        SeriesMetadataEditorDialog(
            episodes = series.episodes,
            categories = categories,
            onDismiss = { showEditSeriesDialog = false },
            onSave = { newTitle, newCat, newCover, newBanner, newSyn, newGenres, newGroup ->
                viewModel.updateSeriesMetadata(
                    episodes = series.episodes,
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

    batchRenameTargets?.let { targets ->
        BatchRenamerDialog(
            items = targets,
            onDismiss = { batchRenameTargets = null },
            onApply = { previews, renameFiles ->
                viewModel.applyBatchRename(previews, renameFiles)
            }
        )
    }

    removalTargets?.let { targets ->
        MediaRemovalOptionsDialog(
            targetCount = targets.size,
            targetLabel = if (targets.size == 1) targets.first().rawFilename.ifBlank { targets.first().title } else "${targets.size} episodes in ${series.title}",
            hasSourceFiles = targets.any { it.sourceUrl.isNotBlank() },
            onDismiss = { removalTargets = null },
            onConfirm = { scope ->
                viewModel.removeLibraryItems(targets, scope)
                removalTargets = null
            }
        )
    }
}

@Composable
private fun SeriesQuickAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .kuroBounceClick(pressedScale = 0.92f, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
