package com.example.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AniListMediaMetadata(
    val anilistId: Int,
    val title: String,
    val coverUrl: String,
    val bannerUrl: String,
    val synopsis: String,
    val genres: List<String>,
    val episodes: Int,
    val averageScore: Int,
    val malId: Int = 0
)

/**
 * Live GraphQL client for AniList (https://graphql.anilist.co — zero API key required).
 * Automatically fetches cover art, widescreen banners, synopsis, genres, and MAL ID for AniSkip.
 */
class AniListApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val htmlStripRegex = Regex("""<[^>]+>""")

    suspend fun searchAnime(query: String): AniListMediaMetadata? = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) return@withContext null

        val graphQl = """
            query (${'$'}search: String) {
              Media(search: ${'$'}search, type: ANIME, sort: SEARCH_MATCH) {
                id
                idMal
                title { english romaji native }
                coverImage { extraLarge large }
                bannerImage
                description(asHtml: false)
                genres
                episodes
                averageScore
              }
            }
        """.trimIndent()

        val payload = JSONObject().apply {
            put("query", graphQl)
            put("variables", JSONObject().put("search", cleanQuery))
        }

        val request = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("Accept", "application/json")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body?.string() ?: return@withContext null
                val media = JSONObject(body)
                    .optJSONObject("data")
                    ?.optJSONObject("Media") ?: return@withContext null

                val titleObj = media.optJSONObject("title")
                val resolvedTitle = listOf(
                    titleObj?.optString("english"),
                    titleObj?.optString("romaji"),
                    titleObj?.optString("native")
                ).firstOrNull { !it.isNullOrBlank() && it != "null" } ?: cleanQuery

                val coverObj = media.optJSONObject("coverImage")
                val coverUrl = listOf(
                    coverObj?.optString("extraLarge"),
                    coverObj?.optString("large")
                ).firstOrNull { !it.isNullOrBlank() && it != "null" }.orEmpty()

                val bannerUrl = media.optString("bannerImage")
                    .takeUnless { it.isNullOrBlank() || it == "null" }.orEmpty()

                val rawDesc = media.optString("description")
                    .takeUnless { it.isNullOrBlank() || it == "null" }.orEmpty()
                val cleanDesc = rawDesc
                    .replace(htmlStripRegex, "")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                    .take(1800)

                val genresArr = media.optJSONArray("genres")
                val genres = buildList {
                    if (genresArr != null) {
                        for (i in 0 until minOf(genresArr.length(), 10)) {
                            val g = genresArr.optString(i)
                            if (g.isNotBlank()) add(g)
                        }
                    }
                }

                AniListMediaMetadata(
                    anilistId = media.optInt("id", 0),
                    title = resolvedTitle.take(190),
                    coverUrl = coverUrl.take(1000),
                    bannerUrl = bannerUrl.take(1000),
                    synopsis = cleanDesc,
                    genres = genres,
                    episodes = media.optInt("episodes", 0),
                    averageScore = media.optInt("averageScore", 0),
                    malId = media.optInt("idMal", 0)
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}
