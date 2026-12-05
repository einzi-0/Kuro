package com.example.data

import com.example.data.backup.KuroBackupManager
import com.example.data.library.LibrarySeriesOrganizer
import com.example.data.local.KuroPreferences
import com.example.data.model.CloudPlaylist
import com.example.data.model.LibraryFilterOption
import com.example.data.model.LibraryItem
import com.example.data.model.LibrarySortOption
import com.example.data.model.LocalUserProfile
import com.example.data.model.MediaBookmark
import com.example.data.model.MediaSourceType
import com.example.data.model.StorageProfile
import com.example.data.model.StorageProviderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KuroV10002FeaturesTest {

    @Test
    fun `username sanitization and validation enforces clean handles`() {
        assertTrue(KuroPreferences.isValidUsername("kuro_ace.01"))
        assertTrue(KuroPreferences.isValidUsername("@kuro_ace"))
        assertFalse(KuroPreferences.isValidUsername("ab"))
        assertFalse(KuroPreferences.isValidUsername("bad user!"))
        assertEquals("kuro_viewer", KuroPreferences.sanitizeUsername("!!"))
        assertEquals("miku_2026", KuroPreferences.sanitizeUsername("@Miku 2026!!"))
    }

    @Test
    fun `encrypted backup manager round-trips profile, library, bookmarks, and storage profiles and rejects wrong passphrase`() {
        val profile = LocalUserProfile(
            profileId = "kuro_test_123456",
            username = "frieren_fan",
            displayName = "Frieren Fan",
            bio = "120Hz Mint Obsidian",
            avatarPresetId = 3
        )
        val items = listOf(
            LibraryItem(
                id = "ep1",
                userId = profile.profileId,
                title = "Sousou no Frieren - 01",
                sourceUrl = "https://cdn.example.com/frieren-01.mkv",
                sourceType = MediaSourceType.CLOUDFLARE_R2.name,
                episodeNumber = 1,
                anilistId = 154587,
                category = "Watching",
                lastPositionMs = 450_000L,
                durationMs = 1_440_000L
            )
        )
        val playlists = listOf(CloudPlaylist(id = "pl1", name = "Favorites", itemIds = listOf("ep1")))
        val bookmarks = listOf(MediaBookmark("bm1", "ep1", "Frieren Ep 1", 450_000L, "Sakuga scene", 1000L))
        val storage = listOf(
            StorageProfile(
                id = "s1",
                name = "Personal R2",
                providerType = StorageProviderType.CLOUDFLARE_R2,
                endpointUrl = "https://acct.r2.cloudflarestorage.com",
                region = "auto",
                bucketName = "kuro-media",
                accessKeyId = "AKIA123456",
                secretAccessKey = "SUPER_SECRET_KEY_VALUE",
                isDefault = true
            )
        )

        val encrypted = KuroBackupManager.exportEncrypted(
            passphrase = "mint-obsidian-passphrase",
            profile = profile,
            categories = listOf("Watching", "Completed", "Favorites"),
            library = items,
            playlists = playlists,
            bookmarks = bookmarks,
            storageProfiles = storage,
            includeStorageCredentials = true
        )
        assertTrue(encrypted.startsWith("KURO_BAK_V1:"))
        assertFalse(encrypted.contains("SUPER_SECRET_KEY_VALUE"))

        val restored = KuroBackupManager.importEncrypted(
            encryptedText = encrypted,
            passphrase = "mint-obsidian-passphrase",
            ownerProfileId = "kuro_new_device_999"
        ).getOrThrow()

        assertEquals("frieren_fan", restored.username)
        assertEquals("Frieren Fan", restored.displayName)
        assertEquals(1, restored.library.size)
        assertEquals("kuro_new_device_999", restored.library.first().userId)
        assertEquals(1, restored.bookmarks.size)
        assertEquals(1, restored.storageProfiles.size)
        assertEquals("SUPER_SECRET_KEY_VALUE", restored.storageProfiles.first().secretAccessKey)

        // Wrong passphrase must fail cleanly
        val badRestore = KuroBackupManager.importEncrypted(
            encryptedText = encrypted,
            passphrase = "wrong-passphrase",
            ownerProfileId = "kuro_new_device_999"
        )
        assertTrue(badRestore.isFailure)
    }

    @Test
    fun `LibrarySeriesOrganizer groups episodes, tracks unwatched counts, quick-resume target, and Up-Next`() {
        val ep1 = LibraryItem(
            id = "f1",
            title = "Sousou no Frieren - Ep 01",
            episodeNumber = 1,
            anilistId = 154587,
            sourceType = MediaSourceType.CLOUDFLARE_R2.name,
            category = "Watching",
            lastPositionMs = 1_400_000L,
            durationMs = 1_440_000L, // > 90% -> completed
            watched = true,
            updatedAtMs = 1000L
        )
        val ep2 = LibraryItem(
            id = "f2",
            title = "Sousou no Frieren - Ep 02",
            episodeNumber = 2,
            anilistId = 154587,
            sourceType = MediaSourceType.CLOUDFLARE_R2.name,
            category = "Watching",
            lastPositionMs = 300_000L,
            durationMs = 1_440_000L,
            watched = false,
            updatedAtMs = 2000L
        )
        val ep3 = LibraryItem(
            id = "f3",
            title = "Sousou no Frieren - Ep 03",
            episodeNumber = 3,
            anilistId = 154587,
            sourceType = MediaSourceType.CLOUDFLARE_R2.name,
            category = "Watching",
            lastPositionMs = 0L,
            durationMs = 1_440_000L,
            watched = false,
            updatedAtMs = 1500L
        )
        val standalone = LibraryItem(
            id = "m1",
            title = "Your Name",
            episodeNumber = 0,
            sourceType = MediaSourceType.AWS_S3.name,
            category = "Completed",
            lastPositionMs = 6_000_000L,
            durationMs = 6_300_000L,
            watched = true,
            updatedAtMs = 500L
        )
        val all = listOf(ep3, ep1, ep2, standalone)

        val watchingSeries = LibrarySeriesOrganizer.groupIntoSeries(
            items = all,
            selectedCategory = "Watching",
            filter = LibraryFilterOption.UNWATCHED,
            sort = LibrarySortOption.RECENTLY_WATCHED
        )
        assertEquals(1, watchingSeries.size)
        val frieren = watchingSeries.first()
        assertEquals("Sousou no Frieren", frieren.title)
        assertEquals(3, frieren.totalEpisodes)
        assertEquals(2, frieren.unwatchedCount)
        assertEquals("f2", frieren.resumeEpisode.id) // Most recently started unfinished episode

        val continueRail = LibrarySeriesOrganizer.continueWatchingItems(all)
        assertEquals(1, continueRail.size)
        assertEquals("f2", continueRail.first().id)

        val upNext = LibrarySeriesOrganizer.findUpNextEpisode("f2", all)
        assertNotNull(upNext)
        assertEquals("f3", upNext!!.id)
        assertNull(LibrarySeriesOrganizer.findUpNextEpisode("f3", all))

        val counts = LibrarySeriesOrganizer.categoryCounts(all, listOf("Watching", "Completed"))
        assertEquals(2, counts["All"])
        assertEquals(1, counts["Watching"])
        assertEquals(1, counts["Completed"])
    }
}
