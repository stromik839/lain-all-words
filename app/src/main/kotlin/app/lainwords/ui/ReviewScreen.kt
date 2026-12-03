package app.lainwords.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.lainwords.LainApp
import app.lainwords.core.Cast
import app.lainwords.core.CastGroup
import app.lainwords.core.Episodes
import app.lainwords.core.Kinds
import app.lainwords.core.Line
import app.lainwords.core.LineKind
import app.lainwords.core.Session
import app.lainwords.core.SubtitleFile
import app.lainwords.data.Diagnostics
import app.lainwords.data.ReviewMode
import app.lainwords.data.Settings
import app.lainwords.data.Storage
import app.lainwords.player.VideoPlayer
import app.lainwords.ui.theme.speakerColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import app.lainwords.data.VideoOutput
import app.lainwords.core.ClaudeFocus
import app.lainwords.core.ClaudeLabels

/** The episode being watched: the video, the current line, who says it, and every line. */
@Composable
fun ReviewScreen(number: Int, textPath: String, focus: ClaudeFocus? = null, onBack: () -> Unit) {
    val app = LainApp.instance
    var loaded by remember { mutableStateOf<Pair<Session, File?>?>(null) }
    var focusIds by remember { mutableStateOf<Set<Int>?>(null) }
    val ctx = LocalContext.current
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(number, textPath) {
        val s = app.settings.state.value
        val r = withContext(Dispatchers.IO) {
            runCatching {
                var session = app.library.open(s, number, File(textPath))
                if (focus != null) {
                    val applied: Pair<Session, Set<Int>> = ClaudeLabels.apply(session, ClaudeAssets.labels(ctx), focus)
                    session = applied.first
                    focusIds = applied.second
                }
                val video = Episodes.byNumber(Storage.videosIn(File(s.seriesDir)).map { it.name })[number]?.let { File(s.seriesDir, it) }
                session to video
            }
        }
        r.onSuccess { loaded = it }.onFailure { problem = it.message ?: it.toString() }
    }
    val l = loaded
    when {
        problem != null -> Column(Modifier.fillMaxSize()) {
            TopBar("Серия ${"%02d".format(number)}", onBack = onBack)
            Page { Group("Не получилось открыть текст") { Hint(problem ?: "") } }
        }
        l == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        focus != null && focusIds?.isEmpty() == true -> Column(Modifier.fillMaxSize()) {
            TopBar("Серия ${"%02d".format(number)} · ${focus.title}", onBack = onBack)
            Page { Group("Здесь нечего проверять") { Hint("В этой серии нет реплик в разделе «${focus.title}».") } }
        }
        else -> ReviewContent(number, l.first, l.second, onBack, focusIds)
    }
}

@Composable
private fun ReviewContent(number: Int, initial: Session, video: File?, onBack: () -> Unit, focus: Set<Int>? = null) {
    val app = LainApp.instance
    val context = LocalContext.current
    val settings by app.settings.state.collectAsState()
    val scope = rememberCoroutineScope()
    val toast = rememberToast()
    val c = remember { ReviewController(app, initial, video, scope, focus) }
    // The video engine: not started again when it closed the app last time (until asked); its
    // libraries are loaded first by the app, catching the error the engine would close the app on.
    val closedLastTime = remember { Diagnostics.videoClosedAppLastTime() }
    var attempt by remember { mutableIntStateOf(if (closedLastTime) -1 else 0) }
    val start = remember(attempt) {
        when {
            video == null || attempt < 0 -> VideoStart(null, null)
            else -> {
                val err = Diagnostics.loadVideoLibraries()
                if (err != null) {
                    VideoStart(null, err)
                } else {
                    Diagnostics.markVideoStarting()
                    val r = runCatching { VideoPlayer(context, app.settings.state.value) }
                    VideoStart(r.getOrNull(), r.exceptionOrNull()?.let { "VLC: ${it.javaClass.simpleName}: ${it.message}" })
                }
            }
        }
    }
    val player = start.player
    // what the phone logged about it, to be copied and sent ("" while it is read)
    var diag by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(start) {
        if (start.error != null) {
            Diagnostics.markVideoWorked()
            diag = ""
            diag = start.error + "\n\n" + withContext(Dispatchers.IO) { Diagnostics.recentLog() }
        }
    }
    LaunchedEffect(Unit) {
        if (closedLastTime) {
            diag = ""
            diag = withContext(Dispatchers.IO) { Diagnostics.recentLog() }
        }
    }
    val title = remember {
        Episodes.titleFrom(initial.lines.map { SubtitleFile.Parsed(it.sourceStartMs, it.tag, it.sourceText) })
    }

    // the video: VLC lives as long as this screen
    DisposableEffect(player) {
        onDispose {
            c.flush()
            c.detach()
            player?.release()
            // the app is still alive when the screen closes: the engine did not close it
            if (player != null) Diagnostics.markVideoWorked()
        }
    }
    LaunchedEffect(player) { player?.let { c.attach(it) } }
    LaunchedEffect(c) {
        while (isActive) {
            c.tick()
            delay(40)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        c.pause()
        c.flush()
    }
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    var dialog by remember { mutableStateOf<ReviewDialog?>(null) }
    // a dialog where something is typed or chosen stops the video first
    val openDialog: (ReviewDialog) -> Unit = { d ->
        if (d != ReviewDialog.Time && d != ReviewDialog.Restart) c.pause()
        dialog = d
    }
    var menu by remember { mutableStateOf(false) }

    // photos and hints of the characters (a long press on a name)
    var cropFor by remember { mutableStateOf<Pair<String, android.graphics.Bitmap>?>(null) }
    var hintFor by remember { mutableStateOf<String?>(null) }
    var pickFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(settings.cast, settings.outFolder) {
        withContext(Dispatchers.IO) { CastPhotos.preload(Cast.names(settings.cast) + Cast.SIGN) }
    }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri ->
        val name = pickFor
        pickFor = null
        if (uri != null && name != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { CastPhotos.decode(context, uri) }
                if (bmp != null) cropFor = name to bmp else toast("Картинка не открылась")
            }
        }
    }
    val castActions = remember {
        CastActions(
            lookUp = { name ->
                c.pause()
                val url = "https://www.google.com/search?tbm=isch&q=" + java.net.URLEncoder.encode(Cast.pictureQuery(name, app.settings.state.value.seriesDir), "UTF-8")
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                runCatching { context.startActivity(intent) }.onFailure { toast("Не открылся браузер") }
            },
            fromFrame = { name ->
                val frame = c.snapshot()
                if (frame == null) toast("Кадра нет: видео сейчас не показывает картинку") else cropFor = name to frame
            },
            fromGallery = { name ->
                pickFor = name
                runCatching { picker.launch("image/*") }.onFailure { toast("Не открылась галерея") }
            },
            removePhoto = { name -> scope.launch(Dispatchers.IO) { CastPhotos.remove(name) } },
            editHint = { name -> hintFor = name },
        )
    }

    val review = c.review(settings)
    val cur = c.current
    val curIndex = review.lines.indexOfFirst { it.id == cur?.id }

    val top: @Composable () -> Unit = {
        TopBar(
            "Серия ${"%02d".format(number)}" + (title?.let { " · $it" } ?: ""),
            "Проверено ${review.done} из ${review.total} · Лэйн: ${review.lainLines}" + if (c.saveProblem) " · ⚠ не сохраняется" else "",
            onBack = onBack,
        ) {
            IconButton(onClick = { c.undo() }, enabled = c.canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "Отменить") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Ещё") }
                ReviewMenu(
                    open = menu, settings = settings, onClose = { menu = false },
                    onSpeed = { c.setSpeed(it) },
                    onUnreviewed = { if (!c.toUnreviewed()) toast("Все реплики серии проверены 🎉") },
                    onRestart = { openDialog(ReviewDialog.Restart) },
                )
            }
        }
        LinearProgressIndicator(
            progress = { if (review.total == 0) 0f else review.done.toFloat() / review.total },
            modifier = Modifier.fillMaxWidth().height(3.dp),
        )
    }
    val videoPart: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            VideoArea(
                c, player, video,
                start.error?.let { "Видеодвижок не запустился:\n$it" }
                    ?: "Видео выключено: в прошлый раз видеодвижок закрыл приложение.\nРеплики можно проверять и без него.",
            )
            SeekRow(c)
            Controls(c, settings)
        }
    }
    val linePart: @Composable () -> Unit = {
        LineCard(c, cur, curIndex, review.lines.size, onDialog = openDialog)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight && maxWidth >= 600.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1.1f).fillMaxHeight()) {
                    top()
                    videoPart(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 8.dp))
                }
                Column(Modifier.weight(1f).fillMaxHeight().padding(top = 8.dp, end = 8.dp).navigationBarsPadding()) {
                    linePart()
                    BottomTabs(c, settings, cur, onNewName = { openDialog(ReviewDialog.NewName) }, actions = castActions)
                }
            }
        } else {
            Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                top()
                videoPart(Modifier.padding(horizontal = 8.dp))
                linePart()
                BottomTabs(c, settings, cur, onNewName = { openDialog(ReviewDialog.NewName) }, actions = castActions)
            }
        }
    }

    if (c.finished) {
        val left = review.total - review.done
        AlertDialog(
            onDismissRequest = { c.finished = false },
            title = { Text("Это была последняя реплика") },
            text = { Text(if (left == 0) "Все реплики серии проверены. Исправленный текст сохранён." else "Не проверено ещё: $left. Перейти к ним?") },
            confirmButton = {
                if (left > 0) {
                    TextButton(onClick = { c.finished = false; c.toUnreviewed() }) { Text("К непроверенным") }
                } else {
                    TextButton(onClick = { c.finished = false; onBack() }) { Text("К сериям") }
                }
            },
            dismissButton = { TextButton(onClick = { c.finished = false }) { Text("Остаться") } },
        )
    }

    diag?.let { text ->
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = {},
            title = { Text(if (start.error != null) "Видеодвижок не запустился" else "В прошлый раз видео закрыло приложение") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Hint("Скопируйте этот текст и пришлите — по нему видно, что случилось. Реплики можно проверять и без видео.")
                    Box(
                        Modifier.fillMaxWidth().heightIn(max = 240.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(8.dp))
                            .verticalScroll(rememberScrollState()).padding(8.dp),
                    ) {
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(text.ifBlank { "Читаю журнал телефона…" }, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
                        }
                    }
                    TextButton(onClick = {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                        toast("Скопировано")
                    }, enabled = text.isNotBlank()) { Text("Скопировать") }
                    TextButton(onClick = {
                        app.settings.update { it.copy(simpleVideo = true, videoOutput = VideoOutput.ANDROID, fastDecoding = false, hardwareDecoding = false) }
                        diag = null
                        attempt = maxOf(attempt, 0) + 1
                    }) { Text("Попробовать с простыми настройками видео") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    diag = null
                    attempt = maxOf(attempt, 0) + 1
                }) { Text("Попробовать снова") }
            },
            dismissButton = {
                TextButton(onClick = {
                    diag = null
                    Diagnostics.markVideoWorked()
                    attempt = -1
                }) { Text("Без видео") }
            },
        )
    }

    cropFor?.let { (name, frame) ->
        CropDialog(name, frame, onDismiss = { cropFor = null }) { pic ->
            cropFor = null
            scope.launch(Dispatchers.IO) {
                runCatching { CastPhotos.save(name, pic) }.onFailure { withContext(Dispatchers.Main) { toast("Фото не сохранилось") } }
            }
        }
    }
    hintFor?.let { name ->
        TextDialog(
            "Кто это: $name", settings.hintOf(name) ?: "", Cast.hints[name]?.takeIf { it != settings.hintOf(name) },
            onDismiss = { hintFor = null },
        ) { text ->
            app.settings.update { it.copy(castHints = it.castHints + (name to text.trim())) }
            hintFor = null
        }
    }

    when (dialog) {
        null -> Unit
        ReviewDialog.Text -> cur?.let { line ->
            TextDialog("Текст реплики", line.text, line.sourceText.takeIf { !line.added && it != line.text }, onDismiss = { dialog = null }) {
                c.setText(it)
                dialog = null
            }
        }
        ReviewDialog.Time -> cur?.let { line ->
            TimeDialog(line, c, onDismiss = { dialog = null })
        }
        ReviewDialog.Split -> cur?.let { line ->
            SplitDialog(line.text, onDismiss = { dialog = null }) {
                c.split(it)
                dialog = null
            }
        }
        ReviewDialog.Insert -> {
            InsertDialog(c.videoPosition(), Cast.names(settings.cast), onDismiss = { dialog = null }) { text, at, who ->
                c.insert(text, at, who)
                dialog = null
            }
        }
        ReviewDialog.Delete -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Удалить реплику?") },
            text = { Text(cur?.text ?: "") },
            confirmButton = { TextButton(onClick = { c.delete(); dialog = null }) { Text("Удалить", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Отмена") } },
        )
        ReviewDialog.NewName -> {
            NameDialog(onDismiss = { dialog = null }) { name ->
                addToCast(name)
                c.pick(name)
                dialog = null
            }
        }
        ReviewDialog.Restart -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Начать серию заново?") },
            text = { Text("Все имена и правки этой серии забудутся (прежняя работа останется в копии .bak в папке progress).") },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    scope.launch {
                        val st = app.settings.state.value
                        val fresh = withContext(Dispatchers.IO) {
                            runCatching { app.library.restart(st, number, File(c.session.sourcePath.ifBlank { File(st.textFolder, c.session.sourceName).absolutePath })) }.getOrNull()
                        }
                        if (fresh != null) c.restart(fresh) else toast("Не получилось прочитать исходный текст")
                    }
                }) { Text("Начать заново", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Отмена") } },
        )
    }
}

/** The video engine as it was started: the player, or what went wrong. */
private class VideoStart(val player: VideoPlayer?, val error: String?)

private enum class ReviewDialog { Text, Time, Split, Insert, Delete, NewName, Restart }

/** A name typed by hand joins the group «Добавленные», so its button is there next time. */
private fun addToCast(name: String) {
    LainApp.instance.settings.update { s ->
        if (Cast.names(s.cast).contains(name)) return@update s
        val title = "Добавленные"
        val groups = if (s.cast.any { it.title == title }) {
            s.cast.map { if (it.title == title) it.copy(names = it.names + name) else it }
        } else {
            s.cast + CastGroup(title, listOf(name))
        }
        s.copy(cast = groups)
    }
}

@Composable
private fun ReviewMenu(
    open: Boolean,
    settings: Settings,
    onClose: () -> Unit,
    onSpeed: (Float) -> Unit,
    onUnreviewed: () -> Unit,
    onRestart: () -> Unit,
) {
    val store = LainApp.instance.settings
    DropdownMenu(expanded = open, onDismissRequest = onClose) {
        DropdownMenuItem(
            text = { Text("Пропуск пустоты: " + if (settings.rules.skipGaps) "вкл" else "выкл") },
            onClick = { store.update { it.copy(rules = it.rules.copy(skipGaps = !it.rules.skipGaps)) } },
        )
        for (m in ReviewMode.entries) {
            DropdownMenuItem(
                text = { Text((if (settings.mode == m) "● " else "○ ") + "Режим «${m.title}»") },
                onClick = { store.update { it.copy(mode = m) }; onClose() },
            )
        }
        HorizontalDivider()
        for (sp in listOf(0.75f, 1f, 1.25f, 1.5f)) {
            DropdownMenuItem(
                text = { Text((if (settings.speed == sp) "● " else "○ ") + "Скорость ${speedText(sp)}") },
                onClick = { onSpeed(sp); onClose() },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(text = { Text("К первой непроверенной") }, onClick = { onClose(); onUnreviewed() })
        DropdownMenuItem(text = { Text("Начать серию заново…") }, onClick = { onClose(); onRestart() })
    }
}

private fun speedText(s: Float) = (if (s % 1f == 0f) s.toInt().toString() else s.toString().trimEnd('0')) + "×"

@Composable
private fun VideoArea(c: ReviewController, player: VideoPlayer?, video: File?, noEngine: String) {
    Box(
        Modifier.fillMaxWidth().padding(top = 6.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color.Black)
            .clickable(enabled = player != null) { c.togglePlay() },
        contentAlignment = Alignment.Center,
    ) {
        if (player != null) {
            AndroidView(
                factory = { ctx -> VideoPlayer.newLayout(ctx).also { player.attach(it) } },
                modifier = Modifier.fillMaxSize(),
                onRelease = { player.detach() },
            )
        }
        val message = when {
            video == null -> "Видео этой серии не найдено.\nРеплики можно проверять и без него."
            player == null -> noEngine
            c.videoError != null -> c.videoError
            else -> null
        }
        if (message != null) {
            Text(message, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
        } else if (!c.playing) {
            Surface(shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.45f)) {
                Icon(Icons.Filled.PlayArrow, "Играть", Modifier.padding(10.dp).size(36.dp), tint = Color.White)
            }
        }
        Text(
            clock(c.position, tenths = true),
            Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun SeekRow(c: ReviewController) {
    val len = c.lengthMs
    if (len <= 0) return
    var dragging by remember { mutableStateOf(false) }
    var value by remember { mutableFloatStateOf(0f) }
    val shown = if (dragging) value else (c.position.toFloat() / len).coerceIn(0f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(clock(if (dragging) (value * len).toLong() else c.position), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
        Slider(
            shown,
            onValueChange = {
                dragging = true
                value = it
            },
            onValueChangeFinished = {
                c.seekBar((value * len).toLong())
                dragging = false
            },
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).height(28.dp),
        )
        Text(clock(len), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun Controls(c: ReviewController, settings: Settings) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        IconButton(onClick = { c.previous() }) { Icon(Icons.Filled.SkipPrevious, "Предыдущая реплика") }
        IconButton(onClick = { c.replay() }) { Icon(Icons.Filled.Replay, "Повторить реплику") }
        FilledIconButton(onClick = { c.togglePlay() }, modifier = Modifier.size(52.dp)) {
            Icon(if (c.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (c.playing) "Пауза" else "Играть", Modifier.size(30.dp))
        }
        IconButton(onClick = { c.next() }) { Icon(Icons.Filled.SkipNext, "Следующая реплика") }
        TextButton(onClick = {
            LainApp.instance.settings.update {
                it.copy(mode = when (it.mode) { ReviewMode.LINE -> ReviewMode.FLOW; ReviewMode.FLOW -> ReviewMode.FREE; ReviewMode.FREE -> ReviewMode.LINE })
            }
        }) {
            Text(settings.mode.title + if (settings.mode != ReviewMode.FLOW || settings.rules.skipGaps) "" else " · без пропуска", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun LineCard(c: ReviewController, cur: Line?, index: Int, total: Int, onDialog: (ReviewDialog) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp),
    ) {
        if (cur == null) {
            Text("Реплик нет", Modifier.padding(16.dp))
            return@Card
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (index >= 0) "${index + 1} / $total" else "вне списка",
                    style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = { onDialog(ReviewDialog.Time) },
                    shape = RoundedCornerShape(8.dp),
                    color = if (cur.timeChanged) scheme.tertiaryContainer else scheme.surfaceContainerHighest,
                ) {
                    Text(
                        SubtitleFile.stamp(cur.startMs),
                        Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelLarge,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    cur.tag + when {
                        cur.added -> ""
                        cur.textChanged -> " · текст изменён"
                        else -> ""
                    },
                    Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (cur.reviewed) Icon(Icons.Filled.Check, "Проверено", Modifier.size(18.dp), tint = scheme.primary)
            }
            Text(
                cur.text,
                Modifier.fillMaxWidth().clickable { onDialog(ReviewDialog.Text) },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Говорит: ", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                cur.speaker?.let { who ->
                    CastAvatar(who, 22.dp)
                    if (CastPhotos.has(who)) Spacer(Modifier.width(6.dp))
                }
                Text(
                    cur.speaker ?: "не выбрано",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (cur.speaker == null) scheme.error else speakerColor(cur.speaker, scheme, dark),
                )
                if (Kinds.of(cur) == LineKind.SONG) Text(" · песня", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            cur.suggested?.takeIf { it != cur.speaker || !cur.reviewed }?.let { hint ->
                Text(
                    "Claude думает: $hint — «Верно, дальше» примет это",
                    style = MaterialTheme.typography.bodySmall, color = scheme.tertiary,
                )
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssistChip(onClick = { c.confirm() }, label = { Text("✓ Верно, дальше") })
                AssistChip(onClick = { c.unknown() }, label = { Text("Не знаю") })
                AssistChip(onClick = { c.toUnreviewed() }, label = { Text("К непроверенным") })
                AssistChip(onClick = { c.startHere() }, label = { Text("Начало здесь") })
                AssistChip(onClick = { c.nudge(-500) }, label = { Text("−0,5 с") })
                AssistChip(onClick = { c.nudge(500) }, label = { Text("+0,5 с") })
                AssistChip(onClick = { onDialog(ReviewDialog.Text) }, label = { Text("Текст") })
                MoreActions(cur, onDialog, onRestore = { c.restore() })
            }
        }
    }
}

@Composable
private fun MoreActions(cur: Line, onDialog: (ReviewDialog) -> Unit, onRestore: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(onClick = { open = true }, label = { Text("Ещё…") })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Время начала…") }, onClick = { open = false; onDialog(ReviewDialog.Time) })
            DropdownMenuItem(text = { Text("Разделить на две реплики…") }, onClick = { open = false; onDialog(ReviewDialog.Split) })
            DropdownMenuItem(text = { Text("Добавить пропущенную реплику…") }, onClick = { open = false; onDialog(ReviewDialog.Insert) })
            if (!cur.added && (cur.textChanged || cur.timeChanged)) {
                DropdownMenuItem(text = { Text("Вернуть как было в файле") }, onClick = { open = false; onRestore() })
            }
            DropdownMenuItem(text = { Text("Удалить реплику", color = MaterialTheme.colorScheme.error) }, onClick = { open = false; onDialog(ReviewDialog.Delete) })
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.BottomTabs(
    c: ReviewController,
    settings: Settings,
    cur: Line?,
    onNewName: () -> Unit,
    actions: CastActions,
) {
    var tab by remember { mutableIntStateOf(0) }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        SegmentedButton(selected = tab == 0, onClick = { tab = 0 }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("Кто говорит") }
        SegmentedButton(selected = tab == 1, onClick = { tab = 1 }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Все реплики") }
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        if (tab == 0) CastPanel(settings, cur?.speaker, onPick = { c.pick(it) }, onNewName = onNewName, actions = actions)
        else LinesPanel(c, settings)
    }
}

/** What a long press on a name offers: a photo from the frame or the gallery, the hint under the name. */
class CastActions(
    val lookUp: (String) -> Unit,
    val fromFrame: (String) -> Unit,
    val fromGallery: (String) -> Unit,
    val removePhoto: (String) -> Unit,
    val editHint: (String) -> Unit,
)

@Composable
private fun CastPanel(settings: Settings, selected: String?, onPick: (String) -> Unit, onNewName: () -> Unit, actions: CastActions) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for ((gi, g) in settings.cast.withIndex()) {
            if (g.names.isEmpty()) continue
            Text(g.title, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (name in g.names) {
                    NameButton(
                        name, if (settings.showHints) settings.hintOf(name) else null, selected == name, big = gi == 0,
                        color = speakerColor(name, scheme, dark), actions = actions,
                    ) { onPick(name) }
                }
            }
        }
        FlowRow {
            NameButton("＋ Кто-то другой…", null, false, big = false, color = scheme.outline, actions = null, onClick = onNewName)
        }
        Hint("Не помните, как выглядит персонаж? Долгое нажатие на имя → «Как выглядит» — откроются его картинки в интернете. Понравившуюся можно поставить на кнопку.")
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun NameButton(
    name: String,
    hint: String?,
    selected: Boolean,
    big: Boolean,
    color: Color,
    actions: CastActions?,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val rev = CastPhotos.revision.intValue
    val photo = remember(name, rev) { CastPhotos.cached(name) }
    Box {
        Row(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) color.copy(alpha = 0.28f) else scheme.surfaceContainerHigh)
                .border(if (selected) 2.dp else 1.dp, color.copy(alpha = if (selected) 1f else 0.6f), RoundedCornerShape(12.dp))
                .combinedClickable(onClick = onClick, onLongClick = if (actions != null) ({ menu = true }) else null)
                .padding(
                    start = if (photo != null) 6.dp else if (big) 16.dp else 12.dp,
                    end = if (big) 16.dp else 12.dp,
                    top = if (big) 10.dp else 7.dp,
                    bottom = if (big) 10.dp else 7.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (photo != null) {
                androidx.compose.foundation.Image(
                    photo, null,
                    Modifier.size(if (big) 36.dp else 30.dp).clip(androidx.compose.foundation.shape.CircleShape),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                )
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.widthIn(max = 190.dp)) {
                Text(
                    name,
                    style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected || big) FontWeight.SemiBold else FontWeight.Normal,
                    color = scheme.onSurface,
                )
                if (hint != null) {
                    Text(hint, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (actions != null) {
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Как выглядит — картинки в интернете") }, onClick = { menu = false; actions.lookUp(name) })
                DropdownMenuItem(text = { Text("Поставить картинку из галереи…") }, onClick = { menu = false; actions.fromGallery(name) })
                DropdownMenuItem(text = { Text("Картинка из кадра серии") }, onClick = { menu = false; actions.fromFrame(name) })
                if (photo != null) DropdownMenuItem(text = { Text("Убрать картинку") }, onClick = { menu = false; actions.removePhoto(name) })
                DropdownMenuItem(text = { Text("Подсказка, кто это…") }, onClick = { menu = false; actions.editHint(name) })
            }
        }
    }
}

@Composable
private fun LinesPanel(c: ReviewController, settings: Settings) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val lines = c.session.lines
    val review = c.review(settings)
    val state = rememberLazyListState()
    val curId = c.session.cursorId
    LaunchedEffect(curId) {
        val i = lines.indexOfFirst { it.id == curId }
        if (i >= 0) state.animateScrollToItem((i - 2).coerceAtLeast(0))
    }
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 16.dp)) {
        itemsIndexed(lines, key = { _, l -> l.id }) { _, l ->
            val visible = review.visible(l)
            val isCur = l.id == curId
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (isCur) scheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { c.goTo(l) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    SubtitleFile.stamp(l.startMs),
                    Modifier.width(64.dp),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (l.timeChanged) scheme.tertiary else scheme.onSurfaceVariant.copy(alpha = if (visible) 1f else 0.5f),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        SubtitleFile.speakerOf(l),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (l.speaker == null) scheme.onSurfaceVariant.copy(alpha = 0.6f) else speakerColor(l.speaker, scheme, dark),
                    )
                    Text(
                        l.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface.copy(alpha = if (visible) 1f else 0.45f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (l.reviewed) Icon(Icons.Filled.Check, null, Modifier.padding(start = 6.dp).size(16.dp), tint = scheme.primary)
            }
        }
    }
}

