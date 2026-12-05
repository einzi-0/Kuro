package com.example.data.repository

import com.example.data.crypto.KuroCrypto
import com.example.data.local.StorageProfileDao
import com.example.data.local.StorageProfileEntity
import com.example.data.model.StorageProfile
import com.example.data.model.StorageProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Manages user-configured multi-provider cloud storage profiles on-device.
 * Access Key IDs and Secret Access Keys are encrypted at rest with Android Keystore AES-256-GCM
 * and never transmitted to Firestore or logs.
 */
class StorageProfileRepository(
    private val dao: StorageProfileDao
) {

    fun observeProfiles(): Flow<List<StorageProfile>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getAllProfiles(): List<StorageProfile> = withContext(Dispatchers.IO) {
        dao.getAll().map { it.toDomain() }
    }

    suspend fun getProfileById(id: String): StorageProfile? = withContext(Dispatchers.IO) {
        dao.getById(id)?.toDomain()
    }

    suspend fun saveProfile(profile: StorageProfile): StorageProfile = withContext(Dispatchers.IO) {
        val existingList = dao.getAll()
        val id = profile.id.ifBlank { "sp_${UUID.randomUUID().toString().replace("-", "").take(12)}" }
        val shouldBeDefault = profile.isDefault || existingList.isEmpty()
        if (shouldBeDefault) {
            dao.clearDefaultFlag()
        }
        val normalized = profile.copy(
            id = id,
            name = profile.name.trim().ifBlank { "${profile.providerType.label} (${profile.bucketName.ifBlank { "Main" }})" },
            endpointUrl = profile.endpointUrl.trim().trimEnd('/'),
            region = profile.region.trim().ifBlank { profile.providerType.defaultRegion },
            bucketName = profile.bucketName.trim(),
            publicCdnBaseUrl = profile.publicCdnBaseUrl.trim().trimEnd('/'),
            presignedUrlExpiryHours = profile.presignedUrlExpiryHours.coerceIn(1, 168),
            isDefault = shouldBeDefault
        )
        dao.upsert(normalized.toEntity())
        normalized
    }

    suspend fun setDefaultProfile(id: String) = withContext(Dispatchers.IO) {
        dao.clearDefaultFlag()
        dao.setDefaultById(id)
    }

    suspend fun updateTestResult(id: String, latencyMs: Long, summary: String) = withContext(Dispatchers.IO) {
        val current = dao.getById(id) ?: return@withContext
        dao.upsert(
            current.copy(
                lastTestedMs = System.currentTimeMillis(),
                lastLatencyMs = latencyMs,
                lastTestSummary = summary.take(200),
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteProfile(id: String) = withContext(Dispatchers.IO) {
        dao.deleteById(id)
        val remaining = dao.getAll()
        if (remaining.isNotEmpty() && remaining.none { it.isDefault }) {
            dao.setDefaultById(remaining.first().id)
        }
    }

    private fun StorageProfileEntity.toDomain() = StorageProfile(
        id = id,
        name = name,
        providerType = StorageProviderType.fromRaw(providerType),
        endpointUrl = endpointUrl,
        region = region,
        bucketName = bucketName,
        accessKeyId = KuroCrypto.decryptSecretString(encryptedAccessKeyId),
        secretAccessKey = KuroCrypto.decryptSecretString(encryptedSecretAccessKey),
        pathStyleEnabled = pathStyleEnabled,
        publicCdnBaseUrl = publicCdnBaseUrl,
        presignedUrlExpiryHours = presignedUrlExpiryHours,
        isDefault = isDefault,
        lastTestedMs = lastTestedMs,
        lastLatencyMs = lastLatencyMs,
        lastTestSummary = lastTestSummary
    )

    private fun StorageProfile.toEntity() = StorageProfileEntity(
        id = id,
        name = name,
        providerType = providerType.name,
        endpointUrl = endpointUrl,
        region = region,
        bucketName = bucketName,
        encryptedAccessKeyId = KuroCrypto.encryptSecretString(accessKeyId.trim()),
        encryptedSecretAccessKey = KuroCrypto.encryptSecretString(secretAccessKey.trim()),
        pathStyleEnabled = pathStyleEnabled,
        publicCdnBaseUrl = publicCdnBaseUrl,
        presignedUrlExpiryHours = presignedUrlExpiryHours,
        isDefault = isDefault,
        lastTestedMs = lastTestedMs,
        lastLatencyMs = lastLatencyMs,
        lastTestSummary = lastTestSummary,
        updatedAtMs = System.currentTimeMillis()
    )
}
