package app.lainwords.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The work on one episode: its lines with everything changed so far and the line being looked at.
 * Immutable: every change gives a new session (that is what makes undo simple).
 */
@Serializable
data class Session(
    val version: Int = 1,
    val episode: Int,
    /** The source text file's name ("SEL_07.txt") and full path. */
    val sourceName: String,
    val sourcePath: String = "",
    val lines: List<Line>,
    /** The id of the line being looked at. */
    val cursorId: Int = lines.firstOrNull()?.id ?: 0,
    val nextId: Int = (lines.maxOfOrNull { it.id } ?: 0) + 1,
    val updatedAt: Long = 0,
) {
    fun indexOf(id: Int): Int = lines.indexOfFirst { it.id == id }
    fun line(id: Int): Line? = lines.firstOrNull { it.id == id }

    private fun change(id: Int, f: (Line) -> Line): Session =
        copy(lines = lines.map { if (it.id == id) f(it) else it })

    /** [speaker] says the line: it counts as looked at. */
    fun assign(id: Int, speaker: String?): Session = change(id) { it.copy(speaker = speaker, reviewed = true) }

    fun markReviewed(id: Int, reviewed: Boolean = true): Session = change(id) { it.copy(reviewed = reviewed) }

    /** Claude's guess for the line (shown as a hint; [Line.speaker] stays as it is). */
    fun suggest(id: Int, name: String?): Session = change(id) { it.copy(suggested = name) }

    fun setText(id: Int, text: String): Session = change(id) { it.copy(text = text.replace('\n', ' ').trim()) }

    /** A new start time; the lines stay in the order of their times. */
    fun setStart(id: Int, ms: Long): Session {
        val changed = lines.map { if (it.id == id) it.copy(startMs = ms.coerceAtLeast(0)) else it }
        return copy(lines = changed.sortedBy { it.startMs })
    }

    fun select(id: Int): Session = if (line(id) == null) this else copy(cursorId = id)

    /** Removes a line; the cursor goes to the next one (or the one before when it was the last). */
    fun delete(id: Int): Session {
        val i = indexOf(id)
        if (i < 0) return this
        val rest = lines.filterNot { it.id == id }
        val cursor = if (cursorId == id) (rest.getOrNull(i) ?: rest.getOrNull(i - 1))?.id ?: 0 else cursorId
        return copy(lines = rest, cursorId = cursor)
    }

    /** A line that the text file missed, after [afterId] (or at the start), at [startMs]. */
    fun insert(afterId: Int?, startMs: Long, text: String, speaker: String? = null): Session {
        val line = Line(
            id = nextId, startMs = startMs.coerceAtLeast(0), tag = ADDED_TAG, text = text.trim(),
            speaker = speaker, reviewed = speaker != null, sourceStartMs = startMs, sourceText = "", added = true,
        )
        val i = if (afterId == null) -1 else indexOf(afterId)
        val list = lines.toMutableList().apply { add(i + 1, line) }
        return copy(lines = list.sortedBy { it.startMs }, nextId = nextId + 1, cursorId = line.id)
    }

    /**
     * Splits a line in two at [at] in its text (two people speaking in one subtitle). The second
     * part starts when the first one has probably been said, never after the next line.
     */
    fun split(id: Int, at: Int): Session {
        val i = indexOf(id)
        if (i < 0) return this
        val l = lines[i]
        val first = cleanPart(l.text.substring(0, at.coerceIn(0, l.text.length)))
        val second = cleanPart(l.text.substring(at.coerceIn(0, l.text.length)))
        if (first.isEmpty() || second.isEmpty()) return this
        val nextStart = lines.getOrNull(i + 1)?.startMs
        var start2 = l.startMs + Timing.speechMs(first)
        if (nextStart != null) start2 = minOf(start2, nextStart - 10)
        start2 = maxOf(start2, l.startMs + 10)
        val a = l.copy(text = first)
        val b = Line(
            id = nextId, startMs = start2, tag = l.tag, text = second, speaker = null, reviewed = false,
            sourceStartMs = start2, sourceText = "", added = true,
        )
        val list = lines.toMutableList().apply {
            set(i, a)
            add(i + 1, b)
        }
        return copy(lines = list.sortedBy { it.startMs }, nextId = nextId + 1)
    }

    companion object {
        const val ADDED_TAG = "добавлено"

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

        fun fromText(episode: Int, sourceName: String, sourcePath: String, content: String): Session =
            Session(
                episode = episode, sourceName = sourceName, sourcePath = sourcePath,
                lines = SubtitleFile.toLines(SubtitleFile.parse(content)),
            )

        fun toJson(s: Session): String = json.encodeToString(serializer(), s)
        fun fromJson(text: String): Session? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()

        /** Where a line with two speakers ("— Ты где? — Здесь.") splits: before the second dash. */
        fun splitPoint(text: String): Int? {
            val dash = Regex("""(?<=\S)\s+[—–-]\s+""")
            return dash.find(text, 1)?.range?.first?.takeIf { it > 0 }
        }

        private fun cleanPart(s: String): String = s.trim().removePrefix("—").removePrefix("–").trim()
    }
}

/** What the episode's lines look like from the review screen: which are looked at, which are left out. */
class Review(val session: Session, val skipSongs: Boolean, val skipSigns: Boolean, val focus: Set<Int>? = null) {
    fun kind(line: Line): LineKind = Kinds.of(line)

    /** Whether the line is gone through while watching (songs and perhaps signs are left out). */
    fun visible(line: Line): Boolean = when (kind(line)) {
        LineKind.SONG -> !skipSongs
        LineKind.SIGN -> !skipSigns
        LineKind.SPEECH -> true
    }

    val lines: List<Line> = session.lines.filter { (focus == null || it.id in focus || it.added) && (focus != null || visible(it)) }
    val done: Int = lines.count { it.reviewed }
    val total: Int = lines.size
    val lainLines: Int = session.lines.count { Cast.isLain(it.speaker) }

    /** The first line not looked at yet, from [fromId] on (wrapping around); null when all are done. */
    fun nextUnreviewed(fromId: Int? = null): Line? {
        if (lines.isEmpty()) return null
        val start = fromId?.let { id -> lines.indexOfFirst { it.id == id } }?.takeIf { it >= 0 } ?: 0
        for (k in lines.indices) {
            val l = lines[(start + k) % lines.size]
            if (!l.reviewed) return l
        }
        return null
    }
}
