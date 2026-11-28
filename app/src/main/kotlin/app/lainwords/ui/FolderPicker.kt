package app.lainwords.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lainwords.data.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What one folder holds, for the folder list. */
private class FolderView(val dir: File, val subs: List<File>, val videos: Int, val texts: Int)

/**
 * A simple folder browser: the phone's memory and the SD cards on top, the folders inside the
 * current one below, and how many videos and texts the current folder holds.
 */
@Composable
fun FolderPicker(title: String, start: String, onDismiss: () -> Unit, onPick: (File) -> Unit) {
    val context = LocalContext.current
    val places = remember { Storage.places(context) }
    var dir by remember {
        // the deepest existing folder of the path typed so far, or the first storage place
        var f: File? = File(start.ifBlank { "/" })
        while (f != null && !f.isDirectory) f = f.parentFile
        mutableStateOf(f?.takeIf { it.absolutePath != "/" } ?: places.first().dir)
    }
    var view by remember { mutableStateOf<FolderView?>(null) }
    LaunchedEffect(dir) {
        view = withContext(Dispatchers.IO) {
            FolderView(dir, Storage.subfolders(dir), Storage.videosIn(dir).size, Storage.textsIn(dir).size)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (p in places) AssistChip(onClick = { dir = p.dir }, label = { Text(p.title) })
                }
                Text(dir.absolutePath, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                val v = view
                if (v != null && v.dir == dir) {
                    Hint("Видео: ${v.videos} · текстов: ${v.texts}")
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
                    val parent = dir.parentFile
                    if (parent != null && parent.absolutePath != "/" && parent.canRead()) {
                        item {
                            FolderRow(Icons.Filled.ArrowUpward, "Наверх") { dir = parent }
                        }
                    }
                    if (v != null && v.dir == dir) {
                        items(v.subs, key = { it.absolutePath }) { sub ->
                            FolderRow(Icons.Filled.Folder, sub.name) { dir = sub }
                        }
                        if (v.subs.isEmpty()) item { Hint("Папок внутри нет", Modifier.padding(8.dp)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(dir) }) { Text("Выбрать эту папку") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun FolderRow(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Text(name, Modifier.padding(start = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
