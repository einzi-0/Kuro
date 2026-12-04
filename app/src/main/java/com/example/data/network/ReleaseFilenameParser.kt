package com.example.data.network

import android.net.Uri
import java.net.URLDecoder

data class ParsedReleaseInfo(
    val cleanTitle: String,
    val episodeNumber: Int,
    val releaseGroup: String,
    val resolution: String,
    val rawFilename: String,
    val isAudio: Boolean
)

/**
 * Parses common anime & cinema filenames (SubsPlease, Nyaa, Erai-raws, Ember, Judas)
 * as well as magnet:?dn=... display names into structured metadata for AniList lookup.
 */
object ReleaseFilenameParser {

    private val groupRegex = Regex("""^\[([^\]]+)]""")
    private val resolutionRegex = Regex("""(2160p|4K|1080p|720p|480p)""", RegexOption.IGNORE_CASE)
    private val episodeDashRegex = Regex("""\s-\s(\d{1,4})(?:v\d)?(?:\s|$|\(|\[)""")
    private val episodeTagRegex = Regex("""(?i)(?:S\d{1,2}E|EP\.?|Episode\s*)(\d{1,4})""")
    private val bracketBlockRegex = Regex("""\[[^\]]*]""")
    private val parenBlockRegex = Regex("""\([^)]*\)""")
    private val extensionRegex = Regex("""\.[a-zA-Z0-9]{2,5}$""")
    private val audioExtensions = setOf("mp3", "flac", "wav", "ogg", "opus", "m4a", "aac")

    fun parse(inputUrlOrName: String): ParsedReleaseInfo {
        val extractedName = extractName(inputUrlOrName)
        val ext = extractedName.substringAfterLast('.', "").lowercase()
        val isAudio = ext in audioExtensions

        val group = groupRegex.find(extractedName)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val resolution = resolutionRegex.find(extractedName)?.groupValues?.getOrNull(1)?.uppercase().orEmpty()
            .replace("P", "p")

        val noExt = extractedName.replace(extensionRegex, "")
        val episodeNumber = episodeDashRegex.find(noExt)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: episodeTagRegex.find(noExt)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: 0

        var title = noExt
            .replace(groupRegex, "")
            .replace(bracketBlockRegex, " ")
            .replace(parenBlockRegex, " ")
            .replace(resolutionRegex, " ")

        val dashIndex = title.indexOf(" - ")
        if (dashIndex > 2) {
            title = title.substring(0, dashIndex)
        }
        title = title
            .replace(episodeTagRegex, " ")
            .replace('_', ' ')
            .replace('.', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { extractedName.ifBlank { "Untitled Media" } }

        return ParsedReleaseInfo(
            cleanTitle = title.take(180),
            episodeNumber = episodeNumber.coerceIn(0, 9999),
            releaseGroup = group.take(80),
            resolution = resolution.take(40),
            rawFilename = extractedName.take(280),
            isAudio = isAudio
        )
    }

    private fun extractName(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("magnet:", ignoreCase = true)) {
            val dnParam = Regex("""[?&]dn=([^&]+)""").find(trimmed)?.groupValues?.getOrNull(1)
            if (!dnParam.isNullOrBlank()) {
                return try {
                    URLDecoder.decode(dnParam, "UTF-8")
                } catch (_: Exception) {
                    dnParam
                }
            }
            return "P2P Magnet Stream"
        }
        return try {
            val uri = Uri.parse(trimmed)
            val seg = uri.lastPathSegment
            if (!seg.isNullOrBlank()) {
                URLDecoder.decode(seg, "UTF-8")
            } else {
                trimmed
            }
        } catch (_: Exception) {
            trimmed.substringAfterLast('/')
        }
    }
}
