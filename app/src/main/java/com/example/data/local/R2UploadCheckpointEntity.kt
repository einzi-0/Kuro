package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * Persists Cloudflare R2 multipart upload progress so hosts can pause/resume across
 * transient mobile network drops or app restarts without re-uploading completed parts.
 */
@Entity(tableName = "r2_upload_checkpoints")
data class R2UploadCheckpointEntity(
    @PrimaryKey val roomCode: String,
    val mediaId: String,
    val uploadId: String,
    val contentUri: String,
    val fileName: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val partSizeBytes: Long,
    val totalParts: Int,
    /** Encoded as `partNumber:eTag;partNumber:eTag` */
    val completedPartsEncoded: String,
    val expiresAtMs: Long,
    val status: String, // "UPLOADING", "PAUSED", "FAILED"
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun decodeCompletedParts(): MutableMap<Int, String> {
        val map = mutableMapOf<Int, String>()
        if (completedPartsEncoded.isBlank()) return map
        completedPartsEncoded.split(";").forEach { entry ->
            val idx = entry.indexOf(':')
            if (idx > 0) {
                val partNo = entry.substring(0, idx).toIntOrNull()
                val eTag = entry.substring(idx + 1).trim()
                if (partNo != null && partNo > 0 && eTag.isNotEmpty()) {
                    map[partNo] = eTag
                }
            }
        }
        return map
    }

    companion object {
        fun encodeCompletedParts(parts: Map<Int, String>): String {
            return parts.entries
                .sortedBy { it.key }
                .joinToString(";") { (partNo, eTag) -> "$partNo:${eTag.replace(";", "")}" }
        }
    }
}

@Dao
interface R2UploadCheckpointDao {
    @Query("SELECT * FROM r2_upload_checkpoints WHERE roomCode = :roomCode LIMIT 1")
    suspend fun getForRoom(roomCode: String): R2UploadCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: R2UploadCheckpointEntity)

    @Query("DELETE FROM r2_upload_checkpoints WHERE roomCode = :roomCode")
    suspend fun deleteForRoom(roomCode: String)

    @Query("DELETE FROM r2_upload_checkpoints WHERE updatedAtMs < :cutoffMs")
    suspend fun deleteStaleBefore(cutoffMs: Long)
}
