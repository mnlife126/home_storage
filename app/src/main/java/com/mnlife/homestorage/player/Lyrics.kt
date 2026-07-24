package com.mnlife.homestorage.player

/** A single timed lyric line parsed from an LRC file. */
data class LyricLine(val timeMs: Long, val text: String)

/**
 * Minimal parser for the LRC lyrics format. Supports multiple time tags per line
 * (e.g. `[00:12.00][00:47.30]text`), two- or three-digit fractional seconds, and ignores ID tags
 * such as `[ti:...]`, `[ar:...]` or `[offset:...]` (the offset is applied to every timestamp).
 *
 * Kept free of Android dependencies so it can be unit-tested on the JVM.
 */
object Lrc {

    // [mm:ss.xx] or [mm:ss] time tag.
    private val TIME_TAG = Regex("""\[(\d{1,2}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    // [tag:value] id tag (offset is the only one we act on).
    private val ID_TAG = Regex("""\[([a-zA-Z]+):(.*)]""")

    /**
     * Parse [content] into lyric lines sorted by time. Returns an empty list when the text has no
     * recognizable time tags (e.g. plain text lyrics), letting callers fall back to a static view.
     */
    fun parse(content: String): List<LyricLine> {
        var offsetMs = 0L
        val out = mutableListOf<LyricLine>()
        for (rawLine in content.lineSequence()) {
            // Pick up an [offset:±ms] id tag if present on a non-timed line.
            val idMatch = ID_TAG.matchEntire(rawLine.trim())
            if (idMatch != null && !TIME_TAG.containsMatchIn(rawLine)) {
                if (idMatch.groupValues[1].equals("offset", ignoreCase = true)) {
                    offsetMs = idMatch.groupValues[2].trim().toLongOrNull() ?: 0L
                }
                continue
            }
            val tags = TIME_TAG.findAll(rawLine).toList()
            if (tags.isEmpty()) continue
            val text = rawLine.replace(TIME_TAG, "").trim()
            for (tag in tags) {
                out += LyricLine(timeMs = tagToMillis(tag) - offsetMs, text = text)
            }
        }
        return out.sortedBy { it.timeMs }
    }

    private fun tagToMillis(match: MatchResult): Long {
        val minutes = match.groupValues[1].toLong()
        val seconds = match.groupValues[2].toLong()
        val fracRaw = match.groupValues[3]
        val fractionMs = when (fracRaw.length) {
            0 -> 0L
            1 -> fracRaw.toLong() * 100
            2 -> fracRaw.toLong() * 10
            else -> fracRaw.take(3).toLong()
        }
        return (minutes * 60 + seconds) * 1000 + fractionMs
    }

    /**
     * Index of the active lyric line for [positionMs] within [lines] (assumed sorted by time), or
     * -1 when playback is before the first line. Used to highlight/scroll the current line.
     */
    fun indexAt(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.size - 1
        var result = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (lines[mid].timeMs <= positionMs) {
                result = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return result
    }
}
