package com.example.media

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.data.model.VideoAspectMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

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
    val secondaryColor: Color? = null,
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
sealed interface AssVectorCommand {
    data class MoveTo(val x: Float, val y: Float) : AssVectorCommand
    data class LineTo(val x: Float, val y: Float) : AssVectorCommand
    data class CubicTo(
        val x1: Float, val y1: Float,
        val x2: Float, val y2: Float,
        val x3: Float, val y3: Float
    ) : AssVectorCommand
}

@Immutable
data class AssVectorDrawing(
    val scalePower: Int = 1, // \p1 => 1x, \p2 => /2, \p3 => /4, \p4 => /8
    val commands: List<AssVectorCommand> = emptyList()
)

@Immutable
data class AssFadeSpec(
    val isComplex: Boolean = false,
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    // Complex \fade(a1, a2, a3, t1, t2, t3, t4) — values 0..255 (ASS 0=opaque, 255=transparent)
    val a1: Int = 255,
    val a2: Int = 0,
    val a3: Int = 255,
    val t1: Long = 0L,
    val t2: Long = 0L,
    val t3: Long = 0L,
    val t4: Long = 0L
)

@Immutable
data class AssTransformSpec(
    val t1Ms: Long = 0L,
    val t2Ms: Long = 0L,
    val accel: Float = 1f,
    val targetScaleX: Float? = null,
    val targetScaleY: Float? = null,
    val targetRotationZ: Float? = null,
    val targetAlphaFactor: Float? = null,
    val targetPrimaryColor: Color? = null,
    val targetBorderWidth: Float? = null
)

@Immutable
data class AssClipRect(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val inverse: Boolean = false
)

@Immutable
data class KaraokeSyllable(
    val text: String,
    val startOffsetMs: Long,
    val durationMs: Long,
    val isSweep: Boolean = true // \kf / \K smooth wipe vs \k instant highlight
)

@Immutable
data class EvaluatedCueStyle(
    val alpha: Float,
    val scaleX: Float,
    val scaleY: Float,
    val rotationZDeg: Float,
    val primaryColor: Color?,
    val borderWidthAss: Float?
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
    val secondaryColor: Color? = null,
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
    val scaleXPercent: Float = 100f,
    val scaleYPercent: Float = 100f,
    val rotationZDeg: Float = 0f,
    val alphaFactor: Float = 1f,
    val marginL: Float? = null,
    val marginR: Float? = null,
    val marginV: Float? = null,
    val layer: Int = 0,
    // v1.0003 Advanced ASS Typesetting
    val vectorDrawing: AssVectorDrawing? = null,
    val fadeSpec: AssFadeSpec? = null,
    val transforms: List<AssTransformSpec> = emptyList(),
    val clipRect: AssClipRect? = null,
    val karaokeSyllables: List<KaraokeSyllable> = emptyList()
) {
    val isPositioned: Boolean get() = posX != null && posY != null
    val isVectorDrawing: Boolean get() = vectorDrawing != null && vectorDrawing.commands.isNotEmpty()
    val hasKaraoke: Boolean get() = karaokeSyllables.isNotEmpty()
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
    val scaleX: Float,
    val scaleY: Float
)

/**
 * Full-featured native subtitle engine supporting SubStation Alpha (.ass/.ssa), SubRip (.srt),
 * and WebVTT (.vtt) with:
 * - ASS [Script Info], [V4+ Styles], spatial positioning (\pos, \move, \an1..\an9, \frz)
 * - Vector Drawing Paths (\p1..\p4: m, l, b, n, s)
 * - Animated Tag Transforms (\t(t1, t2, accel, tags))
 * - Opacity Fades (\fad, \fade)
 * - Karaoke Sweeps (\k, \kf, \ko, \K)
 * - Rectangular Clip Masks (\clip, \iclip)
 * - Dual-subtitle resolution & aspect/crop-aware viewport coordinate projection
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
    private val assSecondaryColorRegex = Regex("""\\2c&H([0-9A-Fa-f]{6,8})&""", RegexOption.IGNORE_CASE)
    private val assOutlineColorRegex = Regex("""\\3c&H([0-9A-Fa-f]{6,8})&""", RegexOption.IGNORE_CASE)
    private val assBackColorRegex = Regex("""\\4c&H([0-9A-Fa-f]{6,8})&""", RegexOption.IGNORE_CASE)
    private val assAlphaRegex = Regex("""\\(?:1a|alpha)&H([0-9A-Fa-f]{2})&""", RegexOption.IGNORE_CASE)
    private val assFontSizeRegex = Regex("""\\fs(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val assBorderRegex = Regex("""\\(?:x|y)?bord(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val assShadowRegex = Regex("""\\(?:x|y)?shad(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val assRotationRegex = Regex("""\\frz?(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val assScaleXRegex = Regex("""\\fscx(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val assScaleYRegex = Regex("""\\fscy(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val assDrawingModeRegex = Regex("""\\p([1-4])""", RegexOption.IGNORE_CASE)
    private val assFadRegex = Regex("""\\fad\(\s*(\d+)\s*,\s*(\d+)\s*\)""", RegexOption.IGNORE_CASE)
    private val assFadeComplexRegex = Regex(
        """\\fade\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*\)""",
        RegexOption.IGNORE_CASE
    )
    private val assTransformRegex = Regex("""\\t\(([^)]+)\)""", RegexOption.IGNORE_CASE)
    private val assClipRectRegex = Regex(
        """\\(i?)clip\(\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*\)""",
        RegexOption.IGNORE_CASE
    )
    private val assKaraokeTagRegex = Regex("""\\(kf|ko|K|k)(\d+)""")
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
            .distinctBy { "${it.text.trim()}|${it.alignment}|${it.posX}|${it.posY}|${it.isVectorDrawing}" }
            .sortedBy { it.layer }
    }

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

    fun resolveSecondaryCues(
        subtitlesEnabled: Boolean,
        dualEnabled: Boolean,
        secondaryTrack: LoadedSubtitleTrack?,
        positionMs: Long,
        syncOffsetMs: Long
    ): List<SubtitleCue> {
        if (!subtitlesEnabled || !dualEnabled || secondaryTrack == null) return emptyList()
        return activeCuesAt(secondaryTrack, positionMs, syncOffsetMs)
            .filterNot { it.isVectorDrawing }
            .map { cue -> cue.copy(alignment = 8, posX = null, posY = null) }
    }

    /**
     * Evaluates time-dependent ASS properties (\fad, \fade, \t animated transforms)
     * for [cue] at [playbackMs].
     */
    fun evaluateDynamicStyle(cue: SubtitleCue, playbackMs: Long): EvaluatedCueStyle {
        val elapsedMs = (playbackMs - cue.startMs).coerceAtLeast(0L)
        val durationMs = (cue.endMs - cue.startMs).coerceAtLeast(1L)

        var alpha = cue.alphaFactor
        var scaleX = cue.scaleXPercent / 100f
        var scaleY = cue.scaleYPercent / 100f
        var rotation = cue.rotationZDeg
        var color = cue.inlineColor
        var border = cue.borderWidthAss

        // Apply \t(...) animated transforms
        for (tr in cue.transforms) {
            val tStart = tr.t1Ms
            val tEnd = if (tr.t2Ms > tStart) tr.t2Ms else durationMs
            val rawProgress = ((elapsedMs - tStart).toFloat() / (tEnd - tStart).coerceAtLeast(1L).toFloat())
                .coerceIn(0f, 1f)
            val eased = if (abs(tr.accel - 1f) > 0.01f && tr.accel > 0f) {
                rawProgress.toDouble().pow(tr.accel.toDouble()).toFloat()
            } else {
                rawProgress
            }
            if (tr.targetScaleX != null) {
                scaleX = lerp(scaleX, tr.targetScaleX / 100f, eased)
            }
            if (tr.targetScaleY != null) {
                scaleY = lerp(scaleY, tr.targetScaleY / 100f, eased)
            }
            if (tr.targetRotationZ != null) {
                rotation = lerp(rotation, tr.targetRotationZ, eased)
            }
            if (tr.targetAlphaFactor != null) {
                alpha = lerp(alpha, tr.targetAlphaFactor, eased)
            }
            if (tr.targetBorderWidth != null && border != null) {
                border = lerp(border, tr.targetBorderWidth, eased)
            }
            if (tr.targetPrimaryColor != null && color != null) {
                color = lerpColor(color, tr.targetPrimaryColor, eased)
            } else if (tr.targetPrimaryColor != null && eased > 0.5f) {
                color = tr.targetPrimaryColor
            }
        }

        // Apply \fad / \fade opacity envelope
        val fade = cue.fadeSpec
        if (fade != null) {
            val fadeMultiplier = if (!fade.isComplex) {
                val inMult = if (fade.fadeInMs > 0L && elapsedMs < fade.fadeInMs) {
                    (elapsedMs.toFloat() / fade.fadeInMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    1f
                }
                val remainingMs = (durationMs - elapsedMs).coerceAtLeast(0L)
                val outMult = if (fade.fadeOutMs > 0L && remainingMs < fade.fadeOutMs) {
                    (remainingMs.toFloat() / fade.fadeOutMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    1f
                }
                min(inMult, outMult)
            } else {
                val assAlpha = when {
                    elapsedMs <= fade.t1 -> fade.a1.toFloat()
                    elapsedMs < fade.t2 -> lerp(
                        fade.a1.toFloat(),
                        fade.a2.toFloat(),
                        (elapsedMs - fade.t1).toFloat() / (fade.t2 - fade.t1).coerceAtLeast(1L).toFloat()
                    )
                    elapsedMs <= fade.t3 -> fade.a2.toFloat()
                    elapsedMs < fade.t4 -> lerp(
                        fade.a2.toFloat(),
                        fade.a3.toFloat(),
                        (elapsedMs - fade.t3).toFloat() / (fade.t4 - fade.t3).coerceAtLeast(1L).toFloat()
                    )
                    else -> fade.a3.toFloat()
                }
                (1f - (assAlpha / 255f)).coerceIn(0f, 1f)
            }
            alpha *= fadeMultiplier
        }

        return EvaluatedCueStyle(
            alpha = alpha.coerceIn(0f, 1f),
            scaleX = scaleX.coerceIn(0.1f, 5f),
            scaleY = scaleY.coerceIn(0.1f, 5f),
            rotationZDeg = rotation,
            primaryColor = color,
            borderWidthAss = border
        )
    }

    /**
     * Parses ASS vector drawing commands (`m`, `l`, `b`, `n`, `s`) into structured [AssVectorCommand]s.
     */
    fun parseAssVectorCommands(rawPathBody: String): List<AssVectorCommand> {
        val tokens = rawPathBody.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        val commands = mutableListOf<AssVectorCommand>()
        var mode = ""
        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i].lowercase()
            if (tok.length == 1 && tok[0] in setOf('m', 'n', 'l', 'b', 's', 'p', 'c')) {
                mode = tok
                i++
                continue
            }
            when (mode) {
                "m", "n" -> {
                    val x = tokens.getOrNull(i)?.toFloatOrNull()
                    val y = tokens.getOrNull(i + 1)?.toFloatOrNull()
                    if (x != null && y != null) {
                        commands.add(AssVectorCommand.MoveTo(x, y))
                        i += 2
                    } else {
                        i++
                    }
                }
                "l", "s", "p" -> {
                    val x = tokens.getOrNull(i)?.toFloatOrNull()
                    val y = tokens.getOrNull(i + 1)?.toFloatOrNull()
                    if (x != null && y != null) {
                        commands.add(AssVectorCommand.LineTo(x, y))
                        i += 2
                    } else {
                        i++
                    }
                }
                "b" -> {
                    val x1 = tokens.getOrNull(i)?.toFloatOrNull()
                    val y1 = tokens.getOrNull(i + 1)?.toFloatOrNull()
                    val x2 = tokens.getOrNull(i + 2)?.toFloatOrNull()
                    val y2 = tokens.getOrNull(i + 3)?.toFloatOrNull()
                    val x3 = tokens.getOrNull(i + 4)?.toFloatOrNull()
                    val y3 = tokens.getOrNull(i + 5)?.toFloatOrNull()
                    if (x1 != null && y1 != null && x2 != null && y2 != null && x3 != null && y3 != null) {
                        commands.add(AssVectorCommand.CubicTo(x1, y1, x2, y2, x3, y3))
                        i += 6
                    } else {
                        i++
                    }
                }
                else -> i++
            }
        }
        return commands
    }

    /**
     * Parses ASS karaoke syllables (`{\k45}Ku{\kf60}ro`) into sequential timed syllables.
     */
    fun parseKaraokeSyllables(rawText: String): List<KaraokeSyllable> {
        if (!assKaraokeTagRegex.containsMatchIn(rawText)) return emptyList()
        val syllables = mutableListOf<KaraokeSyllable>()
        var curOffsetMs = 0L
        var lastIndex = 0
        var pendingDurMs = 0L
        var pendingSweep = true
        var sawFirst = false

        val blockMatches = assTagBlockRegex.findAll(rawText).toList()
        for (match in blockMatches) {
            val textBefore = rawText.substring(lastIndex, match.range.first)
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .replace("\\h", " ")
            if (sawFirst && textBefore.isNotEmpty()) {
                syllables.add(
                    KaraokeSyllable(
                        text = textBefore,
                        startOffsetMs = curOffsetMs,
                        durationMs = pendingDurMs.coerceAtLeast(10L),
                        isSweep = pendingSweep
                    )
                )
                curOffsetMs += pendingDurMs
            } else if (!sawFirst && textBefore.isNotEmpty()) {
                syllables.add(
                    KaraokeSyllable(
                        text = textBefore,
                        startOffsetMs = 0L,
                        durationMs = 1L,
                        isSweep = false
                    )
                )
            }

            val kMatch = assKaraokeTagRegex.find(match.groupValues[1])
            if (kMatch != null) {
                val tag = kMatch.groupValues[1]
                val centis = kMatch.groupValues[2].toLongOrNull() ?: 0L
                pendingDurMs = centis * 10L
                pendingSweep = tag == "kf" || tag == "K"
                sawFirst = true
            }
            lastIndex = match.range.last + 1
        }

        val tailText = rawText.substring(lastIndex)
            .replace("\\N", "\n")
            .replace("\\n", "\n")
            .replace("\\h", " ")
        if (sawFirst && tailText.isNotEmpty()) {
            syllables.add(
                KaraokeSyllable(
                    text = tailText,
                    startOffsetMs = curOffsetMs,
                    durationMs = pendingDurMs.coerceAtLeast(10L),
                    isSweep = pendingSweep
                )
            )
        }
        return syllables
    }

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
            scaleX = scaleX,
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
                            styleFormatColumns = line.substringAfter(":").split(",").map { it.trim() }
                        }
                        line.startsWith("Style:", ignoreCase = true) -> {
                            val values = line.substringAfter(":").split(",").map { it.trim() }
                            val colMap = styleFormatColumns.indices.associate { idx ->
                                styleFormatColumns[idx].lowercase() to values.getOrElse(idx) { "" }
                            }
                            val name = colMap["name"]?.ifBlank { "Default" } ?: "Default"
                            val style = AssStyleDefinition(
                                name = name,
                                fontName = colMap["fontname"].orEmpty(),
                                fontSize = colMap["fontsize"]?.toFloatOrNull() ?: 20f,
                                primaryColor = parseAssStyleColor(colMap["primarycolour"]),
                                secondaryColor = parseAssStyleColor(colMap["secondarycolour"]),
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
                            eventFormatColumns = line.substringAfter(":").split(",").map { it.trim() }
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

                            val tagContents = assTagBlockRegex.findAll(rawText)
                                .map { it.groupValues[1] }
                                .joinToString("")

                            // Strip \t(...) contents when reading base tags so targets don't overwrite initial state
                            val baseTagContents = assTransformRegex.replace(tagContents, "")

                            val posMatch = assPosRegex.find(baseTagContents)
                            val moveMatch = assMoveRegex.find(baseTagContents)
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

                            val alignment = assAlignRegex.find(baseTagContents)?.groupValues?.getOrNull(1)?.toIntOrNull()
                                ?: assLegacyAlignRegex.find(baseTagContents)?.groupValues?.getOrNull(1)?.toIntOrNull()
                                    ?.let { mapLegacySsaAlignment(it) }
                                ?: baseStyle.alignment

                            val isItalic = when {
                                baseTagContents.contains("\\i1", ignoreCase = true) -> true
                                baseTagContents.contains("\\i0", ignoreCase = true) -> false
                                else -> baseStyle.isItalic
                            }
                            val isBold = when {
                                baseTagContents.contains("\\b1", ignoreCase = true) -> true
                                baseTagContents.contains("\\b0", ignoreCase = true) -> false
                                else -> baseStyle.isBold
                            }
                            val isUnderline = when {
                                baseTagContents.contains("\\u1", ignoreCase = true) -> true
                                baseTagContents.contains("\\u0", ignoreCase = true) -> false
                                else -> baseStyle.isUnderline
                            }
                            val isStrikeOut = when {
                                baseTagContents.contains("\\s1", ignoreCase = true) -> true
                                baseTagContents.contains("\\s0", ignoreCase = true) -> false
                                else -> baseStyle.isStrikeOut
                            }

                            val primaryColor = assPrimaryColorRegex.find(baseTagContents)?.groupValues?.getOrNull(1)
                                ?.let { parseAssHexColor(it) } ?: baseStyle.primaryColor
                            val secondaryColor = assSecondaryColorRegex.find(baseTagContents)?.groupValues?.getOrNull(1)
                                ?.let { parseAssHexColor(it) } ?: baseStyle.secondaryColor
                            val outlineColor = assOutlineColorRegex.find(baseTagContents)?.groupValues?.getOrNull(1)
                                ?.let { parseAssHexColor(it) } ?: baseStyle.outlineColor
                            val backColor = assBackColorRegex.find(baseTagContents)?.groupValues?.getOrNull(1)
                                ?.let { parseAssHexColor(it) } ?: baseStyle.backColor
                            val alphaFactor = assAlphaRegex.find(baseTagContents)?.groupValues?.getOrNull(1)
                                ?.toIntOrNull(16)?.let { assAlpha -> 1f - (assAlpha / 255f) } ?: 1f

                            val fontSizeAss = assFontSizeRegex.find(baseTagContents)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                                ?: baseStyle.fontSize
                            val borderWidthAss = assBorderRegex.find(baseTagContents)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                                ?: baseStyle.borderWidth
                            val shadowDepthAss = assShadowRegex.find(baseTagContents)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                                ?: baseStyle.shadowDepth
                            val scaleXPercent = assScaleXRegex.find(baseTagContents)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                                ?: 100f
                            val scaleYPercent = assScaleYRegex.find(baseTagContents)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                                ?: 100f
                            val rotationZDeg = assRotationRegex.find(baseTagContents)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                                ?: 0f

                            // Parse \fad / \fade
                            val fadeSpec = parseFadeSpec(baseTagContents)

                            // Parse \t(...) animated transforms
                            val transforms = parseTransformSpecs(tagContents)

                            // Parse \clip / \iclip
                            val clipRect = assClipRectRegex.find(baseTagContents)?.let { cm ->
                                AssClipRect(
                                    x1 = cm.groupValues[2].toFloatOrNull() ?: 0f,
                                    y1 = cm.groupValues[3].toFloatOrNull() ?: 0f,
                                    x2 = cm.groupValues[4].toFloatOrNull() ?: 0f,
                                    y2 = cm.groupValues[5].toFloatOrNull() ?: 0f,
                                    inverse = cm.groupValues[1].equals("i", ignoreCase = true)
                                )
                            }

                            val eventMarginL = colMap["marginl"]?.toFloatOrNull()?.takeIf { it > 0f } ?: baseStyle.marginL
                            val eventMarginR = colMap["marginr"]?.toFloatOrNull()?.takeIf { it > 0f } ?: baseStyle.marginR
                            val eventMarginV = colMap["marginv"]?.toFloatOrNull()?.takeIf { it > 0f } ?: baseStyle.marginV

                            val cleanBody = rawText
                                .replace(assTagBlockRegex, "")
                                .replace("\\N", "\n")
                                .replace("\\n", "\n")
                                .replace("\\h", " ")
                                .trim()

                            // Check if this Dialogue line is an ASS Vector Drawing (\p1..4)
                            val drawingMatch = assDrawingModeRegex.find(baseTagContents)
                            val vectorDrawing = if (drawingMatch != null) {
                                val power = drawingMatch.groupValues[1].toIntOrNull()?.coerceIn(1, 4) ?: 1
                                val cmds = parseAssVectorCommands(cleanBody)
                                if (cmds.isNotEmpty()) AssVectorDrawing(scalePower = power, commands = cmds) else null
                            } else {
                                null
                            }

                            val karaokeSyllables = if (vectorDrawing == null) {
                                parseKaraokeSyllables(rawText)
                            } else {
                                emptyList()
                            }

                            if (cleanBody.isNotEmpty() || vectorDrawing != null) {
                                cues.add(
                                    SubtitleCue(
                                        startMs = startMs,
                                        endMs = endMs,
                                        text = if (vectorDrawing != null) "" else cleanBody,
                                        isItalic = isItalic,
                                        isBold = isBold,
                                        isUnderline = isUnderline,
                                        isStrikeOut = isStrikeOut,
                                        inlineColor = primaryColor,
                                        secondaryColor = secondaryColor,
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
                                        scaleXPercent = scaleXPercent,
                                        scaleYPercent = scaleYPercent,
                                        rotationZDeg = rotationZDeg,
                                        alphaFactor = alphaFactor.coerceIn(0f, 1f),
                                        marginL = eventMarginL,
                                        marginR = eventMarginR,
                                        marginV = eventMarginV,
                                        layer = layer,
                                        vectorDrawing = vectorDrawing,
                                        fadeSpec = fadeSpec,
                                        transforms = transforms,
                                        clipRect = clipRect,
                                        karaokeSyllables = karaokeSyllables
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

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

    private fun parseFadeSpec(tags: String): AssFadeSpec? {
        assFadeComplexRegex.find(tags)?.let { m ->
            return AssFadeSpec(
                isComplex = true,
                a1 = (m.groupValues[1].toIntOrNull() ?: 255).coerceIn(0, 255),
                a2 = (m.groupValues[2].toIntOrNull() ?: 0).coerceIn(0, 255),
                a3 = (m.groupValues[3].toIntOrNull() ?: 255).coerceIn(0, 255),
                t1 = m.groupValues[4].toLongOrNull() ?: 0L,
                t2 = m.groupValues[5].toLongOrNull() ?: 0L,
                t3 = m.groupValues[6].toLongOrNull() ?: 0L,
                t4 = m.groupValues[7].toLongOrNull() ?: 0L
            )
        }
        assFadRegex.find(tags)?.let { m ->
            return AssFadeSpec(
                isComplex = false,
                fadeInMs = m.groupValues[1].toLongOrNull() ?: 0L,
                fadeOutMs = m.groupValues[2].toLongOrNull() ?: 0L
            )
        }
        return null
    }

    private fun parseTransformSpecs(tagContents: String): List<AssTransformSpec> {
        val list = mutableListOf<AssTransformSpec>()
        assTransformRegex.findAll(tagContents).forEach { m ->
            val inside = m.groupValues[1].trim()
            val parts = inside.split(",").map { it.trim() }
            val (t1, t2, accel, modifierTags) = when (parts.size) {
                1 -> Quad(0L, 0L, 1f, parts[0])
                2 -> Quad(0L, 0L, parts[0].toFloatOrNull() ?: 1f, parts[1])
                3 -> Quad(parts[0].toLongOrNull() ?: 0L, parts[1].toLongOrNull() ?: 0L, 1f, parts[2])
                else -> Quad(
                    parts[0].toLongOrNull() ?: 0L,
                    parts[1].toLongOrNull() ?: 0L,
                    parts[2].toFloatOrNull() ?: 1f,
                    parts.drop(3).joinToString(",")
                )
            }
            val targetScaleX = assScaleXRegex.find(modifierTags)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            val targetScaleY = assScaleYRegex.find(modifierTags)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            val targetRot = assRotationRegex.find(modifierTags)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            val targetAlpha = assAlphaRegex.find(modifierTags)?.groupValues?.getOrNull(1)
                ?.toIntOrNull(16)?.let { 1f - (it / 255f) }
            val targetColor = assPrimaryColorRegex.find(modifierTags)?.groupValues?.getOrNull(1)
                ?.let { parseAssHexColor(it) }
            val targetBorder = assBorderRegex.find(modifierTags)?.groupValues?.getOrNull(1)?.toFloatOrNull()

            if (targetScaleX != null || targetScaleY != null || targetRot != null ||
                targetAlpha != null || targetColor != null || targetBorder != null
            ) {
                list.add(
                    AssTransformSpec(
                        t1Ms = t1,
                        t2Ms = t2,
                        accel = accel,
                        targetScaleX = targetScaleX,
                        targetScaleY = targetScaleY,
                        targetRotationZ = targetRot,
                        targetAlphaFactor = targetAlpha,
                        targetPrimaryColor = targetColor,
                        targetBorderWidth = targetBorder
                    )
                )
            }
        }
        return list
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun lerpColor(a: Color, b: Color, t: Float): Color = Color(
        red = lerp(a.red, b.red, t).coerceIn(0f, 1f),
        green = lerp(a.green, b.green, t).coerceIn(0f, 1f),
        blue = lerp(a.blue, b.blue, t).coerceIn(0f, 1f),
        alpha = lerp(a.alpha, b.alpha, t).coerceIn(0f, 1f)
    )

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
        1 -> 1; 2 -> 2; 3 -> 3
        5 -> 7; 6 -> 8; 7 -> 9
        9 -> 4; 10 -> 5; 11 -> 6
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
                    val assAlpha = clean.substring(0, 2).toInt(16)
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

    fun clampFraction(v: Float): Float = min(1.05f, max(-0.05f, v))
}
