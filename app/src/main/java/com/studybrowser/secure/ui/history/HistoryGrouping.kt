package com.studybrowser.secure.ui.history

import com.studybrowser.secure.browser.BrowserHistory
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Pure presentation logic for the history screen: date grouping, row
 * subtitles and letter avatars. No Android dependencies, fully unit-tested.
 *
 * Sections mirror modern browsers: Today / Yesterday / Previous 7 days /
 * Older. Entries without a timestamp (legacy, or clock weirdness) land in
 * Older rather than disappearing.
 */
object HistoryGrouping {

    const val HEADER_TODAY: String = "Today"
    const val HEADER_YESTERDAY: String = "Yesterday"
    const val HEADER_WEEK: String = "Previous 7 days"
    const val HEADER_OLDER: String = "Older"

    sealed interface Row {
        data class Header(val title: String) : Row
        data class Item(val entry: BrowserHistory.Entry) : Row
    }

    /** Groups [entries] (newest first) into header/item rows for [nowMillis]. */
    fun group(entries: List<BrowserHistory.Entry>, nowMillis: Long = System.currentTimeMillis()): List<Row> {
        if (entries.isEmpty()) return emptyList()
        val rows = mutableListOf<Row>()
        var lastHeader: String? = null
        for (entry in entries) {
            val header: String = headerFor(entry.timestamp, nowMillis)
            if (header != lastHeader) {
                rows.add(Row.Header(header))
                lastHeader = header
            }
            rows.add(Row.Item(entry))
        }
        return rows
    }

    fun headerFor(timestamp: Long, nowMillis: Long): String {
        if (timestamp <= 0L || timestamp > nowMillis) return HEADER_OLDER
        val startOfToday: Long = startOfDay(nowMillis)
        val day: Long = 24L * 60L * 60L * 1000L
        return when {
            timestamp >= startOfToday -> HEADER_TODAY
            timestamp >= startOfToday - day -> HEADER_YESTERDAY
            timestamp >= startOfToday - 7L * day -> HEADER_WEEK
            else -> HEADER_OLDER
        }
    }

    /** Secondary line under the title: `host • time-or-date`. */
    fun subtitle(entry: BrowserHistory.Entry, nowMillis: Long = System.currentTimeMillis()): String {
        val host: String = hostOf(entry.url)
        if (entry.timestamp <= 0L) return host
        val sameDay: Boolean = headerFor(entry.timestamp, nowMillis) == HEADER_TODAY
        val pattern: String = if (sameDay) "h:mm a" else "MMM d, yyyy"
        val formatted: String = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(entry.timestamp))
        return "$host • $formatted"
    }

    fun hostOf(url: String): String {
        val raw: String = try {
            URI(url.trim()).host ?: url.trim()
        } catch (e: Exception) {
            url.trim()
        }
        val lower: String = raw.lowercase()
        val withoutWww: String = if (lower.startsWith("www.")) lower.substring(4) else lower
        return withoutWww.trimEnd('.')
    }

    fun avatarLetter(host: String): String =
        host.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•"

    private val AVATAR_COLORS: IntArray = intArrayOf(
        0xFF1A56DB.toInt(), 0xFF7C3AED.toInt(), 0xFF047857.toInt(),
        0xFFB45309.toInt(), 0xFFBE123C.toInt(), 0xFF0E7490.toInt(),
        0xFF4D7C0F.toInt(), 0xFF9333EA.toInt(), 0xFFC2410C.toInt(),
        0xFF1D4ED8.toInt(),
    )

    fun avatarColor(host: String): Int {
        val index: Int = (host.hashCode() and Int.MAX_VALUE) % AVATAR_COLORS.size
        return AVATAR_COLORS[index]
    }

    private fun startOfDay(nowMillis: Long): Long {
        val cal: Calendar = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
