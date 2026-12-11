package com.studybrowser.secure.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserHistoryPrivacyTest {

    @Test
    fun `skips authentication host`() {
        assertFalse(
            BrowserHistory.shouldRecord(
                "https://accounts.google.com/ServiceLogin?continue=https://classroom.google.com/",
            ),
        )
        assertFalse(
            BrowserHistory.shouldRecord(
                "https://accounts.google.com/devicephoneverification/begin?flow=signin",
            ),
        )
    }

    @Test
    fun `keeps approved educational pages`() {
        assertTrue(BrowserHistory.shouldRecord("https://classroom.google.com/"))
        assertTrue(BrowserHistory.shouldRecord("https://drive.google.com/drive/folders/ABC123"))
        assertTrue(BrowserHistory.shouldRecord("https://www.google.com/search?q=photosynthesis"))
    }
}
