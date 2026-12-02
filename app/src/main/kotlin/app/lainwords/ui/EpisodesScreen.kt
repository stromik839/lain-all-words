package app.lainwords.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.lainwords.LainApp
import app.lainwords.core.Episodes
import app.lainwords.data.Episode
import app.lainwords.data.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import app.lainwords.data.Diagnostics
import app.lainwords.core.ClaudeFocus
import app.lainwords.core.ClaudeLabel
import app.lainwords.core.ClaudeLabels
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow

/** The list of episodes: how far each one has got; one tap opens it. */
@Composable
fun EpisodesScreen(nav: Navigator) {
    val app = LainApp.instance
    val context = LocalContext.current
    val settings by app.settings.state.collectAsState()
    val scope = rememberCoroutineScope()
    val toast = rememberToast()
    var episodes by remember { mutableStateOf<List<Episode>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableStateOf<Episode?>(null) }
    var access by remember { mutableStateOf(Storage.hasAccess(context)) }
    var exporting by remember { mutableStateOf(false) }
    var crash by remember { mutableStateOf(Diagnostics.lastCrash()) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    // Claude's marking: go through only the doubtful lines, or the ones checked on frames
    var claude by remember { mutableStateOf<ClaudeFocus?>(null) }
    val claudeLabels = remember { ClaudeAssets.labels(context) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        access = Storage.hasAccess(context)
        reload++
    }
    LaunchedEffect(reload, settings.seriesDir, settings.textFolder, settings.outFolder, settings.textChoice, settings.skipSongs, settings.skipSigns) {
        episodes = withContext(Dispatchers.IO) { runCatching { app.library.scan(settings) }.getOrDefault(emptyList()) }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Слова Лэйн", "Серии и их реплики") {
            IconButton(onClick = { reload++ }) { Icon(Icons.Filled.Refresh, "Обновить") }
            IconButton(onClick = { nav.open(Screen.Settings) }) { Icon(Icons.Filled.Settings, "Настройки") }
        }
        val list = episodes
        when {
            !access -> Page {
                Group("Нет доступа к файлам") {
                    Hint("Без него не прочитать серии и не сохранить реплики.")
                    Button(onClick = { nav.open(Screen.Setup) }) { Text("Настроить") }
                }
            }
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> Page {
                Group("Серии не найдены") {
                    Hint("В папке «${settings.seriesDir}» нет видео, а в «${settings.textFolder}» — текстов с номерами серий.")
                    Button(onClick = { nav.open(Screen.Setup) }) { Text("Выбрать папки") }
                }
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "summary") {
                    Summary(
                        list, exporting,
                        onExport = {
                            exporting = true
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { app.library.exportDataset(settings) }
                                exporting = false
                                toast(if (r == null) "Пока нечего собирать: начните хотя бы одну серию" else "Собрано серий: ${r.second} → ${r.first.absolutePath}")
                            }
                        },
                    )
                }
                item(key = "claude") {
                    ClaudeModeCard(claude, claudeLabels) { claude = it }
                }
                crash?.let { text ->
                    item(key = "crash") {
                        Card(
                            Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("В прошлый раз приложение упало", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("Скопируйте и пришлите этот текст:", style = MaterialTheme.typography.bodySmall)
                                Text(text.take(1200), style = MaterialTheme.typography.labelSmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, maxLines = 14)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = {
                                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                                        toast("Скопировано")
                                    }) { Text("Скопировать") }
                                    TextButton(onClick = {
                                        Diagnostics.clearLastCrash()
                                        crash = null
                                    }) { Text("Скрыть") }
                                }
                            }
                        }
                    }
                }
                items(list, key = { it.number }) { e ->
                    val f = claude
                    val extra = f?.let { "${it.title}: ${ClaudeLabels.count(claudeLabels, e.number, it)}" }
                    EpisodeCard(e, extra) {
                        val t = e.text
                        if (f != null && t != null) nav.open(Screen.Review(e.number, t.absolutePath, f)) else chosen = e
                    }
                }
                item(key = "where") {
                    Hint("Исправленные реплики: ${settings.outFolder}", Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(4.dp).navigationBarsPadding())
                }
            }
        }
    }

    chosen?.let { e ->
        EpisodeDialog(
            e,
            onDismiss = { chosen = null },
            onOpen = { text ->
                chosen = null
                if (text.absolutePath != e.text?.absolutePath) {
                    app.settings.update { it.copy(textChoice = it.textChoice + (e.number to text.absolutePath)) }
                }
                nav.open(Screen.Review(e.number, text.absolutePath))
            },
        )
    }
}

@Composable
private fun Summary(list: List<Episode>, exporting: Boolean, onExport: () -> Unit) {
    val done = list.sumOf { it.done }
    val total = list.sumOf { it.total }
    val lain = list.sumOf { it.lain }
    Card(
        Modifier.widthIn(max = 720.dp).fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Проверено $done из $total реплик", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            LinearProgressIndicator(
                progress = { if (total == 0) 0f else done.toFloat() / total },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            Text("Реплик Лэйн отмечено: $lain", style = MaterialTheme.typography.bodyMedium)
            FilledTonalButton(onClick = onExport, enabled = !exporting) {
                Text(if (exporting) "Собираю…" else "Экспорт всех реплик")
            }
            Text(
                "Три файла в папке dataset: все реплики, реплики Лэйн и её ответы с контекстом.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun EpisodeCard(e: Episode, extra: String? = null, onClick: () -> Unit) {
    val finished = e.total > 0 && e.done >= e.total
    Card(
        Modifier.widthIn(max = 720.dp).fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "%02d".format(e.number),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (e.started) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        e.title?.let { "Уровень ${"%02d".format(e.number)} · $it" } ?: "Серия ${"%02d".format(e.number)}",
                        Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (finished) Icon(Icons.Filled.CheckCircle, "Готово", Modifier.padding(start = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
                }
                if (e.total > 0) {
                    LinearProgressIndicator(
                        progress = { e.done.toFloat() / e.total },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    MiniStatus(Icons.Filled.Movie, if (e.video != null) "видео" else "нет видео", e.video != null)
                    MiniStatus(Icons.Filled.Description, e.text?.name ?: "нет текста", e.text != null)
                    if (e.total > 0) Hint("${e.done}/${e.total}" + if (e.lain > 0) " · Лэйн ${e.lain}" else "")
                }
                extra?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary) }
            }
        }
    }
}

@Composable
private fun MiniStatus(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, ok: Boolean) {
    val color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(14.dp), tint = color)
        Text(text, Modifier.padding(start = 3.dp), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}

/** An episode before it opens: which text to work with (the one found by its number, or another). */
@Composable
private fun EpisodeDialog(e: Episode, onDismiss: () -> Unit, onOpen: (File) -> Unit) {
    val app = LainApp.instance
    val settings by app.settings.state.collectAsState()
    var texts by remember { mutableStateOf<List<File>>(emptyList()) }
    var pick by remember { mutableStateOf(e.text) }
    var showAll by remember { mutableStateOf(false) }
    LaunchedEffect(settings.textFolder) {
        texts = withContext(Dispatchers.IO) { Storage.textsIn(File(settings.textFolder)) }
    }
    val shown = if (showAll) texts else texts.filter { Episodes.numberOf(it.name) == e.number }.ifEmpty { texts }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Серия ${"%02d".format(e.number)}" + (e.title?.let { " · $it" } ?: "")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Hint(e.video?.let { "Видео: ${it.name}" } ?: "Видео не найдено — реплики можно править и без него")
                Text("Текст реплик:", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                LazyColumn(Modifier.heightIn(max = 260.dp)) {
                    items(shown, key = { it.absolutePath }) { f ->
                        Row(
                            Modifier.fillMaxWidth().clickable { pick = f },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(pick?.absolutePath == f.absolutePath, { pick = f })
                            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (!showAll && texts.size > shown.size) TextButton(onClick = { showAll = true }) { Text("Показать все тексты (${texts.size})") }
                if (e.started) Hint("Работа над серией сохранена: ${e.done} из ${e.total} проверено — продолжите с того же места.")
            }
        },
        confirmButton = {
            TextButton(onClick = { pick?.let(onOpen) }, enabled = pick != null) { Text(if (e.started) "Продолжить" else "Начать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Which lines to go through: all of them, or only those Claude marked as doubtful / checked on frames. */
@Composable
private fun ClaudeModeCard(
    current: ClaudeFocus?,
    labels: List<ClaudeLabel>,
    onChange: (ClaudeFocus?) -> Unit,
) {
    Card(
        Modifier.widthIn(max = 720.dp).fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Разметка Claude", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (labels.isEmpty()) {
                Hint("Разметка не найдена в приложении.")
                return@Column
            }
            val options = listOf<ClaudeFocus?>(null) + ClaudeFocus.entries
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { i, f ->
                    SegmentedButton(
                        selected = current == f,
                        onClick = { onChange(f) },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    ) {
                        val n = f?.let { x -> labels.count { it.matches(x) } }
                        Text(if (f == null) "Все" else "${f.title} $n", maxLines = 1)
                    }
                }
            }
            Hint(
                when (current) {
                    null -> "Обычный режим: все реплики серии."
                    else -> current.hint + ". Нажмите на серию: откроются только эти реплики, догадка Claude уже подписана — «Верно, дальше» примет её, кнопка с именем поправит."
                },
            )
        }
    }
}
