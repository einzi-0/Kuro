package com.example.data.r2

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.data.local.R2UploadCheckpointDao
import com.example.data.local.R2UploadCheckpointEntity
import com.example.data.model.R2UploadPhase
import com.example.data.model.R2UploadUiState
import com.example.data.network.R2CompleteUploadRequest
import com.example.data.network.R2CompleteUploadResponse
import com.example.data.network.R2CompletedPartDto
import com.example.data.network.R2SignPartsRequest
import com.example.data.network.R2SignedPartDto
import com.example.data.network.R2UploadInitRequest
import com.example.data.network.R2WorkerGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

data class R2PartSlice(
    val partNumber: Int,
    val offsetBytes: Long,
    val lengthBytes: Long
)

/**
 * Abstraction for uploading a single byte slice of a local media URI to a presigned R2 PUT URL.
 * Allows pure JVM unit testing of the multipart state machine, retry logic, and checkpointing.
 */
fun interface R2PartUploader {
    suspend fun uploadPart(
        contentUri: String,
        slice: R2PartSlice,
        signedUrl: String,
        mimeType: String,
        onBytesDelta: (Long) -> Unit
    ): String // Returns normalized ETag
}

/**
 * Direct-to-Cloudflare-R2 multipart upload coordinator.
 *
 * Key guarantees:
 * - Never proxies media bytes through Cloudflare Workers.
 * - Streams fixed-size chunks directly from Android SAF content URIs via FileChannel (64 KiB buffer).
 * - Preserves R2's strict equal-part-size rule for all non-final parts.
 * - Persists every completed part ETag in Room (`r2_upload_checkpoints`) for pause/resume.
 * - Automatically retries transient network/5xx errors and re-signs expired (HTTP 403) part URLs.
 */
class R2MultipartUploadManager(
    private val context: Context?,
    private val workerApi: R2WorkerGateway,
    private val checkpointDao: R2UploadCheckpointDao,
    private val directPutClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build(),
    private val customPartUploader: R2PartUploader? = null
) {
    private val _state = MutableStateFlow(R2UploadUiState())
    val state: StateFlow<R2UploadUiState> = _state.asStateFlow()

    private val activeJobLock = Any()
    private var activeUploadJob: Job? = null

    @Volatile
    private var pauseRequested: Boolean = false

    suspend fun inspectCheckpointForRoom(roomCode: String): R2UploadCheckpointEntity? {
        return withContext(Dispatchers.IO) {
            val cp = checkpointDao.getForRoom(roomCode.uppercase())
            if (cp != null) {
                val done = cp.decodeCompletedParts()
                val doneBytes = computeCompletedBytes(done.keys, cp.partSizeBytes, cp.fileSizeBytes)
                _state.value = R2UploadUiState(
                    phase = R2UploadPhase.PAUSED,
                    roomCode = cp.roomCode,
                    mediaId = cp.mediaId,
                    contentUri = cp.contentUri,
                    fileName = cp.fileName,
                    mimeType = cp.mimeType,
                    totalBytes = cp.fileSizeBytes,
                    uploadedBytes = doneBytes,
                    confirmedBytes = doneBytes,
                    completedParts = done.size,
                    totalParts = cp.totalParts,
                    expiresAtMs = cp.expiresAtMs,
                    resumable = true
                )
            }
            cp
        }
    }

    fun startNewUpload(
        scope: CoroutineScope,
        workerBaseUrl: String,
        roomCode: String,
        contentUri: String,
        fileName: String,
        mimeType: String,
        fileSizeBytes: Long,
        lowEndMode: Boolean,
        onInitCreated: suspend (mediaId: String, fileName: String, mimeType: String, fileSizeBytes: Long, expiresAtMs: Long) -> Unit,
        onCompleted: suspend (R2CompleteUploadResponse) -> Unit,
        onFailed: suspend (Throwable) -> Unit
    ) {
        synchronized(activeJobLock) {
            activeUploadJob?.cancel()
            pauseRequested = false
            activeUploadJob = scope.launchUploadInternal(
                workerBaseUrl = workerBaseUrl,
                roomCode = roomCode.uppercase(),
                resumeCheckpoint = null,
                contentUri = contentUri,
                fileName = fileName,
                mimeType = mimeType,
                fileSizeBytes = fileSizeBytes,
                lowEndMode = lowEndMode,
                onInitCreated = onInitCreated,
                onCompleted = onCompleted,
                onFailed = onFailed
            )
        }
    }

    fun resumeExistingUpload(
        scope: CoroutineScope,
        workerBaseUrl: String,
        roomCode: String,
        lowEndMode: Boolean,
        onCompleted: suspend (R2CompleteUploadResponse) -> Unit,
        onFailed: suspend (Throwable) -> Unit
    ) {
        synchronized(activeJobLock) {
            activeUploadJob?.cancel()
            pauseRequested = false
            activeUploadJob = scope.launchResumeInternal(
                workerBaseUrl = workerBaseUrl,
                roomCode = roomCode.uppercase(),
                lowEndMode = lowEndMode,
                onCompleted = onCompleted,
                onFailed = onFailed
            )
        }
    }

    fun pauseUpload() {
        pauseRequested = true
        synchronized(activeJobLock) {
            activeUploadJob?.cancel()
            activeUploadJob = null
        }
        val cur = _state.value
        if (cur.mediaId.isNotBlank()) {
            _state.value = cur.copy(
                phase = R2UploadPhase.PAUSED,
                bytesPerSecond = 0L,
                resumable = true,
                errorMessage = null
            )
        }
    }

    suspend fun cancelAndAbortUpload(workerBaseUrl: String, roomCode: String) {
        pauseRequested = false
        synchronized(activeJobLock) {
            activeUploadJob?.cancel()
            activeUploadJob = null
        }
        val safeRoom = roomCode.uppercase()
        withContext(Dispatchers.IO) {
            val cp = checkpointDao.getForRoom(safeRoom)
            if (cp != null && workerBaseUrl.isNotBlank()) {
                runCatching {
                    workerApi.abortUpload(workerBaseUrl, safeRoom, cp.mediaId, cp.uploadId)
                }
            }
            checkpointDao.deleteForRoom(safeRoom)
        }
        _state.value = R2UploadUiState(phase = R2UploadPhase.CANCELLED, roomCode = safeRoom)
    }

    fun resetState() {
        _state.value = R2UploadUiState()
    }

    private fun CoroutineScope.launchResumeInternal(
        workerBaseUrl: String,
        roomCode: String,
        lowEndMode: Boolean,
        onCompleted: suspend (R2CompleteUploadResponse) -> Unit,
        onFailed: suspend (Throwable) -> Unit
    ): Job = launch(Dispatchers.IO) {
        val cp = checkpointDao.getForRoom(roomCode)
        if (cp == null) {
            val err = IllegalStateException("No paused upload checkpoint found for room $roomCode.")
            _state.value = _state.value.copy(phase = R2UploadPhase.FAILED, errorMessage = err.message, resumable = false)
            onFailed(err)
            return@launch
        }
        executeMultipartUpload(
            workerBaseUrl = workerBaseUrl,
            roomCode = roomCode,
            resumeCheckpoint = cp,
            contentUri = cp.contentUri,
            fileName = cp.fileName,
            mimeType = cp.mimeType,
            fileSizeBytes = cp.fileSizeBytes,
            lowEndMode = lowEndMode,
            onInitCreated = { _, _, _, _, _ -> },
            onCompleted = onCompleted,
            onFailed = onFailed
        )
    }

    private fun CoroutineScope.launchUploadInternal(
        workerBaseUrl: String,
        roomCode: String,
        resumeCheckpoint: R2UploadCheckpointEntity?,
        contentUri: String,
        fileName: String,
        mimeType: String,
        fileSizeBytes: Long,
        lowEndMode: Boolean,
        onInitCreated: suspend (String, String, String, Long, Long) -> Unit,
        onCompleted: suspend (R2CompleteUploadResponse) -> Unit,
        onFailed: suspend (Throwable) -> Unit
    ): Job = launch(Dispatchers.IO) {
        executeMultipartUpload(
            workerBaseUrl = workerBaseUrl,
            roomCode = roomCode,
            resumeCheckpoint = resumeCheckpoint,
            contentUri = contentUri,
            fileName = fileName,
            mimeType = mimeType,
            fileSizeBytes = fileSizeBytes,
            lowEndMode = lowEndMode,
            onInitCreated = onInitCreated,
            onCompleted = onCompleted,
            onFailed = onFailed
        )
    }

    internal suspend fun executeMultipartUpload(
        workerBaseUrl: String,
        roomCode: String,
        resumeCheckpoint: R2UploadCheckpointEntity?,
        contentUri: String,
        fileName: String,
        mimeType: String,
        fileSizeBytes: Long,
        lowEndMode: Boolean,
        onInitCreated: suspend (String, String, String, Long, Long) -> Unit,
        onCompleted: suspend (R2CompleteUploadResponse) -> Unit,
        onFailed: suspend (Throwable) -> Unit
    ): Result<R2CompleteUploadResponse> = withContext(Dispatchers.IO) {
        try {
            require(fileSizeBytes > 0L) { "Selected media file is empty or unreadable." }

            val signedUrlPool = ConcurrentHashMap<Int, R2SignedPartDto>()
            val completedParts: MutableMap<Int, String>
            val checkpoint: R2UploadCheckpointEntity

            if (resumeCheckpoint != null) {
                checkpoint = resumeCheckpoint
                completedParts = resumeCheckpoint.decodeCompletedParts()
                val alreadyBytes = computeCompletedBytes(completedParts.keys, cpSize = checkpoint.partSizeBytes, totalSize = checkpoint.fileSizeBytes)
                _state.value = R2UploadUiState(
                    phase = R2UploadPhase.UPLOADING,
                    roomCode = roomCode,
                    mediaId = checkpoint.mediaId,
                    contentUri = checkpoint.contentUri,
                    fileName = checkpoint.fileName,
                    mimeType = checkpoint.mimeType,
                    totalBytes = checkpoint.fileSizeBytes,
                    uploadedBytes = alreadyBytes,
                    confirmedBytes = alreadyBytes,
                    completedParts = completedParts.size,
                    totalParts = checkpoint.totalParts,
                    expiresAtMs = checkpoint.expiresAtMs,
                    resumable = true
                )
            } else {
                _state.value = R2UploadUiState(
                    phase = R2UploadPhase.INITIALIZING,
                    roomCode = roomCode,
                    contentUri = contentUri,
                    fileName = fileName,
                    mimeType = mimeType,
                    totalBytes = fileSizeBytes,
                    resumable = false
                )

                // Clean up any stale prior checkpoint for this room
                checkpointDao.getForRoom(roomCode)?.let { old ->
                    runCatching { workerApi.abortUpload(workerBaseUrl, roomCode, old.mediaId, old.uploadId) }
                    checkpointDao.deleteForRoom(roomCode)
                }

                val initResp = workerApi.initUpload(
                    workerBaseUrl = workerBaseUrl,
                    roomCode = roomCode,
                    request = R2UploadInitRequest(
                        fileName = fileName,
                        mimeType = mimeType,
                        fileSizeBytes = fileSizeBytes
                    )
                )
                initResp.initialParts.forEach { signedUrlPool[it.partNumber] = it }

                val now = System.currentTimeMillis()
                completedParts = mutableMapOf()
                checkpoint = R2UploadCheckpointEntity(
                    roomCode = roomCode,
                    mediaId = initResp.mediaId,
                    uploadId = initResp.uploadId,
                    contentUri = contentUri,
                    fileName = initResp.fileName,
                    mimeType = initResp.mimeType,
                    fileSizeBytes = fileSizeBytes,
                    partSizeBytes = initResp.partSizeBytes,
                    totalParts = initResp.totalParts,
                    completedPartsEncoded = "",
                    expiresAtMs = initResp.expiresAtMs,
                    status = "UPLOADING",
                    createdAtMs = now,
                    updatedAtMs = now
                )
                checkpointDao.upsert(checkpoint)

                _state.value = R2UploadUiState(
                    phase = R2UploadPhase.UPLOADING,
                    roomCode = roomCode,
                    mediaId = initResp.mediaId,
                    contentUri = contentUri,
                    fileName = initResp.fileName,
                    mimeType = initResp.mimeType,
                    totalBytes = fileSizeBytes,
                    uploadedBytes = 0L,
                    completedParts = 0,
                    totalParts = initResp.totalParts,
                    expiresAtMs = initResp.expiresAtMs,
                    resumable = true
                )

                onInitCreated(
                    initResp.mediaId,
                    initResp.fileName,
                    initResp.mimeType,
                    fileSizeBytes,
                    initResp.expiresAtMs
                )
            }

            val pendingPartNumbers = (1..checkpoint.totalParts).filter { !completedParts.containsKey(it) }
            val completedBytesAtomic = AtomicLong(
                computeCompletedBytes(completedParts.keys, checkpoint.partSizeBytes, checkpoint.fileSizeBytes)
            )
            val inFlightBytesMap = ConcurrentHashMap<Int, Long>()
            val checkpointMutex = Mutex()
            val signMutex = Mutex()
            val concurrency = if (lowEndMode) 1 else 2
            val semaphore = Semaphore(concurrency)
            val uploadStartMs = System.currentTimeMillis()
            val initialBytesAtStart = completedBytesAtomic.get()
            var lastUiEmitMs = 0L

            fun emitProgress(force: Boolean = false) {
                val now = System.currentTimeMillis()
                if (!force && now - lastUiEmitMs < 200L) return
                lastUiEmitMs = now
                val confirmed = completedBytesAtomic.get()
                val inFlight = inFlightBytesMap.values.sum()
                // Never report 100% until R2 actually confirms all parts with HTTP 200 + ETag.
                val maxUnconfirmedCap = if (completedParts.size < checkpoint.totalParts) {
                    ((checkpoint.fileSizeBytes * 95L) / 100L).coerceAtLeast(confirmed)
                } else {
                    checkpoint.fileSizeBytes
                }
                val visualUploaded = (confirmed + inFlight).coerceAtMost(maxUnconfirmedCap)
                val elapsedSec = ((now - uploadStartMs).coerceAtLeast(250L)) / 1000.0
                val deltaBytes = (visualUploaded - initialBytesAtStart).coerceAtLeast(0L)
                val speed = (deltaBytes / elapsedSec).toLong()
                _state.value = _state.value.copy(
                    phase = R2UploadPhase.UPLOADING,
                    uploadedBytes = visualUploaded,
                    confirmedBytes = confirmed,
                    completedParts = completedParts.size,
                    bytesPerSecond = speed
                )
            }

            suspend fun obtainSignedUrl(partNumber: Int, forceRefresh: Boolean = false): String {
                val now = System.currentTimeMillis()
                if (!forceRefresh) {
                    val cached = signedUrlPool[partNumber]
                    if (cached != null && now < cached.expiresAtMs - 60_000L) {
                        return cached.url
                    }
                }
                return signMutex.withLock {
                    val recheck = signedUrlPool[partNumber]
                    if (!forceRefresh && recheck != null && System.currentTimeMillis() < recheck.expiresAtMs - 60_000L) {
                        return@withLock recheck.url
                    }
                    // Batch-sign up to 20 upcoming unuploaded parts in one Worker request
                    val batch = pendingPartNumbers
                        .filter { it >= partNumber && !completedParts.containsKey(it) }
                        .filter { forceRefresh || (signedUrlPool[it]?.expiresAtMs ?: 0L) < System.currentTimeMillis() + 60_000L }
                        .take(20)
                        .ifEmpty { listOf(partNumber) }

                    val resp = workerApi.signParts(
                        workerBaseUrl = workerBaseUrl,
                        roomCode = roomCode,
                        mediaId = checkpoint.mediaId,
                        request = R2SignPartsRequest(
                            uploadId = checkpoint.uploadId,
                            partNumbers = batch
                        )
                    )
                    resp.parts.forEach { signedUrlPool[it.partNumber] = it }
                    signedUrlPool[partNumber]?.url
                        ?: throw IOException("Worker did not return a presigned URL for part $partNumber.")
                }
            }

            coroutineScope {
                pendingPartNumbers.map { partNo ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val slice = computePartSlice(partNo, checkpoint.partSizeBytes, checkpoint.fileSizeBytes)
                            val eTag = try {
                                uploadPartWithRetry(
                                    contentUri = checkpoint.contentUri,
                                    slice = slice,
                                    mimeType = checkpoint.mimeType,
                                    getSignedUrl = { force -> obtainSignedUrl(partNo, force) },
                                    onProgress = { bytesForThisPart ->
                                        // Cap in-flight slice bytes at 95% until R2 returns HTTP 200 + ETag
                                        val capped = ((slice.lengthBytes * 95L) / 100L).coerceAtLeast(0L)
                                        inFlightBytesMap[partNo] = bytesForThisPart.coerceAtMost(capped)
                                        emitProgress(force = false)
                                    }
                                )
                            } catch (e: Exception) {
                                inFlightBytesMap.remove(partNo)
                                emitProgress(force = true)
                                throw e
                            }
                            inFlightBytesMap.remove(partNo)
                            completedBytesAtomic.addAndGet(slice.lengthBytes)
                            checkpointMutex.withLock {
                                completedParts[partNo] = eTag
                                checkpointDao.upsert(
                                    checkpoint.copy(
                                        completedPartsEncoded = R2UploadCheckpointEntity.encodeCompletedParts(completedParts),
                                        status = "UPLOADING",
                                        updatedAtMs = System.currentTimeMillis()
                                    )
                                )
                            }
                            emitProgress(force = true)
                        }
                    }
                }.awaitAll()
            }

            // Complete multipart upload on Worker
            _state.value = _state.value.copy(
                phase = R2UploadPhase.COMPLETING,
                uploadedBytes = checkpoint.fileSizeBytes,
                confirmedBytes = checkpoint.fileSizeBytes,
                completedParts = checkpoint.totalParts,
                bytesPerSecond = 0L
            )

            val orderedParts = (1..checkpoint.totalParts).map { partNo ->
                val eTag = completedParts[partNo]
                    ?: throw IOException("Missing ETag for part $partNo before completion.")
                R2CompletedPartDto(partNumber = partNo, eTag = eTag)
            }

            val completedResp = workerApi.completeUpload(
                workerBaseUrl = workerBaseUrl,
                roomCode = roomCode,
                mediaId = checkpoint.mediaId,
                request = R2CompleteUploadRequest(
                    uploadId = checkpoint.uploadId,
                    parts = orderedParts
                )
            )

            checkpointDao.deleteForRoom(roomCode)
            _state.value = _state.value.copy(
                phase = R2UploadPhase.COMPLETED,
                mediaId = completedResp.mediaId,
                fileName = completedResp.fileName,
                mimeType = completedResp.mimeType,
                totalBytes = completedResp.fileSizeBytes,
                uploadedBytes = completedResp.fileSizeBytes,
                confirmedBytes = completedResp.fileSizeBytes,
                completedParts = checkpoint.totalParts,
                expiresAtMs = completedResp.expiresAtMs,
                resumable = false,
                errorCode = null,
                errorMessage = null
            )
            onCompleted(completedResp)
            Result.success(completedResp)
        } catch (e: CancellationException) {
            if (pauseRequested) {
                val existing = checkpointDao.getForRoom(roomCode)
                if (existing != null) {
                    checkpointDao.upsert(existing.copy(status = "PAUSED", updatedAtMs = System.currentTimeMillis()))
                }
                _state.value = _state.value.copy(phase = R2UploadPhase.PAUSED, bytesPerSecond = 0L, resumable = true)
            }
            throw e
        } catch (e: Exception) {
            val httpErr = e as? R2PartPutHttpException
            val nonRecoverable = httpErr?.isNonRecoverable() == true
            val existing = checkpointDao.getForRoom(roomCode)

            if (nonRecoverable && existing != null) {
                // Abort orphaned multipart session on Cloudflare R2 and clear local checkpoint
                runCatching {
                    if (workerBaseUrl.isNotBlank()) {
                        workerApi.abortUpload(workerBaseUrl, roomCode, existing.mediaId, existing.uploadId)
                    }
                }
                checkpointDao.deleteForRoom(roomCode)
            } else if (existing != null) {
                checkpointDao.upsert(existing.copy(status = "FAILED", updatedAtMs = System.currentTimeMillis()))
            }

            _state.value = _state.value.copy(
                phase = R2UploadPhase.FAILED,
                bytesPerSecond = 0L,
                errorCode = httpErr?.r2ErrorCode,
                errorMessage = formatSafeUserError(e),
                resumable = !nonRecoverable && existing != null
            )
            onFailed(e)
            Result.failure(e)
        }
    }

    private suspend fun uploadPartWithRetry(
        contentUri: String,
        slice: R2PartSlice,
        mimeType: String,
        getSignedUrl: suspend (forceRefresh: Boolean) -> String,
        onProgress: (Long) -> Unit
    ): String {
        var attempt = 0
        var forceResign = false
        var hasResignedOnce = false
        var lastError: Exception? = null

        while (attempt < MAX_PART_RETRIES) {
            attempt++
            try {
                onProgress(0L)
                val url = getSignedUrl(forceResign)
                forceResign = false
                val uploader = customPartUploader ?: R2PartUploader { uriStr, s, putUrl, mime, onDelta ->
                    executeDirectR2Put(uriStr, s, putUrl, mime, onDelta)
                }
                var writtenForPart = 0L
                return uploader.uploadPart(contentUri, slice, url, mimeType) { delta ->
                    writtenForPart += delta
                    onProgress(writtenForPart)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: R2PartPutHttpException) {
                lastError = e
                safeLogWarning(
                    "R2 PUT part ${slice.partNumber} attempt $attempt failed: HTTP ${e.statusCode} code=${e.r2ErrorCode ?: "unknown"}"
                )
                when {
                    e.isNonRecoverable() -> {
                        // Do NOT retry SignatureDoesNotMatch, AccessDenied, InvalidAccessKeyId, NoSuchUpload, etc.
                        throw e
                    }
                    e.isLikelyExpiredUrl() && !hasResignedOnce && attempt < MAX_PART_RETRIES -> {
                        // Re-sign at most once if the presigned URL actually expired during transfer
                        hasResignedOnce = true
                        forceResign = true
                        delay(400L)
                    }
                    e.statusCode in listOf(408, 429, 500, 502, 503, 504) && attempt < MAX_PART_RETRIES -> {
                        val backoffMs = (1_000L shl (attempt - 1)).coerceAtMost(16_000L)
                        delay(backoffMs)
                    }
                    else -> throw e
                }
            } catch (e: IOException) {
                lastError = e
                safeLogWarning("R2 PUT part ${slice.partNumber} attempt $attempt I/O failure: ${e.javaClass.simpleName}")
                if (attempt >= MAX_PART_RETRIES) throw e
                val backoffMs = (1_000L shl (attempt - 1)).coerceAtMost(16_000L)
                delay(backoffMs)
            }
        }
        throw lastError ?: IOException("Failed uploading part ${slice.partNumber}")
    }

    private fun executeDirectR2Put(
        contentUri: String,
        slice: R2PartSlice,
        signedUrl: String,
        mimeType: String,
        onBytesDelta: (Long) -> Unit
    ): String {
        val ctx = context ?: throw IOException("Android Context required for SAF content streaming.")
        val uri = Uri.parse(contentUri)
        val body = StreamingSafSliceRequestBody(
            context = ctx,
            uri = uri,
            offsetBytes = slice.offsetBytes,
            lengthBytes = slice.lengthBytes,
            // Final object Content-Type is already set during Worker createMultipartUpload;
            // omitting Content-Type on part PUT prevents unexpected OkHttp header/charset quirks.
            mediaType = null,
            onBytesDelta = onBytesDelta
        )

        // IMPORTANT: Do NOT attach any Authorization header — R2 SigV4 uses query-string auth only.
        val request = Request.Builder()
            .url(signedUrl)
            .put(body)
            .build()

        directPutClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                val rawBody = runCatching { resp.body?.string()?.take(2048) }.getOrNull()
                val (r2Code, r2Message) = parseR2XmlError(rawBody)
                val detail = buildString {
                    append("Direct R2 PUT failed for part ${slice.partNumber} (HTTP ${resp.code}")
                    if (!r2Code.isNullOrBlank()) append(" $r2Code")
                    append(")")
                    if (!r2Message.isNullOrBlank()) append(": $r2Message")
                }
                throw R2PartPutHttpException(
                    statusCode = resp.code,
                    r2ErrorCode = r2Code,
                    r2ErrorMessage = r2Message,
                    message = detail
                )
            }
            val rawETag = resp.header("ETag") ?: resp.header("etag")
                ?: throw IOException("R2 PUT response for part ${slice.partNumber} missing ETag header.")
            return rawETag.trim().removeSurrounding("\"")
        }
    }

    /**
     * Streams a fixed byte range from an Android SAF content URI directly into OkHttp's sink
     * using a 64 KiB reusable buffer — zero full-file memory buffering and zero temporary files.
     */
    private class StreamingSafSliceRequestBody(
        private val context: Context,
        private val uri: Uri,
        private val offsetBytes: Long,
        private val lengthBytes: Long,
        private val mediaType: MediaType?,
        private val onBytesDelta: (Long) -> Unit
    ) : RequestBody() {

        override fun contentType(): MediaType? = mediaType

        override fun contentLength(): Long = lengthBytes

        override fun writeTo(sink: BufferedSink) {
            val pfd: ParcelFileDescriptor? = runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")
            }.getOrNull()

            if (pfd != null) {
                pfd.use { descriptor ->
                    FileInputStream(descriptor.fileDescriptor).use { fis ->
                        val channel = fis.channel
                        val byteArray = ByteArray(STREAM_BUFFER_BYTES)
                        val byteBuffer = ByteBuffer.wrap(byteArray)
                        var position = offsetBytes
                        var remaining = lengthBytes
                        while (remaining > 0L) {
                            byteBuffer.clear()
                            val toRead = min(remaining, STREAM_BUFFER_BYTES.toLong()).toInt()
                            byteBuffer.limit(toRead)
                            val read = channel.read(byteBuffer, position)
                            if (read <= 0) {
                                throw IOException("Unexpected EOF reading SAF media at offset $position")
                            }
                            sink.write(byteArray, 0, read)
                            position += read
                            remaining -= read
                            onBytesDelta(read.toLong())
                        }
                        return
                    }
                }
            }

            // Fallback for non-seekable SAF providers
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Unable to open Android SAF media stream.")
            input.use { stream ->
                var toSkip = offsetBytes
                while (toSkip > 0L) {
                    val skipped = stream.skip(toSkip)
                    if (skipped <= 0L) {
                        if (stream.read() == -1) throw IOException("Unexpected EOF skipping to offset $offsetBytes")
                        toSkip -= 1L
                    } else {
                        toSkip -= skipped
                    }
                }
                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                var remaining = lengthBytes
                while (remaining > 0L) {
                    val toRead = min(remaining, STREAM_BUFFER_BYTES.toLong()).toInt()
                    val read = stream.read(buffer, 0, toRead)
                    if (read == -1) throw IOException("Unexpected EOF streaming SAF media slice")
                    sink.write(buffer, 0, read)
                    remaining -= read
                    onBytesDelta(read.toLong())
                }
            }
        }
    }

    class R2PartPutHttpException(
        val statusCode: Int,
        val r2ErrorCode: String? = null,
        val r2ErrorMessage: String? = null,
        message: String
    ) : IOException(message) {

        fun isLikelyExpiredUrl(): Boolean {
            if (statusCode != 403) return false
            val code = r2ErrorCode?.trim().orEmpty()
            val msg = r2ErrorMessage?.lowercase().orEmpty()
            if (code.equals("ExpiredRequest", ignoreCase = true) ||
                code.equals("RequestTimeTooSkewed", ignoreCase = true)
            ) {
                return true
            }
            if (code.equals("AccessDenied", ignoreCase = true) && msg.contains("expired")) {
                return true
            }
            // If R2 returned a bare 403 with no XML error code, allow a single re-sign attempt
            return code.isEmpty()
        }

        fun isNonRecoverable(): Boolean {
            val code = r2ErrorCode?.trim().orEmpty()
            if (code in NON_RECOVERABLE_R2_CODES) {
                if (code.equals("AccessDenied", ignoreCase = true) &&
                    r2ErrorMessage?.lowercase()?.contains("expired") == true
                ) {
                    return false
                }
                return true
            }
            return statusCode in 400..499 &&
                statusCode != 408 &&
                statusCode != 429 &&
                !isLikelyExpiredUrl()
        }
    }

    companion object {
        private const val TAG = "KuroR2Upload"
        private const val STREAM_BUFFER_BYTES = 64 * 1024 // 64 KiB streaming read buffer
        private const val MAX_PART_RETRIES = 5

        private val NON_RECOVERABLE_R2_CODES = setOf(
            "SignatureDoesNotMatch",
            "InvalidAccessKeyId",
            "AccessDenied",
            "NoSuchBucket",
            "NoSuchUpload",
            "InvalidPart",
            "InvalidPartOrder",
            "EntityTooSmall",
            "EntityTooLarge",
            "MalformedXML",
            "InvalidArgument",
            "AuthorizationHeaderMalformed"
        )

        private val XML_CODE_REGEX = Regex("<Code>\\s*([^<]+?)\\s*</Code>", RegexOption.IGNORE_CASE)
        private val XML_MESSAGE_REGEX = Regex("<Message>\\s*([^<]+?)\\s*</Message>", RegexOption.IGNORE_CASE)

        /**
         * Safely extracts `<Code>` and `<Message>` from an S3/R2 XML error payload without exposing URLs or secrets.
         */
        fun parseR2XmlError(xmlBody: String?): Pair<String?, String?> {
            if (xmlBody.isNullOrBlank()) return null to null
            val code = XML_CODE_REGEX.find(xmlBody)?.groupValues?.getOrNull(1)?.trim()
            val message = XML_MESSAGE_REGEX.find(xmlBody)?.groupValues?.getOrNull(1)?.trim()?.take(220)
            return code to message
        }

        private fun formatSafeUserError(error: Throwable): String {
            val httpErr = error as? R2PartPutHttpException ?: return error.localizedMessage ?: "R2 upload failed"
            return when (httpErr.r2ErrorCode) {
                "SignatureDoesNotMatch" ->
                    "R2 rejected the upload signature (SignatureDoesNotMatch). Redeploy the updated Cloudflare Worker and verify R2 API secrets."
                "InvalidAccessKeyId", "AccessDenied" ->
                    "R2 access denied (${httpErr.r2ErrorCode}). Check your Worker R2 Access Key permissions (Object Read & Write)."
                "NoSuchUpload" ->
                    "Upload session expired on R2 (NoSuchUpload). Start a fresh upload."
                else -> httpErr.message ?: "Direct R2 upload failed (HTTP ${httpErr.statusCode})."
            }
        }

        private fun safeLogWarning(msg: String) {
            runCatching { android.util.Log.w(TAG, msg) }
        }

        /**
         * Computes exact byte offset and length for 1-based [partNumber].
         * All parts except the final part have the exact uniform [partSizeBytes] required by Cloudflare R2.
         */
        fun computePartSlice(partNumber: Int, partSizeBytes: Long, totalFileSizeBytes: Long): R2PartSlice {
            require(partNumber >= 1) { "partNumber must be >= 1" }
            require(partSizeBytes > 0L) { "partSizeBytes must be > 0" }
            require(totalFileSizeBytes > 0L) { "totalFileSizeBytes must be > 0" }
            val offset = (partNumber - 1L) * partSizeBytes
            require(offset < totalFileSizeBytes) { "Part $partNumber offset exceeds file size" }
            val length = min(partSizeBytes, totalFileSizeBytes - offset)
            return R2PartSlice(partNumber = partNumber, offsetBytes = offset, lengthBytes = length)
        }

        fun computeCompletedBytes(
            completedPartNumbers: Set<Int>,
            cpSize: Long,
            totalSize: Long
        ): Long {
            var sum = 0L
            for (partNo in completedPartNumbers) {
                val offset = (partNo - 1L) * cpSize
                if (offset in 0L until totalSize) {
                    sum += min(cpSize, totalSize - offset)
                }
            }
            return sum.coerceAtMost(totalSize)
        }

        fun resolveSafMediaMetadata(context: Context, uri: Uri): Triple<String, String, Long> {
            var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "watchparty_video.mkv"
            var fileSize = -1L
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            displayName = cursor.getString(nameIdx)
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            fileSize = cursor.getLong(sizeIdx)
                        }
                    }
                }
            }
            if (fileSize <= 0L) {
                runCatching {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        if (pfd.statSize > 0L) fileSize = pfd.statSize
                    }
                }
            }
            val mimeType = context.contentResolver.getType(uri) ?: inferMimeFromFilename(displayName)
            return Triple(displayName, mimeType, fileSize)
        }

        private fun inferMimeFromFilename(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
            "mkv" -> "video/x-matroska"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "flac" -> "audio/flac"
            "mp3" -> "audio/mpeg"
            "opus", "ogg" -> "audio/ogg"
            else -> "application/octet-stream"
        }
    }
}
