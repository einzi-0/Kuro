package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.CloudPlaylist
import com.example.data.model.EncryptedChatMessage
import com.example.data.model.KuroThemePreset
import com.example.data.model.LibraryItem
import com.example.data.model.MediaKind
import com.example.data.model.MediaSourceType
import com.example.data.model.ParticipantMatchStatus
import com.example.data.model.R2MediaStatus
import com.example.data.model.RoomParticipant
import com.example.data.model.SyncHealthStatus
import com.example.data.model.UserProfile
import com.example.data.model.VoiceParticipant
import com.example.data.model.WatchRoom
import com.example.data.model.WatchRoomMediaSource
import com.example.data.model.WatchRoomMode
import com.example.data.network.OperationType
import com.example.data.network.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class KuroFirestoreRepository(
    private val db: FirebaseFirestore,
    private val sessionUserId: String = ""
) {

    constructor(context: Context, sessionUserId: String = "") : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        sessionUserId
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing personal cloud data.")
    }

    private fun requireActorId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: sessionUserId.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Sign in with Google or pick a guest display name to join a Watch Room.")
    }

    private fun sanitizeDocId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "").take(64)
        return cleaned.ifBlank { UUID.randomUUID().toString().replace("-", "").take(20) }
    }

    private fun <T> Flow<T>.wrapFirestoreFlow(uid: String, operation: OperationType, path: String): Flow<T> =
        this.catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            val activeActor = auth.currentUser?.uid ?: sessionUserId
            if (exceptionToLog != null && activeActor == uid) {
                handleFirestoreError(exceptionToLog, operation, path)
            }
            throw error
        }

    // --- USER PROFILE ---

    fun observeUserProfile(): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .wrapFirestoreFlow(uid, OperationType.GET, path)
        )
    }

    suspend fun ensureUserProfile(
        displayName: String,
        themePreset: KuroThemePreset,
        audioReactiveGlow: Boolean,
        lowEndMode: Boolean
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val safeName = displayName.trim().ifBlank { "Kuro Viewer" }.take(80)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "themePreset" to themePreset.name,
                    "audioReactiveGlow" to audioReactiveGlow,
                    "lowEndMode" to lowEndMode,
                    "subtitleFontSizeSp" to 18.0,
                    "subtitleOffsetMs" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserPreferences(
        themePreset: KuroThemePreset? = null,
        audioReactiveGlow: Boolean? = null,
        lowEndMode: Boolean? = null,
        subtitleFontSizeSp: Double? = null,
        subtitleOffsetMs: Long? = null
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            themePreset?.let { updates["themePreset"] = it.name }
            audioReactiveGlow?.let { updates["audioReactiveGlow"] = it }
            lowEndMode?.let { updates["lowEndMode"] = it }
            subtitleFontSizeSp?.let { updates["subtitleFontSizeSp"] = it.coerceIn(12.0, 40.0) }
            subtitleOffsetMs?.let { updates["subtitleOffsetMs"] = it.coerceIn(-15000L, 15000L) }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- LIBRARY ITEMS ---

    fun observeLibraryItems(): Flow<List<LibraryItem>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/libraryItems"
        emitAll(
            db.collection("users").document(uid).collection("libraryItems")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(LibraryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    suspend fun addLibraryItem(
        title: String,
        rawFilename: String,
        sourceUrl: String,
        sourceType: MediaSourceType,
        releaseGroup: String = "",
        resolution: String = "",
        episodeNumber: Int = 0,
        anilistId: Int = 0,
        coverUrl: String = "",
        bannerUrl: String = "",
        synopsis: String = "",
        genres: List<String> = emptyList(),
        mediaKind: MediaKind = MediaKind.VIDEO,
        customDocId: String? = null
    ): Result<String> {
        var path = "users/unknown/libraryItems"
        return try {
            val uid = requireUserId()
            val safeTitle = title.trim().ifBlank { "Untitled Stream" }.take(200)
            val safeUrl = sourceUrl.trim().take(2048)
            require(safeUrl.isNotEmpty()) { "Media URL is required" }

            val colRef = db.collection("users").document(uid).collection("libraryItems")
            val docId = if (customDocId.isNullOrBlank()) {
                sanitizeDocId("media_${UUID.randomUUID().toString().replace("-", "").take(16)}")
            } else sanitizeDocId(customDocId)
            val docRef = colRef.document(docId)
            path = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "rawFilename" to rawFilename.take(300),
                "sourceUrl" to safeUrl,
                "sourceType" to sourceType.name,
                "releaseGroup" to releaseGroup.take(80),
                "resolution" to resolution.take(40),
                "episodeNumber" to episodeNumber.coerceIn(0, 9999),
                "anilistId" to anilistId.coerceIn(0, 99999999),
                "coverUrl" to coverUrl.take(1024),
                "bannerUrl" to bannerUrl.take(1024),
                "synopsis" to synopsis.take(2000),
                "genres" to genres.take(12),
                "mediaKind" to mediaKind.name,
                "lastPositionMs" to 0L,
                "durationMs" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePlaybackProgress(itemId: String, positionMs: Long, durationMs: Long): Result<Unit> {
        var path = "users/unknown/libraryItems/$itemId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(itemId)
            val docRef = db.collection("users").document(uid).collection("libraryItems").document(safeId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "lastPositionMs" to positionMs.coerceIn(0L, 86_400_000L),
                    "durationMs" to durationMs.coerceIn(0L, 86_400_000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteLibraryItem(itemId: String): Result<Unit> {
        var path = "users/unknown/libraryItems/$itemId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(itemId)
            val docRef = db.collection("users").document(uid).collection("libraryItems").document(safeId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- CLOUD PLAYLISTS ---

    fun observePlaylists(): Flow<List<CloudPlaylist>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/playlists"
        emitAll(
            db.collection("users").document(uid).collection("playlists")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudPlaylist::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    suspend fun createPlaylist(
        name: String,
        description: String,
        collaborative: Boolean,
        itemIds: List<String> = emptyList(),
        coverUrl: String = "",
        customDocId: String? = null
    ): Result<String> {
        var path = "users/unknown/playlists"
        return try {
            val uid = requireUserId()
            val safeName = name.trim().ifBlank { "Untitled Playlist" }.take(100)
            val docId = if (customDocId.isNullOrBlank()) {
                sanitizeDocId("pl_${UUID.randomUUID().toString().replace("-", "").take(14)}")
            } else sanitizeDocId(customDocId)
            val docRef = db.collection("users").document(uid).collection("playlists").document(docId)
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to safeName,
                "description" to description.trim().take(500),
                "coverUrl" to coverUrl.take(1024),
                "itemIds" to itemIds.take(200),
                "collaborative" to collaborative,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePlaylistItems(playlistId: String, itemIds: List<String>): Result<Unit> {
        var path = "users/unknown/playlists/$playlistId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(playlistId)
            val docRef = db.collection("users").document(uid).collection("playlists").document(safeId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "itemIds" to itemIds.distinct().take(200),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> {
        var path = "users/unknown/playlists/$playlistId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(playlistId)
            val docRef = db.collection("users").document(uid).collection("playlists").document(safeId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- WATCH PARTIES & COLLABORATIVE LISTENING ROOMS ---

    fun observeMyRooms(): Flow<List<WatchRoom>> = flow {
        val uid = requireActorId()
        val path = "rooms"
        emitAll(
            db.collection("rooms")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(WatchRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.status == "ACTIVE" }
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    fun observeRoom(roomCode: String): Flow<WatchRoom?> = flow {
        val uid = requireActorId()
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode"
        emitAll(
            db.collection("rooms").document(safeCode)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(WatchRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .wrapFirestoreFlow(uid, OperationType.GET, path)
        )
    }

    suspend fun createRoom(
        roomCode: String,
        title: String,
        mode: WatchRoomMode,
        mediaUrl: String,
        mediaTitle: String,
        coverUrl: String,
        e2eeSaltB64: String,
        hostDisplayName: String
    ): Result<String> {
        val safeCode = sanitizeDocId(roomCode.uppercase()).take(12)
        val path = "rooms/$safeCode"
        return try {
            val uid = requireUserId()
            require(safeCode.length >= 4) { "Room code must be at least 4 characters" }
            val sanitizedMediaUrl = sanitizeSharedMediaUrl(mediaUrl)
            val payload = mapOf(
                "hostUid" to uid,
                "hostName" to hostDisplayName.trim().ifBlank { "Host" }.take(80),
                "roomCode" to safeCode,
                "title" to title.trim().ifBlank { "Kuro Party" }.take(120),
                "mode" to mode.name,
                "status" to "ACTIVE",
                "mediaUrl" to sanitizedMediaUrl,
                "mediaTitle" to if (sanitizedMediaUrl.isNotBlank()) mediaTitle.trim().take(200) else "",
                "coverUrl" to if (sanitizedMediaUrl.isNotBlank()) coverUrl.trim().take(1024) else "",
                "playing" to false,
                "positionMs" to 0L,
                "playbackSpeed" to 1.0,
                "syncVersion" to 0L,
                "lastSyncedByUid" to uid,
                "e2eeSaltB64" to e2eeSaltB64.take(128),
                "memberUids" to listOf(uid),
                "mediaSourceType" to WatchRoomMediaSource.DIRECT.name,
                "r2MediaId" to "",
                "r2Status" to R2MediaStatus.NONE.name,
                "r2FileName" to "",
                "r2MimeType" to "",
                "r2FileSizeBytes" to 0L,
                "r2ExpiresAtMs" to 0L,
                "directMediaFingerprint" to "",
                "directMediaSizeBytes" to 0L,
                "directMediaDurationMs" to 0L,
                "directMediaFormat" to "",
                "directMediaLabel" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("rooms").document(safeCode).set(payload).await()
            Result.success(safeCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinRoomByCode(roomCode: String): Result<WatchRoom> {
        val safeCode = sanitizeDocId(roomCode.uppercase()).take(12)
        val path = "rooms/$safeCode"
        return try {
            val uid = requireActorId()
            val docRef = db.collection("rooms").document(safeCode)
            val snap = docRef.get().await()
            val room = snap.toObject(WatchRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalArgumentException("Room $safeCode not found."))
            if (room.status == "ENDED") {
                return Result.failure(IllegalStateException("Room $safeCode has already ended."))
            }
            if (uid !in room.memberUids) {
                val updatedMembers = (room.memberUids + uid).distinct().take(20)
                docRef.update(
                    mapOf(
                        "memberUids" to updatedMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(room.copy(memberUids = updatedMembers))
            } else {
                Result.success(room)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun syncRoomPlayback(
        roomCode: String,
        playing: Boolean,
        positionMs: Long,
        playbackSpeed: Double = 1.0,
        mediaUrl: String? = null,
        mediaTitle: String? = null,
        coverUrl: String? = null
    ): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode"
        return try {
            val uid = requireActorId()
            val updates = mutableMapOf<String, Any>(
                "playing" to playing,
                "positionMs" to positionMs.coerceIn(0L, 86_400_000L),
                "playbackSpeed" to playbackSpeed.coerceIn(0.25, 4.0),
                "syncVersion" to FieldValue.increment(1L),
                "lastSyncedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            mediaUrl?.let { updates["mediaUrl"] = sanitizeSharedMediaUrl(it) }
            mediaTitle?.let { updates["mediaTitle"] = it.take(200) }
            coverUrl?.let { updates["coverUrl"] = it.take(1024) }
            db.collection("rooms").document(safeCode).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Host-only update for Cloudflare R2 shared media lifecycle in an active WatchRoom.
     * Never writes local `content://` URIs or presigned tokens to Firestore.
     */
    suspend fun updateRoomR2MediaState(
        roomCode: String,
        mediaSourceType: WatchRoomMediaSource,
        r2MediaId: String,
        r2Status: R2MediaStatus,
        r2FileName: String,
        r2MimeType: String,
        r2FileSizeBytes: Long,
        r2ExpiresAtMs: Long,
        mediaTitle: String? = null,
        coverUrl: String? = null,
        resetPlayback: Boolean = false
    ): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode"
        return try {
            val uid = requireUserId()
            val updates = mutableMapOf<String, Any>(
                "mediaSourceType" to mediaSourceType.name,
                "r2MediaId" to sanitizeDocId(r2MediaId).take(64).let { if (r2MediaId.isBlank()) "" else it },
                "r2Status" to r2Status.name,
                "r2FileName" to r2FileName.trim().take(255),
                "r2MimeType" to r2MimeType.trim().take(80),
                "r2FileSizeBytes" to r2FileSizeBytes.coerceIn(0L, 21_474_836_480L),
                "r2ExpiresAtMs" to r2ExpiresAtMs.coerceAtLeast(0L),
                "syncVersion" to FieldValue.increment(1L),
                "lastSyncedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (mediaSourceType == WatchRoomMediaSource.R2_SHARED) {
                updates["mediaUrl"] = ""
            }
            mediaTitle?.let { updates["mediaTitle"] = it.trim().take(200) }
            coverUrl?.let { updates["coverUrl"] = it.trim().take(1024) }
            if (resetPlayback) {
                updates["playing"] = false
                updates["positionMs"] = 0L
                updates["playbackSpeed"] = 1.0
            }
            db.collection("rooms").document(safeCode).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Host-only update binding a locally fingerprinted video for Direct Playback Synchronisation
     * (no upload to R2 required; each participant matches their local copy against this fingerprint).
     */
    suspend fun updateRoomDirectPlaybackMedia(
        roomCode: String,
        fingerprintHash: String,
        fileSizeBytes: Long,
        durationMs: Long,
        formatLabel: String,
        displayLabel: String,
        mediaTitle: String,
        resetPlayback: Boolean = true
    ): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode"
        return try {
            val uid = requireUserId()
            val safeHash = fingerprintHash.trim().replace(Regex("[^a-zA-Z0-9:_\\-]"), "").take(128)
            val updates = mutableMapOf<String, Any>(
                "mediaSourceType" to WatchRoomMediaSource.LOCAL_DIRECT_SYNC.name,
                "mediaUrl" to "",
                "mediaTitle" to mediaTitle.trim().ifBlank { displayLabel }.take(200),
                "directMediaFingerprint" to safeHash,
                "directMediaSizeBytes" to fileSizeBytes.coerceIn(0L, 1_099_511_627_776L),
                "directMediaDurationMs" to durationMs.coerceIn(0L, 86_400_000L),
                "directMediaFormat" to formatLabel.trim().take(24),
                "directMediaLabel" to displayLabel.trim().take(255),
                "syncVersion" to FieldValue.increment(1L),
                "lastSyncedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (resetPlayback) {
                updates["playing"] = false
                updates["positionMs"] = 0L
                updates["playbackSpeed"] = 1.0
            }
            db.collection("rooms").document(safeCode).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun transferRoomHost(roomCode: String, newHostUid: String, newHostName: String): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode"
        return try {
            requireUserId()
            db.collection("rooms").document(safeCode).update(
                mapOf(
                    "hostUid" to newHostUid.trim().take(128),
                    "hostName" to newHostName.trim().ifBlank { "Host" }.take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveRoomAsMember(roomCode: String, currentMembers: List<String>): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode"
        return try {
            val uid = requireActorId()
            runCatching {
                db.collection("rooms").document(safeCode)
                    .collection("participants").document(uid).delete().await()
            }
            if (auth.currentUser != null && uid in currentMembers) {
                val remaining = currentMembers.filter { it != uid }
                if (remaining.isNotEmpty()) {
                    db.collection("rooms").document(safeCode).update(
                        mapOf(
                            "memberUids" to remaining,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun endRoom(roomCode: String, markR2Deleted: Boolean = false): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode"
        return try {
            requireUserId()
            val updates = mutableMapOf<String, Any>(
                "status" to "ENDED",
                "playing" to false,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (markR2Deleted) {
                updates["r2Status"] = R2MediaStatus.DELETED.name
            }
            db.collection("rooms").document(safeCode).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- WATCH ROOM PARTICIPANTS & DIRECT PLAYBACK READINESS ---

    fun observeRoomParticipants(roomCode: String): Flow<List<RoomParticipant>> = flow {
        val uid = requireActorId()
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode/participants"
        emitAll(
            db.collection("rooms").document(safeCode).collection("participants")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        RoomParticipant::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(compareByDescending<RoomParticipant> { it.isHost }.thenBy { it.displayName.lowercase() })
                }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    suspend fun upsertRoomParticipant(
        roomCode: String,
        displayName: String,
        isHost: Boolean,
        fileFingerprint: String,
        fileSizeBytes: Long,
        fileDurationMs: Long,
        fileLabel: String,
        matchStatus: ParticipantMatchStatus,
        syncStatus: SyncHealthStatus,
        driftMs: Long,
        memberUids: List<String>
    ): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        var path = "rooms/$safeCode/participants/unknown"
        return try {
            val uid = requireActorId()
            path = "rooms/$safeCode/participants/$uid"
            val docRef = db.collection("rooms").document(safeCode)
                .collection("participants").document(uid)
            val scopedMembers = (memberUids + uid).distinct().take(20)
            val safeName = displayName.trim().ifBlank { "Viewer" }.take(80)
            val safeHash = fileFingerprint.trim().replace(Regex("[^a-zA-Z0-9:_\\-]"), "").take(128)
            val clampedDrift = driftMs.coerceIn(-86_400_000L, 86_400_000L)

            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "isHost" to isHost,
                    "fileFingerprint" to safeHash,
                    "fileSizeBytes" to fileSizeBytes.coerceIn(0L, 1_099_511_627_776L),
                    "fileDurationMs" to fileDurationMs.coerceIn(0L, 86_400_000L),
                    "fileLabel" to fileLabel.trim().take(255),
                    "matchStatus" to matchStatus.name,
                    "syncStatus" to syncStatus.name,
                    "driftMs" to clampedDrift,
                    "memberUids" to scopedMembers,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to safeName,
                        "isHost" to isHost,
                        "fileFingerprint" to safeHash,
                        "fileSizeBytes" to fileSizeBytes.coerceIn(0L, 1_099_511_627_776L),
                        "fileDurationMs" to fileDurationMs.coerceIn(0L, 86_400_000L),
                        "fileLabel" to fileLabel.trim().take(255),
                        "matchStatus" to matchStatus.name,
                        "syncStatus" to syncStatus.name,
                        "driftMs" to clampedDrift,
                        "memberUids" to scopedMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun sanitizeSharedMediaUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().take(2048)
        return if (trimmed.startsWith("content://", ignoreCase = true) ||
            trimmed.startsWith("file://", ignoreCase = true)
        ) {
            ""
        } else {
            trimmed
        }
    }

    // --- E2EE CHAT MESSAGES ---

    fun observeRoomMessages(roomCode: String): Flow<List<EncryptedChatMessage>> = flow {
        val uid = requireActorId()
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode/messages"
        emitAll(
            db.collection("rooms").document(safeCode).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        EncryptedChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt?.toDate()?.time ?: 0L }
                }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    suspend fun sendEncryptedMessage(
        roomCode: String,
        senderName: String,
        ciphertextB64: String,
        ivB64: String,
        memberUids: List<String>
    ): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val msgId = sanitizeDocId("msg_${UUID.randomUUID().toString().replace("-", "").take(16)}")
        val path = "rooms/$safeCode/messages/$msgId"
        return try {
            val uid = requireActorId()
            val scopedMembers = (memberUids + uid).distinct().take(20)
            val payload = mapOf(
                "senderUid" to uid,
                "senderName" to senderName.trim().ifBlank { "Member" }.take(80),
                "ciphertextB64" to ciphertextB64.take(4096),
                "ivB64" to ivB64.take(64),
                "memberUids" to scopedMembers,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("rooms").document(safeCode).collection("messages")
                .document(msgId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- DISCORD-STYLE VOICE CHANNEL PRESENCE & WEBRTC SIGNALING ---

    fun observeVoiceParticipants(roomCode: String): Flow<List<VoiceParticipant>> = flow {
        val uid = requireActorId()
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode/voiceParticipants"
        emitAll(
            db.collection("rooms").document(safeCode).collection("voiceParticipants")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VoiceParticipant::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.displayName.lowercase() }
                }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    suspend fun joinOrUpdateVoice(
        roomCode: String,
        displayName: String,
        muted: Boolean,
        deafened: Boolean,
        speakingLevel: Double,
        memberUids: List<String>,
        sdpSignal: String = "",
        iceCandidate: String = ""
    ): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        var path = "rooms/$safeCode/voiceParticipants/unknown"
        return try {
            val uid = requireActorId()
            path = "rooms/$safeCode/voiceParticipants/$uid"
            val docRef = db.collection("rooms").document(safeCode)
                .collection("voiceParticipants").document(uid)
            val scopedMembers = (memberUids + uid).distinct().take(20)
            val safeName = displayName.trim().ifBlank { "Listener" }.take(80)
            val clampedLevel = speakingLevel.coerceIn(0.0, 1.0)

            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "muted" to muted,
                    "deafened" to deafened,
                    "speakingLevel" to clampedLevel,
                    "sdpSignal" to sdpSignal.take(8192),
                    "iceCandidate" to iceCandidate.take(2048),
                    "memberUids" to scopedMembers,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to safeName,
                        "muted" to muted,
                        "deafened" to deafened,
                        "speakingLevel" to clampedLevel,
                        "sdpSignal" to sdpSignal.take(8192),
                        "iceCandidate" to iceCandidate.take(2048),
                        "memberUids" to scopedMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveVoice(roomCode: String): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        var path = "rooms/$safeCode/voiceParticipants/unknown"
        return try {
            val uid = requireActorId()
            path = "rooms/$safeCode/voiceParticipants/$uid"
            db.collection("rooms").document(safeCode)
                .collection("voiceParticipants").document(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
