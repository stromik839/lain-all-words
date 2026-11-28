package app.lainwords.core

import java.util.Locale

/** Finds which episode a file belongs to by its name. */
object Episodes {
    val videoExtensions = setOf("mkv", "mp4", "avi", "webm", "m4v", "mov", "ts", "wmv", "flv", "3gp")
    val textExtensions = setOf("txt")

    // "Lain_13", "SEL_02", "ep 7", "серия 3", "S01E07" … (matched on the lowercased name: case
    // flags work differently on Android's regex engine, Russian letters included)
    private val named = Regex("""(?:lain|sel|ep|episode|серия|layer|уровень)[\s._\-#]*0*(\d{1,2})(?!\d)""")
    private val season = Regex("""s\d{1,2}[\s._\-]*e0*(\d{1,2})(?!\d)""")
    // a number standing on its own: not "hi10p", not "1080p", not "x264"
    private val alone = Regex("""(?<![\p{L}\d])0*(\d{1,2})(?![\p{L}\d])""")

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun isVideo(name: String) = extension(name) in videoExtensions
    fun isText(name: String) = extension(name) in textExtensions

    /** The episode number in a file name, or null. */
    fun numberOf(fileName: String): Int? {
        val base = fileName.substringAfterLast('/').let { if ('.' in it) it.substringBeforeLast('.') else it }.lowercase(Locale.ROOT)
        for (re in listOf(season, named, alone)) {
            val n = re.find(base)?.groupValues?.get(1)?.toIntOrNull()
            if (n != null && n in 1..99) return n
        }
        return null
    }

    /** The files with an episode number, the first one for each number (sorted by name). */
    fun byNumber(names: List<String>): Map<Int, String> {
        val out = sortedMapOf<Int, String>()
        for (n in names.sortedWith(String.CASE_INSENSITIVE_ORDER)) {
            val e = numberOf(n) ?: continue
            if (e !in out) out[e] = n
        }
        return out
    }

    /**
     * The episode title as the text file shows it: a sign "Уровень:07" (or "Layer:07") and, at
     * about the same moment, another sign with the title. null if there is none.
     */
    fun titleFrom(lines: List<SubtitleFile.Parsed>): String? {
        val level = Regex("""^(уровень|layer)\s*:?\s*\d+\s*$""")
        fun isLevel(t: String) = level.matches(t.trim().lowercase(Locale.ROOT))
        val i = lines.indexOfFirst { isLevel(it.text) }
        if (i < 0) return null
        val at = lines[i].startMs
        return lines.asSequence()
            .filterIndexed { j, _ -> j != i }
            .filter { kotlin.math.abs(it.startMs - at) <= 2000 && Kinds.of(it.tag, it.startMs) == LineKind.SIGN }
            .map { it.text.trim() }
            .firstOrNull { it.isNotEmpty() && !isLevel(it) && it.length <= 40 }
    }
}
