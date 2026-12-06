package com.example

import com.example.data.storage.KuroFolderManager
import com.example.media.KuroTorrentServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KuroV5EnginesTest {

    @Test
    fun parseMagnetUri_parsesHexInfoHashTrackersWebSeedsAndLength() {
        val magnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567" +
            "&dn=Frieren%20Episode%2001.mkv" +
            "&xl=734003200" +
            "&tr=udp%3A%2F%2Ftracker.opentrackr.org%3A1337%2Fannounce" +
            "&tr=https%3A%2F%2Ftracker.example.com%2Fannounce" +
            "&ws=https%3A%2F%2Fcdn.example.com%2Ffrieren_ep01.mkv"

        val parsed = KuroTorrentServer.parseMagnetUri(magnet)
        assertNotNull(parsed)
        parsed!!
        assertEquals("0123456789abcdef0123456789abcdef01234567", parsed.infoHashHex)
        assertEquals("Frieren Episode 01.mkv", parsed.displayName)
        assertEquals(734003200L, parsed.exactLengthBytes)
        assertEquals(2, parsed.trackers.size)
        assertEquals("udp://tracker.opentrackr.org:1337/announce", parsed.trackers[0])
        assertEquals(1, parsed.webSeeds.size)
        assertEquals("https://cdn.example.com/frieren_ep01.mkv", parsed.webSeeds[0])
    }

    @Test
    fun parseMagnetUri_convertsBase32BtihTo40CharHex() {
        // 32 Base32 'A' chars = 20 zero bytes = 40 hex '0' chars
        val magnet = "magnet:?xt=urn:btih:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA&dn=Sample"
        val parsed = KuroTorrentServer.parseMagnetUri(magnet)
        assertNotNull(parsed)
        assertEquals("0".repeat(40), parsed!!.infoHashHex)
        assertEquals("Sample", parsed.displayName)
    }

    @Test
    fun parseMagnetUri_rejectsNonMagnetAndMissingHash() {
        assertNull(KuroTorrentServer.parseMagnetUri("https://example.com/video.mp4"))
        assertNull(KuroTorrentServer.parseMagnetUri("magnet:?dn=NoHashOnly"))
        assertNull(KuroTorrentServer.parseMagnetUri("magnet:?xt=urn:btih:short"))
    }

    @Test
    fun folderManager_sanitizesSegmentsAndBuildsWorkspacePaths() {
        assertEquals("Frieren_ Beyond Journey's End", KuroFolderManager.sanitizePathSegment("Frieren: Beyond Journey's End"))
        assertEquals("Episode_01.mkv", KuroFolderManager.sanitizePathSegment("Episode/01.mkv"))
        assertEquals("General", KuroFolderManager.sanitizePathSegment("   ", fallback = "General"))

        val rel = KuroFolderManager.buildEpisodeRelativePath("Solo Leveling: S2", "Episode 04?.mkv")
        assertEquals("library/Solo Leveling_ S2/Episode 04_.mkv", rel)
    }

    @Test
    fun folderManager_identifiesSupportedMediaAndAudioExtensions() {
        assertTrue(KuroFolderManager.isSupportedMediaFilename("Episode_01.mkv"))
        assertTrue(KuroFolderManager.isSupportedMediaFilename("Movie.MP4"))
        assertTrue(KuroFolderManager.isSupportedMediaFilename("OST_Track.flac"))
        assertFalse(KuroFolderManager.isSupportedMediaFilename("notes.txt"))
        assertFalse(KuroFolderManager.isSupportedMediaFilename("kuro_backup.kurobackup"))

        assertTrue(KuroFolderManager.isAudioFilename("theme.opus"))
        assertTrue(KuroFolderManager.isAudioFilename("opening.FLAC"))
        assertFalse(KuroFolderManager.isAudioFilename("video.mkv"))
    }
}
