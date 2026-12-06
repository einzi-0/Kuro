package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.MediaSourceType
import com.example.data.model.UiState
import com.example.ui.components.KuroBadge
import com.example.ui.components.KuroSurfaceCard
import com.example.viewmodel.KuroViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(
    viewModel: KuroViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val scheme = MaterialTheme.colorScheme
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val library by viewModel.libraryItems.collectAsStateWithLifecycle()
    val vaultItems by viewModel.vaultItems.collectAsStateWithLifecycle()
    val playlistsState by viewModel.playlistsState.collectAsStateWithLifecycle()
    val storageProfiles by viewModel.storageProfiles.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()

    val profile = prefs.profile
    val playlists = (playlistsState as? UiState.Success)?.data.orEmpty()

    val totalMinutes = (profile.totalWatchTimeMs / 60_000L).coerceAtLeast(0L)
    val totalHours = totalMinutes / 60L
    val remMinutes = totalMinutes % 60L
    val watchedCount = remember(library) { library.count { it.watched } }
    val completionFraction = remember(library, watchedCount) {
        if (library.isEmpty()) 0f else (watchedCount.toFloat() / library.size.toFloat()).coerceIn(0f, 1f)
    }

    val categoryBreakdown = remember(library) {
        library.groupingBy { it.category.ifBlank { "Watching" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
    }

    val sourceBreakdown = remember(library) {
        val localCount = library.count { MediaSourceType.fromRaw(it.sourceType) == MediaSourceType.LOCAL_SAF }
        val cloudCount = library.count {
            val type = MediaSourceType.fromRaw(it.sourceType)
            type != MediaSourceType.LOCAL_SAF &&
                type != MediaSourceType.P2P_TORRENT &&
                type != MediaSourceType.WEBDAV_HTTP
        }
        val streamCount = library.count {
            val type = MediaSourceType.fromRaw(it.sourceType)
            type == MediaSourceType.WEBDAV_HTTP || type == MediaSourceType.P2P_TORRENT
        }
        listOf(
            "Local / Workspace" to localCount,
            "Cloud R2 / S3" to cloudCount,
            "Direct / Torrent" to streamCount
        )
    }

    val topGenres = remember(library) {
        library.flatMap { it.genres }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(8)
    }

    val vaultBytesMb = remember(vaultItems) {
        vaultItems.sumOf { it.fileSizeBytes } / (1024L * 1024L)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("stats_screen_root"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "stats_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("stats_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to More")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Watch Stats",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Activity, streaks, library completion & vault footprint",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                KuroBadge(text = "${profile.watchStreakDays}D STREAK")
            }
        }

        // Hero Completion & Watch Time Summary
        item(key = "stats_hero") {
            KuroSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "TOTAL WATCH TIME",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (totalHours > 0) "${totalHours}h ${remMinutes}m" else "${remMinutes}m",
                            style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = scheme.primaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.size(54.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Rounded.BarChart,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Library Completion",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "$watchedCount / ${library.size} watched (${(completionFraction * 100).toInt()}%)",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = scheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { completionFraction },
                    color = scheme.primary,
                    trackColor = scheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(CircleShape)
                )
            }
        }

        // Core Bento Grid
        item(key = "stats_bento_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    StatsMetricTile(
                        icon = Icons.Rounded.Schedule,
                        value = String.format("%.1fh", profile.totalWatchTimeMs / 3_600_000.0),
                        label = "Hours Logged",
                        modifier = Modifier.weight(1f)
                    )
                    StatsMetricTile(
                        icon = Icons.Rounded.LocalFireDepartment,
                        value = "${profile.watchStreakDays}d",
                        label = "Watch Streak",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    StatsMetricTile(
                        icon = Icons.Rounded.Movie,
                        value = "${library.size}",
                        label = "Library Entries",
                        modifier = Modifier.weight(1f)
                    )
                    StatsMetricTile(
                        icon = Icons.Rounded.CheckCircle,
                        value = "$watchedCount",
                        label = "Completed",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    StatsMetricTile(
                        icon = Icons.Rounded.Bookmark,
                        value = "${bookmarks.size}",
                        label = "Scene Pins",
                        modifier = Modifier.weight(1f)
                    )
                    StatsMetricTile(
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        value = "${playlists.size}",
                        label = "Playlists",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    StatsMetricTile(
                        icon = Icons.Rounded.Lock,
                        value = "${vaultItems.size} (${vaultBytesMb} MB)",
                        label = "Offline Vault",
                        modifier = Modifier.weight(1f)
                    )
                    StatsMetricTile(
                        icon = Icons.Rounded.CloudQueue,
                        value = "${storageProfiles.size}",
                        label = "Cloud Buckets",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Category Distribution
        item(key = "stats_categories") {
            KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Text("Category Distribution", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                if (categoryBreakdown.isEmpty()) {
                    Text(
                        "Add media to your library to see category statistics.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                } else {
                    val total = library.size.coerceAtLeast(1).toFloat()
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        categoryBreakdown.forEach { (cat, count) ->
                            val frac = (count / total).coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(cat, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                                    Text(
                                        "$count (${(frac * 100).toInt()}%)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = scheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = scheme.primary,
                                    trackColor = scheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Source Breakdown
        item(key = "stats_sources") {
            KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Text("Media Sources", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    sourceBreakdown.forEach { (label, count) ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = scheme.surfaceContainerHigh,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    "$count",
                                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.primary,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Genres
        if (topGenres.isNotEmpty()) {
            item(key = "stats_genres") {
                KuroSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                    Text("Top Genres", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        topGenres.forEach { (genre, count) ->
                            Surface(
                                shape = CircleShape,
                                color = scheme.primaryContainer.copy(alpha = 0.65f)
                            ) {
                                Text(
                                    text = "$genre · $count",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onPrimaryContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsMetricTile(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    KuroSurfaceCard(modifier = modifier, contentPadding = PaddingValues(16.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(10.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold
        )
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
