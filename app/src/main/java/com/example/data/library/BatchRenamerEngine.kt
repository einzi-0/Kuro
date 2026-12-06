package com.example.data.library

import androidx.compose.runtime.Immutable
import com.example.data.model.LibraryItem
import java.util.Locale

enum class BatchRenameCaseMode(val label: String) {
    KEEP("Keep Case"),
    TITLE_CASE("Title Case"),
    UPPERCASE("UPPERCASE"),
    LOWERCASE("lowercase")
}

@Immutable
data class BatchRenameRule(
    val template: String = "{series} - S01E{ep02}",
    val useTemplate: Boolean = true,
    val findText: String = "",
    val replaceText: String = "",
    val useRegex: Boolean = false,
    val ignoreCase: Boolean = true,
    val prefix: String = "",
    val suffix: String = "",
    val renumberEpisodes: Boolean = false,
    val startEpisodeNumber: Int = 1,
    val episodeStep: Int = 1,
    val caseMode: BatchRenameCaseMode = BatchRenameCaseMode.KEEP,
    val updateSeriesTitleToo: Boolean = false,
    val customSeriesTitle: String = "",
    val alsoRenameWorkspaceFiles: Boolean = false
)

@Immutable
data class BatchRenamePreviewItem(
    val item: LibraryItem,
    val originalDisplayName: String,
    val newFilename: String,
    val newTitle: String,
    val newEpisodeNumber: Int
) {
    val changed: Boolean
        get() = newFilename != originalDisplayName ||
            newTitle != item.title ||
            newEpisodeNumber != item.episodeNumber
}

/**
 * Pure-Kotlin Custom Batch Renamer Engine for Kuro v1.01-beta.
 *
 * Supported template tokens:
 * - `{series}` : Series name (or customSeriesTitle override)
 * - `{ep}`     : Episode number (1, 2, 12)
 * - `{ep02}`   : Zero-padded 2-digit episode number (01, 02, 12)
 * - `{ep03}`   : Zero-padded 3-digit episode number (001, 002, 012)
 * - `{title}`  : Current item title
 * - `{res}`    : Resolution badge (e.g. 1080p)
 * - `{group}`  : Release group / studio
 * - `{ext}`    : Original file extension (e.g. mkv, mp4)
 * - `{index}`  : 1-based position in the batch
 */
object BatchRenamerEngine {

    val AVAILABLE_TOKENS: List<Pair<String, String>> = listOf(
        "{series}" to "Series",
        "{ep02}" to "Ep 01",
        "{ep03}" to "Ep 001",
        "{ep}" to "Ep 1",
        "{title}" to "Title",
        "{res}" to "1080p",
        "{group}" to "Group",
        "{index}" to "Index",
        "{ext}" to "Ext"
    )

    fun preview(
        items: List<LibraryItem>,
        rule: BatchRenameRule
    ): List<BatchRenamePreviewItem> {
        if (items.isEmpty()) return emptyList()
        val sorted = items.sortedWith(
            compareBy<LibraryItem> { if (it.episodeNumber > 0) it.episodeNumber else Int.MAX_VALUE }
                .thenBy { it.rawFilename.ifBlank { it.title }.lowercase(Locale.US) }
        )

        val compiledRegex: Regex? = if (rule.findText.isNotEmpty() && rule.useRegex) {
            runCatching {
                val opts = if (rule.ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
                Regex(rule.findText, opts)
            }.getOrNull()
        } else {
            null
        }

        val step = rule.episodeStep.coerceAtLeast(1)
        val startNum = rule.startEpisodeNumber.coerceAtLeast(0)

        return sorted.mapIndexed { idx, item ->
            val originalName = item.rawFilename.ifBlank { item.title }
            val ext = extractExtension(originalName)
            val baseOriginal = if (ext.isNotEmpty() && originalName.endsWith(".$ext", ignoreCase = true)) {
                originalName.dropLast(ext.length + 1)
            } else {
                originalName
            }

            val epNum = if (rule.renumberEpisodes) {
                startNum + idx * step
            } else {
                item.episodeNumber.takeIf { it > 0 } ?: (idx + 1)
            }

            val seriesBase = rule.customSeriesTitle.trim().ifBlank {
                item.title.ifBlank { baseOriginal }
            }

            var candidate = if (rule.useTemplate && rule.template.isNotBlank()) {
                applyTemplate(
                    template = rule.template,
                    series = seriesBase,
                    episodeNum = epNum,
                    title = item.title.ifBlank { baseOriginal },
                    resolution = item.resolution,
                    group = item.releaseGroup,
                    ext = ext,
                    index = idx + 1
                )
            } else {
                baseOriginal
            }

            // Apply Find & Replace
            if (rule.findText.isNotEmpty()) {
                candidate = if (rule.useRegex) {
                    compiledRegex?.let { candidate.replace(it, rule.replaceText) } ?: candidate
                } else {
                    candidate.replace(rule.findText, rule.replaceText, ignoreCase = rule.ignoreCase)
                }
            }

            // Prefix / Suffix
            if (rule.prefix.isNotEmpty()) candidate = rule.prefix + candidate
            if (rule.suffix.isNotEmpty()) candidate = candidate + rule.suffix

            // Case transform
            candidate = applyCaseMode(candidate, rule.caseMode)

            // Clean redundant whitespace & illegal filesystem chars
            candidate = candidate
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
                .ifBlank { baseOriginal }

            val finalFilename = if (ext.isNotEmpty() && !candidate.endsWith(".$ext", ignoreCase = true)) {
                "$candidate.$ext"
            } else {
                candidate
            }

            val finalTitle = when {
                rule.updateSeriesTitleToo && rule.customSeriesTitle.isNotBlank() -> rule.customSeriesTitle.trim()
                else -> item.title.ifBlank { candidate }
            }

            BatchRenamePreviewItem(
                item = item,
                originalDisplayName = originalName,
                newFilename = finalFilename,
                newTitle = finalTitle,
                newEpisodeNumber = epNum
            )
        }
    }

    private fun applyTemplate(
        template: String,
        series: String,
        episodeNum: Int,
        title: String,
        resolution: String,
        group: String,
        ext: String,
        index: Int
    ): String {
        val ep02 = String.format(Locale.US, "%02d", episodeNum)
        val ep03 = String.format(Locale.US, "%03d", episodeNum)
        return template
            .replace("{series}", series)
            .replace("{ep03}", ep03)
            .replace("{ep02}", ep02)
            .replace("{ep}", episodeNum.toString())
            .replace("{title}", title)
            .replace("{res}", resolution.ifBlank { "" })
            .replace("{group}", group.ifBlank { "" })
            .replace("{index}", index.toString())
            .replace("{ext}", ext)
            .replace("[]", "")
            .replace("()", "")
    }

    private fun applyCaseMode(input: String, mode: BatchRenameCaseMode): String = when (mode) {
        BatchRenameCaseMode.KEEP -> input
        BatchRenameCaseMode.UPPERCASE -> input.uppercase(Locale.US)
        BatchRenameCaseMode.LOWERCASE -> input.lowercase(Locale.US)
        BatchRenameCaseMode.TITLE_CASE -> input.split(" ").joinToString(" ") { word ->
            if (word.isEmpty()) word
            else word.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
            }
        }
    }

    private fun extractExtension(filename: String): String {
        val dot = filename.lastIndexOf('.')
        if (dot <= 0 || dot >= filename.lastIndex) return ""
        val candidate = filename.substring(dot + 1)
        return if (candidate.length in 2..5 && candidate.all { it.isLetterOrDigit() }) candidate else ""
    }
}
