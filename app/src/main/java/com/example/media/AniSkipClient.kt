package com.example.media

import com.example.data.model.ChapterType
import com.example.data.model.MediaChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Lightweight zero-dependency client for the public AniSkip v2 API to discover community-verified
 * Opening (OP), Ending (ED), and Recap intervals when a file has no embedded MKV chapters.
 */
object AniSkipClient {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val FOUND_TRUE_REGEX = Regex("\"found\"\\s*:\\s*true", RegexOption.IGNORE_CASE)
    private val INTERVAL_ENTRY_REGEX = Regex(
        "\"interval\"\\s*:\\s*\\{[^}]*?\"startTime\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)[^}]*?\"endTime\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)[^}]*?\\}[\\s\\S]*?\"skipType\"\\s*:\\s*\"([^\"]+)\"",
        RegexOption.IGNORE_CASE
    )

    suspend fun fetchSkipChapters(
        malId: Int,
        episodeNumber: Int,
        episodeLengthSec: Int = 0
    ): List<MediaChapter> = withContext(Dispatchers.IO) {
        if (malId <= 0 || episodeNumber <= 0) return@withContext emptyList()
        val url = "https://api.aniskip.com/v2/skip-times/$malId/$episodeNumber" +
            "?types[]=op&types[]=ed&types[]=recap&types[]=mixed-op&types[]=mixed-ed" +
            "&episodeLength=${episodeLengthSec.coerceAtLeast(0)}"
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val body = resp.body?.string().orEmpty()
                parseAniSkipJson(body)
            }
        }.getOrDefault(emptyList())
    }

    fun parseAniSkipJson(jsonStr: String): List<MediaChapter> {
        if (jsonStr.isBlank()) return emptyList()
        if (!FOUND_TRUE_REGEX.containsMatchIn(jsonStr)) return emptyList()
        val list = mutableListOf<MediaChapter>()
        INTERVAL_ENTRY_REGEX.findAll(jsonStr).forEachIndexed { idx, match ->
            val startSec = match.groupValues[1].toDoubleOrNull() ?: return@forEachIndexed
            val endSec = match.groupValues[2].toDoubleOrNull() ?: return@forEachIndexed
            if (startSec < 0.0 || endSec <= startSec) return@forEachIndexed
            val skipType = match.groupValues[3]
            val type = when (skipType.lowercase()) {
                "op", "mixed-op" -> ChapterType.OPENING
                "ed", "mixed-ed" -> ChapterType.ENDING
                "recap" -> ChapterType.RECAP
                else -> ChapterType.CHAPTER
            }
            list.add(
                MediaChapter(
                    id = "aniskip_${skipType}_$idx",
                    title = type.label,
                    startMs = (startSec * 1000.0).toLong(),
                    endMs = (endSec * 1000.0).toLong(),
                    type = type,
                    source = "ANISKIP"
                )
            )
        }
        return list.sortedBy { it.startMs }
    }
}
