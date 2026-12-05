package com.example.data.backup

import com.example.data.crypto.KuroCrypto
import com.example.data.model.CloudPlaylist
import com.example.data.model.LibraryItem
import com.example.data.model.LocalUserProfile
import com.example.data.model.MediaBookmark
import com.example.data.model.StorageProfile
import com.example.data.model.StorageProviderType
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

data class BackupLibraryEntry(
    val id: String,
    val title: String,
    val rawFilename: String = "",
    val sourceUrl: String,
    val sourceType: String,
    val releaseGroup: String = "",
    val resolution: String = "",
    val episodeNumber: Int = 0,
    val anilistId: Int = 0,
    val coverUrl: String = "",
    val bannerUrl: String = "",
    val synopsis: String = "",
    val genres: List<String> = emptyList(),
    val mediaKind: String = "VIDEO",
    val lastPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val category: String = "Watching",
    val watched: Boolean = false,
    val storageProfileId: String = "",
    val storageObjectKey: String = "",
    val updatedAtMs: Long = 0L
)

data class BackupPlaylistEntry(
    val id: String,
    val name: String,
    val description: String = "",
    val coverUrl: String = "",
    val itemIds: List<String> = emptyList()
)

data class BackupBookmarkEntry(
    val id: String,
    val mediaId: String,
    val mediaTitle: String,
    val positionMs: Long,
    val note: String,
    val createdAtMs: Long
)

data class BackupStorageProfileEntry(
    val id: String,
    val name: String,
    val providerType: String,
    val endpointUrl: String,
    val region: String,
    val bucketName: String,
    val accessKeyId: String,
    val secretAccessKey: String,
    val pathStyleEnabled: Boolean = true,
    val publicCdnBaseUrl: String = "",
    val presignedUrlExpiryHours: Int = 12,
    val isDefault: Boolean = false
)

data class KuroBackupPayload(
    val formatVersion: Int = 2,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val username: String = "kuro_viewer",
    val displayName: String = "Kuro Viewer",
    val bio: String = "",
    val avatarPresetId: Int = 0,
    val categories: List<String> = emptyList(),
    val library: List<BackupLibraryEntry> = emptyList(),
    val playlists: List<BackupPlaylistEntry> = emptyList(),
    val bookmarks: List<BackupBookmarkEntry> = emptyList(),
    val storageProfiles: List<BackupStorageProfileEntry> = emptyList()
)

data class RestoredBackupData(
    val username: String,
    val displayName: String,
    val bio: String,
    val avatarPresetId: Int,
    val categories: List<String>,
    val library: List<LibraryItem>,
    val playlists: List<CloudPlaylist>,
    val bookmarks: List<MediaBookmark>,
    val storageProfiles: List<StorageProfile>
)

/**
 * Passphrase-protected AES-256-GCM encrypted backup exporter and importer for local-first Kuro data.
 * Uses Moshi (already bundled in Kuro) so backup serialization runs cleanly on Android and pure JVM tests.
 */
object KuroBackupManager {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val adapter = moshi.adapter(KuroBackupPayload::class.java)

    fun exportEncrypted(
        passphrase: String,
        profile: LocalUserProfile,
        categories: List<String>,
        library: List<LibraryItem>,
        playlists: List<CloudPlaylist>,
        bookmarks: List<MediaBookmark>,
        storageProfiles: List<StorageProfile>,
        includeStorageCredentials: Boolean
    ): String {
        val payload = KuroBackupPayload(
            username = profile.username,
            displayName = profile.displayName,
            bio = profile.bio,
            avatarPresetId = profile.avatarPresetId,
            categories = categories,
            library = library.map {
                BackupLibraryEntry(
                    id = it.id,
                    title = it.title,
                    rawFilename = it.rawFilename,
                    sourceUrl = it.sourceUrl,
                    sourceType = it.sourceType,
                    releaseGroup = it.releaseGroup,
                    resolution = it.resolution,
                    episodeNumber = it.episodeNumber,
                    anilistId = it.anilistId,
                    coverUrl = it.coverUrl,
                    bannerUrl = it.bannerUrl,
                    synopsis = it.synopsis,
                    genres = it.genres,
                    mediaKind = it.mediaKind,
                    lastPositionMs = it.lastPositionMs,
                    durationMs = it.durationMs,
                    category = it.category,
                    watched = it.watched,
                    storageProfileId = it.storageProfileId,
                    storageObjectKey = it.storageObjectKey,
                    updatedAtMs = it.updatedAtMs
                )
            },
            playlists = playlists.map {
                BackupPlaylistEntry(
                    id = it.id,
                    name = it.name,
                    description = it.description,
                    coverUrl = it.coverUrl,
                    itemIds = it.itemIds
                )
            },
            bookmarks = bookmarks.map {
                BackupBookmarkEntry(
                    id = it.id,
                    mediaId = it.mediaId,
                    mediaTitle = it.mediaTitle,
                    positionMs = it.positionMs,
                    note = it.note,
                    createdAtMs = it.createdAtMs
                )
            },
            storageProfiles = if (includeStorageCredentials) {
                storageProfiles.map {
                    BackupStorageProfileEntry(
                        id = it.id,
                        name = it.name,
                        providerType = it.providerType.name,
                        endpointUrl = it.endpointUrl,
                        region = it.region,
                        bucketName = it.bucketName,
                        accessKeyId = it.accessKeyId,
                        secretAccessKey = it.secretAccessKey,
                        pathStyleEnabled = it.pathStyleEnabled,
                        publicCdnBaseUrl = it.publicCdnBaseUrl,
                        presignedUrlExpiryHours = it.presignedUrlExpiryHours,
                        isDefault = it.isDefault
                    )
                }
            } else {
                emptyList()
            }
        )
        val rawJson = adapter.toJson(payload)
        return KuroCrypto.encryptBackupPayload(rawJson, passphrase).getOrThrow()
    }

    fun importEncrypted(
        encryptedText: String,
        passphrase: String,
        ownerProfileId: String
    ): Result<RestoredBackupData> = runCatching {
        val plainJson = KuroCrypto.decryptBackupPayload(encryptedText, passphrase)
            .getOrElse { throw IllegalArgumentException("Wrong passphrase or corrupted backup file", it) }
        val payload = adapter.fromJson(plainJson)
            ?: throw IllegalArgumentException("Backup payload could not be parsed.")
        RestoredBackupData(
            username = payload.username,
            displayName = payload.displayName,
            bio = payload.bio,
            avatarPresetId = payload.avatarPresetId,
            categories = payload.categories,
            library = payload.library.map {
                LibraryItem(
                    id = it.id,
                    userId = ownerProfileId,
                    title = it.title,
                    rawFilename = it.rawFilename,
                    sourceUrl = it.sourceUrl,
                    sourceType = it.sourceType,
                    releaseGroup = it.releaseGroup,
                    resolution = it.resolution,
                    episodeNumber = it.episodeNumber,
                    anilistId = it.anilistId,
                    coverUrl = it.coverUrl,
                    bannerUrl = it.bannerUrl,
                    synopsis = it.synopsis,
                    genres = it.genres,
                    mediaKind = it.mediaKind,
                    lastPositionMs = it.lastPositionMs,
                    durationMs = it.durationMs,
                    category = it.category,
                    watched = it.watched,
                    storageProfileId = it.storageProfileId,
                    storageObjectKey = it.storageObjectKey,
                    updatedAtMs = it.updatedAtMs
                )
            },
            playlists = payload.playlists.map {
                CloudPlaylist(
                    id = it.id,
                    userId = ownerProfileId,
                    name = it.name,
                    description = it.description,
                    coverUrl = it.coverUrl,
                    itemIds = it.itemIds
                )
            },
            bookmarks = payload.bookmarks.map {
                MediaBookmark(
                    id = it.id,
                    mediaId = it.mediaId,
                    mediaTitle = it.mediaTitle,
                    positionMs = it.positionMs,
                    note = it.note,
                    createdAtMs = it.createdAtMs
                )
            },
            storageProfiles = payload.storageProfiles.map {
                StorageProfile(
                    id = it.id,
                    name = it.name,
                    providerType = StorageProviderType.fromRaw(it.providerType),
                    endpointUrl = it.endpointUrl,
                    region = it.region,
                    bucketName = it.bucketName,
                    accessKeyId = it.accessKeyId,
                    secretAccessKey = it.secretAccessKey,
                    pathStyleEnabled = it.pathStyleEnabled,
                    publicCdnBaseUrl = it.publicCdnBaseUrl,
                    presignedUrlExpiryHours = it.presignedUrlExpiryHours,
                    isDefault = it.isDefault
                )
            }
        )
    }
}
