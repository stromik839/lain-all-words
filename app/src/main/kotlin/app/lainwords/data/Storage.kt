package app.lainwords.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings as AndroidSettings
import app.lainwords.core.Episodes
import java.io.File

/** Access to the phone's files: the permission, the storage places, finding the episodes. */
object Storage {
    /** Whether the app may read and write files anywhere (the SD card included). */
    fun hasAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) {
            Environment.isExternalStorageManager()
        } else {
            granted(context, Manifest.permission.READ_EXTERNAL_STORAGE) && granted(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }

    private fun granted(context: Context, p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    /** Android 11+: the system page "access to all files" for this app. */
    fun accessIntents(context: Context): List<Intent> = listOf(
        Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + context.packageName)),
        Intent(AndroidSettings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)),
    )

    /** The permissions to ask for directly up to Android 10. */
    val legacyPermissions = arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    data class Place(val title: String, val dir: File)

    /** The phone's memory and every SD card / USB drive. */
    fun places(context: Context): List<Place> {
        val out = LinkedHashMap<String, Place>()
        @Suppress("DEPRECATION")
        val primary = Environment.getExternalStorageDirectory()
        out[primary.absolutePath] = Place("Память телефона", primary)
        // every volume has its app folder ".../Android/data/<app>/files": its root is the card
        runCatching {
            for (d in context.getExternalFilesDirs(null)) {
                if (d == null) continue
                val root = d.absolutePath.substringBefore("/Android/data/", "")
                if (root.isNotEmpty() && root !in out && root != primary.absolutePath) out[root] = Place("Карта ${File(root).name}", File(root))
            }
        }
        runCatching {
            File("/storage").listFiles()?.forEach { f ->
                if (f.isDirectory && f.name != "self" && f.name != "emulated" && f.absolutePath !in out && f.canRead()) {
                    out[f.absolutePath] = Place("Карта ${f.name}", f)
                }
            }
        }
        return out.values.toList()
    }

    fun videosIn(dir: File): List<File> =
        dir.listFiles()?.filter { it.isFile && Episodes.isVideo(it.name) }?.sortedBy { it.name.lowercase() } ?: emptyList()

    fun textsIn(dir: File): List<File> =
        dir.listFiles()?.filter { it.isFile && Episodes.isText(it.name) }?.sortedBy { it.name.lowercase() } ?: emptyList()

    fun subfolders(dir: File): List<File> =
        dir.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.sortedBy { it.name.lowercase() } ?: emptyList()

    /**
     * Folders with the episodes anywhere on the phone (3 levels deep from every storage place):
     * those whose videos have "lain" in the name come first.
     */
    fun findSeriesFolders(context: Context): List<File> {
        val found = ArrayList<Pair<File, Int>>()
        fun walk(dir: File, depth: Int) {
            if (found.size > 20) return
            val videos = videosIn(dir).filter { Episodes.numberOf(it.name) != null }
            if (videos.isNotEmpty()) {
                val lain = videos.count { it.name.contains("lain", ignoreCase = true) }
                found.add(dir to (if (lain > 0) 1000 + lain else videos.size))
            }
            if (depth >= 3) return
            for (sub in subfolders(dir)) {
                if (sub.name == "Android" && depth == 0) continue
                walk(sub, depth + 1)
            }
        }
        for (p in places(context)) runCatching { walk(p.dir, 0) }
        return found.sortedByDescending { it.second }.map { it.first }
    }

    /** The folder with the texts next to the episodes: "repliki" or any folder with numbered .txt files. */
    fun findTextFolder(series: File): File? {
        val named = File(series, "repliki")
        if (textsIn(named).isNotEmpty()) return named
        if (textsIn(series).any { Episodes.numberOf(it.name) != null }) return series
        return subfolders(series).firstOrNull { sub -> textsIn(sub).count { Episodes.numberOf(it.name) != null } >= 2 }
    }

    /** Whether files can be written into [dir] (it is made when missing). */
    fun canWrite(dir: File): Boolean = runCatching {
        if (!dir.isDirectory && !dir.mkdirs()) return false
        val probe = File(dir, ".lainwords-probe")
        probe.writeText("ok")
        val ok = probe.readText() == "ok"
        probe.delete()
        ok
    }.getOrDefault(false)

    /** Where the texts go when the chosen folder cannot be written (an SD card on an old Android). */
    fun fallbackOut(): File {
        @Suppress("DEPRECATION")
        val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        return File(docs, "Lain Words/repliki_lain")
    }

    /** Writes a file whole: first a copy next to it, then the copy takes its place (nothing half-written). */
    fun writeAtomically(file: File, text: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "." + file.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(text, Charsets.UTF_8)
            tmp.delete()
        }
    }
}
