package com.studybrowser.secure.browser

import android.content.Context
import android.content.SharedPreferences

/**
 * Minimal navigation history: the last [MAX_ENTRIES] approved top-level
 * pages, newest first. Consecutive duplicates are collapsed. Persisted in
 * private SharedPreferences; no account, no sync, no export.
 *
 * Storage format (one line per entry): `timestampMillis \t url \t title`.
 * Lines in the legacy two-field format are still read (timestamp = 0, shown
 * under "Older").
 */
class BrowserHistory(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun record(url: String, title: String?) {
        record(url, title, System.currentTimeMillis())
    }

    @Synchronized
    internal fun record(url: String, title: String?, timestamp: Long) {
        val cleaned: String = url.trim()
        if (cleaned.isEmpty()) return
        val entries: MutableList<Entry> = load().toMutableList()
        // A fresh visit moves to the top with a new timestamp instead of
        // being swallowed by the stale duplicate.
        entries.removeAll { it.url == cleaned }
        entries.add(0, Entry(cleaned, (title?.trim().orEmpty()).ifEmpty { cleaned }, timestamp))
        while (entries.size > MAX_ENTRIES) entries.removeAt(entries.size - 1)
        save(entries)
    }

    @Synchronized
    fun entries(): List<Entry> = load()

    @Synchronized
    fun delete(url: String) {
        save(load().filterNot { it.url == url })
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY_ENTRIES).apply()
    }

    private fun load(): List<Entry> {
        val raw: String = prefs.getString(KEY_ENTRIES, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val parts: List<String> = line.split("\t")
            when {
                parts.size >= 3 -> Entry(
                    url = parts[1],
                    title = parts[2],
                    timestamp = parts[0].toLongOrNull() ?: 0L,
                )
                parts.size == 2 -> Entry(url = parts[0], title = parts[1], timestamp = 0L)
                else -> null
            }
        }.filter { it.url.isNotEmpty() }
    }

    private fun save(entries: List<Entry>) {
        val raw: String = entries.joinToString("\n") {
            "${it.timestamp}\t${sanitize(it.url)}\t${sanitize(it.title)}"
        }
        prefs.edit().putString(KEY_ENTRIES, raw).apply()
    }

    private fun sanitize(value: String): String =
        value.replace('\n', ' ').replace('\t', ' ').take(500)

    data class Entry(val url: String, val title: String, val timestamp: Long = 0L)

    companion object {
        private const val PREFS_NAME: String = "study_browser_history"
        private const val KEY_ENTRIES: String = "entries"
        const val MAX_ENTRIES: Int = 100
    }
}
