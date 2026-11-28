package app.lainwords.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Export of the episodes worked on: every line with its speaker, only one character's lines, and
 * that character's answers with what was said just before them.
 */
object Dataset {
    @Serializable
    data class Row(
        val episode: Int,
        val index: Int,
        val time: String,
        val ms: Long,
        val speaker: String,
        val text: String,
        val reviewed: Boolean,
    )

    @Serializable
    data class Said(val speaker: String, val text: String)

    @Serializable
    data class Reply(val episode: Int, val time: String, val context: List<Said>, val speaker: String, val reply: String)

    private val json = Json { encodeDefaults = true }

    /** The spoken lines (no songs) of every episode, in order. */
    fun rows(sessions: List<Session>): List<Row> = sessions.sortedBy { it.episode }.flatMap { s ->
        s.lines.filter { Kinds.of(it) != LineKind.SONG && it.text.isNotBlank() }.mapIndexed { i, l ->
            Row(s.episode, i + 1, SubtitleFile.stamp(l.startMs), l.startMs, SubtitleFile.speakerOf(l), l.text, l.reviewed)
        }
    }

    /** One JSON object per line. */
    fun allLinesJsonl(sessions: List<Session>): String =
        rows(sessions).joinToString("\n", postfix = "\n") { json.encodeToString(Row.serializer(), it) }

    /** Only what Lain says, one line each: `07 [12:05] Лэйн: text`. */
    fun lainText(sessions: List<Session>): String = buildString {
        for (r in rows(sessions)) {
            if (!Cast.isLain(r.speaker)) continue
            append(r.episode.toString().padStart(2, '0')).append(" [").append(r.time).append("] ")
            append(r.speaker).append(": ").append(r.text).append('\n')
        }
    }

    /**
     * Lain's lines with up to [depth] lines said right before them (within [windowMs]): what she
     * answers to. Signs are kept in the context (letters, messages on the screen).
     */
    fun lainReplies(sessions: List<Session>, depth: Int = 4, windowMs: Long = 60_000): List<Reply> {
        val out = ArrayList<Reply>()
        for (s in sessions.sortedBy { it.episode }) {
            val lines = s.lines.filter { Kinds.of(it) != LineKind.SONG && it.text.isNotBlank() }
            for ((i, l) in lines.withIndex()) {
                if (!Cast.isLain(l.speaker)) continue
                val context = ArrayList<Said>()
                var j = i - 1
                while (j >= 0 && context.size < depth && l.startMs - lines[j].startMs <= windowMs) {
                    context.add(0, Said(SubtitleFile.speakerOf(lines[j]), lines[j].text))
                    j--
                }
                out.add(Reply(s.episode, SubtitleFile.stamp(l.startMs), context, l.speaker!!, l.text))
            }
        }
        return out
    }

    fun lainRepliesJsonl(sessions: List<Session>): String =
        lainReplies(sessions).joinToString("\n", postfix = "\n") { json.encodeToString(Reply.serializer(), it) }
}
