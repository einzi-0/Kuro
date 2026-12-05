package com.example.data.library

import com.example.data.model.LibraryFilterOption
import com.example.data.model.LibraryItem
import com.example.data.model.LibrarySortOption
import com.example.data.model.MediaKind
import com.example.data.model.MediaSourceType
import com.example.data.model.SeriesGroup

/**
 * Pure-Kotlin library organizer inspired by modern anime/media libraries:
 * - Groups individual episodes into SeriesGroup poster cards (by AniList ID or normalized series name)
 * - Calculates unwatched counts, quick-resume target episode, and Continue Watching rail
 * - Supports category tabs, search, status/kind filters, sorting, and Up-Next episode resolution
 */
object LibrarySeriesOrganizer {

    private val episodeSuffixRegex = Regex(
        """(?i)(?:\s*[-–—]\s*|\s+)(?:ep(?:isode)?\.?\s*\d+|e\d{1,4}|s\d{1,2}e\d{1,4}|\d{1,3}(?:\s*v\d)?)(?:\s*[\[(].*)?$"""
    )
    private val bracketTagRegex = Regex("""\[[^\]]*]|\([^)]*\)""")

    fun normalizeSeriesKey(item: LibraryItem): String {
        if (item.anilistId > 0) return "anilist:${item.anilistId}"
        val stripped = item.title
            .replace(bracketTagRegex, " ")
            .replace(episodeSuffixRegex, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return (stripped.ifBlank { item.title.trim() }).lowercase()
    }

    fun displaySeriesTitle(item: LibraryItem): String {
        val stripped = item.title
            .replace(bracketTagRegex, " ")
            .replace(episodeSuffixRegex, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return stripped.ifBlank { item.title.ifBlank { "Untitled Media" } }
    }

    fun groupIntoSeries(
        items: List<LibraryItem>,
        selectedCategory: String = "All",
        searchQuery: String = "",
        filter: LibraryFilterOption = LibraryFilterOption.ALL,
        sort: LibrarySortOption = LibrarySortOption.RECENTLY_WATCHED
    ): List<SeriesGroup> {
        if (items.isEmpty()) return emptyList()

        val filteredByCategory = if (selectedCategory.equals("All", ignoreCase = true)) {
            items
        } else {
            items.filter { it.category.equals(selectedCategory, ignoreCase = true) }
        }

        val grouped = filteredByCategory.groupBy { normalizeSeriesKey(it) }
            .map { (key, rawEpisodes) ->
                val sortedEpisodes = rawEpisodes.sortedWith(
                    compareBy<LibraryItem> { if (it.episodeNumber > 0) it.episodeNumber else Int.MAX_VALUE }
                        .thenBy { it.title.lowercase() }
                )
                val primary = sortedEpisodes.firstOrNull { it.coverUrl.isNotBlank() } ?: sortedEpisodes.first()
                val unwatchedCount = sortedEpisodes.count { !it.isCompleted }
                // Quick-resume picks the most recently started unfinished episode, else the first unwatched, else latest
                val resumeEpisode = sortedEpisodes
                    .filter { !it.isCompleted && it.lastPositionMs > 0L }
                    .maxByOrNull { it.updatedAtMs }
                    ?: sortedEpisodes.firstOrNull { !it.isCompleted }
                    ?: sortedEpisodes.last()

                val latestTimestamp = sortedEpisodes.maxOfOrNull { it.updatedAtMs } ?: 0L

                SeriesGroup(
                    seriesKey = key,
                    title = if (sortedEpisodes.size == 1) primary.title else displaySeriesTitle(primary),
                    coverUrl = sortedEpisodes.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl.orEmpty(),
                    bannerUrl = sortedEpisodes.firstOrNull { it.bannerUrl.isNotBlank() }?.bannerUrl.orEmpty(),
                    synopsis = sortedEpisodes.firstOrNull { it.synopsis.isNotBlank() }?.synopsis.orEmpty(),
                    genres = sortedEpisodes.flatMap { it.genres }.distinct(),
                    studioOrGroup = sortedEpisodes.firstOrNull { it.releaseGroup.isNotBlank() }?.releaseGroup
                        ?: MediaSourceType.fromRaw(primary.sourceType).label,
                    sourceType = MediaSourceType.fromRaw(primary.sourceType),
                    category = primary.category.ifBlank { "Watching" },
                    episodes = sortedEpisodes,
                    unwatchedCount = unwatchedCount,
                    resumeEpisode = resumeEpisode,
                    lastUpdatedMs = latestTimestamp
                )
            }

        val query = searchQuery.trim().lowercase()
        val afterSearchAndFilter = grouped.filter { series ->
            val matchesQuery = query.isBlank() ||
                series.title.lowercase().contains(query) ||
                series.studioOrGroup.lowercase().contains(query) ||
                series.genres.any { it.lowercase().contains(query) } ||
                series.episodes.any { it.title.lowercase().contains(query) }

            val matchesFilter = when (filter) {
                LibraryFilterOption.ALL -> true
                LibraryFilterOption.UNWATCHED -> series.unwatchedCount > 0
                LibraryFilterOption.STARTED -> series.episodes.any { it.lastPositionMs > 0L && !it.isCompleted }
                LibraryFilterOption.COMPLETED -> series.unwatchedCount == 0 && series.totalEpisodes > 0
                LibraryFilterOption.VIDEO_ONLY -> series.episodes.any { MediaKind.fromRaw(it.mediaKind) == MediaKind.VIDEO }
                LibraryFilterOption.AUDIO_ONLY -> series.episodes.any { MediaKind.fromRaw(it.mediaKind) == MediaKind.AUDIO }
            }
            matchesQuery && matchesFilter
        }

        return when (sort) {
            LibrarySortOption.RECENTLY_WATCHED -> afterSearchAndFilter.sortedByDescending { it.lastUpdatedMs }
            LibrarySortOption.ALPHABETICAL -> afterSearchAndFilter.sortedBy { it.title.lowercase() }
            LibrarySortOption.UNWATCHED_COUNT -> afterSearchAndFilter.sortedWith(
                compareByDescending<SeriesGroup> { it.unwatchedCount }.thenBy { it.title.lowercase() }
            )
            LibrarySortOption.DATE_ADDED -> afterSearchAndFilter.sortedByDescending { it.lastUpdatedMs }
            LibrarySortOption.EPISODE_COUNT -> afterSearchAndFilter.sortedByDescending { it.totalEpisodes }
        }
    }

    fun continueWatchingItems(items: List<LibraryItem>, limit: Int = 10): List<LibraryItem> {
        return items
            .filter { it.lastPositionMs > 2_000L && !it.isCompleted }
            .sortedByDescending { it.updatedAtMs }
            .take(limit)
    }

    fun findUpNextEpisode(currentMediaId: String, allItems: List<LibraryItem>): LibraryItem? {
        if (currentMediaId.isBlank()) return null
        val current = allItems.firstOrNull { it.id == currentMediaId } ?: return null
        val key = normalizeSeriesKey(current)
        val siblings = allItems
            .filter { normalizeSeriesKey(it) == key }
            .sortedWith(
                compareBy<LibraryItem> { if (it.episodeNumber > 0) it.episodeNumber else Int.MAX_VALUE }
                    .thenBy { it.title.lowercase() }
            )
        val idx = siblings.indexOfFirst { it.id == current.id }
        return if (idx in 0 until siblings.lastIndex) siblings[idx + 1] else null
    }

    fun categoryCounts(items: List<LibraryItem>, categories: List<String>): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        val allSeries = groupIntoSeries(items, selectedCategory = "All")
        counts["All"] = allSeries.size
        categories.forEach { cat ->
            counts[cat] = groupIntoSeries(items, selectedCategory = cat).size
        }
        return counts
    }
}
