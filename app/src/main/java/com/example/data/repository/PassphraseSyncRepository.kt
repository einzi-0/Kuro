package com.example.data.repository

import android.content.Context
import android.os.Build
import com.example.R
import com.example.data.crypto.SyncVaultCrypto
import com.example.data.crypto.SyncVaultCrypto.SyncBookmarkRecord
import com.example.data.crypto.SyncVaultCrypto.SyncLibraryRecord
import com.example.data.crypto.SyncVaultCrypto.SyncProgressRecord
import com.example.data.crypto.SyncVaultCrypto.SyncVaultKeys
import com.example.data.model.LibraryItem
import com.example.data.model.MediaBookmark
import com.example.data.network.OperationType
import com.example.data.network.handleFirestoreError
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

data class SyncVaultSnapshot(
    val library: List<SyncLibraryRecord> = emptyList(),
    val progress: List<SyncProgressRecord> = emptyList(),
    val bookmarks: List<SyncBookmarkRecord> = emptyList()
)

/**
 * Shared Cross-Platform Firebase Firestore Passphrase-Sync Backend (Protocol v1).
 *
 * Syncs client-side AES-256-GCM encrypted Library items, Watch Progress, and Bookmarks
 * under `/syncVaults/{vaultId}/{library|progress|bookmarks}/{docKey}` using zero Google Auth.
 *
 * Strictly excludes S3/R2 secret keys (`StorageProfile`) and strips Android `content://`/`file://` URIs
 * so future Windows, Linux, and Web Kuro apps can read/write the exact same vault seamlessly.
 */
class PassphraseSyncRepository(
    private val db: FirebaseFirestore,
    private val actorId: String
) {
    constructor(context: Context, actorId: String) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        actorId
    )

    private fun vaultDoc(keys: SyncVaultKeys) =
        db.collection("syncVaults").document(keys.vaultId)

    private fun deviceLabel(): String =
        "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android" }.take(64)

    /**
     * Ensures the `/syncVaults/{vaultId}` manifest exists with the immutable `writeTokenHash`
     * derived from the user's sync passphrase.
     */
    suspend fun ensureVaultManifest(keys: SyncVaultKeys, label: String = deviceLabel()): Result<Boolean> {
        val path = "syncVaults/${keys.vaultId}"
        return try {
            val docRef = vaultDoc(keys)
            val snap = docRef.get().await()
            val now = System.currentTimeMillis()
            if (!snap.exists()) {
                val payload = mapOf(
                    "schemaVersion" to SyncVaultCrypto.PROTOCOL_SCHEMA_VERSION,
                    "writeTokenHash" to keys.writeTokenHash,
                    "writeProof" to keys.writeProof,
                    "updatedAtMs" to now,
                    "lastDeviceLabel" to label.trim().ifBlank { "Kuro Android" }.take(64)
                )
                docRef.set(payload).await()
                Result.success(true) // newly created
            } else {
                val remoteHash = snap.getString("writeTokenHash").orEmpty()
                if (remoteHash != keys.writeTokenHash) {
                    return Result.failure(IllegalStateException("Vault verification mismatch. Check passphrase."))
                }
                docRef.update(
                    mapOf(
                        "writeProof" to keys.writeProof,
                        "updatedAtMs" to now,
                        "lastDeviceLabel" to label.trim().ifBlank { "Kuro Android" }.take(64)
                    )
                ).await()
                Result.success(false) // linked existing
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, actorId)
            Result.failure(e)
        }
    }

    suspend fun pushLibraryItems(keys: SyncVaultKeys, items: List<LibraryItem>): Result<Int> {
        val path = "syncVaults/${keys.vaultId}/library"
        return try {
            var pushed = 0
            val col = vaultDoc(keys).collection("library")
            for (item in items) {
                val record = SyncLibraryRecord(
                    id = item.id,
                    title = item.title.take(200),
                    rawFilename = item.rawFilename.take(255),
                    sourceUrl = SyncVaultCrypto.sanitizeMediaUrlForCrossPlatform(item.sourceUrl),
                    sourceType = item.sourceType,
                    releaseGroup = item.releaseGroup.take(80),
                    resolution = item.resolution.take(32),
                    episodeNumber = item.episodeNumber,
                    anilistId = item.anilistId,
                    coverUrl = item.coverUrl.take(1024),
                    bannerUrl = item.bannerUrl.take(1024),
                    synopsis = item.synopsis.take(1500),
                    genres = item.genres.take(12),
                    mediaKind = item.mediaKind,
                    category = item.category.take(64),
                    watched = item.watched,
                    lastPositionMs = item.lastPositionMs,
                    durationMs = item.durationMs,
                    updatedAtMs = item.updatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    deleted = false
                )
                val docKey = SyncVaultCrypto.stableDocKey("lib", item.id)
                val envelope = SyncVaultCrypto.encryptEnvelope(encodeLibraryRecord(record), keys.aesKeyBytes)
                val payload = mapOf(
                    "schemaVersion" to SyncVaultCrypto.PROTOCOL_SCHEMA_VERSION,
                    "writeProof" to keys.writeProof,
                    "ciphertextB64" to envelope.ciphertextB64,
                    "ivB64" to envelope.ivB64,
                    "updatedAtMs" to record.updatedAtMs,
                    "deleted" to false
                )
                col.document(docKey).set(payload).await()
                pushed++
            }
            Result.success(pushed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, actorId)
            Result.failure(e)
        }
    }

    suspend fun pushLibraryTombstone(keys: SyncVaultKeys, itemId: String, updatedAtMs: Long = System.currentTimeMillis()): Result<Unit> {
        val docKey = SyncVaultCrypto.stableDocKey("lib", itemId)
        val path = "syncVaults/${keys.vaultId}/library/$docKey"
        return try {
            val tombstone = JSONObject().apply {
                put("id", itemId)
                put("updatedAtMs", updatedAtMs)
                put("deleted", true)
            }.toString()
            val envelope = SyncVaultCrypto.encryptEnvelope(tombstone, keys.aesKeyBytes)
            vaultDoc(keys).collection("library").document(docKey).set(
                mapOf(
                    "schemaVersion" to SyncVaultCrypto.PROTOCOL_SCHEMA_VERSION,
                    "writeProof" to keys.writeProof,
                    "ciphertextB64" to envelope.ciphertextB64,
                    "ivB64" to envelope.ivB64,
                    "updatedAtMs" to updatedAtMs,
                    "deleted" to true
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, actorId)
            Result.failure(e)
        }
    }

    suspend fun pushProgress(keys: SyncVaultKeys, record: SyncProgressRecord): Result<Unit> {
        val docKey = SyncVaultCrypto.stableDocKey("prg", record.mediaId)
        val path = "syncVaults/${keys.vaultId}/progress/$docKey"
        return try {
            val envelope = SyncVaultCrypto.encryptEnvelope(encodeProgressRecord(record), keys.aesKeyBytes)
            vaultDoc(keys).collection("progress").document(docKey).set(
                mapOf(
                    "schemaVersion" to SyncVaultCrypto.PROTOCOL_SCHEMA_VERSION,
                    "writeProof" to keys.writeProof,
                    "ciphertextB64" to envelope.ciphertextB64,
                    "ivB64" to envelope.ivB64,
                    "updatedAtMs" to record.updatedAtMs,
                    "deleted" to record.deleted
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, actorId)
            Result.failure(e)
        }
    }

    suspend fun pushBookmark(
        keys: SyncVaultKeys,
        bookmark: MediaBookmark,
        deleted: Boolean = false,
        updatedAtMs: Long = System.currentTimeMillis()
    ): Result<Unit> {
        val docKey = SyncVaultCrypto.stableDocKey("bmk", bookmark.id)
        val path = "syncVaults/${keys.vaultId}/bookmarks/$docKey"
        return try {
            val record = SyncBookmarkRecord(
                id = bookmark.id,
                mediaId = bookmark.mediaId,
                mediaTitle = bookmark.mediaTitle.take(200),
                positionMs = bookmark.positionMs,
                note = bookmark.note.take(400),
                createdAtMs = bookmark.createdAtMs,
                updatedAtMs = updatedAtMs,
                deleted = deleted
            )
            val envelope = SyncVaultCrypto.encryptEnvelope(encodeBookmarkRecord(record), keys.aesKeyBytes)
            vaultDoc(keys).collection("bookmarks").document(docKey).set(
                mapOf(
                    "schemaVersion" to SyncVaultCrypto.PROTOCOL_SCHEMA_VERSION,
                    "writeProof" to keys.writeProof,
                    "ciphertextB64" to envelope.ciphertextB64,
                    "ivB64" to envelope.ivB64,
                    "updatedAtMs" to updatedAtMs,
                    "deleted" to deleted
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, actorId)
            Result.failure(e)
        }
    }

    suspend fun pullFullSnapshot(keys: SyncVaultKeys): Result<SyncVaultSnapshot> {
        val path = "syncVaults/${keys.vaultId}"
        return try {
            val libDocs = vaultDoc(keys).collection("library").get().await().documents
            val prgDocs = vaultDoc(keys).collection("progress").get().await().documents
            val bmkDocs = vaultDoc(keys).collection("bookmarks").get().await().documents

            val library = libDocs.mapNotNull { doc ->
                decryptAndDecodeLibrary(
                    ciphertextB64 = doc.getString("ciphertextB64").orEmpty(),
                    ivB64 = doc.getString("ivB64").orEmpty(),
                    deleted = doc.getBoolean("deleted") ?: false,
                    updatedAtMs = doc.getLong("updatedAtMs") ?: 0L,
                    aesKeyBytes = keys.aesKeyBytes
                )
            }
            val progress = prgDocs.mapNotNull { doc ->
                decryptAndDecodeProgress(
                    ciphertextB64 = doc.getString("ciphertextB64").orEmpty(),
                    ivB64 = doc.getString("ivB64").orEmpty(),
                    deleted = doc.getBoolean("deleted") ?: false,
                    updatedAtMs = doc.getLong("updatedAtMs") ?: 0L,
                    aesKeyBytes = keys.aesKeyBytes
                )
            }
            val bookmarks = bmkDocs.mapNotNull { doc ->
                decryptAndDecodeBookmark(
                    ciphertextB64 = doc.getString("ciphertextB64").orEmpty(),
                    ivB64 = doc.getString("ivB64").orEmpty(),
                    deleted = doc.getBoolean("deleted") ?: false,
                    updatedAtMs = doc.getLong("updatedAtMs") ?: 0L,
                    aesKeyBytes = keys.aesKeyBytes
                )
            }
            Result.success(SyncVaultSnapshot(library = library, progress = progress, bookmarks = bookmarks))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path, actorId)
            Result.failure(e)
        }
    }

    fun observeVaultSnapshot(keys: SyncVaultKeys): Flow<SyncVaultSnapshot> {
        val libFlow = vaultDoc(keys).collection("library").snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    decryptAndDecodeLibrary(
                        ciphertextB64 = doc.getString("ciphertextB64").orEmpty(),
                        ivB64 = doc.getString("ivB64").orEmpty(),
                        deleted = doc.getBoolean("deleted") ?: false,
                        updatedAtMs = doc.getLong("updatedAtMs") ?: 0L,
                        aesKeyBytes = keys.aesKeyBytes
                    )
                }
            }
            .catch { emit(emptyList()) }

        val prgFlow = vaultDoc(keys).collection("progress").snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    decryptAndDecodeProgress(
                        ciphertextB64 = doc.getString("ciphertextB64").orEmpty(),
                        ivB64 = doc.getString("ivB64").orEmpty(),
                        deleted = doc.getBoolean("deleted") ?: false,
                        updatedAtMs = doc.getLong("updatedAtMs") ?: 0L,
                        aesKeyBytes = keys.aesKeyBytes
                    )
                }
            }
            .catch { emit(emptyList()) }

        val bmkFlow = vaultDoc(keys).collection("bookmarks").snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    decryptAndDecodeBookmark(
                        ciphertextB64 = doc.getString("ciphertextB64").orEmpty(),
                        ivB64 = doc.getString("ivB64").orEmpty(),
                        deleted = doc.getBoolean("deleted") ?: false,
                        updatedAtMs = doc.getLong("updatedAtMs") ?: 0L,
                        aesKeyBytes = keys.aesKeyBytes
                    )
                }
            }
            .catch { emit(emptyList()) }

        return combine(libFlow, prgFlow, bmkFlow) { lib, prg, bmk ->
            SyncVaultSnapshot(library = lib, progress = prg, bookmarks = bmk)
        }
    }

    // ─── CROSS-PLATFORM JSON ENVELOPE CODECS ───

    private fun encodeLibraryRecord(r: SyncLibraryRecord): String = JSONObject().apply {
        put("id", r.id)
        put("title", r.title)
        put("rawFilename", r.rawFilename)
        put("sourceUrl", r.sourceUrl)
        put("sourceType", r.sourceType)
        put("releaseGroup", r.releaseGroup)
        put("resolution", r.resolution)
        put("episodeNumber", r.episodeNumber)
        put("anilistId", r.anilistId)
        put("coverUrl", r.coverUrl)
        put("bannerUrl", r.bannerUrl)
        put("synopsis", r.synopsis)
        put("genres", JSONArray(r.genres))
        put("mediaKind", r.mediaKind)
        put("category", r.category)
        put("watched", r.watched)
        put("lastPositionMs", r.lastPositionMs)
        put("durationMs", r.durationMs)
        put("updatedAtMs", r.updatedAtMs)
        put("deleted", r.deleted)
    }.toString()

    private fun decryptAndDecodeLibrary(
        ciphertextB64: String,
        ivB64: String,
        deleted: Boolean,
        updatedAtMs: Long,
        aesKeyBytes: ByteArray
    ): SyncLibraryRecord? {
        if (ciphertextB64.isBlank() || ivB64.isBlank()) return null
        val jsonStr = SyncVaultCrypto.decryptEnvelope(ciphertextB64, ivB64, aesKeyBytes).getOrNull() ?: return null
        return runCatching {
            val o = JSONObject(jsonStr)
            val genresArr = o.optJSONArray("genres")
            val genres = buildList {
                if (genresArr != null) {
                    for (i in 0 until genresArr.length()) {
                        val g = genresArr.optString(i).trim()
                        if (g.isNotEmpty()) add(g)
                    }
                }
            }
            SyncLibraryRecord(
                id = o.optString("id"),
                title = o.optString("title"),
                rawFilename = o.optString("rawFilename"),
                sourceUrl = SyncVaultCrypto.sanitizeMediaUrlForCrossPlatform(o.optString("sourceUrl")),
                sourceType = o.optString("sourceType", "CLOUDFLARE_R2"),
                releaseGroup = o.optString("releaseGroup"),
                resolution = o.optString("resolution"),
                episodeNumber = o.optInt("episodeNumber", 0),
                anilistId = o.optInt("anilistId", 0),
                coverUrl = o.optString("coverUrl"),
                bannerUrl = o.optString("bannerUrl"),
                synopsis = o.optString("synopsis"),
                genres = genres,
                mediaKind = o.optString("mediaKind", "VIDEO"),
                category = o.optString("category", "Watching"),
                watched = o.optBoolean("watched", false),
                lastPositionMs = o.optLong("lastPositionMs", 0L),
                durationMs = o.optLong("durationMs", 0L),
                updatedAtMs = maxOf(o.optLong("updatedAtMs", 0L), updatedAtMs),
                deleted = deleted || o.optBoolean("deleted", false)
            ).takeIf { it.id.isNotBlank() }
        }.getOrNull()
    }

    private fun encodeProgressRecord(r: SyncProgressRecord): String = JSONObject().apply {
        put("mediaId", r.mediaId)
        put("title", r.title)
        put("positionMs", r.positionMs)
        put("durationMs", r.durationMs)
        put("completed", r.completed)
        put("updatedAtMs", r.updatedAtMs)
        put("deleted", r.deleted)
    }.toString()

    private fun decryptAndDecodeProgress(
        ciphertextB64: String,
        ivB64: String,
        deleted: Boolean,
        updatedAtMs: Long,
        aesKeyBytes: ByteArray
    ): SyncProgressRecord? {
        if (ciphertextB64.isBlank() || ivB64.isBlank()) return null
        val jsonStr = SyncVaultCrypto.decryptEnvelope(ciphertextB64, ivB64, aesKeyBytes).getOrNull() ?: return null
        return runCatching {
            val o = JSONObject(jsonStr)
            SyncProgressRecord(
                mediaId = o.optString("mediaId"),
                title = o.optString("title"),
                positionMs = o.optLong("positionMs", 0L),
                durationMs = o.optLong("durationMs", 0L),
                completed = o.optBoolean("completed", false),
                updatedAtMs = maxOf(o.optLong("updatedAtMs", 0L), updatedAtMs),
                deleted = deleted || o.optBoolean("deleted", false)
            ).takeIf { it.mediaId.isNotBlank() }
        }.getOrNull()
    }

    private fun encodeBookmarkRecord(r: SyncBookmarkRecord): String = JSONObject().apply {
        put("id", r.id)
        put("mediaId", r.mediaId)
        put("mediaTitle", r.mediaTitle)
        put("positionMs", r.positionMs)
        put("note", r.note)
        put("createdAtMs", r.createdAtMs)
        put("updatedAtMs", r.updatedAtMs)
        put("deleted", r.deleted)
    }.toString()

    private fun decryptAndDecodeBookmark(
        ciphertextB64: String,
        ivB64: String,
        deleted: Boolean,
        updatedAtMs: Long,
        aesKeyBytes: ByteArray
    ): SyncBookmarkRecord? {
        if (ciphertextB64.isBlank() || ivB64.isBlank()) return null
        val jsonStr = SyncVaultCrypto.decryptEnvelope(ciphertextB64, ivB64, aesKeyBytes).getOrNull() ?: return null
        return runCatching {
            val o = JSONObject(jsonStr)
            SyncBookmarkRecord(
                id = o.optString("id"),
                mediaId = o.optString("mediaId"),
                mediaTitle = o.optString("mediaTitle"),
                positionMs = o.optLong("positionMs", 0L),
                note = o.optString("note"),
                createdAtMs = o.optLong("createdAtMs", 0L),
                updatedAtMs = maxOf(o.optLong("updatedAtMs", 0L), updatedAtMs),
                deleted = deleted || o.optBoolean("deleted", false)
            ).takeIf { it.id.isNotBlank() }
        }.getOrNull()
    }
}
