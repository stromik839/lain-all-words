package app.lainwords.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.lainwords.LainApp
import java.io.File

/**
 * Small pictures of the characters, made by the person from a frame of the episode (or any
 * picture of the phone): kept next to the corrected texts, in `фото_персонажей/`, so they stay
 * when the app is installed again.
 */
object CastPhotos {
    /** Changes whenever a photo is added or removed: what shows them is drawn again. */
    val revision = mutableIntStateOf(0)
    private val cache = HashMap<String, ImageBitmap?>()
    private var dirCache: File? = null
    private var dirFor: String? = null

    private fun dir(): File {
        val s = LainApp.instance.settings.state.value
        val key = s.outFolder
        dirCache?.let { if (dirFor == key) return it }
        val d = File(LainApp.instance.library.outDir(s), "фото_персонажей")
        dirCache = d
        dirFor = key
        return d
    }

    private fun fileOf(name: String) = File(dir(), name.replace(Regex("""[\\/:*?"<>|]"""), "_").trim() + ".jpg")

    /** The photo of [name] if it is already read (never reads the storage while drawing). */
    fun cached(name: String): ImageBitmap? = synchronized(cache) { cache[name] }

    /** Reads the photos of [names] that are not read yet (away from the screen's thread). */
    fun preload(names: List<String>) {
        var changed = false
        for (n in names) {
            if (synchronized(cache) { cache.containsKey(n) }) continue
            val f = runCatching { fileOf(n) }.getOrNull()
            val bmp = f?.takeIf { it.isFile }?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath)?.asImageBitmap() }.getOrNull() }
            synchronized(cache) { cache[n] = bmp }
            if (bmp != null) changed = true
        }
        if (changed) revision.intValue++
    }

    fun save(name: String, picture: Bitmap) {
        val f = fileOf(name)
        f.parentFile?.mkdirs()
        f.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        synchronized(cache) { cache[name] = picture.asImageBitmap() }
        revision.intValue++
    }

    fun remove(name: String) {
        runCatching { fileOf(name).delete() }
        synchronized(cache) { cache[name] = null }
        revision.intValue++
    }

    fun has(name: String): Boolean = cached(name) != null

    /** A picture chosen in the gallery, made small enough to work with (at most ~1600 px). */
    fun decode(context: android.content.Context, uri: android.net.Uri): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull()
}

/** A character's photo in a circle (nothing when there is none). */
@Composable
fun CastAvatar(name: String, size: Dp) {
    val rev = CastPhotos.revision.intValue
    val img = remember(name, rev) { CastPhotos.cached(name) } ?: return
    Image(img, null, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
}

/**
 * Choosing the face on a frame: a square that is moved with a finger (or a tap) and made bigger or
 * smaller with the slider; the square becomes the photo (256×256).
 */
@Composable
fun CropDialog(name: String, source: Bitmap, onDismiss: () -> Unit, onDone: (Bitmap) -> Unit) {
    val image = remember(source) { source.asImageBitmap() }
    var cx by remember { mutableFloatStateOf(0.5f) }
    var cy by remember { mutableFloatStateOf(0.4f) }
    // the side of the square, as a share of the picture's shorter side
    var side by remember { mutableFloatStateOf(0.45f) }
    val ratio = source.width.toFloat() / source.height.coerceAtLeast(1)
    val density = LocalDensity.current

    fun clampCenter() {
        val minSide = minOf(source.width, source.height) * side
        val hx = minSide / source.width / 2
        val hy = minSide / source.height / 2
        cx = cx.coerceIn(hx, 1f - hx)
        cy = cy.coerceIn(hy, 1f - hy)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Фото: $name") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Hint("Передвиньте квадрат на лицо; ползунком — размер.")
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val wPx = constraints.maxWidth.toFloat()
                    val hPx = wPx / ratio
                    val w = with(density) { wPx.toDp() }
                    val h = with(density) { hPx.toDp() }
                    Box(Modifier.size(w, h)) {
                        Image(image, null, Modifier.size(w, h), contentScale = ContentScale.FillBounds)
                        Canvas(
                            Modifier.size(w, h)
                                .pointerInput(Unit) {
                                    detectTapGestures { p ->
                                        cx = p.x / wPx
                                        cy = p.y / hPx
                                        clampCenter()
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        cx += drag.x / wPx
                                        cy += drag.y / hPx
                                        clampCenter()
                                    }
                                },
                        ) {
                            val sidePx = minOf(wPx, hPx) * side
                            val left = cx * wPx - sidePx / 2
                            val top = cy * hPx - sidePx / 2
                            val dim = Color.Black.copy(alpha = 0.5f)
                            // everything but the square is dimmed
                            drawRect(dim, Offset(0f, 0f), Size(wPx, top))
                            drawRect(dim, Offset(0f, top + sidePx), Size(wPx, hPx - top - sidePx))
                            drawRect(dim, Offset(0f, top), Size(left, sidePx))
                            drawRect(dim, Offset(left + sidePx, top), Size(wPx - left - sidePx, sidePx))
                            drawRect(Color.White, Offset(left, top), Size(sidePx, sidePx), style = Stroke(width = 2.dp.toPx()))
                            drawCircle(Color.White.copy(alpha = 0.6f), sidePx / 2, Offset(left + sidePx / 2, top + sidePx / 2), style = Stroke(width = 1.dp.toPx()))
                        }
                    }
                }
                Slider(side, { side = it; clampCenter() }, valueRange = 0.12f..1f)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val s = (minOf(source.width, source.height) * side).toInt().coerceAtLeast(8)
                val l = (cx * source.width - s / 2f).toInt().coerceIn(0, source.width - s)
                val t = (cy * source.height - s / 2f).toInt().coerceIn(0, source.height - s)
                val cut = Bitmap.createBitmap(source, l, t, s, s)
                onDone(if (s > 256) Bitmap.createScaledBitmap(cut, 256, 256, true) else cut)
            }) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
