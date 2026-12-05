package com.example.media

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.data.model.VideoAspectMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class SubtitleFormat(val label: String) {
    ASS("ASS / SSA"),
    SRT("SRT"),
    VTT("WebVTT"),
    UNKNOWN("Subtitle")
}

@Immutable
data class AssStyleDefinition(
    val name: String = "Default",
    val fontName: String = "",
    val fontSize: Float = 20f,
    val primaryColor: Color? = null,
    val outlineColor: Color? = null,
    val backColor: Color? = null,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikeOut: Boolean = false,
    val borderWidth: Float = 2f,
    val shadowDepth: Float = 2f,
    val alignment: Int = 2, // ASS numpad 1..9 (2 = bottom-center)
    val marginL: Float = 20f,
    val marginR: Float = 20f,
    val marginV: Float = 20f
)

@Immutable
data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val isItalic: Boolean = false,
    val isBold: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikeOut: Boolean = false,
    val inlineColor: Color? = null,
    val outlineColor: Color? = null,
    val backColor: Color? = null,
    val styleName: String = "Default",
    val alignment: Int = 2, // 1..9 numpad
    val posX: Float? = null,
    val posY: Float? = null,
    val moveEndX: Float? = null,
    val moveEndY: Float? = null,
    val moveStartOffsetMs: Long = 0L,
    val moveEndOffsetMs: Long = 0L,
    val fontSizeAss: Float? = null,
    val borderWidthAss: Float? = null,
    val shadowDepthAss: Float? = null,
    val rotationZDeg: Float = 0f,
    val alphaFactor: Float = 1f,
    val marginL: Float? = null,
    val marginR: Float? = null,
    val marginV: Float? = null,
    val layer: Int = 0
) {
    val isPositioned: Boolean get() = posX != null && posY != null
}

@Immutable
data class LoadedSubtitleTrack(
    val name: String,
    val format: SubtitleFormat,
    val cues: List<SubtitleCue>,
    val playResX: Float = 1920f,
    val playResY: Float = 1080f,
    val styles: Map<String, AssStyleDefinition> = emptyMap()
)

@Immutable
data class VideoViewportRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

@Immutable
data class ProjectedAssPoint(
    val xPx: Float,
    val yPx: Float,
    val scaleY: Float
)

/**
 * Native subtitle engine supporting SubStation Alpha (.ass/.ssa), SubRip (.srt), and WebVTT (.vtt)
 * with full ASS [Script Info], [V4+ Styles], spatial positioning (\pos, \move, \an1..\an9, \frz),
 * inline formatting (\bord, \shad, \fs, \1c, \3c, \4c, \alpha, \b, \i, \u, \s), dual-subtitle
 * resolution, and aspect/crop-aware coordinate projection onto the active video surface.
 */
object SubtitleEngine {

    private val srtVttTimeRegex = Regex(
        """(\d{1,2}:)?(\d{2}):(\d{2})[,.](\d{3})\s*-->\s*(\d{1,2}:)?(\d{2}):(\d{2})[,.](\d{3})"""
    )
    private val assTagBlockRegex = Regex("""\{([^}]*)\}""")
    private val assPosRegex = Regex("""\\pos\(\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*\)""", RegexOption.IGNORE_CASE)
    private val assMoveRegex = Regex(
        """\\move\(\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)(?:\s*,\s*(\d+)\s*,\s*(\d+))?\s*\)""",
        RegexOption.IGNORE_CASE
    )
    private val assAlignRegex = Regex("""\\an([1-9])""", RegexOption.IGNORE_CASE)
    private val assLegacyAlignRegex = Regex("""\\a(\d{1,2})(?!n)""", RegexOption.IGNORE_CASE)
    private val assPrimaryColorRegex = Regex("""\\(?:1?c)&H([0-9A-Fa-f]{6,8})&""", RegexOption.IGNORE_CASE)
    private val assOutlineColorRegex = Regex("""\\3c&H([0-9A-Fa-f]{6,8})&""", RegexOption.IGNORE_CASE)
    private val assBackColorRegex = Regex("""\\4c&H([0-9A-Fa-f]{6,8})&""", RegexOption.IGNORE_CASE)
    private val assAlphaRegex = Regex("""\\(?:1a|alpha)&H([0-9A-Fa-f]{2})&""", RegexOption.IGNORE_CASE)
    private val assFontSizeRegex = Regex("""\\fs(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val assBorderRegex = Regex("""\\(?:x|y)?bord(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val assShadowRegex = Regex("""\\(?:x|y)?shad(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val assRotationRegex = Regex("""\\frz?(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val assDrawingModeRegex = Regex("""\\p([1-9])""", RegexOption.IGNORE_CASE)
    private val htmlTagRegex = Regex("""<[^>]+>""")

    fun parse(content: String, trackName: String = "External Subtitle"): LoadedSubtitleTrack {
        val normalized = content.replace("\r\n", "\n").replace("\r", "\n").trimStart('\uFEFF')
        return when {
            normalized.contains("[Script Info]", ignoreCase = true) ||
                normalized.contains("[V4+ Styles]", ignoreCase = true) ||
                normalized.contains("Dialogue:", ignoreCase = true) -> {
                parseAssTrack(normalized, trackName)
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
            .distinctBy { "${it.text.trim()}|${it.alignment}|${it.posX}|${it.posY}" }
            .sortedBy { it.layer }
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
     * Secondary subtitle track resolution for Dual Subtitle language study mode.
     * Always aligns secondary dialogue to top-center (\an8) unless explicitly disabled.
     */
    fun resolveSecondaryCues(
        subtitlesEnabled: Boolean,
        dualEnabled: Boolean,
        secondaryTrack: LoadedSubtitleTrack?,
        positionMs: Long,
        syncOffsetMs: Long
    ): List<SubtitleCue> {
        if (!subtitlesEnabled || !dualEnabled || secondaryTrack == null) return emptyList()
        return activeCuesAt(secondaryTrack, positionMs, syncOffsetMs)
            .map { cue -> cue.copy(alignment = 8, posX = null, posY = null) }
    }

    /**
     * Computes the exact rendered video rectangle inside the player container,
     * factoring in natural video aspect ratio and the active VideoAspectMode (Fit / Fill-Crop / Stretch / 16:9 / 4:3).
     * ASS positioned cues (\pos, \move) are projected onto this rectangle so signs stay locked to the video frame.
     */
    fun computeRenderedVideoRect(
        containerWidth: Float,
        containerHeight: Float,
        videoWidth: Int,
        videoHeight: Int,
        aspectMode: VideoAspectMode
    ): VideoViewportRect {
        if (containerWidth <= 0f || containerHeight <= 0f) {
            return VideoViewportRect(0f, 0f, 0f, 0f)
        }
        val naturalRatio = if (videoWidth > 0 && videoHeight > 0) {
            videoWidth.toFloat() / videoHeight.toFloat()
        } else {
            16f / 9f
        }
        val containerRatio = containerWidth / containerHeight

        return when (aspectMode) {
            VideoAspectMode.STRETCH -> VideoViewportRect(0f, 0f, containerWidth, containerHeight)
            VideoAspectMode.FILL_CROP -> {
                if (naturalRatio > containerRatio) {
                    val drawnWidth = containerHeight * naturalRatio
                    VideoViewportRect(
                        left = (containerWidth - drawnWidth) / 2f,
                        top = 0f,
                        width = drawnWidth,
                        height = containerHeight
                    )
                } else {
                    val drawnHeight = containerWidth / naturalRatio
                    VideoViewportRect(
                        left = 0f,
                        top = (containerHeight - drawnHeight) / 2f,
                        width = containerWidth,
                        height = drawnHeight
                    )
                }
            }
            VideoAspectMode.RATIO_16_9 -> fitAspectRatio(containerWidth, containerHeight, 16f / 9f)
            VideoAspectMode.RATIO_4_3 -> fitAspectRatio(containerWidth, containerHeight, 4f / 3f)
            VideoAspectMode.ORIGINAL_FIT -> fitAspectRatio(containerWidth, containerHeight, naturalRatio)
        }
    }

    private fun fitAspectRatio(containerW: Float, containerH: Float, targetRatio: Float): VideoViewportRect {
        val containerRatio = containerW / containerH
        return if (targetRatio > containerRatio) {
            val drawnH = containerW / targetRatio
            VideoViewportRect(
                left = 0f,
                top = (containerH - drawnH) / 2f,
                width = containerW,
                height = drawnH
            )
        } else {
            val drawnW = containerH * targetRatio
            VideoViewportRect(
                left = (containerW - drawnW) / 2f,
                top = 0f,
                width = drawnW,
                height = containerH
            )
        }
    }

    /**
     * Evaluates a cue's current ASS script coordinates (interpolating \move over time if present)
     * and projects them onto the active VideoViewportRect in screen pixels.
     */
    fun projectAssPoint(
        cue: SubtitleCue,
        playbackMs: Long,
        playResX: Float,
        playResY: Float,
        viewport: VideoViewportRect
    ): ProjectedAssPoint? {
        val startX = cue.posX ?: return null
        val startY = cue.posY ?: return null
        val resX = if (playResX > 1f) playResX else 1920f
        val resY = if (playResY > 1f) playResY else 1080f

        var curX = startX
        var curY = startY
        if (cue.moveEndX != null && cue.moveEndY != null) {
            val elapsed = playbackMs - cue.startMs
            val tStart = cue.moveStartOffsetMs
            val tEnd = if (cue.moveEndOffsetMs > tStart) {
                cue.moveEndOffsetMs
            } else {
                (cue.endMs - cue.startMs).coerceAtLeast(1L)
            }
            val progress = ((elapsed - tStart).toFloat() / (tEnd - tStart).coerceAtLeast(1L).toFloat())
                .coerceIn(0f, 1f)
            curX = startX + (cue.moveEndX - startX) * progress
            curY = startY + (cue.moveEndY - startY) * progress
        }

        val scaleX = viewport.width / resX
        val scaleY = viewport.height / resY
        return ProjectedAssPoint(
            xPx = viewport.left + curX * scaleX,
            yPx = viewport.top + curY * scaleY,
            scaleY = scaleY
        )
    }

    fun suggestAutoSyncOffsetMs(track: LoadedSubtitleTrack?, currentPositionMs: Long): Long {
        if (track == null || track.cues.isEmpty()) return 0L
        val nearest = track.cues.minByOrNull { abs(it.startMs - currentPositionMs) }
            ?: return 0L
        val delta = nearest.startMs - currentPositionMs
        return delta.coerceIn(-15000L, 15000L)
    }

    private fun parseAssTrack(content: String, trackName: String): LoadedSubtitleTrack {
        var section = ""
        var playResX = 0f
        var playResY = 0f
        var styleFormatColumns = listOf(
            "Name", "Fontname", "Fontsize", "PrimaryColour", "SecondaryColour", "OutlineColour",
            "BackColour", "Bold", "Italic", "Underline", "StrikeOut", "ScaleX", "ScaleY",
            "Spacing", "Angle", "BorderStyle", "Outline", "Shadow", "Alignment",
            "MarginL", "MarginR", "MarginV", "Encoding"
        )
        var eventFormatColumns = listOf(
            "Layer", "Start", "End", "Style", "Name", "MarginL", "MarginR", "MarginV", "Effect", "Text"
        )

        val styles = LinkedHashMap<String, AssStyleDefinition>()
        val cues = mutableListOf<SubtitleCue>()
        var maxCoordX = 0f
        var maxCoordY = 0f

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(";")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.lowercase()
                continue
            }

            when {
                section == "[script info]" -> {
                    when {
                        line.startsWith("PlayResX:", ignoreCase = true) -> {
                            playResX = line.substringAfter(":").trim().toFloatOrNull() ?: playResX
                        }
                        line.startsWith("PlayResY:", ignoreCase = true) -> {
                            playResY = line.substringAfter(":").trim().toFloatOrNull() ?: playResY
                        }
                    }
                }
                section == "[v4+ styles]" || section == "[v4 styles]" -> {
                    when {
                        line.startsWith("Format:", ignoreCase = true) -> {
                            styleFormatColumns = line.substringAfter(":")
                                .split(",")
                                .map { it.trim() }
                        }
                        line.startsWith("Style:", ignoreCase = true) -> {
                            val values = line.substringAfter(":")
                                .split(",")
                                .map { it.trim() }
                            val colMap = styleFormatColumns.indices.associate { idx ->
                                styleFormatColumns[idx].lowercase() to values.getOrElse(idx) { "" }
                            }
                            val name = colMap["name"]?.ifBlank { "Default" } ?: "Default"
                            val style = AssStyleDefinition(
                                name = name,
                                fontName = colMap["fontname"].orEmpty(),
                                fontSize = colMap["fontsize"]?.toFloatOrNull() ?: 20f,
                                primaryColor = parseAssStyleColor(colMap["primarycolour"]),
                                outlineColor = parseAssStyleColor(colMap["outlinecolour"]),
                                backColor = parseAssStyleColor(colMap["backcolour"]),
                                isBold = (colMap["bold"]?.toIntOrNull() ?: 0) != 0,
                                isItalic = (colMap["italic"]?.toIntOrNull() ?: 0) != 0,
                                isUnderline = (colMap["underline"]?.toIntOrNull() ?: 0) != 0,
                                isStrikeOut = (colMap["strikeout"]?.toIntOrNull() ?: 0) != 0,
                                borderWidth = colMap["outline"]?.toFloatOrNull() ?: 2f,
                                shadowDepth = colMap["shadow"]?.toFloatOrNull() ?: 2f,
                                alignment = (colMap["alignment"]?.toIntOrNull() ?: 2).coerceIn(1, 9),
                                marginL = colMap["marginl"]?.toFloatOrNull() ?: 20f,
                                marginR = colMap["marginr"]?.toFloatOrNull() ?: 20f,
                                marginV = colMap["marginv"]?.toFloatOrNull() ?: 20f
                            )
                            styles[name] = style
                        }
                    }
                }
                section == "[events]" || line.startsWith("Dialogue:", ignoreCase = true) -> {
                    when {
                        line.startsWith("Format:", ignoreCase = true) -> {
                            eventFormatColumns = line.substringAfter(":")
                                .split(",")
                                .map { it.trim() }
                        }
                        line.startsWith("Dialogue:", ignoreCase = true) -> {
                            val payload = line.substringAfter(":").trimStart()
                            val fields = splitAssFields(payload, eventFormatColumns.size)
                            val colMap = eventFormatColumns.indices.associate { idx ->
                                eventFormatColumns[idx].lowercase() to fields.getOrElse(idx) { "" }
                            }
                            val startMs = parseAssTimestamp(colMap["start"].orEmpty())
                            val endMs = parseAssTimestamp(colMap["end"].orEmpty())
                            if (endMs <= startMs) continue

                            val layer = colMap["layer"]?.toIntOrNull() ?: 0
                            val styleName = colMap["style"]?.trim()?.ifBlank { "Default" } ?: "Default"
                            val baseStyle = styles[styleName] ?: styles["Default"] ?: AssStyleDefinition()
                            val rawText = colMap["text"].orEmpty()

                            // Skip ASS vector drawing commands (\p1..\p4) — they are raw path coordinates, not readable text
                            if (assDrawingModeRegex.containsMatchIn(rawText)) continue

                            val tagContents = assTagBlockRegex.findAll(rawText)
                                .map { it.groupValues[1] }
                                .joinToString("")

                            val posMatch = assPosRegex.find(tagContents)
                            val moveMatch = assMoveRegex.find(tagContents)
                            var posX: Float? = null
                            var posY: Float? = null
                            var moveEndX: Float? = null
                            var moveEndY: Float? = null
                            var moveT1 = 0L
                            var moveT2 = 0L

                            if (moveMatch != null) {
                                posX = moveMatch.groupValues[1].toFloatOrNull()
                                posY = moveMatch.groupValues[2].toFloatOrNull()
                                moveEndX = moveMatch.groupValues[3].toFloatOrNull()
                                moveEndY = moveMatch.groupValues[4].toFloatOrNull()
                                moveT1 = moveMatch.groupValues[5].toLongOrNull() ?: 0L
                                moveT2 = moveMatch.groupValues[6].toLongOrNull() ?: 0L
                            } else if (posMatch != null) {
                                posX = posMatch.groupValues[1].toFloatOrNull()
                                posY = posMatch.groupValues[2].toFloatOrNull()
                            }

                            if (posX != null) maxCoordX = max(maxCoordX, posX)
                            if (posY != null) maxCoordY = max(maxCoordY, posY)
                            if (moveEndX != null) maxCoordX = max(maxCoordX, moveEndX)
                            if (moveEndY != null) maxCoordY = max(maxCoordY, moveEndY)

                            val alignment = assAlignRegex.find(tagContents)?.groupValues?.getOrNull(1)?.toIntOrNull()
                                ?: assLegacyAlignRegex.find(tagContents)?.groupValues?.getOrNull(1)?.toIntOrNull()
                                    ?.let { mapLegacySsaAlignment(it) }
                                ?: baseStyle.alignment

                            val isItalic = when {
                                tagContents.contains("\\i1", ignoreCase = true) -> true
                                tagContents.contains("\\i0", ignoreCase = true) -> false
                                else -> baseStyle.isItalic
                            }
                            val isBold = when {
                                tagContents.contains("\\b1", ignoreCase = true) -> true
                                tagContents.contains("\\b0", ignoreCase = true) -> false
                                else -> baseStyle.isBold
                            }
                            val isUnderline = when {
                                tagContents.contains("\\u1", ignoreCase = true) -> true
                                tagContents.contains("\\u0", ignoreCase = true) -> false
                                else -> baseStyle.isUnderline
                            }
                            val isStrikeOut = when {
                                tagContents.contains("\\s1", ignoreCase = true) -> true
                                tagContents.contains("\\s0", ignoreCase = true) -> false
                                else -> baseStyle.isStrikeOut
                            }

                            val primaryColor = assPrimaryColorRegex.find(tagContents)?.groupValues?.getOrNull(1)
                                ?.let { parseAssHexColor(it) } ?: baseStyle.primaryColor
                            val outlineColor = assOutlineColorRegex.find(tagContents)?.groupValues?.getOrNull(1)
                                ?.let { parseAssHexColor(it) } ?: baseStyle.outlineColor
                            val backColor = assBackColorRegex.find(tagContents)?.groupValues?.getOrNull(1)
                                ?.let { parseAssHexColor(it) } ?: baseStyle.backColor
                            val alphaFactor = assAlphaRegex.find(tagContents)?.groupValues?.getOrNull(1)
                                ?.toIntOrNull(16)?.let { assAlpha -> 1f - (assAlpha / 255f) } ?: 1f

                            val fontSizeAss = assFontSizeRegex.find(tagContents)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                                ?: baseStyle.fontSize
                            val borderWidthAss = assBorderRegex.find(tagContents)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                                ?: baseStyle.borderWidth
                            val shadowDepthAss = assShadowRegex.find(tagContents)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                                ?: baseStyle.shadowDepth
                            val rotationZDeg = assRotationRegex.find(tagContents)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                                ?: 0f

                            val eventMarginL = colMap["marginl"]?.toFloatOrNull()?.takeIf { it > 0f } ?: baseStyle.marginL
                            val eventMarginR = colMap["marginr"]?.toFloatOrNull()?.takeIf { it > 0f } ?: baseStyle.marginR
                            val eventMarginV = colMap["marginv"]?.toFloatOrNull()?.takeIf { it > 0f } ?: baseStyle.marginV

                            val cleanText = rawText
                                .replace(assTagBlockRegex, "")
                                .replace("\\N", "\n")
                                .replace("\\n", "\n")
                                .replace("\\h", " ")
                                .trim()

                            if (cleanText.isNotEmpty()) {
                                cues.add(
                                    SubtitleCue(
                                        startMs = startMs,
                                        endMs = endMs,
                                        text = cleanText,
                                        isItalic = isItalic,
                                        isBold = isBold,
                                        isUnderline = isUnderline,
                                        isStrikeOut = isStrikeOut,
                                        inlineColor = primaryColor,
                                        outlineColor = outlineColor,
                                        backColor = backColor,
                                        styleName = styleName,
                                        alignment = alignment,
                                        posX = posX,
                                        posY = posY,
                                        moveEndX = moveEndX,
                                        moveEndY = moveEndY,
                                        moveStartOffsetMs = moveT1,
                                        moveEndOffsetMs = moveT2,
                                        fontSizeAss = fontSizeAss,
                                        borderWidthAss = borderWidthAss,
                                        shadowDepthAss = shadowDepthAss,
                                        rotationZDeg = rotationZDeg,
                                        alphaFactor = alphaFactor.coerceIn(0f, 1f),
                                        marginL = eventMarginL,
                                        marginR = eventMarginR,
                                        marginV = eventMarginV,
                                        layer = layer
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        // Fallback PlayRes inference if script omitted PlayResX/PlayResY
        val resolvedResX = when {
            playResX > 1f -> playResX
            maxCoordX > 1280f -> 1920f
            maxCoordX > 384f -> 1280f
            else -> 384f
        }
        val resolvedResY = when {
            playResY > 1f -> playResY
            maxCoordY > 720f -> 1080f
            maxCoordY > 288f -> 720f
            else -> 288f
        }

        return LoadedSubtitleTrack(
            name = trackName,
            format = SubtitleFormat.ASS,
            cues = cues.sortedBy { it.startMs },
            playResX = resolvedResX,
            playResY = resolvedResY,
            styles = styles
        )
    }

    private fun splitAssFields(payload: String, maxFields: Int): List<String> {
        if (maxFields <= 1) return listOf(payload)
        val result = ArrayList<String>(maxFields)
        var start = 0
        var commas = 0
        for (i in payload.indices) {
            if (payload[i] == ',' && commas < maxFields - 1) {
                result.add(payload.substring(start, i).trim())
                start = i + 1
                commas++
            }
        }
        result.add(payload.substring(start))
        return result
    }

    private fun mapLegacySsaAlignment(ssa: Int): Int = when (ssa) {
        1 -> 1
        2 -> 2
        3 -> 3
        5 -> 7
        6 -> 8
        7 -> 9
        9 -> 4
        10 -> 5
        11 -> 6
        else -> 2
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
            val isUnderline = rawBody.contains("<u>", ignoreCase = true)
            val alignMatch = assAlignRegex.find(rawBody)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 2
            val cleanText = rawBody
                .replace(assTagBlockRegex, "")
                .replace(htmlTagRegex, "")
                .trim()

            if (cleanText.isNotEmpty() && endMs > startMs) {
                cues.add(
                    SubtitleCue(
                        startMs = startMs,
                        endMs = endMs,
                        text = cleanText,
                        isItalic = isItalic,
                        isBold = isBold,
                        isUnderline = isUnderline,
                        alignment = alignMatch
                    )
                )
            }
        }
        return cues.sortedBy { it.startMs }
    }

    private fun parseAssTimestamp(ts: String): Long {
        val parts = ts.trim().split(":", ".")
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

    private fun parseAssStyleColor(raw: String?): Color? {
        if (raw.isNullOrBlank()) return null
        val hex = raw.trim().removePrefix("&H").removePrefix("&h").removeSuffix("&")
        return parseAssHexColor(hex)
    }

    private fun parseAssHexColor(hexRaw: String): Color? {
        return try {
            val clean = hexRaw.trim()
            when (clean.length) {
                6 -> {
                    val b = clean.substring(0, 2).toInt(16)
                    val g = clean.substring(2, 4).toInt(16)
                    val r = clean.substring(4, 6).toInt(16)
                    Color(red = r, green = g, blue = b, alpha = 255)
                }
                8 -> {
                    val assAlpha = clean.substring(0, 2).toInt(16) // 00 = opaque, FF = transparent
                    val alpha = (255 - assAlpha).coerceIn(0, 255)
                    val b = clean.substring(2, 4).toInt(16)
                    val g = clean.substring(4, 6).toInt(16)
                    val r = clean.substring(6, 8).toInt(16)
                    Color(red = r, green = g, blue = b, alpha = alpha)
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Helper to clamp a positioned subtitle cue's screen anchor slightly inside bounds
     * only if the ASS script placed coordinates far outside the active viewport.
     */
    fun clampFraction(v: Float): Float = min(1.05f, max(-0.05f, v))
}
