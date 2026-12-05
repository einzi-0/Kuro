package com.example.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.data.model.KuroThemePreset
import com.example.media.SubtitleEngine
import com.example.ui.theme.colorSchemeForPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class SubtitleAndThemeTest {

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = fg.luminance().toDouble()
        val l2 = bg.luminance().toDouble()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun resolveVisibleCues_neverDuplicatesExternalAndEmbeddedSubtitles() {
        val srt = """
            1
            00:00:01,000 --> 00:00:04,000
            Hello world
            
            2
            00:00:01,000 --> 00:00:04,000
            Hello world
        """.trimIndent()
        val externalTrack = SubtitleEngine.parse(srt, "episode.srt")

        // When external track is loaded, embedded text must NOT also appear, and duplicate lines collapse to 1
        val cues = SubtitleEngine.resolveVisibleCues(
            subtitlesEnabled = true,
            externalTrack = externalTrack,
            embeddedText = "Hello world\nHello world",
            positionMs = 2_000L,
            syncOffsetMs = 0L
        )
        assertEquals(1, cues.size)
        assertEquals("Hello world", cues.first().text)

        // When external track has no cue at timestamp, embedded subtitle renders once (deduplicated)
        val embeddedOnly = SubtitleEngine.resolveVisibleCues(
            subtitlesEnabled = true,
            externalTrack = null,
            embeddedText = "Line A\nLine A\nLine B",
            positionMs = 2_000L,
            syncOffsetMs = 0L
        )
        assertEquals(1, embeddedOnly.size)
        assertEquals("Line A\nLine B", embeddedOnly.first().text)

        // When subtitles are toggled off, returns empty
        val disabled = SubtitleEngine.resolveVisibleCues(
            subtitlesEnabled = false,
            externalTrack = externalTrack,
            embeddedText = "Embedded line",
            positionMs = 2_000L,
            syncOffsetMs = 0L
        )
        assertTrue(disabled.isEmpty())
    }

    @Test
    fun allFiveObsidianGlassThemePresets_meetWcagAaTextContrast() {
        KuroThemePreset.entries.forEach { preset ->
            val scheme = colorSchemeForPreset(preset)
            val bgContrast = contrastRatio(scheme.onBackground, scheme.background)
            val surfaceContrast = contrastRatio(scheme.onSurface, scheme.surface)
            val secondaryTextContrast = contrastRatio(scheme.onSurfaceVariant, scheme.surface)
            val primaryButtonContrast = contrastRatio(scheme.onPrimary, scheme.primary)
            val errorTextContrast = contrastRatio(scheme.onError, scheme.error)

            assertTrue("${preset.name} onBackground/background contrast ($bgContrast) < 4.5", bgContrast >= 4.5)
            assertTrue("${preset.name} onSurface/surface contrast ($surfaceContrast) < 4.5", surfaceContrast >= 4.5)
            assertTrue("${preset.name} onSurfaceVariant/surface contrast ($secondaryTextContrast) < 4.5", secondaryTextContrast >= 4.5)
            assertTrue("${preset.name} onPrimary/primary contrast ($primaryButtonContrast) < 4.5", primaryButtonContrast >= 4.5)
            assertTrue("${preset.name} onError/error contrast ($errorTextContrast) < 4.5", errorTextContrast >= 4.5)
        }
    }
}
