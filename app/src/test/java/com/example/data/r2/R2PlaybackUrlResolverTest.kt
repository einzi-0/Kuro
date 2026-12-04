package com.example.data.r2

import com.example.data.network.R2CompleteUploadRequest
import com.example.data.network.R2CompleteUploadResponse
import com.example.data.network.R2HealthResponse
import com.example.data.network.R2PlaybackUrlResponse
import com.example.data.network.R2SignPartsRequest
import com.example.data.network.R2SignPartsResponse
import com.example.data.network.R2UploadInitRequest
import com.example.data.network.R2UploadInitResponse
import com.example.data.network.R2WorkerGateway
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class R2PlaybackUrlResolverTest {

    private class StubPlaybackWorker(
        private val clockMs: AtomicLong
    ) : R2WorkerGateway {
        val playbackCalls = AtomicInteger(0)
        var lastPurpose: String = ""

        override suspend fun getPlaybackUrl(
            workerBaseUrl: String,
            roomCode: String,
            mediaId: String,
            purpose: String
        ): R2PlaybackUrlResponse {
            lastPurpose = purpose
            delay(25)
            val seq = playbackCalls.incrementAndGet()
            val now = clockMs.get()
            val ttlMs = if (purpose == "cast") 4 * 3600_000L else 1800_000L
            return R2PlaybackUrlResponse(
                url = "https://acct.r2.cloudflarestorage.com/kuro-watchparty-media/rooms/$roomCode/$mediaId?seq=$seq&X-Amz-Signature=deadbeef",
                expiresAtMs = now + ttlMs,
                serverTimeMs = now,
                renewAfterMs = now + ttlMs - 300_000L
            )
        }

        override suspend fun checkHealth(workerBaseUrl: String): Result<R2HealthResponse> = throw UnsupportedOperationException()
        override suspend fun initUpload(workerBaseUrl: String, roomCode: String, request: R2UploadInitRequest): R2UploadInitResponse = throw UnsupportedOperationException()
        override suspend fun signParts(workerBaseUrl: String, roomCode: String, mediaId: String, request: R2SignPartsRequest): R2SignPartsResponse = throw UnsupportedOperationException()
        override suspend fun completeUpload(workerBaseUrl: String, roomCode: String, mediaId: String, request: R2CompleteUploadRequest): R2CompleteUploadResponse = throw UnsupportedOperationException()
        override suspend fun abortUpload(workerBaseUrl: String, roomCode: String, mediaId: String, uploadId: String) = Unit
        override suspend fun deleteMedia(workerBaseUrl: String, roomCode: String, mediaId: String) = Unit
    }

    @Test
    fun parseAndBuildKuroR2Uri_handlesValidAndInvalidUris() {
        val uri = R2PlaybackUrlResolver.buildKuroR2Uri("kuro99", "m_abc123")
        assertEquals("kuror2://KURO99/m_abc123", uri)

        val parsed = R2PlaybackUrlResolver.parseKuroR2Uri(uri)
        assertNotNull(parsed)
        assertEquals("KURO99", parsed!!.roomCode)
        assertEquals("m_abc123", parsed.mediaId)

        assertNull(R2PlaybackUrlResolver.parseKuroR2Uri("https://example.com/video.mkv"))
        assertNull(R2PlaybackUrlResolver.parseKuroR2Uri("kuror2://ONLYROOM"))
    }

    @Test
    fun shouldSkipBearerAuthHeader_protectsSigV4PresignedUrlsWhilePreservingVpsAuth() {
        assertTrue(
            R2PlaybackUrlResolver.shouldSkipBearerAuthHeader(
                host = "abc123.r2.cloudflarestorage.com",
                encodedQuery = "X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Signature=0123abcd"
            )
        )
        assertTrue(
            R2PlaybackUrlResolver.shouldSkipBearerAuthHeader(
                host = "custom-s3.example.com",
                encodedQuery = "X-Amz-Signature=998877"
            )
        )
        assertFalse(
            R2PlaybackUrlResolver.shouldSkipBearerAuthHeader(
                host = "vps.example.com",
                encodedQuery = "src=video.mkv"
            )
        )
    }

    @Test
    fun resolveForStreaming_coalescesConcurrentRequestsAndRenewsAfterRenewThreshold() = runTest {
        val clock = AtomicLong(1_000_000L)
        val worker = StubPlaybackWorker(clock)
        val resolver = R2PlaybackUrlResolver(
            workerApi = worker,
            workerBaseUrlProvider = { "https://kuro-r2-worker.example.workers.dev" },
            clockMs = { clock.get() }
        )

        // 5 concurrent Media3 requests should trigger only 1 Worker call via single-flight mutex
        val results = (1..5).map {
            async { resolver.resolveForStreaming("KURO99", "m_001") }
        }.awaitAll()

        assertEquals(1, worker.playbackCalls.get())
        assertTrue(results.all { it.url == results.first().url })

        // Still before renewAfterMs -> returns cached URL without calling Worker
        clock.addAndGet(10 * 60_000L)
        val cachedAgain = resolver.resolveForStreaming("KURO99", "m_001")
        assertEquals(1, worker.playbackCalls.get())
        assertEquals(results.first().url, cachedAgain.url)

        // Past renewAfterMs (26 min elapsed on 30-min TTL with 5-min margin) -> fetches fresh URL
        clock.addAndGet(16 * 60_000L)
        val renewed = resolver.resolveForStreaming("KURO99", "m_001")
        assertEquals(2, worker.playbackCalls.get())
        assertTrue(renewed.url.contains("seq=2"))

        // Explicit invalidation (e.g., mid-stream HTTP 403) forces refresh immediately
        resolver.invalidate("KURO99", "m_001")
        val recovered = resolver.resolveForStreaming("KURO99", "m_001")
        assertEquals(3, worker.playbackCalls.get())
        assertTrue(recovered.url.contains("seq=3"))

        // Casting requests cast-scoped TTL purpose
        resolver.resolveForCasting("KURO99", "m_001")
        assertEquals("cast", worker.lastPurpose)
    }
}
