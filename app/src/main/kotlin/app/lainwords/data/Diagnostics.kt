package app.lainwords.data

import android.content.Context
import java.io.File

/**
 * What the app can tell about its own failures, without a computer: the video engine closing the
 * app (it calls System.exit when its library does not load, or crashes in native code), and
 * ordinary crashes. Shown in the app with a "copy" button, so the text can be sent.
 */
object Diagnostics {
    private lateinit var dir: File

    fun install(context: Context) {
        dir = context.filesDir
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                File(dir, CRASH).writeText(
                    "Поток: ${t.name}\n" + android.util.Log.getStackTraceString(e).lines().take(60).joinToString("\n"),
                )
            }
            previous?.uncaughtException(t, e)
        }
    }

    /** A crash of the app last time (its stack), or null. */
    fun lastCrash(): String? = runCatching { File(dir, CRASH).takeIf { it.isFile }?.readText() }.getOrNull()

    fun clearLastCrash() {
        runCatching { File(dir, CRASH).delete() }
    }

    // ---- the video engine ----

    /** Written right before the video engine starts, removed once it has worked: left over = it closed the app. */
    fun markVideoStarting() {
        runCatching { File(dir, VIDEO_MARK).writeText(System.currentTimeMillis().toString()) }
    }

    fun markVideoWorked() {
        runCatching { File(dir, VIDEO_MARK).delete() }
    }

    fun videoClosedAppLastTime(): Boolean = runCatching { File(dir, VIDEO_MARK).isFile }.getOrDefault(false)

    /**
     * Loads the video engine's libraries the way it does itself, but catching the error: the engine
     * would close the whole app instead. Returns what went wrong, or null.
     */
    fun loadVideoLibraries(): String? {
        for (lib in listOf("c++_shared", "vlc", "vlcjni")) {
            try {
                System.loadLibrary(lib)
            } catch (t: Throwable) {
                return "lib$lib.so: ${t.javaClass.simpleName}: ${t.message}"
            }
        }
        return null
    }

    /** The phone's own log lines about the app and the video engine (an app may read its own). */
    fun recentLog(): String = runCatching {
        val p = ProcessBuilder("logcat", "-d", "-v", "time", "-t", "6000").redirectErrorStream(true).start()
        val lines = p.inputStream.bufferedReader().readLines()
        p.destroy()
        val wanted = Regex("""VLC|libvlc|vlcjni|linker|dlopen|Fatal signal|SIGSEGV|SIGILL|SIGABRT|SIGBUS|Abort message|backtrace|#\d\d pc|AndroidRuntime|UnsatisfiedLink|lainwords|System\.exit""")
        val picked = lines.filter { wanted.containsMatchIn(it) }
        if (picked.isEmpty()) "(в журнале телефона ничего не нашлось)" else picked.takeLast(90).joinToString("\n") { it.take(300) }
    }.getOrElse { "журнал не читается: ${it.message}" }

    private const val CRASH = "last-crash.txt"
    private const val VIDEO_MARK = "video-starting"
}
