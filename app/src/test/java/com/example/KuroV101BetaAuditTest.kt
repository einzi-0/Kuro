package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.data.library.BatchRenameCaseMode
import com.example.data.library.BatchRenameRule
import com.example.data.library.BatchRenamerEngine
import com.example.data.model.KuroThemePreset
import com.example.data.model.LibraryItem
import com.example.data.model.LocalUserProfile
import com.example.data.model.TranscodeProfile
import com.example.ui.components.KuroQrCodec
import com.example.ui.theme.KuroMotion
import com.example.ui.theme.colorSchemeForPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive v1.01-beta audit & regression test suite covering:
 * - Custom Batch Renamer Engine (tokens, regex, renumbering, case transforms, sanitization)
 * - Real ZXing ISO QR Code Encoder & Watch Party Invite Parser
 * - 24 Curated Theme Presets & Luminance-Aware Custom Theme Color Overrides
 * - 1080p H.264 / HEVC Pre-Transcode Profiles
 * - R2 Cloud Profile Avatar Priority
 * - Asymmetric Material 3 Emphasized Motion Easing Curves
 */
class KuroV101BetaAuditTest {

    private fun sampleEpisodes(): List<LibraryItem> = listOf(
        LibraryItem(
            id = "ep_1",
            title = "Frieren Beyond Journey",
            rawFilename = "[SubsPlease] Frieren - 01 (1080p).mkv",
            episodeNumber = 1,
            resolution = "1080p",
            releaseGroup = "SubsPlease"
        ),
        LibraryItem(
            id = "ep_2",
            title = "Frieren Beyond Journey",
            rawFilename = "[SubsPlease] Frieren - 02 (1080p).mkv",
            episodeNumber = 2,
            resolution = "1080p",
            releaseGroup = "SubsPlease"
        ),
        LibraryItem(
            id = "ep_12",
            title = "Frieren Beyond Journey",
            rawFilename = "[SubsPlease] Frieren - 12 (1080p).mkv",
            episodeNumber = 12,
            resolution = "1080p",
            releaseGroup = "SubsPlease"
        )
    )

    @Test
    fun batchRenamer_templateTokensAndExtensionPreservation() {
        val rule = BatchRenameRule(
            useTemplate = true,
            template = "{series} - S01E{ep02} [{res}] [{group}]"
        )
        val preview = BatchRenamerEngine.preview(sampleEpisodes(), rule)
        assertEquals(3, preview.size)
        assertEquals("Frieren Beyond Journey - S01E01 [1080p] [SubsPlease].mkv", preview[0].newFilename)
        assertEquals("Frieren Beyond Journey - S01E02 [1080p] [SubsPlease].mkv", preview[1].newFilename)
        assertEquals("Frieren Beyond Journey - S01E12 [1080p] [SubsPlease].mkv", preview[2].newFilename)
        assertTrue(preview.all { it.changed })
    }

    @Test
    fun batchRenamer_regexFindReplacePrefixSuffixAndCaseMode() {
        val rule = BatchRenameRule(
            useTemplate = false,
            findText = """\[SubsPlease\]\s*""",
            replaceText = "",
            useRegex = true,
            ignoreCase = true,
            prefix = "Kuro_",
            suffix = "_WEB",
            caseMode = BatchRenameCaseMode.UPPERCASE
        )
        val preview = BatchRenamerEngine.preview(sampleEpisodes().take(1), rule)
        assertEquals(1, preview.size)
        assertEquals("KURO_FRIEREN - 01 (1080P)_WEB.mkv", preview[0].newFilename)
    }

    @Test
    fun batchRenamer_autoRenumberStartStepAndIllegalCharSanitization() {
        val rule = BatchRenameRule(
            useTemplate = true,
            template = "{series}: EP {ep03} / #{index}",
            customSeriesTitle = "Arc*1?Test",
            renumberEpisodes = true,
            startEpisodeNumber = 10,
            episodeStep = 2
        )
        val preview = BatchRenamerEngine.preview(sampleEpisodes(), rule)
        assertEquals(10, preview[0].newEpisodeNumber)
        assertEquals(12, preview[1].newEpisodeNumber)
        assertEquals(14, preview[2].newEpisodeNumber)
        assertFalse(preview[0].newFilename.contains(":"))
        assertFalse(preview[0].newFilename.contains("*"))
        assertFalse(preview[0].newFilename.contains("?"))
        assertFalse(preview[0].newFilename.contains("/"))
        assertTrue(preview[0].newFilename.contains("010"))
        assertTrue(preview[2].newFilename.contains("014"))
    }

    @Test
    fun qrCodec_encodesRealMatrixAndRoundTripsAllInviteFormats() {
        val payloadNoPass = KuroQrCodec.buildInvitePayload("ab12cd")
        assertEquals("KURO:AB12CD", payloadNoPass)
        val matrix = KuroQrCodec.encodeQrMatrix(payloadNoPass, size = 128)
        assertNotNull(matrix)
        assertTrue(matrix!!.width >= 21)
        assertTrue(matrix.height >= 21)

        val parsedNoPass = KuroQrCodec.parseInvitePayload(payloadNoPass)
        assertNotNull(parsedNoPass)
        assertEquals("AB12CD", parsedNoPass!!.roomCode)
        assertEquals("", parsedNoPass.passphrase)

        val payloadWithPass = KuroQrCodec.buildInvitePayload("XY98ZT", "my-secret:pass")
        val parsedWithPass = KuroQrCodec.parseInvitePayload(payloadWithPass)
        assertNotNull(parsedWithPass)
        assertEquals("XY98ZT", parsedWithPass!!.roomCode)
        assertEquals("my-secret:pass", parsedWithPass.passphrase)

        val parsedDeepLink = KuroQrCodec.parseInvitePayload("kuro://party/kuro77?pass=anime2026")
        assertNotNull(parsedDeepLink)
        assertEquals("KURO77", parsedDeepLink!!.roomCode)
        assertEquals("anime2026", parsedDeepLink.passphrase)

        val parsedRaw = KuroQrCodec.parseInvitePayload("  z9k4m2  ")
        assertNotNull(parsedRaw)
        assertEquals("Z9K4M2", parsedRaw!!.roomCode)

        assertNull(KuroQrCodec.parseInvitePayload(""))
        assertNull(KuroQrCodec.parseInvitePayload("https://example.com/not-a-kuro-party"))
    }

    @Test
    fun themes_has24CuratedPresetsWithMintObsidianDefaultAndWorkingCustomColors() {
        assertTrue("Expected at least 20 themes", KuroThemePreset.entries.size >= 24)
        assertEquals(KuroThemePreset.MINT_OBSIDIAN, KuroThemePreset.entries.first())

        // Verify every preset builds cleanly without crashing and has valid non-transparent colors
        KuroThemePreset.entries.forEach { preset ->
            val scheme = colorSchemeForPreset(preset)
            assertEquals(1f, scheme.primary.alpha, 0.01f)
            assertEquals(1f, scheme.background.alpha, 0.01f)
        }

        // Verify custom ARGB overrides decode accurately (regression check for Color(Int) vs packed ULong)
        val customSakura = colorSchemeForPreset(
            preset = KuroThemePreset.MINT_OBSIDIAN,
            customEnabled = true,
            customPrimaryArgb = 0xFFFF7EB6UL.toLong(),
            customSecondaryArgb = 0xFF38BDF8UL.toLong(),
            customBackgroundArgb = 0xFF000000UL.toLong()
        )
        assertEquals(Color(0xFFFF7EB6.toInt()), customSakura.primary)
        assertEquals(Color(0xFF38BDF8.toInt()), customSakura.secondary)
        assertEquals(Color(0xFF000000.toInt()), customSakura.background)
        assertTrue("Light pink primary needs dark contrasting ink", customSakura.onPrimary.luminance() < 0.25f)

        // Verify light custom background switches to light ink automatically
        val customPaper = colorSchemeForPreset(
            preset = KuroThemePreset.MINT_OBSIDIAN,
            customEnabled = true,
            customPrimaryArgb = 0xFF0F766EUL.toLong(),
            customSecondaryArgb = 0xFF0284C7UL.toLong(),
            customBackgroundArgb = 0xFFFAF6F0UL.toLong()
        )
        assertTrue("Light paper canvas needs dark text", customPaper.onBackground.luminance() < 0.2f)
    }

    @Test
    fun transcodeProfiles_include1080pH264AndHevc() {
        assertEquals(1080, TranscodeProfile.H264_1080P_8MBPS.targetHeightPx)
        assertFalse(TranscodeProfile.H264_1080P_8MBPS.isHevc)
        assertEquals(1080, TranscodeProfile.HEVC_1080P_5MBPS.targetHeightPx)
        assertTrue(TranscodeProfile.HEVC_1080P_5MBPS.isHevc)
        assertEquals(720, TranscodeProfile.H264_720P_4MBPS.targetHeightPx)
        assertEquals(480, TranscodeProfile.H264_480P_2MBPS.targetHeightPx)
    }

    @Test
    fun userProfile_prioritizesR2CloudAvatarUrlForWatchParties() {
        val localOnly = LocalUserProfile(avatarUri = "content://media/picker/123", avatarCloudUrl = "")
        assertEquals("content://media/picker/123", localOnly.effectiveAvatarSource)

        val r2Synced = LocalUserProfile(
            avatarUri = "content://media/picker/123",
            avatarCloudUrl = "https://pub-r2.example.dev/avatars/kuro_u1.jpg"
        )
        assertEquals("https://pub-r2.example.dev/avatars/kuro_u1.jpg", r2Synced.effectiveAvatarSource)
    }

    @Test
    fun kuroMotion_curvesAreAsymmetricNotUniformLinear() {
        val t = 0.35f
        val decel = KuroMotion.EmphasizedDecelerate.transform(t)
        val accel = KuroMotion.EmphasizedAccelerate.transform(t)
        assertTrue("Decelerate curve should surge quickly early (was $decel)", decel > 0.72f)
        assertTrue("Accelerate curve should ease gently early (was $accel)", accel < 0.25f)
    }
}
