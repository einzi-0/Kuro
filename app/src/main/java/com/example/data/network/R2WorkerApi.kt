package com.example.data.network

import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class R2HealthResponse(
    val ok: Boolean = false,
    val service: String = "",
    val version: String = "",
    val maxUploadBytes: Long = 0L,
    val defaultRetentionHours: Int = 6
)

@JsonClass(generateAdapter = true)
data class R2SignedPartDto(
    val partNumber: Int,
    val url: String,
    val expiresAtMs: Long
)

@JsonClass(generateAdapter = true)
data class R2UploadInitRequest(
    val fileName: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val retentionHours: Int = 6
)

@JsonClass(generateAdapter = true)
data class R2UploadInitResponse(
    val mediaId: String,
    val uploadId: String,
    val partSizeBytes: Long,
    val totalParts: Int,
    val fileName: String,
    val mimeType: String,
    val expiresAtMs: Long,
    val initialParts: List<R2SignedPartDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class R2SignPartsRequest(
    val uploadId: String,
    val partNumbers: List<Int>
)

@JsonClass(generateAdapter = true)
data class R2SignPartsResponse(
    val mediaId: String,
    val parts: List<R2SignedPartDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class R2CompletedPartDto(
    val partNumber: Int,
    val eTag: String
)

@JsonClass(generateAdapter = true)
data class R2CompleteUploadRequest(
    val uploadId: String,
    val parts: List<R2CompletedPartDto>
)

@JsonClass(generateAdapter = true)
data class R2CompleteUploadResponse(
    val mediaId: String,
    val status: String,
    val fileName: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val expiresAtMs: Long
)

@JsonClass(generateAdapter = true)
data class R2AbortUploadRequest(
    val uploadId: String
)

@JsonClass(generateAdapter = true)
data class R2PlaybackUrlResponse(
    val url: String,
    val expiresAtMs: Long,
    val serverTimeMs: Long = 0L,
    val renewAfterMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val mimeType: String = "video/x-matroska"
)

@JsonClass(generateAdapter = true)
data class R2WorkerErrorResponse(
    val error: String? = null,
    val message: String? = null
)

class R2WorkerHttpException(
    val statusCode: Int,
    val errorCode: String,
    override val message: String
) : IOException(message)

interface R2WorkerGateway {
    suspend fun checkHealth(workerBaseUrl: String): Result<R2HealthResponse>

    suspend fun initUpload(
        workerBaseUrl: String,
        roomCode: String,
        request: R2UploadInitRequest
    ): R2UploadInitResponse

    suspend fun signParts(
        workerBaseUrl: String,
        roomCode: String,
        mediaId: String,
        request: R2SignPartsRequest
    ): R2SignPartsResponse

    suspend fun completeUpload(
        workerBaseUrl: String,
        roomCode: String,
        mediaId: String,
        request: R2CompleteUploadRequest
    ): R2CompleteUploadResponse

    suspend fun abortUpload(
        workerBaseUrl: String,
        roomCode: String,
        mediaId: String,
        uploadId: String
    )

    suspend fun deleteMedia(
        workerBaseUrl: String,
        roomCode: String,
        mediaId: String
    )

    suspend fun getPlaybackUrl(
        workerBaseUrl: String,
        roomCode: String,
        mediaId: String,
        purpose: String = "stream"
    ): R2PlaybackUrlResponse
}

/**
 * Authenticates requests to the Kuro Cloudflare Worker using the signed-in user's
 * Firebase Auth ID token (`Authorization: Bearer <idToken>`).
 * Never stores or transmits R2 secret keys on Android.
 */
class R2WorkerApi(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build(),
    private val guestIdProvider: () -> String = { "" },
    private val tokenProvider: suspend (forceRefresh: Boolean) -> String = { forceRefresh ->
        val user = Firebase.auth.currentUser
        if (user != null) {
            val result = user.getIdToken(forceRefresh).await()
            result.token?.takeIf { it.isNotBlank() }
                ?: throw R2WorkerHttpException(401, "TOKEN_UNAVAILABLE", "Unable to acquire Firebase ID token.")
        } else {
            val guestId = guestIdProvider().trim()
            if (guestId.startsWith("guest_")) {
                "GUEST:$guestId"
            } else {
                throw R2WorkerHttpException(401, "NOT_SIGNED_IN", "Sign in with Google or join a room with a guest display name first.")
            }
        }
    }
) : R2WorkerGateway {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun normalizeBaseUrl(raw: String): String {
        val cleaned = raw.trim().trimEnd('/')
        if (cleaned.isBlank() || (!cleaned.startsWith("https://") && !cleaned.startsWith("http://"))) {
            throw R2WorkerHttpException(
                400,
                "WORKER_NOT_CONFIGURED",
                "Configure your Cloudflare R2 Watch-Party Worker URL in Settings first."
            )
        }
        return cleaned
    }

    override suspend fun checkHealth(workerBaseUrl: String): Result<R2HealthResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = normalizeBaseUrl(workerBaseUrl)
                val req = Request.Builder()
                    .url("$base/v1/health")
                    .get()
                    .build()
                executeJson(req, R2HealthResponse::class.java)
            }
        }

    override suspend fun initUpload(
        workerBaseUrl: String,
        roomCode: String,
        request: R2UploadInitRequest
    ): R2UploadInitResponse = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(workerBaseUrl)
        val payload = moshi.adapter(R2UploadInitRequest::class.java).toJson(request)
        executeAuthenticatedJson(
            url = "$base/v1/rooms/${roomCode.uppercase()}/uploads/init",
            method = "POST",
            jsonBody = payload,
            responseClass = R2UploadInitResponse::class.java
        )
    }

    override suspend fun signParts(
        workerBaseUrl: String,
        roomCode: String,
        mediaId: String,
        request: R2SignPartsRequest
    ): R2SignPartsResponse = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(workerBaseUrl)
        val payload = moshi.adapter(R2SignPartsRequest::class.java).toJson(request)
        executeAuthenticatedJson(
            url = "$base/v1/rooms/${roomCode.uppercase()}/uploads/$mediaId/sign-parts",
            method = "POST",
            jsonBody = payload,
            responseClass = R2SignPartsResponse::class.java
        )
    }

    override suspend fun completeUpload(
        workerBaseUrl: String,
        roomCode: String,
        mediaId: String,
        request: R2CompleteUploadRequest
    ): R2CompleteUploadResponse = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(workerBaseUrl)
        val payload = moshi.adapter(R2CompleteUploadRequest::class.java).toJson(request)
        executeAuthenticatedJson(
            url = "$base/v1/rooms/${roomCode.uppercase()}/uploads/$mediaId/complete",
            method = "POST",
            jsonBody = payload,
            responseClass = R2CompleteUploadResponse::class.java
        )
    }

    override suspend fun abortUpload(
        workerBaseUrl: String,
        roomCode: String,
        mediaId: String,
        uploadId: String
    ) = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(workerBaseUrl)
        val payload = moshi.adapter(R2AbortUploadRequest::class.java).toJson(R2AbortUploadRequest(uploadId))
        executeAuthenticatedRaw(
            url = "$base/v1/rooms/${roomCode.uppercase()}/uploads/$mediaId/abort",
            method = "POST",
            jsonBody = payload
        )
    }

    override suspend fun deleteMedia(
        workerBaseUrl: String,
        roomCode: String,
        mediaId: String
    ) = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(workerBaseUrl)
        executeAuthenticatedRaw(
            url = "$base/v1/rooms/${roomCode.uppercase()}/media/$mediaId",
            method = "DELETE",
            jsonBody = null
        )
    }

    override suspend fun getPlaybackUrl(
        workerBaseUrl: String,
        roomCode: String,
        mediaId: String,
        purpose: String
    ): R2PlaybackUrlResponse = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(workerBaseUrl)
        val suffix = if (purpose == "cast") "?purpose=cast" else ""
        executeAuthenticatedJson(
            url = "$base/v1/rooms/${roomCode.uppercase()}/media/$mediaId/playback-url$suffix",
            method = "GET",
            jsonBody = null,
            responseClass = R2PlaybackUrlResponse::class.java
        )
    }

    private suspend fun <T> executeAuthenticatedJson(
        url: String,
        method: String,
        jsonBody: String?,
        responseClass: Class<T>
    ): T {
        val token = tokenProvider(false)
        try {
            return executeJson(buildRequest(url, method, jsonBody, token), responseClass)
        } catch (e: R2WorkerHttpException) {
            if (e.statusCode == 401) {
                val refreshed = tokenProvider(true)
                return executeJson(buildRequest(url, method, jsonBody, refreshed), responseClass)
            }
            throw e
        }
    }

    private suspend fun executeAuthenticatedRaw(
        url: String,
        method: String,
        jsonBody: String?
    ) {
        val token = tokenProvider(false)
        try {
            executeRaw(buildRequest(url, method, jsonBody, token))
        } catch (e: R2WorkerHttpException) {
            if (e.statusCode == 401) {
                val refreshed = tokenProvider(true)
                executeRaw(buildRequest(url, method, jsonBody, refreshed))
            } else {
                throw e
            }
        }
    }

    private fun buildRequest(
        url: String,
        method: String,
        jsonBody: String?,
        bearerToken: String
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $bearerToken")
            .header("Accept", "application/json")
        when (method) {
            "POST" -> builder.post((jsonBody ?: "{}").toRequestBody(jsonMediaType))
            "DELETE" -> builder.delete()
            else -> builder.get()
        }
        return builder.build()
    }

    private fun <T> executeJson(request: Request, responseClass: Class<T>): T {
        httpClient.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw parseWorkerError(resp.code, raw)
            }
            val adapter = moshi.adapter(responseClass)
            return adapter.fromJson(raw)
                ?: throw IOException("Empty or malformed JSON response from R2 Worker.")
        }
    }

    private fun executeRaw(request: Request) {
        httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                val raw = resp.body?.string().orEmpty()
                throw parseWorkerError(resp.code, raw)
            }
        }
    }

    private fun parseWorkerError(code: Int, rawBody: String): R2WorkerHttpException {
        val parsed = runCatching {
            moshi.adapter(R2WorkerErrorResponse::class.java).fromJson(rawBody)
        }.getOrNull()
        val errCode = parsed?.error ?: "HTTP_$code"
        val msg = parsed?.message?.takeIf { it.isNotBlank() } ?: "Worker request failed (HTTP $code)"
        return R2WorkerHttpException(code, errCode, msg)
    }
}
