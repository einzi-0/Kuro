package com.example.data.r2

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import com.example.data.network.R2WorkerGateway
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

data class CachedR2SignedUrl(
    val url: String,
    val expiresAtMs: Long,
    val renewAfterMs: Long
)

data class KuroR2MediaRef(
    val roomCode: String,
    val mediaId: String
)

/**
 * Resolves logical `kuror2://{roomCode}/{mediaId}` playback URIs into short-lived,
 * per-viewer authorized Cloudflare R2 S3 presigned GET URLs with single-flight caching
 * and seamless mid-stream renewal for Jetpack Media3.
 */
class R2PlaybackUrlResolver(
    private val workerApi: R2WorkerGateway,
    private val workerBaseUrlProvider: () -> String,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val cache = ConcurrentHashMap<String, CachedR2SignedUrl>()
    private val keyMutexes = ConcurrentHashMap<String, Mutex>()

    private fun cacheKey(roomCode: String, mediaId: String): String =
        "${roomCode.uppercase()}/$mediaId"

    suspend fun resolveForStreaming(
        roomCode: String,
        mediaId: String,
        forceRefresh: Boolean = false
    ): CachedR2SignedUrl {
        val key = cacheKey(roomCode, mediaId)
        val now = clockMs()
        if (!forceRefresh) {
            val existing = cache[key]
            if (existing != null && now < existing.renewAfterMs) {
                return existing
            }
        }

        val mutex = keyMutexes.computeIfAbsent(key) { Mutex() }
        return mutex.withLock {
            val recheckNow = clockMs()
            if (!forceRefresh) {
                val existing = cache[key]
                if (existing != null && recheckNow < existing.renewAfterMs) {
                    return@withLock existing
                }
            }

            val baseUrl = workerBaseUrlProvider().trim()
            if (baseUrl.isBlank()) {
                throw IOException("Configure your Cloudflare R2 Watch-Party Worker URL in Settings to stream shared room media.")
            }

            val resp = workerApi.getPlaybackUrl(
                workerBaseUrl = baseUrl,
                roomCode = roomCode.uppercase(),
                mediaId = mediaId,
                purpose = "stream"
            )
            val effectiveRenewAfter = if (resp.renewAfterMs > recheckNow) {
                resp.renewAfterMs
            } else {
                (resp.expiresAtMs - DEFAULT_RENEW_MARGIN_MS).coerceAtLeast(recheckNow + 30_000L)
            }
            val entry = CachedR2SignedUrl(
                url = resp.url,
                expiresAtMs = resp.expiresAtMs,
                renewAfterMs = effectiveRenewAfter
            )
            cache[key] = entry
            entry
        }
    }

    suspend fun resolveForCasting(roomCode: String, mediaId: String): CachedR2SignedUrl {
        val baseUrl = workerBaseUrlProvider().trim()
        if (baseUrl.isBlank()) {
            throw IOException("Configure your Cloudflare R2 Watch-Party Worker URL in Settings to cast shared room media.")
        }
        val resp = workerApi.getPlaybackUrl(
            workerBaseUrl = baseUrl,
            roomCode = roomCode.uppercase(),
            mediaId = mediaId,
            purpose = "cast"
        )
        return CachedR2SignedUrl(
            url = resp.url,
            expiresAtMs = resp.expiresAtMs,
            renewAfterMs = resp.renewAfterMs
        )
    }

    fun getCachedEntry(roomCode: String, mediaId: String): CachedR2SignedUrl? =
        cache[cacheKey(roomCode, mediaId)]

    fun invalidate(roomCode: String, mediaId: String) {
        cache.remove(cacheKey(roomCode, mediaId))
    }

    fun invalidateAll() {
        cache.clear()
    }

    @OptIn(UnstableApi::class)
    fun createMedia3Resolver(): ResolvingDataSource.Resolver = ResolvingDataSource.Resolver { dataSpec: DataSpec ->
        val ref = parseKuroR2Uri(dataSpec.uri.toString())
            ?: return@Resolver dataSpec
        val signed = try {
            runBlocking {
                resolveForStreaming(ref.roomCode, ref.mediaId, forceRefresh = false)
            }
        } catch (e: Exception) {
            throw IOException("Unable to authorize R2 playback stream: ${e.message}", e)
        }
        dataSpec.buildUpon()
            .setUri(Uri.parse(signed.url))
            .build()
    }

    companion object {
        const val SCHEME = "kuror2"
        private const val DEFAULT_RENEW_MARGIN_MS = 5 * 60 * 1000L // 5 minutes before expiry

        fun buildKuroR2Uri(roomCode: String, mediaId: String): String =
            "$SCHEME://${roomCode.trim().uppercase()}/${mediaId.trim()}"

        fun parseKuroR2Uri(rawUri: String): KuroR2MediaRef? {
            if (!rawUri.startsWith("$SCHEME://", ignoreCase = true)) return null
            val remainder = rawUri.substring("$SCHEME://".length)
            val slashIdx = remainder.indexOf('/')
            if (slashIdx <= 0 || slashIdx >= remainder.length - 1) return null
            val roomCode = remainder.substring(0, slashIdx).trim().uppercase()
            val mediaId = remainder.substring(slashIdx + 1).substringBefore('?').trim()
            if (roomCode.isEmpty() || mediaId.isEmpty()) return null
            return KuroR2MediaRef(roomCode = roomCode, mediaId = mediaId)
        }

        /**
         * S3/R2 SigV4 presigned URLs authenticate via `X-Amz-Signature` query params.
         * Attaching an `Authorization: Bearer ...` header alongside SigV4 query parameters
         * causes Cloudflare R2 to reject the request with HTTP 400 InvalidArgument.
         */
        fun shouldSkipBearerAuthHeader(host: String, encodedQuery: String?): Boolean {
            if (host.endsWith(".r2.cloudflarestorage.com", ignoreCase = true)) return true
            if (encodedQuery != null && encodedQuery.contains("X-Amz-Signature=", ignoreCase = true)) return true
            return false
        }
    }
}
