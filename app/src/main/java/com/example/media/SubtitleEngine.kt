package com.example.media

import androidx.compose.ui.graphics.Color

enum class SubtitleFormat(val label: String) {
    ASS("ASS / SSA"),
    SRT("SRT"),
    VTT("WebVTT"),
    UNKNOWN("Subtitle")
}

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val isItalic: Boolean = false,
    val isBold: Boolean = false,
    val inlineColor: Color? = null,
    val styleName: String = "Default"
)

data class LoadedSubtitleTrack(
    val name: String,
    val format: SubtitleFormat,
    val cues: List<SubtitleCue>
)

/**
 * Native parser supporting SubStation Alpha (.ass/.ssa), SubRip (.srt), and WebVTT (.vtt)
 * with inline ASS tag stripping/styling and live millisecond sync offset evaluation.
 */
object SubtitleEngine {

    private val assDialogueRegex = Regex(
        """^Dialogue:\s*\d+,(\d+:\d{2}:\d{2}\.\d{1,3}),(\d+:\d{2}:\d{2}\.\d{1,3}),([^,]*),[^,]*,\d*,\d*,\d*,[^,]*,(.*)$"""
    )
    private val srtVttTimeRegex = Regex(
        """(\d{1,2}:)?(\d{2}):(\d{2})[,.](\d{3})\s*-->\s*(\d{1,2}:)?(\d{2}):(\d{2})[,.](\d{3})"""
    )
    private val assColorRegex = Regex("""\\(?:1?c)&H([0-9A-Fa-f]{6})&""")
    private val assTagBlockRegex = Regex("""\{[^}]*\}""")
    private val htmlTagRegex = Regex("""<[^>]+>""")

    fun parse(content: String, trackName: String = "External Subtitle"): LoadedSubtitleTrack {
        val normalized = content.replace("\r\n", "\n").replace("\r", "\n").trimStart('\uFEFF')
        return when {
            normalized.contains("[Script Info]", ignoreCase = true) ||
                normalized.contains("Dialogue:", ignoreCase = true) -> {
                LoadedSubtitleTrack(trackName, SubtitleFormat.ASS, parseAss(normalized))
            }
            normalized.startsWith("WEBVTT", ignoreCase = true) -> {
                LoadedSubtitleTrack(trackName, SubtitleFormat.VTT, parseSrtOrVtt(normalized))
            }
            else -> {
                LoadedSubtitleTrack(trackName, SubtitleFormat.SRT, parseSrtOrVtt(normalized))
            }
        }
    }

    fun activeCuesAt(
        track: LoadedSubtitleTrack?,
        positionMs: Long,
        syncOffsetMs: Long
    ): List<SubtitleCue> {
        if (track == null || track.cues.isEmpty()) return emptyList()
        val adjustedMs = positionMs + syncOffsetMs
        return track.cues
            .filter { adjustedMs in it.startMs..it.endMs }
            .distinctBy { it.text.trim() }
    }

    /**
     * Single-source-of-truth subtitle selector to guarantee zero duplicate subtitle rendering:
     * - Returns empty when subtitles are disabled.
     * - When an external ASS/SRT/VTT track is loaded, renders ONLY the external track (suppressing embedded cues).
     * - Otherwise renders deduplicated embedded Media3 cues.
     */
    fun resolveVisibleCues(
        subtitlesEnabled: Boolean,
        externalTrack: LoadedSubtitleTrack?,
        embeddedText: String,
        positionMs: Long,
        syncOffsetMs: Long
    ): List<SubtitleCue> {
        if (!subtitlesEnabled) return emptyList()
        if (externalTrack != null) {
            return activeCuesAt(externalTrack, positionMs, syncOffsetMs)
        }
        val cleanedLines = embeddedText
            .replace("\r\n", "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (cleanedLines.isEmpty()) return emptyList()
        return listOf(SubtitleCue(startMs = 0L, endMs = 1L, text = cleanedLines.joinToString("\n")))
    }

    /**
     * Auto-sync helper: computes the delta needed to align the nearest upcoming/recent cue
     * with the current playback timestamp.
     */
    fun suggestAutoSyncOffsetMs(track: LoadedSubtitleTrack?, currentPositionMs: Long): Long {
        if (track == null || track.cues.isEmpty()) return 0L
        val nearest = track.cues.minByOrNull { kotlin.math.abs(it.startMs - currentPositionMs) }
            ?: return 0L
        val delta = nearest.startMs - currentPositionMs
        return delta.coerceIn(-15000L, 15000L)
    }

    private fun parseAss(content: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        for (line in content.lineSequence()) {
            val match = assDialogueRegex.find(line.trim()) ?: continue
            val startMs = parseAssTimestamp(match.groupValues[1])
            val endMs = parseAssTimestamp(match.groupValues[2])
            val styleName = match.groupValues[3].ifBlank { "Default" }
            val rawText = match.groupValues[4]

            val isItalic = rawText.contains("\\i1", ignoreCase = true)
            val isBold = rawText.contains("\\b1", ignoreCase = true)
            val inlineColor = assColorRegex.find(rawText)?.groupValues?.getOrNull(1)?.let { bgrHex ->
                parseAssBgrColor(bgrHex)
            }

            val cleanText = rawText
                .replace(assTagBlockRegex, "")
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .replace("\\h", " ")
                .trim()

            if (cleanText.isNotEmpty() && endMs > startMs) {
                cues.add(
                    SubtitleCue(
                        startMs = startMs,
                        endMs = endMs,
                        text = cleanText,
                        isItalic = isItalic,
                        isBold = isBold,
                        inlineColor = inlineColor,
                        styleName = styleName
                    )
                )
            }
        }
        return cues.sortedBy { it.startMs }
    }

    private fun parseSrtOrVtt(content: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        val blocks = content.split(Regex("\n{2,}"))
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val timeLineIndex = lines.indexOfFirst { srtVttTimeRegex.containsMatchIn(it) }
            if (timeLineIndex == -1) continue
            val match = srtVttTimeRegex.find(lines[timeLineIndex]) ?: continue

            val startMs = parseSrtGroups(
                match.groupValues[1],
                match.groupValues[2],
                match.groupValues[3],
                match.groupValues[4]
            )
            val endMs = parseSrtGroups(
                match.groupValues[5],
                match.groupValues[6],
                match.groupValues[7],
                match.groupValues[8]
            )
            val rawBody = lines.drop(timeLineIndex + 1).joinToString("\n")
            val isItalic = rawBody.contains("<i>", ignoreCase = true)
            val isBold = rawBody.contains("<b>", ignoreCase = true)
            val cleanText = rawBody.replace(htmlTagRegex, "").trim()

            if (cleanText.isNotEmpty() && endMs > startMs) {
                cues.add(
                    SubtitleCue(
                        startMs = startMs,
                        endMs = endMs,
                        text = cleanText,
                        isItalic = isItalic,
                        isBold = isBold
                    )
                )
            }
        }
        return cues.sortedBy { it.startMs }
    }

    private fun parseAssTimestamp(ts: String): Long {
        val parts = ts.split(":", ".")
        if (parts.size < 4) return 0L
        val hours = parts[0].toLongOrNull() ?: 0L
        val minutes = parts[1].toLongOrNull() ?: 0L
        val seconds = parts[2].toLongOrNull() ?: 0L
        val fracRaw = parts[3]
        val millis = when (fracRaw.length) {
            1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
            2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
            else -> fracRaw.take(3).toLongOrNull() ?: 0L
        }
        return ((hours * 3600 + minutes * 60 + seconds) * 1000L) + millis
    }

    private fun parseSrtGroups(hGroup: String, m: String, s: String, ms: String): Long {
        val hours = hGroup.removeSuffix(":").toLongOrNull() ?: 0L
        val minutes = m.toLongOrNull() ?: 0L
        val seconds = s.toLongOrNull() ?: 0L
        val millis = ms.toLongOrNull() ?: 0L
        return ((hours * 3600 + minutes * 60 + seconds) * 1000L) + millis
    }

    private fun parseAssBgrColor(bgrHex: String): Color? {
        return try {
            val b = bgrHex.substring(0, 2).toInt(16)
            val g = bgrHex.substring(2, 4).toInt(16)
            val r = bgrHex.substring(4, 6).toInt(16)
            Color(red = r, green = g, blue = b)
        } catch (_: Exception) {
            null
        }
    }
}
