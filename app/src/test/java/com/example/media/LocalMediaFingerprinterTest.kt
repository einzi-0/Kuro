package com.example.media

import com.example.data.model.ParticipantMatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LocalMediaFingerprinterTest {

    @Test
    fun identicalContentWithDifferentFilenames_matchesExactly() {
        val sampleVideo = ByteArray(1_200_000) { idx -> ((idx * 31 + 7) % 251).toByte() }
        val hostFp = LocalMediaFingerprinter.fingerprintBytes(
            bytes = sampleVideo,
            displayName = "[SubsPlease] Frieren - 01 (1080p).mkv",
            durationMs = 1_440_000L
        )
        val viewerFp = LocalMediaFingerprinter.fingerprintBytes(
            bytes = sampleVideo.copyOf(),
            displayName = "ep1_renamed_copy.mkv",
            durationMs = 1_440_000L
        )

        assertEquals(hostFp.fingerprintHash, viewerFp.fingerprintHash)
        val eval = MediaFingerprintMatcher.evaluate(
            targetFingerprint = hostFp.fingerprintHash,
            targetSizeBytes = hostFp.fileSizeBytes,
            targetDurationMs = hostFp.durationMs,
            localFingerprint = viewerFp.fingerprintHash,
            localSizeBytes = viewerFp.fileSizeBytes,
            localDurationMs = viewerFp.durationMs
        )
        assertEquals(ParticipantMatchStatus.READY, eval.status)
        assertEquals(MediaMatchReason.EXACT_MATCH, eval.reason)
    }

    @Test
    fun differentByteSize_returnsSizeMismatch() {
        val hostBytes = ByteArray(900_000) { 0x2A }
        val viewerBytes = ByteArray(900_001) { 0x2A }
        val hostFp = LocalMediaFingerprinter.fingerprintBytes(hostBytes, durationMs = 1_200_000L)
        val viewerFp = LocalMediaFingerprinter.fingerprintBytes(viewerBytes, durationMs = 1_200_000L)

        val eval = MediaFingerprintMatcher.evaluate(
            targetFingerprint = hostFp.fingerprintHash,
            targetSizeBytes = hostFp.fileSizeBytes,
            targetDurationMs = hostFp.durationMs,
            localFingerprint = viewerFp.fingerprintHash,
            localSizeBytes = viewerFp.fileSizeBytes,
            localDurationMs = viewerFp.durationMs
        )
        assertEquals(ParticipantMatchStatus.MISMATCH, eval.status)
        assertEquals(MediaMatchReason.SIZE_MISMATCH, eval.reason)
    }

    @Test
    fun sameSizeDifferentContentInMiddleSample_returnsContentMismatch() {
        val hostBytes = ByteArray(1_100_000) { idx -> (idx % 127).toByte() }
        val viewerBytes = hostBytes.copyOf()
        // Flip a byte inside the middle sample window
        viewerBytes[550_000] = (viewerBytes[550_000].toInt() xor 0xFF).toByte()

        val hostFp = LocalMediaFingerprinter.fingerprintBytes(hostBytes, durationMs = 1_440_000L)
        val viewerFp = LocalMediaFingerprinter.fingerprintBytes(viewerBytes, durationMs = 1_440_000L)

        assertNotEquals(hostFp.fingerprintHash, viewerFp.fingerprintHash)
        val eval = MediaFingerprintMatcher.evaluate(
            targetFingerprint = hostFp.fingerprintHash,
            targetSizeBytes = hostFp.fileSizeBytes,
            targetDurationMs = hostFp.durationMs,
            localFingerprint = viewerFp.fingerprintHash,
            localSizeBytes = viewerFp.fileSizeBytes,
            localDurationMs = viewerFp.durationMs
        )
        assertEquals(ParticipantMatchStatus.MISMATCH, eval.status)
        assertEquals(MediaMatchReason.CONTENT_MISMATCH, eval.reason)
    }

    @Test
    fun minorDurationRoundingWithinTolerance_isAccepted_butLargeDifferenceIsRejected() {
        val bytes = ByteArray(400_000) { 0x11 }
        val fp = LocalMediaFingerprinter.fingerprintBytes(bytes, durationMs = 1_440_000L)

        val tolerated = MediaFingerprintMatcher.evaluate(
            targetFingerprint = fp.fingerprintHash,
            targetSizeBytes = fp.fileSizeBytes,
            targetDurationMs = 1_440_000L,
            localFingerprint = fp.fingerprintHash,
            localSizeBytes = fp.fileSizeBytes,
            localDurationMs = 1_441_500L // +1.5s within ±2.5s tolerance
        )
        assertEquals(ParticipantMatchStatus.READY, tolerated.status)
        assertEquals(MediaMatchReason.MATCHED_WITH_DURATION_TOLERANCE, tolerated.reason)

        val rejected = MediaFingerprintMatcher.evaluate(
            targetFingerprint = fp.fingerprintHash,
            targetSizeBytes = fp.fileSizeBytes,
            targetDurationMs = 1_440_000L,
            localFingerprint = fp.fingerprintHash,
            localSizeBytes = fp.fileSizeBytes,
            localDurationMs = 1_448_000L // +8s exceeds tolerance
        )
        assertEquals(ParticipantMatchStatus.MISMATCH, rejected.status)
        assertEquals(MediaMatchReason.DURATION_MISMATCH, rejected.reason)
    }
}
