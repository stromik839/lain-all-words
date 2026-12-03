package app.lainwords.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lainwords.LainApp
import app.lainwords.core.Line
import app.lainwords.core.Review
import app.lainwords.core.Session
import app.lainwords.core.Timing
import app.lainwords.data.ReviewMode
import app.lainwords.data.Settings
import app.lainwords.player.VideoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import app.lainwords.data.Diagnostics

/**
 * The work on one episode while it is watched: the lines, the line being looked at, the video and
 * how it moves between lines ("по одной" – it stops after every line; "подряд" – it goes on and
 * the line follows it), every change (with undo) and saving.
 */
class ReviewController(
    private val app: LainApp,
    initial: Session,
    val video: File?,
    private val scope: CoroutineScope,
    /** Only these lines are gone through (Claude's marking), or all when null. */
    private val focus: Set<Int>? = null,
) {
    var session by mutableStateOf(initial)
        private set
    private val undoStack = ArrayDeque<Session>()
    var canUndo by mutableStateOf(false)
        private set

    var position by mutableLongStateOf(0L)
        private set
    var playing by mutableStateOf(false)
        private set
    var lengthMs by mutableLongStateOf(0L)
        private set
    var videoError by mutableStateOf<String?>(null)
        private set
    /** The corrected text could not be written (the folder is not writable). */
    var saveProblem by mutableStateOf(false)
        private set
    /** "Next" was pressed on the last line. */
    var finished by mutableStateOf(false)

    private var player: VideoPlayer? = null
    /** How long the video has played so far (to notice a picture that never came). */
    private var playedMs = 0L
    private var workedMarked = false
    private var lastTickPos = -1L
    /** In "по одной": the video stops here. */
    private var playUntil: Long? = null
    private var saveJob: Job? = null

    private val settings: Settings get() = app.settings.state.value
    private val rules get() = settings.rules

    fun review(s: Settings = settings): Review = Review(session, s.skipSongs, s.skipSigns, focus)
    private fun lines(): List<Line> = review().lines
    val current: Line? get() = session.line(session.cursorId)

    init {
        // a fresh episode (or the cursor on a line that is not gone through): the first line to look at
        val visible = lines()
        if (visible.isNotEmpty() && visible.none { it.id == session.cursorId }) {
            val start = current?.startMs ?: 0L
            val first = visible.firstOrNull { it.startMs >= start } ?: visible.first()
            session = session.select(first.id)
        }
    }

    // ---- the video ----

    fun attach(p: VideoPlayer) {
        player = p
        val v = video ?: return
        val start = current?.let { Timing.leadIn(it.startMs, rules) } ?: 0L
        runCatching { p.open(v, settings, start, play = false) }.onFailure { videoError = "Видео не открылось: ${it.message}" }
        position = start
    }

    fun detach() {
        player = null
    }

    /** Called many times a second: follows the video, stops it after a line, jumps over silence. */
    fun tick() {
        val p = player ?: return
        val pos = p.position()
        position = pos
        playing = p.isPlaying
        if (p.lengthMs > 0) lengthMs = p.lengthMs
        videoError = p.error ?: videoError
        if (!playing) {
            lastTickPos = -1L
            return
        }
        // playing for a while without a picture: say so (the sound alone is not what was asked for)
        if (lastTickPos >= 0 && pos > lastTickPos) playedMs += minOf(pos - lastTickPos, 500)
        lastTickPos = pos
        // the video engine has played for a while: it does not close the app on this phone
        if (playedMs > 2000 && !workedMarked) {
            workedMarked = true
            Diagnostics.markVideoWorked()
        }
        if (playedMs > 4000 && p.voutCount == 0 && !settings.audioOnly && videoError == null) {
            videoError = "Картинка не выводится, звук идёт. Попробуйте Настройки → Видео → «Вывод видео» и откройте серию заново."
        }
        val s = settings
        when (s.mode) {
            ReviewMode.LINE -> {
                val until = playUntil
                if (until != null && pos >= until) {
                    p.pause()
                    playUntil = null
                    playing = false
                }
            }
            ReviewMode.FLOW -> {
                // all the lines of the episode decide where the video is (and the silences);
                // in Claude's marking only its lines become the current one
                val all = Review(session, s.skipSongs, s.skipSigns).lines
                val i = Timing.indexAt(all, pos)
                val cur = current
                // just jumped to a line: the video starts a moment before it – the line before it
                // must not take the cursor back (that was the "next goes back" loop)
                val leadingIn = cur != null && pos < cur.startMs && pos >= Timing.leadIn(cur.startMs, s.rules) - 300
                if (i >= 0 && !leadingIn) {
                    val at = all[i]
                    if (at.id != session.cursorId && (focus == null || at.id in focus || at.added)) moveCursor(at.id)
                }
                Timing.skipTarget(all, pos, s.rules)?.let { p.seekTo(it) }
            }
            ReviewMode.FREE -> {
                // just watching: nothing is skipped or stopped; the current line is the one said now
                // (among all the lines, also in Claude's marking – what is heard is what is fixed)
                val all = Review(session, s.skipSongs, s.skipSigns).lines
                val i = Timing.indexAt(all, pos)
                if (i >= 0 && all[i].id != session.cursorId) moveCursor(all[i].id)
            }
        }
    }

    private val free get() = settings.mode == ReviewMode.FREE

    private fun untilFor(line: Line): Long? {
        if (settings.mode != ReviewMode.LINE) return null
        val ls = lines()
        val i = ls.indexOfFirst { it.id == line.id }
        return if (i >= 0) Timing.endOf(ls, i, rules) else line.startMs + Timing.speechMs(line.text) + rules.tailMs
    }

    /** Shows [line] and plays it from a moment before it. */
    fun goTo(line: Line, play: Boolean = true) {
        finished = false
        moveCursor(line.id)
        val p = player ?: return
        p.seekTo(Timing.leadIn(line.startMs, rules))
        if (play) {
            playUntil = untilFor(line)
            p.play()
        } else {
            playUntil = null
        }
    }

    fun replay() {
        current?.let { goTo(it) }
    }

    fun previous() {
        val ls = lines()
        val i = ls.indexOfFirst { it.id == session.cursorId }
        val target = if (i < 0) ls.lastOrNull { it.startMs < (current?.startMs ?: 0L) } else ls.getOrNull(i - 1)
        target?.let { goTo(it, play = !free || player?.isPlaying == true) }
    }

    /**
     * The next line. "По одной": from where the video is, jumping over a long silence (or going on
     * through a short one), until that line has been said. "Подряд": straight to it.
     */
    fun next() {
        val ls = lines()
        if (ls.isEmpty()) return
        val i = ls.indexOfFirst { it.id == session.cursorId }
        val nxt = if (i < 0) ls.firstOrNull { it.startMs > (current?.startMs ?: -1L) } else ls.getOrNull(i + 1)
        if (nxt == null) {
            finished = true
            player?.pause()
            playUntil = null
            return
        }
        moveCursor(nxt.id)
        val p = player ?: return
        if (settings.mode == ReviewMode.LINE) {
            Timing.approach(nxt.startMs, p.position(), rules)?.let { p.seekTo(it) }
            playUntil = untilFor(nxt)
        } else {
            val wasPlaying = p.isPlaying
            p.seekTo(Timing.leadIn(nxt.startMs, rules))
            playUntil = null
            if (free && !wasPlaying) return
        }
        p.play()
    }

    /** Play / pause. "По одной": a pressed play goes to the end of the line, and once there – on to the next one. */
    fun togglePlay() {
        val p = player ?: return
        if (p.isPlaying) {
            p.pause()
            playUntil = null
            playing = false
            return
        }
        if (settings.mode == ReviewMode.LINE) {
            val c = current
            val ls = lines()
            val i = ls.indexOfFirst { it.id == c?.id }
            val pos = p.position()
            playUntil = if (c == null || i < 0) {
                null
            } else {
                val end = Timing.endOf(ls, i, rules)
                val nextStart = ls.getOrNull(i + 1)?.startMs
                when {
                    pos < end - 150 -> end
                    nextStart != null && pos < nextStart - 150 -> nextStart - 120
                    else -> null
                }
            }
        }
        p.play()
        playing = true
    }

    /** A place chosen on the seek bar: the line said there becomes the current one. */
    fun seekBar(ms: Long) {
        val p = player ?: return
        p.seekTo(ms)
        playUntil = null
        val ls = lines()
        val i = Timing.indexAt(ls, ms)
        if (i >= 0) moveCursor(ls[i].id)
    }

    /** Plays on from where the video is, without stopping at the end of the line. */
    fun togglePlayIfPaused() {
        val p = player ?: return
        playUntil = null
        if (!p.isPlaying) p.play()
    }

    fun setSpeed(speed: Float) {
        app.settings.update { it.copy(speed = speed) }
        player?.setSpeed(speed)
    }

    fun pause() {
        player?.pause()
        playUntil = null
    }

    // ---- changes ----

    private fun moveCursor(id: Int) {
        if (id == session.cursorId) return
        session = session.select(id)
        scheduleSave()
    }

    private fun edit(f: (Session) -> Session) {
        app.library.journal(session.sourceName, "edit cursor=${session.cursorId}")
        val before = session
        val after = f(before)
        if (after == before) return
        undoStack.addLast(before)
        while (undoStack.size > 300) undoStack.removeFirst()
        canUndo = true
        session = after.copy(updatedAt = System.currentTimeMillis())
        scheduleSave()
    }

    fun undo() {
        app.library.journal(session.sourceName, "undo")
        val prev = undoStack.removeLastOrNull() ?: return
        canUndo = undoStack.isNotEmpty()
        session = prev.copy(updatedAt = System.currentTimeMillis())
        scheduleSave()
    }

    /** [name] says the current line; then (if so set) on to the next one. */
    fun pick(name: String) {
        val c = current ?: return
        edit { it.assign(c.id, name) }
        if (settings.advanceOnPick && !free) next()
    }

    /** Nobody can tell who says it: marked so (left out of the data), on to the next one. */
    fun unknown() {
        val c = current ?: return
        edit { it.assign(c.id, UNKNOWN) }
        if (!free) next()
    }

    /** The line is right as it is: marked as looked at, on to the next one. */
    fun confirm() {
        val c = current ?: return
        val hint = c.suggested
        edit { if (hint != null && (c.speaker == null || (focus != null && !c.reviewed))) it.assign(c.id, hint) else it.markReviewed(c.id) }
        if (!free) next()
    }

    private fun round10(ms: Long) = ((ms + 5) / 10) * 10

    /** The line starts where the video is now (a little earlier when it is playing: the press comes after the voice). */
    fun startHere() {
        val c = current ?: return
        val p = player ?: return
        val pos = p.position() - if (p.isPlaying) settings.reactionMs else 0
        edit { it.setStart(c.id, round10(pos.coerceAtLeast(0))) }
    }

    fun nudge(deltaMs: Long) {
        val c = current ?: return
        edit { it.setStart(c.id, round10((c.startMs + deltaMs).coerceAtLeast(0))) }
    }

    fun setStart(ms: Long) {
        val c = current ?: return
        edit { it.setStart(c.id, round10(ms)) }
    }

    fun setText(text: String) {
        val c = current ?: return
        if (text.isBlank()) return
        edit { it.setText(c.id, text) }
    }

    fun split(at: Int) {
        val c = current ?: return
        edit { it.split(c.id, at) }
    }

    fun delete() {
        val c = current ?: return
        edit { it.delete(c.id) }
    }

    fun restore() {
        val c = current ?: return
        if (c.added) return
        edit { it.setText(c.id, c.sourceText).setStart(c.id, c.sourceStartMs) }
    }

    /** A line the text file missed, at [startMs] (by default where the video is). */
    fun insert(text: String, startMs: Long, speaker: String?) {
        if (text.isBlank()) return
        edit { it.insert(session.cursorId.takeIf { id -> session.line(id) != null }, startMs, text, speaker) }
    }

    fun videoPosition(): Long = player?.position() ?: position

    /** The frame on the screen now, for a character's photo (the video is paused first). */
    fun snapshot(): android.graphics.Bitmap? {
        pause()
        return player?.snapshot()
    }

    /** The first line not looked at yet (after the current one, wrapping around). */
    fun toUnreviewed(): Boolean {
        val l = review().nextUnreviewed(session.cursorId) ?: return false
        goTo(l)
        return true
    }

    fun restart(fresh: Session) {
        undoStack.clear()
        canUndo = false
        session = fresh.copy(updatedAt = System.currentTimeMillis())
        lines().firstOrNull()?.let { goTo(it, play = false) }
        scheduleSave()
    }

    // ---- saving ----

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            val s = session
            val st = settings
            val out = withContext(Dispatchers.IO) { app.library.save(st, s) }
            saveProblem = out == null
        }
    }

    /** Saves at once, even after the screen is gone (leaving it, the app going to the background). */
    fun flush() {
        saveJob?.cancel()
        val s = session
        val st = settings
        Thread { app.library.save(st, s) }.start()
    }

    companion object {
        const val UNKNOWN = "Неизвестно"
    }
}
