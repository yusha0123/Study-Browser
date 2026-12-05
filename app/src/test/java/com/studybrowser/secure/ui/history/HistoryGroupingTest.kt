package com.studybrowser.secure.ui.history

import com.studybrowser.secure.browser.BrowserHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Date grouping, subtitles and avatars of the history screen. */
class HistoryGroupingTest {

    private val day: Long = 24L * 60L * 60L * 1000L

    private fun startOfDay(now: Long): Long {
        val cal: Calendar = Calendar.getInstance()
        cal.timeInMillis = now
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun `groups entries into today yesterday week older`() {
        val now: Long = System.currentTimeMillis()
        val today: Long = startOfDay(now) + 60_000L
        val entries: List<BrowserHistory.Entry> = listOf(
            BrowserHistory.Entry("https://www.google.com/", "Google", today),
            BrowserHistory.Entry("https://docs.google.com/", "Docs", today - day),
            BrowserHistory.Entry("https://drive.google.com/", "Drive", today - 3L * day),
            BrowserHistory.Entry("https://meet.google.com/", "Meet", today - 30L * day),
            BrowserHistory.Entry("https://classroom.google.com/", "Classroom", 0L),
        )
        val rows: List<HistoryGrouping.Row> = HistoryGrouping.group(entries, now)
        val headers: List<String> = rows
            .filterIsInstance<HistoryGrouping.Row.Header>()
            .map { it.title }
        assertEquals(
            listOf("Today", "Yesterday", "Previous 7 days", "Older"),
            headers,
        )
        assertEquals(4 + entries.size, rows.size)
    }

    @Test
    fun `future and zero timestamps land in older`() {
        val now: Long = System.currentTimeMillis()
        assertEquals("Older", HistoryGrouping.headerFor(0L, now))
        assertEquals("Older", HistoryGrouping.headerFor(now + day, now))
    }

    @Test
    fun `subtitle shows host and time`() {
        val now: Long = System.currentTimeMillis()
        val today: Long = startOfDay(now) + 60_000L
        val entry = BrowserHistory.Entry("https://WWW.Google.com/search?q=x", "Google", today)
        val subtitle: String = HistoryGrouping.subtitle(entry, now)
        assertTrue(subtitle.startsWith("google.com • "))
    }

    @Test
    fun `host extraction strips www and case`() {
        assertEquals("google.com", HistoryGrouping.hostOf("https://WWW.Google.com/search?q=x"))
        assertEquals("docs.google.com", HistoryGrouping.hostOf("https://docs.google.com/"))
    }

    @Test
    fun `avatar letter and color are stable per host`() {
        val first: String = HistoryGrouping.avatarLetter("google.com")
        assertEquals("G", first)
        assertEquals(
            HistoryGrouping.avatarColor("google.com"),
            HistoryGrouping.avatarColor("google.com"),
        )
    }
}
