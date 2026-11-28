package app.lainwords.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lainwords.LainApp
import app.lainwords.core.Cast
import app.lainwords.core.CastGroup
import app.lainwords.data.Accent
import app.lainwords.data.ReviewMode
import app.lainwords.data.ThemeMode
import app.lainwords.data.VideoOutput

private fun seconds(v: Float) = "%.1f".format(v).replace('.', ',') + " с"

@Composable
fun SettingsScreen(nav: Navigator) {
    val store = LainApp.instance.settings
    val s by store.state.collectAsState()
    Column(Modifier.fillMaxSize()) {
        TopBar("Настройки", onBack = { nav.back() })
        Page {
            Group("Пропуск пустоты") {
                SwitchRow(
                    "Пропускать долгую тишину между репликами",
                    s.rules.skipGaps,
                    "Видео само перепрыгивает к следующей реплике, начиная чуть раньше неё",
                ) { v -> store.update { it.copy(rules = it.rules.copy(skipGaps = v)) } }
                SliderRow(
                    "Пропускать паузы длиннее", s.rules.minGapMs / 1000f, 1f..30f, ::seconds, steps = 57, enabled = s.rules.skipGaps,
                ) { v -> store.update { it.copy(rules = it.rules.copy(minGapMs = (v * 1000).toLong())) } }
                SliderRow(
                    "Начинать до реплики за", s.rules.leadMs / 1000f, 0f..3f, ::seconds, steps = 29,
                ) { v -> store.update { it.copy(rules = it.rules.copy(leadMs = (v * 1000).toLong())) } }
                SliderRow(
                    "Дослушивать после реплики", s.rules.tailMs / 1000f, 0f..4f, ::seconds, steps = 39,
                ) { v -> store.update { it.copy(rules = it.rules.copy(tailMs = (v * 1000).toLong())) } }
                Hint("В файлах есть только время начала реплики, поэтому её конец угадывается по длине текста; «дослушивать» добавляет к нему запас.")
            }
            Group("Как идёт проверка") {
                for (m in ReviewMode.entries) RadioRow(m.title, s.mode, m, m.hint) { v -> store.update { it.copy(mode = v) } }
                SwitchRow("После выбора персонажа — сразу к следующей", s.advanceOnPick) { v -> store.update { it.copy(advanceOnPick = v) } }
                SwitchRow("Пропускать песни (опенинг и эндинг)", s.skipSongs, "Строки OP-… и ED-… в конце серии") { v -> store.update { it.copy(skipSongs = v) } }
                SwitchRow("Пропускать надписи", s.skipSigns, "Надписи на экране сразу подписаны «${Cast.SIGN}»") { v -> store.update { it.copy(skipSigns = v) } }
                SliderRow(
                    "Поправка на реакцию для «Начало здесь»", s.reactionMs / 1000f, 0f..0.6f, ::seconds, steps = 11,
                ) { v -> store.update { it.copy(reactionMs = (v * 1000).toInt()) } }
            }
            Group("Персонажи") {
                Hint("Кнопки с именами на экране проверки: ${Cast.names(s.cast).size} имён в ${s.cast.size} группах.")
                SwitchRow("Подсказки под именами", s.showHints, "Кто это: «старшая сестра Лэйн», «диджей в «Сайберии»»…") { v -> store.update { it.copy(showHints = v) } }
                Hint("Как выглядит персонаж: долгое нажатие на его имя на экране проверки → «Как выглядит» (картинки в интернете).")
                OutlinedButton(onClick = { nav.open(Screen.Cast) }) { Text("Изменить список") }
            }
            Group("Видео") {
                SwitchRow("Облегчённое декодирование", s.fastDecoding, "Чуть менее чёткая картинка, зато 1080p hi10p идёт плавно на большем числе телефонов") { v ->
                    store.update { it.copy(fastDecoding = v) }
                }
                SwitchRow("Аппаратное декодирование", s.hardwareDecoding, "Если видео идёт с артефактами — выключите") { v ->
                    store.update { it.copy(hardwareDecoding = v) }
                }
                Text("Вывод видео", style = MaterialTheme.typography.bodyLarge)
                for (o in VideoOutput.entries) RadioRow(o.title, s.videoOutput, o, o.hint) { v -> store.update { it.copy(videoOutput = v) } }
                SwitchRow("Простые настройки видео", s.simpleVideo, "Видеодвижок без дополнительных параметров — если с ними он закрывал приложение") { v ->
                    store.update { it.copy(simpleVideo = v) }
                }
                SwitchRow("Только звук", s.audioOnly, "Для самых слабых телефонов: без картинки") { v -> store.update { it.copy(audioOnly = v) } }
                SwitchRow("Субтитры из видеофайла", s.videoSubtitles) { v -> store.update { it.copy(videoSubtitles = v) } }
                Hint("Изменения видео применятся, когда серия откроется в следующий раз.")
            }
            Group("Оформление") {
                for (t in ThemeMode.entries) RadioRow(t.title, s.theme, t) { v -> store.update { it.copy(theme = v) } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (a in Accent.entries) {
                        val selected = s.accent == a
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(Color(a.argb.toInt()))
                                .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable { store.update { it.copy(accent = a) } },
                        )
                    }
                }
                Hint("Цвет: ${s.accent.title}")
            }
            Group("Папки") {
                Hint("Серии: ${s.seriesDir}")
                Hint("Реплики: ${s.textFolder}")
                Hint("Исправленное: ${s.outFolder}")
                OutlinedButton(onClick = { nav.open(Screen.Setup) }) { Text("Изменить папки") }
            }
            Group("О приложении") {
                Hint("Видео играет движок VLC (LGPL).")
            }
        }
    }
}

/** The groups of names on the review screen: change, add, remove, or go back to the starting list. */
@Composable
fun CastScreen(onBack: () -> Unit) {
    val store = LainApp.instance.settings
    val s by store.state.collectAsState()
    var editing by remember { mutableIntStateOf(-2) } // -2 nothing, -1 a new group, else its index
    var confirmReset by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Персонажи", "Группы кнопок с именами", onBack = onBack) {
            IconButton(onClick = { editing = -1 }) { Icon(Icons.Filled.Add, "Новая группа") }
        }
        Page {
            Hint("Первая группа показывается крупными кнопками. Порядок групп — как здесь.")
            for ((i, g) in s.cast.withIndex()) {
                Group(g.title) {
                    Text(g.names.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { editing = i }) {
                            Icon(Icons.Filled.Edit, null, Modifier.size(16.dp))
                            Text("  Изменить")
                        }
                        if (i > 0) TextButton(onClick = {
                            store.update { st -> st.copy(cast = st.cast.toMutableList().apply { add(i - 1, removeAt(i)) }) }
                        }) { Text("Выше") }
                        TextButton(onClick = { store.update { st -> st.copy(cast = st.cast.filterIndexed { j, _ -> j != i }) } }) {
                            Icon(Icons.Filled.Delete, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                            Text("  Удалить", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth()) { Text("Вернуть исходный список") }
        }
    }
    if (editing != -2) {
        val g = s.cast.getOrNull(editing)
        GroupDialog(
            g,
            onDismiss = { editing = -2 },
            onSave = { ng ->
                store.update { st ->
                    st.copy(cast = if (g == null) st.cast + ng else st.cast.mapIndexed { j, old -> if (j == editing) ng else old })
                }
                editing = -2
            },
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Вернуть исходный список?") },
            text = { Text("Добавленные имена и группы пропадут (в уже проверенных репликах имена останутся).") },
            confirmButton = { TextButton(onClick = { store.update { it.copy(cast = Cast.default) }; confirmReset = false }) { Text("Вернуть") } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun GroupDialog(group: CastGroup?, onDismiss: () -> Unit, onSave: (CastGroup) -> Unit) {
    var title by remember { mutableStateOf(group?.title ?: "") }
    var names by remember { mutableStateOf(group?.names?.joinToString("\n") ?: "") }
    val list = names.split('\n').map { it.replace(":", "").trim() }.filter { it.isNotEmpty() }.distinct()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (group == null) "Новая группа" else "Группа") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Название") }, singleLine = true)
                OutlinedTextField(names, { names = it }, Modifier.fillMaxWidth(), label = { Text("Имена — по одному в строке") }, minLines = 4, maxLines = 12)
                Text("Кнопок: ${list.size}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 4.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(CastGroup(title.trim().ifEmpty { "Группа" }, list)) }, enabled = list.isNotEmpty()) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
