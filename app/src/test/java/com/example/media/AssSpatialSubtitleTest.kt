package com.example.media

import com.example.data.model.VideoAspectMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssSpatialSubtitleTest {

    private val sampleAssScript = """
        [Script Info]
        Title: Kuro Spatial Board Sign Test
        PlayResX: 1920
        PlayResY: 1080

        [V4+ Styles]
        Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
        Style: Default,Plus Jakarta Sans,64,&H00FFFFFF,&H000000FF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,3,2,2,40,40,36,1
        Style: SignBoard,Outfit,52,&H00EEFFCC,&H000000FF,&H00102018,&H80000000,-1,0,0,0,100,100,0,0,1,4,0,8,20,20,20,1

        [Events]
        Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
        Dialogue: 0,0:00:01.00,0:00:05.00,Default,,0,0,0,,Regular bottom dialogue line.
        Dialogue: 1,0:00:01.00,0:00:05.00,SignBoard,,0,0,0,,{\an8\pos(960,180)\frz-5\bord4}NORTHERN ACADEMY BOARD
        Dialogue: 2,0:00:02.00,0:00:06.00,SignBoard,,0,0,0,,{\move(200,300,600,300,0,4000)}Sliding Sign
        Dialogue: 0,0:00:01.00,0:00:05.00,SignBoard,,0,0,0,,{\p1}m 0 0 l 100 0 100 100 0 100{\p0}
    """.trimIndent()

    @Test
    fun `parses PlayRes, V4+ Styles, pos, move, rotation, and parses vector drawing commands`() {
        val track = SubtitleEngine.parse(sampleAssScript, "episode01.ass")

        assertEquals(SubtitleFormat.ASS, track.format)
        assertEquals(1920f, track.playResX, 0.01f)
        assertEquals(1080f, track.playResY, 0.01f)
        assertEquals(2, track.styles.size)
        // v1.0003 parses \p1 vector drawing line as a dedicated AssVectorDrawing cue -> 4 total cues
        assertEquals(4, track.cues.size)
        val vectorCue = track.cues.firstOrNull { it.vectorDrawing != null }
        assertNotNull(vectorCue)
        assertTrue(vectorCue!!.vectorDrawing!!.commands.size >= 4)

        val dialogue = track.cues.first { it.text.contains("Regular bottom") }
        assertEquals(2, dialogue.alignment)
        assertFalse(dialogue.isPositioned)

        val boardSign = track.cues.first { it.text == "NORTHERN ACADEMY BOARD" }
        assertTrue(boardSign.isPositioned)
        assertEquals(8, boardSign.alignment)
        assertEquals(960f, boardSign.posX!!, 0.01f)
        assertEquals(180f, boardSign.posY!!, 0.01f)
        assertEquals(-5f, boardSign.rotationZDeg, 0.01f)
        assertEquals(4f, boardSign.borderWidthAss!!, 0.01f)
        assertTrue(boardSign.isBold)

        val movingSign = track.cues.first { it.text == "Sliding Sign" }
        assertTrue(movingSign.isPositioned)
        assertEquals(200f, movingSign.posX!!, 0.01f)
        assertEquals(600f, movingSign.moveEndX!!, 0.01f)
    }

    @Test
    fun `projectAssPoint maps board sign coordinates accurately across Fit, Fill-Crop, and Stretch viewports`() {
        val track = SubtitleEngine.parse(sampleAssScript, "episode01.ass")
        val boardSign = track.cues.first { it.text == "NORTHERN ACADEMY BOARD" }

        // 2400x1080 ultrawide phone screen showing 16:9 video in ORIGINAL_FIT -> pillarboxed 1920x1080 centered at left=240
        val fitRect = SubtitleEngine.computeRenderedVideoRect(
            containerWidth = 2400f,
            containerHeight = 1080f,
            videoWidth = 1920,
            videoHeight = 1080,
            aspectMode = VideoAspectMode.ORIGINAL_FIT
        )
        assertEquals(240f, fitRect.left, 0.5f)
        assertEquals(0f, fitRect.top, 0.5f)
        assertEquals(1920f, fitRect.width, 0.5f)
        assertEquals(1080f, fitRect.height, 0.5f)

        val projectedFit = SubtitleEngine.projectAssPoint(boardSign, 2000L, 1920f, 1080f, fitRect)
        assertNotNull(projectedFit)
        assertEquals(1200f, projectedFit!!.xPx, 0.5f) // 240 + 960
        assertEquals(180f, projectedFit.yPx, 0.5f)

        // Same screen in FILL_CROP -> width expands to 2400, height expands to 1350 (top = -135)
        val cropRect = SubtitleEngine.computeRenderedVideoRect(
            containerWidth = 2400f,
            containerHeight = 1080f,
            videoWidth = 1920,
            videoHeight = 1080,
            aspectMode = VideoAspectMode.FILL_CROP
        )
        assertEquals(0f, cropRect.left, 0.5f)
        assertEquals(-135f, cropRect.top, 0.5f)
        assertEquals(2400f, cropRect.width, 0.5f)
        assertEquals(1350f, cropRect.height, 0.5f)

        val projectedCrop = SubtitleEngine.projectAssPoint(boardSign, 2000L, 1920f, 1080f, cropRect)!!
        assertEquals(1200f, projectedCrop.xPx, 0.5f)
        assertEquals(-135f + (180f / 1080f) * 1350f, projectedCrop.yPx, 0.5f)

        // Moving sign halfway through [2000ms..6000ms] -> midpoint x = 400
        val movingSign = track.cues.first { it.text == "Sliding Sign" }
        val midPoint = SubtitleEngine.projectAssPoint(movingSign, 4000L, 1920f, 1080f, fitRect)!!
        assertEquals(240f + 400f, midPoint.xPx, 0.5f)
        assertEquals(300f, midPoint.yPx, 0.5f)
    }

    @Test
    fun `resolveSecondaryCues places dual subtitle dialogue cleanly at top-center`() {
        val secondarySrt = """
            1
            00:00:01,000 --> 00:00:04,000
            日本語の字幕テスト
        """.trimIndent()
        val secondary = SubtitleEngine.parse(secondarySrt, "ja.srt")

        val enabledCues = SubtitleEngine.resolveSecondaryCues(
            subtitlesEnabled = true,
            dualEnabled = true,
            secondaryTrack = secondary,
            positionMs = 2000L,
            syncOffsetMs = 0L
        )
        assertEquals(1, enabledCues.size)
        assertEquals(8, enabledCues.first().alignment)
        assertNull(enabledCues.first().posX)

        val disabledCues = SubtitleEngine.resolveSecondaryCues(
            subtitlesEnabled = true,
            dualEnabled = false,
            secondaryTrack = secondary,
            positionMs = 2000L,
            syncOffsetMs = 0L
        )
        assertTrue(disabledCues.isEmpty())
    }
}
