package com.example.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.data.model.ParticipantMatchStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.min

/**
 * Deterministic, filename-independent fingerprint of a local media file accessed via Android SAF.
 * Combines exact byte length, container duration/format metadata, and SHA-256 of sampled byte regions
 * (head, middle, tail) so multi-gigabyte MKV/MP4 files match in under ~100ms without reading the entire file.
 */
data class LocalMediaFingerprint(
    val contentUri: String,
    val displayName: String,
    val mimeType: String,
    val formatLabel: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val fingerprintHash: String,
    val isFullFileHash: Boolean = false
)

enum class MediaMatchReason {
    EXACT_MATCH,
    MATCHED_WITH_DURATION_TOLERANCE,
    MISSING_TARGET,
    MISSING_LOCAL_FILE,
    SIZE_MISMATCH,
    CONTENT_MISMATCH,
    DURATION_MISMATCH
}

data class MediaMatchEvaluation(
    val status: ParticipantMatchStatus,
    val reason: MediaMatchReason,
    val userFriendlyMessage: String
)

object MediaFingerprintMatcher {
    /**
     * Minor container duration parsing differences across Android MediaExtractor/ExoPlayer versions
     * (e.g., MKV chapter/muxer rounding) are tolerated up to ±2500ms when size & content hash match identically.
     */
    const val DURATION_TOLERANCE_MS: Long = 2_500L

    fun evaluate(
        targetFingerprint: String,
        targetSizeBytes: Long,
        targetDurationMs: Long,
        localFingerprint: String,
        localSizeBytes: Long,
        localDurationMs: Long
    ): MediaMatchEvaluation {
        if (targetFingerprint.isBlank() || targetSizeBytes <= 0L) {
            return MediaMatchEvaluation(
                status = ParticipantMatchStatus.NONE,
                reason = MediaMatchReason.MISSING_TARGET,
                userFriendlyMessage = "Waiting for the host to select a local video."
            )
        }
        if (localFingerprint.isBlank() || localSizeBytes <= 0L) {
            return MediaMatchEvaluation(
                status = ParticipantMatchStatus.NONE,
                reason = MediaMatchReason.MISSING_LOCAL_FILE,
                userFriendlyMessage = "Select your local copy of the video to join Direct Playback."
            )
        }
        if (targetSizeBytes != localSizeBytes) {
            return MediaMatchEvaluation(
                status = ParticipantMatchStatus.MISMATCH,
                reason = MediaMatchReason.SIZE_MISMATCH,
                userFriendlyMessage = "File size does not match the host's video. Make sure everyone has the exact same release."
            )
        }
        if (!targetFingerprint.equals(localFingerprint, ignoreCase = true)) {
            return MediaMatchEvaluation(
                status = ParticipantMatchStatus.MISMATCH,
                reason = MediaMatchReason.CONTENT_MISMATCH,
                userFriendlyMessage = "Video content does not match the host's copy (different encode or release)."
            )
        }
        if (targetDurationMs > 0L && localDurationMs > 0L) {
            val diffMs = abs(targetDurationMs - localDurationMs)
            if (diffMs > DURATION_TOLERANCE_MS) {
                return MediaMatchEvaluation(
                    status = ParticipantMatchStatus.MISMATCH,
                    reason = MediaMatchReason.DURATION_MISMATCH,
                    userFriendlyMessage = "Video duration differs too much from the host's file."
                )
            }
            if (diffMs > 0L) {
                return MediaMatchEvaluation(
                    status = ParticipantMatchStatus.READY,
                    reason = MediaMatchReason.MATCHED_WITH_DURATION_TOLERANCE,
                    userFriendlyMessage = "Matched host video (minor duration rounding tolerated)."
                )
            }
        }
        return MediaMatchEvaluation(
            status = ParticipantMatchStatus.READY,
            reason = MediaMatchReason.EXACT_MATCH,
            userFriendlyMessage = "Exact match with host's video — ready for synchronized playback."
        )
    }
}

/**
 * Computes fast content fingerprints from Android SAF [Uri]s or raw byte arrays (for JVM testing).
 * Uses ParcelFileDescriptor + FileChannel random-access reads when available, with sequential InputStream fallback.
 */
object LocalMediaFingerprinter {
    const val SAMPLE_CHUNK_BYTES = 256 * 1024 // 256 KiB per sample window (head + middle + tail = 768 KiB max)
    private const val STREAM_BUFFER_BYTES = 64 * 1024
    private const val HASH_VERSION_PREFIX = "kfp1"

    suspend fun fingerprintUri(
        context: Context,
        uri: Uri,
        fullFileHash: Boolean = false
    ): LocalMediaFingerprint = withContext(Dispatchers.IO) {
        val (displayName, mimeType, fileSize) = querySafMetadata(context, uri)
        if (fileSize <= 0L) {
            throw IOException("Selected media file is empty or cannot be read via SAF.")
        }
        val durationMs = extractDurationMs(context, uri)
        val formatLabel = buildFormatLabel(displayName, mimeType)

        val hash = if (fullFileHash || fileSize <= SAMPLE_CHUNK_BYTES * 3L) {
            computeFullHashFromUri(context, uri, fileSize)
        } else {
            computeSampledHashFromUri(context, uri, fileSize)
        }

        LocalMediaFingerprint(
            contentUri = uri.toString(),
            displayName = displayName,
            mimeType = mimeType,
            formatLabel = formatLabel,
            fileSizeBytes = fileSize,
            durationMs = durationMs,
            fingerprintHash = hash,
            isFullFileHash = fullFileHash || fileSize <= SAMPLE_CHUNK_BYTES * 3L
        )
    }

    /**
     * Pure JVM deterministic fingerprinter over an in-memory byte array (used by unit tests & small buffers).
     */
    fun fingerprintBytes(
        bytes: ByteArray,
        displayName: String = "video.mkv",
        mimeType: String = "video/x-matroska",
        durationMs: Long = 0L,
        fullFileHash: Boolean = false
    ): LocalMediaFingerprint {
        val size = bytes.size.toLong()
        require(size > 0L) { "Media bytes must be non-empty." }

        val md = MessageDigest.getInstance("SHA-256")
        updateHeader(md, size, full = fullFileHash || size <= SAMPLE_CHUNK_BYTES * 3L)

        if (fullFileHash || size <= SAMPLE_CHUNK_BYTES * 3L) {
            md.update(bytes)
        } else {
            val offsets = computeSampleOffsets(size)
            for ((offset, len) in offsets) {
                md.update(bytes, offset.toInt(), len.toInt())
            }
        }
        val hash = "$HASH_VERSION_PREFIX:${bytesToHex(md.digest())}"
        return LocalMediaFingerprint(
            contentUri = "memory://$displayName",
            displayName = displayName,
            mimeType = mimeType,
            formatLabel = buildFormatLabel(displayName, mimeType),
            fileSizeBytes = size,
            durationMs = durationMs,
            fingerprintHash = hash,
            isFullFileHash = fullFileHash || size <= SAMPLE_CHUNK_BYTES * 3L
        )
    }

    internal fun computeSampleOffsets(fileSizeBytes: Long): List<Pair<Long, Long>> {
        if (fileSizeBytes <= SAMPLE_CHUNK_BYTES * 3L) {
            return listOf(0L to fileSizeBytes)
        }
        val chunk = SAMPLE_CHUNK_BYTES.toLong()
        val headOffset = 0L
        val midOffset = ((fileSizeBytes / 2L) - (chunk / 2L)).coerceAtLeast(chunk)
        val tailOffset = (fileSizeBytes - chunk).coerceAtLeast(midOffset + chunk)
        return listOf(
            headOffset to chunk,
            midOffset to chunk,
            tailOffset to (fileSizeBytes - tailOffset).coerceAtMost(chunk)
        )
    }

    private fun computeSampledHashFromUri(context: Context, uri: Uri, fileSizeBytes: Long): String {
        val md = MessageDigest.getInstance("SHA-256")
        updateHeader(md, fileSizeBytes, full = false)
        val offsets = computeSampleOffsets(fileSizeBytes)

        val pfd: ParcelFileDescriptor? = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")
        }.getOrNull()

        if (pfd != null) {
            pfd.use { descriptor ->
                FileInputStream(descriptor.fileDescriptor).use { fis ->
                    val channel = fis.channel
                    val bufArray = ByteArray(STREAM_BUFFER_BYTES)
                    val byteBuffer = ByteBuffer.wrap(bufArray)
                    for ((startOffset, sliceLen) in offsets) {
                        var pos = startOffset
                        var remaining = sliceLen
                        while (remaining > 0L) {
                            byteBuffer.clear()
                            val toRead = min(remaining, STREAM_BUFFER_BYTES.toLong()).toInt()
                            byteBuffer.limit(toRead)
                            val read = channel.read(byteBuffer, pos)
                            if (read <= 0) break
                            md.update(bufArray, 0, read)
                            pos += read
                            remaining -= read
                        }
                    }
                    return "$HASH_VERSION_PREFIX:${bytesToHex(md.digest())}"
                }
            }
        }

        // Sequential SAF InputStream fallback for non-seekable providers
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open Android SAF media stream for fingerprinting.")
        stream.use { input ->
            var cursor = 0L
            val buf = ByteArray(STREAM_BUFFER_BYTES)
            for ((startOffset, sliceLen) in offsets) {
                val skipNeeded = startOffset - cursor
                if (skipNeeded > 0L) {
                    skipFully(input, skipNeeded)
                    cursor += skipNeeded
                }
                var remaining = sliceLen
                while (remaining > 0L) {
                    val toRead = min(remaining, STREAM_BUFFER_BYTES.toLong()).toInt()
                    val read = input.read(buf, 0, toRead)
                    if (read == -1) break
                    md.update(buf, 0, read)
                    cursor += read
                    remaining -= read
                }
            }
        }
        return "$HASH_VERSION_PREFIX:${bytesToHex(md.digest())}"
    }

    private fun computeFullHashFromUri(context: Context, uri: Uri, fileSizeBytes: Long): String {
        val md = MessageDigest.getInstance("SHA-256")
        updateHeader(md, fileSizeBytes, full = true)
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open Android SAF media stream for full hash.")
        stream.use { input ->
            val buf = ByteArray(STREAM_BUFFER_BYTES)
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                md.update(buf, 0, read)
            }
        }
        return "$HASH_VERSION_PREFIX:${bytesToHex(md.digest())}"
    }

    private fun updateHeader(md: MessageDigest, fileSizeBytes: Long, full: Boolean) {
        val mode = if (full) "full" else "sampled"
        md.update("$HASH_VERSION_PREFIX:$mode:$fileSizeBytes:".toByteArray(Charsets.UTF_8))
    }

    private fun skipFully(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped <= 0L) {
                if (input.read() == -1) break
                remaining -= 1L
            } else {
                remaining -= skipped
            }
        }
    }

    private fun querySafMetadata(context: Context, uri: Uri): Triple<String, String, Long> {
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "local_video.mkv"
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
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) displayName = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) fileSize = cursor.getLong(sizeIdx)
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

    private fun extractDurationMs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun buildFormatLabel(displayName: String, mimeType: String): String {
        val ext = displayName.substringAfterLast('.', "").uppercase()
        if (ext.isNotBlank() && ext.length <= 5) return ext
        return when {
            mimeType.contains("matroska", ignoreCase = true) -> "MKV"
            mimeType.contains("mp4", ignoreCase = true) -> "MP4"
            mimeType.contains("webm", ignoreCase = true) -> "WEBM"
            mimeType.contains("quicktime", ignoreCase = true) -> "MOV"
            else -> "VIDEO"
        }
    }

    private fun inferMimeFromFilename(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "mkv" -> "video/x-matroska"
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "flac" -> "audio/flac"
        "mp3" -> "audio/mpeg"
        else -> "video/x-matroska"
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }
}
