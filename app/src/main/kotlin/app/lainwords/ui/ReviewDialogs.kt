package app.lainwords.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.lainwords.core.Line
import app.lainwords.core.Session
import app.lainwords.core.SubtitleFile

/** Changing what a line says; [original] (when it differs) can be brought back with one tap. */
@Composable
fun TextDialog(title: String, initial: String, original: String?, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth().focusRequester(focus), minLines = 2, maxLines = 6)
                if (original != null) {
                    Hint("В файле было: $original")
                    TextButton(onClick = { value = TextFieldValue(original, TextRange(original.length)) }) { Text("Вернуть как было") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value.text) }, enabled = value.text.isNotBlank()) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/**
 * When a line starts: typed by hand, moved by steps, or taken from the video. The video keeps
 * playing meanwhile, so "Взять из видео" can be pressed right when the voice starts.
 */
@Composable
fun TimeDialog(line: Line, c: ReviewController, onDismiss: () -> Unit) {
    var ms by remember { mutableStateOf(line.startMs) }
    var typed by remember { mutableStateOf(SubtitleFile.stamp(line.startMs)) }
    var bad by remember { mutableStateOf(false) }
    fun set(v: Long) {
        ms = v.coerceAtLeast(0)
        typed = SubtitleFile.stamp(ms)
        bad = false
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Начало реплики") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(line.text, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                OutlinedTextField(
                    typed,
                    {
                        typed = it
                        val p = SubtitleFile.parseTyped(it)
                        bad = p == null
                        if (p != null) ms = p
                    },
                    Modifier.fillMaxWidth(),
                    label = { Text("мм:сс или мм:сс.сс") },
                    isError = bad,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (d in listOf(-1000L, -500L, -100L, 100L, 500L, 1000L)) {
                        AssistChip(onClick = { set(ms + d) }, label = { Text((if (d > 0) "+" else "−") + "%.1f".format(kotlin.math.abs(d) / 1000.0).replace('.', ',') + " с") })
                    }
                }
                OutlinedButton(onClick = { set((c.videoPosition() / 10) * 10) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Взять из видео: ${clock(c.position, tenths = true)}")
                }
                OutlinedButton(onClick = { c.seekBar((ms - 1000).coerceAtLeast(0)); c.togglePlayIfPaused() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Послушать с этого места")
                }
                if (!line.added && line.sourceStartMs != ms) {
                    TextButton(onClick = { set(line.sourceStartMs) }) { Text("Как было в файле: ${SubtitleFile.stamp(line.sourceStartMs)}") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { c.setStart(ms); onDismiss() }, enabled = !bad) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Splitting a line where two people speak: the cursor shows where the second part begins. */
@Composable
fun SplitDialog(text: String, onDismiss: () -> Unit, onSplit: (Int) -> Unit) {
    val start = remember { Session.splitPoint(text) ?: (text.length / 2) }
    var value by remember { mutableStateOf(TextFieldValue(text, TextRange(start))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val at = value.selection.start
    val ok = at in 1 until text.length && value.text == text
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Разделить на две реплики") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Hint("Поставьте курсор туда, где начинается вторая реплика (текст здесь не меняется).")
                OutlinedTextField(
                    value,
                    { v -> value = if (v.text == text) v else v.copy(text = text) },
                    Modifier.fillMaxWidth().focusRequester(focus),
                    minLines = 2, maxLines = 6,
                )
                if (ok) {
                    Hint("1: ${text.substring(0, at).trim()}")
                    Hint("2: ${text.substring(at).trim()}")
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSplit(at) }, enabled = ok) { Text("Разделить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** A line the text file missed: its words, its time (where the video is), and who says it. */
@Composable
fun InsertDialog(atMs: Long, names: List<String>, onDismiss: () -> Unit, onAdd: (String, Long, String?) -> Unit) {
    var text by remember { mutableStateOf("") }
    var typed by remember { mutableStateOf(SubtitleFile.stamp(atMs)) }
    var who by remember { mutableStateOf<String?>(null) }
    val ms = SubtitleFile.parseTyped(typed)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Добавить реплику") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Что сказано") }, minLines = 2)
                OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth(), label = { Text("Начало (мм:сс)") }, singleLine = true, isError = ms == null)
                Text("Кто говорит:", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (n in names) FilterChip(selected = who == n, onClick = { who = if (who == n) null else n }, label = { Text(n) })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (ms != null) onAdd(text, ms, who) }, enabled = text.isNotBlank() && ms != null) { Text("Добавить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** A character not on the buttons yet. */
@Composable
fun NameDialog(onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Кто говорит?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.replace(":", "") }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, label = { Text("Имя") })
                Hint("Имя появится среди кнопок (группа «Добавленные»).", Modifier.padding(top = 2.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onDone(name.trim()) }, enabled = name.isNotBlank()) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
