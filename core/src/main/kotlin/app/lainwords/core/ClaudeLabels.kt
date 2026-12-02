package app.lainwords.core

/** Which of Claude's lines to go through. */
enum class ClaudeFocus(val title: String, val hint: String) {
    UNSURE("Спорные", "Claude не уверен, кто говорит"),
    FRAMES("По кадрам", "Claude определил по кадру из видео — проверить"),
}

/** One line as Claude marked it: the episode, the second it starts, who says it. */
data class ClaudeLabel(
    val episode: Int,
    val second: Int,
    val unsure: Boolean,
    val byFrame: Boolean,
    val speaker: String,
    val raw: String,
    val text: String,
) {
    fun matches(f: ClaudeFocus): Boolean = when (f) {
        ClaudeFocus.UNSURE -> unsure
        ClaudeFocus.FRAMES -> byFrame
    }
}

/**
 * Claude's marking of every episode (assets/claude_labels.tsv): who says each line, and whether
 * it is a guess or was checked on a frame of the video. It is matched to the episode's lines by
 * the second they start and their text.
 */
object ClaudeLabels {
    fun parse(tsv: String): List<ClaudeLabel> = tsv.lineSequence().mapNotNull { row ->
        val p = row.split('\t')
        if (p.size < 7) return@mapNotNull null
        ClaudeLabel(
            episode = p[0].toIntOrNull() ?: return@mapNotNull null,
            second = p[1].toIntOrNull() ?: return@mapNotNull null,
            unsure = p[2] == "1",
            byFrame = p[3] == "1",
            speaker = p[4],
            raw = p[5],
            text = p[6].trim(),
        )
    }.toList()

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** The label of each line of [session] (by line id), from [labels] of that episode. */
    fun match(session: Session, labels: List<ClaudeLabel>): Map<Int, ClaudeLabel> {
        val mine = labels.filter { it.episode == session.episode }
        val free = mine.toMutableList()
        val out = HashMap<Int, ClaudeLabel>()
        for (line in session.lines) {
            val sec = (line.sourceStartMs / 1000).toInt()
            val t = norm(line.sourceText)
            val hit = free.firstOrNull { it.second == sec && norm(it.text) == t }
                ?: free.firstOrNull { kotlin.math.abs(it.second - sec) <= 1 && norm(it.text) == t }
                ?: continue
            free.remove(hit)
            out[line.id] = hit
        }
        return out
    }

    /** Claude's guesses put on the lines (as hints) and the ids of the lines to go through for [focus]. */
    fun apply(session: Session, labels: List<ClaudeLabel>, focus: ClaudeFocus): Pair<Session, Set<Int>> {
        val m = match(session, labels)
        var s = session
        for ((id, l) in m) if (s.line(id)?.suggested != l.speaker) s = s.suggest(id, l.speaker)
        val ids = m.filterValues { it.matches(focus) }.keys
        return s to ids
    }

    fun count(labels: List<ClaudeLabel>, episode: Int, focus: ClaudeFocus): Int =
        labels.count { it.episode == episode && it.matches(focus) }
}
