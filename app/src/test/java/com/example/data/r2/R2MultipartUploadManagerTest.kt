package com.example.data.r2

import com.example.data.local.R2UploadCheckpointDao
import com.example.data.local.R2UploadCheckpointEntity
import com.example.data.model.R2UploadPhase
import com.example.data.network.R2CompleteUploadRequest
import com.example.data.network.R2CompleteUploadResponse
import com.example.data.network.R2HealthResponse
import com.example.data.network.R2PlaybackUrlResponse
import com.example.data.network.R2SignPartsRequest
import com.example.data.network.R2SignPartsResponse
import com.example.data.network.R2SignedPartDto
import com.example.data.network.R2UploadInitRequest
import com.example.data.network.R2UploadInitResponse
import com.example.data.network.R2WorkerGateway
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class R2MultipartUploadManagerTest {

    private class FakeCheckpointDao : R2UploadCheckpointDao {
        private val store = ConcurrentHashMap<String, R2UploadCheckpointEntity>()
        override suspend fun getForRoom(roomCode: String): R2UploadCheckpointEntity? = store[roomCode]
        override suspend fun upsert(entity: R2UploadCheckpointEntity) { store[entity.roomCode] = entity }
        override suspend fun deleteForRoom(roomCode: String) { store.remove(roomCode) }
        override suspend fun deleteStaleBefore(cutoffMs: Long) {
            store.entries.removeIf { it.value.updatedAtMs < cutoffMs }
        }
    }

    private class FakeWorkerGateway(
        private val partSizeBytes: Long = 8L * 1024L * 1024L
    ) : R2WorkerGateway {
        val signPartsCalls = AtomicInteger(0)
        val abortCalls = AtomicInteger(0)
        var lastCompletedRequest: R2CompleteUploadRequest? = null

        override suspend fun checkHealth(workerBaseUrl: String): Result<R2HealthResponse> =
            Result.success(R2HealthResponse(ok = true, version = "1.0.0"))

        override suspend fun initUpload(
            workerBaseUrl: String,
            roomCode: String,
            request: R2UploadInitRequest
        ): R2UploadInitResponse {
            val totalParts = ((request.fileSizeBytes + partSizeBytes - 1) / partSizeBytes).toInt()
            val now = System.currentTimeMillis()
            val initial = (1..minOf(totalParts, 2)).map {
                R2SignedPartDto(it, "https://acc.r2.cloudflarestorage.com/b/k?partNumber=$it&X-Amz-Signature=init$it", now + 900_000L)
            }
            return R2UploadInitResponse(
                mediaId = "m_test123456",
                uploadId = "upload_abc",
                partSizeBytes = partSizeBytes,
                totalParts = totalParts,
                fileName = request.fileName,
                mimeType = request.mimeType,
                expiresAtMs = now + 6 * 3600_000L,
                initialParts = initial
            )
        }

        override suspend fun signParts(
            workerBaseUrl: String,
            roomCode: String,
            mediaId: String,
            request: R2SignPartsRequest
        ): R2SignPartsResponse {
            val callIdx = signPartsCalls.incrementAndGet()
            val now = System.currentTimeMillis()
            return R2SignPartsResponse(
                mediaId = mediaId,
                parts = request.partNumbers.map {
                    R2SignedPartDto(
                        it,
                        "https://acc.r2.cloudflarestorage.com/b/k?partNumber=$it&retry=$callIdx&X-Amz-Signature=sig$callIdx",
                        now + 900_000L
                    )
                }
            )
        }

        override suspend fun completeUpload(
            workerBaseUrl: String,
            roomCode: String,
            mediaId: String,
            request: R2CompleteUploadRequest
        ): R2CompleteUploadResponse {
            lastCompletedRequest = request
            return R2CompleteUploadResponse(
                mediaId = mediaId,
                status = "READY",
                fileName = "episode01.mkv",
                mimeType = "video/x-matroska",
                fileSizeBytes = 20L * 1024L * 1024L,
                expiresAtMs = System.currentTimeMillis() + 6 * 3600_000L
            )
        }

        override suspend fun abortUpload(workerBaseUrl: String, roomCode: String, mediaId: String, uploadId: String) {
            abortCalls.incrementAndGet()
        }

        override suspend fun deleteMedia(workerBaseUrl: String, roomCode: String, mediaId: String) = Unit

        override suspend fun getPlaybackUrl(
            workerBaseUrl: String,
            roomCode: String,
            mediaId: String,
            purpose: String
        ): R2PlaybackUrlResponse = throw UnsupportedOperationException()
    }

    @Test
    fun computePartSlice_enforcesUniformNonFinalPartSizeForCloudflareR2() {
        val partSize = 8L * 1024L * 1024L // 8 MiB
        val fileSize = 20L * 1024L * 1024L // 20 MiB -> 8 + 8 + 4

        val p1 = R2MultipartUploadManager.computePartSlice(1, partSize, fileSize)
        val p2 = R2MultipartUploadManager.computePartSlice(2, partSize, fileSize)
        val p3 = R2MultipartUploadManager.computePartSlice(3, partSize, fileSize)

        assertEquals(0L, p1.offsetBytes)
        assertEquals(partSize, p1.lengthBytes)
        assertEquals(partSize, p2.offsetBytes)
        assertEquals(partSize, p2.lengthBytes)
        assertEquals(2 * partSize, p3.offsetBytes)
        assertEquals(4L * 1024L * 1024L, p3.lengthBytes)
    }

    @Test
    fun executeMultipartUpload_resignsOn403AndCompletesAllPartsInOrder() = runTest {
        val dao = FakeCheckpointDao()
        val gateway = FakeWorkerGateway()
        val part2Attempts = AtomicInteger(0)

        val manager = R2MultipartUploadManager(
            context = null,
            workerApi = gateway,
            checkpointDao = dao,
            customPartUploader = R2PartUploader { _, slice, _, _, onBytesDelta ->
                if (slice.partNumber == 2 && part2Attempts.incrementAndGet() == 1) {
                    throw R2MultipartUploadManager.R2PartPutHttpException(
                        statusCode = 403,
                        r2ErrorCode = "ExpiredRequest",
                        r2ErrorMessage = "Request has expired",
                        message = "Presigned URL expired"
                    )
                }
                onBytesDelta(slice.lengthBytes)
                "etag_part_${slice.partNumber}"
            }
        )

        val fileSize = 20L * 1024L * 1024L // 3 parts of 8, 8, 4 MiB
        var completedMediaId = ""
        val result = manager.executeMultipartUpload(
            workerBaseUrl = "https://worker.example.dev",
            roomCode = "KURO99",
            resumeCheckpoint = null,
            contentUri = "content://local/video/1",
            fileName = "episode01.mkv",
            mimeType = "video/x-matroska",
            fileSizeBytes = fileSize,
            lowEndMode = true,
            onInitCreated = { _, _, _, _, _ -> },
            onCompleted = { completedMediaId = it.mediaId },
            onFailed = { throw it }
        )

        assertTrue(result.isSuccess)
        assertEquals("m_test123456", completedMediaId)
        assertEquals(R2UploadPhase.COMPLETED, manager.state.value.phase)
        assertEquals(fileSize, manager.state.value.confirmedBytes)
        assertNull(dao.getForRoom("KURO99")) // Checkpoint cleaned after completion
        assertEquals(2, part2Attempts.get()) // Part 2 failed with 403 ExpiredRequest once, re-signed, and succeeded on retry
        assertTrue(gateway.signPartsCalls.get() >= 1) // Batched re-sign for part 2 + part 3
        val completedParts = gateway.lastCompletedRequest!!.parts
        assertEquals(listOf(1, 2, 3), completedParts.map { it.partNumber })
        assertEquals(listOf("etag_part_1", "etag_part_2", "etag_part_3"), completedParts.map { it.eTag })
    }

    @Test
    fun parseR2XmlError_extractsCodeAndMessageSafely() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Error>
              <Code>SignatureDoesNotMatch</Code>
              <Message>The request signature we calculated does not match the signature you provided.</Message>
            </Error>
        """.trimIndent()
        val (code, msg) = R2MultipartUploadManager.parseR2XmlError(xml)
        assertEquals("SignatureDoesNotMatch", code)
        assertTrue(msg!!.contains("signature"))
    }

    @Test
    fun executeMultipartUpload_doesNotRetrySignatureDoesNotMatchAndAutoAborts() = runTest {
        val dao = FakeCheckpointDao()
        val gateway = FakeWorkerGateway()
        val part1Attempts = AtomicInteger(0)
        var capturedError: Throwable? = null

        val manager = R2MultipartUploadManager(
            context = null,
            workerApi = gateway,
            checkpointDao = dao,
            customPartUploader = R2PartUploader { _, slice, _, _, onBytesDelta ->
                part1Attempts.incrementAndGet()
                // Simulate client streaming bytes over socket before R2 rejects with 403 SignatureDoesNotMatch
                onBytesDelta(slice.lengthBytes)
                throw R2MultipartUploadManager.R2PartPutHttpException(
                    statusCode = 403,
                    r2ErrorCode = "SignatureDoesNotMatch",
                    r2ErrorMessage = "The request signature we calculated does not match",
                    message = "Direct R2 PUT failed for part 1 (HTTP 403 • SignatureDoesNotMatch)"
                )
            }
        )

        val result = manager.executeMultipartUpload(
            workerBaseUrl = "https://worker.example.dev",
            roomCode = "SIG403",
            resumeCheckpoint = null,
            contentUri = "content://local/video/sig",
            fileName = "episode.mkv",
            mimeType = "video/x-matroska",
            fileSizeBytes = 6L * 1024L * 1024L,
            lowEndMode = true,
            onInitCreated = { _, _, _, _, _ -> },
            onCompleted = { },
            onFailed = { capturedError = it }
        )

        assertTrue(result.isFailure)
        assertEquals(1, part1Attempts.get()) // Must NOT retry on SignatureDoesNotMatch!
        assertEquals(1, gateway.abortCalls.get()) // Automatically aborts incomplete upload on R2
        assertNull(dao.getForRoom("SIG403")) // Clears bad checkpoint
        assertEquals(R2UploadPhase.FAILED, manager.state.value.phase)
        assertEquals("SignatureDoesNotMatch", manager.state.value.errorCode)
        assertEquals(0L, manager.state.value.confirmedBytes) // Never falsely reports confirmed bytes
        assertTrue(capturedError != null)
    }

    @Test
    fun progressFraction_capsAt95PercentUntilPart200Confirmed() {
        val stateBefore200 = com.example.data.model.R2UploadUiState(
            phase = R2UploadPhase.UPLOADING,
            totalBytes = 8_000_000L,
            uploadedBytes = 8_000_000L, // socket flushed 100%
            confirmedBytes = 0L, // R2 has not returned HTTP 200 yet
            completedParts = 0,
            totalParts = 1
        )
        assertTrue(stateBefore200.progressFraction <= 0.95f)
        assertEquals(0f, stateBefore200.confirmedFraction, 0.001f)

        val stateAfter200 = stateBefore200.copy(
            phase = R2UploadPhase.COMPLETED,
            confirmedBytes = 8_000_000L,
            completedParts = 1
        )
        assertEquals(1f, stateAfter200.progressFraction, 0.001f)
        assertEquals(1f, stateAfter200.confirmedFraction, 0.001f)
    }

    @Test
    fun resumeFromCheckpoint_skipsAlreadyUploadedPartsAndCancelsAbortCleanly() = runTest {
        val dao = FakeCheckpointDao()
        val gateway = FakeWorkerGateway()
        val uploadedParts = mutableListOf<Int>()

        val checkpoint = R2UploadCheckpointEntity(
            roomCode = "KURO77",
            mediaId = "m_resume99",
            uploadId = "up_resume",
            contentUri = "content://local/video/2",
            fileName = "episode02.mkv",
            mimeType = "video/x-matroska",
            fileSizeBytes = 20L * 1024L * 1024L,
            partSizeBytes = 8L * 1024L * 1024L,
            totalParts = 3,
            completedPartsEncoded = R2UploadCheckpointEntity.encodeCompletedParts(mapOf(1 to "etag_saved_1", 2 to "etag_saved_2")),
            expiresAtMs = System.currentTimeMillis() + 3600_000L,
            status = "PAUSED",
            createdAtMs = 1000L,
            updatedAtMs = 2000L
        )
        dao.upsert(checkpoint)

        val manager = R2MultipartUploadManager(
            context = null,
            workerApi = gateway,
            checkpointDao = dao,
            customPartUploader = R2PartUploader { _, slice, _, _, onBytesDelta ->
                uploadedParts.add(slice.partNumber)
                onBytesDelta(slice.lengthBytes)
                "etag_new_${slice.partNumber}"
            }
        )

        val result = manager.executeMultipartUpload(
            workerBaseUrl = "https://worker.example.dev",
            roomCode = "KURO77",
            resumeCheckpoint = checkpoint,
            contentUri = checkpoint.contentUri,
            fileName = checkpoint.fileName,
            mimeType = checkpoint.mimeType,
            fileSizeBytes = checkpoint.fileSizeBytes,
            lowEndMode = false,
            onInitCreated = { _, _, _, _, _ -> },
            onCompleted = { },
            onFailed = { throw it }
        )

        assertTrue(result.isSuccess)
        assertEquals(listOf(3), uploadedParts) // Parts 1 and 2 skipped!
        assertEquals(
            listOf("etag_saved_1", "etag_saved_2", "etag_new_3"),
            gateway.lastCompletedRequest!!.parts.map { it.eTag }
        )

        // Verify cancelAndAbortUpload invokes Worker abort & clears checkpoint
        dao.upsert(checkpoint)
        manager.cancelAndAbortUpload("https://worker.example.dev", "KURO77")
        assertEquals(1, gateway.abortCalls.get())
        assertNull(dao.getForRoom("KURO77"))
        assertEquals(R2UploadPhase.CANCELLED, manager.state.value.phase)
    }
}
