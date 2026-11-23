package com.lycoslane.puremusic.core.lyrics

data class LyricLine(
    val timeMs: Long,
    val text: String
)

object LrcParser {

    private val timestampRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parseLrc(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val parsed = ArrayList<LyricLine>()
        for (rawLine in raw.lineSequence()) {
            val trimmedLine = rawLine.trim()
            if (trimmedLine.isEmpty()) continue
            val matches = timestampRegex.findAll(trimmedLine).toList()
            if (matches.isEmpty()) continue
            val text = timestampRegex.replace(trimmedLine, "").trim()
            if (text.isEmpty()) continue
            for (match in matches) {
                val min = match.groupValues[1].toLongOrNull() ?: continue
                val sec = match.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = match.groupValues[3]
                val fracMs = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val timeMs = (min * 60_000L) + (sec * 1000L) + fracMs
                parsed.add(LyricLine(timeMs = timeMs, text = text))
            }
        }
        return parsed.sortedBy { it.timeMs }
    }

    fun stripTimestampsToPlainText(raw: String): String {
        if (raw.isBlank()) return ""
        val lines = parseLrc(raw)
        if (lines.isNotEmpty()) {
            return lines.joinToString("\n") { it.text }
        }
        return raw.lineSequence()
            .map { timestampRegex.replace(it, "").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    /**
     * Returns the index of the active lyric line for [positionMs] adjusted by [offsetMs],
     * or -1 if before the first timestamp.
     */
    fun activeLineIndex(lines: List<LyricLine>, positionMs: Long, offsetMs: Long = 0L): Int {
        if (lines.isEmpty()) return -1
        val effectivePos = (positionMs + offsetMs).coerceAtLeast(0L)
        var lo = 0
        var hi = lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= effectivePos) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    fun formatLrcTimestamp(timeMs: Long): String {
        val clamped = timeMs.coerceAtLeast(0L)
        val totalSeconds = clamped / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        val centis = (clamped % 1000L) / 10L
        return "[%02d:%02d.%02d]".format(minutes, seconds, centis)
    }

    /**
     * Formats lyrics as standard .lrc text for disk export.
     * Any user timing nudge [offsetMs] is baked cleanly into the exported timestamps
     * (`line.timeMs - offsetMs`) so external players render in sync automatically.
     */
    fun formatLrcForExport(syncedLrc: String, plainText: String, offsetMs: Long = 0L): String {
        val lines = parseLrc(syncedLrc)
        if (lines.isNotEmpty()) {
            return lines.joinToString("\n") { line ->
                val adjusted = (line.timeMs - offsetMs).coerceAtLeast(0L)
                "${formatLrcTimestamp(adjusted)}${line.text}"
            }
        }
        return plainText.trim()
    }
}
