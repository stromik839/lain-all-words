package app.lainwords.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.lainwords.LainApp
import app.lainwords.core.Episodes
import app.lainwords.data.Settings
import app.lainwords.data.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What a folder holds, checked away from the screen's thread. */
private data class FolderCheck(val videos: List<Int> = emptyList(), val texts: List<Int> = emptyList(), val writable: Boolean = false, val exists: Boolean = false)

private fun numbersText(ns: List<Int>): String = when {
    ns.isEmpty() -> "нет"
    ns.size > 2 && ns.last() - ns.first() + 1 == ns.size -> "${ns.size} (${"%02d".format(ns.first())}–${"%02d".format(ns.last())})"
    else -> "${ns.size} (" + ns.joinToString(", ") { "%02d".format(it) } + ")"
}

/**
 * The first start (and Settings → Папки): access to the files, the folder with the episodes, the
 * folder with their texts, and where the corrected texts go.
 */
@Composable
fun SetupScreen(firstRun: Boolean, onDone: () -> Unit, onBack: (() -> Unit)?) {
    val app = LainApp.instance
    val context = LocalContext.current
    val settings by app.settings.state.collectAsState()
    val scope = rememberCoroutineScope()
    val toast = rememberToast()

    var access by remember { mutableStateOf(Storage.hasAccess(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = Storage.hasAccess(context) }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { access = Storage.hasAccess(context) }

    var series by remember { mutableStateOf(settings.seriesDir) }
    var texts by remember { mutableStateOf(settings.textFolder) }
    var out by remember { mutableStateOf(settings.outFolder) }
    var seriesCheck by remember { mutableStateOf(FolderCheck()) }
    var textCheck by remember { mutableStateOf(FolderCheck()) }
    var outCheck by remember { mutableStateOf(FolderCheck()) }
    var searching by remember { mutableStateOf(false) }
    var picking by remember { mutableIntStateOf(0) } // 1 series, 2 texts, 3 output
    // the texts / output folders follow the series folder until they are changed by hand
    var textsByHand by remember { mutableStateOf(settings.textDir.isNotBlank()) }
    var outByHand by remember { mutableStateOf(settings.outDir.isNotBlank()) }

    LaunchedEffect(series, texts, out, access) {
        val (a, b, c) = withContext(Dispatchers.IO) {
            val sd = File(series.trim())
            val td = File(texts.trim())
            val od = File(out.trim())
            Triple(
                FolderCheck(videos = Episodes.byNumber(Storage.videosIn(sd).map { it.name }).keys.toList(), exists = sd.isDirectory),
                FolderCheck(texts = Episodes.byNumber(Storage.textsIn(td).map { it.name }).keys.toList(), exists = td.isDirectory),
                FolderCheck(writable = access && Storage.canWrite(od), exists = od.isDirectory),
            )
        }
        seriesCheck = a
        textCheck = b
        outCheck = c
    }

    fun setSeries(path: String) {
        series = path
        if (!textsByHand) {
            val found = Storage.findTextFolder(File(path))
            texts = found?.absolutePath ?: Settings.join(path, "repliki")
        }
        if (!outByHand) out = Settings.join(path, "repliki_lain")
    }

    /** Looks for the episodes on the phone and the SD cards; [quiet]: no message when nothing is found. */
    fun search(quiet: Boolean) {
        if (searching) return
        searching = true
        scope.launch {
            val found = withContext(Dispatchers.IO) { Storage.findSeriesFolders(context) }
            searching = false
            if (found.isNotEmpty()) setSeries(found.first().absolutePath)
            else if (!quiet) toast("Серии не нашлись — выберите папку вручную")
        }
    }

    // the first start: once there is access, the folder is looked for at once
    LaunchedEffect(access) {
        if (access && series.isBlank()) search(quiet = true)
    }

    fun requestAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            val ok = Storage.accessIntents(context).any { intent -> runCatching { context.startActivity(intent) }.isSuccess }
            if (!ok) toast("Откройте настройки телефона → Приложения → Слова Лэйн → Разрешения")
        } else {
            legacy.launch(Storage.legacyPermissions)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(if (firstRun) "Слова Лэйн" else "Папки", if (firstRun) "Подготовка к работе" else null, onBack)
        Page {
            if (firstRun) {
                Hint(
                    "Приложение показывает серию и её реплики. Вы смотрите, слушаете и нажимаете, кто говорит; " +
                        "если надо — правите текст и время. Исправленные реплики сохраняются в новую папку.",
                )
            }
            Group("1. Доступ к файлам") {
                StatusRow(access, if (access) "Доступ есть" else "Нужен доступ ко всем файлам — чтобы читать серии с карты памяти и сохранять реплики")
                if (!access) {
                    Button(onClick = ::requestAccess) { Text("Дать доступ") }
                    if (Build.VERSION.SDK_INT >= 30) Hint("Откроется страница системы: включите «Разрешить доступ ко всем файлам» и вернитесь назад.")
                }
            }
            Group("2. Папка с сериями") {
                OutlinedTextField(
                    series, { setSeries(it) }, Modifier.fillMaxWidth(), label = { Text("Путь") }, singleLine = true,
                    placeholder = { Text("/storage/…/Папка с сериями") },
                )
                StatusRow(seriesCheck.videos.isNotEmpty(), if (seriesCheck.exists || seriesCheck.videos.isNotEmpty()) "Серий найдено: ${numbersText(seriesCheck.videos)}" else "Папки нет (или нет доступа)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { picking = 1 }, enabled = access) {
                        Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Выбрать")
                    }
                    OutlinedButton(
                        onClick = { search(quiet = false) },
                        enabled = access && !searching,
                    ) {
                        Icon(Icons.Filled.Search, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(if (searching) "Ищу…" else "Найти сам")
                    }
                }
            }
            Group("3. Папка с репликами") {
                OutlinedTextField(texts, { texts = it; textsByHand = true }, Modifier.fillMaxWidth(), label = { Text("Путь") }, singleLine = true, placeholder = { Text("…/repliki") })
                StatusRow(textCheck.texts.isNotEmpty(), "Текстов найдено: ${numbersText(textCheck.texts)}")
                FilledTonalButton(onClick = { picking = 2 }, enabled = access) {
                    Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Выбрать")
                }
            }
            Group("4. Куда сохранять исправленное") {
                OutlinedTextField(out, { out = it; outByHand = true }, Modifier.fillMaxWidth(), label = { Text("Новая папка") }, singleLine = true)
                StatusRow(
                    outCheck.writable,
                    if (outCheck.writable) {
                        "Сюда будут записаны файлы вида SEL_01.txt с именами персонажей"
                    } else {
                        "Сюда записать нельзя — тогда файлы пойдут в «${Storage.fallbackOut().absolutePath}»"
                    },
                )
                FilledTonalButton(onClick = { picking = 3 }, enabled = access) {
                    Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Выбрать")
                }
            }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    app.settings.update {
                        it.copy(
                            seriesDir = series.trim().trimEnd('/'),
                            textDir = if (textsByHand || texts.trim() != Settings.join(series.trim().trimEnd('/'), "repliki")) texts.trim().trimEnd('/') else "",
                            outDir = if (outByHand) out.trim().trimEnd('/') else "",
                        )
                    }
                    onDone()
                },
                enabled = access && textCheck.texts.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (firstRun) "Готово — к сериям" else "Сохранить", fontWeight = FontWeight.SemiBold) }
            if (access && textCheck.texts.isEmpty()) Hint("Чтобы продолжить, нужна папка с текстами реплик (SEL_01.txt…).")
            if (access && seriesCheck.videos.isEmpty() && textCheck.texts.isNotEmpty()) {
                Hint("Видео не найдено: реплики можно будет править и без него, но кто говорит — лучше слушать.")
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (picking != 0) {
        val startAt = when (picking) {
            1 -> series
            2 -> texts
            else -> out
        }
        FolderPicker(
            title = when (picking) {
                1 -> "Папка с сериями"
                2 -> "Папка с репликами"
                else -> "Куда сохранять"
            },
            start = startAt,
            onDismiss = { picking = 0 },
            onPick = { dir ->
                when (picking) {
                    1 -> setSeries(dir.absolutePath)
                    2 -> {
                        texts = dir.absolutePath
                        textsByHand = true
                    }
                    else -> {
                        out = dir.absolutePath
                        outByHand = true
                    }
                }
                picking = 0
            },
        )
    }
}

@Composable
private fun StatusRow(ok: Boolean, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
            null,
            Modifier.size(18.dp),
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        Text(text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
    }
}
