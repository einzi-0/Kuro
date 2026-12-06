package com.example

import com.example.data.crypto.KuroCrypto
import com.example.data.model.ChapterType
import com.example.data.model.DanmakuComment
import com.example.data.model.DanmakuConfig
import com.example.data.model.DanmakuMode
import com.example.data.model.MediaChapter
import com.example.data.model.VideoColorGrade
import com.example.data.model.VideoLutPreset
import com.example.data.s3.CloudAutoIndexer
import com.example.data.s3.UniversalS3Client
import com.example.media.AniSkipClient
import com.example.media.AssVectorCommand
import com.example.media.AuthoritativePlaybackState
import com.example.media.KuroLanHttpServer
import com.example.media.LrcLyricsEngine
import com.example.media.MkvChapterParser
import com.example.media.NtpClockCalibrator
import com.example.media.SubtitleEngine
import com.example.media.VideoGradingEngine
import com.example.media.WatchPartySyncEngine
import com.example.ui.components.DanmakuLaneScheduler
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator

class KuroV3EngineRegressionTest {

    // ─── TRACK 1: MKV/EBML CHAPTERS & ANISKIP ───

    @Test
    fun mkvChapterParser_extractsClassifiesAndRoundTripsBinaryEbmlChapters() {
        val syntheticMkv = buildSyntheticMkvWithChapters(
            listOf(
                Triple("Opening Theme", 0L, 90_000_000_000L),
                Triple("Part A: Journey Begins", 90_000_000_000L, 1_320_000_000_000L),
                Triple("Ending Credits", 1_320_000_000_000L, 1_410_000_000_000L)
            )
        )
        val chapters = MkvChapterParser.parseChapters(
            reader = MkvChapterParser.ByteArrayReader(syntheticMkv),
            durationHintMs = 1_420_000L
        )
        assertEquals(3, chapters.size)
        assertEquals(ChapterType.OPENING, chapters[0].type)
        assertEquals(0L, chapters[0].startMs)
        assertEquals(90_000L, chapters[0].endMs)
        assertEquals(ChapterType.CHAPTER, chapters[1].type)
        assertEquals(ChapterType.ENDING, chapters[2].type)
        assertEquals("MKV", chapters[0].source)

        val serialized = MkvChapterParser.serializeChapters(chapters)
        val restored = MkvChapterParser.deserializeChapters(serialized)
        assertEquals(chapters.size, restored.size)
        assertEquals(chapters[0].title, restored[0].title)
        assertEquals(chapters[2].type, restored[2].type)
    }

    @Test
    fun aniSkipClient_parsesOpEdAndRecapJson() {
        val json = """
            {
              "found": true,
              "results": [
                {"interval": {"startTime": 5.5, "endTime": 95.5}, "skipType": "op", "skipId": "op1"},
                {"interval": {"startTime": 1310.0, "endTime": 1400.0}, "skipType": "ed", "skipId": "ed1"},
                {"interval": {"startTime": 96.0, "endTime": 140.0}, "skipType": "recap", "skipId": "rc1"}
              ]
            }
        """.trimIndent()
        val chapters = AniSkipClient.parseAniSkipJson(json)
        assertEquals(3, chapters.size)
        assertEquals(ChapterType.OPENING, chapters[0].type)
        assertEquals(5_500L, chapters[0].startMs)
        assertEquals(95_500L, chapters[0].endMs)
        assertEquals(ChapterType.RECAP, chapters[1].type)
        assertEquals(ChapterType.ENDING, chapters[2].type)
    }

    // ─── TRACK 2: FULL ASS VECTOR, TRANSFORM, FADE, KARAOKE & CLIP ───

    @Test
    fun subtitleEngine_parsesAssVectorCommandsKaraokeFadeTransformAndClip() {
        val vectorCmds = SubtitleEngine.parseAssVectorCommands("m 0 0 l 100 0 100 50 b 80 80 20 80 0 50")
        assertTrue(vectorCmds.any { it is AssVectorCommand.MoveTo })
        assertTrue(vectorCmds.count { it is AssVectorCommand.LineTo } >= 2)
        assertTrue(vectorCmds.any { it is AssVectorCommand.CubicTo })

        val karaoke = SubtitleEngine.parseKaraokeSyllables("{\\k30}Ku{\\kf45}ro {\\ko25}Studio")
        assertEquals(3, karaoke.size)
        assertEquals("Ku", karaoke[0].text)
        assertEquals(0L, karaoke[0].startOffsetMs)
        assertEquals(300L, karaoke[0].durationMs)
        assertEquals(300L, karaoke[1].startOffsetMs)
        assertEquals(450L, karaoke[1].durationMs)
        assertTrue(karaoke[1].isSweep)

        val assScript = """
            [Script Info]
            PlayResX: 1920
            PlayResY: 1080
            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
            Style: Sign,Arial,48,&H00FFFFFF,&H0000FFFF,&H00000000,&H64000000,0,0,0,0,100,100,0,0,1,2,0,8,10,10,10,1
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:05.00,Sign,,0,0,0,,{\pos(960,200)\fad(1000,1000)\t(0,2000,\fscx200\frz90)\clip(100,50,1800,600)}Board Sign
            Dialogue: 1,0:00:01.00,0:00:05.00,Sign,,0,0,0,,{\p1\pos(500,500)}m 0 0 l 80 0 80 40 0 40
        """.trimIndent()
        val track = SubtitleEngine.parse(assScript, "Typeset.ass")
        assertEquals(2, track.cues.size)

        val signCue = track.cues[0]
        val clip = requireNotNull(signCue.clipRect)
        assertEquals(100f, clip.x1, 0.01f)
        assertEquals(1800f, clip.x2, 0.01f)

        // At t = 1500ms (500ms into cue), fad(1000,1000) alpha should be ~0.5
        val styleAtStart = SubtitleEngine.evaluateDynamicStyle(signCue, 1500L)
        assertEquals(0.5f, styleAtStart.alpha, 0.08f)

        // At t = 2000ms (1000ms into cue = midpoint of \t(0,2000,\fscx200\frz90))
        val styleAtMid = SubtitleEngine.evaluateDynamicStyle(signCue, 2000L)
        assertEquals(1.0f, styleAtMid.alpha, 0.05f)
        assertEquals(1.5f, styleAtMid.scaleX, 0.08f)
        assertEquals(45f, styleAtMid.rotationZDeg, 2.0f)

        // Vector cue parsed cleanly
        val vectorCue = track.cues[1]
        assertNotNull(vectorCue.vectorDrawing)
        assertTrue(vectorCue.vectorDrawing!!.commands.size >= 4)
    }

    // ─── TRACK 3: ZERO-CLOUD LAN WI-FI HTTP/1.1 RANGE SERVER ───

    @Test
    fun lanHttpServer_servesRange206Rejects403And416AndServesWebCompanion() {
        val payload = ByteArray(65_536) { i -> ((i * 31 + 7) and 0xFF).toByte() }
        val server = KuroLanHttpServer(context = null)
        val started = server.start(
            source = KuroLanHttpServer.ByteArrayStreamSource(payload, "video/mp4", "episode01.mp4"),
            title = "Kuro LAN Test",
            preferredPort = 0
        ).getOrThrow()

        try {
            server.updateSyncSnapshot(
                KuroLanHttpServer.SyncSnapshot(
                    title = "Kuro LAN Test",
                    playing = true,
                    positionMs = 42_000L,
                    durationMs = 120_000L,
                    playbackSpeed = 1.25f
                )
            )
            val port = started.port
            val token = started.sessionToken

            // 1. Invalid token -> 403 Forbidden
            val badConn = (URL("http://127.0.0.1:$port/stream?token=invalid").openConnection() as HttpURLConnection)
            assertEquals(403, badConn.responseCode)
            badConn.disconnect()

            // 2. Valid byte range -> 206 Partial Content with exact bytes
            val rangeConn = (URL("http://127.0.0.1:$port/stream?token=$token").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Range", "bytes=1024-2047")
            }
            assertEquals(206, rangeConn.responseCode)
            val body = rangeConn.inputStream.readBytes()
            rangeConn.disconnect()
            assertEquals(1024, body.size)
            assertArrayEquals(payload.copyOfRange(1024, 2048), body)

            // 3. Out-of-bounds range -> 416 Range Not Satisfiable
            val oobConn = (URL("http://127.0.0.1:$port/stream?token=$token").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Range", "bytes=999999-1000010")
            }
            assertEquals(416, oobConn.responseCode)
            oobConn.disconnect()

            // 4. Web Companion HTML page -> 200 OK
            val webConn = (URL("http://127.0.0.1:$port/?token=$token").openConnection() as HttpURLConnection)
            assertEquals(200, webConn.responseCode)
            val html = webConn.inputStream.bufferedReader().readText()
            webConn.disconnect()
            assertTrue(html.contains("Kuro LAN Test"))
            assertTrue(html.contains("<video"))

            // 5. /api/sync live JSON -> 200 OK
            val syncConn = (URL("http://127.0.0.1:$port/api/sync?token=$token").openConnection() as HttpURLConnection)
            assertEquals(200, syncConn.responseCode)
            val syncJson = syncConn.inputStream.bufferedReader().readText()
            syncConn.disconnect()
            assertTrue(syncJson.contains("\"playing\":true"))
            assertTrue(syncJson.contains("42000"))
        } finally {
            server.stop()
        }
    }

    // ─── TRACK 5: SEEKABLE CHUNKED AES-256-GCM OFFLINE VAULT (KRV2) ───

    @Test
    fun kuroCrypto_krv2ChunkedEncryptRandomSeekAndTamperRejection() {
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        val testKey = keyGen.generateKey()

        // 700 KiB payload spanning 3 x 256 KiB chunks
        val plaintext = ByteArray(700 * 1024) { i -> ((i * 17 + 13) and 0xFF).toByte() }
        val tmpFile = File.createTempFile("kuro_krv2_test_", ".krv2")
        try {
            val (header, nonceB64) = KuroCrypto.encryptStreamToKrv2File(
                input = ByteArrayInputStream(plaintext),
                destFile = tmpFile,
                chunkSize = KuroCrypto.KRV2_DEFAULT_CHUNK_SIZE,
                key = testKey
            )
            assertEquals(KuroCrypto.KRV2_VERSION, header.version)
            assertEquals(plaintext.size.toLong(), header.plaintextLength)
            assertTrue(nonceB64.isNotBlank())

            // Random O(1) seek spanning chunk 0 -> chunk 1 boundary (256 KiB = 262,144)
            val seekOffset = 260_000L
            val seekLen = 20_000
            val sliced = KuroCrypto.readKrv2Range(tmpFile, seekOffset, seekLen, testKey)
            assertArrayEquals(plaintext.copyOfRange(seekOffset.toInt(), seekOffset.toInt() + seekLen), sliced)

            // Random O(1) seek near end of chunk 2
            val tailOffset = plaintext.size.toLong() - 5_000L
            val tail = KuroCrypto.readKrv2Range(tmpFile, tailOffset, 5_000, testKey)
            assertArrayEquals(plaintext.copyOfRange(tailOffset.toInt(), plaintext.size), tail)

            // Flip 1 bit inside chunk #1 ciphertext -> must fail GCM authentication!
            RandomAccessFile(tmpFile, "rw").use { raf ->
                val tamperPos = KuroCrypto.KRV2_HEADER_BYTES.toLong() + header.encryptedChunkStride + 64L
                raf.seek(tamperPos)
                val orig = raf.readByte()
                raf.seek(tamperPos)
                raf.writeByte((orig.toInt() xor 0x01))
            }

            var threwSecurityError = false
            try {
                KuroCrypto.readKrv2Range(tmpFile, seekOffset, seekLen, testKey)
            } catch (_: GeneralSecurityException) {
                threwSecurityError = true
            }
            assertTrue("Tampered KRV2 chunk must fail AES-GCM verification", threwSecurityError)
        } finally {
            tmpFile.delete()
        }
    }

    // ─── TRACK 6: RESUMABLE S3 CHECKPOINTS & AUTO-INDEXER ───

    @Test
    fun universalS3AndAutoIndexer_checkpointEncodingAndStableIds() {
        val parts = mapOf(3 to "\"etag3\"", 1 to "\"etag1\"", 2 to "\"etag2\"")
        val encoded = UniversalS3Client.encodeCompletedParts(parts)
        val decoded = UniversalS3Client.decodeCompletedParts(encoded)
        assertEquals(mapOf(1 to "etag1", 2 to "etag2", 3 to "etag3"), decoded)

        val xml = UniversalS3Client.buildCompleteMultipartXml(parts.entries.map { it.key to it.value })
        val idx1 = xml.indexOf("<PartNumber>1</PartNumber>")
        val idx2 = xml.indexOf("<PartNumber>2</PartNumber>")
        val idx3 = xml.indexOf("<PartNumber>3</PartNumber>")
        assertTrue(idx1 in 0 until idx2 && idx2 < idx3)

        val idA1 = CloudAutoIndexer.stableUpdateId("prof_r2", "anime/Frieren/Ep01.mkv")
        val idA2 = CloudAutoIndexer.stableUpdateId("prof_r2", "anime/Frieren/Ep01.mkv")
        val idB = CloudAutoIndexer.stableUpdateId("prof_r2", "anime/Frieren/Ep02.mkv")
        assertEquals(idA1, idA2)
        assertNotEquals(idA1, idB)
    }

    // ─── TRACK 7: NTP CLOCK CALIBRATOR, SYNC ENGINE & DANMAKU SCHEDULER ───

    @Test
    fun ntpCalibratorAndWatchPartySync_rejectsOutliersAndCompensatesOffset() {
        // True offset = +120ms (server is 120ms ahead of local)
        val samples = listOf(
            NtpClockCalibrator.ClockSample(t0LocalMs = 1000L, serverMs = 1140L, t3LocalMs = 1040L), // rtt=40, offset=+120
            NtpClockCalibrator.ClockSample(t0LocalMs = 2000L, serverMs = 2142L, t3LocalMs = 2044L), // rtt=44, offset=+120
            NtpClockCalibrator.ClockSample(t0LocalMs = 3000L, serverMs = 3138L, t3LocalMs = 3036L), // rtt=36, offset=+120
            NtpClockCalibrator.ClockSample(t0LocalMs = 4000L, serverMs = 4500L, t3LocalMs = 4800L), // high-RTT outlier!
            NtpClockCalibrator.ClockSample(t0LocalMs = 5000L, serverMs = 5141L, t3LocalMs = 5042L)  // rtt=42, offset=+120
        )
        val metrics = NtpClockCalibrator.estimate(samples, nowMs = 6000L)
        assertTrue(metrics.calibrated)
        assertTrue("Offset should be close to +120ms, was ${metrics.offsetMs}", kotlin.math.abs(metrics.offsetMs - 120L) <= 5L)
        assertTrue("RTT should reject 800ms outlier, was ${metrics.rttMs}", metrics.rttMs < 100L)

        val auth = AuthoritativePlaybackState(
            playing = true,
            positionMs = 10_000L,
            playbackSpeed = 1.0,
            syncVersion = 2L,
            serverUpdatedAtMs = 50_120L,
            lastSyncedByUid = "host_1"
        )
        // Local clock is 50_000ms, server clock is 50_000 + 120 = 50_120ms -> elapsed = 0ms -> expected = 10_000ms
        val expected = WatchPartySyncEngine.computeExpectedPositionMs(
            authoritative = auth,
            nowMs = 50_000L,
            localDurationMs = 120_000L,
            clockOffsetMs = metrics.offsetMs
        )
        assertTrue("Expected ~10_000ms with NTP offset, got $expected", kotlin.math.abs(expected - 10_000L) <= 10L)
    }

    @Test
    fun danmakuLaneScheduler_assignsNonCollidingLanesForSimultaneousComments() {
        val comments = listOf(
            DanmakuComment(id = "1", text = "Peak animation!!", timeMs = 5_000L, mode = DanmakuMode.SCROLL.name),
            DanmakuComment(id = "2", text = "Let's gooo", timeMs = 5_050L, mode = DanmakuMode.SCROLL.name),
            DanmakuComment(id = "3", text = "OMG", timeMs = 5_100L, mode = DanmakuMode.SCROLL.name),
            DanmakuComment(id = "4", text = "Pinned Top", timeMs = 5_000L, mode = DanmakuMode.TOP.name)
        )
        val scheduled = DanmakuLaneScheduler.scheduleVisible(
            comments = comments,
            playbackPositionMs = 6_000L,
            config = DanmakuConfig(enabled = true, maxLanes = 6)
        )
        assertEquals(4, scheduled.size)
        val scrollLanes = scheduled.filter { it.mode == DanmakuMode.SCROLL }.map { it.lane }.toSet()
        assertEquals("3 simultaneous scrolling comments should occupy 3 distinct lanes", 3, scrollLanes.size)
        assertTrue(scheduled.any { it.mode == DanmakuMode.TOP && it.lane == 0 })
    }

    // ─── TRACK 8: SYNCHRONIZED .LRC LYRICS & VIDEO GRADING LUTS ───

    @Test
    fun lrcLyricsEngine_parsesMultiTimestampAndEnhancedWordTiming() {
        val lrc = """
            [ti:Mint Horizon]
            [00:10.00][00:40.00]Chorus line repeated
            [00:20.50]<00:20.50>Enhanced <00:21.20>word <00:22.00>timing
        """.trimIndent()
        val lines = LrcLyricsEngine.parse(lrc)
        assertEquals(3, lines.size)
        assertEquals(10_000L, lines[0].startMs)
        assertEquals(20_500L, lines[1].startMs)
        assertEquals(3, lines[1].words.size)
        assertEquals("Enhanced", lines[1].words[0].text.trim())
        assertEquals(40_000L, lines[2].startMs)

        assertEquals(-1, LrcLyricsEngine.activeLineIndexAt(lines, 5_000L))
        assertEquals(0, LrcLyricsEngine.activeLineIndexAt(lines, 15_000L))
        assertEquals(1, LrcLyricsEngine.activeLineIndexAt(lines, 21_500L))
        assertEquals(2, LrcLyricsEngine.activeLineIndexAt(lines, 42_000L))
    }

    @Test
    fun videoGradingEngine_buildsNeutralAndStyledColorMatrices() {
        val neutral = VideoGradingEngine.buildColorMatrixValues(VideoLutPreset.ORIGINAL, VideoColorGrade())
        assertEquals(20, neutral.size)
        // Diagonal RGB entries should be ~1.0 for neutral Original preset
        assertEquals(1.0f, neutral[0], 0.02f)
        assertEquals(1.0f, neutral[6], 0.02f)
        assertEquals(1.0f, neutral[12], 0.02f)

        val noir = VideoGradingEngine.buildColorMatrixValues(VideoLutPreset.MANGA_NOIR, VideoColorGrade())
        assertEquals(20, noir.size)
        // Manga Noir desaturates color channels so off-diagonal luma mixing terms become > 0.1
        assertTrue("Manga Noir should mix RGB luma channels", noir[1] > 0.1f)
        assertFalse("Manga Noir must differ from Original", neutral.contentEquals(noir))
    }

    // ─── HELPERS: SYNTHETIC BINARY EBML / MKV BUILDER ───

    private fun buildSyntheticMkvWithChapters(entries: List<Triple<String, Long, Long>>): ByteArray {
        val atomsOut = ByteArrayOutputStream()
        for ((title, startNs, endNs) in entries) {
            val dispOut = ByteArrayOutputStream()
            // ChapString (0x85)
            dispOut.write(ebmlElement(byteArrayOf(0x85.toByte()), title.toByteArray(Charsets.UTF_8)))
            val atomBody = ByteArrayOutputStream()
            // ChapterTimeStart (0x91)
            atomBody.write(ebmlElement(byteArrayOf(0x91.toByte()), bigEndianLong(startNs)))
            // ChapterTimeEnd (0x92)
            atomBody.write(ebmlElement(byteArrayOf(0x92.toByte()), bigEndianLong(endNs)))
            // ChapterDisplay (0x80)
            atomBody.write(ebmlElement(byteArrayOf(0x80.toByte()), dispOut.toByteArray()))
            // ChapterAtom (0xB6)
            atomsOut.write(ebmlElement(byteArrayOf(0xB6.toByte()), atomBody.toByteArray()))
        }
        // EditionEntry (0x45B9)
        val edition = ebmlElement(byteArrayOf(0x45, 0xB9.toByte()), atomsOut.toByteArray())
        // Chapters (0x1043A770)
        val chapters = ebmlElement(byteArrayOf(0x10, 0x43, 0xA7.toByte(), 0x70), edition)
        // Segment (0x18538067)
        val segment = ebmlElement(byteArrayOf(0x18, 0x53, 0x80.toByte(), 0x67), chapters)
        // EBML Header (0x1A45DFA3)
        val ebmlHeader = ebmlElement(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()), byteArrayOf(0x42, 0x86.toByte(), 0x81.toByte(), 0x01))

        return ByteArrayOutputStream().apply {
            write(ebmlHeader)
            write(segment)
        }.toByteArray()
    }

    private fun ebmlElement(idBytes: ByteArray, body: ByteArray): ByteArray {
        val sizeBytes = encodeVintSize(body.size)
        return ByteArrayOutputStream().apply {
            write(idBytes)
            write(sizeBytes)
            write(body)
        }.toByteArray()
    }

    private fun encodeVintSize(size: Int): ByteArray = when {
        size < 127 -> byteArrayOf((0x80 or size).toByte())
        size < 16383 -> byteArrayOf((0x40 or (size shr 8)).toByte(), (size and 0xFF).toByte())
        else -> byteArrayOf(
            (0x20 or (size shr 16)).toByte(),
            ((size shr 8) and 0xFF).toByte(),
            (size and 0xFF).toByte()
        )
    }

    private fun bigEndianLong(v: Long): ByteArray = ByteArray(8) { idx ->
        ((v ushr ((7 - idx) * 8)) and 0xFFL).toByte()
    }
}
