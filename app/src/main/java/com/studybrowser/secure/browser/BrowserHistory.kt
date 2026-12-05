package com.studybrowser.secure.browser

import android.content.Context
import android.content.SharedPreferences

/**
 * Minimal navigation history: the last [MAX_ENTRIES] approved top-level
 * pages, newest first. Consecutive duplicates are collapsed. Persisted in
 * private SharedPreferences; no account, no sync, no export.
 */
class BrowserHistory(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun record(url: String, title: String?) {
        val cleaned: String = url.trim()
        if (cleaned.isEmpty()) return
        val entries: MutableList<Entry> = load().toMutableList()
        if (entries.firstOrNull()?.url == cleaned) return
        entries.add(0, Entry(cleaned, (title?.trim().orEmpty()).ifEmpty { cleaned }))
        while (entries.size > MAX_ENTRIES) entries.removeAt(entries.size - 1)
        save(entries)
    }

    @Synchronized
    fun entries(): List<Entry> = load()

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY_ENTRIES).apply()
    }

    private fun load(): List<Entry> {
        val raw: String = prefs.getString(KEY_ENTRIES, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val tab: Int = line.indexOf('\t')
            if (tab <= 0) null else Entry(line.substring(0, tab), line.substring(tab + 1))
        }
    }

    private fun save(entries: List<Entry>) {
        val raw: String = entries.joinToString("\n") { "${sanitize(it.url)}\t${sanitize(it.title)}" }
        prefs.edit().putString(KEY_ENTRIES, raw).apply()
    }

    private fun sanitize(value: String): String =
        value.replace('\n', ' ').replace('\t', ' ').take(500)

    data class Entry(val url: String, val title: String)

    companion object {
        private const val PREFS_NAME: String = "study_browser_history"
        private const val KEY_ENTRIES: String = "entries"
        const val MAX_ENTRIES: Int = 100
    }
}
