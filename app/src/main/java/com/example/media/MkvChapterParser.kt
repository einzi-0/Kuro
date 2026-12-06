package com.example.media

import android.content.Context
import android.net.Uri
import com.example.data.model.ChapterType
import com.example.data.model.MediaChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * Pure-Kotlin EBML / Matroska (.mkv / .webm) binary chapter parser.
 *
 * Uses [RandomAccessByteReader] so chapters can be extracted in milliseconds from:
 * - Local SAF `content://` or `file://` MKV files via FileChannel/RandomAccessFile
 * - Remote Cloudflare R2 / S3 / LAN HTTP streams via `Range: bytes=...` requests
 * - In-memory `ByteArray` buffers (for deterministic JVM regression tests)
 */
object MkvChapterParser {

    // Matroska EBML Element IDs (preserving VINT leading marker bits)
    private const val ID_EBML = 0x1A45DFA3L
    private const val ID_SEGMENT = 0x18538067L
    private const val ID_SEEK_HEAD = 0x114D9B74L
    private const val ID_SEEK = 0x4DBBL
    private const val ID_SEEK_ID = 0x53ABL
    private const val ID_SEEK_POSITION = 0x53ACL
    private const val ID_CHAPTERS = 0x1043A770L
    private const val ID_EDITION_ENTRY = 0x45B9L
    private const val ID_CHAPTER_ATOM = 0xB6L
    private const val ID_CHAPTER_TIME_START = 0x91L
    private const val ID_CHAPTER_TIME_END = 0x92L
    private const val ID_CHAPTER_DISPLAY = 0x80L
    private const val ID_CHAP_STRING = 0x85L

    private const val MAX_SCAN_BYTES = 16L * 1024L * 1024L // cap header scan to 16 MiB
    private const val MAX_CHAPTERS_SECTION_BYTES = 2L * 1024L * 1024L

    interface RandomAccessByteReader : Closeable {
        val length: Long
        fun readAt(offset: Long, count: Int): ByteArray
    }

    class ByteArrayReader(private val data: ByteArray) : RandomAccessByteReader {
        override val length: Long = data.size.toLong()
        override fun readAt(offset: Long, count: Int): ByteArray {
            if (offset < 0L || offset >= data.size || count <= 0) return ByteArray(0)
            val end = minOf(data.size.toLong(), offset + count).toInt()
            return data.copyOfRange(offset.toInt(), end)
        }
        override fun close() = Unit
    }

    class FileChannelReader(private val raf: RandomAccessFile) : RandomAccessByteReader {
        override val length: Long = raf.length()
        override fun readAt(offset: Long, count: Int): ByteArray {
            if (offset < 0L || offset >= length || count <= 0) return ByteArray(0)
            val toRead = minOf(count.toLong(), length - offset).toInt()
            val buf = ByteArray(toRead)
            raf.seek(offset)
            raf.readFully(buf)
            return buf
        }
        override fun close() {
            runCatching { raf.close() }
        }
    }

    class HttpRangeReader(
        private val url: String,
        private val headers: Map<String, String> = emptyMap(),
        private val client: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .build()
    ) : RandomAccessByteReader {
        private var cachedLength: Long = -1L
        private var cacheOffset: Long = -1L
        private var cacheBytes: ByteArray = ByteArray(0)
        private val windowSize = 128 * 1024 // 128 KiB prefetch window per range call

        override val length: Long
            get() {
                if (cachedLength < 0L) {
                    val req = Request.Builder().url(url).head().apply {
                        headers.forEach { (k, v) -> header(k, v) }
                    }.build()
                    runCatching {
                        client.newCall(req).execute().use { resp ->
                            cachedLength = resp.header("Content-Length")?.toLongOrNull() ?: 0L
                        }
                    }
                    if (cachedLength <= 0L) cachedLength = Long.MAX_VALUE / 4
                }
                return cachedLength
            }

        override fun readAt(offset: Long, count: Int): ByteArray {
            if (offset < 0L || count <= 0) return ByteArray(0)
            if (cacheOffset >= 0L && offset >= cacheOffset && offset + count <= cacheOffset + cacheBytes.size) {
                val start = (offset - cacheOffset).toInt()
                return cacheBytes.copyOfRange(start, start + count)
            }
            val fetchSize = maxOf(count, windowSize)
            val endByte = offset + fetchSize - 1
            val req = Request.Builder()
                .url(url)
                .header("Range", "bytes=$offset-$endByte")
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .build()
            return runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) return ByteArray(0)
                    val totalFromRange = resp.header("Content-Range")
                        ?.substringAfter("/")
                        ?.toLongOrNull()
                    if (totalFromRange != null && totalFromRange > 0L) {
                        cachedLength = totalFromRange
                    }
                    val bytes = resp.body?.bytes() ?: ByteArray(0)
                    cacheOffset = offset
                    cacheBytes = bytes
                    val takeCount = minOf(count, bytes.size)
                    bytes.copyOfRange(0, takeCount)
                }
            }.getOrDefault(ByteArray(0))
        }

        override fun close() = Unit
    }

    private data class VintResult(val value: Long, val rawValue: Long, val byteCount: Int)

    private fun readVint(bytes: ByteArray, pos: Int, keepMarkerBit: Boolean): VintResult? {
        if (pos >= bytes.size) return null
        val first = bytes[pos].toInt() and 0xFF
        if (first == 0) return null
        var mask = 0x80
        var len = 1
        while (len <= 8 && (first and mask) == 0) {
            mask = mask ushr 1
            len++
        }
        if (len > 8 || pos + len > bytes.size) return null
        var raw = first.toLong()
        var stripped = (first and (mask - 1)).toLong()
        for (i in 1 until len) {
            val b = bytes[pos + i].toLong() and 0xFFL
            raw = (raw shl 8) or b
            stripped = (stripped shl 8) or b
        }
        return VintResult(
            value = if (keepMarkerBit) raw else stripped,
            rawValue = raw,
            byteCount = len
        )
    }

    private fun readUnsignedInt(bytes: ByteArray, offset: Int, len: Int): Long {
        var result = 0L
        val safeLen = minOf(len, 8, bytes.size - offset)
        for (i in 0 until safeLen) {
            result = (result shl 8) or (bytes[offset + i].toLong() and 0xFFL)
        }
        return result
    }

    /**
     * Parses Matroska chapters from any [RandomAccessByteReader].
     */
    fun parseChapters(reader: RandomAccessByteReader, durationHintMs: Long = 0L): List<MediaChapter> {
        val totalLen = reader.length
        if (totalLen < 16L) return emptyList()

        // 1. Verify EBML header & locate Segment start
        val probe = reader.readAt(0L, minOf(65536, totalLen.toInt()))
        if (probe.size < 12) return emptyList()

        var cursor = 0
        val ebmlId = readVint(probe, cursor, keepMarkerBit = true) ?: return emptyList()
        if (ebmlId.value != ID_EBML) return emptyList()
        cursor += ebmlId.byteCount
        val ebmlSize = readVint(probe, cursor, keepMarkerBit = false) ?: return emptyList()
        cursor += ebmlSize.byteCount + ebmlSize.value.toInt().coerceAtLeast(0)

        var segmentOffset = cursor.toLong()
        var segmentDataOffset = -1L
        var segmentEndOffset = totalLen

        // Find Segment element
        var attempts = 0
        while (segmentOffset < minOf(totalLen, 1024L * 1024L) && attempts < 16) {
            attempts++
            val hdr = reader.readAt(segmentOffset, 16)
            val id = readVint(hdr, 0, keepMarkerBit = true) ?: break
            val sz = readVint(hdr, id.byteCount, keepMarkerBit = false) ?: break
            if (id.value == ID_SEGMENT) {
                segmentDataOffset = segmentOffset + id.byteCount + sz.byteCount
                // Unknown size (all 1-bits) means until EOF
                val isUnknownSize = sz.value == ((1L shl (7 * sz.byteCount)) - 1L)
                segmentEndOffset = if (isUnknownSize) totalLen else minOf(totalLen, segmentDataOffset + sz.value)
                break
            }
            segmentOffset += id.byteCount + sz.byteCount + sz.value
        }

        if (segmentDataOffset < 0L) return emptyList()

        // 2. Scan top-level Segment children (usually SeekHead is right at the start!)
        var chaptersOffset = -1L
        var scanPos = segmentDataOffset
        val scanLimit = minOf(segmentEndOffset, segmentDataOffset + MAX_SCAN_BYTES)
        var elementCount = 0

        while (scanPos < scanLimit && elementCount < 64) {
            elementCount++
            val hdr = reader.readAt(scanPos, 16)
            val id = readVint(hdr, 0, keepMarkerBit = true) ?: break
            val sz = readVint(hdr, id.byteCount, keepMarkerBit = false) ?: break
            val payloadPos = scanPos + id.byteCount + sz.byteCount
            val payloadSize = sz.value.coerceAtLeast(0L)

            when (id.value) {
                ID_CHAPTERS -> {
                    chaptersOffset = scanPos
                    break
                }
                ID_SEEK_HEAD -> {
                    if (payloadSize in 1L..262144L) {
                        val seekHeadBytes = reader.readAt(payloadPos, payloadSize.toInt())
                        val foundRelPos = findChaptersOffsetInSeekHead(seekHeadBytes)
                        if (foundRelPos != null && foundRelPos >= 0L) {
                            chaptersOffset = segmentDataOffset + foundRelPos
                            break
                        }
                    }
                }
            }
            if (payloadSize <= 0L) break
            scanPos = payloadPos + payloadSize
        }

        if (chaptersOffset < 0L || chaptersOffset >= totalLen) return emptyList()

        // 3. Read Chapters element payload
        val chapHdr = reader.readAt(chaptersOffset, 16)
        val chapId = readVint(chapHdr, 0, keepMarkerBit = true) ?: return emptyList()
        if (chapId.value != ID_CHAPTERS) return emptyList()
        val chapSize = readVint(chapHdr, chapId.byteCount, keepMarkerBit = false) ?: return emptyList()
        val chapPayloadPos = chaptersOffset + chapId.byteCount + chapSize.byteCount
        val safeLen = minOf(chapSize.value, MAX_CHAPTERS_SECTION_BYTES, totalLen - chapPayloadPos).toInt()
        if (safeLen <= 0) return emptyList()

        val chapBytes = reader.readAt(chapPayloadPos, safeLen)
        val rawChapters = parseChaptersPayload(chapBytes)
        if (rawChapters.isEmpty()) return emptyList()

        // 4. Sort and fill missing endMs from next chapter start or durationHintMs
        val sorted = rawChapters.sortedBy { it.startMs }
        return sorted.mapIndexed { idx, ch ->
            val resolvedEnd = when {
                ch.endMs > ch.startMs -> ch.endMs
                idx + 1 < sorted.size -> sorted[idx + 1].startMs
                durationHintMs > ch.startMs -> durationHintMs
                else -> ch.startMs + 60_000L
            }
            ch.copy(
                id = "mkv_ch_$idx",
                endMs = resolvedEnd,
                type = classifyChapterType(ch.title, ch.startMs, resolvedEnd)
            )
        }
    }

    private fun findChaptersOffsetInSeekHead(bytes: ByteArray): Long? {
        var pos = 0
        while (pos < bytes.size) {
            val id = readVint(bytes, pos, keepMarkerBit = true) ?: break
            val sz = readVint(bytes, pos + id.byteCount, keepMarkerBit = false) ?: break
            val payloadStart = pos + id.byteCount + sz.byteCount
            val payloadEnd = minOf(bytes.size, payloadStart + sz.value.toInt())
            if (id.value == ID_SEEK) {
                var innerPos = payloadStart
                var targetId = -1L
                var targetPos = -1L
                while (innerPos < payloadEnd) {
                    val subId = readVint(bytes, innerPos, keepMarkerBit = true) ?: break
                    val subSz = readVint(bytes, innerPos + subId.byteCount, keepMarkerBit = false) ?: break
                    val subStart = innerPos + subId.byteCount + subSz.byteCount
                    val subLen = subSz.value.toInt().coerceAtMost(payloadEnd - subStart)
                    when (subId.value) {
                        ID_SEEK_ID -> targetId = readUnsignedInt(bytes, subStart, subLen)
                        ID_SEEK_POSITION -> targetPos = readUnsignedInt(bytes, subStart, subLen)
                    }
                    innerPos = subStart + subLen
                }
                if (targetId == ID_CHAPTERS && targetPos >= 0L) {
                    return targetPos
                }
            }
            pos = payloadEnd
        }
        return null
    }

    private fun parseChaptersPayload(bytes: ByteArray): List<MediaChapter> {
        val chapters = mutableListOf<MediaChapter>()
        var pos = 0
        while (pos < bytes.size) {
            val id = readVint(bytes, pos, keepMarkerBit = true) ?: break
            val sz = readVint(bytes, pos + id.byteCount, keepMarkerBit = false) ?: break
            val payloadStart = pos + id.byteCount + sz.byteCount
            val payloadEnd = minOf(bytes.size, payloadStart + sz.value.toInt())
            if (id.value == ID_EDITION_ENTRY) {
                parseEditionEntry(bytes, payloadStart, payloadEnd, chapters)
                if (chapters.isNotEmpty()) break // use primary EditionEntry
            }
            pos = payloadEnd
        }
        return chapters
    }

    private fun parseEditionEntry(
        bytes: ByteArray,
        start: Int,
        end: Int,
        out: MutableList<MediaChapter>
    ) {
        var pos = start
        while (pos < end) {
            val id = readVint(bytes, pos, keepMarkerBit = true) ?: break
            val sz = readVint(bytes, pos + id.byteCount, keepMarkerBit = false) ?: break
            val payloadStart = pos + id.byteCount + sz.byteCount
            val payloadEnd = minOf(end, payloadStart + sz.value.toInt())
            if (id.value == ID_CHAPTER_ATOM) {
                parseChapterAtom(bytes, payloadStart, payloadEnd)?.let { out.add(it) }
            }
            pos = payloadEnd
        }
    }

    private fun parseChapterAtom(bytes: ByteArray, start: Int, end: Int): MediaChapter? {
        var pos = start
        var timeStartNs = -1L
        var timeEndNs = -1L
        var title = ""

        while (pos < end) {
            val id = readVint(bytes, pos, keepMarkerBit = true) ?: break
            val sz = readVint(bytes, pos + id.byteCount, keepMarkerBit = false) ?: break
            val payloadStart = pos + id.byteCount + sz.byteCount
            val payloadEnd = minOf(end, payloadStart + sz.value.toInt())
            val len = payloadEnd - payloadStart

            when (id.value) {
                ID_CHAPTER_TIME_START -> timeStartNs = readUnsignedInt(bytes, payloadStart, len)
                ID_CHAPTER_TIME_END -> timeEndNs = readUnsignedInt(bytes, payloadStart, len)
                ID_CHAPTER_DISPLAY -> {
                    val found = parseChapterDisplayTitle(bytes, payloadStart, payloadEnd)
                    if (found.isNotBlank() && title.isBlank()) title = found
                }
            }
            pos = payloadEnd
        }

        if (timeStartNs < 0L) return null
        val startMs = timeStartNs / 1_000_000L
        val endMs = if (timeEndNs > timeStartNs) timeEndNs / 1_000_000L else 0L
        return MediaChapter(
            title = title.ifBlank { "Chapter" },
            startMs = startMs,
            endMs = endMs,
            source = "MKV"
        )
    }

    private fun parseChapterDisplayTitle(bytes: ByteArray, start: Int, end: Int): String {
        var pos = start
        while (pos < end) {
            val id = readVint(bytes, pos, keepMarkerBit = true) ?: break
            val sz = readVint(bytes, pos + id.byteCount, keepMarkerBit = false) ?: break
            val payloadStart = pos + id.byteCount + sz.byteCount
            val payloadEnd = minOf(end, payloadStart + sz.value.toInt())
            if (id.value == ID_CHAP_STRING && payloadEnd > payloadStart) {
                return String(bytes, payloadStart, payloadEnd - payloadStart, Charsets.UTF_8).trim()
            }
            pos = payloadEnd
        }
        return ""
    }

    fun classifyChapterType(title: String, startMs: Long, endMs: Long): ChapterType {
        val norm = title.trim().lowercase()
        val durSec = ((endMs - startMs) / 1000L).coerceAtLeast(0L)
        return when {
            Regex("""\b(op|opening|intro|op\s*\d+|opening\s+theme|main\s+title)\b""").containsMatchIn(norm) ->
                ChapterType.OPENING
            Regex("""\b(ed|ending|outro|credits|ed\s*\d+|ending\s+theme|end\s+credits)\b""").containsMatchIn(norm) ->
                ChapterType.ENDING
            Regex("""\b(recap|previously|summary|prologue)\b""").containsMatchIn(norm) ->
                ChapterType.RECAP
            Regex("""\b(preview|next\s+episode|next\s+time|teaser)\b""").containsMatchIn(norm) ->
                ChapterType.PREVIEW
            // Heuristic: 75..110s chapter near the beginning often marks OP if named "Theme"
            norm.contains("theme") && startMs < 5 * 60_000L && durSec in 65..120 ->
                ChapterType.OPENING
            else -> ChapterType.CHAPTER
        }
    }

    suspend fun extractChaptersFromSource(
        context: Context,
        sourceUrl: String,
        headers: Map<String, String> = emptyMap(),
        durationHintMs: Long = 0L
    ): List<MediaChapter> = withContext(Dispatchers.IO) {
        if (sourceUrl.isBlank() || sourceUrl.startsWith("kurovault://")) return@withContext emptyList()
        runCatching {
            when {
                sourceUrl.startsWith("file://") -> {
                    val path = Uri.parse(sourceUrl).path ?: return@runCatching emptyList()
                    val file = File(path)
                    if (!file.exists()) return@runCatching emptyList()
                    FileChannelReader(RandomAccessFile(file, "r")).use { reader ->
                        parseChapters(reader, durationHintMs)
                    }
                }
                sourceUrl.startsWith("content://") -> {
                    val uri = Uri.parse(sourceUrl)
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        val fis = java.io.FileInputStream(pfd.fileDescriptor)
                        val channel = fis.channel
                        val reader = object : RandomAccessByteReader {
                            override val length: Long = channel.size()
                            override fun readAt(offset: Long, count: Int): ByteArray {
                                if (offset < 0L || offset >= length || count <= 0) return ByteArray(0)
                                val toRead = minOf(count.toLong(), length - offset).toInt()
                                val bb = java.nio.ByteBuffer.allocate(toRead)
                                channel.read(bb, offset)
                                bb.flip()
                                val arr = ByteArray(bb.remaining())
                                bb.get(arr)
                                return arr
                            }
                            override fun close() {
                                runCatching { fis.close() }
                            }
                        }
                        reader.use { parseChapters(it, durationHintMs) }
                    }.orEmpty()
                }
                sourceUrl.startsWith("http://") || sourceUrl.startsWith("https://") -> {
                    HttpRangeReader(sourceUrl, headers).use { reader ->
                        parseChapters(reader, durationHintMs)
                    }
                }
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
    }

    fun serializeChapters(chapters: List<MediaChapter>): String =
        chapters.joinToString("\n") { ch ->
            val safeTitle = ch.title.replace("|", " ").replace("\n", " ")
            "${ch.startMs}|${ch.endMs}|${ch.type.name}|${ch.source}|$safeTitle"
        }

    fun deserializeChapters(raw: String): List<MediaChapter> {
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapIndexedNotNull { idx, line ->
                val parts = line.split("|", limit = 5)
                if (parts.size < 5) return@mapIndexedNotNull null
                val start = parts[0].toLongOrNull() ?: return@mapIndexedNotNull null
                val end = parts[1].toLongOrNull() ?: return@mapIndexedNotNull null
                MediaChapter(
                    id = "cached_ch_$idx",
                    startMs = start,
                    endMs = end,
                    type = ChapterType.fromRaw(parts[2]),
                    source = parts[3].ifBlank { "MKV" },
                    title = parts[4]
                )
            }
            .toList()
    }
}
