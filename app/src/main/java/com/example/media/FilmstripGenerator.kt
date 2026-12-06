package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Asynchronous video scrub filmstrip thumbnail extractor using [MediaMetadataRetriever].
 *
 * Quantizes requests into 2-second buckets and caches up to 24 low-res (240x135) thumbnails
 * in an [LruCache] so scrubbing across the timeline stays fluid at 120fps.
 */
class FilmstripGenerator(private val context: Context) {

    private val cache = object : LruCache<String, ImageBitmap>(24) {}
    private val mutex = Mutex()
    private var currentSource: String = ""
    private var retriever: MediaMetadataRetriever? = null

    private fun bucketKey(sourceUrl: String, positionMs: Long): String {
        val bucketSec = (positionMs / 2000L) * 2L
        return "${sourceUrl.hashCode()}_$bucketSec"
    }

    fun getCachedFrame(sourceUrl: String, positionMs: Long): ImageBitmap? {
        if (sourceUrl.isBlank()) return null
        return cache.get(bucketKey(sourceUrl, positionMs))
    }

    suspend fun extractFrame(
        sourceUrl: String,
        positionMs: Long,
        headers: Map<String, String> = emptyMap()
    ): ImageBitmap? = withContext(Dispatchers.IO) {
        if (sourceUrl.isBlank() || sourceUrl.startsWith("kurovault://")) return@withContext null
        val key = bucketKey(sourceUrl, positionMs)
        cache.get(key)?.let { return@withContext it }

        mutex.withLock {
            cache.get(key)?.let { return@withLock it }
            runCatching {
                if (currentSource != sourceUrl || retriever == null) {
                    releaseLocked()
                    val r = MediaMetadataRetriever()
                    when {
                        sourceUrl.startsWith("content://") -> {
                            r.setDataSource(context, Uri.parse(sourceUrl))
                        }
                        sourceUrl.startsWith("file://") -> {
                            val path = Uri.parse(sourceUrl).path ?: return@runCatching null
                            r.setDataSource(path)
                        }
                        sourceUrl.startsWith("http://") || sourceUrl.startsWith("https://") -> {
                            r.setDataSource(sourceUrl, headers)
                        }
                        else -> return@runCatching null
                    }
                    retriever = r
                    currentSource = sourceUrl
                }
                val r = retriever ?: return@runCatching null
                val timeUs = (positionMs.coerceAtLeast(0L)) * 1000L
                val rawBmp = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                    r.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        240,
                        135
                    )
                } else {
                    r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { full ->
                        val scaled = Bitmap.createScaledBitmap(full, 240, 135, true)
                        if (scaled != full) full.recycle()
                        scaled
                    }
                } ?: return@runCatching null

                val img = rawBmp.asImageBitmap()
                cache.put(key, img)
                img
            }.getOrNull()
        }
    }

    private fun releaseLocked() {
        runCatching { retriever?.release() }
        retriever = null
        currentSource = ""
    }

    fun release() {
        releaseLocked()
        cache.evictAll()
    }
}
