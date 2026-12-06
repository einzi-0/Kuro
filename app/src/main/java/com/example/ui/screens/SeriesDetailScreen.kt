package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Transform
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
import com.example.ui.components.KuroBadge
import com.example.ui.components.KuroConfirmDialog
import com.example.ui.components.KuroDialog
import com.example.ui.components.KuroSurfaceCard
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesDetailScreen(
    seriesKey: String,
    viewModel: KuroViewModel,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onStartWatchParty: (LibraryItem) -> Unit
) {
    BackHandler { onBack() }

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
    var pendingDeleteEpisode by remember { mutableStateOf<LibraryItem?>(null) }
    var pendingPreTranscodeEpisode by remember { mutableStateOf<LibraryItem?>(null) }
    var chosenTranscodeProfile by remember(prefs.preTranscodeTargetProfile) {
        mutableStateOf(prefs.preTranscodeTargetProfile)
    }

    val displayedEpisodes = remember(series.episodes, sortDescending, hideWatched) {
        val filtered = if (hideWatched) series.episodes.filterNot { it.isCompleted } else series.episodes
        if (sortDescending) filtered.reversed() else filtered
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

            // Quiet Tonal Utility Strip (Category, Watch Party, AniList Sync, Vault Download)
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
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        SeriesQuickAction(
                            icon = Icons.Rounded.Folder,
                            label = series.category,
                            onClick = { showCategoryDialog = true }
                        )
                        SeriesQuickAction(
                            icon = Icons.Rounded.Groups,
                            label = "Watch Party",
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
                    Column {
                        Text(
                            text = "${displayedEpisodes.size} episodes",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Swipe right: watched • Swipe left: KRV2 Vault",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = if (sortDescending) "Newest first" else "Oldest first",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Borderless Full-Width Swipeable Episode Rows
            items(displayedEpisodes, key = { it.id }, contentType = { "episode_row" }) { episode ->
                val isVaulted = episode.id in vaultIds
                val epLabel = if (episode.episodeNumber > 0) {
                    "Episode ${episode.episodeNumber}"
                } else {
                    episode.title
                }
                val metaLine = buildString {
                    if (episode.resolution.isNotBlank()) append("${episode.resolution} • ")
                    if (episode.durationMs > 0L) {
                        append("${formatTimeCompact(episode.lastPositionMs)} / ${formatTimeCompact(episode.durationMs)}")
                    } else {
                        append(episode.sourceType)
                    }
                    if (isVaulted) append(" • Vaulted")
                }

                val dismissState = rememberSwipeToDismissBoxState(
                    confirmValueChange = { value ->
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
                    backgroundContent = {
                        val dir = dismissState.dismissDirection
                        val bgColor by animateColorAsState(
                            targetValue = when (dir) {
                                SwipeToDismissBoxValue.StartToEnd -> scheme.primaryContainer
                                SwipeToDismissBoxValue.EndToStart -> scheme.secondaryContainer
                                SwipeToDismissBoxValue.Settled -> Color.Transparent
                            },
                            animationSpec = KuroMotion.fastTween(),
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
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(scheme.background)
                            .clickable {
                                viewModel.playLibraryItem(episode)
                                onOpenPlayer()
                            }
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { viewModel.toggleEpisodeWatched(episode) },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = if (episode.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = "Toggle watched",
                                    tint = if (episode.isCompleted) scheme.primary else scheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = epLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (episode.isCompleted) scheme.onSurfaceVariant else scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            IconButton(onClick = { pendingPreTranscodeEpisode = episode }) {
                                Icon(
                                    Icons.Rounded.Transform,
                                    contentDescription = "Pre-transcode before playing",
                                    tint = scheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.downloadToVault(episode) }) {
                                Icon(
                                    Icons.Rounded.DownloadForOffline,
                                    contentDescription = "Save to offline vault",
                                    tint = if (isVaulted) scheme.primary else scheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                if (prefs.confirmDestructiveActions) {
                                    pendingDeleteEpisode = episode
                                } else {
                                    viewModel.deleteLibraryItem(episode.id)
                                }
                            }) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove episode",
                                    tint = scheme.onSurfaceVariant
                                )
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

        // Floating "Resume" FAB
        ExtendedFloatingActionButton(
            onClick = {
                viewModel.playLibraryItem(series.resumeEpisode)
                onOpenPlayer()
            },
            shape = RoundedCornerShape(18.dp),
            containerColor = scheme.primary,
            contentColor = scheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(20.dp)
                .testTag("series_resume_fab")
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume")
            Spacer(Modifier.width(6.dp))
            Text(
                if (series.resumeEpisode.lastPositionMs > 2_000L) "Resume" else "Play",
                fontWeight = FontWeight.Bold
            )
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

    KuroConfirmDialog(
        visible = pendingDeleteEpisode != null,
        title = "Remove Episode?",
        message = "Remove \"${pendingDeleteEpisode?.title.orEmpty()}\" from your Kuro Library? The original file on disk will not be deleted.",
        confirmLabel = "Remove",
        destructive = true,
        onConfirm = {
            pendingDeleteEpisode?.let { viewModel.deleteLibraryItem(it.id) }
            pendingDeleteEpisode = null
        },
        onDismiss = { pendingDeleteEpisode = null }
    )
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
