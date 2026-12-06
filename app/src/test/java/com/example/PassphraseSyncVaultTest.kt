package com.example

import com.example.data.crypto.SyncVaultCrypto
import com.example.data.crypto.SyncVaultCrypto.SyncBookmarkRecord
import com.example.data.crypto.SyncVaultCrypto.SyncLibraryRecord
import com.example.data.crypto.SyncVaultCrypto.SyncProgressRecord
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PassphraseSyncVaultTest {

    @Test
    fun deriveVaultKeys_isDeterministicAndMatchesProtocolFormat() {
        val phrase = "KURO-MINT-OBSD-SYNC-2026"
        val k1 = SyncVaultCrypto.deriveVaultKeys(phrase)
        val k2 = SyncVaultCrypto.deriveVaultKeys("  $phrase  ")

        assertEquals(k1.vaultId, k2.vaultId)
        assertArrayEquals(k1.aesKeyBytes, k2.aesKeyBytes)
        assertEquals(k1.writeProof, k2.writeProof)
        assertEquals(k1.writeTokenHash, k2.writeTokenHash)

        assertTrue(k1.vaultId.matches(Regex("^sync_[a-f0-9]{32}$")))
        assertTrue(k1.writeProof.matches(Regex("^[a-f0-9]{64}$")))
        assertEquals(32, k1.aesKeyBytes.size)
        assertTrue(k1.writeTokenHash.length in 32..64)

        val other = SyncVaultCrypto.deriveVaultKeys("KURO-DIFF-EREN-TPAS-S123")
        assertNotEquals(k1.vaultId, other.vaultId)
        assertNotEquals(k1.writeProof, other.writeProof)
    }

    @Test
    fun generateSyncPassphrase_matchesGroupedFormat() {
        val generated = SyncVaultCrypto.generateSyncPassphrase()
        assertTrue(generated.matches(Regex("^KURO-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$")))
    }

    @Test
    fun encryptAndDecryptEnvelope_roundTripAndWrongKeyFails() {
        val keys = SyncVaultCrypto.deriveVaultKeys("KURO-TEST-VAUL-TKEY-9999")
        val wrongKeys = SyncVaultCrypto.deriveVaultKeys("KURO-WRON-GKEY-0000-1111")
        val json = """{"id":"ep1","title":"Frieren Ep 1","positionMs":42000}"""

        val env = SyncVaultCrypto.encryptEnvelope(json, keys.aesKeyBytes)
        val decrypted = SyncVaultCrypto.decryptEnvelope(env.ciphertextB64, env.ivB64, keys.aesKeyBytes)
        assertTrue(decrypted.isSuccess)
        assertEquals(json, decrypted.getOrThrow())

        val failed = SyncVaultCrypto.decryptEnvelope(env.ciphertextB64, env.ivB64, wrongKeys.aesKeyBytes)
        assertTrue(failed.isFailure)
    }

    @Test
    fun sanitizeMediaUrlForCrossPlatform_stripsLocalAndroidUrisAndKeepsRemoteUrls() {
        assertEquals("", SyncVaultCrypto.sanitizeMediaUrlForCrossPlatform("content://com.android.providers.downloads/document/12"))
        assertEquals("", SyncVaultCrypto.sanitizeMediaUrlForCrossPlatform("file:///storage/emulated/0/Movies/ep01.mkv"))
        assertEquals(
            "https://cdn.example.com/anime/frieren-01.mkv",
            SyncVaultCrypto.sanitizeMediaUrlForCrossPlatform("  https://cdn.example.com/anime/frieren-01.mkv  ")
        )
        assertEquals(
            "r2://bucket/frieren-01.mkv",
            SyncVaultCrypto.sanitizeMediaUrlForCrossPlatform("r2://bucket/frieren-01.mkv")
        )
    }

    @Test
    fun mergeProgressLww_resolvesNewerTimestampAndTiesDeterministically() {
        val local = SyncProgressRecord("ep1", "Ep 1", positionMs = 120_000L, durationMs = 1_400_000L, completed = false, updatedAtMs = 1000L)
        val newerRemote = SyncProgressRecord("ep1", "Ep 1", positionMs = 450_000L, durationMs = 1_400_000L, completed = false, updatedAtMs = 2000L)
        val olderRemote = SyncProgressRecord("ep1", "Ep 1", positionMs = 10_000L, durationMs = 1_400_000L, completed = false, updatedAtMs = 500L)
        val tiedCompleted = SyncProgressRecord("ep1", "Ep 1", positionMs = 1_400_000L, durationMs = 1_400_000L, completed = true, updatedAtMs = 1000L)

        assertEquals(450_000L, SyncVaultCrypto.mergeProgressLww(local, newerRemote).positionMs)
        assertEquals(120_000L, SyncVaultCrypto.mergeProgressLww(local, olderRemote).positionMs)
        assertTrue(SyncVaultCrypto.mergeProgressLww(local, tiedCompleted).completed)
    }

    @Test
    fun mergeLibraryLww_preservesLocalSafUriWhenRemoteUrlSanitizedAndHonorsTombstone() {
        val local = SyncLibraryRecord(
            id = "ep1", title = "Frieren", rawFilename = "ep1.mkv",
            sourceUrl = "content://media/external/video/55", sourceType = "LOCAL_SAF",
            releaseGroup = "SubsPlease", resolution = "1080p", episodeNumber = 1,
            anilistId = 154587, coverUrl = "", bannerUrl = "", synopsis = "",
            genres = listOf("Adventure"), mediaKind = "VIDEO", category = "Watching",
            watched = false, lastPositionMs = 30_000L, durationMs = 1_440_000L, updatedAtMs = 1000L
        )
        val remoteUpdated = local.copy(
            sourceUrl = "", // stripped for cross-platform sync
            category = "Completed",
            watched = true,
            lastPositionMs = 1_400_000L,
            updatedAtMs = 2000L
        )

        val merged = SyncVaultCrypto.mergeLibraryLww(local, remoteUpdated)
        assertFalse(merged.deleted)
        assertEquals("content://media/external/video/55", merged.sourceUrl)
        assertEquals("Completed", merged.category)
        assertEquals(1_400_000L, merged.lastPositionMs)

        val remoteDeleted = remoteUpdated.copy(deleted = true, updatedAtMs = 3000L)
        assertTrue(SyncVaultCrypto.mergeLibraryLww(local, remoteDeleted).deleted)
    }

    @Test
    fun mergeBookmarkLww_appliesTombstone() {
        val local = SyncBookmarkRecord("bm1", "ep1", "Frieren", 60_000L, "Great scene", 1000L, 1000L, deleted = false)
        val remoteTombstone = local.copy(updatedAtMs = 2000L, deleted = true)
        assertTrue(SyncVaultCrypto.mergeBookmarkLww(local, remoteTombstone).deleted)
    }
}
