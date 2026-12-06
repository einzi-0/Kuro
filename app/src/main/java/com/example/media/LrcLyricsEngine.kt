package com.example.media

import com.example.data.model.LrcLine
import com.example.data.model.LrcWord

/**
 * Parses standard and enhanced `.lrc` synchronized lyrics files:
 * - Standard: `[01:23.45]Line text` or `[01:23.456]Line text`
 * - Multi-timestamp chorus reuse: `[00:32.10][01:45.20]Chorus lyric`
 * - Enhanced word-level karaoke: `[00:12.00]<00:12.00>Kuro <00:12.40>Mint <00:12.85>Obsidian`
 */
object LrcLyricsEngine {

    private val lineTagRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val wordTagRegex = Regex("""<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>([^<]*)""")

    fun parse(rawContent: String): List<LrcLine> {
        if (rawContent.isBlank()) return emptyList()
        val rawEntries = mutableListOf<Pair<Long, String>>()

        rawContent.replace("\r\n", "\n").replace("\r", "\n").lineSequence().forEach { line ->
            val matches = lineTagRegex.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val body = line.replace(lineTagRegex, "").trim()
            if (body.isEmpty()) return@forEach
            matches.forEach { m ->
                val ms = toMillis(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                rawEntries.add(ms to body)
            }
        }

        if (rawEntries.isEmpty()) return emptyList()
        rawEntries.sortBy { it.first }

        return rawEntries.mapIndexed { idx, (startMs, rawBody) ->
            val endMs = if (idx + 1 < rawEntries.size) {
                rawEntries[idx + 1].first.coerceAtLeast(startMs + 500L)
            } else {
                startMs + 5000L
            }
            val wordMatches = wordTagRegex.findAll(rawBody).toList()
            val words = if (wordMatches.isNotEmpty()) {
                wordMatches.mapIndexed { wIdx, wm ->
                    val wStart = toMillis(wm.groupValues[1], wm.groupValues[2], wm.groupValues[3])
                    val wEnd = if (wIdx + 1 < wordMatches.size) {
                        val next = wordMatches[wIdx + 1]
                        toMillis(next.groupValues[1], next.groupValues[2], next.groupValues[3])
                    } else {
                        endMs
                    }
                    LrcWord(
                        startMs = wStart,
                        endMs = wEnd.coerceAtLeast(wStart + 100L),
                        text = wm.groupValues[4]
                    )
                }
            } else {
                emptyList()
            }
            val cleanText = if (words.isNotEmpty()) {
                words.joinToString("") { it.text }.trim()
            } else {
                rawBody.replace(wordTagRegex, "$4").trim()
            }
            LrcLine(
                startMs = startMs,
                endMs = endMs,
                text = cleanText,
                words = words
            )
        }
    }

    fun activeLineIndexAt(lines: List<LrcLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].startMs <= positionMs) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    private fun toMillis(minStr: String, secStr: String, fracStr: String): Long {
        val m = minStr.toLongOrNull() ?: 0L
        val s = secStr.toLongOrNull() ?: 0L
        val ms = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
        return (m * 60L + s) * 1000L + ms
    }
}
