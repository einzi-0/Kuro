package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.DanmakuComment
import com.example.data.model.DanmakuMode
import com.example.data.model.EncryptedChatMessage
import com.example.data.model.NtpSyncMetrics
import com.example.data.model.ParticipantMatchStatus
import com.example.data.model.R2MediaStatus
import com.example.data.model.RoomParticipant
import com.example.data.model.SyncHealthStatus
import com.example.data.model.VoiceParticipant
import com.example.data.model.WatchPartyQueueItem
import com.example.data.model.WatchRoom
import com.example.data.model.WatchRoomMediaSource
import com.example.data.model.WatchRoomMode
import com.example.media.NtpClockCalibrator
import com.google.firebase.firestore.Source
import com.example.data.network.OperationType
import com.example.data.network.handleFirestoreError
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

/**
 * Account-free Firestore Watch-Party Sync Relay.
 * Uses the user's persistent local Kuro Profile ID (`kuro_...`) and secret room code
 * with zero Google Authentication dependency. Personal library, playlists, bookmarks,
 * and encrypted cloud storage keys live strictly on-device in Room + Android Keystore.
 */
class KuroFirestoreRepository(
    private val db: FirebaseFirestore,
    private val sessionUserId: String
) {

    constructor(context: Context, sessionUserId: String) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        sessionUserId
    )

    private fun requireActorId(): String {
        return sessionUserId.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Local Kuro profile ID is missing.")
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
            if (exceptionToLog != null) {
                handleFirestoreError(exceptionToLog, operation, path, uid)
            }
            throw error
        }

    // --- WATCH PARTIES & COLLABORATIVE LISTENING ROOMS ---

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
        hostDisplayName: String,
        mediaSourceType: WatchRoomMediaSource = WatchRoomMediaSource.DIRECT
    ): Result<String> {
        val safeCode = sanitizeDocId(roomCode.uppercase()).take(12)
        val path = "rooms/$safeCode"
        return try {
            val uid = requireActorId()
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
                "mediaSourceType" to mediaSourceType.name,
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
                "protocolVersion" to 2,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("rooms").document(safeCode).set(payload).await()
            Result.success(safeCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path, sessionUserId)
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
            handleFirestoreError(e, OperationType.UPDATE, path, sessionUserId)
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
            handleFirestoreError(e, OperationType.UPDATE, path, sessionUserId)
            Result.failure(e)
        }
    }

    suspend fun updateRoomSharedCloudMedia(
        roomCode: String,
        mediaSourceType: WatchRoomMediaSource,
        mediaUrl: String,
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
            val uid = requireActorId()
            val updates = mutableMapOf<String, Any>(
                "mediaSourceType" to mediaSourceType.name,
                "mediaUrl" to sanitizeSharedMediaUrl(mediaUrl),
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
            handleFirestoreError(e, OperationType.UPDATE, path, sessionUserId)
            Result.failure(e)
        }
    }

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
            val uid = requireActorId()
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
            handleFirestoreError(e, OperationType.UPDATE, path, sessionUserId)
            Result.failure(e)
        }
    }

    suspend fun transferRoomHost(roomCode: String, newHostUid: String, newHostName: String): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode"
        return try {
            requireActorId()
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
            handleFirestoreError(e, OperationType.UPDATE, path, sessionUserId)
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
            if (uid in currentMembers) {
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
            handleFirestoreError(e, OperationType.UPDATE, path, sessionUserId)
            Result.failure(e)
        }
    }

    suspend fun endRoom(roomCode: String, markR2Deleted: Boolean = false): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode"
        return try {
            val uid = requireActorId()
            val updates = mutableMapOf<String, Any>(
                "status" to "ENDED",
                "playing" to false,
                "lastSyncedByUid" to uid,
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
            handleFirestoreError(e, OperationType.UPDATE, path, sessionUserId)
            Result.failure(e)
        }
    }

    // --- PARTICIPANTS & DIRECT SYNC READINESS ---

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
        memberUids: List<String>,
        avatarUrl: String = "",
        avatarPresetId: Int = 0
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
            val safeAvatarUrl = sanitizeSharedMediaUrl(avatarUrl).take(2048)
            val safeAvatarPreset = avatarPresetId.coerceIn(0, 20)

            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "isHost" to isHost,
                    "avatarUrl" to safeAvatarUrl,
                    "avatarPresetId" to safeAvatarPreset,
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
                        "avatarUrl" to safeAvatarUrl,
                        "avatarPresetId" to safeAvatarPreset,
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
            handleFirestoreError(e, OperationType.WRITE, path, sessionUserId)
            Result.failure(e)
        }
    }

    private fun sanitizeSharedMediaUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().take(4096)
        return if (trimmed.startsWith("content://", ignoreCase = true) ||
            trimmed.startsWith("file://", ignoreCase = true)
        ) {
            ""
        } else {
            trimmed
        }
    }

    // --- E2EE CHAT MESSAGES (ALSO CARRIES ENCRYPTED LIVE REACTION EVENTS) ---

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
            handleFirestoreError(e, OperationType.CREATE, path, sessionUserId)
            Result.failure(e)
        }
    }

    // --- VOICE CHANNEL PRESENCE ---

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
            handleFirestoreError(e, OperationType.WRITE, path, sessionUserId)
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
            handleFirestoreError(e, OperationType.DELETE, path, sessionUserId)
            Result.failure(e)
        }
    }

    // --- WATCH PARTY v2: NTP CLOCK CALIBRATION (5-SAMPLE RTT) ---

    suspend fun calibrateRoomClock(roomCode: String, samplesCount: Int = 5): Result<NtpSyncMetrics> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode/clockPings"
        return try {
            val uid = requireActorId()
            val pingRef = db.collection("rooms").document(safeCode)
                .collection("clockPings").document(uid)
            val samples = mutableListOf<NtpClockCalibrator.ClockSample>()
            repeat(samplesCount.coerceIn(3, 7)) { seq ->
                val t0 = System.currentTimeMillis()
                pingRef.set(
                    mapOf(
                        "userId" to uid,
                        "seq" to seq,
                        "pingedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                val snap = pingRef.get(Source.SERVER).await()
                val t3 = System.currentTimeMillis()
                val serverTs = snap.getTimestamp("pingedAt")?.toDate()?.time
                if (serverTs != null && serverTs > 0L) {
                    samples.add(NtpClockCalibrator.ClockSample(t0, serverTs, t3))
                }
            }
            Result.success(NtpClockCalibrator.estimate(samples))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, sessionUserId)
            Result.failure(e)
        }
    }

    // --- WATCH PARTY v2: COLLABORATIVE QUEUE & LIVE EPISODE VOTING ---

    fun observeRoomQueue(roomCode: String): Flow<List<WatchPartyQueueItem>> = flow {
        val uid = requireActorId()
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode/queue"
        emitAll(
            db.collection("rooms").document(safeCode).collection("queue")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        WatchPartyQueueItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).filter { !it.played }
                        .sortedWith(
                            compareByDescending<WatchPartyQueueItem> { it.voteCount }
                                .thenBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                        )
                }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    suspend fun proposeQueueItem(
        roomCode: String,
        title: String,
        mediaUrl: String,
        coverUrl: String,
        proposerName: String,
        memberUids: List<String>
    ): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val itemId = sanitizeDocId("q_${UUID.randomUUID().toString().replace("-", "").take(14)}")
        val path = "rooms/$safeCode/queue/$itemId"
        return try {
            val uid = requireActorId()
            val safeUrl = sanitizeSharedMediaUrl(mediaUrl)
            require(safeUrl.isNotBlank()) { "Provide a valid cloud or HTTP stream URL to propose for the Watch Party queue." }
            val scopedMembers = (memberUids + uid).distinct().take(20)
            val payload = mapOf(
                "title" to title.trim().ifBlank { "Queued Episode" }.take(180),
                "mediaUrl" to safeUrl,
                "coverUrl" to coverUrl.trim().take(1024),
                "proposedByUid" to uid,
                "proposedByName" to proposerName.trim().ifBlank { "Member" }.take(80),
                "voterUids" to listOf(uid),
                "voteCount" to 1,
                "played" to false,
                "memberUids" to scopedMembers,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("rooms").document(safeCode).collection("queue")
                .document(itemId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path, sessionUserId)
            Result.failure(e)
        }
    }

    suspend fun toggleQueueVote(roomCode: String, item: WatchPartyQueueItem): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val safeId = sanitizeDocId(item.id)
        val path = "rooms/$safeCode/queue/$safeId"
        return try {
            val uid = requireActorId()
            val updatedVoters = if (uid in item.voterUids) {
                item.voterUids.filter { it != uid }
            } else {
                (item.voterUids + uid).distinct().take(20)
            }
            db.collection("rooms").document(safeCode).collection("queue").document(safeId)
                .update(
                    mapOf(
                        "voterUids" to updatedVoters,
                        "voteCount" to updatedVoters.size
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, sessionUserId)
            Result.failure(e)
        }
    }

    suspend fun markQueueItemPlayed(roomCode: String, itemId: String): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val safeId = sanitizeDocId(itemId)
        val path = "rooms/$safeCode/queue/$safeId"
        return try {
            requireActorId()
            db.collection("rooms").document(safeCode).collection("queue").document(safeId)
                .update(mapOf("played" to true)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, sessionUserId)
            Result.failure(e)
        }
    }

    suspend fun deleteQueueItem(roomCode: String, itemId: String): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val safeId = sanitizeDocId(itemId)
        val path = "rooms/$safeCode/queue/$safeId"
        return try {
            requireActorId()
            db.collection("rooms").document(safeCode).collection("queue").document(safeId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path, sessionUserId)
            Result.failure(e)
        }
    }

    // --- WATCH PARTY v2: TIMED DANMAKU BULLET COMMENTS ---

    fun observeRoomDanmaku(roomCode: String): Flow<List<DanmakuComment>> = flow {
        val uid = requireActorId()
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val path = "rooms/$safeCode/danmaku"
        emitAll(
            db.collection("rooms").document(safeCode).collection("danmaku")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DanmakuComment::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.timeMs }
                }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    suspend fun sendRoomDanmaku(
        roomCode: String,
        mediaKey: String,
        senderName: String,
        text: String,
        timeMs: Long,
        colorArgb: Long,
        mode: DanmakuMode,
        memberUids: List<String>
    ): Result<Unit> {
        val safeCode = sanitizeDocId(roomCode.uppercase())
        val commentId = sanitizeDocId("dm_${UUID.randomUUID().toString().replace("-", "").take(14)}")
        val path = "rooms/$safeCode/danmaku/$commentId"
        return try {
            val uid = requireActorId()
            val cleanText = text.trim().take(120)
            require(cleanText.isNotEmpty()) { "Danmaku comment cannot be empty." }
            val scopedMembers = (memberUids + uid).distinct().take(20)
            val payload = mapOf(
                "mediaKey" to mediaKey.take(160),
                "senderUid" to uid,
                "senderName" to senderName.trim().ifBlank { "Viewer" }.take(80),
                "text" to cleanText,
                "timeMs" to timeMs.coerceIn(0L, 86_400_000L),
                "colorArgb" to colorArgb,
                "mode" to mode.name,
                "memberUids" to scopedMembers,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("rooms").document(safeCode).collection("danmaku")
                .document(commentId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path, sessionUserId)
            Result.failure(e)
        }
    }
}
