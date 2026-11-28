package app.lainwords.core

import kotlinx.serialization.Serializable

/** How the video moves between lines (all of it can be changed in the settings). */
@Serializable
data class PlayRules(
    /** Jump over long stretches without lines ("пропуск пустоты"). */
    val skipGaps: Boolean = true,
    /** Only stretches at least this long are jumped over. */
    val minGapMs: Long = 4000,
    /** The video starts this much before a line (the jump lands here). */
    val leadMs: Long = 1000,
    /** How long a line is listened to after it is probably said (the text file has no end times). */
    val tailMs: Long = 700,
)

object Timing {
    /** About how long saying [text] takes: the files only know when a line starts. */
    fun speechMs(text: String): Long {
        val letters = text.count { it.isLetterOrDigit() }
        return (600L + letters * 65L).coerceIn(1200L, 7000L)
    }

    /** When the line [i] of [lines] has surely been said: its estimated end, at the latest just before the next one. */
    fun endOf(lines: List<Line>, i: Int, rules: PlayRules): Long {
        val line = lines[i]
        val spoken = line.startMs + speechMs(line.text) + rules.tailMs
        val next = lines.getOrNull(i + 1)?.startMs ?: return spoken
        return minOf(spoken, maxOf(next - 120, line.startMs + 400))
    }

    /** Where the video starts for a line. */
    fun leadIn(startMs: Long, rules: PlayRules): Long = (startMs - rules.leadMs).coerceAtLeast(0)

    /**
     * Moving on to a line that starts at [nextStart] while the video is at [pos]: where to jump, or
     * null to keep playing from here (the gap is short, or skipping is off).
     */
    fun approach(nextStart: Long, pos: Long, rules: PlayRules): Long? {
        val target = leadIn(nextStart, rules)
        if (pos > nextStart) return target // already past it (or went back): to its start
        if (pos >= target) return null // in the second before it: just go on
        if (rules.skipGaps && target - pos >= rules.minGapMs) return target
        return null
    }

    /**
     * Playing without stops: where to jump to leave a long silence behind, or null. The silence
     * starts when the current line has probably been said and lasts until a second before the next.
     */
    fun skipTarget(lines: List<Line>, pos: Long, rules: PlayRules): Long? {
        if (!rules.skipGaps || lines.isEmpty()) return null
        val i = lines.indexOfLast { it.startMs <= pos }
        val next = lines.getOrNull(i + 1) ?: return null
        val target = leadIn(next.startMs, rules)
        val silentFrom = if (i < 0) 0L else lines[i].startMs + speechMs(lines[i].text) + rules.tailMs
        if (pos < silentFrom) return null
        if (target - silentFrom < rules.minGapMs) return null
        if (target - pos < 500) return null
        return target
    }

    /** The line being said at [pos] (the last one that has started), or -1 before the first one. */
    fun indexAt(lines: List<Line>, pos: Long): Int = lines.indexOfLast { it.startMs <= pos + 120 }
}
