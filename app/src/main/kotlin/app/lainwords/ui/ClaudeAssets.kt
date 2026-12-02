package app.lainwords.ui

import android.content.Context
import app.lainwords.core.ClaudeLabel
import app.lainwords.core.ClaudeLabels

/** Claude's marking shipped with the app (assets/claude_labels.tsv), read once. */
object ClaudeAssets {
    @Volatile private var cached: List<ClaudeLabel>? = null

    fun labels(context: Context): List<ClaudeLabel> = cached ?: synchronized(this) {
        cached ?: runCatching {
            context.assets.open("claude_labels.tsv").bufferedReader(Charsets.UTF_8).use { ClaudeLabels.parse(it.readText()) }
        }.getOrDefault(emptyList()).also { cached = it }
    }
}
