package com.example.data.s3

import android.content.Context
import android.net.Uri
import com.example.data.model.CloudBucketObject
import com.example.data.model.StorageProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.IOException
import java.io.StringReader
import java.util.Locale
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
