package com.example.data.s3

import com.example.data.local.CloudUpdateEntity
import com.example.data.local.CloudUpdatesDao
import com.example.data.local.OfflineMirrorDao
import com.example.data.model.CloudBucketObject
import com.example.data.model.StorageProfile
import com.example.data.network.AniListApi
import com.example.data.network.ReleaseFilenameParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

data class CloudIndexSummary(
    val profilesScanned: Int,
    val totalObjectsFound: Int,
    val newUpdatesAdded: Int,
    val errorSummary: String? = null
)

/**
 * Recursively scans user-configured S3 / Cloudflare R2 / Spaces / B2 / MinIO storage profiles,
 * parses filenames into series & episodes, fetches AniList artwork once per unique series,
 * and populates Kuro's "Updates" feed in Room.
 */
class CloudAutoIndexer(
    private val s3Client: UniversalS3Client,
    private val aniListApi: AniListApi,
    private val cloudUpdatesDao: CloudUpdatesDao,
    private val offlineMirrorDao: OfflineMirrorDao? = null
) {

    suspend fun scanProfiles(profiles: List<StorageProfile>): CloudIndexSummary = withContext(Dispatchers.IO) {
        val eligible = profiles.filter { it.isConfiguredForS3 }
        if (eligible.isEmpty()) {
            return@withContext CloudIndexSummary(0, 0, 0, "No S3/R2 storage profiles configured yet.")
        }

        val aniListCoverCache = HashMap<String, String>()
        var totalFound = 0
        var newlyAdded = 0
        val errors = mutableListOf<String>()
        val now = System.currentTimeMillis()

        for (profile in eligible) {
            val result = s3Client.listAllMediaObjectsRecursive(profile, maxPages = 4)
            result.onSuccess { objects ->
                totalFound += objects.size
                val newEntities = buildUpdateEntities(
                    profile = profile,
                    objects = objects,
                    coverCache = aniListCoverCache,
                    discoveredAtMs = now
                )
                if (newEntities.isNotEmpty()) {
                    var addedCount = 0
                    val toInsert = mutableListOf<CloudUpdateEntity>()
                    for (ent in newEntities) {
                        if (cloudUpdatesDao.getById(ent.id) == null) {
                            toInsert.add(ent)
                            addedCount++
                        }
                    }
                    if (toInsert.isNotEmpty()) {
                        cloudUpdatesDao.insertNew(toInsert)
                        newlyAdded += addedCount
                    }
                }
            }.onFailure { err ->
                errors.add("${profile.name}: ${err.message ?: "Scan error"}")
            }
        }

        CloudIndexSummary(
            profilesScanned = eligible.size,
            totalObjectsFound = totalFound,
            newUpdatesAdded = newlyAdded,
            errorSummary = errors.firstOrNull()
        )
    }

    suspend fun buildUpdateEntities(
        profile: StorageProfile,
        objects: List<CloudBucketObject>,
        coverCache: MutableMap<String, String> = HashMap(),
        discoveredAtMs: Long = System.currentTimeMillis()
    ): List<CloudUpdateEntity> {
        val out = mutableListOf<CloudUpdateEntity>()
        for (obj in objects) {
            if (obj.isFolder || !obj.isMediaFile) continue
            val parsed = ReleaseFilenameParser.parse(obj.displayName.ifBlank { obj.key })
            val seriesKey = parsed.cleanTitle.lowercase()
            val coverUrl = coverCache.getOrPut(seriesKey) {
                runCatching { aniListApi.searchAnime(parsed.cleanTitle)?.coverUrl.orEmpty() }
                    .getOrDefault("")
            }
            val id = stableUpdateId(profile.id, obj.key)
            out.add(
                CloudUpdateEntity(
                    id = id,
                    storageProfileId = profile.id,
                    providerBadge = profile.providerType.shortBadge,
                    objectKey = obj.key,
                    seriesTitle = parsed.cleanTitle,
                    displayName = obj.displayName.substringAfterLast('/'),
                    episodeNumber = parsed.episodeNumber,
                    resolution = parsed.resolution,
                    coverUrl = coverUrl,
                    sizeBytes = obj.sizeBytes,
                    discoveredAtMs = discoveredAtMs,
                    importedToLibrary = false
                )
            )
        }
        return out
    }

    companion object {
        fun stableUpdateId(profileId: String, objectKey: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$profileId::$objectKey".toByteArray(Charsets.UTF_8))
            return "upd_" + digest.take(10).joinToString("") { "%02x".format(it) }
        }
    }
}
