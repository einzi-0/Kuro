package com.example.data.s3

import android.content.Context
import android.net.Uri
import com.example.data.local.S3UploadCheckpointDao
import com.example.data.local.S3UploadCheckpointEntity
import com.example.data.model.CloudBucketObject
import com.example.data.model.StorageProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.FileInputStream
import java.io.IOException
import java.io.StringReader
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.min

data class S3ConnectionTestResult(
    val ok: Boolean,
    val latencyMs: Long,
    val summary: String,
    val httpStatus: Int = 0
)

data class S3UploadProgress(
    val uploadedBytes: Long,
    val confirmedBytes: Long,
    val totalBytes: Long,
    val completedParts: Int,
    val totalParts: Int,
    val bytesPerSecond: Long
)

data class S3UploadedObject(
    val objectKey: String,
    val playbackUrl: String,
    val fileSizeBytes: Long,
    val expiresAtMs: Long
)

/**
 * Direct on-device S3-compatible client using OkHttp + [S3SigV4Signer].
 * Supports Cloudflare R2, AWS S3, DigitalOcean Spaces, Backblaze B2, Wasabi, and MinIO
 * with zero Wrangler CLI or server proxy required.
 */
class UniversalS3Client(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
) {

    /**
     * Real bucket probe (`ListObjectsV2?list-type=2&max-keys=1`) measuring round-trip latency
     * and verifying endpoint, bucket name, and SigV4 credentials without logging secrets.
     */
    suspend fun testConnection(profile: StorageProfile): S3ConnectionTestResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        try {
            if (!profile.isConfiguredForS3) {
                return@withContext S3ConnectionTestResult(
                    ok = false,
                    latencyMs = 0L,
                    summary = "Fill in Endpoint URL, Bucket Name, Access Key ID, and Secret Access Key."
                )
            }
            val signed = S3SigV4Signer.signHeaders(
                method = "GET",
                profile = profile,
                objectKey = "",
                queryParams = mapOf("list-type" to "2", "max-keys" to "1")
            )
            val req = Request.Builder()
                .url(signed.url)
                .apply { signed.headers.forEach { (k, v) -> header(k, v) } }
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    S3ConnectionTestResult(
                        ok = true,
                        latencyMs = latency,
                        summary = "Connected to ${profile.bucketName} (${latency}ms)",
                        httpStatus = resp.code
                    )
                } else {
                    val xmlCode = extractXmlTag(body, "Code")
                    val hint = when (resp.code) {
                        403 -> "HTTP 403 (${xmlCode.ifBlank { "AccessDenied" }}) — verify Access Key, Secret Key, Region (${profile.region}), or Path-Style toggle."
                        404 -> "HTTP 404 — bucket \"${profile.bucketName}\" not found at endpoint."
                        301 -> "HTTP 301 — check Region or Path-Style endpoint setting."
                        else -> "HTTP ${resp.code} ${xmlCode.ifBlank { resp.message }}"
                    }
                    S3ConnectionTestResult(
                        ok = false,
                        latencyMs = latency,
                        summary = hint,
                        httpStatus = resp.code
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            S3ConnectionTestResult(
                ok = false,
                latencyMs = latency,
                summary = "Connection failed: ${e.localizedMessage ?: "Network unreachable"}"
            )
        }
    }

    /**
     * Lists folders and objects inside any S3-compatible bucket via `ListObjectsV2`.
     */
    suspend fun listObjects(
        profile: StorageProfile,
        prefix: String = ""
    ): Result<List<CloudBucketObject>> = withContext(Dispatchers.IO) {
        runCatching {
            require(profile.isConfiguredForS3) { "Configure S3 credentials first." }
            val query = linkedMapOf(
                "list-type" to "2",
                "delimiter" to "/",
                "max-keys" to "200"
            )
            if (prefix.isNotBlank()) {
                query["prefix"] = prefix
            }
            val signed = S3SigV4Signer.signHeaders(
                method = "GET",
                profile = profile,
                objectKey = "",
                queryParams = query
            )
            val req = Request.Builder()
                .url(signed.url)
                .apply { signed.headers.forEach { (k, v) -> header(k, v) } }
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val xml = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val code = extractXmlTag(xml, "Code").ifBlank { "HTTP_${resp.code}" }
                    throw IOException("Bucket browse failed ($code, HTTP ${resp.code})")
                }
                parseListObjectsV2Xml(xml, prefix)
            }
        }
    }

    /**
     * Recursively lists all playable media files across the entire bucket (up to [maxPages] pages)
     * without folder delimiters using S3 `continuation-token` pagination.
     */
    suspend fun listAllMediaObjectsRecursive(
        profile: StorageProfile,
        prefix: String = "",
        maxPages: Int = 5
    ): Result<List<CloudBucketObject>> = withContext(Dispatchers.IO) {
        runCatching {
            require(profile.isConfiguredForS3) { "Configure S3 credentials first." }
            val discovered = mutableListOf<CloudBucketObject>()
            var continuationToken: String? = null
            var page = 0
            while (page < maxPages) {
                page++
                val query = linkedMapOf(
                    "list-type" to "2",
                    "max-keys" to "250"
                )
                if (prefix.isNotBlank()) query["prefix"] = prefix
                if (!continuationToken.isNullOrBlank()) {
                    query["continuation-token"] = continuationToken
                }
                val signed = S3SigV4Signer.signHeaders(
                    method = "GET",
                    profile = profile,
                    objectKey = "",
                    queryParams = query
                )
                val req = Request.Builder()
                    .url(signed.url)
                    .apply { signed.headers.forEach { (k, v) -> header(k, v) } }
                    .get()
                    .build()
                val xml = httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val code = extractXmlTag(body, "Code").ifBlank { "HTTP_${resp.code}" }
                        throw IOException("Recursive scan failed ($code, HTTP ${resp.code})")
                    }
                    body
                }
                val pageItems = parseListObjectsV2Xml(xml, "").filter { !it.isFolder && it.isMediaFile }
                discovered.addAll(pageItems)

                val isTruncated = extractXmlTag(xml, "IsTruncated").equals("true", ignoreCase = true)
                val nextToken = extractXmlTag(xml, "NextContinuationToken")
                if (!isTruncated || nextToken.isBlank()) break
                continuationToken = nextToken
            }
            discovered.distinctBy { it.key }
        }
    }

    /**
     * Direct on-device S3 Multipart Upload with chunked signed PUT parts, retries, and abort cleanup.
     */
    suspend fun uploadMultipart(
        context: Context,
        profile: StorageProfile,
        objectKey: String,
        contentUri: Uri,
        mimeType: String,
        fileSizeBytes: Long,
        partSizeBytes: Long = DEFAULT_PART_SIZE_BYTES,
        onProgress: (S3UploadProgress) -> Unit
    ): Result<S3UploadedObject> = withContext(Dispatchers.IO) {
        var uploadId = ""
        try {
            require(profile.isConfiguredForS3) { "Storage profile is missing S3 credentials." }
            require(fileSizeBytes > 0L) { "Cannot upload empty file." }

            // Small files (< 8MB): single-shot presigned PUT for instant upload
            if (fileSizeBytes <= partSizeBytes) {
                val putUrl = S3SigV4Signer.presignUrl(
                    method = "PUT",
                    profile = profile,
                    objectKey = objectKey,
                    expiresSeconds = 1800
                )
                val startMs = System.currentTimeMillis()
                val bytes = context.contentResolver.openInputStream(contentUri)?.use { it.readBytes() }
                    ?: throw IOException("Unable to open local file.")
                val body = bytes.toRequestBody(mimeType.toMediaType())
                val req = Request.Builder().url(putUrl).put(body).build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val errXml = resp.body?.string().orEmpty()
                        val code = extractXmlTag(errXml, "Code").ifBlank { "HTTP_${resp.code}" }
                        throw IOException("Direct S3 PUT failed ($code, HTTP ${resp.code})")
                    }
                }
                val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(100L)) / 1000.0
                onProgress(
                    S3UploadProgress(
                        uploadedBytes = fileSizeBytes,
                        confirmedBytes = fileSizeBytes,
                        totalBytes = fileSizeBytes,
                        completedParts = 1,
                        totalParts = 1,
                        bytesPerSecond = (fileSizeBytes / elapsedSec).toLong()
                    )
                )
                val playbackUrl = S3SigV4Signer.buildPlaybackUrl(profile, objectKey)
                val expiresAtMs = System.currentTimeMillis() + profile.presignedUrlExpiryHours.coerceIn(1, 168) * 3_600_000L
                return@withContext Result.success(
                    S3UploadedObject(objectKey, playbackUrl, fileSizeBytes, expiresAtMs)
                )
            }

            // 1. InitiateMultipartUpload
            val initSigned = S3SigV4Signer.signHeaders(
                method = "POST",
                profile = profile,
                objectKey = objectKey,
                queryParams = mapOf("uploads" to ""),
                payloadBytes = ByteArray(0),
                extraHeaders = mapOf("content-type" to mimeType)
            )
            val initReq = Request.Builder()
                .url(initSigned.url)
                .apply { initSigned.headers.forEach { (k, v) -> header(k, v) } }
                .post(ByteArray(0).toRequestBody(mimeType.toMediaType()))
                .build()
            uploadId = httpClient.newCall(initReq).execute().use { resp ->
                val xml = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val code = extractXmlTag(xml, "Code").ifBlank { "HTTP_${resp.code}" }
                    throw IOException("InitiateMultipartUpload failed ($code, HTTP ${resp.code})")
                }
                extractXmlTag(xml, "UploadId").also {
                    if (it.isBlank()) throw IOException("S3 InitiateMultipartUpload returned empty UploadId")
                }
            }

            // 2. Upload Parts via Presigned PUT URLs
            val totalParts = ceil(fileSizeBytes.toDouble() / partSizeBytes.toDouble()).toInt().coerceAtLeast(1)
            val completedParts = mutableListOf<Pair<Int, String>>()
            var confirmedBytes = 0L
            val uploadStartMs = System.currentTimeMillis()

            context.contentResolver.openInputStream(contentUri)?.use { input ->
                for (partNum in 1..totalParts) {
                    val expectedLen = min(partSizeBytes, fileSizeBytes - confirmedBytes).toInt()
                    val buffer = ByteArray(expectedLen)
                    var readTotal = 0
                    while (readTotal < expectedLen) {
                        val n = input.read(buffer, readTotal, expectedLen - readTotal)
                        if (n == -1) break
                        readTotal += n
                    }
                    if (readTotal <= 0) break

                    val chunk = if (readTotal == expectedLen) buffer else buffer.copyOf(readTotal)
                    val partUrl = S3SigV4Signer.presignUrl(
                        method = "PUT",
                        profile = profile,
                        objectKey = objectKey,
                        expiresSeconds = 1800,
                        queryParams = mapOf(
                            "partNumber" to partNum.toString(),
                            "uploadId" to uploadId
                        )
                    )

                    val eTag = uploadPartWithRetry(
                        url = partUrl,
                        partNumber = partNum,
                        chunk = chunk,
                        onChunkBytesWritten = { writtenInPart ->
                            val elapsedMs = (System.currentTimeMillis() - uploadStartMs).coerceAtLeast(250L)
                            val totalWritten = confirmedBytes + writtenInPart
                            val bps = (totalWritten * 1000L) / elapsedMs
                            onProgress(
                                S3UploadProgress(
                                    uploadedBytes = totalWritten,
                                    confirmedBytes = confirmedBytes,
                                    totalBytes = fileSizeBytes,
                                    completedParts = completedParts.size,
                                    totalParts = totalParts,
                                    bytesPerSecond = bps
                                )
                            )
                        }
                    )
                    completedParts.add(partNum to eTag)
                    confirmedBytes += readTotal
                    val elapsedMs = (System.currentTimeMillis() - uploadStartMs).coerceAtLeast(250L)
                    onProgress(
                        S3UploadProgress(
                            uploadedBytes = confirmedBytes,
                            confirmedBytes = confirmedBytes,
                            totalBytes = fileSizeBytes,
                            completedParts = completedParts.size,
                            totalParts = totalParts,
                            bytesPerSecond = (confirmedBytes * 1000L) / elapsedMs
                        )
                    )
                }
            } ?: throw IOException("Unable to read selected video stream.")

            // 3. CompleteMultipartUpload
            val completeXml = buildCompleteMultipartXml(completedParts)
            val completeBytes = completeXml.toByteArray(Charsets.UTF_8)
            val completeSigned = S3SigV4Signer.signHeaders(
                method = "POST",
                profile = profile,
                objectKey = objectKey,
                queryParams = mapOf("uploadId" to uploadId),
                payloadBytes = completeBytes,
                extraHeaders = mapOf("content-type" to "application/xml")
            )
            val completeReq = Request.Builder()
                .url(completeSigned.url)
                .apply { completeSigned.headers.forEach { (k, v) -> header(k, v) } }
                .post(completeBytes.toRequestBody("application/xml".toMediaType()))
                .build()
            httpClient.newCall(completeReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val xml = resp.body?.string().orEmpty()
                    val code = extractXmlTag(xml, "Code").ifBlank { "HTTP_${resp.code}" }
                    throw IOException("CompleteMultipartUpload failed ($code, HTTP ${resp.code})")
                }
            }

            val playbackUrl = S3SigV4Signer.buildPlaybackUrl(profile, objectKey)
            val expiresAtMs = System.currentTimeMillis() + profile.presignedUrlExpiryHours.coerceIn(1, 168) * 3_600_000L
            Result.success(S3UploadedObject(objectKey, playbackUrl, fileSizeBytes, expiresAtMs))
        } catch (e: CancellationException) {
            if (uploadId.isNotBlank()) {
                runCatching { abortMultipart(profile, objectKey, uploadId) }
            }
            throw e
        } catch (e: Exception) {
            if (uploadId.isNotBlank()) {
                runCatching { abortMultipart(profile, objectKey, uploadId) }
            }
            Result.failure(e)
        }
    }

    /**
     * 3-Way Parallel Resumable S3 Multipart Upload with Room checkpoint persistence.
     *
     * - Resumes from any saved `S3UploadCheckpointEntity` if matching `checkpointId` exists.
     * - Streams up to 3 parts concurrently via [Semaphore] and positional SAF [FileChannel] reads.
     * - Supports clean Pause (preserving `uploadId` and completed ETags in Room) without aborting.
     */
    suspend fun uploadMultipartResumable(
        context: Context,
        profile: StorageProfile,
        objectKey: String,
        contentUri: Uri,
        fileName: String,
        mimeType: String,
        fileSizeBytes: Long,
        checkpointId: String,
        checkpointDao: S3UploadCheckpointDao?,
        partSizeBytes: Long = DEFAULT_PART_SIZE_BYTES,
        maxConcurrency: Int = 3,
        isPauseRequested: () -> Boolean = { false },
        onProgress: (S3UploadProgress) -> Unit
    ): Result<S3UploadedObject> = withContext(Dispatchers.IO) {
        if (fileSizeBytes <= partSizeBytes) {
            return@withContext uploadMultipart(
                context = context,
                profile = profile,
                objectKey = objectKey,
                contentUri = contentUri,
                mimeType = mimeType,
                fileSizeBytes = fileSizeBytes,
                partSizeBytes = partSizeBytes,
                onProgress = onProgress
            )
        }

        var uploadId = ""
        val totalParts = ceil(fileSizeBytes.toDouble() / partSizeBytes.toDouble()).toInt().coerceAtLeast(1)
        val completedMap = ConcurrentHashMap<Int, String>()
        val inFlightBytes = ConcurrentHashMap<Int, Long>()
        val dbMutex = Mutex()

        try {
            require(profile.isConfiguredForS3) { "Storage profile is missing S3 credentials." }
            require(fileSizeBytes > 0L) { "Cannot upload empty file." }

            // 1. Check for resumable Room checkpoint
            val existing = checkpointDao?.getById(checkpointId)
            val canResume = existing != null &&
                existing.profileId == profile.id &&
                existing.objectKey == objectKey &&
                existing.totalBytes == fileSizeBytes &&
                existing.partSizeBytes == partSizeBytes &&
                existing.uploadId.isNotBlank() &&
                existing.status != "COMPLETED"

            if (canResume && existing != null) {
                uploadId = existing.uploadId
                completedMap.putAll(decodeCompletedParts(existing.completedPartsEncoded))
            } else {
                val initSigned = S3SigV4Signer.signHeaders(
                    method = "POST",
                    profile = profile,
                    objectKey = objectKey,
                    queryParams = mapOf("uploads" to ""),
                    payloadBytes = ByteArray(0),
                    extraHeaders = mapOf("content-type" to mimeType)
                )
                val initReq = Request.Builder()
                    .url(initSigned.url)
                    .apply { initSigned.headers.forEach { (k, v) -> header(k, v) } }
                    .post(ByteArray(0).toRequestBody(mimeType.toMediaType()))
                    .build()
                uploadId = httpClient.newCall(initReq).execute().use { resp ->
                    val xml = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val code = extractXmlTag(xml, "Code").ifBlank { "HTTP_${resp.code}" }
                        throw IOException("InitiateMultipartUpload failed ($code, HTTP ${resp.code})")
                    }
                    extractXmlTag(xml, "UploadId").also {
                        if (it.isBlank()) throw IOException("S3 InitiateMultipartUpload returned empty UploadId")
                    }
                }
            }

            suspend fun persistCheckpoint(status: String) {
                val dao = checkpointDao ?: return
                dbMutex.withLock {
                    dao.upsert(
                        S3UploadCheckpointEntity(
                            checkpointId = checkpointId,
                            profileId = profile.id,
                            bucketName = profile.bucketName,
                            objectKey = objectKey,
                            uploadId = uploadId,
                            contentUri = contentUri.toString(),
                            fileName = fileName,
                            mimeType = mimeType,
                            totalBytes = fileSizeBytes,
                            partSizeBytes = partSizeBytes,
                            totalParts = totalParts,
                            completedPartsEncoded = encodeCompletedParts(completedMap),
                            status = status,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                }
            }

            persistCheckpoint("ACTIVE")

            val uploadStartMs = System.currentTimeMillis()
            val semaphore = Semaphore(maxConcurrency.coerceIn(1, 4))

            fun emitProgress() {
                var confirmed = 0L
                for (p in completedMap.keys) {
                    val pStart = (p - 1L) * partSizeBytes
                    confirmed += min(partSizeBytes, fileSizeBytes - pStart).coerceAtLeast(0L)
                }
                val activeExtra = inFlightBytes.values.sum()
                val totalUploaded = (confirmed + activeExtra).coerceAtMost(fileSizeBytes)
                val elapsedMs = (System.currentTimeMillis() - uploadStartMs).coerceAtLeast(250L)
                onProgress(
                    S3UploadProgress(
                        uploadedBytes = totalUploaded,
                        confirmedBytes = confirmed,
                        totalBytes = fileSizeBytes,
                        completedParts = completedMap.size,
                        totalParts = totalParts,
                        bytesPerSecond = (totalUploaded * 1000L) / elapsedMs
                    )
                )
            }

            emitProgress()

            val pendingParts = (1..totalParts).filter { !completedMap.containsKey(it) }
            coroutineScope {
                val jobs = pendingParts.map { partNum ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            if (isPauseRequested()) return@withPermit
                            val offset = (partNum - 1L) * partSizeBytes
                            val expectedLen = min(partSizeBytes, fileSizeBytes - offset).toInt()
                            val chunk = readUriSlice(context, contentUri, offset, expectedLen)
                            val partUrl = S3SigV4Signer.presignUrl(
                                method = "PUT",
                                profile = profile,
                                objectKey = objectKey,
                                expiresSeconds = 1800,
                                queryParams = mapOf(
                                    "partNumber" to partNum.toString(),
                                    "uploadId" to uploadId
                                )
                            )
                            val eTag = uploadPartWithRetry(
                                url = partUrl,
                                partNumber = partNum,
                                chunk = chunk,
                                onChunkBytesWritten = { written ->
                                    inFlightBytes[partNum] = written
                                    emitProgress()
                                }
                            )
                            inFlightBytes.remove(partNum)
                            completedMap[partNum] = eTag
                            persistCheckpoint("ACTIVE")
                            emitProgress()
                        }
                    }
                }
                jobs.awaitAll()
            }

            if (isPauseRequested() || completedMap.size < totalParts) {
                persistCheckpoint("PAUSED")
                return@withContext Result.failure(UploadPausedException("Upload paused — ${completedMap.size}/$totalParts parts saved."))
            }

            // 3. CompleteMultipartUpload
            val completeXml = buildCompleteMultipartXml(completedMap.entries.map { it.key to it.value })
            val completeBytes = completeXml.toByteArray(Charsets.UTF_8)
            val completeSigned = S3SigV4Signer.signHeaders(
                method = "POST",
                profile = profile,
                objectKey = objectKey,
                queryParams = mapOf("uploadId" to uploadId),
                payloadBytes = completeBytes,
                extraHeaders = mapOf("content-type" to "application/xml")
            )
            val completeReq = Request.Builder()
                .url(completeSigned.url)
                .apply { completeSigned.headers.forEach { (k, v) -> header(k, v) } }
                .post(completeBytes.toRequestBody("application/xml".toMediaType()))
                .build()
            httpClient.newCall(completeReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val xml = resp.body?.string().orEmpty()
                    val code = extractXmlTag(xml, "Code").ifBlank { "HTTP_${resp.code}" }
                    throw IOException("CompleteMultipartUpload failed ($code, HTTP ${resp.code})")
                }
            }

            checkpointDao?.deleteById(checkpointId)
            val playbackUrl = S3SigV4Signer.buildPlaybackUrl(profile, objectKey)
            val expiresAtMs = System.currentTimeMillis() + profile.presignedUrlExpiryHours.coerceIn(1, 168) * 3_600_000L
            Result.success(S3UploadedObject(objectKey, playbackUrl, fileSizeBytes, expiresAtMs))
        } catch (e: CancellationException) {
            if (isPauseRequested() && uploadId.isNotBlank()) {
                runCatching {
                    checkpointDao?.upsert(
                        S3UploadCheckpointEntity(
                            checkpointId = checkpointId,
                            profileId = profile.id,
                            bucketName = profile.bucketName,
                            objectKey = objectKey,
                            uploadId = uploadId,
                            contentUri = contentUri.toString(),
                            fileName = fileName,
                            mimeType = mimeType,
                            totalBytes = fileSizeBytes,
                            partSizeBytes = partSizeBytes,
                            totalParts = totalParts,
                            completedPartsEncoded = encodeCompletedParts(completedMap),
                            status = "PAUSED",
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                }
            } else if (uploadId.isNotBlank()) {
                runCatching { abortMultipart(profile, objectKey, uploadId) }
                runCatching { checkpointDao?.deleteById(checkpointId) }
            }
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun readUriSlice(context: Context, uri: Uri, offset: Long, length: Int): ByteArray {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).use { fis ->
                val ch = fis.channel
                val bb = ByteBuffer.allocate(length)
                var pos = offset
                while (bb.hasRemaining()) {
                    val n = ch.read(bb, pos)
                    if (n <= 0) break
                    pos += n
                }
                bb.flip()
                val out = ByteArray(bb.remaining())
                bb.get(out)
                return out
            }
        }
        // Fallback sequential skip for non-FileChannel providers
        context.contentResolver.openInputStream(uri)?.use { ins ->
            var skipped = 0L
            while (skipped < offset) {
                val n = ins.skip(offset - skipped)
                if (n <= 0L) break
                skipped += n
            }
            val buf = ByteArray(length)
            var readTotal = 0
            while (readTotal < length) {
                val n = ins.read(buf, readTotal, length - readTotal)
                if (n == -1) break
                readTotal += n
            }
            return if (readTotal == length) buf else buf.copyOf(readTotal)
        } ?: throw IOException("Unable to read slice from selected video")
    }

    class UploadPausedException(message: String) : IOException(message)

    private suspend fun uploadPartWithRetry(
        url: String,
        partNumber: Int,
        chunk: ByteArray,
        onChunkBytesWritten: (Long) -> Unit
    ): String {
        var lastError: Exception? = null
        for (attempt in 1..3) {
            try {
                val body = object : RequestBody() {
                    override fun contentType() = null
                    override fun contentLength() = chunk.size.toLong()
                    override fun writeTo(sink: BufferedSink) {
                        var offset = 0
                        val step = 65_536
                        while (offset < chunk.size) {
                            val count = min(step, chunk.size - offset)
                            sink.write(chunk, offset, count)
                            offset += count
                            onChunkBytesWritten(offset.toLong())
                        }
                    }
                }
                val req = Request.Builder().url(url).put(body).build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val eTag = resp.header("ETag") ?: resp.header("etag")
                            ?: throw IOException("S3 PUT part $partNumber returned no ETag header.")
                        return eTag.trim().trim('"')
                    }
                    val errXml = resp.body?.string().orEmpty()
                    val code = extractXmlTag(errXml, "Code").ifBlank { "HTTP_${resp.code}" }
                    val ex = IOException("Direct S3 PUT failed for part $partNumber ($code, HTTP ${resp.code})")
                    if (resp.code in 400..499 && resp.code != 408 && resp.code != 429) {
                        throw ex // Do not retry fatal 403/400 signature or permission errors
                    }
                    lastError = ex
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e.message?.contains("HTTP 403") == true || e.message?.contains("HTTP 400") == true) {
                    throw e
                }
                lastError = e
            }
            delay(600L * attempt)
        }
        throw lastError ?: IOException("Upload failed for part $partNumber")
    }

    suspend fun abortMultipart(profile: StorageProfile, objectKey: String, uploadId: String) =
        withContext(Dispatchers.IO) {
            val signed = S3SigV4Signer.signHeaders(
                method = "DELETE",
                profile = profile,
                objectKey = objectKey,
                queryParams = mapOf("uploadId" to uploadId)
            )
            val req = Request.Builder()
                .url(signed.url)
                .apply { signed.headers.forEach { (k, v) -> header(k, v) } }
                .delete()
                .build()
            httpClient.newCall(req).execute().close()
        }

    suspend fun deleteObject(profile: StorageProfile, objectKey: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val signed = S3SigV4Signer.signHeaders(
                    method = "DELETE",
                    profile = profile,
                    objectKey = objectKey
                )
                val req = Request.Builder()
                    .url(signed.url)
                    .apply { signed.headers.forEach { (k, v) -> header(k, v) } }
                    .delete()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 404) {
                        throw IOException("Delete failed (HTTP ${resp.code})")
                    }
                }
            }
        }

    suspend fun putObjectBytes(
        profile: StorageProfile,
        objectKey: String,
        bytes: ByteArray,
        contentType: String = "image/jpeg"
    ): Result<S3UploadedObject> = withContext(Dispatchers.IO) {
        runCatching {
            require(profile.isConfiguredForS3) { "Configure an R2/S3 storage profile first." }
            require(bytes.isNotEmpty()) { "Payload cannot be empty." }
            val signed = S3SigV4Signer.signHeaders(
                method = "PUT",
                profile = profile,
                objectKey = objectKey,
                payloadBytes = bytes,
                extraHeaders = mapOf("Content-Type" to contentType)
            )
            val body = bytes.toRequestBody(contentType.toMediaType())
            val req = Request.Builder()
                .url(signed.url)
                .apply { signed.headers.forEach { (k, v) -> header(k, v) } }
                .put(body)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errText = resp.body?.string().orEmpty()
                    val code = extractXmlTag(errText, "Code").ifBlank { resp.message }
                    throw IOException("Upload failed (HTTP ${resp.code}: $code)")
                }
            }
            val playbackUrl = S3SigV4Signer.buildPlaybackUrl(profile, objectKey)
            val expiryMs = if (profile.publicCdnBaseUrl.isNotBlank()) {
                0L
            } else {
                System.currentTimeMillis() + profile.presignedUrlExpiryHours.coerceIn(1, 168) * 3_600_000L
            }
            S3UploadedObject(
                objectKey = objectKey,
                playbackUrl = playbackUrl,
                fileSizeBytes = bytes.size.toLong(),
                expiresAtMs = expiryMs
            )
        }
    }

    companion object {
        const val DEFAULT_PART_SIZE_BYTES = 8L * 1024L * 1024L // 8 MiB

        private val MEDIA_EXTENSIONS = setOf(
            "mkv", "mp4", "webm", "mov", "avi", "m4v", "ts", "m3u8", "mpd",
            "flac", "mp3", "m4a", "opus", "ogg", "wav", "aac"
        )

        fun isPlayableMediaKey(key: String): Boolean {
            val ext = key.substringAfterLast('.', "").lowercase(Locale.US)
            return ext in MEDIA_EXTENSIONS
        }

        fun buildCompleteMultipartXml(parts: List<Pair<Int, String>>): String {
            return buildString {
                append("<CompleteMultipartUpload>")
                parts.sortedBy { it.first }.forEach { (num, eTag) ->
                    append("<Part><PartNumber>").append(num).append("</PartNumber><ETag>\"")
                    append(eTag.trim('"')).append("\"</ETag></Part>")
                }
                append("</CompleteMultipartUpload>")
            }
        }

        fun encodeCompletedParts(parts: Map<Int, String>): String =
            parts.entries.sortedBy { it.key }
                .joinToString(";") { "${it.key}:${it.value.trim('"')}" }

        fun decodeCompletedParts(encoded: String): Map<Int, String> {
            if (encoded.isBlank()) return emptyMap()
            return encoded.split(";").mapNotNull { entry ->
                val idx = entry.indexOf(':')
                if (idx <= 0) return@mapNotNull null
                val num = entry.substring(0, idx).toIntOrNull() ?: return@mapNotNull null
                val etag = entry.substring(idx + 1).trim()
                if (etag.isBlank()) null else num to etag
            }.toMap()
        }

        fun extractXmlTag(xml: String, tagName: String): String {
            val regex = Regex("<$tagName[^>]*>([^<]+)</$tagName>", RegexOption.IGNORE_CASE)
            return regex.find(xml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        }

        fun parseListObjectsV2Xml(xml: String, currentPrefix: String): List<CloudBucketObject> {
            val results = mutableListOf<CloudBucketObject>()
            try {
                val factory = XmlPullParserFactory.newInstance()
                val parser = factory.newPullParser()
                parser.setInput(StringReader(xml))

                var event = parser.eventType
                var inContents = false
                var inCommonPrefix = false
                var currentTag = ""
                var key = ""
                var size = 0L
                var lastMod = ""

                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            currentTag = parser.name
                            if (currentTag == "Contents") {
                                inContents = true
                                key = ""
                                size = 0L
                                lastMod = ""
                            } else if (currentTag == "CommonPrefixes") {
                                inCommonPrefix = true
                                key = ""
                            }
                        }
                        XmlPullParser.TEXT -> {
                            val txt = parser.text?.trim().orEmpty()
                            if (txt.isNotEmpty()) {
                                when {
                                    inContents && currentTag == "Key" -> key = txt
                                    inContents && currentTag == "Size" -> size = txt.toLongOrNull() ?: 0L
                                    inContents && currentTag == "LastModified" -> lastMod = txt
                                    inCommonPrefix && currentTag == "Prefix" -> key = txt
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            when (parser.name) {
                                "Contents" -> {
                                    if (key.isNotBlank() && key != currentPrefix && !key.endsWith("/")) {
                                        val display = key.removePrefix(currentPrefix).ifBlank { key }
                                        results.add(
                                            CloudBucketObject(
                                                key = key,
                                                displayName = display,
                                                isFolder = false,
                                                sizeBytes = size,
                                                lastModified = lastMod,
                                                isMediaFile = isPlayableMediaKey(key)
                                            )
                                        )
                                    }
                                    inContents = false
                                }
                                "CommonPrefixes" -> {
                                    if (key.isNotBlank() && key != currentPrefix) {
                                        val display = key.removePrefix(currentPrefix).trimEnd('/')
                                        results.add(
                                            CloudBucketObject(
                                                key = key,
                                                displayName = display,
                                                isFolder = true
                                            )
                                        )
                                    }
                                    inCommonPrefix = false
                                }
                            }
                            currentTag = ""
                        }
                    }
                    event = parser.next()
                }
            } catch (_: Exception) {
                // Fallback regex parser for JVM unit tests without Android XmlPullParser provider
                val prefixRegex = Regex("<CommonPrefixes>\\s*<Prefix>([^<]+)</Prefix>\\s*</CommonPrefixes>")
                prefixRegex.findAll(xml).forEach { m ->
                    val folderKey = m.groupValues[1].trim()
                    if (folderKey.isNotBlank() && folderKey != currentPrefix) {
                        results.add(
                            CloudBucketObject(
                                key = folderKey,
                                displayName = folderKey.removePrefix(currentPrefix).trimEnd('/'),
                                isFolder = true
                            )
                        )
                    }
                }
                val contentRegex = Regex("<Contents>(.*?)</Contents>", RegexOption.DOT_MATCHES_ALL)
                contentRegex.findAll(xml).forEach { m ->
                    val block = m.groupValues[1]
                    val k = extractXmlTag(block, "Key")
                    val sz = extractXmlTag(block, "Size").toLongOrNull() ?: 0L
                    val lm = extractXmlTag(block, "LastModified")
                    if (k.isNotBlank() && k != currentPrefix && !k.endsWith("/")) {
                        results.add(
                            CloudBucketObject(
                                key = k,
                                displayName = k.removePrefix(currentPrefix).ifBlank { k },
                                isFolder = false,
                                sizeBytes = sz,
                                lastModified = lm,
                                isMediaFile = isPlayableMediaKey(k)
                            )
                        )
                    }
                }
            }
            return results.sortedWith(
                compareByDescending<CloudBucketObject> { it.isFolder }
                    .thenBy { it.displayName.lowercase(Locale.US) }
            )
        }
    }
}
