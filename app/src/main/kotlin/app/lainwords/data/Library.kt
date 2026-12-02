package app.lainwords.data

import android.content.Context
import app.lainwords.core.Dataset
import app.lainwords.core.Episodes
import app.lainwords.core.Review
import app.lainwords.core.Session
import app.lainwords.core.SubtitleFile
import java.io.File

/** One episode as found on the phone: its video, its text, and how far the work on it has got. */
data class Episode(
    val number: Int,
    val video: File?,
    val text: File?,
    val title: String?,
    val done: Int = 0,
    val total: Int = 0,
    val lain: Int = 0,
    val started: Boolean = false,
)

/**
 * The episodes and the work on them. The corrected text of an episode is written into the
 * output folder under the same name as its source (`repliki_lain/SEL_07.txt`); the work itself
 * (every change, the line looked at last) next to it in `progress/` – it survives reinstalling
 * the app – and a copy inside the app, in case the folder cannot be written for a moment.
 */
class Library(private val context: Context) {

    /** The output folder actually used: the chosen one, or the reserve one when it cannot be written. */
    fun outDir(settings: Settings): File {
        val chosen = File(settings.outFolder)
        return if (Storage.canWrite(chosen)) chosen else Storage.fallbackOut().also { it.mkdirs() }
    }

    fun scan(settings: Settings): List<Episode> {
        val videos = Episodes.byNumber(Storage.videosIn(File(settings.seriesDir)).map { it.name })
            .mapValues { File(settings.seriesDir, it.value) }
        val textDir = File(settings.textFolder)
        val texts = Episodes.byNumber(Storage.textsIn(textDir).map { it.name }).mapValues { File(textDir, it.value) }
        val out = File(settings.outFolder)
        val numbers = (videos.keys + texts.keys + settings.textChoice.keys).toSortedSet()
        return numbers.map { n ->
            val text = settings.textChoice[n]?.let(::File)?.takeIf { it.isFile } ?: texts[n]
            val session = text?.let { loadSaved(out, it.name) }
            val parsed = if (text != null) runCatching { SubtitleFile.parse(SubtitleFile.decode(text.readBytes())) }.getOrNull() else null
            val review = session?.let { Review(it, settings.skipSongs, settings.skipSigns) }
            Episode(
                number = n,
                video = videos[n],
                text = text,
                title = parsed?.let(Episodes::titleFrom),
                done = review?.done ?: 0,
                total = review?.total ?: parsed?.let { p ->
                    Review(Session(episode = n, sourceName = "", lines = SubtitleFile.toLines(p)), settings.skipSongs, settings.skipSigns).total
                } ?: 0,
                lain = review?.lainLines ?: 0,
                started = session != null,
            )
        }
    }

    private fun progressFile(out: File, sourceName: String) = File(File(out, "progress"), sourceName.substringBeforeLast('.') + ".json")
    private fun privateFile(sourceName: String) = File(File(context.filesDir, "sessions"), sourceName.substringBeforeLast('.') + ".json")

    /** The saved work on a text file, the newer of the two copies; null when it has not been started. */
    fun loadSaved(out: File, sourceName: String): Session? {
        val a = runCatching { Session.fromJson(progressFile(out, sourceName).readText()) }.getOrNull()
        val fallback = runCatching { Session.fromJson(progressFile(Storage.fallbackOut(), sourceName).readText()) }.getOrNull()
        val b = runCatching { Session.fromJson(privateFile(sourceName).readText()) }.getOrNull()
        return listOfNotNull(a, fallback, b).maxByOrNull { it.updatedAt }
    }

    /** The work on episode [number] from [text]: continued when there is some, otherwise started from the text. */
    fun open(settings: Settings, number: Int, text: File): Session {
        loadSaved(File(settings.outFolder), text.name)?.let { return it }
        val content = SubtitleFile.decode(text.readBytes())
        return Session.fromText(number, text.name, text.absolutePath, content)
    }

    /** Starts the episode again from its text, forgetting the work (the old work is kept as a .bak). */
    fun restart(settings: Settings, number: Int, text: File): Session {
        val out = outDir(settings)
        runCatching {
            val p = progressFile(out, text.name)
            if (p.isFile) p.copyTo(File(p.parentFile, p.name + ".bak"), overwrite = true)
            p.delete()
        }
        runCatching { privateFile(text.name).delete() }
        val content = SubtitleFile.decode(text.readBytes())
        return Session.fromText(number, text.name, text.absolutePath, content)
    }

    /** Saves the work and writes the corrected text. Returns the folder written to, or null on failure. */
    fun save(settings: Settings, session: Session): File? {
        runCatching { Storage.writeAtomically(privateFile(session.sourceName), Session.toJson(session)) }
        runCatching { backup(session) }
        return runCatching {
            val out = outDir(settings)
            Storage.writeAtomically(progressFile(out, session.sourceName), Session.toJson(session))
            Storage.writeAtomically(File(out, session.sourceName), SubtitleFile.write(session.lines))
            out
        }.getOrNull()
    }

    /**
     * A copy of the work every 2 minutes at most, the last 40 kept (files/history/SEL_07/…): if
     * work ever goes missing, an earlier state can be taken back.
     */
    private fun backup(session: Session) {
        val dir = File(File(context.filesDir, "history"), session.sourceName.substringBeforeLast('.'))
        dir.mkdirs()
        val files = dir.listFiles()?.sortedBy { it.name } ?: emptyList()
        val now = System.currentTimeMillis()
        if (files.lastOrNull()?.let { now - it.lastModified() < 120_000 } == true) return
        File(dir, "$now.json").writeText(Session.toJson(session))
        files.dropLast(39).forEach { it.delete() }
    }

    /** One line per change into files/journal.txt (kept short): what happened, to find lost work. */
    fun journal(sourceName: String, what: String) {
        runCatching {
            val f = File(context.filesDir, "journal.txt")
            if (f.length() > 2_000_000) f.writeText(f.readLines().takeLast(5000).joinToString("\n", postfix = "\n"))
            f.appendText("${java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())} $sourceName $what\n")
        }
    }

    /** Every episode worked on, exported together: three files in `dataset/`. */
    fun exportDataset(settings: Settings): Pair<File, Int>? = runCatching {
        val out = outDir(settings)
        val sessions = scan(settings).mapNotNull { e -> e.text?.let { loadSaved(File(settings.outFolder), it.name) } }
        if (sessions.isEmpty()) return null
        val dir = File(out, "dataset")
        Storage.writeAtomically(File(dir, "all_lines.jsonl"), Dataset.allLinesJsonl(sessions))
        Storage.writeAtomically(File(dir, "lain_lines.txt"), Dataset.lainText(sessions))
        Storage.writeAtomically(File(dir, "lain_replies.jsonl"), Dataset.lainRepliesJsonl(sessions))
        dir to sessions.size
    }.getOrNull()
}
