package app.lainwords.core

import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

/**
 * One line of an episode's text: when it starts, the tag it had in the source file ("lain_r",
 * "надпись", "OP-RU-L"…), what is said, and who says it (chosen by hand while watching).
 */
@Serializable
data class Line(
    val id: Int,
    val startMs: Long,
    val tag: String,
    val text: String,
    /** Who says it; null while nobody has been chosen. */
    val speaker: String? = null,
    /** Looked at and confirmed while watching. */
    val reviewed: Boolean = false,
    /** As in the source file, to show what was changed. */
    val sourceStartMs: Long = startMs,
    val sourceText: String = text,
    /** Not in the source file: added while watching. */
    val added: Boolean = false,
    /** Who Claude thinks says it (a hint only: confirming it makes it the speaker). */
    val suggested: String? = null,
) {
    val timeChanged: Boolean get() = startMs != sourceStartMs
    val textChanged: Boolean get() = text != sourceText
}

/** What a line is: someone speaking, a written sign on the screen, or the opening/ending song. */
enum class LineKind { SPEECH, SIGN, SONG }

object Kinds {
    /** The ending song plays at the very end of an episode; a line tagged "ED" earlier is a styled sign. */
    const val ENDING_FROM_MS = 20 * 60_000L

    private val signWords = listOf("надпись", "sign", "layer", "trippy", "caption", "title", "note")

    fun of(tag: String, startMs: Long): LineKind {
        val t = tag.trim().lowercase(Locale.ROOT)
        val opening = t.startsWith("op-") || t == "op"
        val ending = t.startsWith("ed-") || t == "ed"
        return when {
            opening -> LineKind.SONG
            ending -> if (startMs >= ENDING_FROM_MS) LineKind.SONG else LineKind.SIGN
            signWords.any { t.contains(it) } -> LineKind.SIGN
            else -> LineKind.SPEECH
        }
    }

    fun of(line: Line): LineKind = if (line.added) LineKind.SPEECH else of(line.tag, line.sourceStartMs)
}

/**
 * The text files of the episodes: one line per phrase, `[MM:SS] tag: text` (also `[H:MM:SS]` and
 * fractions of a second, `[MM:SS.50]`). Lines that do not start with a time continue the line before.
 */
object SubtitleFile {
    private val stamp = Regex("""^\s*\[(\d{1,3}):(\d{1,2})(?::(\d{1,2}))?(?:[.,](\d{1,3}))?]\s*(.*)$""")

    /** What a speaker is written as when nobody has been chosen yet. */
    const val UNKNOWN = "?"

    data class Parsed(val startMs: Long, val tag: String, val text: String)

    fun parse(content: String): List<Parsed> {
        val out = ArrayList<Parsed>()
        for (raw in content.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val row = raw.trim().removePrefix("﻿")
            if (row.isEmpty()) continue
            val m = stamp.matchEntire(row)
            if (m == null) {
                // a line without its own time continues the previous one
                if (out.isNotEmpty()) {
                    val last = out.removeAt(out.size - 1)
                    out.add(last.copy(text = (last.text + " " + row).trim()))
                }
                continue
            }
            val (a, b, c, frac, rest) = m.destructured
            val ms = if (c.isNotEmpty()) {
                a.toLong() * 3_600_000 + b.toLong() * 60_000 + c.toLong() * 1000
            } else {
                a.toLong() * 60_000 + b.toLong() * 1000
            } + if (frac.isEmpty()) 0 else frac.padEnd(3, '0').take(3).toLong()
            val colon = rest.indexOf(':')
            val (tag, text) = if (colon in 1..40) {
                rest.substring(0, colon).trim() to rest.substring(colon + 1).trim()
            } else {
                "" to rest.trim()
            }
            out.add(Parsed(ms, tag, text))
        }
        return out
    }

    /** Lines of a fresh session from the source text; signs get "Надпись" as their speaker already. */
    fun toLines(parsed: List<Parsed>, signName: String = Cast.SIGN): List<Line> =
        parsed.mapIndexed { i, p ->
            val kind = Kinds.of(p.tag, p.startMs)
            Line(
                id = i + 1,
                startMs = p.startMs,
                tag = p.tag,
                text = p.text,
                speaker = if (kind == LineKind.SIGN) signName else null,
            )
        }

    /** `00:16`, `1:02:03`, `12:05.40` (hundredths only when there are any). */
    fun stamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0)
        val total = safe / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        val cs = (safe % 1000) / 10
        val base = if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%02d:%02d", m, s)
        return if (cs == 0L) base else base + String.format(Locale.ROOT, ".%02d", cs)
    }

    /** Reads `12:05`, `12:05.4`, `1:02:03`, `125` (seconds) typed by hand; null if it is not a time. */
    fun parseTyped(text: String): Long? {
        val t = text.trim().replace(',', '.')
        if (t.isEmpty()) return null
        val parts = t.split(':')
        if (parts.size > 3 || parts.any { it.isEmpty() }) return null
        val secPart = parts.last()
        val sec = secPart.toDoubleOrNull() ?: return null
        if (sec < 0) return null
        var ms = Math.round(sec * 1000)
        val bigger = parts.dropLast(1).map { it.toLongOrNull() ?: return null }
        when (bigger.size) {
            1 -> ms += bigger[0] * 60_000
            2 -> ms += bigger[0] * 3_600_000 + bigger[1] * 60_000
        }
        return ms
    }

    /** The speaker written into the finished file. */
    fun speakerOf(line: Line): String = when {
        !line.speaker.isNullOrBlank() -> line.speaker
        Kinds.of(line) == LineKind.SONG -> line.tag.ifBlank { UNKNOWN }
        else -> UNKNOWN
    }

    /** The finished text: the same `[MM:SS] who: text` lines, with the chosen speaker instead of the tag. */
    fun write(lines: List<Line>): String = buildString {
        for (l in lines) {
            append('[').append(stamp(l.startMs)).append("] ")
            append(speakerOf(l).replace(':', ' ').trim())
            append(": ")
            append(l.text.replace('\n', ' ').trim())
            append('\n')
        }
    }

    /**
     * Text of a file: UTF-8 (with or without BOM), UTF-16 with a BOM, and the old Russian Windows
     * encoding (cp1251) when the bytes are not valid UTF-8.
     */
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        val start = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes, start, bytes.size - start)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1251"))
        }
    }
}
