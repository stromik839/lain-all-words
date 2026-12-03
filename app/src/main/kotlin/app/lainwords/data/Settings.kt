package app.lainwords.data

import android.content.Context
import app.lainwords.core.Cast
import app.lainwords.core.CastGroup
import app.lainwords.core.PlayRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class ThemeMode(val title: String) { DARK("Тёмная"), AMOLED("Чёрная (AMOLED)"), LIGHT("Светлая"), SYSTEM("Как в системе") }

/** The accent colours: green by default, and the rainbow. */
@Serializable
enum class Accent(val title: String, val argb: Long) {
    MALACHITE("Малахит", 0xFF2E8B57),
    RED("Красный", 0xFFE53935),
    ORANGE("Оранжевый", 0xFFFB8C00),
    YELLOW("Жёлтый", 0xFFFDD835),
    GREEN("Зелёный", 0xFF43A047),
    CYAN("Голубой", 0xFF29B6F6),
    BLUE("Синий", 0xFF1E88E5),
    VIOLET("Фиолетовый", 0xFF8E24AA),
}

/** How VLC draws the picture. */
@Serializable
enum class VideoOutput(val title: String, val hint: String) {
    GL("OpenGL", "Подходит для 10-битного видео (hi10p) — по умолчанию"),
    ANDROID("Android", "Если с OpenGL картинки нет или она с артефактами"),
}

/** How the video goes from line to line. */
@Serializable
enum class ReviewMode(val title: String, val hint: String) {
    LINE("По одной", "Видео играет одну реплику и ждёт, пока вы выберете, кто её сказал"),
    FLOW("Подряд", "Видео идёт без остановок, текущая реплика меняется сама"),
    FREE("Свободный", "Просто смотрите: видео ничего не перематывает и не останавливает, текущая — та реплика, что звучит сейчас. Услышали не то — пауза и правите её"),
}

@Serializable
data class Settings(
    val setupDone: Boolean = false,
    /** The folder with the episodes' video files. */
    val seriesDir: String = DEFAULT_SERIES,
    /** The folder with the episodes' text files ("" = `repliki` inside the series folder). */
    val textDir: String = "",
    /** Where the corrected texts go ("" = `repliki_lain` inside the series folder). */
    val outDir: String = "",
    val rules: PlayRules = PlayRules(),
    val mode: ReviewMode = ReviewMode.LINE,
    /** Choosing who speaks moves on to the next line. */
    val advanceOnPick: Boolean = true,
    val skipSongs: Boolean = true,
    val skipSigns: Boolean = false,
    /** "Начало здесь" while the video plays: the press comes this much after the voice. */
    val reactionMs: Int = 200,
    val speed: Float = 1f,
    /** Subtitles built into the video file. */
    val videoSubtitles: Boolean = false,
    /** Lighter decoding (a little less sharp): heavy 10-bit video plays smoothly on more phones. */
    val fastDecoding: Boolean = true,
    val hardwareDecoding: Boolean = true,
    val videoOutput: VideoOutput = VideoOutput.GL,
    /** The video engine with no extra options at all (when it closed the app with them). */
    val simpleVideo: Boolean = false,
    /** Only the sound, no picture (the weakest phones). */
    val audioOnly: Boolean = false,
    val theme: ThemeMode = ThemeMode.DARK,
    val accent: Accent = Accent.MALACHITE,
    val cast: List<CastGroup> = Cast.default,
    /** Which [Cast.VERSION] the saved list has seen (newer default names are added once). */
    val castVersion: Int = 0,
    /** A few words under every name on the buttons (who it is). */
    val showHints: Boolean = true,
    /** Hints under the names, changed by hand (the rest come from [Cast.hints]). */
    val castHints: Map<String, String> = emptyMap(),
    /** The text file chosen by hand for an episode (full path), when it is not the one found by its number. */
    val textChoice: Map<Int, String> = emptyMap(),
) {
    fun hintOf(name: String): String? = (castHints[name] ?: Cast.hints[name])?.takeIf { it.isNotBlank() }

    val textFolder: String get() = textDir.ifBlank { if (seriesDir.isBlank()) "" else join(seriesDir, "repliki") }
    val outFolder: String get() = outDir.ifBlank { if (seriesDir.isBlank()) "" else join(seriesDir, "repliki_lain") }

    companion object {
        /** Empty: the first start looks for the folder by itself. */
        const val DEFAULT_SERIES = ""
        fun join(dir: String, name: String) = dir.trimEnd('/') + "/" + name
    }
}

/** The settings, kept as one JSON text in the app's preferences. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    private val flow = MutableStateFlow(load())
    val state: StateFlow<Settings> = flow

    private fun load(): Settings {
        val s = prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString(Settings.serializer(), it) }.getOrNull() } ?: Settings()
        // names added to the starting list since this list was saved
        return if (s.castVersion < Cast.VERSION) s.copy(cast = Cast.merge(s.cast), castVersion = Cast.VERSION) else s
    }

    fun update(f: (Settings) -> Settings) {
        synchronized(this) {
            val next = f(flow.value)
            if (next == flow.value) return
            flow.value = next
            prefs.edit().putString(KEY, json.encodeToString(Settings.serializer(), next)).apply()
        }
    }

    private companion object {
        const val KEY = "json"
    }
}
